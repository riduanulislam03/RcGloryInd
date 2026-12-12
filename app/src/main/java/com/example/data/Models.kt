package com.example.data

import com.example.core.Constants

enum class BotStatus {
    IN_MATCH,
    SEARCHING,
    IN_TEAM,
    ONLINE,
    CONNECTING,
    PAUSED,
    ERROR,
    OFFLINE;

    fun displayLabel(): String = when (this) {
        IN_MATCH -> "In Match"
        SEARCHING -> "Matchmaking"
        IN_TEAM -> "In Team"
        ONLINE -> "Online"
        CONNECTING -> "Connecting"
        PAUSED -> "Paused"
        ERROR -> "Offline"
        OFFLINE -> "Offline"
    }

    fun isActiveState(): Boolean = this in setOf(IN_MATCH, SEARCHING, IN_TEAM, ONLINE, CONNECTING)
}

data class AccountCredentials(
    val uid: String,
    val password: String,
    val accountId: String,
    val nickname: String,
    val region: String,
    val level: Int = 1,
    val exp: Long = 0L,
    val likes: Int = 0,
    val openId: String = "",
    val accessToken: String = "",
    val platform: String = "4",
    val token: String = "",
    val serverTime: Long = 0L,
    val aesAk: ByteArray = Constants.AES_KEY,
    val ivI: ByteArray = Constants.AES_IV,
    val functionalAddrs: String = Constants.DEFAULT_FUNCTIONAL_ADDR,
    val informationalAddrs: String = Constants.DEFAULT_INFO_ADDR,
    val releaseVersion: String = Constants.FALLBACK_RELEASE_VERSION,
    val clientVersion: String = Constants.FALLBACK_CLIENT_VERSION,
    val serverUrl: String = "",
    val loginHost: String = Constants.LOGIN_HOST,
    val loginPayloadData: ByteArray = ByteArray(0),
    val strongholdRaw: String = "",
    val cachedAtMs: Long = System.currentTimeMillis()
)

data class StoredTeamAccount(
    val uid: String,
    val password: String,
    val accountId: String,
    val nickname: String,
    val level: Int = 1,
    val exp: Long = 0L,
    val likes: Int = 0,
    val jwtToken: String = "",
    val serverUrl: String = "",
    val functionalAddrs: String = "",
    val informationalAddrs: String = "",
    val serverTime: Long = 0L,
    val aesAkHex: String = "",
    val ivIHex: String = ""
)

data class StoredTeamGroup(
    val groupId: String,
    val clanId: String,
    val region: String,
    val createdAt: Long,
    val accounts: List<StoredTeamAccount>
)

data class BotUiState(
    val accountId: String,
    val authUid: String,
    val nickname: String,
    val region: String,
    val level: Int = 1,
    val exp: Long = 0L,
    val likes: Int = 0,
    val status: BotStatus = BotStatus.CONNECTING,
    val isPaused: Boolean = false,
    val activeMatches: Int = 0,
    val startedMatches: Int = 0,
    val completedMatches: Int = 0,
    val botGlory: Long = 0L,
    val groupId: String = "",
    val clanId: String = ""
)

data class GroupUiState(
    val groupId: String,
    val clanId: String,
    val region: String,
    val createdAt: Long,
    val teamCode: String = "",
    val status: String = "IDLE",
    val isPaused: Boolean = false,
    val bots: List<BotUiState> = emptyList(),
    val activeBotsCount: Int = 0,
    val totalMatchesStarted: Int = 0,
    val totalMatches: Int = 0,
    val activeMatches: Int = 0,
    val groupGlory: Long = 0L
)

data class ClanHistoryPoint(
    val timestampSec: Long,
    val timeLabel: String,
    val totalGlory: Long,
    val weeklyGlory: Long,
    val weeklyGained: Long,
    val totalGained: Long
)

data class ClanInfoUiState(
    val ok: Boolean = true,
    val clanId: String,
    val clanName: String = "Guild",
    val captainUid: Long = 0L,
    val level: Int = 1,
    val capacity: Int = 55,
    val memberCount: Int = 0,
    val slogan: String = "",
    val region: String = "BD",
    val honorPoints: Long = 0L,
    val totalGlory: Long = 0L,
    val weeklyGlory: Long = 0L,
    val initialTotalGlory: Long = 0L,
    val initialWeeklyGlory: Long = 0L,
    val totalGained: Long = 0L,
    val weeklyGained: Long = 0L,
    val syncOk: Boolean = false,
    val updatedAtSec: Long = 0L,
    val memberGlory: Map<String, Long> = emptyMap(),
    val history: List<ClanHistoryPoint> = emptyList()
)

data class LaunchProgressState(
    val active: Boolean = false,
    val outcome: String = "", // "", "success", "failed"
    val step: Int = 1,
    val done: Int = 0,
    val total: Int = 4,
    val region: String = "BD",
    val clanId: String = "",
    val startedAtMs: Long = 0L,
    val stageText: String = "",
    val squadCurrent: Int = 0,
    val squadTotal: Int = 1,
    val cancelRequested: Boolean = false
)

data class LogEntry(
    val id: Long,
    val timeLabel: String,
    val level: String, // "info", "success", "warn", "error"
    val message: String
)

data class BotActivityEvent(
    val id: Long,
    val timestampSec: Long,
    val botUid: String,
    val botName: String,
    val groupId: String,
    val clanId: String,
    val eventType: String, // "SQUAD_ADDED", "MATCH_STARTED", "MATCH_COMPLETED", "GLORY_GAINED"
    val summary: String,
    val gloryTotal: Long = 0L
)

data class OverviewStats(
    val totalGroups: Int = 0,
    val activeGroups: Int = 0,
    val totalBots: Int = 0,
    val activeBots: Int = 0,
    val totalMatchesStarted: Long = 0L,
    val totalMatchesCompleted: Long = 0L,
    val totalGlory: Long = 0L
)
