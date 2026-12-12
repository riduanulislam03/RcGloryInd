package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.core.UserUsageState
import com.example.ui.theme.BgBase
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
import com.example.ui.theme.SoftPurpleBorder
import com.example.ui.theme.SoftPurpleSoft
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private data class DeveloperLinkItem(
    val title: String,
    val handle: String,
    val url: String,
    val icon: ImageVector,
    val iconTint: Color,
    val iconBg: Color,
    val iconBorder: Color
)

@Composable
fun AboutScreenOverlay(
    visible: Boolean,
    usageState: UserUsageState = UserUsageState(),
    onRetrySync: () -> Unit = {},
    onDismiss: () -> Unit
) {
    if (!visible) return

    BackHandler(enabled = true) {
        onDismiss()
    }

    val context = LocalContext.current
    val versionLabel = "v${BuildConfig.VERSION_NAME}.0"

    val links = listOf(
        DeveloperLinkItem(
            title = "Telegram Personal",
            handle = "@riduanulislam03",
            url = "https://t.me/riduanulislam03",
            icon = Icons.AutoMirrored.Rounded.Send,
            iconTint = SkyBlue,
            iconBg = SkyBlueSoft,
            iconBorder = SkyBlueBorder
        ),
        DeveloperLinkItem(
            title = "Telegram Official Channel",
            handle = "@RiduanCodex",
            url = "https://t.me/RiduanCodex",
            icon = Icons.Rounded.Campaign,
            iconTint = EmeraldGreen,
            iconBg = EmeraldSoft,
            iconBorder = EmeraldBorder
        ),
        DeveloperLinkItem(
            title = "Telegram Support Group",
            handle = "t.me/RiduanCodexSupport",
            url = "https://t.me/RiduanCodexSupport",
            icon = Icons.Rounded.Groups,
            iconTint = SoftPurple,
            iconBg = SoftPurpleSoft,
            iconBorder = SoftPurpleBorder
        ),
        DeveloperLinkItem(
            title = "YouTube Channel",
            handle = "@riduan0",
            url = "https://youtube.com/@riduan0",
            icon = Icons.Rounded.PlayArrow,
            iconTint = CrimsonRed,
            iconBg = CrimsonSoft,
            iconBorder = CrimsonBorder
        ),
        DeveloperLinkItem(
            title = "GitHub",
            handle = "riduancodex",
            url = "https://github.com/riduancodex",
            icon = Icons.Rounded.Code,
            iconTint = TextPrimary,
            iconBg = BgCardElev,
            iconBorder = BorderStrong
        ),
        DeveloperLinkItem(
            title = "Developer Email",
            handle = "riduanulislam03@gmail.com",
            url = "mailto:riduanulislam03@gmail.com",
            icon = Icons.Rounded.Email,
            iconTint = GoldPrimary,
            iconBg = GoldSoft,
            iconBorder = GoldBorder
        )
    )

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("about_screen_overlay"),
        color = BgBase
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("about_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to dashboard",
                        tint = TextPrimary
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "About",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }
            HorizontalDivider(color = BorderSubtle, thickness = 1.dp)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 18.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // App Emblem Box
                    Box(
                        modifier = Modifier
                            .size(90.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF15223B), Color(0xFF0C1426))
                                )
                            )
                            .border(1.5.dp, GoldBorder, RoundedCornerShape(22.dp))
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.guild_emblem_ff),
                            contentDescription = "RC Glory Pro Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = "RC Glory Pro",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )

                    Spacer(Modifier.height(8.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = GoldPrimary
                        ) {
                            Text(
                                text = versionLabel,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF141108),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = BgCard,
                            border = BorderStroke(1.dp, BorderStrong)
                        ) {
                            Text(
                                text = "Riduan Codex",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = "Created by Riduanul Islam",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextSecondary
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        text = "RC Glory Pro is an advanced local host and automated clan glory platform designed for on-device squad management, low-latency socket acceleration, and real-time match monitoring.",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = TextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )

                    Spacer(Modifier.height(20.dp))

                    // Social & Contact Cards
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        links.forEach { item ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        runCatching {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(item.url)).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            context.startActivity(intent)
                                        }
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = BgCard,
                                border = BorderStroke(1.dp, BorderSubtle)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(item.iconBg)
                                                .border(1.dp, item.iconBorder, RoundedCornerShape(10.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = item.icon,
                                                contentDescription = item.title,
                                                tint = item.iconTint,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = item.handle,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 11.5.sp,
                                                color = TextMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = "Open ${item.title}",
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))

                    Text(
                        text = "Developed by Riduan Codex",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "© 2026 Riduan Codex. All Rights Reserved.",
                        fontSize = 11.sp,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Local Engine · Kotlin Coroutines · Low-Latency",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = TextMuted.copy(alpha = 0.75f)
                    )

                    Spacer(Modifier.height(20.dp))

                    DeviceIdentityStatusCard(
                        usageState = usageState,
                        onRetrySync = onRetrySync
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceIdentityStatusCard(
    usageState: UserUsageState,
    onRetrySync: () -> Unit
) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1800L)
            copied = false
        }
    }

    val deviceIdDisplay = usageState.deviceId.ifBlank { "Generating..." }
    val todayLabel = usageState.todayDate.ifBlank { "Today" }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("user_device_id_card"),
        shape = RoundedCornerShape(16.dp),
        color = BgCard,
        border = BorderStroke(1.dp, BorderStrong)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(SkyBlueSoft)
                            .border(1.dp, SkyBlueBorder, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = "Unique Device Identity",
                            tint = SkyBlue,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Text(
                        text = "Device Identity & Usage",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (usageState.isActiveToday) EmeraldSoft else BgInset,
                    border = BorderStroke(1.dp, if (usageState.isActiveToday) EmeraldBorder else BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (usageState.isActiveToday) EmeraldGreen else TextMuted)
                        )
                        Text(
                            text = if (usageState.isActiveToday) "Active Today" else "Inactive",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (usageState.isActiveToday) EmeraldGreen else TextMuted
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(BgInset)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "UNIQUE DEVICE ID",
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = deviceIdDisplay,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("user_device_id_value")
                    )
                }

                IconButton(
                    onClick = {
                        if (usageState.deviceId.isNotBlank()) {
                            runCatching {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("RC Glory Device ID", usageState.deviceId))
                                copied = true
                                Toast.makeText(context, "Device ID copied", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("copy_device_id_button")
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = "Copy Device ID",
                        tint = if (copied) EmeraldGreen else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (usageState.isActiveToday) "Used Today · $todayLabel" else "Not Used Today",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (usageState.isActiveToday) EmeraldGreen else TextSecondary
                )
                Text(
                    text = when {
                        usageState.syncedWithPanel -> "Panel Synced"
                        usageState.lastSyncError.isNotBlank() -> "Sync Err (${usageState.lastSyncError}) · Tap"
                        else -> "Syncing..."
                    },
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = when {
                        usageState.syncedWithPanel -> SkyBlue
                        usageState.lastSyncError.isNotBlank() -> CrimsonRed
                        else -> TextMuted
                    },
                    modifier = Modifier
                        .clickable { onRetrySync() }
                        .padding(vertical = 4.dp)
                        .testTag("user_sync_status_button")
                )
            }
        }
    }
}

