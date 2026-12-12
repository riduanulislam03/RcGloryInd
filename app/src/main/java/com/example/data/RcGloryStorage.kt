package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.BoostConfig
import com.example.core.Constants
import com.example.core.CryptoProto.hexToBytes
import com.example.core.CryptoProto.toHex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

private val Context.boostDataStore by preferencesDataStore(name = "rc_glory_prefs")

data class StoredClanHistory(
    val clanId: String,
    val initialTotalGlory: Long = 0L,
    val initialWeeklyGlory: Long = 0L,
    val weeklyBaselineLocked: Boolean = false,
    val startedAtSec: Long = System.currentTimeMillis() / 1000L,
    val lastSyncOk: Boolean = false,
    val lastSyncAtSec: Long = 0L,
    val lastInfo: ClanInfoUiState? = null,
    val memberGlory: Map<String, Long> = emptyMap(),
    val initialMemberGlory: Map<String, Long> = emptyMap(),
    val history: List<ClanHistoryPoint> = emptyList()
)

data class BotMatchStats(
    val startedMatches: Int = 0,
    val completedMatches: Int = 0,
    val lastKnownGlory: Long = 0L,
    val level: Int = 1,
    val exp: Long = 0L,
    val likes: Int = 0
)

class RcGloryStorage(context: Context) {

    private val appContext = context.applicationContext
    private val dataDir = File(appContext.filesDir, "rc_glory_data").apply { mkdirs() }
    private val teamsDir = File(dataDir, "teams").apply { mkdirs() }
    private val accountsFile = File(dataDir, "accounts.json")
    private val tokenCacheFile = File(dataDir, "token_cache.json")
    private val clanHistoryFile = File(dataDir, "clan_history.json")
    private val gloryFile = File(dataDir, "glory.json")
    private val botStatsFile = File(dataDir, "bot_stats.json")

