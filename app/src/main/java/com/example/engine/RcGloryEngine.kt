package com.example.engine

import android.os.Process
import com.example.core.BoostConfig
import com.example.core.Constants
import com.example.core.CryptoProto
import com.example.core.CryptoProto.hexToBytes
import com.example.core.CryptoProto.toHex
import com.example.core.NetworkOptimizer
import com.example.data.AccountCredentials
import com.example.data.BotActivityEvent
import com.example.data.BotMatchStats
import com.example.data.BotStatus
import com.example.data.BotUiState
import com.example.data.ClanInfoUiState
import com.example.data.GroupUiState
import com.example.data.LaunchProgressState
import com.example.data.LogEntry
import com.example.data.OverviewStats
import com.example.data.RcGloryStorage
import com.example.data.StoredTeamAccount
import com.example.data.StoredTeamGroup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

private data class PeerConn(
    val uid: String,
    val output: OutputStream,
    val socket: Socket,
    val creds: AccountCredentials,
    val key: ByteArray,
    val iv: ByteArray,
    val connectedAtMs: Long = System.currentTimeMillis()
)

private class TeamState(val groupId: String) {
    val lock = Mutex()
    val membersLock = Mutex()
    val peers = LinkedHashMap<String, PeerConn>()
    val knownUids = LinkedHashSet<String>()
    val members = LinkedHashSet<String>()
    val confirmedMembers = LinkedHashSet<String>()
    val selfAccepted = LinkedHashSet<String>()
    val lastAccept = HashMap<String, Long>()
    @Volatile var leaderUid: String? = null
    @Volatile var fixedLeader: String? = null
    @Volatile var teamCode: String? = null
    @Volatile var searching: Boolean = false
    @Volatile var searchStartedAtMs: Long? = null
    @Volatile var lastMatchFoundAtMs: Long = 0L
    @Volatile var epoch: Int = 0
    @Volatile var consecutiveSearchTimeouts: Int = 0
    @Volatile var allPeersSignal: CompletableDeferred<Unit> = CompletableDeferred()
    @Volatile var allMembersSignal: CompletableDeferred<Unit> = CompletableDeferred()
    @Volatile var teamCodeSignal: CompletableDeferred<Unit> = CompletableDeferred()
}

private class PreparedBotPackets(
    val tokenKey: String,
    val startupBytes: ByteArray,
    val keepAliveBytes: ByteArray,
    val createTeamPkt: ByteArray,
    val teamFreshPkt: ByteArray,
    val readyPkt: ByteArray,
    val startMatchPkt: ByteArray
)

private class BotRuntime(
    val uid: String,
    val authUid: String,
    val groupId: String,
    val clanId: String,
    val region: String,
    @Volatile var nickname: String
) {
    @Volatile var status: BotStatus = BotStatus.CONNECTING
    @Volatile var isPaused: Boolean = false
    @Volatile var level: Int = 1
    @Volatile var exp: Long = 0L
    @Volatile var likes: Int = 0
    val forceFreshLogin = AtomicBoolean(false)
    val consecutiveInstantDrops = AtomicInteger(0)
    val consecutiveAuthFailures = AtomicInteger(0)
    val activeMatches = AtomicInteger(0)
    val startedMatches = AtomicInteger(0)
    val completedMatches = AtomicInteger(0)
    val lastKnownGlory = AtomicLong(0L)
    @Volatile var lastProfileRefreshMs: Long = 0L
    @Volatile var workerJob: Job? = null
    val workerGen = AtomicLong(0L)
    @Volatile var creds: AccountCredentials? = null
    @Volatile var preparedPackets: PreparedBotPackets? = null

    fun ensurePreparedPackets(c: AccountCredentials): PreparedBotPackets {
        val existing = preparedPackets
        if (existing != null && existing.tokenKey == c.token) return existing
        val accIdLong = c.accountId.toLongOrNull() ?: uid.toLongOrNull() ?: 0L
        val clientVer = c.clientVersion.ifBlank {
            if (c.region.equals("IND", ignoreCase = true)) "2.133.21" else Constants.FALLBACK_CLIENT_VERSION
        }
        val startupHex = CryptoProto.buildTcpStartupPacket(
            accountId = accIdLong,
            token = c.token,
            serverTime = c.serverTime,
            key = c.aesAk,
            iv = c.ivI,
            region = c.region,
            typ = "OnLine"
        )
        val built = PreparedBotPackets(
            tokenKey = c.token,
            startupBytes = with(CryptoProto) { startupHex.hexToBytes() },
            keepAliveBytes = CryptoProto.keepAliveBytes(c.region),
            createTeamPkt = CryptoProto.createTeamPacket(
                c.aesAk,
                c.ivI,
                region = region,
                gameVersion = clientVer
            ),
            teamFreshPkt = CryptoProto.teamFreshPacket(accIdLong, c.aesAk, c.ivI, region),
            readyPkt = CryptoProto.readyForGamePacket(accIdLong, c.aesAk, c.ivI, region),
            startMatchPkt = CryptoProto.startMatchTeamPacket(accIdLong, c.aesAk, c.ivI, region)
        )
        preparedPackets = built
        return built
    }
}

private class AsyncSignal {
    private val lock = Any()
    @Volatile private var isSet = false
    private var deferred = CompletableDeferred<Unit>()

    fun set() {
        val toComplete: CompletableDeferred<Unit>
        synchronized(lock) {
            isSet = true
            toComplete = deferred
        }
        toComplete.complete(Unit)
    }

    fun clear() {
        synchronized(lock) {
            isSet = false
            if (deferred.isCompleted) {
                deferred = CompletableDeferred()
            }
        }
    }

    suspend fun await(timeoutMs: Long): Boolean {
        val d = synchronized(lock) {
            if (isSet) return true
            deferred
        }
        return withTimeoutOrNull(timeoutMs) {
            d.await()
            true
        } ?: false
    }
}

private class IndGroupSharedState(@Volatile var leaderAuthUid: String?) {
    val allJoined = AsyncSignal()
    val matchFoundEvent = AsyncSignal()
    val accountIdMap = ConcurrentHashMap<String, Long>()
    val onlineWriters = ConcurrentHashMap<String, OutputStream>()
    val activeSockets = ConcurrentHashMap<String, Socket>()
    val cycleDone = ConcurrentHashMap<Long, AsyncSignal>()
    val seenMatches: MutableSet<Long> = Collections.synchronizedSet(HashSet())
    val queued = AtomicBoolean(false)
    val matchCounter = AtomicInteger(0)
}

private class GroupRuntime(
    val groupId: String,
    val clanId: String,
    val region: String,
    val createdAt: Long,
    @Volatile var storedAccounts: List<StoredTeamAccount>
) {
    val teamState = TeamState(groupId)
    val indState = IndGroupSharedState(storedAccounts.firstOrNull()?.uid)
    val restartMutex = Mutex()
    val accountReplaceMutex = Mutex()
    val lastMatchStartedAtMs = AtomicLong(System.currentTimeMillis())
    val lastWatchdogRecoveryAtMs = AtomicLong(0L)
    @Volatile var isPaused: Boolean = false
    @Volatile var deleted: Boolean = false
}

