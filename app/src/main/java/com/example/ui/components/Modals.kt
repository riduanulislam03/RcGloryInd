package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.core.AppUpdateState
import com.example.core.BoostConfig
import com.example.core.Constants
import com.example.core.NetworkTelemetry
import com.example.data.ClanInfoUiState
import com.example.data.GroupUiState
import com.example.data.LaunchProgressState
import com.example.data.LogEntry
import com.example.data.OverviewStats
import com.example.ui.theme.BgCard
import com.example.ui.theme.BgCardElev
import com.example.ui.theme.BgInset
import com.example.ui.theme.BorderStrong
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonBorder
import com.example.ui.theme.CrimsonRed
import com.example.ui.theme.CrimsonSoft
import com.example.ui.theme.EmeraldBorder
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.GoldBorder
import com.example.ui.theme.GoldPrimary
import com.example.ui.theme.GoldSoft
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SkyBlue
import com.example.ui.theme.SkyBlueBorder
import com.example.ui.theme.SkyBlueSoft
import com.example.ui.theme.SoftPurple
import com.example.ui.theme.SoftPurpleSoft
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LaunchProgressDialog(
    state: LaunchProgressState,
    onStopRemaining: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.active) return

    var elapsedSec by remember(state.startedAtMs) { mutableLongStateOf(0L) }
    LaunchedEffect(state.startedAtMs, state.outcome) {
        while (state.outcome.isEmpty()) {
            elapsedSec = ((System.currentTimeMillis() - state.startedAtMs) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }
    LaunchedEffect(state.active, state.outcome) {
        if (state.active && state.outcome == "success") {
            delay(700L)
            onDismiss()
        }
    }

    val isRunning = state.outcome.isEmpty()
    val isSuccess = state.outcome == "success"
    val isFailed = state.outcome == "failed"

    val pct = if (state.total > 0) ((state.done.toFloat() / state.total) * 100f).coerceIn(0f, 100f) else 0f
    val animatedPct by animateFloatAsState(
        targetValue = if (isSuccess) 1f else (pct / 100f).coerceAtLeast(if (isRunning) 0.08f else 0f),
        animationSpec = tween(320),
        label = "launchPct"
    )

    val inf = rememberInfiniteTransition(label = "orbSpin")
    val outerAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1150, easing = LinearEasing)),
        label = "outer"
    )
    val innerAngle by inf.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing)),
        label = "inner"
    )
    val shimmerShift by inf.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer"
    )

    Dialog(
        onDismissRequest = { if (!isRunning) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(18.dp),
            color = BgCard,
            border = BorderStroke(1.dp, BorderStrong)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Animated Dual-Ring Orb
                Box(
                    modifier = Modifier.size(66.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(66.dp)) {
                        val ringColor = when {
                            isSuccess -> EmeraldGreen
                            isFailed -> CrimsonRed
                            else -> GoldPrimary
                        }
                        if (isRunning) {
                            drawCircle(
                                color = Color(0x247C98D0),
                                style = Stroke(width = 2.dp.toPx())
                            )
                            drawArc(
                                color = GoldPrimary,
                                startAngle = outerAngle,
                                sweepAngle = 110f,
                                useCenter = false,
                                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = SkyBlue,
                                startAngle = innerAngle,
                                sweepAngle = 95f,
                                useCenter = false,
                                topLeft = Offset(7.dp.toPx(), 7.dp.toPx()),
                                size = androidx.compose.ui.geometry.Size(
                                    size.width - 14.dp.toPx(),
                                    size.height - 14.dp.toPx()
                                ),
                                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                            )
                        } else {
                            drawCircle(
                                color = ringColor.copy(alpha = 0.4f),
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isSuccess -> EmeraldSoft
                                    isFailed -> CrimsonSoft
                                    else -> GoldSoft
                                }
                            )
                            .border(
                                1.dp,
                                when {
                                    isSuccess -> EmeraldBorder
                                    isFailed -> CrimsonBorder
                                    else -> GoldBorder
                                },
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isSuccess -> Icons.Rounded.Check
                                isFailed -> Icons.Rounded.Close
                                else -> Icons.Rounded.Bolt
                            },
                            contentDescription = "Launch status",
                            tint = when {
                                isSuccess -> EmeraldGreen
                                isFailed -> CrimsonRed
                                else -> GoldPrimary
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Text(
                    text = when {
                        isSuccess -> "Guild Launched!"
                        isFailed -> "Launch Stopped"
                        else -> "Launching ${state.squadTotal} Squad${if (state.squadTotal > 1) "s" else ""}"
                    },
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary
                )

                Spacer(Modifier.height(5.dp))

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = GoldSoft,
                    border = BorderStroke(1.dp, GoldBorder)
                ) {
                    Text(
                        text = "Squad ${state.squadCurrent} of ${state.squadTotal}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = GoldPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }

                Spacer(Modifier.height(14.dp))

                // 3-Step Stepper
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StepBadge("1", "Connect", current = state.step == 1, complete = state.step > 1 || isSuccess)
                    StepBadge("2", "Accounts", current = state.step == 2, complete = state.step > 2 || isSuccess)
                    StepBadge("3", "Ready", current = state.step == 3 && isRunning, complete = isSuccess)
                }

                Spacer(Modifier.height(12.dp))

                // 4-Stat Grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InsetStatCell("REGION", state.region, Modifier.weight(1f))
                    InsetStatCell("GUILD ID", state.clanId, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InsetStatCell("ACCOUNTS", "${state.done}/${state.total}", Modifier.weight(1f))
                    InsetStatCell("ELAPSED", formatDurationSec(elapsedSec), Modifier.weight(1f))
                }

                Spacer(Modifier.height(10.dp))

                // Shimmer Progress Box
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgInset)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.stageText.ifBlank { "Working..." },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${if (isSuccess) 100 else pct.toInt()}%",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isFailed) CrimsonRed else GoldPrimary
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x247C98D0))
                    ) {
                        val barColor = if (isFailed) {
                            Brush.horizontalGradient(listOf(CrimsonRed, CrimsonRed))
                        } else {
                            Brush.horizontalGradient(listOf(GoldPrimary, EmeraldGreen))
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(animatedPct)
                                .clip(RoundedCornerShape(999.dp))
                                .background(barColor)
                        ) {
                            if (isRunning) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth()
                                        .background(
                                            Brush.horizontalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    Color.White.copy(alpha = 0.25f),
                                                    Color.Transparent
                                                ),
                                                startX = shimmerShift * 300f,
                                                endX = (shimmerShift + 0.4f) * 300f
                                            )
                                        )
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (isRunning && state.squadTotal > 1 && !state.cancelRequested) {
                    OutlinedButton(
                        onClick = onStopRemaining,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("stop_remaining_squads_button"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CrimsonBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CrimsonSoft,
                            contentColor = CrimsonRed
                        )
                    ) {
                        Text("Stop Remaining Squads", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Button(
                    onClick = onDismiss,
                    enabled = !isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("close_launch_modal_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BgCardElev,
                        contentColor = TextPrimary,
                        disabledContainerColor = BgInset,
                        disabledContentColor = TextMuted
                    )
                ) {
                    Text(
                        text = if (isRunning) "Running in Background..." else "Close",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun StepBadge(number: String, label: String, current: Boolean, complete: Boolean) {
    val nodeBg = when {
        complete -> EmeraldSoft
        current -> GoldSoft
        else -> BgInset
    }
    val nodeBorder = when {
        complete -> EmeraldGreen
        current -> GoldPrimary
        else -> Color(0x477C98D0)
    }
    val textColor = when {
        complete -> EmeraldGreen
        current -> GoldPrimary
        else -> TextMuted
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(nodeBg)
                .border(1.5.dp, nodeBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (complete) {
                Icon(Icons.Rounded.Check, contentDescription = label, tint = EmeraldGreen, modifier = Modifier.size(13.dp))
            } else {
                Text(number, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = textColor)
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = textColor)
    }
}

@Composable
fun GroupDetailsDialog(
    group: GroupUiState?,
    clanInfo: ClanInfoUiState?,
    nowSec: Long,
    onDismiss: () -> Unit
) {
    if (group == null) return
    val elapsedSec = (nowSec - group.createdAt).coerceAtLeast(0L)
    val timerStr = "${Constants.formatSquadCountUpTimer(elapsedSec)} / 30:00"

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(18.dp),
            color = BgCard,
            border = BorderStroke(1.dp, BorderStrong)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Squad #${group.groupId} Details",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close details", tint = TextSecondary)
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InsetStatCell("CLAN ID", group.clanId, Modifier.weight(1f))
                    InsetStatCell("REGION", group.region, Modifier.weight(1f))
                    InsetStatCell("TIMER", timerStr, Modifier.weight(1f), SkyBlue)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InsetStatCell("WEEKLY START", "${clanInfo?.initialWeeklyGlory ?: 0L}", Modifier.weight(1f))
                    InsetStatCell("WEEKLY NOW", "${clanInfo?.weeklyGlory ?: 0L}", Modifier.weight(1f), GoldPrimary)
                    InsetStatCell("GAINED", "+${clanInfo?.weeklyGained ?: 0L}", Modifier.weight(1f), EmeraldGreen)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InsetStatCell("STARTED", "${group.totalMatchesStarted}", Modifier.weight(1f), SkyBlue)
                    InsetStatCell("COMPLETED", "${group.totalMatches}", Modifier.weight(1f), EmeraldGreen)
                    InsetStatCell("LIVE / CODE", "${group.activeMatches} · ${group.teamCode.ifBlank { "—" }}", Modifier.weight(1f))
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = BorderSubtle)
                Spacer(Modifier.height(10.dp))

                Text(
                    text = "BOT ACCOUNTS (${group.bots.size})",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted,
                    letterSpacing = 0.6.sp
                )
                Spacer(Modifier.height(8.dp))

                group.bots.forEach { bot ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(BgInset)
                            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = bot.nickname,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = bot.status.displayLabel(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    bot.isPaused -> GoldPrimary
                                    bot.status.isActiveState() -> EmeraldGreen
                                    else -> CrimsonRed
                                }
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("UID: ${bot.accountId}", fontSize = 10.sp, color = TextMuted)
                            Text(
                                "Lv.${bot.level} · S:${bot.startedMatches} D:${bot.completedMatches} · Glory: ${bot.botGlory}",
                                fontSize = 10.sp,
                                color = SkyBlue
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BgCardElev, contentColor = TextPrimary)
                ) {
                    Text("Close", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun OverviewBoostDialog(
    visible: Boolean,
    stats: OverviewStats,
    boostConfig: BoostConfig,
    telemetry: NetworkTelemetry,
    lastSyncSec: Long,
    nowSec: Long,
    isIgnoringBatteryOpt: Boolean,
    onSyncNow: () -> Unit,
    onToggleBoost: () -> Unit,
    onToggleDoh: () -> Unit,
    onToggleTcp: () -> Unit,
    onToggleUdp: () -> Unit,
    onToggleWakeWifi: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(18.dp),
            color = BgCard,
            border = BorderStroke(1.dp, BorderStrong)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = GoldPrimary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Local Host & Speed Boost", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InsetStatCell("ACTIVE GROUPS", "${stats.activeGroups}/${stats.totalGroups}", Modifier.weight(1f), SkyBlue)
                    InsetStatCell("LIVE BOTS", "${stats.activeBots}/${stats.totalBots}", Modifier.weight(1f), EmeraldGreen)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InsetStatCell("STARTED", "${stats.totalMatchesStarted}", Modifier.weight(1f), SkyBlue)
                    InsetStatCell("COMPLETED", "${stats.totalMatchesCompleted}", Modifier.weight(1f), SoftPurple)
                    InsetStatCell("HOST GLORY", "${stats.totalGlory}", Modifier.weight(1f), GoldPrimary)
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Live Telemetry (${telemetry.networkType})", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        val syncAgo = if (lastSyncSec > 0L) "${(nowSec - lastSyncSec).coerceAtLeast(0L)}s ago" else "Pending"
                        Text("Last clan sync: $syncAgo", fontSize = 10.sp, color = TextMuted)
                    }
                    Button(
                        onClick = onSyncNow,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("sync_now_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GoldSoft, contentColor = GoldPrimary),
                        border = BorderStroke(1.dp, GoldBorder)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Sync Now", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InsetStatCell("PING RTT", if (telemetry.lastPingRttMs > 0L) "${telemetry.lastPingRttMs} ms" else "Measuring", Modifier.weight(1f), EmeraldGreen)
                    InsetStatCell("DNS RESOLVE", if (telemetry.lastDnsMs > 0L) "${telemetry.lastDnsMs} ms" else "Cached", Modifier.weight(1f), SkyBlue)
                    InsetStatCell("DoH HITS", "${telemetry.dohCacheHits}", Modifier.weight(1f), GoldPrimary)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InsetStatCell("PKTS TX/RX", "${telemetry.packetsSent}/${telemetry.packetsReceived}", Modifier.weight(1f))
                    InsetStatCell("AUTO RECONNECT", "${telemetry.reconnectEvents}", Modifier.weight(1f))
                }

                if (!isIgnoringBatteryOpt) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = GoldSoft,
                        border = BorderStroke(1.dp, GoldBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BatteryChargingFull,
                                    contentDescription = null,
                                    tint = GoldPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text("Unrestricted Battery", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    Text("Prevent Android from killing background bots", fontSize = 10.sp, color = TextSecondary)
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(
                                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                                data = android.net.Uri.parse("package:${context.packageName}")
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
                                    .testTag("allow_battery_optimization_button"),
                                shape = RoundedCornerShape(9.dp),
                                border = BorderStroke(1.dp, GoldBorder),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldPrimary)
                            ) {
                                Text("Allow", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = BorderSubtle)
                Spacer(Modifier.height(10.dp))

                Text(
                    text = "VPS SPEED BOOST ENGINE",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = GoldPrimary,
                    letterSpacing = 0.6.sp
                )
                Spacer(Modifier.height(6.dp))

                BoostToggleRow("Master VPS Speed Boost", "Enable all low-latency socket & DNS acceleration", boostConfig.boostEnabled, onToggleBoost, "toggle_master_boost")
                BoostToggleRow("Cloudflare 1.1.1.1 DoH + Cache", "Zero-ISP throttling DNS resolution (300s TTL)", boostConfig.dohEnabled, onToggleDoh, "toggle_doh")
                BoostToggleRow("TCP Low-Latency (TCP_NODELAY)", "Instant packet flush + IPTOS_LOWDELAY + 64KB buf", boostConfig.tcpNoDelayEnabled, onToggleTcp, "toggle_tcp")
                BoostToggleRow("UDP 256KB Match Buffer", "High-throughput non-blocking game datagrams", boostConfig.udpLargeBufferEnabled, onToggleUdp, "toggle_udp")
                BoostToggleRow("WakeLock & Wi-Fi Low-Latency", "Prevent CPU sleep & network drops in background", boostConfig.wakeAndWifiLockEnabled, onToggleWakeWifi, "toggle_wakelock")

                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BgCardElev, contentColor = TextPrimary)
                ) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun NotificationsDialog(
    visible: Boolean,
    groups: List<GroupUiState>,
    stats: OverviewStats,
    nowSec: Long,
    lastSyncSec: Long,
    onSyncNow: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    val dateTimeFmt = remember { SimpleDateFormat("dd MMM, hh:mm:ss a", Locale.US) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            shape = RoundedCornerShape(18.dp),
            color = BgCard,
            border = BorderStroke(1.dp, BorderStrong)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(GoldSoft)
                                .border(1.dp, GoldBorder, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Notifications,
                                contentDescription = "Squad summary icon",
                                tint = GoldPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Squad Activity Summary",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                            val syncStr = if (lastSyncSec > 0L) "Synced ${(nowSec - lastSyncSec).coerceAtLeast(0L)}s ago" else "Syncing..."
                            Text(
                                text = "${groups.size} Active Squads · $syncStr",
                                fontSize = 10.sp,
                                color = TextMuted
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = onSyncNow,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("notifications_sync_button")
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Sync squads",
                                tint = GoldPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Sync", color = GoldPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("notifications_close_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close squad summary", tint = TextSecondary)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InsetStatCell("SQUADS", "${stats.totalGroups}", Modifier.weight(1f), SkyBlue)
                    InsetStatCell("STARTED", "${stats.totalMatchesStarted}", Modifier.weight(1f), SkyBlue)
                    InsetStatCell("COMPLETED", "${stats.totalMatchesCompleted}", Modifier.weight(1f), EmeraldGreen)
                    InsetStatCell("GLORY", "${stats.totalGlory}", Modifier.weight(1f), GoldPrimary)
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "SQUAD SUMMARY (${groups.size})",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted,
                    letterSpacing = 0.6.sp
                )
                Spacer(Modifier.height(6.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 380.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgInset)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(8.dp)
                ) {
                    if (groups.isEmpty()) {
                        Text(
                            text = "No active squads yet. Launch a guild to track each squad's matches, glory gained, and 30-minute auto-delete timer.",
                            fontSize = 11.5.sp,
                            color = TextMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(16.dp)
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(groups, key = { it.groupId }) { g ->
                                val elapsedSec = (nowSec - g.createdAt).coerceAtLeast(0L)
                                val timerStr = Constants.formatSquadCountUpTimer(elapsedSec)
                                val addedStr = dateTimeFmt.format(Date(g.createdAt * 1000L))
                                val statusColor = when {
                                    g.isPaused -> GoldPrimary
                                    g.activeBotsCount > 0 -> EmeraldGreen
                                    else -> CrimsonRed
                                }
                                val statusBg = when {
                                    g.isPaused -> GoldSoft
                                    g.activeBotsCount > 0 -> EmeraldSoft
                                    else -> CrimsonSoft
                                }
                                val statusBorder = when {
                                    g.isPaused -> GoldBorder
                                    g.activeBotsCount > 0 -> EmeraldBorder
                                    else -> CrimsonBorder
                                }
                                val timerColor = when {
                                    elapsedSec >= Constants.GROUP_LIFETIME_SEC - 180L -> GoldPrimary
                                    else -> SkyBlue
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(BgCard)
                                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 11.dp, vertical = 9.dp)
                                        .testTag("notifications_squad_card_${g.groupId}"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "Group #${g.groupId.takeLast(6)}",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = GoldSoft,
                                                border = BorderStroke(1.dp, GoldBorder)
                                            ) {
                                                Text(
                                                    text = g.region,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = GoldPrimary,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = statusBg,
                                            border = BorderStroke(1.dp, statusBorder)
                                        ) {
                                            Text(
                                                text = g.status,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = statusColor,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Guild ${g.clanId.ifBlank { "—" }} · Bots ${g.activeBotsCount}/${g.bots.size}",
                                            fontSize = 10.5.sp,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "+${g.groupGlory} Glory",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = GoldPrimary
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Started: ${g.totalMatchesStarted} · Completed: ${g.totalMatches}",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = EmeraldGreen
                                        )
                                        Text(
                                            text = "Added: $addedStr",
                                            fontSize = 9.5.sp,
                                            color = TextMuted
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Elapsed: ${formatDurationSec(elapsedSec)}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 9.5.sp,
                                            color = TextMuted
                                        )
                                        Text(
                                            text = "Timer: $timerStr / 30:00",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = timerColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ForceUpdateDialog(state: AppUpdateState) {
    if (!state.mustUpdate) return
    val context = LocalContext.current

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("force_update_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = BgCard,
            border = BorderStroke(1.5.dp, GoldBorder)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(BgInset)
                        .border(1.dp, GoldBorder, RoundedCornerShape(18.dp))
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.guild_emblem_ff),
                        contentDescription = "RC Glory Pro",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = state.title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = state.message,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(18.dp))

                Button(
                    onClick = {
                        val rawUrl = state.updateUrl.trim()
                        val finalUrl = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                            rawUrl
                        } else {
                            "https://$rawUrl"
                        }
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(finalUrl)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("force_update_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoldPrimary,
                        contentColor = Color(0xFF141108)
                    )
                ) {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Update Now", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

@Composable
private fun BoostToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(BgInset)
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text(subtitle, fontSize = 10.sp, color = TextMuted)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = { onCheckedChange() },
            modifier = Modifier.testTag(tag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = BgCard,
                checkedTrackColor = EmeraldGreen,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = BgCardElev
            )
        )
    }
}

@Composable
fun LiveLogsDialog(
    visible: Boolean,
    logs: List<LogEntry>,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            shape = RoundedCornerShape(18.dp),
            color = BgCard,
            border = BorderStroke(1.dp, BorderStrong)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, tint = SkyBlue, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Live Local Host Logs (${logs.size})", fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                    }
                    Row {
                        TextButton(onClick = onClear, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Clear logs", tint = CrimsonRed, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear", color = CrimsonRed, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close logs", tint = TextSecondary)
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 420.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BgInset)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    if (logs.isEmpty()) {
                        Text(
                            "No host logs recorded yet.",
                            fontSize = 11.5.sp,
                            color = TextMuted,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            items(logs, key = { it.id }) { log ->
                                val lvlColor = when (log.level) {
                                    "success" -> EmeraldGreen
                                    "warn" -> GoldPrimary
                                    "error" -> CrimsonRed
                                    else -> SkyBlue
                                }
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = log.timeLabel,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        color = TextMuted
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = log.message,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.5.sp,
                                        color = lvlColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConfirmDeleteDialog(
    groupId: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    if (groupId == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgCard,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = { Text("Delete Squad #$groupId?", fontWeight = FontWeight.ExtraBold) },
        text = { Text("This stops all 4 bot workers in this squad and removes the saved squad file from local host storage.") },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonRed, contentColor = TextPrimary),
                modifier = Modifier.height(48.dp)
            ) {
                Text("Delete", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
fun InsetStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = TextPrimary
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(BgInset)
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .padding(horizontal = 9.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun formatDurationSec(seconds: Long): String {
    val s = seconds.coerceAtLeast(0L)
    val h = s / 3600L
    val m = (s % 3600L) / 60L
    val rem = s % 60L
    return if (h > 0L) "${h}h ${m}m ${rem}s" else if (m > 0L) "${m}m ${rem}s" else "${rem}s"
}
