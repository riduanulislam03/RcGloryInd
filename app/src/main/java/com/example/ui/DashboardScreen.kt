package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.Constants
import com.example.core.NetworkTelemetry
import com.example.data.BotStatus
import com.example.data.BotUiState
import com.example.data.ClanInfoUiState
import com.example.data.GroupUiState
import com.example.service.RcGloryService
import com.example.ui.components.AboutScreenOverlay
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.ForceUpdateDialog
import com.example.ui.components.GroupDetailsDialog
import com.example.ui.components.InsetStatCell
import com.example.ui.components.LaunchProgressDialog
import com.example.ui.components.LiveLogsDialog
import com.example.ui.components.NotificationsDialog
import com.example.ui.components.OverviewBoostDialog
import com.example.ui.components.formatDurationSec
import com.example.ui.theme.BgBase
import com.example.ui.theme.BgCard
import com.example.ui.theme.BgCardElev
import com.example.ui.theme.BgInset
import com.example.ui.theme.BgSurface
import com.example.ui.theme.BorderStrong
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonBorder
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.CrimsonSoft
import com.example.ui.theme.EmeraldBorder
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.GoldBorder
import com.example.ui.theme.GoldDark
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.GoldSoft
import com.example.ui.theme.SkyBlue
import com.example.ui.theme.SkyBlueBorder
import com.example.ui.theme.SkyBlueSoft
import com.example.ui.theme.SoftPurple
import com.example.ui.theme.SoftPurpleBorder
import com.example.ui.theme.SoftPurpleSoft
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun DashboardScreen(viewModel: DashboardViewModel) {
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val clanInfos by viewModel.clanInfos.collectAsStateWithLifecycle()
    val launchProgress by viewModel.launchProgress.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val overviewStats by viewModel.overviewStats.collectAsStateWithLifecycle()
    val engineRunning by viewModel.engineRunning.collectAsStateWithLifecycle()
    val allPaused by viewModel.allPaused.collectAsStateWithLifecycle()
    val lastSyncSec by viewModel.lastSyncSec.collectAsStateWithLifecycle()
    val boostConfig by viewModel.boostConfig.collectAsStateWithLifecycle()
    val telemetry by viewModel.networkTelemetry.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val userUsageState by viewModel.userUsageState.collectAsStateWithLifecycle()

    val selectedServer by viewModel.selectedServer.collectAsStateWithLifecycle()
    val guildIdInput by viewModel.guildIdInput.collectAsStateWithLifecycle()
    val squadCountInput by viewModel.squadCountInput.collectAsStateWithLifecycle()
    val formError by viewModel.formError.collectAsStateWithLifecycle()
    val detailsGroupId by viewModel.detailsGroupId.collectAsStateWithLifecycle()
    val showOverviewModal by viewModel.showOverviewModal.collectAsStateWithLifecycle()
    val showLogsModal by viewModel.showLogsModal.collectAsStateWithLifecycle()
    val showNotificationsModal by viewModel.showNotificationsModal.collectAsStateWithLifecycle()
    val showAboutScreen by viewModel.showAboutScreen.collectAsStateWithLifecycle()
    val confirmDeleteGroupId by viewModel.confirmDeleteGroupId.collectAsStateWithLifecycle()
    val isIgnoringBatteryOpt by viewModel.isIgnoringBatteryOpt.collectAsStateWithLifecycle()
    val canDrawOverlays by viewModel.canDrawOverlays.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(Unit) {
        while (true) {
            nowSec = System.currentTimeMillis() / 1000L
            delay(1000L)
        }
    }

    val groupsByGuild = remember(groups) {
        groups.groupBy { it.clanId.ifBlank { "default" } }
    }

    Scaffold(
        containerColor = BgBase,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            DashboardTopBar(
                isConnected = telemetry.isConnected,
                hasUnreadNotifications = groups.isNotEmpty(),
                canDrawOverlays = canDrawOverlays,
                onPopupClick = {
                    if (Settings.canDrawOverlays(context)) {
                        RcGloryService.showOverlay(context, force = true)
                    } else {
                        openOverlayPermissionSettings(context)
                    }
                },
                onBellClick = viewModel::openNotificationsModal,
                onProfileClick = viewModel::openAboutScreen
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                contentPadding = PaddingValues(horizontal = 15.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "host_boost_strip") {
                    LocalHostBoostBar(
                        hostActive = engineRunning,
                        boostEnabled = boostConfig.boostEnabled,
                        telemetry = telemetry,
                        allPaused = allPaused,
                        hasGroups = groups.isNotEmpty(),
                        onToggleBoost = viewModel::toggleMasterBoost,
                        onOpenBoostOverview = viewModel::openOverviewModal,
                        onOpenLogs = viewModel::openLogsModal,
                        onTogglePauseAll = viewModel::togglePauseAll
                    )
                }

                if (!isIgnoringBatteryOpt) {
                    item(key = "bg_permission_banner") {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("background_permission_banner"),
                            shape = RoundedCornerShape(14.dp),
                            color = GoldSoft,
                            border = BorderStroke(1.dp, GoldBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.BatteryChargingFull,
                                        contentDescription = stringResource(R.string.bg_permission_title),
                                        tint = GoldPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text(
                                            text = stringResource(R.string.bg_permission_title),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = stringResource(R.string.bg_permission_desc),
                                            fontSize = 10.5.sp,
                                            color = TextSecondary
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            context.startActivity(
                                                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                                    data = Uri.parse("package:${context.packageName}")
                                                }
                                            )
                                        } catch (_: Exception) {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("allow_background_banner_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, GoldBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary)
                                ) {
                                    Text(
                                        text = stringResource(R.string.bg_permission_allow),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }

                if (!canDrawOverlays) {
                    item(key = "overlay_permission_banner") {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("overlay_permission_banner"),
                            shape = RoundedCornerShape(14.dp),
                            color = SkyBlueSoft,
                            border = BorderStroke(1.dp, SkyBlueBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PictureInPictureAlt,
                                        contentDescription = stringResource(R.string.overlay_permission_title),
                                        tint = SkyBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text(
                                            text = stringResource(R.string.overlay_permission_title),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = stringResource(R.string.overlay_permission_desc),
                                            fontSize = 10.5.sp,
                                            color = TextSecondary
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = { openOverlayPermissionSettings(context) },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("allow_overlay_banner_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, SkyBlueBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SkyBlue)
                                ) {
                                    Text(
                                        text = stringResource(R.string.overlay_permission_allow),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "launch_card") {
                    LaunchNewGuildCard(
                        selectedServer = selectedServer,
                        guildId = guildIdInput,
                        squadCount = squadCountInput,
                        formError = formError,
                        isLaunching = launchProgress.active && launchProgress.outcome.isEmpty(),
                        launchOutcome = launchProgress.outcome,
                        onSelectServer = viewModel::selectServer,
                        onGuildIdChange = viewModel::updateGuildId,
                        onSquadCountChange = viewModel::updateSquadCount,
                        onLaunchClick = viewModel::launchGuild
                    )
                }

                if (groups.isEmpty()) {
                    item(key = "empty_guilds") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(15.dp),
                            color = BgCard,
                            border = BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Groups,
                                    contentDescription = null,
                                    tint = TextMuted,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "No Active Guild Squads Hosted",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Tap Launch New Guild above, enter a Guild ID, and tap LAUNCH GUILD to auto-generate guest accounts and host squads locally.",
                                    fontSize = 11.5.sp,
                                    color = TextMuted
                                )
                            }
                        }
                    }
                } else {
                    groupsByGuild.forEach { (clanId, guildGroups) ->
                        val clanInfo = clanInfos[clanId]
                        item(key = "guild_hero_$clanId") {
                            GuildSectionHeaderAndOverview(
                                clanId = clanId,
                                clanInfo = clanInfo,
                                guildGroups = guildGroups
                            )
                        }

                        guildGroups.forEach { group ->
                            item(key = "group_${group.groupId}") {
                                SquadGroupCard(
                                    group = group,
                                    nowSec = nowSec,
                                    onRestart = { viewModel.restartGroup(group.groupId) },
                                    onTogglePause = {
                                        if (group.isPaused) viewModel.resumeGroup(group.groupId)
                                        else viewModel.pauseGroup(group.groupId)
                                    },
                                    onDetails = { viewModel.openDetails(group.groupId) },
                                    onDelete = { viewModel.requestDeleteGroup(group.groupId) }
                                )
                            }
                        }
                    }
                }

                item(key = "footer_spacer") {
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }

    // Modals
    LaunchProgressDialog(
        state = launchProgress,
        onStopRemaining = viewModel::stopRemainingLaunch,
        onDismiss = viewModel::dismissLaunchProgress
    )

    val selectedGroup = detailsGroupId?.let { gid -> groups.firstOrNull { it.groupId == gid } }
    GroupDetailsDialog(
        group = selectedGroup,
        clanInfo = selectedGroup?.let { clanInfos[it.clanId] },
        nowSec = nowSec,
        onDismiss = viewModel::closeDetails
    )

    OverviewBoostDialog(
        visible = showOverviewModal,
        stats = overviewStats,
        boostConfig = boostConfig,
        telemetry = telemetry,
        lastSyncSec = lastSyncSec,
        nowSec = nowSec,
        isIgnoringBatteryOpt = isIgnoringBatteryOpt,
        onSyncNow = viewModel::syncNow,
        onToggleBoost = viewModel::toggleMasterBoost,
        onToggleDoh = viewModel::toggleDoh,
        onToggleTcp = viewModel::toggleTcpNoDelay,
        onToggleUdp = viewModel::toggleUdpLargeBuffer,
        onToggleWakeWifi = viewModel::toggleWakeWifiLock,
        onDismiss = viewModel::closeOverviewModal
    )

    NotificationsDialog(
        visible = showNotificationsModal,
        groups = groups,
        stats = overviewStats,
        nowSec = nowSec,
        lastSyncSec = lastSyncSec,
        onSyncNow = viewModel::syncNow,
        onDismiss = viewModel::closeNotificationsModal
    )

    LiveLogsDialog(
        visible = showLogsModal,
        logs = logs,
        onClear = viewModel::clearLogs,
        onDismiss = viewModel::closeLogsModal
    )

    ConfirmDeleteDialog(
        groupId = confirmDeleteGroupId,
        onConfirm = viewModel::confirmDeleteGroup,
        onDismiss = viewModel::dismissDeleteGroup
    )

    AboutScreenOverlay(
        visible = showAboutScreen,
        usageState = userUsageState,
        onRetrySync = viewModel::retryUserSync,
        onDismiss = viewModel::closeAboutScreen
    )

    ForceUpdateDialog(state = appUpdateState)
}

@Composable
private fun DashboardTopBar(
    isConnected: Boolean,
    hasUnreadNotifications: Boolean,
    canDrawOverlays: Boolean,
    onPopupClick: () -> Unit,
    onBellClick: () -> Unit,
    onProfileClick: () -> Unit
) {
    Surface(
        color = BgBase.copy(alpha = 0.96f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 15.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(BgCard)
                            .border(1.dp, GoldBorder, RoundedCornerShape(9.dp))
                            .padding(2.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.guild_emblem_ff),
                            contentDescription = "RC Glory Pro Emblem",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Text(
                        text = "RC Glory Pro",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isConnected) EmeraldSoft else CrimsonSoft,
                        border = BorderStroke(1.dp, if (isConnected) EmeraldBorder else CrimsonBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.5.dp)
                                    .clip(CircleShape)
                                    .background(if (isConnected) EmeraldGreen else CrimsonRed)
                            )
                            Text(
                                text = if (isConnected) "Online" else "Offline",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isConnected) EmeraldGreen else CrimsonRed
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = onPopupClick,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("show_floating_popup_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (canDrawOverlays) SoftPurpleSoft else BgCard)
                                .border(
                                    1.dp,
                                    if (canDrawOverlays) SoftPurpleBorder else BorderSubtle,
                                    RoundedCornerShape(9.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = "Open floating control popup",
                                tint = if (canDrawOverlays) SoftPurple else TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = onBellClick,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("sync_bell_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(BgCard)
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(9.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Notifications,
                                    contentDescription = "Bot activity notifications",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        if (hasUnreadNotifications) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 11.dp, end = 11.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(GoldPrimary)
                            )
                        }
                    }
                    IconButton(
                        onClick = onProfileClick,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("overview_profile_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(BgCard)
                                .border(1.dp, BorderSubtle, RoundedCornerShape(9.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = "About RC Glory Pro and developer",
                                tint = TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = Color(0x177C98D0), thickness = 1.dp)
        }
    }
}

@Composable
private fun LocalHostBoostBar(
    hostActive: Boolean,
    boostEnabled: Boolean,
    telemetry: NetworkTelemetry,
    allPaused: Boolean,
    hasGroups: Boolean,
    onToggleBoost: () -> Unit,
    onOpenBoostOverview: () -> Unit,
    onOpenLogs: () -> Unit,
    onTogglePauseAll: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(13.dp),
        color = BgSurface,
        border = BorderStroke(1.dp, if (boostEnabled) GoldBorder else BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenBoostOverview),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (boostEnabled) GoldSoft else BgInset)
                        .border(1.dp, if (boostEnabled) GoldBorder else BorderSubtle, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = "VPS Speed Boost",
                        tint = if (boostEnabled) GoldPrimary else TextMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Column {
                    Text(
                        text = if (hostActive) "Local Host · ${telemetry.networkType}" else "Local Host Idle",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val rttStr = if (telemetry.lastPingRttMs > 0L) "${telemetry.lastPingRttMs}ms RTT" else "DoH 1.1.1.1"
                    Text(
                        text = if (boostEnabled) "VPS Boost ON · $rttStr" else "VPS Boost OFF · Tap to tune",
                        fontSize = 10.sp,
                        color = if (boostEnabled) EmeraldGreen else TextMuted
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = onToggleBoost,
                    shape = RoundedCornerShape(8.dp),
                    color = if (boostEnabled) EmeraldSoft else BgCardElev,
                    border = BorderStroke(1.dp, if (boostEnabled) EmeraldBorder else BorderSubtle),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("speed_boost_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = "Toggle VPS Speed Boost",
                            tint = if (boostEnabled) EmeraldGreen else TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (boostEnabled) "BOOST" else "OFF",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (boostEnabled) EmeraldGreen else TextSecondary
                        )
                    }
                }

                if (hasGroups) {
                    IconButton(
                        onClick = onTogglePauseAll,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("pause_resume_all_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (allPaused) EmeraldSoft else BgCardElev)
                                .border(1.dp, if (allPaused) EmeraldBorder else BorderSubtle, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (allPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = if (allPaused) "Resume all squads" else "Pause all squads",
                                tint = if (allPaused) EmeraldGreen else TextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onOpenLogs,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("open_logs_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(SkyBlueSoft)
                            .border(1.dp, SkyBlueBorder, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = "View host logs",
                            tint = SkyBlue,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun openOverlayPermissionSettings(context: android.content.Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    } catch (_: Exception) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }
}

@Composable
private fun LaunchNewGuildCard(
    selectedServer: String,
    guildId: String,
    squadCount: Int,
    formError: String?,
    isLaunching: Boolean,
    launchOutcome: String,
    onSelectServer: (String) -> Unit,
    onGuildIdChange: (String) -> Unit,
    onSquadCountChange: (Int) -> Unit,
    onLaunchClick: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var wasLaunching by remember { mutableStateOf(false) }
    LaunchedEffect(isLaunching, launchOutcome) {
        if (isLaunching) {
            wasLaunching = true
        } else if (wasLaunching) {
            wasLaunching = false
            if (launchOutcome == "success") {
                expanded = false
            }
        }
        if (launchOutcome == "success") {
            expanded = false
        }
    }
    var serverMenuExpanded by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "launch_guild_chevron"
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(15.dp),
        color = BgCard,
        border = BorderStroke(1.dp, if (expanded) GoldBorder else BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0x14F2C44B), Color.Transparent),
                        radius = 450f
                    )
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 4.dp)
                    .testTag("toggle_launch_guild"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(GoldSoft)
                            .border(1.dp, GoldBorder, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = GoldPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Launch New Guild",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = if (isLaunching) {
                                "Launching $squadCount squad(s) on $selectedServer..."
                            } else if (expanded) {
                                "Configure server, guild ID & squads"
                            } else {
                                "Tap to add bots / launch squad"
                            },
                            fontSize = 10.5.sp,
                            color = if (isLaunching) GoldPrimary else TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (expanded) BgInset else GoldSoft,
                        border = BorderStroke(1.dp, if (expanded) BorderSubtle else GoldBorder)
                    ) {
                        Text(
                            text = if (expanded) "Hide" else "Launch Bot",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (expanded) TextSecondary else GoldPrimary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgInset)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) "Collapse Launch New Guild" else "Expand Launch New Guild",
                            tint = GoldPrimary,
                            modifier = Modifier
                                .size(18.dp)
                                .rotate(chevronRotation)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Server + Guild ID + Squads row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                // Server Selector
                Column(modifier = Modifier.weight(0.95f)) {
                    Text(
                        text = "SERVER",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(5.dp))
                    Box {
                        Surface(
                            onClick = { serverMenuExpanded = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("server_selector"),
                            shape = RoundedCornerShape(9.dp),
                            color = BgInset,
                            border = BorderStroke(1.dp, Color(0x2E7C98D0))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = selectedServer,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = "Select server region",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = serverMenuExpanded,
                            onDismissRequest = { serverMenuExpanded = false },
                            containerColor = BgCardElev
                        ) {
                            Constants.SERVERS.forEach { srv ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            srv,
                                            color = if (srv == selectedServer) GoldPrimary else TextPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    onClick = {
                                        onSelectServer(srv)
                                        serverMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Guild ID Input
                Column(modifier = Modifier.weight(1.35f)) {
                    Text(
                        text = "GUILD ID",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(5.dp))
                    OutlinedTextField(
                        value = guildId,
                        onValueChange = onGuildIdChange,
                        placeholder = { Text("Clan ID", fontSize = 12.sp, color = TextMuted) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("guild_id_input"),
                        shape = RoundedCornerShape(9.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = BgInset,
                            unfocusedContainerColor = BgInset,
                            focusedBorderColor = GoldPrimary,
                            unfocusedBorderColor = Color(0x2E7C98D0),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                }

                // Squads 1-13 Stepper
                Column(modifier = Modifier.weight(1.1f)) {
                    Text(
                        text = "SQUADS",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(5.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(9.dp),
                        color = BgInset,
                        border = BorderStroke(1.dp, Color(0x2E7C98D0))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(
                                onClick = { onSquadCountChange(squadCount - 1) },
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("squad_dec_button")
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease squads", tint = TextSecondary, modifier = Modifier.size(15.dp))
                            }
                            Text(
                                text = "$squadCount",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                            IconButton(
                                onClick = { onSquadCountChange(squadCount + 1) },
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("squad_inc_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase squads", tint = GoldPrimary, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Up to 13 squads max per guild",
                    fontSize = 10.5.sp,
                    color = TextMuted
                )
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = SkyBlueSoft,
                    border = BorderStroke(1.dp, SkyBlueBorder)
                ) {
                    Text(
                        text = "$squadCount × 4 Accounts (${squadCount * 4})",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = SkyBlue,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (formError != null) {
                Text(
                    text = formError,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CrimsonRed
                )
            }

            Button(
                onClick = onLaunchClick,
                enabled = !isLaunching,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("launch_guild_button"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GoldPrimary,
                    contentColor = Color(0xFF141108),
                    disabledContainerColor = GoldDark.copy(alpha = 0.55f),
                    disabledContentColor = Color(0xFF141108)
                )
            ) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isLaunching) "LAUNCHING SQUADS..." else "LAUNCH GUILD",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuildSectionHeaderAndOverview(
    clanId: String,
    clanInfo: ClanInfoUiState?,
    guildGroups: List<GroupUiState>
) {
    val activeGroups = guildGroups.count { it.activeBotsCount > 0 && !it.isPaused }
    val totalBots = guildGroups.sumOf { it.bots.size }
    val region = clanInfo?.region ?: guildGroups.firstOrNull()?.region ?: "BD"
    val clanName = clanInfo?.clanName?.ifBlank { null } ?: "Guild $clanId"
    val guildBotGlory = guildGroups.sumOf { it.groupGlory }
    val totalGlory = clanInfo?.totalGlory ?: guildBotGlory
    val displayedGained = maxOf(
        clanInfo?.totalGained ?: 0L,
        clanInfo?.weeklyGained ?: 0L,
        guildBotGlory
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Guild Hero Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(15.dp),
            color = BgCard,
            border = BorderStroke(1.dp, Color(0x336C94E0))
        ) {
            Row(
                modifier = Modifier
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color(0xFF10192E), Color(0xFF0C1322), Color(0xFF101B31))
                        )
                    )
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color(0xCC0B1222))
                            .border(1.dp, Color(0x2E7C9EE2), RoundedCornerShape(11.dp))
                            .padding(3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.guild_emblem_ff),
                            contentDescription = clanName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = clanName,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MetaPill("ID $clanId")
                            MetaPill("LV.${clanInfo?.level ?: 1}")
                            MetaPill(region)
                            if (clanInfo != null && clanInfo.memberCount > 0) {
                                MetaPill("${clanInfo.memberCount}/${clanInfo.capacity}")
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .border(0.dp, Color.Transparent),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "GLORY",
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = TextMuted
                    )
                    Text(
                        text = "$totalGlory",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = GoldPrimary
                    )
                    Text(
                        text = "+$displayedGained Gained",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldGreen
                    )
                }
            }
        }

        // 3-Card Overview Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            OverviewMiniCard(
                label = "TOTAL GROUPS",
                value = "${guildGroups.size}",
                icon = Icons.Rounded.Layers,
                accentColor = SkyBlue,
                bgSoft = SkyBlueSoft,
                border = SkyBlueBorder,
                modifier = Modifier.weight(1f)
            )
            OverviewMiniCard(
                label = "ACTIVE GROUPS",
                value = "$activeGroups",
                icon = Icons.Rounded.Shield,
                accentColor = EmeraldGreen,
                bgSoft = EmeraldSoft,
                border = EmeraldBorder,
                modifier = Modifier.weight(1f)
            )
            OverviewMiniCard(
                label = "TOTAL BOTS",
                value = "$totalBots",
                icon = Icons.Rounded.Groups,
                accentColor = SoftPurple,
                bgSoft = SoftPurpleSoft,
                border = SoftPurpleBorder,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun MetaPill(text: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color(0xD9111D34),
        border = BorderStroke(1.dp, Color(0x2E6892E4))
    ) {
        Text(
            text = text,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFFB1C4E6),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp)
        )
    }
}

@Composable
private fun OverviewMiniCard(
    label: String,
    value: String,
    icon: ImageVector,
    accentColor: Color,
    bgSoft: Color,
    border: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = BgCard,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bgSoft)
                    .border(1.dp, border, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(15.dp))
            }
            Column {
                Text(
                    text = label,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
private fun SquadGroupCard(
    group: GroupUiState,
    nowSec: Long,
    onRestart: () -> Unit,
    onTogglePause: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    val uptimeSec = (nowSec - group.createdAt).coerceAtLeast(0L)
    val timerStr = Constants.formatSquadCountUpTimer(uptimeSec)

    val statusColor = when {
        group.isPaused -> GoldPrimary
        group.activeBotsCount > 0 -> EmeraldGreen
        else -> CrimsonRed
    }
    val statusBg = when {
        group.isPaused -> GoldSoft
        group.activeBotsCount > 0 -> EmeraldSoft
        else -> CrimsonSoft
    }
    val statusBorder = when {
        group.isPaused -> GoldBorder
        group.activeBotsCount > 0 -> EmeraldBorder
        else -> CrimsonBorder
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(15.dp),
        color = BgCard,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Head
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(GoldSoft)
                            .border(1.dp, GoldBorder, RoundedCornerShape(7.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(14.dp))
                    }
                    Text(
                        text = "Group #${group.groupId.takeLast(6)}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = GoldSoft,
                        border = BorderStroke(1.dp, GoldBorder)
                    ) {
                        Text(
                            text = group.region,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = GoldPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "• S:${group.totalMatchesStarted} D:${group.totalMatches} · $timerStr",
                        fontSize = 10.sp,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusBg,
                    border = BorderStroke(1.dp, statusBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = group.status,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor
                        )
                    }
                }
            }

            // 4-Stat Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                InsetStatCell("SQUAD", "${group.bots.size}/${Constants.TEAM_SIZE}", Modifier.weight(1f))
                InsetStatCell("LIVE ACCTS", "${group.activeBotsCount}/${group.bots.size}", Modifier.weight(1f), EmeraldGreen)
                InsetStatCell("GLORY", "${group.groupGlory}", Modifier.weight(1f), GoldPrimary)
                InsetStatCell(
                    label = "TIME",
                    value = timerStr,
                    modifier = Modifier.weight(1f),
                    valueColor = if (uptimeSec >= Constants.GROUP_LIFETIME_SEC - 180L) GoldPrimary else SkyBlue
                )
            }

            // 2-Column Bot Cards Grid
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                group.bots.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { bot ->
                            BotMiniCard(bot = bot, modifier = Modifier.weight(1f))
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // 4-Button Group Control Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                OutlinedButton(
                    onClick = onRestart,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("restart_group_${group.groupId}"),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, GoldBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = GoldSoft,
                        contentColor = Color(0xFFF3D272)
                    )
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Restart", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onTogglePause,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("pause_group_${group.groupId}"),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, if (group.isPaused) EmeraldBorder else BorderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (group.isPaused) EmeraldSoft else Color(0xFF151E30),
                        contentColor = if (group.isPaused) EmeraldGreen else Color(0xFFE2E9F7)
                    )
                ) {
                    Icon(
                        imageVector = if (group.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (group.isPaused) "Resume" else "Pause", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onDetails,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("details_group_${group.groupId}"),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, BorderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0xFF151E30),
                        contentColor = Color(0xFFE2E9F7)
                    )
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Details", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(CrimsonSoft)
                        .border(1.dp, CrimsonBorder, RoundedCornerShape(9.dp))
                        .testTag("delete_group_${group.groupId}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete group",
                        tint = CrimsonRed,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BotMiniCard(bot: BotUiState, modifier: Modifier = Modifier) {
    val stateColor = when (bot.status) {
        BotStatus.IN_MATCH, BotStatus.ONLINE -> EmeraldGreen
        BotStatus.SEARCHING, BotStatus.IN_TEAM, BotStatus.CONNECTING, BotStatus.PAUSED -> GoldPrimary
        BotStatus.ERROR, BotStatus.OFFLINE -> CrimsonRed
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(BgInset)
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x1A8298C3)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Person, contentDescription = null, tint = Color(0xFF889AB8), modifier = Modifier.size(11.dp))
                }
                Text(
                    text = bot.nickname,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFEBF0FA),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(stateColor)
                )
                Text(
                    text = bot.status.displayLabel(),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = stateColor,
                    maxLines = 1
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Lv.${bot.level} · S:${bot.startedMatches} D:${bot.completedMatches}",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (bot.activeMatches > 0) EmeraldGreen else Color(0xFFADB9CF)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(11.dp))
                Text(
                    text = "${bot.botGlory}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = GoldPrimary
                )
            }
        }
    }
}