    private val ioExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + ioExceptionHandler)

    private val teamsMutex = Mutex()
    private val accountsMutex = Mutex()
    private val tokenMutex = Mutex()
    private val setMutex = Mutex()
    private val historyMutex = Mutex()
    private val gloryMutex = Mutex()
    private val botStatsMutex = Mutex()

    // In-memory hot-path caches + dirty flags flushed asynchronously to disk
    private val tokenCacheLoaded = AtomicBoolean(false)
    private val tokenCacheMap = ConcurrentHashMap<String, AccountCredentials>()
    private val tokenCacheDirty = AtomicBoolean(false)

    private val stateSetsCache = ConcurrentHashMap<String, MutableSet<String>>()

    private val gloryLoaded = AtomicBoolean(false)
    private val totalGloryCache = AtomicLong(0L)
    private val gloryDirty = AtomicBoolean(false)

    private val botStatsLoaded = AtomicBoolean(false)
    private val botStatsCache = ConcurrentHashMap<String, BotMatchStats>()
    private val botStatsDirty = AtomicBoolean(false)

    private val clanHistoryCache = ConcurrentHashMap<String, StoredClanHistory>()
    private val clanHistoryLoaded = AtomicBoolean(false)

    init {
        ioScope.launch {
            while (isActive) {
                delay(3_000L)
                flushDirtyCaches()
            }
        }
    }

    private suspend fun flushDirtyCaches() {
        if (gloryDirty.compareAndSet(true, false)) {
            runCatching {
                gloryMutex.withLock {
                    writeAtomically(gloryFile, JSONObject().apply { put("total", totalGloryCache.get()) }.toString())
                }
            }
        }
        if (botStatsDirty.compareAndSet(true, false)) {
            runCatching {
                botStatsMutex.withLock {
                    val root = JSONObject()
                    botStatsCache.forEach { (id, st) ->
                        root.put(id, JSONObject().apply {
                            put("started", st.startedMatches)
                            put("completed", st.completedMatches)
                            put("glory", st.lastKnownGlory)
                            put("level", st.level)
                            put("exp", st.exp)
                            put("likes", st.likes)
                        })
                    }
                    writeAtomically(botStatsFile, root.toString())
                }
            }
        }
        if (tokenCacheDirty.compareAndSet(true, false)) {
            runCatching {
                tokenMutex.withLock {
                    writeTokenCacheMapUnsafe()
                }
            }
        }
    }

    private object PrefKeys {
        val BOOST_ENABLED = booleanPreferencesKey("boost_enabled")
        val DOH_ENABLED = booleanPreferencesKey("doh_enabled")
        val TCP_NODELAY = booleanPreferencesKey("tcp_nodelay")
        val UDP_LARGE_BUF = booleanPreferencesKey("udp_large_buf")
        val WAKE_WIFI_LOCK = booleanPreferencesKey("wake_wifi_lock")
    }

    suspend fun loadBoostConfig(): BoostConfig {
        return try {
            val prefs = appContext.boostDataStore.data.first()
            BoostConfig(
                boostEnabled = prefs[PrefKeys.BOOST_ENABLED] ?: true,
                dohEnabled = prefs[PrefKeys.DOH_ENABLED] ?: true,
                tcpNoDelayEnabled = prefs[PrefKeys.TCP_NODELAY] ?: true,
                udpLargeBufferEnabled = prefs[PrefKeys.UDP_LARGE_BUF] ?: true,
                wakeAndWifiLockEnabled = prefs[PrefKeys.WAKE_WIFI_LOCK] ?: true
            )
        } catch (_: Exception) {
            BoostConfig()
        }
    }

    suspend fun saveBoostConfig(config: BoostConfig) {
        try {
            appContext.boostDataStore.edit { prefs ->
                prefs[PrefKeys.BOOST_ENABLED] = config.boostEnabled
                prefs[PrefKeys.DOH_ENABLED] = config.dohEnabled
                prefs[PrefKeys.TCP_NODELAY] = config.tcpNoDelayEnabled
                prefs[PrefKeys.UDP_LARGE_BUF] = config.udpLargeBufferEnabled
                prefs[PrefKeys.WAKE_WIFI_LOCK] = config.wakeAndWifiLockEnabled
            }
        } catch (_: Exception) {
        }
    }

    private fun writeAtomically(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.${System.nanoTime()}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    // --- Team Groups (Squads) ---

    suspend fun loadTeamGroups(): List<StoredTeamGroup> = teamsMutex.withLock {
        val list = ArrayList<StoredTeamGroup>()
        val files = teamsDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedBy { it.name } ?: return@withLock emptyList()
        for (file in files) {
            try {
                val obj = JSONObject(file.readText(Charsets.UTF_8))
                val gid = obj.optString("group_id").ifBlank {
                    file.name.removePrefix("group_").removeSuffix(".json")
                }
                val clanId = obj.optString("clan_id")
                val region = obj.optString("region", "BD").uppercase()
                val createdAt = obj.optLong("created_at", System.currentTimeMillis() / 1000L)
                val accArr = obj.optJSONArray("accounts") ?: JSONArray()
                val accounts = ArrayList<StoredTeamAccount>(accArr.length())
                for (i in 0 until accArr.length()) {
                    val a = accArr.optJSONObject(i) ?: continue
                    val uid = a.optString("uid")
                    val accId = a.optString("account_id").ifBlank { uid }
                    accounts.add(
                        StoredTeamAccount(
                            uid = uid,
                            password = a.optString("password"),
                            accountId = accId,
                            nickname = a.optString("name", a.optString("nickname", uid)),
                            level = a.optInt("level", 1),
                            exp = a.optLong("exp", 0L),
                            likes = a.optInt("likes", 0),
                            jwtToken = a.optString("jwt_token"),
                            serverUrl = a.optString("server_url"),
                            functionalAddrs = a.optString("functional_addrs"),
                            informationalAddrs = a.optString("informational_addrs"),
                            serverTime = a.optLong("server_time", 0L),
                            aesAkHex = a.optString("aes_ak"),
                            ivIHex = a.optString("iv_i")
                        )
                    )
                }
                if (accounts.isNotEmpty()) {
                    list.add(
                        StoredTeamGroup(
                            groupId = gid,
                            clanId = clanId,
                            region = region,
                            createdAt = createdAt,
                            accounts = accounts
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }
        list.sortedByDescending { it.createdAt }
    }

    suspend fun saveTeamGroup(group: StoredTeamGroup) = teamsMutex.withLock {
        val obj = JSONObject().apply {
            put("group_id", group.groupId)
            put("clan_id", group.clanId)
            put("region", group.region.uppercase())
            put("created_at", group.createdAt)
            val arr = JSONArray()
            for (a in group.accounts) {
                arr.put(JSONObject().apply {
                    put("uid", a.uid)
                    put("password", a.password)
                    put("account_id", a.accountId)
                    put("name", a.nickname)
                    put("level", a.level)
                    put("exp", a.exp)
                    put("likes", a.likes)
                    put("jwt_token", a.jwtToken)
                    put("server_url", a.serverUrl)
                    put("functional_addrs", a.functionalAddrs)
                    put("informational_addrs", a.informationalAddrs)
                    put("server_time", a.serverTime)
                    put("aes_ak", a.aesAkHex)
                    put("iv_i", a.ivIHex)
                })
            }
            put("accounts", arr)
        }
        val file = File(teamsDir, "group_${group.groupId}.json")
        writeAtomically(file, obj.toString(2))
    }

    suspend fun deleteTeamGroup(groupId: String) = teamsMutex.withLock {
        val file = File(teamsDir, "group_${groupId}.json")
        if (file.exists()) file.delete()
    }

    // --- Generated Accounts Registry ---

    suspend fun appendAccounts(entries: List<AccountCredentials>) = accountsMutex.withLock {
        val existing = if (accountsFile.exists()) {
            try {
                JSONArray(accountsFile.readText(Charsets.UTF_8))
            } catch (_: Exception) {
                JSONArray()
            }
        } else JSONArray()

        val seenUids = HashSet<String>()
        for (i in 0 until existing.length()) {
            existing.optJSONObject(i)?.optString("uid")?.let { seenUids.add(it) }
        }
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        for (e in entries) {
            if (e.uid in seenUids) continue
            seenUids.add(e.uid)
            existing.put(JSONObject().apply {
                put("uid", e.uid)
                put("password", e.password)
                put("account_id", e.accountId)
                put("name", e.nickname)
                put("region", e.region)
                put("jwt_token", e.token)
                put("server_url", e.serverUrl)
                put("functional_addrs", e.functionalAddrs)
                put("informational_addrs", e.informationalAddrs)
                put("access_token", e.accessToken)
                put("server_time", e.serverTime)
                put("aes_ak", e.aesAk.toHex())
                put("iv_i", e.ivI.toHex())
                put("level", e.level)
                put("exp", e.exp)
                put("date_created", df.format(Date(e.cachedAtMs)))
            })
        }
        writeAtomically(accountsFile, existing.toString(2))
    }

    // --- Token Cache (Memory-first + Coalesced Disk Persistence) ---

    private suspend fun ensureTokenCacheLoaded() {
        if (tokenCacheLoaded.get()) return
        tokenMutex.withLock {
            if (tokenCacheLoaded.get()) return@withLock
            if (tokenCacheFile.exists()) {
                runCatching {
                    val root = JSONObject(tokenCacheFile.readText(Charsets.UTF_8))
                    root.keys().forEach { k ->
                        val obj = root.optJSONObject(k) ?: return@forEach
                        val tok = obj.optString("token")
                        if (tok.isNotBlank()) {
                            val akHex = obj.optString("aes_ak_hex")
                            val ivHex = obj.optString("iv_i_hex")
                            val creds = AccountCredentials(
                                uid = obj.optString("auth_uid", k),
                                password = obj.optString("password"),
                                accountId = obj.optString("account_id", k),
                                nickname = obj.optString("nickname", k),
                                region = obj.optString("region", "BD"),
                                level = obj.optInt("level", 1),
                                exp = obj.optLong("exp", 0L),
                                likes = obj.optInt("likes", 0),
                                openId = obj.optString("open_id"),
                                accessToken = obj.optString("access_token"),
                                token = tok,
                                serverTime = obj.optLong("server_time", System.currentTimeMillis() / 1000L),
                                aesAk = if (akHex.length >= 32) akHex.hexToBytes() else Constants.AES_KEY,
                                ivI = if (ivHex.length >= 32) ivHex.hexToBytes() else Constants.AES_IV,
                                functionalAddrs = obj.optString("functional_addrs", Constants.DEFAULT_FUNCTIONAL_ADDR),
                                informationalAddrs = obj.optString("informational_addrs", Constants.DEFAULT_INFO_ADDR),
                                releaseVersion = obj.optString("release_version", Constants.FALLBACK_RELEASE_VERSION),
                                clientVersion = obj.optString("client_version", Constants.FALLBACK_CLIENT_VERSION),
                                serverUrl = obj.optString("server_url"),
                                cachedAtMs = obj.optLong("cached_at_ms", 0L)
                            )
                            tokenCacheMap[k] = creds
                        }
                    }
                }
            }
            tokenCacheLoaded.set(true)
        }
    }

    private fun writeTokenCacheMapUnsafe() {
        val root = JSONObject()
        tokenCacheMap.forEach { (k, creds) ->
            val obj = JSONObject().apply {
                put("auth_uid", creds.uid)
                put("password", creds.password)
                put("account_id", creds.accountId)
                put("nickname", creds.nickname)
                put("region", creds.region)
                put("level", creds.level)
                put("exp", creds.exp)
                put("likes", creds.likes)
                put("open_id", creds.openId)
                put("access_token", creds.accessToken)
                put("token", creds.token)
                put("server_time", creds.serverTime)
                put("aes_ak_hex", creds.aesAk.toHex())
                put("iv_i_hex", creds.ivI.toHex())
                put("functional_addrs", creds.functionalAddrs)
                put("informational_addrs", creds.informationalAddrs)
                put("release_version", creds.releaseVersion)
                put("client_version", creds.clientVersion)
                put("server_url", creds.serverUrl)
                put("cached_at_ms", creds.cachedAtMs)
            }
            root.put(k, obj)
        }
        writeAtomically(tokenCacheFile, root.toString())
    }

    suspend fun getValidCachedToken(uidOrAccId: String, ttlSec: Long = Constants.TOKEN_CACHE_TTL_SEC): AccountCredentials? {
        ensureTokenCacheLoaded()
        val creds = tokenCacheMap[uidOrAccId] ?: return null
        if (System.currentTimeMillis() - creds.cachedAtMs > ttlSec * 1000L) return null
        if (creds.token.isBlank()) return null
        return creds
    }

    suspend fun getCachedTokenIgnoringTtl(uidOrAccId: String): AccountCredentials? {
        ensureTokenCacheLoaded()
        return tokenCacheMap[uidOrAccId]
    }

    suspend fun saveCachedToken(creds: AccountCredentials) {
        ensureTokenCacheLoaded()
        if (creds.uid.isNotBlank()) tokenCacheMap[creds.uid] = creds
        if (creds.accountId.isNotBlank()) tokenCacheMap[creds.accountId] = creds
        tokenCacheDirty.set(true)
    }

    suspend fun invalidateToken(vararg keys: String) {
        ensureTokenCacheLoaded()
        var changed = false
        for (k in keys) {
            if (k.isNotBlank() && tokenCacheMap.remove(k) != null) {
                changed = true
            }
        }
        if (changed) tokenCacheDirty.set(true)
    }

    // --- One-time state sets (clan join, equip, bio) ---

    private suspend fun getOrLoadStateSet(fileName: String): MutableSet<String> {
        stateSetsCache[fileName]?.let { return it }
        return setMutex.withLock {
            stateSetsCache[fileName]?.let { return@withLock it }
            val set = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
            val file = File(dataDir, fileName)
            if (file.exists()) {
                runCatching {
                    val arr = JSONArray(file.readText(Charsets.UTF_8))
                    for (i in 0 until arr.length()) {
                        set.add(arr.optString(i))
                    }
                }
            }
            stateSetsCache[fileName] = set
            set
        }
    }

    suspend fun isInStateSet(fileName: String, key: String): Boolean {
        val set = getOrLoadStateSet(fileName)
        return key in set
    }

    suspend fun addToStateSet(fileName: String, key: String) {
        val set = getOrLoadStateSet(fileName)
        if (!set.add(key)) return
        setMutex.withLock {
            val file = File(dataDir, fileName)
            val arr = JSONArray()
            synchronized(set) {
                set.sorted().forEach { arr.put(it) }
            }
            writeAtomically(file, arr.toString(2))
        }
    }

    // --- Clan History & Weekly Baselines ---

    private fun ensureClanHistoryLoadedUnsafe() {
        if (clanHistoryLoaded.get()) return
        if (clanHistoryFile.exists()) {
            runCatching {
                val root = JSONObject(clanHistoryFile.readText(Charsets.UTF_8))
                root.keys().forEach { cid ->
                    val obj = root.optJSONObject(cid) ?: return@forEach
                    clanHistoryCache[cid] = parseStoredClanHistory(cid, obj)
                }
            }
        }
        clanHistoryLoaded.set(true)
    }

    suspend fun getClanHistory(clanId: String): StoredClanHistory = historyMutex.withLock {
        ensureClanHistoryLoadedUnsafe()
        clanHistoryCache[clanId] ?: StoredClanHistory(clanId = clanId)
    }

    suspend fun saveClanHistory(entry: StoredClanHistory) = historyMutex.withLock {
        ensureClanHistoryLoadedUnsafe()
        clanHistoryCache[entry.clanId] = entry
        val root = JSONObject()
        clanHistoryCache.forEach { (cid, h) ->
            root.put(cid, serializeStoredClanHistory(h))
        }
        writeAtomically(clanHistoryFile, root.toString())
    }

    private fun parseStoredClanHistory(cid: String, obj: JSONObject): StoredClanHistory {
        val liObj = obj.optJSONObject("last_info")
        val lastInfo = liObj?.let {
            ClanInfoUiState(
                ok = true,
                clanId = cid,
                clanName = it.optString("clan_name", "Guild $cid"),
                captainUid = it.optLong("captain_uid", 0L),
                level = it.optInt("level", 1),
                capacity = it.optInt("capacity", 55),
                memberCount = it.optInt("member_count", 0),
                slogan = it.optString("slogan", ""),
                region = it.optString("region", "BD"),
                honorPoints = it.optLong("honor_points", 0L),
                totalGlory = it.optLong("total_glory", 0L),
                weeklyGlory = it.optLong("weekly_glory", 0L),
                syncOk = obj.optBoolean("last_sync_ok", false),
                updatedAtSec = obj.optLong("last_sync_at", 0L)
            )
        }
        val mg = LinkedHashMap<String, Long>()
        obj.optJSONObject("member_glory")?.let { mgObj ->
            mgObj.keys().forEach { k -> mg[k] = mgObj.optLong(k, 0L) }
        }
        val img = LinkedHashMap<String, Long>()
        obj.optJSONObject("initial_member_glory")?.let { mgObj ->
            mgObj.keys().forEach { k -> img[k] = mgObj.optLong(k, 0L) }
        }
        val pts = ArrayList<ClanHistoryPoint>()
        obj.optJSONArray("history")?.let { arr ->
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                pts.add(
                    ClanHistoryPoint(
                        timestampSec = p.optLong("t", 0L),
                        timeLabel = p.optString("time", ""),
                        totalGlory = p.optLong("total_glory", 0L),
                        weeklyGlory = p.optLong("weekly_glory", 0L),
                        weeklyGained = p.optLong("weekly_gained", 0L),
                        totalGained = p.optLong("total_gained", 0L)
                    )
                )
            }
        }
        return StoredClanHistory(
            clanId = cid,
            initialTotalGlory = obj.optLong("initial_total_glory", 0L),
            initialWeeklyGlory = obj.optLong("initial_weekly_glory", 0L),
            weeklyBaselineLocked = obj.optBoolean("weekly_baseline_locked", false),
            startedAtSec = obj.optLong("started_at", System.currentTimeMillis() / 1000L),
            lastSyncOk = obj.optBoolean("last_sync_ok", false),
            lastSyncAtSec = obj.optLong("last_sync_at", 0L),
            lastInfo = lastInfo,
            memberGlory = mg,
            initialMemberGlory = img,
            history = pts
        )
    }

    private fun serializeStoredClanHistory(entry: StoredClanHistory): JSONObject {
        val obj = JSONObject()
        obj.put("initial_total_glory", entry.initialTotalGlory)
        obj.put("initial_weekly_glory", entry.initialWeeklyGlory)
        obj.put("weekly_baseline_locked", entry.weeklyBaselineLocked)
        obj.put("started_at", entry.startedAtSec)
        obj.put("last_sync_ok", entry.lastSyncOk)
        obj.put("last_sync_at", entry.lastSyncAtSec)
        entry.lastInfo?.let { li ->
            obj.put("last_info", JSONObject().apply {
                put("clan_id", li.clanId)
                put("clan_name", li.clanName)
                put("captain_uid", li.captainUid)
                put("level", li.level)
                put("capacity", li.capacity)
                put("member_count", li.memberCount)
                put("slogan", li.slogan)
                put("region", li.region)
                put("honor_points", li.honorPoints)
                put("total_glory", li.totalGlory)
                put("weekly_glory", li.weeklyGlory)
            })
        }
        val mgObj = JSONObject()
        entry.memberGlory.forEach { (k, v) -> mgObj.put(k, v) }
        obj.put("member_glory", mgObj)

        val imgObj = JSONObject()
        entry.initialMemberGlory.forEach { (k, v) -> imgObj.put(k, v) }
        obj.put("initial_member_glory", imgObj)

        val hArr = JSONArray()
        entry.history.forEach { pt ->
            hArr.put(JSONObject().apply {
                put("t", pt.timestampSec)
                put("time", pt.timeLabel)
                put("total_glory", pt.totalGlory)
                put("weekly_glory", pt.weeklyGlory)
                put("weekly_gained", pt.weeklyGained)
                put("total_gained", pt.totalGained)
            })
        }
        obj.put("history", hArr)
        return obj
    }

    // --- Total Glory Counter ---

    suspend fun loadTotalGlory(): Long {
        if (gloryLoaded.get()) return totalGloryCache.get()
        return gloryMutex.withLock {
            if (!gloryLoaded.get()) {
                val loaded = if (gloryFile.exists()) {
                    try {
                        JSONObject(gloryFile.readText(Charsets.UTF_8)).optLong("total", 0L)
                    } catch (_: Exception) {
                        0L
                    }
                } else 0L
                totalGloryCache.set(loaded)
                gloryLoaded.set(true)
            }
            totalGloryCache.get()
        }
    }

    suspend fun addGlory(delta: Long): Long {
        if (!gloryLoaded.get()) loadTotalGlory()
        val next = totalGloryCache.addAndGet(delta).coerceAtLeast(0L)
        gloryDirty.set(true)
        return next
    }

    // --- Per-Bot Match Stats ---

    suspend fun loadAllBotStats(): Map<String, BotMatchStats> {
        if (botStatsLoaded.get()) return HashMap(botStatsCache)
        return botStatsMutex.withLock {
            if (!botStatsLoaded.get()) {
                if (botStatsFile.exists()) {
                    runCatching {
                        val root = JSONObject(botStatsFile.readText(Charsets.UTF_8))
                        root.keys().forEach { k ->
                            val obj = root.optJSONObject(k) ?: return@forEach
                            botStatsCache[k] = BotMatchStats(
                                startedMatches = obj.optInt("started", 0),
                                completedMatches = obj.optInt("completed", 0),
                                lastKnownGlory = obj.optLong("glory", 0L),
                                level = obj.optInt("level", 1),
                                exp = obj.optLong("exp", 0L),
                                likes = obj.optInt("likes", 0)
                            )
                        }
                    }
                }
                botStatsLoaded.set(true)
            }
            HashMap(botStatsCache)
        }
    }

    suspend fun saveBotStats(accountId: String, stats: BotMatchStats) {
        if (accountId.isBlank()) return
        if (!botStatsLoaded.get()) loadAllBotStats()
        botStatsCache[accountId] = stats
        botStatsDirty.set(true)
    }
}
