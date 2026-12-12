package com.example.core

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class AppUpdateState(
    val mustUpdate: Boolean = false,
    val title: String = "Update Required",
    val message: String = "A new version of RC Glory Pro is available. Please update to continue.",
    val latestVersion: String = "",
    val remoteVersionCode: Int = 0,
    val updateUrl: String = "",
    val checkedAtMs: Long = 0L
)

data class UserUsageState(
    val deviceId: String = "",
    val isActiveToday: Boolean = false,
    val todayDate: String = "",
    val lastActiveAtMs: Long = 0L,
    val totalUsers: Int = 0,
    val todayActiveUsers: Int = 0,
    val syncedWithPanel: Boolean = false,
    val lastSyncError: String = ""
)

class UpdateManager(
    context: Context,
    private val networkOptimizer: NetworkOptimizer
) {
    private val appContext = context.applicationContext
    private val scopeExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + scopeExceptionHandler)
    private val started = AtomicBoolean(false)
    private val prefs by lazy {
        appContext.getSharedPreferences("rc_user_identity", Context.MODE_PRIVATE)
    }
    private val mediaTypeJson = "application/json; charset=utf-8".toMediaType()

    private val _state = MutableStateFlow(AppUpdateState())
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val _usageState = MutableStateFlow(buildInitialUsageState())
    val usageState: StateFlow<UserUsageState> = _usageState.asStateFlow()

    @Volatile
    private var lastConfigJson: JSONObject? = null
    @Volatile
    private var lastTelemetrySyncMs: Long = 0L
    @Volatile
    private var lastSyncedDayInSession: String = ""

    private fun buildInitialUsageState(): UserUsageState {
        val deviceId = resolveOrCreateDeviceId()
        val today = currentDayString()
        val savedDay = prefs.getString("last_active_date", "").orEmpty()
        val savedAt = prefs.getLong("last_active_at", 0L)
        return UserUsageState(
            deviceId = deviceId,
            isActiveToday = savedDay == today,
            todayDate = today,
            lastActiveAtMs = savedAt
        )
    }

    @SuppressLint("HardwareIds")
    private fun resolveOrCreateDeviceId(): String {
        val existing = prefs.getString("device_id", null)?.trim().orEmpty()
        if (existing.isNotEmpty()) return existing

        val androidId = runCatching {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.trim().orEmpty()

        val seed = if (androidId.isNotEmpty() && androidId != "9774d56d682e549c") {
            "rcglory-android-$androidId"
        } else {
            "rcglory-uuid-${UUID.randomUUID()}"
        }

        val digestHex = runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            md.digest(seed.toByteArray(Charsets.UTF_8)).joinToString("") { "%02X".format(it) }
        }.getOrElse {
            UUID.randomUUID().toString().replace("-", "").uppercase()
        }

        val created = "RC-${digestHex.substring(0, 8)}-${digestHex.substring(8, 12)}"
        prefs.edit().putString("device_id", created).apply()
        return created
    }

    private fun currentDayString(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun readStringRes(name: String): String {
        val id = appContext.resources.getIdentifier(name, "string", appContext.packageName)
        return if (id != 0) appContext.getString(id).trim() else ""
    }

    private fun resolveRtdbBaseUrl(): String {
        val explicitDbUrl = readStringRes("firebase_database_url").trimEnd('/')
        return if (explicitDbUrl.startsWith("http")) {
            explicitDbUrl
        } else {
            val projectId = readStringRes("project_id").ifBlank { "rcglorypro" }
            "https://$projectId-default-rtdb.firebaseio.com"
        }
    }

    private fun resolveRtdbEndpoint(): String =
        "${resolveRtdbBaseUrl()}/app_config/update.json"

    fun startPeriodicChecks() {
        if (!started.compareAndSet(false, true)) return

        // 1. Live Server-Sent Events (SSE) listener on Firebase Realtime Database
        scope.launch {
            startRealtimeStreamLoop()
        }

        // 2. Immediate REST check + lightweight 60s backup sync (including user telemetry retry)
        scope.launch {
            while (isActive) {
                checkForUpdateNow()
                if (lastSyncedDayInSession != currentDayString()) {
                    reportUserActivityNow(force = false)
                }
                delay(60_000L)
            }
        }

        // 3. Report minimal unique user + daily presence with initial retry loop
        scope.launch {
            for (attempt in 0 until 5) {
                reportUserActivityNow(force = attempt == 0)
                if (lastSyncedDayInSession == currentDayString()) break
                delay(8_000L)
            }
        }
    }

    fun triggerImmediateCheck() {
        scope.launch { checkForUpdateNow() }
        scope.launch { reportUserActivityNow(force = true) }
    }

    fun triggerUsageSync() {
        scope.launch { reportUserActivityNow(force = true) }
    }

    private fun resolveApiKey(): String = readStringRes("google_api_key")

    private fun fetchOrRefreshAnonIdToken(forceRefresh: Boolean = false): Pair<String?, String> {
        val apiKey = resolveApiKey()
        if (apiKey.isBlank()) return null to "missing_api_key"

        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            val cachedToken = prefs.getString("fb_id_token", null)?.trim().orEmpty()
            val expiresAt = prefs.getLong("fb_token_expires_at", 0L)
            if (cachedToken.isNotEmpty() && now + 120_000L < expiresAt) {
                return cachedToken to ""
            }
        }

        val clients = listOf(
            networkOptimizer.fastHttpClient,
            networkOptimizer.http1Client,
            networkOptimizer.http1SystemClient
        )

        val refreshToken = prefs.getString("fb_refresh_token", null)?.trim().orEmpty()
        if (refreshToken.isNotEmpty()) {
            val refreshBody = "grant_type=refresh_token&refresh_token=${java.net.URLEncoder.encode(refreshToken, "UTF-8")}"
            val formType = "application/x-www-form-urlencoded".toMediaType()
            for (client in clients) {
                try {
                    val req = Request.Builder()
                        .url("https://securetoken.googleapis.com/v1/token?key=$apiKey")
                        .post(refreshBody.toRequestBody(formType))
                        .build()
                    client.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (resp.isSuccessful && body.isNotBlank()) {
                            val json = JSONObject(body)
                            val idTok = json.optString("id_token").trim()
                            val refTok = json.optString("refresh_token").trim().ifBlank { refreshToken }
                            val expSec = json.optString("expires_in").toLongOrNull() ?: 3600L
                            if (idTok.isNotEmpty()) {
                                prefs.edit()
                                    .putString("fb_id_token", idTok)
                                    .putString("fb_refresh_token", refTok)
                                    .putLong("fb_token_expires_at", now + expSec * 1000L)
                                    .apply()
                                return idTok to ""
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }

        var lastAuthErr = ""
        for (client in clients) {
            try {
                val req = Request.Builder()
                    .url("https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$apiKey")
                    .post("{\"returnSecureToken\":true}".toRequestBody(mediaTypeJson))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.isSuccessful && body.isNotBlank()) {
                        val json = JSONObject(body)
                        val idTok = json.optString("idToken").trim()
                        val refTok = json.optString("refreshToken").trim()
                        val expSec = json.optString("expiresIn").toLongOrNull() ?: 3600L
                        if (idTok.isNotEmpty()) {
                            prefs.edit()
                                .putString("fb_id_token", idTok)
                                .putString("fb_refresh_token", refTok)
                                .putLong("fb_token_expires_at", now + expSec * 1000L)
                                .apply()
                            return idTok to ""
                        }
                    } else if (body.isNotBlank()) {
                        val msg = runCatching {
                            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                        }.getOrDefault("")
                        if (msg.isNotBlank()) lastAuthErr = msg
                    }
                }
            } catch (_: Exception) {
            }
        }
        return null to lastAuthErr
    }

    suspend fun reportUserActivityNow(force: Boolean = false) = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val deviceId = resolveOrCreateDeviceId()
        val today = currentDayString()

        val firstSeen = prefs.getString("first_seen_date", null)?.takeIf { it.isNotBlank() } ?: today
        val alreadySyncedInSession = lastSyncedDayInSession == today
        prefs.edit()
            .putString("first_seen_date", firstSeen)
            .putString("last_active_date", today)
            .putLong("last_active_at", nowMs)
            .apply()

        _usageState.update {
            it.copy(
                deviceId = deviceId,
                isActiveToday = true,
                todayDate = today,
                lastActiveAtMs = nowMs,
                syncedWithPanel = alreadySyncedInSession || it.syncedWithPanel
            )
        }

        if (alreadySyncedInSession && !force) {
            return@withContext
        }

        val baseUrl = resolveRtdbBaseUrl()
        val clients = listOf(
            networkOptimizer.fastHttpClient,
            networkOptimizer.http1Client,
            networkOptimizer.http1SystemClient,
            networkOptimizer.httpClient
        )
        val (idToken, authErr) = fetchOrRefreshAnonIdToken(forceRefresh = force)
        val authCandidates = buildList {
            if (!idToken.isNullOrBlank()) add("?auth=$idToken")
            add("")
        }.distinct()

        var userOk = false
        var dailyOk = false
        var errorDetail = ""
        var successfulAuthQuery = ""

        authLoop@ for (authQuery in authCandidates) {
            for (client in clients) {
                try {
                    if (!userOk) {
                        // 1) app_stats/users/<deviceId> = "YYYY-MM-DD"
                        val userPutReq = Request.Builder()
                            .url("$baseUrl/app_stats/users/$deviceId.json$authQuery")
                            .header("Accept", "application/json")
                            .put("\"$today\"".toRequestBody(mediaTypeJson))
                            .build()
                        client.newCall(userPutReq).execute().use { resp ->
                            if (resp.isSuccessful) {
                                userOk = true
                                successfulAuthQuery = authQuery
                            } else {
                                errorDetail = "HTTP ${resp.code}"
                            }
                        }
                    }

                    if (!dailyOk) {
                        // 2) app_stats/daily/<YYYY-MM-DD>/<deviceId> = 1
                        val dailyPutReq = Request.Builder()
                            .url("$baseUrl/app_stats/daily/$today/$deviceId.json$authQuery")
                            .header("Accept", "application/json")
                            .put("1".toRequestBody(mediaTypeJson))
                            .build()
                        client.newCall(dailyPutReq).execute().use { resp ->
                            if (resp.isSuccessful) {
                                dailyOk = true
                                successfulAuthQuery = authQuery
                            } else if (errorDetail.isBlank()) {
                                errorDetail = "HTTP ${resp.code}"
                            }
                        }
                    }

                    if (userOk && dailyOk) break@authLoop
                    // Do not spam remaining clients with the same 401/403 permission error
                    if (errorDetail == "HTTP 401" || errorDetail == "HTTP 403") break
                } catch (e: Exception) {
                    if (errorDetail.isBlank()) errorDetail = e.javaClass.simpleName
                }
            }
        }

        // Best-effort shallow count sync if readable
        var totalUsersCount = _usageState.value.totalUsers
        var todayUsersCount = _usageState.value.todayActiveUsers
        if (userOk || dailyOk) {
            runCatching {
                val reqUsers = Request.Builder()
                    .url("$baseUrl/app_stats/users.json?shallow=true" + if (successfulAuthQuery.isNotBlank()) "&${successfulAuthQuery.removePrefix("?")}" else "")
                    .get()
                    .build()
                clients.first().newCall(reqUsers).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val b = resp.body?.string()?.trim().orEmpty()
                        if (b.startsWith("{")) totalUsersCount = JSONObject(b).length()
                    }
                }
            }
            runCatching {
                val reqDaily = Request.Builder()
                    .url("$baseUrl/app_stats/daily/$today.json?shallow=true" + if (successfulAuthQuery.isNotBlank()) "&${successfulAuthQuery.removePrefix("?")}" else "")
                    .get()
                    .build()
                clients.first().newCall(reqDaily).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val b = resp.body?.string()?.trim().orEmpty()
                        if (b.startsWith("{")) todayUsersCount = JSONObject(b).length()
                    }
                }
            }
        }

        if (userOk && dailyOk) {
            lastTelemetrySyncMs = nowMs
            lastSyncedDayInSession = today
            prefs.edit().putString("last_synced_day", today).apply()
            _usageState.update {
                it.copy(
                    deviceId = deviceId,
                    isActiveToday = true,
                    todayDate = today,
                    lastActiveAtMs = nowMs,
                    totalUsers = totalUsersCount,
                    todayActiveUsers = todayUsersCount,
                    syncedWithPanel = true,
                    lastSyncError = ""
                )
            }
        } else {
            val formattedErr = when {
                errorDetail == "HTTP 401" && authErr == "ADMIN_ONLY_OPERATION" -> "HTTP 401 · Enable Auth/Rules"
                errorDetail == "HTTP 401" -> "HTTP 401 · Check RTDB Rules"
                errorDetail.isNotBlank() -> errorDetail
                authErr.isNotBlank() -> authErr
                else -> "Sync Failed"
            }
            _usageState.update {
                it.copy(
                    deviceId = deviceId,
                    isActiveToday = true,
                    todayDate = today,
                    lastActiveAtMs = nowMs,
                    syncedWithPanel = false,
                    lastSyncError = formattedErr
                )
            }
        }
    }

    private suspend fun startRealtimeStreamLoop() {
        var backoffMs = 2_000L
        while (scope.isActive) {
            val endpoint = resolveRtdbEndpoint()
            try {
                val sseClient = networkOptimizer.fastHttpClient.newBuilder()
                    .readTimeout(0L, TimeUnit.MILLISECONDS)
                    .retryOnConnectionFailure(true)
                    .build()

                val req = Request.Builder()
                    .url(endpoint)
                    .header("Accept", "text/event-stream")
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()

                sseClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        delay(backoffMs)
                        backoffMs = minOf(backoffMs * 2, 15_000L)
                        return@use
                    }
                    backoffMs = 2_000L
                    val bodyStream = resp.body?.byteStream() ?: return@use
                    BufferedReader(InputStreamReader(bodyStream, Charsets.UTF_8)).use { reader ->
                        var currentEvent = ""
                        while (scope.isActive) {
                            val line = reader.readLine() ?: break
                            when {
                                line.startsWith("event:") -> {
                                    currentEvent = line.substring(6).trim()
                                }
                                line.startsWith("data:") -> {
                                    val payload = line.substring(5).trim()
                                    handleSseEvent(currentEvent, payload)
                                }
                            }
                        }
                    }
                    delay(1_000L)
                }
            } catch (_: Exception) {
                delay(backoffMs)
                backoffMs = minOf(backoffMs * 2, 15_000L)
            }
        }
    }

    private suspend fun handleSseEvent(eventType: String, payload: String) {
        when (eventType) {
            "keep-alive", "" -> return
            "cancel", "auth_revoked" -> return
            "put", "patch" -> {
                if (payload.isBlank() || payload == "null") return
                try {
                    val envelope = JSONObject(payload)
                    val path = envelope.optString("path", "/")
                    val rawData = envelope.opt("data")

                    if (path == "/" || path.isEmpty()) {
                        when (rawData) {
                            null, JSONObject.NULL -> {
                                lastConfigJson = null
                                _state.value = AppUpdateState(
                                    mustUpdate = false,
                                    checkedAtMs = System.currentTimeMillis()
                                )
                            }
                            is JSONObject -> {
                                val merged = if (eventType == "patch" && lastConfigJson != null) {
                                    val base = JSONObject(lastConfigJson.toString())
                                    rawData.keys().forEach { k -> base.put(k, rawData.get(k)) }
                                    base
                                } else {
                                    rawData
                                }
                                lastConfigJson = merged
                                applyConfigJson(merged)
                            }
                        }
                    } else {
                        val fieldKey = path.trimStart('/')
                        val cur = lastConfigJson
                        if (cur != null && !fieldKey.contains('/')) {
                            val copy = JSONObject(cur.toString())
                            if (rawData == null || rawData == JSONObject.NULL) {
                                copy.remove(fieldKey)
                            } else {
                                copy.put(fieldKey, rawData)
                            }
                            lastConfigJson = copy
                            applyConfigJson(copy)
                        } else {
                            checkForUpdateNow()
                        }
                    }
                } catch (_: Exception) {
                    checkForUpdateNow()
                }
            }
        }
    }

    suspend fun checkForUpdateNow() = withContext(Dispatchers.IO) {
        val endpoint = resolveRtdbEndpoint()
        try {
            val req = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .get()
                .build()
            networkOptimizer.fastHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext
                val body = resp.body?.string()?.trim() ?: return@withContext
                if (body.isEmpty() || body == "null") {
                    lastConfigJson = null
                    _state.value = AppUpdateState(
                        mustUpdate = false,
                        checkedAtMs = System.currentTimeMillis()
                    )
                    return@withContext
                }
                val root = JSONObject(body)
                lastConfigJson = root
                applyConfigJson(root)
            }
        } catch (_: Exception) {
        }
    }

    private fun applyConfigJson(root: JSONObject) {
        val enabled = root.optFlexibleBool("update_enabled")
        val remoteCode = root.optFlexibleInt("version_code")
        val latestVer = root.optString("latest_version", "").trim()
        val updateUrl = root.optString("update_url", "").trim()
        val title = root.optString("title", "").trim().ifBlank { "New Update Available" }
        val message = root.optString("message", "").trim().ifBlank {
            "A mandatory update for RC Glory Pro is available. Please update now to continue using the app."
        }

        val versionMismatch = computeVersionMismatch(
            remoteCode = remoteCode,
            latestVer = latestVer,
            localCode = BuildConfig.VERSION_CODE,
            localVer = BuildConfig.VERSION_NAME
        )
        val mustUpdate = enabled && versionMismatch && updateUrl.isNotBlank()

        _state.value = AppUpdateState(
            mustUpdate = mustUpdate,
            title = title,
            message = message,
            latestVersion = latestVer,
            remoteVersionCode = remoteCode,
            updateUrl = updateUrl,
            checkedAtMs = System.currentTimeMillis()
        )
    }

    companion object {
        fun computeVersionMismatch(
            remoteCode: Int,
            latestVer: String,
            localCode: Int,
            localVer: String
        ): Boolean {
            val hasNewCode = remoteCode > 0 && remoteCode > localCode
            val hasNewName = latestVer.isNotBlank() && isRemoteVersionNewer(latestVer, localVer)
            return if (remoteCode > 0 || latestVer.isNotBlank()) {
                hasNewCode || hasNewName
            } else {
                true
            }
        }

        fun isRemoteVersionNewer(remote: String, local: String): Boolean {
            val rParts = remote.removePrefix("v").removePrefix("V").split('.').map { it.toIntOrNull() ?: 0 }
            val lParts = local.removePrefix("v").removePrefix("V").split('.').map { it.toIntOrNull() ?: 0 }
            val len = maxOf(rParts.size, lParts.size)
            for (i in 0 until len) {
                val rv = rParts.getOrElse(i) { 0 }
                val lv = lParts.getOrElse(i) { 0 }
                if (rv != lv) return rv > lv
            }
            return false
        }
    }

    private fun JSONObject.optFlexibleBool(key: String): Boolean {
        if (!has(key) || isNull(key)) return false
        return when (val v = opt(key)) {
            is Boolean -> v
            is Number -> v.toInt() != 0
            is String -> v.equals("true", ignoreCase = true) || v == "1"
            else -> false
        }
    }

    private fun JSONObject.optFlexibleInt(key: String): Int {
        if (!has(key) || isNull(key)) return 0
        return when (val v = opt(key)) {
            is Number -> v.toInt()
            is String -> v.trim().toIntOrNull() ?: 0
            else -> 0
        }
    }
}
