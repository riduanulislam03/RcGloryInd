package com.example.ui

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.RcGloryApplication
import com.example.core.AppUpdateState
import com.example.core.BoostConfig
import com.example.core.Constants
import com.example.core.NetworkTelemetry
import com.example.core.UserUsageState
import com.example.data.BotActivityEvent
import com.example.data.ClanInfoUiState
import com.example.data.GroupUiState
import com.example.data.LaunchProgressState
import com.example.data.LogEntry
import com.example.data.OverviewStats
import com.example.service.RcGloryService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DashboardViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as RcGloryApplication
    private val engine = app.engine
    private val networkOptimizer = app.networkOptimizer
    private val updateManager = app.updateManager

    val groups: StateFlow<List<GroupUiState>> = engine.groups
    val clanInfos: StateFlow<Map<String, ClanInfoUiState>> = engine.clanInfos
    val launchProgress: StateFlow<LaunchProgressState> = engine.launchProgress
    val logs: StateFlow<List<LogEntry>> = engine.logs
    val activityEvents: StateFlow<List<BotActivityEvent>> = engine.activityEvents
    val overviewStats: StateFlow<OverviewStats> = engine.overviewStats
    val engineRunning: StateFlow<Boolean> = engine.engineRunning
    val allPaused: StateFlow<Boolean> = engine.allPaused
    val lastSyncSec: StateFlow<Long> = engine.lastSyncSec

    val boostConfig: StateFlow<BoostConfig> = networkOptimizer.config
    val networkTelemetry: StateFlow<NetworkTelemetry> = networkOptimizer.telemetry
    val appUpdateState: StateFlow<AppUpdateState> = updateManager.state
    val userUsageState: StateFlow<UserUsageState> = updateManager.usageState

    private val _selectedServer = MutableStateFlow("BD")
    val selectedServer: StateFlow<String> = _selectedServer.asStateFlow()

    private val _guildIdInput = MutableStateFlow("")
    val guildIdInput: StateFlow<String> = _guildIdInput.asStateFlow()

    private val _squadCountInput = MutableStateFlow(1)
    val squadCountInput: StateFlow<Int> = _squadCountInput.asStateFlow()

    private val _formError = MutableStateFlow<String?>(null)
    val formError: StateFlow<String?> = _formError.asStateFlow()

    private val _detailsGroupId = MutableStateFlow<String?>(null)
    val detailsGroupId: StateFlow<String?> = _detailsGroupId.asStateFlow()

    private val _showOverviewModal = MutableStateFlow(false)
    val showOverviewModal: StateFlow<Boolean> = _showOverviewModal.asStateFlow()

    private val _showLogsModal = MutableStateFlow(false)
    val showLogsModal: StateFlow<Boolean> = _showLogsModal.asStateFlow()

    private val _showNotificationsModal = MutableStateFlow(false)
    val showNotificationsModal: StateFlow<Boolean> = _showNotificationsModal.asStateFlow()

    private val _showAboutScreen = MutableStateFlow(false)
    val showAboutScreen: StateFlow<Boolean> = _showAboutScreen.asStateFlow()

    private val _confirmDeleteGroupId = MutableStateFlow<String?>(null)
    val confirmDeleteGroupId: StateFlow<String?> = _confirmDeleteGroupId.asStateFlow()

    private val _isIgnoringBatteryOpt = MutableStateFlow(networkOptimizer.isIgnoringBatteryOptimizations())
    val isIgnoringBatteryOpt: StateFlow<Boolean> = _isIgnoringBatteryOpt.asStateFlow()

    private val _canDrawOverlays = MutableStateFlow(Settings.canDrawOverlays(app))
    val canDrawOverlays: StateFlow<Boolean> = _canDrawOverlays.asStateFlow()

    init {
        viewModelScope.launch {
            engine.initializeAndAutoload()
        }
        updateManager.triggerImmediateCheck()
    }

    fun selectServer(server: String) {
        _selectedServer.value = server
        _formError.value = null
    }

    fun updateGuildId(value: String) {
        _guildIdInput.value = value.filter { it.isDigit() }
        _formError.value = null
    }

    fun updateSquadCount(count: Int) {
        _squadCountInput.value = count.coerceIn(1, Constants.MAX_SQUADS_PER_GUILD)
        _formError.value = null
    }

    fun launchGuild() {
        val cid = _guildIdInput.value.trim()
        val count = _squadCountInput.value.coerceIn(1, Constants.MAX_SQUADS_PER_GUILD)
        if (cid.isEmpty() || !cid.all { it.isDigit() }) {
            _formError.value = "Please enter a valid numeric Guild ID"
            return
        }
        val existingInGuild = groups.value.count { it.clanId == cid }
        if (existingInGuild + count > Constants.MAX_SQUADS_PER_GUILD) {
            val left = (Constants.MAX_SQUADS_PER_GUILD - existingInGuild).coerceAtLeast(0)
            _formError.value = "Max ${Constants.MAX_SQUADS_PER_GUILD} squads allowed per guild ($left slots left)"
            return
        }
        _formError.value = null
        RcGloryService.start(app)
        engine.launchGuildSquads(_selectedServer.value, cid, count)
    }

    fun stopRemainingLaunch() = engine.requestStopRemainingLaunch()
    fun dismissLaunchProgress() = engine.dismissLaunchProgress()

    fun openDetails(groupId: String) {
        _detailsGroupId.value = groupId
    }

    fun closeDetails() {
        _detailsGroupId.value = null
    }

    fun openOverviewModal() {
        _showOverviewModal.value = true
    }

    fun closeOverviewModal() {
        _showOverviewModal.value = false
    }

    fun openLogsModal() {
        _showLogsModal.value = true
    }

    fun closeLogsModal() {
        _showLogsModal.value = false
    }

    fun openNotificationsModal() {
        _showNotificationsModal.value = true
    }

    fun closeNotificationsModal() {
        _showNotificationsModal.value = false
    }

    fun openAboutScreen() {
        _showAboutScreen.value = true
        updateManager.triggerUsageSync()
    }

    fun closeAboutScreen() {
        _showAboutScreen.value = false
    }

    fun retryUserSync() {
        updateManager.triggerUsageSync()
    }

    fun requestDeleteGroup(groupId: String) {
        _confirmDeleteGroupId.value = groupId
    }

    fun dismissDeleteGroup() {
        _confirmDeleteGroupId.value = null
    }

    fun confirmDeleteGroup() {
        val gid = _confirmDeleteGroupId.value ?: return
        _confirmDeleteGroupId.value = null
        engine.deleteGroup(gid)
    }

    fun restartGroup(groupId: String) = engine.restartGroup(groupId)
    fun pauseGroup(groupId: String) = engine.pauseGroup(groupId)
    fun resumeGroup(groupId: String) = engine.resumeGroup(groupId)
    fun togglePauseAll() {
        if (allPaused.value) engine.resumeAll() else engine.pauseAll()
    }

    fun syncNow() = engine.refreshAllClansNow()
    fun clearLogs() = engine.clearLogs()

    fun isIgnoringBatteryOptimizations(): Boolean = networkOptimizer.isIgnoringBatteryOptimizations()

    fun refreshPermissionsStatus() {
        _isIgnoringBatteryOpt.value = networkOptimizer.isIgnoringBatteryOptimizations()
        _canDrawOverlays.value = Settings.canDrawOverlays(app)
    }

    fun refreshBatteryOptimizationStatus() {
        refreshPermissionsStatus()
    }

    fun toggleMasterBoost() {
        engine.updateBoostConfig { it.copy(boostEnabled = !it.boostEnabled) }
    }

    fun toggleDoh() {
        engine.updateBoostConfig { it.copy(dohEnabled = !it.dohEnabled) }
    }

    fun toggleTcpNoDelay() {
        engine.updateBoostConfig { it.copy(tcpNoDelayEnabled = !it.tcpNoDelayEnabled) }
    }

    fun toggleUdpLargeBuffer() {
        engine.updateBoostConfig { it.copy(udpLargeBufferEnabled = !it.udpLargeBufferEnabled) }
    }

    fun toggleWakeWifiLock() {
        engine.updateBoostConfig { it.copy(wakeAndWifiLockEnabled = !it.wakeAndWifiLockEnabled) }
    }

    fun ensureHostServiceRunning() {
        RcGloryService.start(app)
    }
}
