package com.example.engine

import com.example.core.Constants
import com.example.core.CryptoProto
import com.example.core.CryptoProto.hexToBytes
import com.example.core.NetworkOptimizer
import com.example.data.AccountCredentials
import com.example.data.ClanHistoryPoint
import com.example.data.ClanInfoUiState
import com.example.data.RcGloryStorage
import com.example.data.StoredClanHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class ClanApiClient(
    private val networkOptimizer: NetworkOptimizer,
    private val storage: RcGloryStorage
) {
    private val formMediaType = "application/x-www-form-urlencoded".toMediaType()
    private val octetMediaType = "application/octet-stream".toMediaType()
    private val clanCache = ConcurrentHashMap<String, Pair<Long, ClanInfoUiState>>()

    private fun extractHost(url: String): String =
        url.removePrefix("https://").removePrefix("http://").substringBefore("/")

    suspend fun joinClan(creds: AccountCredentials, clanId: String): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val cidNum = clanId.trim().toLongOrNull() ?: return@withContext false to "Invalid clan ID"
            val baseUrl = Constants.normalizeServerUrl(creds.serverUrl, creds.region)
            val proto = CryptoProto.createProto(mapOf(1 to cidNum, 2 to 1))
            val payload = CryptoProto.aesEncrypt(proto)
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/RequestJoinClan")
                .header("Authorization", "Bearer ${creds.token}")
                .header("X-Unity-Version", Constants.UNITY_VERSION)
                .header("X-GA", "v1 1")
                .header("ReleaseVersion", creds.releaseVersion.ifBlank { Constants.FALLBACK_RELEASE_VERSION })
                .header("User-Agent", Constants.UNITY_USER_AGENT)
                .post(payload.toRequestBody(octetMediaType))
                .build()
            return@withContext try {
                networkOptimizer.httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        true to ""
                    } else {
                        false to "HTTP ${resp.code}"
                    }
                }
            } catch (e: Exception) {
                false to (e.message ?: "join error")
            }
        }

    suspend fun autoEquipOnce(creds: AccountCredentials, onLog: (String, String) -> Unit) {
        val accKey = creds.accountId.ifBlank { creds.uid }
        if (accKey.isBlank() || creds.token.isBlank()) return
        if (storage.isInStateSet("equip_state.json", accKey)) return

        val baseUrl = Constants.normalizeServerUrl(creds.serverUrl, creds.region)
        val hostDomain = extractHost(baseUrl)
        val rel = creds.releaseVersion.ifBlank { Constants.FALLBACK_RELEASE_VERSION }

        withContext(Dispatchers.IO) {
            for ((stepName, hexBody, hide) in Constants.EQUIP_TASKS) {
                try {
                    val bodyBytes = with(CryptoProto) { hexBody.hexToBytes() }
                    val req = Request.Builder()
                        .url("https://$hostDomain/$stepName")
                        .header("Accept", "*/*")
                        .header("Authorization", "Bearer ${creds.token}")
                        .header("ReleaseVersion", rel)
                        .header("User-Agent", Constants.UNITY_USER_AGENT)
                        .header("X-GA", "v1 1")
                        .header("X-GA-SV", "1792556288")
                        .header("X-Unity-Version", Constants.UNITY_VERSION)
                        .post(bodyBytes.toRequestBody(formMediaType))
                        .build()
                    networkOptimizer.httpClient.newCall(req).execute().use { resp ->
                        if (!hide && resp.isSuccessful) {
                            onLog("success", "[EQUIP] '$stepName' OK (${creds.nickname})")
                        }
                    }
                } catch (_: Exception) {
                }
                delay(250L)
            }
        }
        storage.addToStateSet("equip_state.json", accKey)
    }

    suspend fun autoUpdateBioOnce(creds: AccountCredentials, onLog: (String, String) -> Unit) {
        val accKey = creds.accountId.ifBlank { creds.uid }
        if (accKey.isBlank() || creds.token.isBlank()) return
        if (storage.isInStateSet("bio_state.json", accKey)) return

        val baseUrl = Constants.normalizeServerUrl(creds.serverUrl, creds.region)
        val hostDomain = extractHost(baseUrl)
        val rel = creds.releaseVersion.ifBlank { Constants.FALLBACK_RELEASE_VERSION }
        val fields = linkedMapOf<Int, Any?>(
            2 to 17,
            5 to ByteArray(0),
            6 to ByteArray(0),
            8 to Constants.RC_LONG_BIO,
            9 to 1,
            11 to ByteArray(0),
            12 to ByteArray(0)
        )
        val payload = CryptoProto.aesEncrypt(CryptoProto.createProto(fields))
        val ok = withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder()
                    .url("https://$hostDomain/UpdateSocialBasicInfo")
                    .header("Accept", "*/*")
                    .header("Authorization", "Bearer ${creds.token}")
                    .header("ReleaseVersion", rel)
                    .header("User-Agent", Constants.UNITY_USER_AGENT)
                    .header("X-GA", "v1 1")
                    .header("X-GA-SV", (System.currentTimeMillis() / 1000L).toString())
                    .header("X-Unity-Version", Constants.UNITY_VERSION)
                    .post(payload.toRequestBody(formMediaType))
                    .build()
                networkOptimizer.httpClient.newCall(req).execute().use { it.isSuccessful }
            } catch (_: Exception) {
                false
            }
        }
        if (ok) {
            storage.addToStateSet("bio_state.json", accKey)
            onLog("info", "[BIO] Updated profile bio for ${creds.nickname}")
        }
    }

    private suspend fun postIndEncryptedProto(
        creds: AccountCredentials,
        endpoint: String,
        fields: Map<Int, Any?>
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (creds.token.isBlank()) return@withContext null
        val baseUrl = Constants.normalizeServerUrl(creds.serverUrl, "IND").trimEnd('/')
        val rel = creds.releaseVersion.ifBlank { Constants.FALLBACK_RELEASE_VERSION }
        val payload = CryptoProto.aesEncrypt(CryptoProto.createProto(fields))
        val req = Request.Builder()
            .url("$baseUrl/$endpoint")
            .header("Accept", "*/*")
            .header("Authorization", "Bearer ${creds.token}")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("ReleaseVersion", rel)
            .header("User-Agent", Constants.UNITY_USER_AGENT)
            .header("X-GA", "v1 1")
            .header("X-GA-SV", (System.currentTimeMillis() / 1000L).toString())
            .header("X-Unity-Version", Constants.UNITY_VERSION)
            .post(payload.toRequestBody(formMediaType))
            .build()
        try {
            networkOptimizer.httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.bytes() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun setupIndProfileAndJoinClan(
        creds: AccountCredentials,
        clanId: String,
        onLog: (String, String) -> Unit
    ) {
        val accKey = creds.accountId.ifBlank { creds.uid }
        if (accKey.isNotBlank() && !storage.isInStateSet("ind_equip_state.json", accKey)) {
            postIndEncryptedProto(
                creds,
                "UpdateSocialBasicInfo",
                mapOf(
                    5 to "",
                    6 to "",
                    8 to Constants.RC_LONG_BIO,
                    9 to 1,
                    11 to "",
                    12 to "",
                    16 to ""
                )
            )
            postIndEncryptedProto(
                creds,
                "ChooseEmote",
                mapOf(6 to mapOf(1 to 1, 2 to 909000001))
            )
            postIndEncryptedProto(creds, "GiveAccountNewbieRoles", mapOf(1 to 3))
            postIndEncryptedProto(creds, "ClaimAvatarProficiencyAward", mapOf(1 to 102000026, 2 to 1))
            postIndEncryptedProto(creds, "ChooseHeadPic", mapOf(1 to 902026008))
            postIndEncryptedProto(
                creds,
                "SelectPresetLoadout",
                mapOf(
                    1 to mapOf(1 to 101000037),
                    2 to mapOf(
                        1 to 101000037,
                        2 to mapOf(0 to ""),
                        3 to mapOf(88 to "c6258a20"),
                        4 to mapOf(0 to 0)
                    ),
                    6 to mapOf(
                        1 to mapOf(
                            1 to 1,
                            2 to 101000037,
                            3 to mapOf(1 to 3, 2 to 4106),
                            6 to "PRESET 1"
                        )
                    ),
                    11 to 1
                )
            )
            storage.addToStateSet("ind_equip_state.json", accKey)
        }
        val cidNum = clanId.trim().toLongOrNull()
        if (cidNum != null && accKey.isNotBlank() && !storage.isInStateSet("clan_state.json", accKey)) {
            val res = postIndEncryptedProto(creds, "RequestJoinClan", mapOf(1 to cidNum, 2 to 1))
            if (res != null) {
                storage.addToStateSet("clan_state.json", accKey)
                onLog("success", "[IND] ${creds.accountId} joined/requested clan $cidNum")
            }
        }
    }

    suspend fun confirmFriendRequestInd(creds: AccountCredentials, targetUid: Long): Boolean {
        val accId = creds.accountId.toLongOrNull() ?: return false
        return postIndEncryptedProto(
            creds,
            "ConfirmFriendRequest",
            mapOf(1 to targetUid, 2 to accId)
        ) != null
    }

    suspend fun fetchClanInfoLive(
        clanId: String,
        region: String,
        authCandidates: List<AccountCredentials>,
        force: Boolean = false
    ): ClanInfoUiState {
        val cid = clanId.trim()
        val cidNum = cid.toLongOrNull() ?: return ClanInfoUiState(ok = false, clanId = cid, clanName = "Guild $cid")
        val nowMs = System.currentTimeMillis()
        val nowSec = nowMs / 1000L

        if (!force) {
            clanCache[cid]?.let { (ts, data) ->
                if (nowMs - ts < 4_000L) return data
            }
        }

        val ch = storage.getClanHistory(cid)
        var infoParsed: ClanInfoUiState? = null
        val memberGloryMap = LinkedHashMap<String, Long>()
        var syncOk = false

        val reqProto = CryptoProto.createProto(mapOf(1 to cidNum, 2 to 1))
        val payload = CryptoProto.aesEncrypt(reqProto)

        withContext(Dispatchers.IO) {
            for (cand in authCandidates.take(4)) {
                if (cand.token.isBlank()) continue
                val baseUrl = Constants.normalizeServerUrl(cand.serverUrl, cand.region.ifBlank { region })
                val srvTs = if (cand.serverTime > 0L) cand.serverTime else nowSec
                val rel = cand.releaseVersion.ifBlank { Constants.FALLBACK_RELEASE_VERSION }
                try {
                    val reqMain = Request.Builder()
                        .url("${baseUrl.trimEnd('/')}/GetClanMainPageInfo")
                        .header("User-Agent", Constants.UNITY_USER_AGENT)
                        .header("Accept", "*/*")
                        .header("Authorization", "Bearer ${cand.token}")
                        .header("X-GA", "v1 1")
                        .header("X-GA-SV", srvTs.toString())
                        .header("ReleaseVersion", rel)
                        .header("X-Unity-Version", Constants.UNITY_VERSION)
                        .post(payload.toRequestBody(formMediaType))
                        .build()
                    networkOptimizer.fastHttpClient.newCall(reqMain).execute().use { resp ->
                        val bytes = resp.body?.bytes()
                        if (resp.isSuccessful && bytes != null && bytes.size >= 10) {
                            val parsed = extractGuildMainInfo(bytes, cid, region)
                            if (parsed != null) {
                                infoParsed = parsed.first
                                memberGloryMap.putAll(parsed.second)
                                syncOk = true
                            }
                        }
                    }

                    val reqMembers = Request.Builder()
                        .url("${baseUrl.trimEnd('/')}/GetClanMembers")
                        .header("User-Agent", Constants.UNITY_USER_AGENT)
                        .header("Accept", "*/*")
                        .header("Authorization", "Bearer ${cand.token}")
                        .header("X-GA", "v1 1")
                        .header("X-GA-SV", srvTs.toString())
                        .header("ReleaseVersion", rel)
                        .header("X-Unity-Version", Constants.UNITY_VERSION)
                        .post(payload.toRequestBody(formMediaType))
                        .build()
                    networkOptimizer.fastHttpClient.newCall(reqMembers).execute().use { resp ->
                        val bytes = resp.body?.bytes()
                        if (resp.isSuccessful && bytes != null && bytes.size >= 6) {
                            val mMap = extractMemberGlory(bytes)
                            if (mMap.isNotEmpty()) {
                                memberGloryMap.putAll(mMap)
                                syncOk = true
                            }
                        }
                    }
                    if (syncOk) break
                } catch (_: Exception) {
                }
            }
        }

        val resolvedInfo = infoParsed ?: ch.lastInfo ?: ClanInfoUiState(
            ok = true,
            clanId = cid,
            clanName = "Guild $cid",
            region = region.uppercase().ifBlank { "BD" }
        )

        val curTotal = resolvedInfo.totalGlory
        val curWeekly = resolvedInfo.weeklyGlory

        var initTotal = ch.initialTotalGlory
        var initWeekly = ch.initialWeeklyGlory
        var lockedWeekly = ch.weeklyBaselineLocked

        if (syncOk && (curTotal > 0L || curWeekly > 0L)) {
            if (initTotal == 0L && curTotal > 0L) initTotal = curTotal
            if (!lockedWeekly) {
                initWeekly = resolveWeeklyBaseline(ch, curTotal, curWeekly)
                lockedWeekly = true
            } else if (curWeekly > 0L && initWeekly > 0L && curWeekly < initWeekly) {
                initWeekly = curWeekly
            }
        } else {
            initWeekly = resolveWeeklyBaseline(ch, curTotal, curWeekly)
        }

        val totalGained = if (initTotal > 0L) (curTotal - initTotal).coerceAtLeast(0L) else 0L
        val weeklyGained = if (lockedWeekly || initWeekly > 0L || (initTotal > 0L && curTotal >= initTotal)) {
            (curWeekly - initWeekly).coerceAtLeast(0L)
        } else 0L

        val pts = ch.history.toMutableList()
        val lastPt = pts.lastOrNull()
        val shouldAppend = (syncOk || curTotal > 0L || curWeekly > 0L) && (
            lastPt == null ||
                (nowSec - lastPt.timestampSec) >= 45L ||
                lastPt.weeklyGlory != curWeekly ||
                lastPt.totalGlory != curTotal
            )
        if (shouldAppend) {
            val hm = SimpleDateFormat("HH:mm", Locale.US).format(Date(nowMs))
            pts.add(ClanHistoryPoint(nowSec, hm, curTotal, curWeekly, weeklyGained, totalGained))
            while (pts.size > 40) pts.removeAt(0)
        }

        val mergedMembers = ch.memberGlory.toMutableMap().apply { putAll(memberGloryMap) }
        val mergedInitMembers = ch.initialMemberGlory.toMutableMap()
        mergedMembers.forEach { (k, v) ->
            if (!mergedInitMembers.containsKey(k) || (v > 0L && (mergedInitMembers[k] ?: 0L) == 0L)) {
                mergedInitMembers[k] = v
            }
        }

        val finalState = resolvedInfo.copy(
            ok = true,
            initialTotalGlory = initTotal,
            initialWeeklyGlory = initWeekly,
            totalGained = totalGained,
            weeklyGained = weeklyGained,
            syncOk = syncOk || ch.lastSyncOk,
            updatedAtSec = if (syncOk) nowSec else ch.lastSyncAtSec,
            memberGlory = mergedMembers,
            history = pts
        )

        storage.saveClanHistory(
            StoredClanHistory(
                clanId = cid,
                initialTotalGlory = initTotal,
                initialWeeklyGlory = initWeekly,
                weeklyBaselineLocked = lockedWeekly,
                startedAtSec = ch.startedAtSec,
                lastSyncOk = syncOk || ch.lastSyncOk,
                lastSyncAtSec = if (syncOk) nowSec else ch.lastSyncAtSec,
                lastInfo = if (syncOk || ch.lastInfo == null || curTotal > 0L || curWeekly > 0L) finalState else ch.lastInfo,
                memberGlory = mergedMembers,
                initialMemberGlory = mergedInitMembers,
                history = pts
            )
        )

        val cacheTs = if (syncOk) nowMs else (nowMs - 8000L)
        clanCache[cid] = cacheTs to finalState
        return finalState
    }

    private fun resolveWeeklyBaseline(ch: StoredClanHistory, curTotal: Long, curWeekly: Long): Long {
        if (ch.weeklyBaselineLocked && ch.initialWeeklyGlory > 0L) {
            return ch.initialWeeklyGlory
        }
        val storedInitW = ch.initialWeeklyGlory
        val firstPtW = ch.history.firstOrNull()?.weeklyGlory ?: 0L
        val baseline = when {
            storedInitW > 0L -> storedInitW
            firstPtW > 0L -> firstPtW
            else -> curWeekly
        }
        return if (curWeekly in 1L until baseline) curWeekly else baseline
    }

    private fun extractGuildMainInfo(
        rawBytes: ByteArray,
        clanId: String,
        regionFallback: String
    ): Pair<ClanInfoUiState, Map<String, Long>>? {
        for (off in intArrayOf(0, 64, 48, 32, 80, 16, 8, 96, 128)) {
            if (off >= rawBytes.size) continue
            val slice = rawBytes.copyOfRange(off, rawBytes.size)
            val top = CryptoProto.decodeRawFieldsMulti(slice)
            val clanBytes = CryptoProto.getFirstBytes(top, 1) ?: continue
            val ci = CryptoProto.decodeRawFieldsMulti(clanBytes)
            val name = CryptoProto.getFirstString(ci, 2)?.trim().orEmpty()
            val cidParsed = CryptoProto.getFirstVarint(ci, 1) ?: 0L
            val lv = (CryptoProto.getFirstVarint(ci, 5) ?: 0L).toInt()
            if (name.isEmpty() && cidParsed == 0L && lv == 0) continue

            val memberMap = extractMemberGlory(slice)
            val state = ClanInfoUiState(
                ok = true,
                clanId = clanId,
                clanName = name.ifEmpty { "Guild $clanId" },
                captainUid = CryptoProto.getFirstVarint(ci, 4) ?: 0L,
                level = lv.coerceAtLeast(1),
                capacity = (CryptoProto.getFirstVarint(ci, 6) ?: 55L).toInt(),
                memberCount = (CryptoProto.getFirstVarint(ci, 7) ?: 0L).toInt(),
                slogan = CryptoProto.getFirstString(ci, 12)?.trim().orEmpty(),
                region = CryptoProto.getFirstString(ci, 13)?.trim()?.uppercase()?.ifEmpty { null }
                    ?: regionFallback.uppercase(),
                honorPoints = CryptoProto.getFirstVarint(ci, 39) ?: 0L,
                totalGlory = CryptoProto.getFirstVarint(ci, 36) ?: 0L,
                weeklyGlory = CryptoProto.getFirstVarint(ci, 37) ?: 0L,
                syncOk = true,
                updatedAtSec = System.currentTimeMillis() / 1000L
            )
            return state to memberMap
        }
        return null
    }

    private fun extractMemberGlory(rawBytes: ByteArray): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        for (off in intArrayOf(0, 64, 48, 32, 80, 16, 8)) {
            if (off >= rawBytes.size) continue
            val slice = rawBytes.copyOfRange(off, rawBytes.size)
            val top = CryptoProto.decodeRawFieldsMulti(slice)
            val members = top[2] ?: continue
            for (rf in members) {
                val mBytes = (rf as? CryptoProto.RawField.Bytes)?.value ?: continue
                val mFields = CryptoProto.decodeRawFieldsMulti(mBytes)
                val baseBytes = CryptoProto.getFirstBytes(mFields, 1) ?: continue
                val baseFields = CryptoProto.decodeRawFieldsMulti(baseBytes)
                val uid = CryptoProto.getFirstVarint(baseFields, 1) ?: continue
                if (uid <= 0L) continue
                val wAct = CryptoProto.getFirstVarint(mFields, 10) ?: 0L
                val tAct = CryptoProto.getFirstVarint(mFields, 11) ?: 0L
                val contrib = CryptoProto.getFirstVarint(mFields, 13) ?: 0L
                val gloryVal = if (wAct > 0L) wAct else if (tAct > 0L) tAct else contrib
                out[uid.toString()] = gloryVal
            }
            if (out.isNotEmpty()) break
        }
        return out
    }
}