class RcGloryEngine(
    val networkOptimizer: NetworkOptimizer,
    private val storage: RcGloryStorage,
    private val accountGenerator: AccountGenerator,
    private val clanApi: ClanApiClient,
    private val udpRunner: UdpMatchRunner
) {
    companion object {
        const val MATCH_START_WATCHDOG_MS = 60_000L
        const val WATCHDOG_RECOVERY_COOLDOWN_MS = 35_000L

        fun shouldTriggerMatchWatchdog(
            isPaused: Boolean,
            deleted: Boolean,
            nowMs: Long,
            lastMatchStartedAtMs: Long,
            lastRecoveryAtMs: Long
        ): Boolean {
            if (isPaused || deleted) return false
            if (nowMs - lastMatchStartedAtMs < MATCH_START_WATCHDOG_MS) return false
            if (lastRecoveryAtMs > 0L && nowMs - lastRecoveryAtMs < WATCHDOG_RECOVERY_COOLDOWN_MS) return false
            return true
        }

        fun shouldAbortRunningMatch(groupDeleted: Boolean): Boolean = groupDeleted

        fun shouldStartNewMatch(
            botPaused: Boolean,
            groupPaused: Boolean,
            groupDeleted: Boolean
        ): Boolean = !botPaused && !groupPaused && !groupDeleted
    }

    private val tcpIoThreadSeq = AtomicInteger(0)
    private val tcpIoDispatcher = Executors.newCachedThreadPool { r ->
        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND) }
            r.run()
        }, "rcglory-tcp-io-${tcpIoThreadSeq.incrementAndGet()}").apply {
            isDaemon = true
            priority = (Thread.NORM_PRIORITY + 2).coerceAtMost(Thread.MAX_PRIORITY)
        }
    }.asCoroutineDispatcher()
    private val engineThreadSeq = AtomicInteger(0)
    private val engineDispatcher = ThreadPoolExecutor(
        16,
        128,
        30L,
        TimeUnit.SECONDS,
        LinkedBlockingQueue(2048),
        { r ->
            Thread({
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND) }
                r.run()
            }, "rcglory-engine-${engineThreadSeq.incrementAndGet()}").apply {
                isDaemon = true
                priority = (Thread.NORM_PRIORITY + 2).coerceAtMost(Thread.MAX_PRIORITY)
            }
        },
        ThreadPoolExecutor.CallerRunsPolicy()
    ).apply { allowCoreThreadTimeOut(false) }.asCoroutineDispatcher()
    private val engineExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, t ->
        if (t !is CancellationException) {
            addLog("warn", "[ENGINE] Recovered coroutine error: ${t.message ?: t.javaClass.simpleName}")
        }
    }
    private val engineScope = CoroutineScope(SupervisorJob() + engineDispatcher + engineExceptionHandler)
    private val loginSemaphore = Semaphore(24)
    private val clanSyncMutex = Mutex()
    private val mediaTypeForm = "application/x-www-form-urlencoded".toMediaType()
    @Volatile private var lastForceClanSyncMs = 0L
    private val logIdGen = AtomicLong(0L)
    private val eventIdGen = AtomicLong(0L)
    private val initialized = AtomicBoolean(false)

    private fun currentBotStats(br: BotRuntime, gloryOverride: Long? = null): BotMatchStats = BotMatchStats(
        startedMatches = br.startedMatches.get(),
        completedMatches = br.completedMatches.get(),
        lastKnownGlory = gloryOverride ?: br.lastKnownGlory.get(),
        level = br.level,
        exp = br.exp,
        likes = br.likes
    )

    private fun updateBotStatus(br: BotRuntime, desired: BotStatus) {
        val effective = when {
            br.isPaused -> BotStatus.PAUSED
            br.activeMatches.get() > 0 && desired != BotStatus.PAUSED -> BotStatus.IN_MATCH
            else -> desired
        }
        if (br.status != effective) {
            br.status = effective
            publishSnapshot()
        }
    }

    private suspend fun tryReplaceDeadAccountSlot(
        gr: GroupRuntime,
        br: BotRuntime,
        deadSa: StoredTeamAccount
    ): Boolean {
        if (gr.deleted || br.isPaused || gr.isPaused) return false
        return gr.accountReplaceMutex.withLock {
            if (gr.deleted || br.isPaused || gr.isPaused) return@withLock false
            val stillPresent = gr.storedAccounts.any { it.uid == deadSa.uid }
            if (!stillPresent) return@withLock false

            addLog("warn", "[RECOVER] ${br.uid} failed auth repeatedly -> generating fresh bot slot")
            val freshList = accountGenerator.createGuestAccounts(
                count = 1,
                region = gr.region,
                isCancelled = { gr.deleted || br.isPaused || gr.isPaused },
                onProgress = { _, _, _ -> }
            )
            val fresh = freshList.firstOrNull() ?: return@withLock false

            val newSa = StoredTeamAccount(
                uid = fresh.uid,
                password = fresh.password,
                accountId = fresh.accountId,
                nickname = fresh.nickname,
                level = fresh.level,
                exp = fresh.exp,
                likes = fresh.likes,
                jwtToken = fresh.token,
                serverUrl = fresh.serverUrl,
                functionalAddrs = fresh.functionalAddrs,
                informationalAddrs = fresh.informationalAddrs,
                serverTime = fresh.serverTime,
                aesAkHex = fresh.aesAk.toHex(),
                ivIHex = fresh.ivI.toHex()
            )

            val oldKey = deadSa.accountId.ifBlank { deadSa.uid }
            val newKey = newSa.accountId.ifBlank { newSa.uid }

            val updatedStored = gr.storedAccounts.map { if (it.uid == deadSa.uid) newSa else it }
            gr.storedAccounts = updatedStored
            if (gr.indState.leaderAuthUid == deadSa.uid) {
                gr.indState.leaderAuthUid = updatedStored.firstOrNull()?.uid
            }

            storage.appendAccounts(listOf(fresh))
            storage.saveCachedToken(fresh)
            storage.invalidateToken(oldKey, deadSa.uid)
            storage.saveTeamGroup(
                StoredTeamGroup(
                    groupId = gr.groupId,
                    clanId = gr.clanId,
                    region = gr.region,
                    createdAt = gr.createdAt,
                    accounts = updatedStored
                )
            )

            accountCreds.remove(oldKey)
            accountCreds.remove(deadSa.uid)
            accountCreds[newKey] = fresh
            accountCreds[newSa.uid] = fresh

            val newBr = BotRuntime(
                uid = newKey,
                authUid = newSa.uid,
                groupId = gr.groupId,
                clanId = gr.clanId,
                region = gr.region,
                nickname = fresh.nickname.ifBlank { newKey }
            ).apply {
                level = fresh.level
                exp = fresh.exp
                likes = fresh.likes
                creds = fresh
                startedMatches.set(br.startedMatches.get())
                completedMatches.set(br.completedMatches.get())
                lastKnownGlory.set(br.lastKnownGlory.get())
            }
            botsMap.remove(oldKey)
            botsMap[newKey] = newBr

            addLog("success", "[RECOVER] Replaced dead slot ${deadSa.uid} -> ${newSa.uid} (${newBr.nickname})")
            restartGroup(gr.groupId)
            true
        }
    }

    private val groupsMap = ConcurrentHashMap<String, GroupRuntime>()
    private val botsMap = ConcurrentHashMap<String, BotRuntime>()
    private val accountCreds = ConcurrentHashMap<String, AccountCredentials>()
    private val matchJobsByUid = ConcurrentHashMap<String, MutableList<Job>>()

    private val _groups = MutableStateFlow<List<GroupUiState>>(emptyList())
    val groups: StateFlow<List<GroupUiState>> = _groups.asStateFlow()

    private val _clanInfos = MutableStateFlow<Map<String, ClanInfoUiState>>(emptyMap())
    val clanInfos: StateFlow<Map<String, ClanInfoUiState>> = _clanInfos.asStateFlow()

    private val _launchProgress = MutableStateFlow(LaunchProgressState())
    val launchProgress: StateFlow<LaunchProgressState> = _launchProgress.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val _activityEvents = MutableStateFlow<List<BotActivityEvent>>(emptyList())
    val activityEvents: StateFlow<List<BotActivityEvent>> = _activityEvents.asStateFlow()

    private val _overviewStats = MutableStateFlow(OverviewStats())
    val overviewStats: StateFlow<OverviewStats> = _overviewStats.asStateFlow()

    private val _engineRunning = MutableStateFlow(false)
    val engineRunning: StateFlow<Boolean> = _engineRunning.asStateFlow()

    private val _allPaused = MutableStateFlow(false)
    val allPaused: StateFlow<Boolean> = _allPaused.asStateFlow()

    private val _lastSyncSec = MutableStateFlow(0L)
    val lastSyncSec: StateFlow<Long> = _lastSyncSec.asStateFlow()

    private val _totalMatchesStarted = AtomicLong(0L)
    private val _totalMatchesCompleted = AtomicLong(0L)
    private val _totalGloryEarned = AtomicLong(0L)

    fun addLog(level: String, message: String) {
        val id = logIdGen.incrementAndGet()
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val entry = LogEntry(id, ts, level, message)
        _logs.update { cur ->
            val next = ArrayList<LogEntry>(cur.size + 1)
            next.add(entry)
            next.addAll(cur)
            if (next.size > Constants.MAX_LOG_LINES) next.subList(Constants.MAX_LOG_LINES, next.size).clear()
            next
        }
    }

    private fun addActivityEvent(
        botUid: String,
        botName: String,
        groupId: String,
        clanId: String,
        eventType: String,
        summary: String,
        gloryTotal: Long = 0L,
        timestampSec: Long = System.currentTimeMillis() / 1000L
    ) {
        val id = eventIdGen.incrementAndGet()
        val ev = BotActivityEvent(
            id = id,
            timestampSec = timestampSec,
            botUid = botUid,
            botName = botName,
            groupId = groupId,
            clanId = clanId,
            eventType = eventType,
            summary = summary,
            gloryTotal = gloryTotal
        )
        _activityEvents.update { cur ->
            val next = ArrayList<BotActivityEvent>(cur.size + 1)
            next.add(ev)
            next.addAll(cur)
            if (next.size > 150) next.subList(150, next.size).clear()
            next
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    suspend fun initializeAndAutoload() {
        if (!initialized.compareAndSet(false, true)) return

        val savedBoost = storage.loadBoostConfig()
        networkOptimizer.updateConfig { savedBoost }
        networkOptimizer.acquireLocks()

        val glorySaved = storage.loadTotalGlory()
        _totalGloryEarned.set(glorySaved)

        val savedBotStats = storage.loadAllBotStats()

        addLog("info", "RC Glory Pro local host initialized (VPS Speed Boost ${if (savedBoost.boostEnabled) "ON" else "OFF"})")

        val storedGroups = storage.loadTeamGroups()
        val nowSec = System.currentTimeMillis() / 1000L
        var expiredOnBoot = 0
        for (sg in storedGroups) {
            if ((nowSec - sg.createdAt) >= Constants.GROUP_LIFETIME_SEC) {
                storage.deleteTeamGroup(sg.groupId)
                expiredOnBoot++
                continue
            }
            registerGroupAndStartWorkers(sg, savedBotStats)
        }
        if (expiredOnBoot > 0) {
            addLog("warn", "[AUTO-DELETE] Removed $expiredOnBoot expired squad(s) (>30m lifetime)")
        }
        _engineRunning.value = true
        publishSnapshot()

        // Background loops
        engineScope.launch { uiTickerLoop() }
        engineScope.launch { pingWorkerLoop() }
        engineScope.launch { clanPeriodicSyncLoop() }
        engineScope.launch {
            var lastEpoch = networkOptimizer.networkEpoch.value
            networkOptimizer.networkEpoch.collect { ep ->
                if (ep != lastEpoch) {
                    lastEpoch = ep
                    networkOptimizer.recordReconnect()
                    networkOptimizer.evictAllConnections()
                    addLog("warn", "[NET] Connectivity switched -> rapid squad recovery")
                    groupsMap.values.forEach { g ->
                        if (!g.deleted && !g.isPaused) {
                            if (g.region.equals("IND", ignoreCase = true)) {
                                restartGroup(g.groupId)
                            } else {
                                engineScope.launch { triggerSquadRestart(g.teamState, "Network switched -> instant reconnect") }
                            }
                        }
                    }
                }
            }
        }
    }

    fun updateBoostConfig(transform: (BoostConfig) -> BoostConfig) {
        networkOptimizer.updateConfig(transform)
        val cfg = networkOptimizer.config.value
        if (cfg.boostEnabled && cfg.wakeAndWifiLockEnabled) {
            networkOptimizer.acquireLocks()
        }
        engineScope.launch {
            storage.saveBoostConfig(cfg)
            addLog("info", "[BOOST] Updated -> Master=${cfg.boostEnabled}, DoH=${cfg.dohEnabled}, TCPNoDelay=${cfg.tcpNoDelayEnabled}")
        }
    }

    private suspend fun uiTickerLoop() {
        var tickCount = 0
        while (engineScope.isActive) {
            try {
                tickCount++
                if (tickCount % 15 == 0 && _engineRunning.value && !_allPaused.value) {
                    networkOptimizer.acquireLocks()
                }
                val nowMs = System.currentTimeMillis()
                val nowSec = nowMs / 1000L
                val expiredIds = groupsMap.values
                    .filter { !it.deleted && (nowSec - it.createdAt) >= Constants.GROUP_LIFETIME_SEC }
                    .map { it.groupId }
                for (gid in expiredIds) {
                    addLog("warn", "[AUTO-DELETE] Squad #${gid.takeLast(6)} 30m lifetime completed -> deleted")
                    deleteGroup(gid)
                }
                if (tickCount % 5 == 0 && _engineRunning.value) {
                    groupsMap.values.forEach { g ->
                        if (shouldTriggerMatchWatchdog(
                                isPaused = g.isPaused,
                                deleted = g.deleted,
                                nowMs = nowMs,
                                lastMatchStartedAtMs = g.lastMatchStartedAtMs.get(),
                                lastRecoveryAtMs = g.lastWatchdogRecoveryAtMs.get()
                            )
                        ) {
                            g.lastWatchdogRecoveryAtMs.set(nowMs)
                            g.lastMatchStartedAtMs.set(nowMs)
                            networkOptimizer.evictAllConnections()
                            addLog("warn", "[WATCHDOG] Squad #${g.groupId.takeLast(6)} idle 60s without match -> fresh login & restart")
                            restartGroup(g.groupId)
                        }
                    }
                }
                publishSnapshot()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                addLog("warn", "[TICKER] ${t.message ?: t.javaClass.simpleName}")
            }
            delay(1000L)
        }
    }

    private suspend fun pingWorkerLoop() {
        while (engineScope.isActive) {
            val probeCred = botsMap.values
                .firstOrNull { !it.isPaused && it.creds != null }
                ?.creds
            if (probeCred != null) {
                val nowMs = System.currentTimeMillis()
                val accLong = probeCred.accountId.toLongOrNull() ?: 0L
                val body = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
                    .putLong(accLong)
                    .putLong(nowMs)
                    .array()
                val startNs = System.nanoTime()
                try {
                    val req = Request.Builder()
                        .url(Constants.PING_URL)
                        .header("Accept", "*/*")
                        .header("Accept-Encoding", "deflate, gzip")
                        .header("Authorization", "Bearer ${probeCred.token}")
                        .header("ReleaseVersion", probeCred.releaseVersion)
                        .header("User-Agent", Constants.UNITY_USER_AGENT)
                        .header("X-GA", "v1 1")
                        .header("X-Unity-Version", Constants.UNITY_VERSION)
                        .post(body.toRequestBody(mediaTypeForm))
                        .build()
                    withContext(tcpIoDispatcher) {
                        networkOptimizer.fastHttpClient.newCall(req).execute().use { resp ->
                            val rttMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                            if (resp.isSuccessful || resp.code < 500) {
                                networkOptimizer.recordPingRtt(rttMs)
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            } else {
                val startNs = System.nanoTime()
                try {
                    val req = Request.Builder().url(Constants.PING_URL).get().build()
                    withContext(tcpIoDispatcher) {
                        networkOptimizer.fastHttpClient.newCall(req).execute().use { resp ->
                            val rttMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                            if (resp.isSuccessful || resp.code < 500) {
                                networkOptimizer.recordPingRtt(rttMs)
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
            delay(Constants.PING_INTERVAL_MS)
        }
    }

    private suspend fun clanPeriodicSyncLoop() {
        delay(2500L)
        while (engineScope.isActive) {
            refreshAllClans(force = false)
            delay(12_000L)
        }
    }

    fun refreshAllClansNow() {
        engineScope.launch {
            addLog("info", "[SYNC] Syncing live clan & glory telemetry...")
            refreshAllClans(force = true, minCooldownMs = 1_500L)
            addLog("success", "[SYNC] Guild stats refreshed")
        }
    }

    private suspend fun refreshAllClans(force: Boolean, minCooldownMs: Long = 1_500L) {
        if (!clanSyncMutex.tryLock()) return
        try {
            val now = System.currentTimeMillis()
            if (force && now - lastForceClanSyncMs < minCooldownMs) return
            if (force) lastForceClanSyncMs = now

            val byClan = groupsMap.values.filter { !it.deleted && it.clanId.isNotBlank() }
                .groupBy { it.clanId }
            if (byClan.isEmpty()) return

            for ((cid, grps) in byClan) {
                val reg = grps.firstOrNull()?.region ?: "BD"
                val cands = grps.flatMap { g ->
                    g.storedAccounts.mapNotNull { sa ->
                        botsMap[sa.accountId]?.creds ?: accountCreds[sa.accountId] ?: accountCreds[sa.uid]
                    }
                }
                if (cands.isEmpty()) continue
                val info = clanApi.fetchClanInfoLive(cid, reg, cands, force = force)
                _clanInfos.update { it + (cid to info) }
                _lastSyncSec.value = System.currentTimeMillis() / 1000L

                // Persist any newly observed member glory
                info.memberGlory.forEach { (uidKey, newGlory) ->
                    val br = botsMap[uidKey]
                    if (br != null && newGlory > br.lastKnownGlory.get()) {
                        br.lastKnownGlory.set(newGlory)
                        storage.saveBotStats(br.uid, currentBotStats(br, gloryOverride = newGlory))
                    }
                }
            }
            publishSnapshot()
        } finally {
            clanSyncMutex.unlock()
        }
    }

    fun launchGuildSquads(regionInput: String, clanIdInput: String, squadCountInput: Int) {
        val cid = clanIdInput.trim()
        val reg = regionInput.trim().uppercase().ifEmpty { "BD" }
        val count = squadCountInput.coerceIn(1, Constants.MAX_SQUADS_PER_GUILD)

        if (cid.isBlank() || !cid.all { it.isDigit() }) {
            addLog("error", "Invalid Guild ID: must be numeric")
            return
        }
        if (_launchProgress.value.active) {
            addLog("warn", "A guild launch is already running")
            return
        }

        val currentGuildSquads = groupsMap.values.count { !it.deleted && it.clanId == cid }
        if (currentGuildSquads + count > Constants.MAX_SQUADS_PER_GUILD) {
            val left = (Constants.MAX_SQUADS_PER_GUILD - currentGuildSquads).coerceAtLeast(0)
            addLog("error", "Guild $cid max ${Constants.MAX_SQUADS_PER_GUILD} squads ($left slots left)")
            _launchProgress.value = LaunchProgressState(
                active = true,
                outcome = "failed",
                step = 1,
                done = 0,
                total = count * Constants.TEAM_SIZE,
                region = reg,
                clanId = cid,
                startedAtMs = System.currentTimeMillis(),
                stageText = "Maximum ${Constants.MAX_SQUADS_PER_GUILD} squads allowed per guild ($left slots left)",
                squadCurrent = 0,
                squadTotal = count
            )
            return
        }

        val totalAccounts = count * Constants.TEAM_SIZE
        _launchProgress.value = LaunchProgressState(
            active = true,
            outcome = "",
            step = 1,
            done = 0,
            total = totalAccounts,
            region = reg,
            clanId = cid,
            startedAtMs = System.currentTimeMillis(),
            stageText = "Connecting to $reg gateway...",
            squadCurrent = 1,
            squadTotal = count,
            cancelRequested = false
        )

        engineScope.launch {
            var launchedSquads = 0
            try {
                for (sqIdx in 1..count) {
                    if (_launchProgress.value.cancelRequested) {
                        addLog("warn", "[LAUNCH] Remaining squads cancelled by user ($launchedSquads/$count done)")
                        break
                    }
                    val baseDone = (sqIdx - 1) * Constants.TEAM_SIZE
                    _launchProgress.update {
                        it.copy(
                            step = 2,
                            squadCurrent = sqIdx,
                            done = baseDone,
                            stageText = "Squad $sqIdx/$count: generating ${Constants.TEAM_SIZE} guest accounts..."
                        )
                    }

                    val credsList = accountGenerator.createGuestAccounts(
                        count = Constants.TEAM_SIZE,
                        region = reg,
                        isCancelled = { _launchProgress.value.cancelRequested },
                        onProgress = { doneInSquad, _, msg ->
                            _launchProgress.update {
                                it.copy(
                                    step = 2,
                                    done = (baseDone + doneInSquad).coerceAtMost(totalAccounts),
                                    stageText = "Squad $sqIdx/$count · $msg"
                                )
                            }
                        }
                    )

                    if (credsList.size < Constants.TEAM_SIZE) {
                        addLog("error", "[LAUNCH] Squad $sqIdx/$count only created ${credsList.size}/${Constants.TEAM_SIZE} accounts")
                        if (launchedSquads == 0 && _launchProgress.value.cancelRequested) {
                            _launchProgress.update {
                                it.copy(
                                    outcome = "failed",
                                    stageText = "Cancelled before finishing first squad"
                                )
                            }
                            return@launch
                        }
                        if (credsList.isEmpty()) continue
                    }

                    storage.appendAccounts(credsList)
                    val gid = ((System.currentTimeMillis() / 1000L) + sqIdx).toString() +
                        Random.nextInt(10, 99).toString()

                    val storedAccs = credsList.map { c ->
                        StoredTeamAccount(
                            uid = c.uid,
                            password = c.password,
                            accountId = c.accountId,
                            nickname = c.nickname,
                            level = c.level,
                            exp = c.exp,
                            likes = c.likes,
                            jwtToken = c.token,
                            serverUrl = c.serverUrl,
                            functionalAddrs = c.functionalAddrs,
                            informationalAddrs = c.informationalAddrs,
                            serverTime = c.serverTime,
                            aesAkHex = c.aesAk.toHex(),
                            ivIHex = c.ivI.toHex()
                        )
                    }
                    val group = StoredTeamGroup(
                        groupId = gid,
                        clanId = cid,
                        region = reg,
                        createdAt = System.currentTimeMillis() / 1000L,
                        accounts = storedAccs
                    )
                    storage.saveTeamGroup(group)
                    credsList.forEach { c ->
                        storage.saveCachedToken(c)
                        accountCreds[c.accountId] = c
                        accountCreds[c.uid] = c
                    }

                    _launchProgress.update {
                        it.copy(
                            step = 3,
                            done = (baseDone + credsList.size).coerceAtMost(totalAccounts),
                            stageText = "Squad $sqIdx/$count ready! Starting workers..."
                        )
                    }

                    registerGroupAndStartWorkers(group, emptyMap())
                    launchedSquads++
                    addLog("success", "[LAUNCH] Squad #$gid ($reg -> Guild $cid) active with ${credsList.size} bots")

                    // Refresh guild info immediately for first squad
                    if (sqIdx == 1) {
                        engineScope.launch { refreshAllClans(force = true) }
                    }
                }

                if (launchedSquads > 0) {
                    _launchProgress.update {
                        it.copy(
                            outcome = "success",
                            step = 3,
                            done = (launchedSquads * Constants.TEAM_SIZE).coerceAtMost(totalAccounts),
                            stageText = "$launchedSquads squad(s) launched and playing for Guild $cid"
                        )
                    }
                } else {
                    _launchProgress.update {
                        it.copy(
                            outcome = "failed",
                            stageText = "No squads created. Check network or gateway status."
                        )
                    }
                }
                publishSnapshot()
            } catch (e: Exception) {
                addLog("error", "[LAUNCH] Failed: ${e.message}")
                _launchProgress.update {
                    it.copy(outcome = "failed", stageText = e.message ?: "Unexpected launch error")
                }
            }
        }
    }

    fun requestStopRemainingLaunch() {
        _launchProgress.update {
            it.copy(cancelRequested = true, stageText = "Stopping after current squad finishes...")
        }
    }

    fun dismissLaunchProgress() {
        _launchProgress.value = LaunchProgressState()
    }

    private suspend fun registerGroupAndStartWorkers(
        group: StoredTeamGroup,
        savedStats: Map<String, BotMatchStats> = emptyMap()
    ) {
        val gr = GroupRuntime(
            groupId = group.groupId,
            clanId = group.clanId,
            region = group.region.uppercase(),
            createdAt = group.createdAt,
            storedAccounts = group.accounts
        )
        gr.lastMatchStartedAtMs.set(System.currentTimeMillis())
        groupsMap[group.groupId] = gr
        _engineRunning.value = true

        for (sa in group.accounts) {
            val botKey = sa.accountId.ifBlank { sa.uid }
            val cachedProfile = storage.getCachedTokenIgnoringTtl(botKey)
                ?: storage.getCachedTokenIgnoringTtl(sa.uid)
            val savedStat = savedStats[botKey]
            val initialNick = cachedProfile?.nickname?.takeIf { it.isNotBlank() && it != botKey && it != sa.uid }
                ?: sa.nickname.ifBlank { botKey }

            val br = BotRuntime(
                uid = botKey,
                authUid = sa.uid,
                groupId = group.groupId,
                clanId = group.clanId,
                region = group.region.uppercase(),
                nickname = initialNick
            )
            br.level = maxOf(sa.level, savedStat?.level ?: 1, cachedProfile?.level ?: 1)
            br.exp = maxOf(sa.exp, savedStat?.exp ?: 0L, cachedProfile?.exp ?: 0L)
            br.likes = maxOf(sa.likes, savedStat?.likes ?: 0, cachedProfile?.likes ?: 0)
            savedStat?.let { st ->
                br.startedMatches.set(st.startedMatches)
                br.completedMatches.set(st.completedMatches)
                br.lastKnownGlory.set(st.lastKnownGlory)
                _totalMatchesStarted.addAndGet(st.startedMatches.toLong())
                _totalMatchesCompleted.addAndGet(st.completedMatches.toLong())
            }
            if (cachedProfile != null && cachedProfile.token.isNotBlank()) {
                val restored = cachedProfile.copy(
                    level = br.level,
                    exp = br.exp,
                    likes = br.likes,
                    nickname = br.nickname
                )
                br.creds = restored
                accountCreds[botKey] = restored
                accountCreds[sa.uid] = restored
            } else if (sa.jwtToken.isNotBlank() && sa.aesAkHex.length >= 32 && sa.ivIHex.length >= 32) {
                val preCreds = AccountCredentials(
                    uid = sa.uid,
                    password = sa.password,
                    accountId = botKey,
                    nickname = br.nickname,
                    region = group.region.uppercase(),
                    level = br.level,
                    exp = br.exp,
                    likes = br.likes,
                    token = sa.jwtToken,
                    serverTime = sa.serverTime,
                    aesAk = with(CryptoProto) { sa.aesAkHex.hexToBytes() },
                    ivI = with(CryptoProto) { sa.ivIHex.hexToBytes() },
                    functionalAddrs = if (group.region.equals("IND", ignoreCase = true)) {
                        sa.functionalAddrs
                    } else {
                        sa.functionalAddrs.ifBlank { Constants.DEFAULT_FUNCTIONAL_ADDR }
                    },
                    informationalAddrs = if (group.region.equals("IND", ignoreCase = true)) {
                        sa.informationalAddrs
                    } else {
                        sa.informationalAddrs.ifBlank { Constants.DEFAULT_INFO_ADDR }
                    },
                    clientVersion = if (group.region.equals("IND", ignoreCase = true)) "2.133.21" else Constants.FALLBACK_CLIENT_VERSION,
                    serverUrl = sa.serverUrl,
                    cachedAtMs = 0L
                )
                br.creds = preCreds
                accountCreds[botKey] = preCreds
                accountCreds[sa.uid] = preCreds
            }
            botsMap[botKey] = br
            val gen = br.workerGen.incrementAndGet()
            br.workerJob = engineScope.launch { runAccountWorker(gr, br, sa, gen) }
        }
    }

    private suspend fun ensureFreshCredentials(
        sa: StoredTeamAccount,
        region: String,
        forceRefresh: Boolean = false
    ): AccountCredentials? {
        val botKey = sa.accountId.ifBlank { sa.uid }
        if (forceRefresh) {
            storage.invalidateToken(botKey, sa.uid)
            accountCreds.remove(botKey)
            accountCreds.remove(sa.uid)
        } else {
            val now = System.currentTimeMillis()
            val ttlMs = Constants.TOKEN_CACHE_TTL_SEC * 1000L
            accountCreds[botKey]?.let {
                if (it.token.isNotBlank() && it.cachedAtMs > 0L && now - it.cachedAtMs < ttlMs) return it
            }
            accountCreds[sa.uid]?.let {
                if (it.token.isNotBlank() && it.cachedAtMs > 0L && now - it.cachedAtMs < ttlMs) return it
            }
            storage.getValidCachedToken(botKey)?.let {
                accountCreds[it.accountId] = it
                accountCreds[it.uid] = it
                return it
            }
            storage.getValidCachedToken(sa.uid)?.let {
                accountCreds[it.accountId] = it
                accountCreds[it.uid] = it
                return it
            }
        }

        return loginSemaphore.withPermit {
            val vc = accountGenerator.versionConfig(region)
            val tokPair = accountGenerator.grantToken(sa.uid, sa.password, vc.gopUrl, vc.appVersion)
            if (tokPair == null) {
                addLog("warn", "[AUTH] ${sa.uid} token grant failed (${vc.gopUrl})")
                return@withPermit null
            }
            val (oid, accessToken) = tokPair
            val (syncTs, syncTime) = accountGenerator.getReferenceTime()
            val relVer = vc.releaseVersion.ifBlank { Constants.FALLBACK_RELEASE_VERSION }
            val loginHost = vc.loginUrl
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
                .ifBlank { Constants.LOGIN_HOST }
            val lp = accountGenerator.buildMajorLoginPayload(accessToken, oid, syncTime, region, sa.uid)
            val ldp = accountGenerator.buildLoginDataPayload(accessToken, oid, syncTime, region)
            val mlRaw = accountGenerator.sendMajorLogin(lp, syncTs, loginHost, relVer)
                ?: if (loginHost != Constants.LOGIN_HOST) {
                    accountGenerator.sendMajorLogin(lp, syncTs, Constants.LOGIN_HOST, relVer)
                } else null
            val parsed = accountGenerator.extractMajorLogin(mlRaw)
            if (parsed == null) {
                addLog("warn", "[AUTH] ${sa.uid} MajorLogin failed ($loginHost)")
                return@withPermit null
            }
            val normUrl = Constants.normalizeServerUrl(parsed.url, region)
            val ld = accountGenerator.getLoginData(ldp, parsed.jwt, normUrl, syncTs, relVer)

            val prevBr = botsMap[botKey]
            val resolvedLevel = ld?.level ?: prevBr?.level ?: sa.level
            val resolvedExp = ld?.exp ?: prevBr?.exp ?: sa.exp
            val resolvedLikes = ld?.likes ?: prevBr?.likes ?: sa.likes
            val resolvedNick = ld?.nickname?.takeIf { it.isNotBlank() }
                ?: sa.nickname.ifBlank { botKey }

            val fresh = AccountCredentials(
                uid = sa.uid,
                password = sa.password,
                accountId = (parsed.accountId ?: ld?.accountId)?.toString() ?: botKey,
                nickname = resolvedNick,
                region = region.uppercase(),
                level = resolvedLevel,
                exp = resolvedExp,
                likes = resolvedLikes,
                openId = oid,
                accessToken = accessToken,
                token = parsed.jwt,
                serverTime = parsed.serverTime ?: syncTs,
                aesAk = parsed.key,
                ivI = parsed.iv,
                functionalAddrs = ld?.functionalAddrs ?: Constants.DEFAULT_FUNCTIONAL_ADDR,
                informationalAddrs = ld?.informationalAddrs ?: Constants.DEFAULT_INFO_ADDR,
                releaseVersion = relVer,
                clientVersion = if (region.equals("IND", ignoreCase = true)) "2.133.21" else Constants.FALLBACK_CLIENT_VERSION,
                serverUrl = normUrl,
                loginHost = loginHost,
                loginPayloadData = ldp,
                strongholdRaw = parsed.strongholdRaw,
                cachedAtMs = System.currentTimeMillis()
            )
            storage.saveCachedToken(fresh)
            accountCreds[fresh.accountId] = fresh
            accountCreds[sa.uid] = fresh
            fresh
        }
    }

    private suspend fun refreshAccountProfile(
        br: BotRuntime,
        gr: GroupRuntime,
        sa: StoredTeamAccount
    ) {
        if (gr.deleted) return
        val creds = br.creds ?: accountCreds[br.uid] ?: accountCreds[sa.uid] ?: return
        if (creds.token.isBlank()) return

        try {
            val (syncTs, syncTime) = accountGenerator.getReferenceTime()
            var curCreds = creds
            var lp = curCreds.loginPayloadData
            if (lp.isEmpty()) {
                var oid = curCreds.openId
                var at = curCreds.accessToken
                if (oid.isBlank() || at.isBlank()) {
                    val vc = accountGenerator.versionConfig(gr.region)
                    val tokPair = accountGenerator.grantToken(sa.uid, sa.password, vc.gopUrl, vc.appVersion)
                    if (tokPair != null) {
                        oid = tokPair.first
                        at = tokPair.second
                    }
                }
                if (oid.isNotBlank() && at.isNotBlank()) {
                    lp = if (gr.region.equals("IND", ignoreCase = true)) {
                        AccountGenerator.buildIndRuntimeLoginPayload(at, oid, "Google|${UUID.randomUUID()}", syncTime)
                    } else {
                        accountGenerator.buildLoginDataPayload(at, oid, syncTime, gr.region)
                    }
                    curCreds = curCreds.copy(openId = oid, accessToken = at, loginPayloadData = lp)
                }
            }
            if (lp.isEmpty()) return

            val normUrl = Constants.normalizeServerUrl(curCreds.serverUrl, gr.region)
            val ld = accountGenerator.getLoginData(
                payload = lp,
                jwt = curCreds.token,
                serverUrl = normUrl,
                syncTs = syncTs,
                relVer = curCreds.releaseVersion,
                region = gr.region
            ) ?: return

            val prevLv = br.level
            val prevExp = br.exp
            val nextLv = ld.level.coerceAtLeast(1)
            val nextExp = ld.exp.coerceAtLeast(0L)
            val nextLikes = ld.likes.coerceAtLeast(0)
            val nextNick = ld.nickname?.takeIf { it.isNotBlank() } ?: br.nickname

            val changed = nextLv != prevLv || nextExp != prevExp || nextNick != br.nickname || nextLikes != br.likes
            br.level = nextLv
            br.exp = nextExp
            br.likes = nextLikes
            br.nickname = nextNick

            val updatedCreds = curCreds.copy(
                level = nextLv,
                exp = nextExp,
                likes = nextLikes,
                nickname = nextNick,
                serverUrl = normUrl,
                loginPayloadData = lp
            )
            br.creds = updatedCreds
            accountCreds[br.uid] = updatedCreds
            accountCreds[sa.uid] = updatedCreds
            storage.saveCachedToken(updatedCreds)
            storage.saveBotStats(br.uid, currentBotStats(br))

            if (changed) {
                if (nextLv > prevLv) {
                    addLog("success", "[LEVEL UP] ${br.nickname} -> Lv.$nextLv (EXP: $nextExp)")
                }
                val updatedStored = gr.storedAccounts.map { item ->
                    if (item.uid == sa.uid || item.accountId == br.uid) {
                        item.copy(
                            nickname = nextNick,
                            level = nextLv,
                            exp = nextExp,
                            likes = nextLikes,
                            jwtToken = updatedCreds.token,
                            serverUrl = normUrl
                        )
                    } else item
                }
                gr.storedAccounts = updatedStored
                storage.saveTeamGroup(
                    StoredTeamGroup(
                        groupId = gr.groupId,
                        clanId = gr.clanId,
                        region = gr.region,
                        createdAt = gr.createdAt,
                        accounts = updatedStored
                    )
                )
                publishSnapshot()
            }
        } catch (_: Exception) {
        }
    }

    private suspend fun runAccountWorker(
        gr: GroupRuntime,
        br: BotRuntime,
        sa: StoredTeamAccount,
        gen: Long = br.workerGen.get()
    ) {
        if (gr.region.equals("IND", ignoreCase = true)) {
            runIndAccountWorker(gr, br, sa, gen)
            return
        }
        var forceFresh = false
        var initTasksStarted = false
        var infoJob: Job? = null
        var infoToken = ""
        var profileRefreshJob: Job? = null
        val parentWorkerJob = kotlin.coroutines.coroutineContext[Job]
        try {
            while (engineScope.isActive && !gr.deleted && br.workerGen.get() == gen) {
                if (br.isPaused || gr.isPaused) {
                    updateBotStatus(br, BotStatus.PAUSED)
                    delay(800L)
                    continue
                }

                updateBotStatus(br, BotStatus.CONNECTING)
                val doForceFresh = br.forceFreshLogin.getAndSet(false) || forceFresh
                if (doForceFresh) forceFresh = true
                val creds = try {
                    ensureFreshCredentials(sa, gr.region, doForceFresh)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
                if (br.workerGen.get() != gen || gr.deleted) return

                if (creds == null) {
                    val fails = br.consecutiveAuthFailures.incrementAndGet()
                    updateBotStatus(br, BotStatus.OFFLINE)
                    if (fails >= 3 && !gr.deleted && !br.isPaused && !gr.isPaused && br.workerGen.get() == gen) {
                        br.consecutiveAuthFailures.set(0)
                        if (tryReplaceDeadAccountSlot(gr, br, sa)) {
                            return
                        }
                    }
                    addLog("warn", "[AUTH] Login retry #$fails for ${br.uid} in 2s...")
                    delay(2000L)
                    continue
                }
                br.consecutiveAuthFailures.set(0)
                forceFresh = false

                br.creds = creds
                if (creds.level > 1 || br.level <= 1) br.level = creds.level
                if (creds.exp > 0L || br.exp <= 0L) br.exp = creds.exp
                if (creds.likes > 0 || br.likes <= 0) br.likes = creds.likes
                if (creds.nickname.isNotBlank()) br.nickname = creds.nickname
                publishSnapshot()

                if (creds.token.isNotBlank() && (infoJob == null || !infoJob.isActive || infoToken != creds.token)) {
                    infoJob?.cancel()
                    infoToken = creds.token
                    infoJob = engineScope.launch { runInformationalChannel(creds, gr, parentWorkerJob) }
                }

                // Run auto-equip, bio, clan join staggered AFTER TCP connects so first matches start at full speed
                if (!initTasksStarted) {
                    initTasksStarted = true
                    engineScope.launch {
                        delay(1800L + Random.nextLong(200L, 1800L))
                        if (gr.deleted || br.workerGen.get() != gen) return@launch
                        try {
                            if (gr.clanId.isNotBlank() && !storage.isInStateSet("clan_state.json", creds.accountId)) {
                                val (ok, _) = clanApi.joinClan(creds, gr.clanId)
                                if (ok) {
                                    storage.addToStateSet("clan_state.json", creds.accountId)
                                    addLog("success", "[CLAN] ${creds.nickname} join request -> ${gr.clanId}")
                                }
                            }
                            clanApi.autoEquipOnce(creds) { lvl, msg -> addLog(lvl, msg) }
                            clanApi.autoUpdateBioOnce(creds) { lvl, msg -> addLog(lvl, msg) }
                        } catch (_: Throwable) {
                        }
                    }
                    profileRefreshJob = engineScope.launch {
                        if (br.level <= 1 || creds.loginPayloadData.isEmpty()) {
                            delay(2_500L)
                            if (br.workerGen.get() == gen) refreshAccountProfile(br, gr, sa)
                        }
                        while (isActive && !gr.deleted && br.workerGen.get() == gen) {
                            delay(Constants.EXP_REFRESH_INTERVAL_MS + Random.nextLong(-2000L, 2000L))
                            if (!br.isPaused && !gr.isPaused && !gr.deleted && br.workerGen.get() == gen) {
                                refreshAccountProfile(br, gr, sa)
                            }
                        }
                    }
                }

                val needsRelogin = try {
                    runFunctionalTcpSession(gr, br, sa, creds, gen)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    false
                }
                if (br.workerGen.get() != gen || gr.deleted) return

                if (needsRelogin) {
                    storage.invalidateToken(creds.uid, creds.accountId)
                    accountCreds.remove(creds.uid)
                    accountCreds.remove(creds.accountId)
                    br.preparedPackets = null
                    forceFresh = true
                }
                delay(Constants.NON_MATCH_RECONNECT_DELAY_MS)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            addLog("warn", "[WORKER] ${br.uid}: ${t.message ?: t.javaClass.simpleName}")
        } finally {
            infoJob?.cancel()
            profileRefreshJob?.cancel()
        }
    }

    private suspend fun runInformationalChannel(
        creds: AccountCredentials,
        gr: GroupRuntime,
        parentJob: Job?
    ) {
        val parts = creds.informationalAddrs.split(":")
        val rawIp = parts.getOrNull(0)?.trim().orEmpty().ifEmpty { "202.81.106.13" }
        val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 39801
        if (port == 39699) return
        val pktHex = CryptoProto.buildTcpStartupPacket(
            accountId = creds.accountId.toLongOrNull() ?: 0L,
            token = creds.token,
            serverTime = creds.serverTime,
            key = creds.aesAk,
            iv = creds.ivI,
            region = creds.region,
            typ = "ChaT"
        )
        val pkt = with(CryptoProto) { pktHex.hexToBytes() }
        val kaBytes = CryptoProto.keepAliveBytes(creds.region)
        var reconnects = 0
        while (engineScope.isActive && !gr.deleted && (parentJob?.isActive != false)) {
            var sock: Socket? = null
            var pingJob: Job? = null
            try {
                val ip = withContext(tcpIoDispatcher) { networkOptimizer.resolveHostCloudflare(rawIp) }
                val s = withContext(tcpIoDispatcher) {
                    Socket().apply {
                        networkOptimizer.configureTcpSocket(this)
                        connect(InetSocketAddress(ip, port), 5000)
                        soTimeout = 12000
                    }
                }
                sock = s
                val out = s.getOutputStream()
                val input = s.getInputStream()
                withContext(tcpIoDispatcher) {
                    synchronized(out) {
                        out.write(pkt)
                        out.write(kaBytes)
                        out.flush()
                    }
                }
                reconnects = 0
                pingJob = engineScope.launch(tcpIoDispatcher) {
                    while (isActive && !s.isClosed) {
                        delay(Random.nextLong(7200L, 9200L))
                        try {
                            synchronized(out) {
                                out.write(kaBytes)
                                out.flush()
                            }
                        } catch (_: Exception) {
                            break
                        }
                    }
                }
                val buf = ByteArray(8192)
                withContext(tcpIoDispatcher) {
                    while (!s.isClosed) {
                        val n = try {
                            input.read(buf)
                        } catch (_: SocketTimeoutException) {
                            0
                        }
                        if (n == -1) break
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                pingJob?.cancel()
                runCatching { sock?.close() }
            }
            reconnects++
            delay(if (reconnects > 3) { reconnects = 0; 2000L } else 600L)
        }
    }

    private suspend fun runFunctionalTcpSession(
        gr: GroupRuntime,
        br: BotRuntime,
        sa: StoredTeamAccount,
        creds: AccountCredentials,
        gen: Long = br.workerGen.get()
    ): Boolean {
        val ts = gr.teamState
        val parts = creds.functionalAddrs.split(":")
        val rawIp = parts.getOrNull(0)?.trim().orEmpty().ifEmpty { "202.81.106.94" }
        val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 39699

        val pkts = br.ensurePreparedPackets(creds)
        val startupBytes = pkts.startupBytes
        val kaBytes = pkts.keepAliveBytes

        var sock: Socket? = null
        var coordJob: Job? = null
        var memberTriggerJob: Job? = null
        var keepaliveJob: Job? = null
        val sessionLoadedAtMs = System.currentTimeMillis()
        var connOpenedAtMs = 0L
        var cleanEpochSwitch = false
        var myEpoch = -1

        try {
            val ip = withContext(tcpIoDispatcher) { networkOptimizer.resolveHostCloudflare(rawIp) }
            val s = withContext(tcpIoDispatcher) {
                Socket().apply {
                    networkOptimizer.configureTcpSocket(this)
                    connect(InetSocketAddress(ip, port), 5000)
                    soTimeout = 1200
                }
            }
            sock = s
            connOpenedAtMs = System.currentTimeMillis()
            val out = s.getOutputStream()
            val input = s.getInputStream()

            withContext(tcpIoDispatcher) {
                delay(Random.nextLong(5L, 18L))
                synchronized(out) {
                    out.write(startupBytes)
                    out.write(kaBytes)
                    out.flush()
                    networkOptimizer.recordPacketSent()
                }
            }

            val sessionEpoch: Int = ts.lock.withLock {
                ts.peers[br.uid] = PeerConn(br.uid, out, s, creds, creds.aesAk, creds.ivI, connOpenedAtMs)
                ts.knownUids.add(br.uid)
                if (ts.knownUids.size >= Constants.TEAM_BOTS) {
                    ts.fixedLeader = ts.knownUids.minOrNull()
                    ts.leaderUid = ts.fixedLeader
                } else if (ts.fixedLeader != null) {
                    ts.leaderUid = ts.fixedLeader
                } else if (ts.leaderUid == null || br.uid < ts.leaderUid!!) {
                    ts.leaderUid = br.uid
                }
                if (ts.peers.size >= Constants.TEAM_BOTS) {
                    ts.allPeersSignal.complete(Unit)
                }
                ts.epoch
            }
            myEpoch = sessionEpoch

            updateBotStatus(br, BotStatus.ONLINE)
            addLog("success", "[ONLINE] ${br.uid} connected (Lv.${br.level} · ${gr.region})")

            keepaliveJob = engineScope.launch(tcpIoDispatcher) {
                while (isActive && !s.isClosed && !gr.deleted) {
                    delay(Random.nextLong(1900L, 2400L))
                    try {
                        synchronized(out) {
                            out.write(kaBytes)
                            out.flush()
                        }
                    } catch (_: Exception) {
                        break
                    }
                }
            }

            coordJob = engineScope.launch {
                runTeamCoordinator(gr, br, ts, myEpoch, creds, pkts, out)
            }
            memberTriggerJob = engineScope.launch {
                runMemberMatchTrigger(gr, br, ts, myEpoch, pkts, out)
            }

            val recvAcc = TcpFrameBuffer()
            val readScratch = ByteArray(8192)
            var searchStartedAtLocal: Long? = null
            var teamFormingSinceMs: Long? = null
            var noResponseSinceMs = 0L

            while (!s.isClosed && !gr.deleted && !br.isPaused && !gr.isPaused && br.workerGen.get() == gen) {
                if (ts.epoch != myEpoch || br.workerGen.get() != gen) {
                    cleanEpochSwitch = true
                    return false
                }
                if (System.currentTimeMillis() - sessionLoadedAtMs >= Constants.TOKEN_CACHE_TTL_SEC * 1000L) {
                    addLog("warn", "[FUNC] Session TTL reached for ${br.uid} -> refreshing token")
                    return true
                }

                val (teamMembersCount, inTeamNow) = ts.membersLock.withLock {
                    ts.members.size to (br.uid in ts.members || creds.accountId in ts.members)
                }
                val peersOnlineCount = ts.peers.size
                val formingTeam = teamMembersCount < Constants.TEAM_SIZE
                if (!formingTeam && ts.searching && searchStartedAtLocal == null) {
                    searchStartedAtLocal = ts.searchStartedAtMs ?: System.currentTimeMillis()
                }
                val nextStatus = when {
                    br.activeMatches.get() > 0 -> BotStatus.IN_MATCH
                    searchStartedAtLocal != null || (ts.searching && inTeamNow) -> BotStatus.SEARCHING
                    inTeamNow -> BotStatus.IN_TEAM
                    else -> BotStatus.ONLINE
                }
                updateBotStatus(br, nextStatus)

                // Team-wait & search watchdogs (never allow infinite IN_TEAM stall!)
                val nowWatch = System.currentTimeMillis()
                if (peersOnlineCount < Constants.TEAM_BOTS) {
                    teamFormingSinceMs = null
                } else if (formingTeam || searchStartedAtLocal == null) {
                    if (teamFormingSinceMs == null) {
                        teamFormingSinceMs = nowWatch
                    } else {
                        val waitSec = (nowWatch - teamFormingSinceMs) / 1000.0
                        val waitLimit = if (ts.leaderUid == br.uid) {
                            Constants.TEAM_WAIT_TIMEOUT_SEC
                        } else {
                            Constants.TEAM_WAIT_TIMEOUT_SEC + 5.0
                        }
                        if (waitSec >= waitLimit) {
                            triggerSquadRestart(ts, "Team wait >${waitLimit.toInt()}s -> rebuilding squad")
                            return false
                        }
                    }
                } else {
                    teamFormingSinceMs = null
                    val sStart = if (ts.searching) (ts.searchStartedAtMs ?: searchStartedAtLocal) else searchStartedAtLocal
                    val sdSec = (nowWatch - sStart) / 1000.0
                    val isLeader = ts.leaderUid == br.uid
                    if ((isLeader && sdSec >= Constants.MATCH_SEARCH_TIMEOUT_SEC) ||
                        (!isLeader && sdSec >= Constants.MATCH_SEARCH_TIMEOUT_SEC + 10.0)
                    ) {
                        val cTimeouts = ts.lock.withLock {
                            ts.consecutiveSearchTimeouts += 1
                            ts.consecutiveSearchTimeouts
                        }
                        if (cTimeouts >= 2) {
                            ts.lock.withLock { ts.consecutiveSearchTimeouts = 0 }
                            triggerSquadRestart(ts, "Search timeout x$cTimeouts -> refreshing session")
                            return true
                        }
                        triggerSquadRestart(ts, "Search timeout ${Constants.MATCH_SEARCH_TIMEOUT_SEC.toInt()}s -> restarting squad")
                        return false
                    }
                }

                // Drain any already-buffered complete frame immediately without thread-hopping
                val frame = popCompleteTcpFrame(recvAcc)
                    ?: withContext(tcpIoDispatcher) { readNextTcpFrame(input, recvAcc, readScratch) }
                if (frame == null) {
                    if (!formingTeam && searchStartedAtLocal != null) {
                        val nowSilent = System.currentTimeMillis()
                        if (noResponseSinceMs == 0L) {
                            noResponseSinceMs = nowSilent
                        } else if (nowSilent - noResponseSinceMs >= 28_000L) {
                            return false
                        }
                    } else {
                        noResponseSinceMs = 0L
                    }
                    continue
                }
                noResponseSinceMs = 0L
                if (connOpenedAtMs > 0L && System.currentTimeMillis() - connOpenedAtMs >= 10_000L) {
                    br.consecutiveInstantDrops.set(0)
                }
                networkOptimizer.recordPacketReceived()

                val hexData = frame.toHex()
                val pl = frame.size

                if (hexData.startsWith("05") && pl > 10) {
                    handleTeamInviteFrame(gr, br, ts, hexData, creds, out)
                    continue
                }

                if (hexData.startsWith("0300") && pl >= 150) {
                    val matchParams = parseMatchFoundPacket(frame)
                    if (matchParams != null) {
                        br.consecutiveInstantDrops.set(0)
                        gr.lastMatchStartedAtMs.set(System.currentTimeMillis())
                        addLog("success", "[MATCH FOUND] ${br.uid} (${gr.region}) -> ${matchParams.serverIpPort}")
                        ts.lock.withLock {
                            ts.lastMatchFoundAtMs = System.currentTimeMillis()
                            ts.peers.remove(br.uid)
                            ts.searching = false
                            ts.searchStartedAtMs = null
                            ts.consecutiveSearchTimeouts = 0
                            ts.teamCode = matchParams.matchCode
                            if (ts.allPeersSignal.isCompleted) {
                                ts.allPeersSignal = CompletableDeferred()
                            }
                        }
                        ts.membersLock.withLock {
                            ts.members.remove(br.uid)
                            ts.confirmedMembers.remove(br.uid)
                            ts.selfAccepted.remove(br.uid)
                        }
                        coordJob.cancel()
                        memberTriggerJob.cancel()

                        val (thunder, sharma) = CryptoProto.buildMatchStartupPackets(
                            token = matchParams.token,
                            udpKeyHex = matchParams.udpKey,
                            matchCode = matchParams.matchCode,
                            accountId = matchParams.accountId ?: creds.accountId.toLongOrNull() ?: 0L,
                            blockVal = matchParams.blockVal ?: 0L,
                            serverIp = matchParams.serverIpPort,
                            region = gr.region,
                            clientVersion = creds.clientVersion.ifBlank {
                                if (gr.region.equals("IND", ignoreCase = true)) "2.133.21" else Constants.FALLBACK_CLIENT_VERSION
                            },
                            accessToken = creds.accessToken,
                            strongholdRaw = creds.strongholdRaw,
                            gameMode = matchParams.gameMode,
                            mapId = matchParams.mapId
                        )

                        val existingList = matchJobsByUid.getOrPut(br.uid) { Collections.synchronizedList(ArrayList()) }
                        synchronized(existingList) {
                            existingList.removeAll { !it.isActive }
                        }

                        val matchIdx = br.activeMatches.incrementAndGet()
                        updateBotStatus(br, BotStatus.IN_MATCH)

                        lateinit var mJob: Job
                        mJob = engineScope.launch {
                            try {
                                udpRunner.playGame(
                                    serverIpPort = matchParams.serverIpPort,
                                    thunderHex = thunder,
                                    sharmaHex = sharma,
                                    udpKeyHex = matchParams.udpKey,
                                    matchCode = matchParams.matchCode,
                                    accountId = matchParams.accountId ?: creds.accountId.toLongOrNull() ?: 0L,
                                    matchIndex = matchIdx,
                                    isPaused = { shouldAbortRunningMatch(gr.deleted) },
                                    onLog = { lvl, msg -> addLog(lvl, msg) },
                                    onMatchStarted = {
                                        gr.lastMatchStartedAtMs.set(System.currentTimeMillis())
                                        br.startedMatches.incrementAndGet()
                                        _totalMatchesStarted.incrementAndGet()
                                        storage.saveBotStats(br.uid, currentBotStats(br))
                                        publishSnapshot()
                                    },
                                    onMatchCompleted = {
                                        br.completedMatches.incrementAndGet()
                                        _totalMatchesCompleted.incrementAndGet()
                                        val nextGlory = storage.addGlory(1L)
                                        _totalGloryEarned.set(nextGlory)
                                        storage.saveBotStats(br.uid, currentBotStats(br))
                                        publishSnapshot()
                                        engineScope.launch {
                                            refreshAllClans(force = true, minCooldownMs = 12_000L)
                                        }
                                        val nowR = System.currentTimeMillis()
                                        if (nowR - br.lastProfileRefreshMs >= 15_000L) {
                                            br.lastProfileRefreshMs = nowR
                                            engineScope.launch {
                                                delay(Constants.EXP_REFRESH_AFTER_MATCH_DELAY_MS)
                                                refreshAccountProfile(br, gr, sa)
                                            }
                                        }
                                    }
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                addLog("warn", "[MATCH #$matchIdx] ${t.message ?: t.javaClass.simpleName}")
                            } finally {
                                val rem = br.activeMatches.decrementAndGet().coerceAtLeast(0)
                                synchronized(existingList) { existingList.remove(mJob) }
                                if (!gr.deleted && !br.isPaused && !gr.isPaused && rem == 0 && br.status == BotStatus.IN_MATCH) {
                                    br.status = if (ts.peers.containsKey(br.uid)) BotStatus.ONLINE else BotStatus.OFFLINE
                                }
                                publishSnapshot()
                            }
                        }
                        synchronized(existingList) {
                            existingList.add(mJob)
                        }

                        delay(Constants.NEW_MATCH_DELAY_MS)
                        return false
                    }
                }
            }
        } catch (e: EOFException) {
            if (!cleanEpochSwitch && !gr.deleted) {
                val aliveMs = if (connOpenedAtMs > 0L) System.currentTimeMillis() - connOpenedAtMs else 0L
                addLog("warn", "[RECONNECT] ${br.uid}: TCP EOF (${aliveMs}ms)")
                if (aliveMs in 1L..3999L) {
                    val drops = br.consecutiveInstantDrops.incrementAndGet()
                    if (drops >= 3) {
                        br.consecutiveInstantDrops.set(0)
                        addLog("warn", "[LOGIN] ${br.uid} dropped ${drops}x -> refreshing login")
                        return true
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!cleanEpochSwitch && !gr.deleted && !br.isPaused && !gr.isPaused) {
                val aliveMs = if (connOpenedAtMs > 0L) System.currentTimeMillis() - connOpenedAtMs else 0L
                addLog("warn", "[RECONNECT] ${br.uid}: ${e.message ?: "socket closed"}")
                if (aliveMs in 1L..3999L) {
                    val drops = br.consecutiveInstantDrops.incrementAndGet()
                    if (drops >= 3) {
                        br.consecutiveInstantDrops.set(0)
                        addLog("warn", "[LOGIN] ${br.uid} dropped ${drops}x -> refreshing login")
                        return true
                    }
                }
            }
        } finally {
            withContext(NonCancellable) {
                coordJob?.cancel()
                memberTriggerJob?.cancel()
                keepaliveJob?.cancel()
                withTimeoutOrNull(400L) {
                    runCatching { coordJob?.join() }
                    runCatching { memberTriggerJob?.join() }
                    runCatching { keepaliveJob?.join() }
                }
                ts.lock.withLock {
                    if (ts.peers[br.uid]?.socket === sock) {
                        ts.peers.remove(br.uid)
                    }
                    if (ts.fixedLeader == null && ts.leaderUid == br.uid) {
                        ts.leaderUid = ts.peers.keys.minOrNull()
                    }
                }
                ts.membersLock.withLock {
                    if (ts.epoch == myEpoch) {
                        ts.members.remove(br.uid)
                        ts.confirmedMembers.remove(br.uid)
                        ts.selfAccepted.remove(br.uid)
                    }
                }
                try {
                    sock?.close()
                } catch (_: Exception) {
                }
                if (br.workerGen.get() == gen && !gr.deleted && !br.isPaused && !gr.isPaused) {
                    updateBotStatus(br, BotStatus.OFFLINE)
                }
            }
        }
        return false
    }

    private class TcpFrameBuffer {
        var buf = ByteArray(16384)
        var size = 0

        fun append(src: ByteArray, len: Int) {
            if (size + len > buf.size) {
                buf = buf.copyOf(maxOf(buf.size * 2, size + len))
            }
            System.arraycopy(src, 0, buf, size, len)
            size += len
        }

        fun consumePrefix(count: Int): ByteArray {
            val out = buf.copyOfRange(0, count)
            val rem = size - count
            if (rem > 0) System.arraycopy(buf, count, buf, 0, rem)
            size = rem
            return out
        }

        fun consumeAll(): ByteArray {
            val out = buf.copyOfRange(0, size)
            size = 0
            return out
        }
    }

    private fun expectedFrameTotalLen(acc: TcpFrameBuffer): Int {
        if (acc.size >= 2) {
            val b0 = acc.buf[0].toInt() and 0xFF
            val b1 = acc.buf[1].toInt() and 0xFF
            if (b0 == 0x02 && (b1 == 0x19 || b1 == 0x14 || b1 == 0x15)) {
                return 2
            }
        }
        if (acc.size >= 5 && acc.buf[1].toInt() == 0) {
            val flen = ((acc.buf[2].toInt() and 0xFF) shl 16) or
                ((acc.buf[3].toInt() and 0xFF) shl 8) or
                (acc.buf[4].toInt() and 0xFF)
            if (flen in 1..65536) return 5 + flen
        }
        return -1
    }

    private fun popCompleteTcpFrame(acc: TcpFrameBuffer): ByteArray? {
        val totalLen = expectedFrameTotalLen(acc)
        if (totalLen > 0) {
            return if (acc.size >= totalLen) acc.consumePrefix(totalLen) else null
        }
        return null
    }

    private fun readNextTcpFrame(input: InputStream, acc: TcpFrameBuffer, tmp: ByteArray): ByteArray? {
        fun extractFramedIfComplete(): ByteArray? {
            val totalLen = expectedFrameTotalLen(acc)
            if (totalLen > 0) {
                return if (acc.size >= totalLen) acc.consumePrefix(totalLen) else null
            }
            if (acc.size >= 5) {
                return acc.consumeAll()
            }
            return null
        }

        extractFramedIfComplete()?.let { return it }

        val read = try {
            input.read(tmp)
        } catch (_: SocketTimeoutException) {
            if (acc.size > 0) {
                val totalLen = expectedFrameTotalLen(acc)
                if (totalLen > 0 && acc.size < totalLen) {
                    return null
                }
                return acc.consumeAll()
            }
            return null
        }
        if (read == -1) throw EOFException("TCP EOF")
        if (read > 0) acc.append(tmp, read)

        extractFramedIfComplete()?.let { return it }

        var totalLen = expectedFrameTotalLen(acc)
        if (totalLen < 0 && acc.size in 1..4) {
            val more = try {
                input.read(tmp)
            } catch (_: SocketTimeoutException) {
                0
            }
            if (more == -1) throw EOFException("TCP EOF")
            if (more > 0) {
                acc.append(tmp, more)
                extractFramedIfComplete()?.let { return it }
                totalLen = expectedFrameTotalLen(acc)
            } else {
                return acc.consumeAll()
            }
        }

        if (totalLen > 0) {
            val deadline = System.currentTimeMillis() + 2000L
            while (acc.size < totalLen && System.currentTimeMillis() < deadline) {
                val more = try {
                    input.read(tmp)
                } catch (_: SocketTimeoutException) {
                    break
                }
                if (more == -1) throw EOFException("TCP EOF")
                if (more > 0) acc.append(tmp, more)
            }
            extractFramedIfComplete()?.let { return it }
            return null
        }
        return if (acc.size >= 5) acc.consumeAll() else null
    }

    private suspend fun runTeamCoordinator(
        gr: GroupRuntime,
        br: BotRuntime,
        ts: TeamState,
        myEpoch: Int,
        creds: AccountCredentials,
        pkts: PreparedBotPackets,
        writer: OutputStream
    ) {
        try {
            while (engineScope.isActive && !gr.deleted && !br.isPaused && !gr.isPaused && ts.epoch == myEpoch) {
                val nowWait = System.currentTimeMillis()
                val snap = ts.lock.withLock {
                    val lastMf = ts.lastMatchFoundAtMs
                    val allPostMatch = lastMf == 0L || ts.peers.values.all { it.connectedAtMs >= lastMf }
                    val peerCount = ts.peers.size
                    val staleSyncTimeout = lastMf > 0L && (nowWait - lastMf >= 3200L) && (!allPostMatch || peerCount < Constants.TEAM_BOTS)
                    if (peerCount < Constants.TEAM_BOTS && ts.allPeersSignal.isCompleted) {
                        ts.allPeersSignal = CompletableDeferred()
                    }
                    Triple(
                        peerCount >= Constants.TEAM_BOTS && allPostMatch,
                        (ts.leaderUid == br.uid) to staleSyncTimeout,
                        ts.allPeersSignal
                    )
                }
                val (readyToLead, leaderPair, signal) = snap
                val (isLeader, staleSyncTimeout) = leaderPair
                if (isLeader && staleSyncTimeout) {
                    triggerSquadRestart(ts, "Post-match peer resync (${ts.peers.size}/${Constants.TEAM_BOTS}) -> rebuilding squad")
                    return
                }
                if (isLeader && readyToLead) {
                    // Brief settle delay ensuring all 4 fresh post-match sockets finished startup
                    delay(18L)
                    val confirmed = ts.lock.withLock {
                        val lastMf = ts.lastMatchFoundAtMs
                        val allPostMatch = lastMf == 0L || ts.peers.values.all { it.connectedAtMs >= lastMf }
                        ts.leaderUid == br.uid && ts.peers.size >= Constants.TEAM_BOTS && allPostMatch
                    }
                    if (confirmed) break
                }
                if (isLeader) {
                    if (signal.isCompleted) {
                        delay(25L)
                    } else {
                        withTimeoutOrNull(45L) { signal.await() }
                    }
                } else {
                    delay(80L)
                }
            }
            if (ts.epoch != myEpoch || gr.deleted || br.isPaused || ts.leaderUid != br.uid) return

            delay(Constants.TEAM_READY_DELAY_MS)
            val tcSig = CompletableDeferred<Unit>()
            ts.lock.withLock {
                ts.teamCode = null
                ts.searching = false
                ts.searchStartedAtMs = null
                ts.lastAccept.clear()
                ts.allMembersSignal = CompletableDeferred()
                ts.teamCodeSignal = tcSig
            }
            ts.membersLock.withLock {
                ts.members.clear()
                ts.confirmedMembers.clear()
                ts.selfAccepted.clear()
                ts.members.add(br.uid)
                ts.confirmedMembers.add(br.uid)
                ts.selfAccepted.add(br.uid)
            }

            val createPkt = pkts.createTeamPkt
            withContext(tcpIoDispatcher) {
                synchronized(writer) {
                    writer.write(createPkt)
                    writer.flush()
                }
            }
            addLog("info", "[SQUAD] Group #${gr.groupId} forming 4/4 team · Leader: ${br.uid}")

            // Event-driven wait for room team_code (wakes immediately on server confirmation)
            delay(50L)
            withTimeoutOrNull(900L) { tcSig.await() }

            val hbStop = AtomicBoolean(false)
            val hbJob = engineScope.launch {
                val freshPkt = pkts.teamFreshPkt
                while (!hbStop.get() && isActive && ts.epoch == myEpoch && !gr.deleted) {
                    try {
                        withContext(tcpIoDispatcher) {
                            synchronized(writer) {
                                writer.write(freshPkt)
                                writer.flush()
                            }
                        }
                    } catch (_: Exception) {
                        break
                    }
                    delay(Constants.TEAM_HEARTBEAT_INTERVAL_MS)
                }
            }

            val inviteStart = System.currentTimeMillis()
            var cycle = 0
            while ((System.currentTimeMillis() - inviteStart) < (Constants.TEAM_INVITE_MAX_TIME_SEC * 1000.0).toLong()) {
                if (ts.epoch != myEpoch || gr.deleted || br.isPaused || gr.isPaused) break
                val cnt = ts.membersLock.withLock { ts.members.size }
                if (cnt >= Constants.TEAM_SIZE) {
                    addLog("success", "[SQUAD] Full team ($cnt/${Constants.TEAM_SIZE}) ready!")
                    break
                }
                cycle++
                val (livePeers, mSignal) = ts.lock.withLock {
                    if (ts.allMembersSignal.isCompleted) {
                        ts.allMembersSignal = CompletableDeferred()
                    }
                    ts.peers.values.toList() to ts.allMembersSignal
                }
                for (peer in livePeers) {
                    if (peer.uid == br.uid) continue
                    val targetId = peer.creds.accountId.toLongOrNull() ?: peer.uid.toLongOrNull() ?: continue
                    val joined = ts.membersLock.withLock {
                        peer.uid in ts.confirmedMembers ||
                            targetId.toString() in ts.confirmedMembers ||
                            (cycle == 1 && (peer.uid in ts.members || targetId.toString() in ts.members))
                    }
                    if (!joined) {
                        val inv = CryptoProto.invitePlayerInTeamPacket(targetId, creds.aesAk, creds.ivI, gr.region)
                        try {
                            withContext(tcpIoDispatcher) {
                                synchronized(writer) {
                                    writer.write(inv)
                                    writer.flush()
                                }
                            }
                        } catch (_: Exception) {
                        }
                        delay(18L)
                    }
                }
                val afterCnt = ts.membersLock.withLock { ts.members.size }
                if (afterCnt >= Constants.TEAM_SIZE) {
                    addLog("success", "[SQUAD] Full team ($afterCnt/${Constants.TEAM_SIZE}) ready!")
                    break
                }
                withTimeoutOrNull(Constants.TEAM_INVITE_CYCLE_WAIT_MS) { mSignal.await() }
            }
            hbStop.set(true)
            hbJob.cancel()

            val finalCnt = ts.membersLock.withLock { ts.members.size }
            if (finalCnt < Constants.TEAM_SIZE) {
                triggerSquadRestart(ts, "Incomplete squad ($finalCnt/${Constants.TEAM_SIZE}) -> rebuilding")
                return
            }

            withTimeoutOrNull(160L) {
                while (ts.epoch == myEpoch && !gr.deleted) {
                    val confirmedCnt = ts.membersLock.withLock { ts.confirmedMembers.size }
                    if (confirmedCnt >= Constants.TEAM_SIZE) break
                    delay(15L)
                }
            }
            delay(Constants.TEAM_FINAL_WAIT_MS)
            var lastStartSentMs = 0L
            var incompleteSinceMs: Long? = null
            while (engineScope.isActive && ts.epoch == myEpoch && !gr.deleted && !br.isPaused && !gr.isPaused) {
                val cnt = ts.membersLock.withLock { ts.members.size }
                if (cnt < Constants.TEAM_SIZE) {
                    val nowDrop = System.currentTimeMillis()
                    // Match Python's 2.0s grace + match-found guard so 0300 delivery to other bots is never cut off
                    val matchDispatchedRecently = (nowDrop - ts.lastMatchFoundAtMs) < 2500L
                    if (!matchDispatchedRecently) {
                        if (incompleteSinceMs == null) {
                            incompleteSinceMs = nowDrop
                        } else if (nowDrop - incompleteSinceMs >= 2000L) {
                            triggerSquadRestart(ts, "Member dropped ($cnt/${Constants.TEAM_SIZE}) -> rebuilding squad")
                            return
                        }
                    }
                    delay(120L)
                    continue
                }
                incompleteSinceMs = null
                val now = System.currentTimeMillis()
                if (!ts.searching || now - lastStartSentMs >= 2_600L) {
                    val rdy = pkts.readyPkt
                    val sm = pkts.startMatchPkt
                    withContext(tcpIoDispatcher) {
                        synchronized(writer) {
                            writer.write(rdy)
                            writer.flush()
                        }
                    }
                    delay(85L)
                    val stillFull = ts.membersLock.withLock { ts.members.size >= Constants.TEAM_SIZE }
                    if (!stillFull || ts.epoch != myEpoch || gr.deleted) continue
                    withContext(tcpIoDispatcher) {
                        synchronized(writer) {
                            writer.write(sm)
                            writer.flush()
                        }
                    }
                    lastStartSentMs = System.currentTimeMillis()
                    ts.lock.withLock {
                        ts.searching = true
                        if (ts.searchStartedAtMs == null) ts.searchStartedAtMs = lastStartSentMs
                    }
                    addLog("info", "[SEARCH] Squad #${gr.groupId} searching BR Ranked (${gr.region}, 4/4)")
                    publishSnapshot()
                }
                delay(180L)
            }
        } catch (_: CancellationException) {
        } catch (_: Exception) {
        }
    }

    private suspend fun runMemberMatchTrigger(
        gr: GroupRuntime,
        br: BotRuntime,
        ts: TeamState,
        myEpoch: Int,
        pkts: PreparedBotPackets,
        writer: OutputStream
    ) {
        try {
            delay(Constants.TEAM_READY_DELAY_MS + Constants.TEAM_MEMBER_START_DELAY_MS)
            var lastReadySentMs = 0L
            while (engineScope.isActive && ts.epoch == myEpoch && !gr.deleted && !br.isPaused && !gr.isPaused) {
                val isLeader = ts.lock.withLock { ts.leaderUid == br.uid }
                if (isLeader) {
                    delay(350L)
                    continue
                }
                val memberCount = ts.membersLock.withLock { ts.members.size }
                if (memberCount < Constants.TEAM_SIZE) {
                    lastReadySentMs = 0L
                    delay(60L)
                    continue
                }
                val now = System.currentTimeMillis()
                if ((!ts.searching && lastReadySentMs == 0L) || now - lastReadySentMs >= 2_400L) {
                    try {
                        withContext(tcpIoDispatcher) {
                            synchronized(writer) {
                                writer.write(pkts.readyPkt)
                                writer.flush()
                            }
                        }
                        lastReadySentMs = now
                    } catch (_: Exception) {
                    }
                }
                delay(180L)
            }
        } catch (_: CancellationException) {
        } catch (_: Exception) {
        }
    }

    private fun parseTeamRoster(inner: ByteArray): Pair<String?, Set<String>> {
        var teamCode: String? = null
        val uids = LinkedHashSet<String>()
        try {
            val top = CryptoProto.decodeRawFieldsMulti(inner)
            val subcmd = CryptoProto.getFirstVarint(top, 4)
            val teamObjs = ArrayList<Map<Int, List<CryptoProto.RawField>>>()
            top[5]?.forEach { f5 ->
                val b5 = (f5 as? CryptoProto.RawField.Bytes)?.value ?: return@forEach
                val mf = CryptoProto.decodeRawFieldsMulti(b5)
                teamObjs.add(mf)
                mf[1]?.forEach { f1 ->
                    val b1 = (f1 as? CryptoProto.RawField.Bytes)?.value ?: return@forEach
                    val subF1 = CryptoProto.decodeRawFieldsMulti(b1)
                    if (subcmd == 12L) {
                        subF1[1]?.forEach { rfv ->
                            val v = (rfv as? CryptoProto.RawField.Varint)?.value
                            if (v != null && v > 100000L) uids.add(v.toString())
                        }
                    } else {
                        teamObjs.add(subF1)
                    }
                }
            }
            for (obj in teamObjs) {
                obj[11]?.forEach { rfb ->
                    val b = (rfb as? CryptoProto.RawField.Bytes)?.value ?: return@forEach
                    val s = b.toString(Charsets.UTF_8).trim()
                    if (s.length == 7 && s.all { it.isDigit() }) teamCode = s
                }
                obj[6]?.forEach { rfm ->
                    val mb = (rfm as? CryptoProto.RawField.Bytes)?.value ?: return@forEach
                    val mm = CryptoProto.decodeRawFieldsMulti(mb)
                    val v = CryptoProto.getFirstVarint(mm, 1)
                    if (v != null && v > 100000L) uids.add(v.toString())
                }
            }
        } catch (_: Exception) {
        }
        return teamCode to uids
    }

    private suspend fun handleTeamInviteFrame(
        gr: GroupRuntime,
        br: BotRuntime,
        ts: TeamState,
        hexData: String,
        creds: AccountCredentials,
        writer: OutputStream
    ) {
        try {
            for (roff in intArrayOf(10, 8, 6)) {
                if (hexData.length <= roff + 8) continue
                val rawSlice = try {
                    with(CryptoProto) { hexData.substring(roff).hexToBytes() }
                } catch (_: Exception) {
                    continue
                }
                val (rtc, rUids) = parseTeamRoster(rawSlice)
                if (!rtc.isNullOrBlank()) {
                    ts.lock.withLock {
                        if (ts.teamCode.isNullOrBlank()) {
                            ts.teamCode = rtc
                            ts.teamCodeSignal.complete(Unit)
                        }
                    }
                }
                if (rUids.isNotEmpty()) {
                    val leaderNow = ts.leaderUid
                    val mSize = ts.membersLock.withLock {
                        rUids.forEach { u ->
                            ts.members.add(u)
                            if (u != br.uid || u == leaderNow) {
                                ts.confirmedMembers.add(u)
                            }
                        }
                        ts.members.size
                    }
                    if (mSize >= Constants.TEAM_SIZE) {
                        ts.allMembersSignal.complete(Unit)
                    }
                }
                if (!rtc.isNullOrBlank() || rUids.isNotEmpty()) break
            }

            var decoded: Map<Int, Any>? = null
            for (off in intArrayOf(10, 8, 6, 12, 14, 4, 16, 0)) {
                if (off >= hexData.length || hexData.length - off < 8) continue
                val bytes = try {
                    with(CryptoProto) { hexData.substring(off).hexToBytes() }
                } catch (_: Exception) {
                    continue
                }
                val cand = CryptoProto.decodeProtoRecursive(bytes)
                if (cand.size >= 2) {
                    decoded = cand
                    break
                }
            }
            if (decoded == null) return

            @Suppress("UNCHECKED_CAST")
            val targetMap: Map<Int, Any> = (listOf(5, 4, 6, 2, 1).firstNotNullOfOrNull {
                decoded[it] as? Map<Int, Any>
            } ?: decoded)

            fun directFieldValues(map: Map<Int, Any>): List<String> {
                val out = ArrayList<String>()
                for ((_, v) in map) {
                    when (v) {
                        is String -> out.add(v)
                        is Long -> out.add(v.toString())
                        is Int -> out.add(v.toString())
                        is Map<*, *> -> {
                            @Suppress("UNCHECKED_CAST")
                            val sub = v as Map<Int, Any>
                            for (k in 1..8) {
                                val sv = sub[k]
                                if (sv is String || sv is Long || sv is Int) out.add(sv.toString())
                            }
                        }
                    }
                }
                return out
            }

            fun flattenStringsAndNumbers(map: Map<Int, Any>): List<String> {
                val out = ArrayList<String>()
                for ((_, v) in map) {
                    when (v) {
                        is String -> out.add(v)
                        is Long -> out.add(v.toString())
                        is Int -> out.add(v.toString())
                        is Map<*, *> -> {
                            @Suppress("UNCHECKED_CAST")
                            out.addAll(flattenStringsAndNumbers(v as Map<Int, Any>))
                        }
                    }
                }
                return out
            }

            fun isValidGroupId(s: String): Boolean {
                val t = s.trim()
                return t.length in 16..48 && !t.startsWith("a_") && !t.startsWith("http") &&
                    !t.startsWith("OB") && !t.startsWith("IDC") && !t.startsWith("com.")
            }

            val topVals = directFieldValues(targetMap) + directFieldValues(decoded)
            val allVals = (topVals + flattenStringsAndNumbers(targetMap) + flattenStringsAndNumbers(decoded)).distinct()

            val groupIdStr = topVals.firstOrNull { isValidGroupId(it) }
                ?: allVals.firstOrNull { isValidGroupId(it) }

            val tc = allVals.firstOrNull { s -> s.length == 7 && s.all { it.isDigit() } }
            if (tc != null) {
                ts.lock.withLock {
                    ts.teamCode = tc
                    ts.teamCodeSignal.complete(Unit)
                }
            }

            val knownPeers = ts.lock.withLock { ts.peers.keys + ts.knownUids }
            val ldrUid = ts.leaderUid
            val uidCandidates = allVals.filter { s ->
                s.length in 8..15 && s.all { it.isDigit() } && s != br.uid && s != creds.accountId && s != tc
            }
            val inviter = when {
                ldrUid != null && ldrUid in uidCandidates -> ldrUid
                else -> uidCandidates.firstOrNull { it in knownPeers }
                    ?: if (ldrUid != null && ldrUid != br.uid) ldrUid else uidCandidates.firstOrNull()
            }

            val isMember = ldrUid != br.uid
            val confirmedSelf = ts.membersLock.withLock { br.uid in ts.selfAccepted }

            if (inviter != null && groupIdStr != null && isMember && !confirmedSelf) {
                val acceptKey = "${br.uid}:${ts.epoch}:$groupIdStr"
                val now = System.currentTimeMillis()
                val recent = ts.lock.withLock {
                    val prev = ts.lastAccept[acceptKey] ?: 0L
                    if (now - prev < 2000L) true else {
                        ts.lastAccept[acceptKey] = now
                        false
                    }
                }
                if (recent) return

                val accPkt = CryptoProto.acceptTeamInvitePacket(
                    targetUid = inviter.toLongOrNull() ?: return,
                    groupId = groupIdStr,
                    key = creds.aesAk,
                    iv = creds.ivI,
                    region = gr.region,
                    gameVersion = creds.clientVersion.ifBlank { Constants.FALLBACK_CLIENT_VERSION }
                )
                val rdyPkt = br.ensurePreparedPackets(creds).readyPkt

                var sentOk = false
                withContext(tcpIoDispatcher) {
                    repeat(2) {
                        try {
                            synchronized(writer) {
                                writer.write(accPkt)
                                writer.flush()
                            }
                            delay(15L)
                            synchronized(writer) {
                                writer.write(rdyPkt)
                                writer.flush()
                            }
                            sentOk = true
                            return@repeat
                        } catch (_: Exception) {
                            delay(40L)
                        }
                    }
                }
                if (sentOk) {
                    val mSize = ts.membersLock.withLock {
                        ts.selfAccepted.add(br.uid)
                        ts.members.add(br.uid)
                        ts.members.size
                    }
                    if (mSize >= Constants.TEAM_SIZE) {
                        ts.allMembersSignal.complete(Unit)
                    }
                    addLog("success", "[SQUAD] ${br.uid} accepted invite (${knownPeers.size} peers)")
                }
            }
        } catch (_: Exception) {
        }
    }

    private data class MatchFoundData(
        val serverIpPort: String,
        val udpKey: String,
        val token: String,
        val matchCode: String,
        val accountId: Long?,
        val blockVal: Long?,
        val gameMode: Int = Constants.BR_MODE_ID,
        val mapId: Int = Constants.BR_MAP_ID
    )

    private fun parseMatchFoundPacket(data: ByteArray): MatchFoundData? {
        for (byteOff in intArrayOf(5, 4, 3, 6, 2, 0)) {
            if (byteOff >= data.size) continue
            val slice = data.copyOfRange(byteOff, data.size)
            val rf = CryptoProto.decodeRawFieldsMulti(slice)
            val f5Bytes = CryptoProto.getFirstBytes(rf, 5)
            val f42Top = CryptoProto.getFirstString(rf, 42)
            if (f5Bytes == null && f42Top == null) continue
            val r5 = f5Bytes?.let { CryptoProto.decodeRawFieldsMulti(it) } ?: emptyMap()
            val ipPort = CryptoProto.getFirstString(r5, 2)
            val udpKey = CryptoProto.getFirstString(r5, 3)
            val tok = CryptoProto.getFirstString(r5, 4)
            val mc = CryptoProto.getFirstString(r5, 42) ?: f42Top
            val accId = CryptoProto.getFirstVarint(rf, 1)
            val blkVal = CryptoProto.getFirstVarint(r5, 1)
            val mode = (CryptoProto.getFirstVarint(r5, 7) ?: Constants.BR_MODE_ID.toLong()).toInt()
            val map = (CryptoProto.getFirstVarint(r5, 6) ?: Constants.BR_MAP_ID.toLong()).toInt()
            if (!ipPort.isNullOrBlank() && !udpKey.isNullOrBlank() && !tok.isNullOrBlank() && !mc.isNullOrBlank()) {
                return MatchFoundData(ipPort, udpKey, tok, mc, accId, blkVal, mode, map)
            }
        }
        return null
    }

    private suspend fun triggerSquadRestart(ts: TeamState, reason: String) {
        val socketsToClose = ts.lock.withLock {
            ts.epoch += 1
            ts.searching = false
            ts.searchStartedAtMs = null
            ts.lastMatchFoundAtMs = 0L
            ts.teamCode = null
            ts.lastAccept.clear()
            ts.allPeersSignal.complete(Unit)
            ts.allMembersSignal.complete(Unit)
            ts.teamCodeSignal.complete(Unit)
            ts.allPeersSignal = CompletableDeferred()
            ts.allMembersSignal = CompletableDeferred()
            ts.teamCodeSignal = CompletableDeferred()
            ts.peers.values.map { it.socket }.also { ts.peers.clear() }
        }
        ts.membersLock.withLock {
            ts.members.clear()
            ts.confirmedMembers.clear()
            ts.selfAccepted.clear()
        }
        socketsToClose.forEach { s -> runCatching { s.close() } }
        addLog("warn", "[SQUAD] $reason")
    }

    // --- Group & Bot Controls (Matching dashboard.html Actions) ---

    fun pauseBot(uid: String) {
        val br = botsMap[uid] ?: return
        br.isPaused = true
        br.status = BotStatus.PAUSED
        publishSnapshot()
    }

    fun resumeBot(uid: String) {
        val br = botsMap[uid] ?: return
        br.isPaused = false
        br.status = BotStatus.CONNECTING
        publishSnapshot()
    }

    fun restartBot(uid: String) {
        val br = botsMap[uid] ?: return
        val gr = groupsMap[br.groupId] ?: return
        val sa = gr.storedAccounts.firstOrNull { (it.accountId.ifBlank { it.uid }) == uid } ?: return
        _engineRunning.value = true
        networkOptimizer.acquireLocks()
        br.isPaused = false
        br.status = BotStatus.CONNECTING
        br.forceFreshLogin.set(true)
        br.consecutiveInstantDrops.set(0)
        br.creds = null
        br.preparedPackets = null
        val nextGen = br.workerGen.incrementAndGet()
        val oldJob = br.workerJob
        br.workerJob = null
        oldJob?.cancel()
        publishSnapshot()

        engineScope.launch {
            try {
                gr.indState.onlineWriters.remove(sa.uid)
                runCatching { gr.indState.activeSockets.remove("online:${sa.uid}")?.close() }
                runCatching { gr.indState.activeSockets.remove("chat:${sa.uid}")?.close() }
                val peerSock = gr.teamState.lock.withLock {
                    if (gr.teamState.leaderUid == uid) gr.teamState.leaderUid = null
                    gr.teamState.peers.remove(uid)?.socket
                }
                runCatching { peerSock?.close() }
                withTimeoutOrNull(2_000L) {
                    runCatching { oldJob?.join() }
                }
                storage.invalidateToken(uid, sa.uid, br.authUid)
                accountCreds.remove(uid)
                accountCreds.remove(sa.uid)
                accountCreds.remove(br.authUid)
                gr.teamState.membersLock.withLock {
                    gr.teamState.members.remove(uid)
                    gr.teamState.confirmedMembers.remove(uid)
                    gr.teamState.selfAccepted.remove(uid)
                }
                if (!gr.deleted && br.workerGen.get() == nextGen) {
                    br.workerJob = engineScope.launch { runAccountWorker(gr, br, sa, nextGen) }
                    addLog("info", "[BOT] Fresh restart for ${br.nickname} (${br.activeMatches.get()} live matches kept)")
                    publishSnapshot()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                addLog("warn", "[BOT] Restart error for ${br.nickname}: ${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    fun pauseGroup(groupId: String) {
        val gr = groupsMap[groupId] ?: return
        gr.isPaused = true
        var bgMatches = 0
        gr.storedAccounts.forEach { sa ->
            val key = sa.accountId.ifBlank { sa.uid }
            botsMap[key]?.let { b ->
                b.isPaused = true
                b.status = BotStatus.PAUSED
                bgMatches += b.activeMatches.get()
            }
        }
        // Close ONLY this group's team sockets and search state; keep all other groups and already-started matches running cleanly
        engineScope.launch {
            val socketsToClose = gr.teamState.lock.withLock {
                gr.teamState.epoch += 1
                gr.teamState.searching = false
                gr.teamState.searchStartedAtMs = null
                gr.teamState.teamCode = null
                gr.teamState.lastAccept.clear()
                gr.teamState.allPeersSignal.complete(Unit)
                gr.teamState.allMembersSignal.complete(Unit)
                gr.teamState.teamCodeSignal.complete(Unit)
                gr.teamState.allPeersSignal = CompletableDeferred()
                gr.teamState.allMembersSignal = CompletableDeferred()
                gr.teamState.teamCodeSignal = CompletableDeferred()
                gr.teamState.peers.values.map { it.socket }.also { gr.teamState.peers.clear() }
            }
            gr.teamState.membersLock.withLock {
                gr.teamState.members.clear()
                gr.teamState.confirmedMembers.clear()
                gr.teamState.selfAccepted.clear()
            }
            socketsToClose.forEach { s -> runCatching { s.close() } }
            gr.indState.onlineWriters.clear()
            val indSocks = gr.indState.activeSockets.values.toList()
            gr.indState.activeSockets.clear()
            indSocks.forEach { s -> runCatching { s.close() } }
        }
        val bgSuffix = if (bgMatches > 0) " · $bgMatches background match(es) finishing naturally" else ""
        addLog("warn", "[GROUP] Paused Group #${groupId.takeLast(6)} (no new matches$bgSuffix)")
        publishSnapshot()
    }

    fun resumeGroup(groupId: String) {
        val gr = groupsMap[groupId] ?: return
        _engineRunning.value = true
        networkOptimizer.acquireLocks()
        gr.isPaused = false
        gr.lastMatchStartedAtMs.set(System.currentTimeMillis())
        gr.storedAccounts.forEach { sa ->
            val key = sa.accountId.ifBlank { sa.uid }
            botsMap[key]?.let { b ->
                b.isPaused = false
                b.status = BotStatus.CONNECTING
            }
        }
        addLog("success", "[GROUP] Resumed Group #${groupId.takeLast(6)}")
        publishSnapshot()
    }

    fun restartGroup(groupId: String) {
        val gr = groupsMap[groupId] ?: return
        _engineRunning.value = true
        networkOptimizer.acquireLocks()
        gr.isPaused = false
        gr.lastMatchStartedAtMs.set(System.currentTimeMillis())
        engineScope.launch {
            try {
                gr.restartMutex.withLock {
                    if (gr.deleted) return@withLock
                    gr.isPaused = false
                    gr.lastMatchStartedAtMs.set(System.currentTimeMillis())
                    val ts = gr.teamState
                    val oldJobs = ArrayList<Job>()
                    val targetGens = HashMap<String, Long>()
                    var activeBgMatches = 0

                    gr.storedAccounts.forEach { sa ->
                        val key = sa.accountId.ifBlank { sa.uid }
                        val br = botsMap[key]
                        if (br != null) {
                            br.isPaused = false
                            br.status = BotStatus.CONNECTING
                            br.forceFreshLogin.set(true)
                            br.consecutiveInstantDrops.set(0)
                            br.creds = null
                            br.preparedPackets = null
                            targetGens[key] = br.workerGen.incrementAndGet()
                            activeBgMatches += br.activeMatches.get()
                            br.workerJob?.let { j ->
                                br.workerJob = null
                                j.cancel()
                                oldJobs.add(j)
                            }
                        }
                        accountCreds.remove(key)
                        accountCreds.remove(sa.uid)
                        storage.invalidateToken(key, sa.uid)
                    }
                    // Close all active peer sockets FIRST so blocked TCP reads unblock immediately
                    val socketsToClose = ts.lock.withLock {
                        ts.epoch += 1
                        ts.searching = false
                        ts.searchStartedAtMs = null
                        ts.lastMatchFoundAtMs = 0L
                        ts.teamCode = null
                        ts.fixedLeader = null
                        ts.leaderUid = null
                        ts.consecutiveSearchTimeouts = 0
                        ts.knownUids.clear()
                        ts.lastAccept.clear()
                        ts.allPeersSignal.complete(Unit)
                        ts.allMembersSignal.complete(Unit)
                        ts.teamCodeSignal.complete(Unit)
                        ts.allPeersSignal = CompletableDeferred()
                        ts.allMembersSignal = CompletableDeferred()
                        ts.teamCodeSignal = CompletableDeferred()
                        ts.peers.values.map { it.socket }.also { ts.peers.clear() }
                    }
                    ts.membersLock.withLock {
                        ts.members.clear()
                        ts.confirmedMembers.clear()
                        ts.selfAccepted.clear()
                    }
                    socketsToClose.forEach { s -> runCatching { s.close() } }
                    gr.indState.onlineWriters.clear()
                    gr.indState.accountIdMap.clear()
                    gr.indState.cycleDone.clear()
                    gr.indState.seenMatches.clear()
                    gr.indState.queued.set(false)
                    gr.indState.allJoined.clear()
                    gr.indState.matchFoundEvent.clear()
                    val indSocks = gr.indState.activeSockets.values.toList()
                    gr.indState.activeSockets.clear()
                    indSocks.forEach { s -> runCatching { s.close() } }
                    publishSnapshot()

                    withTimeoutOrNull(2_500L) {
                        oldJobs.forEach { j -> runCatching { j.join() } }
                    }

                    addLog(
                        "warn",
                        "[SQUAD] Restarting Group #$groupId -> fresh login ($activeBgMatches background matches continuing)"
                    )

                    if (!gr.deleted) {
                        gr.storedAccounts.forEach { sa ->
                            val key = sa.accountId.ifBlank { sa.uid }
                            val br = botsMap[key]
                            val gen = targetGens[key]
                            if (br != null && gen != null && br.workerGen.get() == gen) {
                                br.workerJob = engineScope.launch { runAccountWorker(gr, br, sa, gen) }
                            }
                        }
                        addLog("success", "[GROUP] Group #$groupId restarting all bots from fresh login")
                        publishSnapshot()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                addLog("warn", "[GROUP] Restart failed for #$groupId: ${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    fun deleteGroup(groupId: String) {
        val gr = groupsMap.remove(groupId) ?: return
        gr.deleted = true
        gr.storedAccounts.forEach { sa ->
            val key = sa.accountId.ifBlank { sa.uid }
            matchJobsByUid.remove(key)?.let { list ->
                val snapshot = synchronized(list) { list.toList() }
                snapshot.forEach { it.cancel() }
            }
            botsMap.remove(key)?.let { br ->
                br.workerGen.incrementAndGet()
                br.workerJob?.cancel()
            }
        }
        engineScope.launch {
            val socks = gr.teamState.lock.withLock {
                gr.teamState.epoch += 1
                gr.teamState.peers.values.map { it.socket }.also { gr.teamState.peers.clear() }
            }
            socks.forEach { runCatching { it.close() } }
            gr.indState.onlineWriters.clear()
            val indSocks = gr.indState.activeSockets.values.toList()
            gr.indState.activeSockets.clear()
            indSocks.forEach { runCatching { it.close() } }
            storage.deleteTeamGroup(groupId)
        }
        addLog("warn", "[GROUP] Deleted Group #$groupId")
        publishSnapshot()
    }

    fun pauseAll() {
        _allPaused.value = true
        groupsMap.keys.toList().forEach { pauseGroup(it) }
    }

    fun resumeAll() {
        _allPaused.value = false
        groupsMap.keys.toList().forEach { resumeGroup(it) }
    }

    fun restartAllActiveGroups() {
        _allPaused.value = false
        _engineRunning.value = true
        groupsMap.keys.toList().forEach { restartGroup(it) }
    }

    fun stopHost() {
        pauseAll()
        _engineRunning.value = false
        networkOptimizer.releaseLocks()
        addLog("warn", "[HOST] Local background host paused")
    }

    fun startHost() {
        _engineRunning.value = true
        networkOptimizer.acquireLocks()
        if (_allPaused.value) {
            resumeAll()
        } else {
            publishSnapshot()
        }
        addLog("success", "[HOST] Local background host active")
    }

    private fun publishSnapshot() {
        val clanMap = _clanInfos.value
        val groupList = groupsMap.values.filter { !it.deleted }
            .sortedByDescending { it.createdAt }
            .map { gr ->
                val mGlory = clanMap[gr.clanId]?.memberGlory ?: emptyMap()
                val bots = gr.storedAccounts.map { sa ->
                    val key = sa.accountId.ifBlank { sa.uid }
                    val br = botsMap[key]
                    val fetchedGlory = mGlory[key] ?: 0L
                    val storedGlory = br?.lastKnownGlory?.get() ?: 0L
                    val gloryVal = maxOf(fetchedGlory, storedGlory)
                    BotUiState(
                        accountId = key,
                        authUid = sa.uid,
                        nickname = br?.nickname ?: sa.nickname,
                        region = gr.region,
                        level = br?.level ?: sa.level,
                        exp = br?.exp ?: sa.exp,
                        likes = br?.likes ?: sa.likes,
                        status = br?.status ?: BotStatus.OFFLINE,
                        isPaused = br?.isPaused ?: gr.isPaused,
                        activeMatches = br?.activeMatches?.get() ?: 0,
                        startedMatches = br?.startedMatches?.get() ?: 0,
                        completedMatches = br?.completedMatches?.get() ?: 0,
                        botGlory = gloryVal,
                        groupId = gr.groupId,
                        clanId = gr.clanId
                    )
                }
                val activeCount = bots.count { it.status.isActiveState() }
                val totalStarted = bots.sumOf { it.startedMatches }
                val totalMatches = bots.sumOf { it.completedMatches }
                val activeMatches = bots.sumOf { it.activeMatches }
                val grpGlory = bots.sumOf { it.botGlory }
                val statusStr = when {
                    gr.isPaused -> "PAUSED"
                    bots.any { it.status == BotStatus.IN_MATCH } -> "IN MATCH"
                    bots.any { it.status == BotStatus.SEARCHING } -> "MATCHMAKING"
                    bots.any { it.status == BotStatus.IN_TEAM } -> "IN TEAM"
                    bots.any { it.status == BotStatus.ONLINE } -> "ONLINE"
                    bots.any { it.status == BotStatus.CONNECTING } -> "CONNECTING"
                    else -> "OFFLINE"
                }
                GroupUiState(
                    groupId = gr.groupId,
                    clanId = gr.clanId,
                    region = gr.region,
                    createdAt = gr.createdAt,
                    teamCode = gr.teamState.teamCode.orEmpty(),
                    status = statusStr,
                    isPaused = gr.isPaused,
                    bots = bots,
                    activeBotsCount = activeCount,
                    totalMatchesStarted = totalStarted,
                    totalMatches = totalMatches,
                    activeMatches = activeMatches,
                    groupGlory = grpGlory
                )
            }
        _groups.value = groupList
        val totalBots = groupList.sumOf { it.bots.size }
        val activeBots = groupList.sumOf { it.activeBotsCount }
        val activeGroups = groupList.count { it.activeBotsCount > 0 && !it.isPaused }
        _allPaused.value = groupList.isNotEmpty() && groupList.all { it.isPaused }

        _overviewStats.value = OverviewStats(
            totalGroups = groupList.size,
            activeGroups = activeGroups,
            totalBots = totalBots,
            activeBots = activeBots,
            totalMatchesStarted = _totalMatchesStarted.get(),
            totalMatchesCompleted = _totalMatchesCompleted.get(),
            totalGlory = _totalGloryEarned.get()
        )
    }

    private suspend fun runIndAccountWorker(gr: GroupRuntime, br: BotRuntime, sa: StoredTeamAccount) {
        while (engineScope.isActive && !gr.deleted) {
            if (br.isPaused || gr.isPaused) {
                updateBotStatus(br, BotStatus.PAUSED)
                delay(800L)
                continue
            }

            updateBotStatus(br, BotStatus.CONNECTING)
            br.forceFreshLogin.set(false)

            var sessionCreds: AccountCredentials? = null
            var gameVer = "1.132.1"
            var resolvedAccId = 0L
            var cycleDoneSignal: AsyncSignal? = null

            try {
                loginSemaphore.withPermit {
                    val vc = accountGenerator.versionConfig("IND")
                    gameVer = vc.remoteVersion.ifBlank { "1.132.1" }
                    val relVer = vc.releaseVersion.ifBlank { Constants.FALLBACK_RELEASE_VERSION }

                    val tokRes = accountGenerator.grantTokenInd(sa.uid, sa.password, vc.gopUrl, gameVer)
                        ?: accountGenerator.grantToken(sa.uid, sa.password, vc.gopUrl, gameVer)?.let {
                            AccountGenerator.GrantTokenResult(it.first, it.second, "4")
                        }
                    if (tokRes == null) {
                        addLog("warn", "[IND AUTH] Token grant failed for ${sa.uid}")
                        return@withPermit
                    }

                    val devId = "Google|${UUID.randomUUID()}"
                    val mlp = AccountGenerator.buildIndRuntimeLoginPayload(tokRes.accessToken, tokRes.openId, devId)
                    val ldp = AccountGenerator.buildIndRuntimeLoginPayload(tokRes.accessToken, tokRes.openId, devId)
                    val loginHost = vc.loginUrl
                        .removePrefix("https://")
                        .removePrefix("http://")
                        .substringBefore('/')
                        .ifBlank { Constants.LOGIN_HOST }
                    val syncTs = accountGenerator.getReferenceTime().first

                    val mlRaw = accountGenerator.sendMajorLogin(mlp, syncTs, loginHost, relVer)
                        ?: if (loginHost != Constants.LOGIN_HOST) {
                            accountGenerator.sendMajorLogin(mlp, syncTs, Constants.LOGIN_HOST, relVer)
                        } else null
                    val parsed = accountGenerator.extractMajorLogin(mlRaw)
                    val accId = parsed?.accountId
                    if (parsed == null || accId == null || accId <= 0L) {
                        addLog("warn", "[IND AUTH] MajorLogin failed for ${sa.uid} ($loginHost)")
                        return@withPermit
                    }

                    resolvedAccId = accId
                    gr.indState.accountIdMap[sa.uid] = accId
                    cycleDoneSignal = gr.indState.cycleDone.getOrPut(accId) { AsyncSignal() }

                    val normServerUrl = Constants.normalizeServerUrl(parsed.url, "IND")
                    val preSetupCreds = AccountCredentials(
                        uid = sa.uid,
                        password = sa.password,
                        accountId = accId.toString(),
                        nickname = br.nickname,
                        region = parsed.region?.ifBlank { null } ?: "IND",
                        level = br.level,
                        exp = br.exp,
                        likes = br.likes,
                        openId = tokRes.openId,
                        accessToken = tokRes.accessToken,
                        token = parsed.jwt,
                        serverTime = parsed.serverTime ?: syncTs,
                        aesAk = parsed.key,
                        ivI = parsed.iv,
                        functionalAddrs = "",
                        informationalAddrs = "",
                        releaseVersion = relVer,
                        clientVersion = gameVer,
                        serverUrl = normServerUrl,
                        loginHost = loginHost,
                        loginPayloadData = ldp,
                        strongholdRaw = parsed.strongholdRaw,
                        cachedAtMs = System.currentTimeMillis()
                    )

                    clanApi.setupIndProfileAndJoinClan(preSetupCreds, gr.clanId) { lvl, msg ->
                        addLog(lvl, msg)
                    }

                    val ld = accountGenerator.getLoginData(
                        payload = ldp,
                        jwt = parsed.jwt,
                        serverUrl = normServerUrl,
                        syncTs = syncTs,
                        relVer = relVer,
                        region = "IND"
                    )
                    if (ld == null || !ld.informationalAddrs.contains(":") || !ld.functionalAddrs.contains(":")) {
                        addLog("warn", "[IND AUTH] Missing GetLoginData server addrs for ${sa.uid}")
                        return@withPermit
                    }

                    sessionCreds = preSetupCreds.copy(
                        level = ld.level.coerceAtLeast(1),
                        exp = ld.exp.coerceAtLeast(0L),
                        likes = ld.likes.coerceAtLeast(0),
                        nickname = ld.nickname?.takeIf { it.isNotBlank() } ?: br.nickname,
                        functionalAddrs = ld.functionalAddrs,
                        informationalAddrs = ld.informationalAddrs
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addLog("warn", "[IND AUTH] Error for ${sa.uid}: ${e.message ?: "login error"}")
                sessionCreds = null
            }

            val creds = sessionCreds
            val cycleDone = cycleDoneSignal
            if (creds == null || cycleDone == null || resolvedAccId <= 0L) {
                val fails = br.consecutiveAuthFailures.incrementAndGet()
                updateBotStatus(br, BotStatus.OFFLINE)
                if (fails >= 3 && !gr.deleted && !br.isPaused && !gr.isPaused) {
                    br.consecutiveAuthFailures.set(0)
                    if (tryReplaceDeadAccountSlot(gr, br, sa)) {
                        return
                    }
                }
                delay(2000L)
                continue
            }
            br.consecutiveAuthFailures.set(0)

            br.level = creds.level
            br.exp = creds.exp
            br.likes = creds.likes
            if (creds.nickname.isNotBlank()) br.nickname = creds.nickname
            br.creds = creds
            accountCreds[br.uid] = creds
            accountCreds[sa.uid] = creds
            storage.saveCachedToken(creds)
            storage.saveBotStats(br.uid, currentBotStats(br))
            publishSnapshot()

            val chatParts = creds.informationalAddrs.split(":")
            val chatIp = chatParts.getOrNull(0)?.trim().orEmpty()
            val chatPort = chatParts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
            val onlineParts = creds.functionalAddrs.split(":")
            val onlineIp = onlineParts.getOrNull(0)?.trim().orEmpty()
            val onlinePort = onlineParts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
            if (chatIp.isBlank() || chatPort <= 0 || onlineIp.isBlank() || onlinePort <= 0) {
                val fails = br.consecutiveAuthFailures.incrementAndGet()
                updateBotStatus(br, BotStatus.OFFLINE)
                if (fails >= 3 && !gr.deleted && !br.isPaused && !gr.isPaused) {
                    br.consecutiveAuthFailures.set(0)
                    if (tryReplaceDeadAccountSlot(gr, br, sa)) {
                        return
                    }
                }
                delay(2000L)
                continue
            }

            val srvTs = creds.serverTime.takeIf { it > 0L } ?: (System.currentTimeMillis() / 1000L)
            val authChat = with(CryptoProto) {
                buildTcpStartupPacket(
                    accountId = resolvedAccId,
                    token = creds.token,
                    serverTime = srvTs,
                    key = creds.aesAk,
                    iv = creds.ivI,
                    region = "IND",
                    typ = "ChaT"
                ).hexToBytes()
            }
            val authOnline = with(CryptoProto) {
                buildTcpStartupPacket(
                    accountId = resolvedAccId,
                    token = creds.token,
                    serverTime = srvTs,
                    key = creds.aesAk,
                    iv = creds.ivI,
                    region = "IND",
                    typ = "OnLine"
                ).hexToBytes()
            }

            val chatReady = CompletableDeferred<Unit>()
            val isLeader = (sa.uid == gr.indState.leaderAuthUid)

            val chatJob = engineScope.launch {
                runIndTcpChat(gr, br, sa, chatIp, chatPort, authChat, chatReady)
            }
            withTimeoutOrNull(8_000L) { chatReady.await() }

            val onlineJob = engineScope.launch {
                runIndTcpOnline(
                    gr = gr,
                    br = br,
                    sa = sa,
                    ip = onlineIp,
                    port = onlinePort,
                    authPacket = authOnline,
                    creds = creds,
                    accountId = resolvedAccId,
                    gameVersion = gameVer,
                    cycleDone = cycleDone
                )
            }

            val leaderJob = if (isLeader) {
                engineScope.launch {
                    runIndAutoPlayLeader(
                        gr = gr,
                        br = br,
                        sa = sa,
                        creds = creds,
                        accountId = resolvedAccId,
                        gameVersion = gameVer
                    )
                }
            } else {
                null
            }

            try {
                while (engineScope.isActive && !gr.deleted && !br.isPaused && !gr.isPaused &&
                    !br.forceFreshLogin.get() && (onlineJob.isActive || chatJob.isActive)
                ) {
                    delay(350L)
                }
            } finally {
                withContext(NonCancellable) {
                    leaderJob?.cancel()
                    onlineJob.cancel()
                    chatJob.cancel()
                    gr.indState.onlineWriters.remove(sa.uid)
                    runCatching { gr.indState.activeSockets.remove("online:${sa.uid}")?.close() }
                    runCatching { gr.indState.activeSockets.remove("chat:${sa.uid}")?.close() }
                    withTimeoutOrNull(800L) {
                        runCatching { leaderJob?.join() }
                        runCatching { onlineJob.join() }
                        runCatching { chatJob.join() }
                    }
                }
            }
        }
    }

    private suspend fun runIndTcpChat(
        gr: GroupRuntime,
        br: BotRuntime,
        sa: StoredTeamAccount,
        ip: String,
        port: Int,
        authPacket: ByteArray,
        readyEvent: CompletableDeferred<Unit>
    ) {
        val region = "IND"
        while (engineScope.isActive && !gr.deleted && !br.isPaused && !gr.isPaused) {
            var sock: Socket? = null
            var hbJob: Job? = null
            try {
                val resolvedIp = withContext(Dispatchers.IO) { networkOptimizer.resolveHostCloudflare(ip) }
                val s = withContext(tcpIoDispatcher) {
                    Socket().apply {
                        connect(InetSocketAddress(resolvedIp, port), 5000)
                        soTimeout = 1500
                        networkOptimizer.configureTcpSocket(this)
                    }
                }
                sock = s
                gr.indState.activeSockets["chat:${sa.uid}"] = s
                val out = s.getOutputStream()
                val input = s.getInputStream()
                withContext(tcpIoDispatcher) {
                    synchronized(out) {
                        out.write(authPacket)
                        out.flush()
                    }
                }
                readyEvent.complete(Unit)

                hbJob = engineScope.launch {
                    val ka = CryptoProto.keepAliveBytes(region)
                    while (isActive && !gr.deleted && !br.isPaused && !gr.isPaused && !s.isClosed) {
                        delay(10_000L)
                        try {
                            withContext(tcpIoDispatcher) {
                                synchronized(out) {
                                    out.write(ka)
                                    out.flush()
                                }
                            }
                        } catch (_: Exception) {
                            break
                        }
                    }
                }

                val acc = TcpFrameBuffer()
                val tmp = ByteArray(16384)
                while (engineScope.isActive && !gr.deleted && !br.isPaused && !gr.isPaused && br.workerGen.get() == gen && !s.isClosed) {
                    val frame = withContext(tcpIoDispatcher) { readNextTcpFrame(input, acc, tmp) }
                    if (frame == null) continue
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                withContext(NonCancellable) {
                    hbJob?.cancel()
                    sock?.let { s ->
                        gr.indState.activeSockets.remove("chat:${sa.uid}", s)
                        runCatching { s.close() }
                    }
                }
            }
            if (!engineScope.isActive || gr.deleted || br.isPaused || gr.isPaused) break
            delay(1_000L)
        }
        readyEvent.complete(Unit)
    }

    private suspend fun runIndTcpOnline(
        gr: GroupRuntime,
        br: BotRuntime,
        sa: StoredTeamAccount,
        ip: String,
        port: Int,
        authPacket: ByteArray,
        creds: AccountCredentials,
        accountId: Long,
        gameVersion: String,
        cycleDone: AsyncSignal,
        gen: Long = br.workerGen.get()
    ) {
        var afterMatch = false
        while (engineScope.isActive && !gr.deleted && !br.isPaused && !gr.isPaused && br.workerGen.get() == gen) {
            var sock: Socket? = null
            var outRef: OutputStream? = null
            var hbJob: Job? = null
            try {
                val resolvedIp = withContext(Dispatchers.IO) { networkOptimizer.resolveHostCloudflare(ip) }
                val s = withContext(tcpIoDispatcher) {
                    Socket().apply {
                        connect(InetSocketAddress(resolvedIp, port), 5000)
                        soTimeout = 1500
                        networkOptimizer.configureTcpSocket(this)
                    }
                }
                sock = s
                afterMatch = false
                gr.indState.activeSockets["online:${sa.uid}"] = s

                val out = s.getOutputStream()
                outRef = out
                val input = s.getInputStream()
                gr.indState.onlineWriters[sa.uid] = out

                withContext(tcpIoDispatcher) {
                    synchronized(out) {
                        out.write(authPacket)
                        out.flush()
                    }
                }

                updateBotStatus(br, BotStatus.ONLINE)

                hbJob = engineScope.launch {
                    val ka = CryptoProto.keepAliveBytes("IND")
                    while (isActive && !gr.deleted && !br.isPaused && !gr.isPaused && !s.isClosed) {
                        delay(10_000L)
                        try {
                            withContext(tcpIoDispatcher) {
                                synchronized(out) {
                                    out.write(ka)
                                    out.flush()
                                }
                            }
                        } catch (_: Exception) {
                            break
                        }
                    }
                }

                cycleDone.set()

                val acc = TcpFrameBuffer()
                val tmp = ByteArray(16384)
                while (engineScope.isActive && !gr.deleted && !br.isPaused && !gr.isPaused && !s.isClosed) {
                    val frame = withContext(tcpIoDispatcher) { readNextTcpFrame(input, acc, tmp) }
                        ?: continue
                    if (frame.size < 5) continue
                    val b0 = frame[0].toInt() and 0xFF
                    val b1 = frame[1].toInt() and 0xFF

                    if (b0 == 0x06 && b1 == 0x00) {
                        val rf = CryptoProto.decodeRawFieldsMulti(frame.copyOfRange(5, frame.size))
                        val f1 = CryptoProto.getFirstVarint(rf, 1)
                        val f2 = CryptoProto.getFirstVarint(rf, 2)
                        val f4 = CryptoProto.getFirstVarint(rf, 4)
                        val f5Bytes = CryptoProto.getFirstBytes(rf, 5)
                        val targetUid = f5Bytes?.let {
                            CryptoProto.getFirstVarint(CryptoProto.decodeRawFieldsMulti(it), 1)
                        }
                        if (f1 == accountId && f2 == 6L && f4 == 1L && targetUid != null && targetUid > 0L) {
                            engineScope.launch { clanApi.confirmFriendRequestInd(creds, targetUid) }
                        }
                        continue
                    }

                    if (b0 == 0x05 && b1 == 0x00) {
                        val rf = CryptoProto.decodeRawFieldsMulti(frame.copyOfRange(5, frame.size))
                        val f1 = CryptoProto.getFirstVarint(rf, 1)
                        val f2 = CryptoProto.getFirstVarint(rf, 2)
                        val f4 = CryptoProto.getFirstVarint(rf, 4)
                        val f5Bytes = CryptoProto.getFirstBytes(rf, 5)
                        if (f1 != accountId || f2 != 5L || f5Bytes == null) continue
                        val r5 = CryptoProto.decodeRawFieldsMulti(f5Bytes)

                        if (f4 == 3L) {
                            val ownerUid = CryptoProto.getFirstVarint(r5, 1)
                            val groupId = CryptoProto.getFirstString(r5, 8)
                            if (ownerUid != null && ownerUid > 0L && !groupId.isNullOrBlank()) {
                                val acceptPkt = CryptoProto.acceptTeamInvitePacket(
                                    targetUid = ownerUid,
                                    groupId = groupId,
                                    key = creds.aesAk,
                                    iv = creds.ivI,
                                    region = "IND",
                                    gameVersion = gameVersion
                                )
                                withContext(tcpIoDispatcher) {
                                    synchronized(out) {
                                        out.write(acceptPkt)
                                        out.flush()
                                    }
                                }
                                updateBotStatus(br, BotStatus.IN_TEAM)
                            }
                        } else if (f4 == 6L || f4 == 58L) {
                            val allRealIds = gr.indState.accountIdMap.values.toSet()
                            val leaderRealId = gr.indState.leaderAuthUid?.let { gr.indState.accountIdMap[it] }
                            val expected = allRealIds.size - 1
                            var selfInRoster = false
                            if (expected > 0) {
                                val joinedBots = r5[6].orEmpty().count { rfMember ->
                                    val mb = (rfMember as? CryptoProto.RawField.Bytes)?.value ?: return@count false
                                    val mId = CryptoProto.getFirstVarint(CryptoProto.decodeRawFieldsMulti(mb), 1)
                                        ?: return@count false
                                    if (mId == accountId) selfInRoster = true
                                    mId in allRealIds && mId != leaderRealId
                                }
                                if (selfInRoster && br.status == BotStatus.ONLINE) {
                                    updateBotStatus(br, BotStatus.IN_TEAM)
                                }
                                if (joinedBots >= expected) {
                                    gr.indState.allJoined.set()
                                }
                            }
                        }
                        continue
                    }

                    if (b0 == 0x03 && b1 == 0x00) {
                        val rf = CryptoProto.decodeRawFieldsMulti(frame.copyOfRange(5, frame.size))
                        val f4 = CryptoProto.getFirstVarint(rf, 4)
                        val f5Bytes = CryptoProto.getFirstBytes(rf, 5) ?: continue
                        val r5 = CryptoProto.decodeRawFieldsMulti(f5Bytes)

                        if (f4 == 11L) {
                            if (gr.indState.queued.compareAndSet(false, true)) {
                                addLog("info", "[IND QUEUE] Squad #${gr.groupId.takeLast(6)} searching BR match")
                            }
                            updateBotStatus(br, BotStatus.SEARCHING)
                            continue
                        }

                        if (f4 == 5L) {
                            cycleDone.clear()
                            gr.indState.onlineWriters.remove(sa.uid, out)
                            hbJob.cancel()
                            gr.indState.activeSockets.remove("online:${sa.uid}", s)
                            runCatching { s.close() }

                            val matchCalledAtMs = System.currentTimeMillis()
                            val parsedMf = parseMatchFoundPacket(frame)
                            val mfAccId = CryptoProto.getFirstVarint(rf, 1) ?: parsedMf?.accountId ?: accountId
                            val matchId = CryptoProto.getFirstVarint(r5, 1) ?: parsedMf?.blockVal ?: 0L
                            val serverIpPort = CryptoProto.getFirstString(r5, 2) ?: parsedMf?.serverIpPort.orEmpty()
                            val udpKeyHex = CryptoProto.getFirstString(r5, 3) ?: parsedMf?.udpKey.orEmpty()
                            val jwtMatch = CryptoProto.getFirstString(r5, 4) ?: parsedMf?.token.orEmpty()
                            val mapId = (CryptoProto.getFirstVarint(r5, 6) ?: parsedMf?.mapId?.toLong() ?: 1L).toInt()
                            val gameMode = (CryptoProto.getFirstVarint(r5, 7) ?: parsedMf?.gameMode?.toLong() ?: 1L).toInt()
                            val matchCode = CryptoProto.getFirstString(r5, 42)
                                ?: CryptoProto.getFirstString(rf, 42)
                                ?: parsedMf?.matchCode
                                ?: "01234"

                            if (matchId == 0L || gr.indState.seenMatches.add(matchId)) {
                                val mNo = gr.indState.matchCounter.incrementAndGet()
                                gr.indState.queued.set(false)
                                gr.lastMatchStartedAtMs.set(System.currentTimeMillis())
                                addLog("success", "[IND MATCH #$mNo] Found ID=$matchId Server=$serverIpPort")
                                gr.indState.matchFoundEvent.set()
                            }

                            if (serverIpPort.isNotBlank() && jwtMatch.isNotBlank() && udpKeyHex.isNotBlank()) {
                                val list = matchJobsByUid.getOrPut(br.uid) { Collections.synchronizedList(ArrayList()) }
                                val mJob = engineScope.launch {
                                    var countedStart = false
                                    updateBotStatus(br, BotStatus.IN_MATCH)
                                    try {
                                        udpRunner.playGameInd(
                                            serverIpPort = serverIpPort,
                                            udpKeyHex = udpKeyHex,
                                            matchCode = matchCode,
                                            accountId = mfAccId,
                                            matchId = matchId,
                                            gameMode = gameMode,
                                            mapId = mapId,
                                            jwtToken = jwtMatch,
                                            region = creds.region.ifBlank { "IND" },
                                            gameVersion = gameVersion,
                                            strongholdRaw = creds.strongholdRaw,
                                            matchIndex = br.startedMatches.get() + 1,
                                            isPaused = { shouldAbortRunningMatch(gr.deleted) },
                                            onLog = { lvl, msg -> addLog(lvl, msg) },
                                            onMatchStarted = {
                                                if (!countedStart) {
                                                    countedStart = true
                                                    gr.lastMatchStartedAtMs.set(System.currentTimeMillis())
                                                    val sCount = br.startedMatches.incrementAndGet()
                                                    _totalMatchesStarted.incrementAndGet()
                                                    br.activeMatches.incrementAndGet()
                                                    addActivityEvent(
                                                        botUid = br.uid,
                                                        botName = br.nickname,
                                                        groupId = gr.groupId,
                                                        clanId = gr.clanId,
                                                        eventType = "MATCH_START",
                                                        summary = "${br.nickname} started IND match #$sCount ($serverIpPort)",
                                                        gloryTotal = br.lastKnownGlory.get()
                                                    )
                                                    storage.saveBotStats(br.uid, currentBotStats(br))
                                                    publishSnapshot()
                                                }
                                            },
                                            onMatchCompleted = {
                                                val cCount = br.completedMatches.incrementAndGet()
                                                _totalMatchesCompleted.incrementAndGet()
                                                val newTotalGlory = _totalGloryEarned.addAndGet(1L)
                                                storage.addGlory(1L)
                                                storage.saveBotStats(br.uid, currentBotStats(br))
                                                addActivityEvent(
                                                    botUid = br.uid,
                                                    botName = br.nickname,
                                                    groupId = gr.groupId,
                                                    clanId = gr.clanId,
                                                    eventType = "MATCH_END",
                                                    summary = "${br.nickname} completed IND match #$cCount (+Glory)",
                                                    gloryTotal = br.lastKnownGlory.get().takeIf { it > 0L } ?: newTotalGlory
                                                )
                                                publishSnapshot()
                                                engineScope.launch { refreshAllClans(force = true, minCooldownMs = 1_500L) }
                                                val nowR = System.currentTimeMillis()
                                                if (nowR - br.lastProfileRefreshMs >= 20_000L) {
                                                    br.lastProfileRefreshMs = nowR
                                                    engineScope.launch { refreshAccountProfile(br, gr, sa) }
                                                }
                                            }
                                        )
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (t: Throwable) {
                                        addLog("warn", "[IND MATCH] ${t.message ?: t.javaClass.simpleName}")
                                    } finally {
                                        val rem = if (countedStart) br.activeMatches.decrementAndGet().coerceAtLeast(0) else br.activeMatches.get()
                                        if (!gr.deleted && !br.isPaused && !gr.isPaused && rem == 0 && br.status == BotStatus.IN_MATCH) {
                                            br.status = if (gr.indState.onlineWriters.containsKey(sa.uid)) BotStatus.ONLINE else BotStatus.OFFLINE
                                        }
                                        publishSnapshot()
                                    }
                                }
                                synchronized(list) {
                                    list.removeAll { !it.isActive }
                                    list.add(mJob)
                                }
                                mJob.invokeOnCompletion {
                                    synchronized(list) { list.remove(mJob) }
                                }
                            }

                            val leftMs = 3_000L - (System.currentTimeMillis() - matchCalledAtMs)
                            if (leftMs > 0L) delay(leftMs)
                            afterMatch = true
                            break
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                outRef?.let { gr.indState.onlineWriters.remove(sa.uid, it) }
                if (!engineScope.isActive || gr.deleted || br.isPaused || gr.isPaused || br.workerGen.get() != gen) break
                delay(if (afterMatch) 300L else 1_000L)
            } finally {
                withContext(NonCancellable) {
                    hbJob?.cancel()
                    outRef?.let { gr.indState.onlineWriters.remove(sa.uid, it) }
                    sock?.let { s ->
                        gr.indState.activeSockets.remove("online:${sa.uid}", s)
                        runCatching { s.close() }
                    }
                    if (br.workerGen.get() == gen && !gr.deleted && !br.isPaused && !gr.isPaused && !afterMatch) {
                        updateBotStatus(br, BotStatus.OFFLINE)
                    }
                }
            }
            if (!engineScope.isActive || gr.deleted || br.isPaused || gr.isPaused || br.workerGen.get() != gen) break
            if (!afterMatch) {
                delay(1_000L)
            }
        }
    }

    private suspend fun runIndAutoPlayLeader(
        gr: GroupRuntime,
        br: BotRuntime,
        sa: StoredTeamAccount,
        creds: AccountCredentials,
        accountId: Long,
        gameVersion: String,
        gen: Long = br.workerGen.get()
    ) {
        try {
            val total = gr.storedAccounts.size.coerceAtLeast(1)
            var cycle = 0

            for (i in 0 until 20) {
                if (!engineScope.isActive || gr.deleted || br.isPaused || gr.isPaused || br.workerGen.get() != gen) return
                if (gr.indState.accountIdMap.size >= total && gr.indState.onlineWriters.containsKey(sa.uid)) {
                    break
                }
                delay(500L)
            }

            while (engineScope.isActive && !gr.deleted && !br.isPaused && !gr.isPaused && br.workerGen.get() == gen) {
                val ow = gr.indState.onlineWriters[sa.uid]
                if (ow == null) {
                    delay(500L)
                    continue
                }

                cycle++
                addLog("info", "[IND READY] Round #$cycle · ${gr.indState.accountIdMap.size}/$total bots online")
                gr.indState.allJoined.clear()
                gr.indState.matchFoundEvent.clear()
                gr.indState.queued.set(false)

                val createPkt = CryptoProto.createTeamPacket(
                    key = creds.aesAk,
                    iv = creds.ivI,
                    region = "IND",
                    gameVersion = gameVersion
                )
                try {
                    withContext(tcpIoDispatcher) {
                        synchronized(ow) {
                            ow.write(createPkt)
                            ow.flush()
                        }
                    }
                    updateBotStatus(br, BotStatus.IN_TEAM)
                } catch (_: Exception) {
                    delay(500L)
                    continue
                }

                delay(1_000L)

                val others = gr.storedAccounts.filter { it.uid != sa.uid }
                for (other in others) {
                    if (!engineScope.isActive || gr.deleted || br.isPaused || gr.isPaused || br.workerGen.get() != gen) return
                    val realId = gr.indState.accountIdMap[other.uid] ?: continue
                    val curOw = gr.indState.onlineWriters[sa.uid] ?: break
                    val invPkt = CryptoProto.invitePlayerInTeamPacket(
                        targetUid = realId,
                        key = creds.aesAk,
                        iv = creds.ivI,
                        region = "IND"
                    )
                    try {
                        withContext(tcpIoDispatcher) {
                            synchronized(curOw) {
                                curOw.write(invPkt)
                                curOw.flush()
                            }
                        }
                    } catch (_: Exception) {
                    }
                    delay(300L)
                }

                val full = gr.indState.allJoined.await(5_000L)
                if (full) {
                    addLog("success", "[IND TEAM] Full squad $total/$total joined")
                }

                val ev = gr.indState.cycleDone[accountId]
                ev?.clear()

                val curOwStart = gr.indState.onlineWriters[sa.uid]
                if (curOwStart != null) {
                    val startPkt = CryptoProto.startMatchTeamPacket(
                        accountId = accountId,
                        key = creds.aesAk,
                        iv = creds.ivI,
                        region = "IND"
                    )
                    try {
                        withContext(tcpIoDispatcher) {
                            synchronized(curOwStart) {
                                curOwStart.write(startPkt)
                                curOwStart.flush()
                            }
                        }
                        gr.storedAccounts.forEach { memberSa ->
                            if (gr.indState.onlineWriters.containsKey(memberSa.uid)) {
                                val memberKey = memberSa.accountId.ifBlank { memberSa.uid }
                                botsMap[memberKey]?.let { memberBr ->
                                    updateBotStatus(memberBr, BotStatus.SEARCHING)
                                }
                            }
                        }
                    } catch (_: Exception) {
                    }
                }

                if (ev != null) {
                    ev.await(60_000L)
                } else {
                    delay(5_000L)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            addLog("warn", "[IND LEADER] ${t.message ?: t.javaClass.simpleName}")
        }
    }
}
