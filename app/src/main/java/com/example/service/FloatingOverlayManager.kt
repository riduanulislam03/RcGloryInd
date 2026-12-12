package com.example.service

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.R
import com.example.core.Constants
import com.example.core.NetworkOptimizer
import com.example.data.BotStatus
import com.example.data.BotUiState
import com.example.data.ClanInfoUiState
import com.example.data.GroupUiState
import com.example.engine.RcGloryEngine
import com.example.ui.components.formatDurationSec
import com.example.ui.theme.BgCard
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
import com.example.ui.theme.RcGloryTheme
import com.example.ui.theme.SkyBlue
import com.example.ui.theme.SkyBlueBorder
import com.example.ui.theme.SkyBlueSoft
import com.example.ui.theme.SoftPurple
import com.example.ui.theme.SoftPurpleBorder
import com.example.ui.theme.SoftPurpleSoft
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class OverlayMode {
    FULL,
    MINI,
    BUBBLE
}

private class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)
    private var created = false

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun start() {
        if (!created) {
            savedStateController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            created = true
        }
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun destroy() {
        if (created) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        store.clear()
    }
}

class FloatingOverlayManager(
    private val context: Context,
    private val engine: RcGloryEngine,
    private val networkOptimizer: NetworkOptimizer,
    private val onOpenApp: () -> Unit,
    private val onStopHost: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var composeView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    @Volatile var dismissedByUser: Boolean = false

    private var savedX = -1
    private var savedY = -1
    private var currentModeState = mutableStateOf(OverlayMode.FULL)
    private var lastExpandedMode = OverlayMode.FULL

    fun isShowing(): Boolean = composeView != null

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    fun show(forceIfDismissed: Boolean = false, startMinimized: Boolean = false) {
        if (forceIfDismissed) dismissedByUser = false
        if (dismissedByUser && !forceIfDismissed) return
        mainHandler.post {
            currentModeState.value = if (startMinimized) OverlayMode.BUBBLE else lastExpandedMode
            showInternal()
        }
    }

    fun hide(byUser: Boolean = false) {
        if (byUser) dismissedByUser = true
        mainHandler.post {
            hideInternal()
        }
    }

    fun resetDismissFlag() {
        dismissedByUser = false
    }

    fun destroy() {
        mainHandler.post {
            hideInternal()
        }
    }

    private fun showInternal() {
        if (!canDrawOverlays()) return
        if (composeView != null) return

        val dm = context.resources.displayMetrics
        if (savedX < 0 && dm.widthPixels > 0) {
            savedX = (dm.widthPixels * 0.04f).roundToInt()
            savedY = (dm.heightPixels * 0.12f).roundToInt()
        } else if (savedX < 0) {
            savedX = 24
            savedY = 140
        }

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX
            y = savedY
        }

        val owner = OverlayLifecycleOwner()
        owner.start()

        val view = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                RcGloryTheme {
                    FloatingOverlayRoot(
                        engine = engine,
                        networkOptimizer = networkOptimizer,
                        mode = currentModeState.value,
                        getWindowPos = {
                            val p = this@FloatingOverlayManager.layoutParams
                            (p?.x ?: savedX) to (p?.y ?: savedY)
                        },
                        onMoveWindowTo = { newX, newY ->
                            moveWindowTo(newX, newY)
                        },
                        onSetMode = { next ->
                            if (next != OverlayMode.BUBBLE) {
                                lastExpandedMode = next
                            }
                            currentModeState.value = next
                        },
                        onRestoreFromBubble = {
                            currentModeState.value = lastExpandedMode
                        },
                        onClose = { hide(byUser = true) },
                        onOpenApp = {
                            hide(byUser = false)
                            onOpenApp()
                        }
                    )
                }
            }
        }

        runCatching {
            windowManager.addView(view, params)
            composeView = view
            lifecycleOwner = owner
            layoutParams = params
        }.onFailure {
            owner.destroy()
        }
    }

    private fun hideInternal() {
        val view = composeView
        val owner = lifecycleOwner
        composeView = null
        lifecycleOwner = null
        layoutParams = null
        if (view != null) {
            runCatching {
                if (view.isAttachedToWindow) {
                    windowManager.removeViewImmediate(view)
                } else {
                    windowManager.removeView(view)
                }
            }
        }
        owner?.destroy()
    }

    private fun moveWindowTo(targetX: Int, targetY: Int) {
        val view = composeView ?: return
        val params = layoutParams ?: return
        val dm = context.resources.displayMetrics
        val maxX = (dm.widthPixels - 96).coerceAtLeast(80)
        val maxY = (dm.heightPixels - 96).coerceAtLeast(80)
        params.x = targetX.coerceIn(0, maxX)
        params.y = targetY.coerceIn(0, maxY)
        savedX = params.x
        savedY = params.y
        runCatching {
            if (view.isAttachedToWindow) {
                windowManager.updateViewLayout(view, params)
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun FloatingOverlayRoot(
    engine: RcGloryEngine,
    networkOptimizer: NetworkOptimizer,
    mode: OverlayMode,
    getWindowPos: () -> Pair<Int, Int>,
    onMoveWindowTo: (Int, Int) -> Unit,
    onSetMode: (OverlayMode) -> Unit,
    onRestoreFromBubble: () -> Unit,
    onClose: () -> Unit,
    onOpenApp: () -> Unit
) {
    val groups by engine.groups.collectAsStateWithLifecycle()
    val clanInfos by engine.clanInfos.collectAsStateWithLifecycle()
    val tel by networkOptimizer.telemetry.collectAsStateWithLifecycle()
    val allPaused by engine.allPaused.collectAsStateWithLifecycle()
    val engineRunning by engine.engineRunning.collectAsStateWithLifecycle()

    var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000L) }
    LaunchedEffect(Unit) {
        while (true) {
            nowSec = System.currentTimeMillis() / 1000L
            delay(1000L)
        }
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val dm = context.resources.displayMetrics
    val maxScreenWidthDp = remember(dm.widthPixels, density.density) {
        ((dm.widthPixels / density.density) - 14f).coerceIn(280f, 430f)
    }
    val maxScreenHeightDp = remember(dm.heightPixels, density.density) {
        ((dm.heightPixels / density.density) * 0.80f).coerceIn(320f, 680f)
    }

    var boxWidthDp by remember { mutableFloatStateOf(minOf(305f, maxScreenWidthDp)) }
    var boxHeightDp by remember { mutableFloatStateOf(minOf(375f, maxScreenHeightDp)) }

    val groupsByGuild = remember(groups) {
        groups.groupBy { it.clanId.ifBlank { "default" } }
    }

    val touchSlop = remember(context) { ViewConfiguration.get(context).scaledTouchSlop.toFloat() }

    when (mode) {
        // Minimized mode: ONLY the small app emblem icon (no stroke, no green dot, no numbers)
        OverlayMode.BUBBLE -> {
            var startRawX by remember { mutableFloatStateOf(0f) }
            var startRawY by remember { mutableFloatStateOf(0f) }
            var startWinX by remember { mutableStateOf(0) }
            var startWinY by remember { mutableStateOf(0) }
            var dragged by remember { mutableStateOf(false) }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .pointerInteropFilter { event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                startRawX = event.rawX
                                startRawY = event.rawY
                                val pos = getWindowPos()
                                startWinX = pos.first
                                startWinY = pos.second
                                dragged = false
                                true
                            }
                            MotionEvent.ACTION_MOVE -> {
                                val dx = event.rawX - startRawX
                                val dy = event.rawY - startRawY
                                if (!dragged && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                                    dragged = true
                                }
                                if (dragged) {
                                    onMoveWindowTo(
                                        startWinX + dx.roundToInt(),
                                        startWinY + dy.roundToInt()
                                    )
                                }
                                true
                            }
                            MotionEvent.ACTION_UP -> {
                                if (!dragged) {
                                    onRestoreFromBubble()
                                }
                                true
                            }
                            else -> false
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.guild_emblem_ff),
                    contentDescription = "Restore RC Glory Pro Window",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(42.dp)
                )
            }
        }

        // Mini mode: ultra-compact single-group live status card, zero terminal/logs
        OverlayMode.MINI -> {
            var dragStartRawX by remember { mutableFloatStateOf(0f) }
            var dragStartRawY by remember { mutableFloatStateOf(0f) }
            var dragStartWinX by remember { mutableStateOf(0) }
            var dragStartWinY by remember { mutableStateOf(0) }

            val firstGroup = groups.firstOrNull()
            val firstClan = firstGroup?.let { clanInfos[it.clanId] }
            val totalS = groups.sumOf { it.totalMatchesStarted }
            val totalD = groups.sumOf { it.totalMatches }

            Surface(
                modifier = Modifier.width(minOf(276f, maxScreenWidthDp).dp),
                shape = RoundedCornerShape(16.dp),
                color = Color(0xF50E1626),
                border = BorderStroke(1.dp, BorderStrong),
                shadowElevation = 12.dp
            ) {
                Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .pointerInteropFilter { event ->
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            dragStartRawX = event.rawX
                                            dragStartRawY = event.rawY
                                            val pos = getWindowPos()
                                            dragStartWinX = pos.first
                                            dragStartWinY = pos.second
                                            true
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            onMoveWindowTo(
                                                dragStartWinX + (event.rawX - dragStartRawX).roundToInt(),
                                                dragStartWinY + (event.rawY - dragStartRawY).roundToInt()
                                            )
                                            true
                                        }
                                        else -> false
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.guild_emblem_ff),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = firstClan?.clanName?.ifBlank { null } ?: "RC Glory Pro",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (firstGroup != null) {
                                        "S:$totalS D:$totalD · ${firstGroup.activeBotsCount}/${firstGroup.bots.size} ${firstGroup.status}"
                                    } else {
                                        if (allPaused) "Paused" else "Idle · ${tel.networkType}"
                                    },
                                    fontSize = 9.5.sp,
                                    color = if (allPaused) GoldPrimary else EmeraldGreen
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                onClick = { onSetMode(OverlayMode.FULL) },
                                shape = RoundedCornerShape(7.dp),
                                color = SkyBlueSoft,
                                border = BorderStroke(1.dp, SkyBlueBorder)
                            ) {
                                Text(
                                    text = "Full",
                                    color = SkyBlue,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                            OverlayHeaderIconBtn(Icons.Rounded.Remove, "Minimize") { onSetMode(OverlayMode.BUBBLE) }
                            OverlayHeaderIconBtn(Icons.Rounded.Close, "Close", onClick = onClose)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MiniActionPill(
                            label = if (allPaused) "Play" else "Pause",
                            icon = if (allPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            tint = if (allPaused) EmeraldGreen else GoldPrimary,
                            modifier = Modifier.weight(1f),
                            onClick = { if (allPaused) engine.resumeAll() else engine.pauseAll() }
                        )
                        MiniActionPill(
                            label = "Restart",
                            icon = Icons.Rounded.Refresh,
                            tint = SkyBlue,
                            modifier = Modifier.weight(1f),
                            onClick = { engine.restartAllActiveGroups() }
                        )
                        MiniActionPill(
                            label = "Open",
                            icon = Icons.AutoMirrored.Rounded.OpenInNew,
                            tint = TextPrimary,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenApp
                        )
                    }
                }
            }
        }

        // Full In-App Mirror Window (NO terminal/log printer; shows Guild Hero + Overview + Group/Bot cards)
        OverlayMode.FULL -> {
            val uiScale = (boxWidthDp / 342f).coerceIn(0.68f, 1.04f)
            var dragStartRawX by remember { mutableFloatStateOf(0f) }
            var dragStartRawY by remember { mutableFloatStateOf(0f) }
            var dragStartWinX by remember { mutableStateOf(0) }
            var dragStartWinY by remember { mutableStateOf(0) }

            var resizeStartRawX by remember { mutableFloatStateOf(0f) }
            var resizeStartRawY by remember { mutableFloatStateOf(0f) }
            var resizeStartW by remember { mutableFloatStateOf(boxWidthDp) }
            var resizeStartH by remember { mutableFloatStateOf(boxHeightDp) }
            var resizeDragged by remember { mutableStateOf(false) }

            Surface(
                modifier = Modifier
                    .width(boxWidthDp.dp)
                    .height(boxHeightDp.dp),
                shape = RoundedCornerShape((18f * uiScale).dp),
                color = Color(0xF60B111E),
                border = BorderStroke(1.dp, BorderStrong),
                shadowElevation = 16.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding((11f * uiScale).dp),
                    verticalArrangement = Arrangement.spacedBy((8f * uiScale).dp)
                ) {
                    // Top Bar: ONLY left title area intercepts drag; right buttons stay 100% clickable!
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy((7f * uiScale).dp),
                            modifier = Modifier
                                .weight(1f)
                                .pointerInteropFilter { event ->
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            dragStartRawX = event.rawX
                                            dragStartRawY = event.rawY
                                            val pos = getWindowPos()
                                            dragStartWinX = pos.first
                                            dragStartWinY = pos.second
                                            true
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            onMoveWindowTo(
                                                dragStartWinX + (event.rawX - dragStartRawX).roundToInt(),
                                                dragStartWinY + (event.rawY - dragStartRawY).roundToInt()
                                            )
                                            true
                                        }
                                        else -> false
                                    }
                                }
                        ) {
                            Image(
                                painter = painterResource(R.drawable.guild_emblem_ff),
                                contentDescription = "RC Glory Pro",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size((24f * uiScale).dp)
                            )
                            Column {
                                Text(
                                    text = "RC Glory Pro",
                                    fontSize = (13f * uiScale).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size((5.5f * uiScale).dp)
                                            .clip(CircleShape)
                                            .background(if (engineRunning && !allPaused) EmeraldGreen else GoldPrimary)
                                    )
                                    Text(
                                        text = if (allPaused) "Paused" else if (tel.lastPingRttMs > 0) "Online · ${tel.lastPingRttMs}ms" else "Online",
                                        fontSize = (9.5f * uiScale).sp,
                                        color = if (allPaused) GoldPrimary else EmeraldGreen,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                onClick = { onSetMode(OverlayMode.MINI) },
                                shape = RoundedCornerShape(7.dp),
                                color = SkyBlueSoft,
                                border = BorderStroke(1.dp, SkyBlueBorder)
                            ) {
                                Text(
                                    text = "Mini",
                                    color = SkyBlue,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                            OverlayHeaderIconBtn(Icons.Rounded.Remove, "Minimize") {
                                onSetMode(OverlayMode.BUBBLE)
                            }
                            OverlayHeaderIconBtn(Icons.Rounded.Close, "Close", onClick = onClose)
                        }
                    }

                    // Scrollable In-App Dashboard Body (matches app Screenshot 2)
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy((9f * uiScale).dp)
                    ) {
                        if (groups.isEmpty()) {
                            item(key = "overlay_empty") {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(13.dp),
                                    color = BgCard,
                                    border = BorderStroke(1.dp, BorderSubtle)
                                ) {
                                    Column(
                                        modifier = Modifier.padding((16f * uiScale).dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Groups,
                                            contentDescription = null,
                                            tint = TextMuted,
                                            modifier = Modifier.size((24f * uiScale).dp)
                                        )
                                        Text(
                                            text = "No Active Guild Squads Hosted",
                                            fontSize = (12f * uiScale).sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "Tap Open RC Glory Pro below to launch squads.",
                                            fontSize = (10f * uiScale).sp,
                                            color = TextMuted
                                        )
                                    }
                                }
                            }
                        } else {
                            groupsByGuild.forEach { (clanId, guildGroups) ->
                                val clanInfo = clanInfos[clanId]
                                item(key = "overlay_guild_$clanId") {
                                    OverlayGuildHeroAndOverview(
                                        clanId = clanId,
                                        clanInfo = clanInfo,
                                        guildGroups = guildGroups,
                                        scale = uiScale
                                    )
                                }
                                guildGroups.forEach { group ->
                                    item(key = "overlay_group_${group.groupId}") {
                                        OverlaySquadGroupCard(
                                            group = group,
                                            nowSec = nowSec,
                                            scale = uiScale,
                                            onRestart = { engine.restartGroup(group.groupId) },
                                            onTogglePause = {
                                                if (group.isPaused) engine.resumeGroup(group.groupId)
                                                else engine.pauseGroup(group.groupId)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Bottom Open App CTA + Proportional Box Resize Handle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy((7f * uiScale).dp)
                    ) {
                        Button(
                            onClick = onOpenApp,
                            modifier = Modifier
                                .weight(1f)
                                .height((36f * uiScale).coerceAtLeast(28f).dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF2563EB),
                                contentColor = Color.White
                            )
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size((14f * uiScale).dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Open RC Glory Pro",
                                fontSize = (11f * uiScale).sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Raw-coordinate corner resize grip: drag diagonally to resize OR tap to cycle Small/Medium/Large
                        Surface(
                            modifier = Modifier
                                .size(38.dp)
                                .pointerInteropFilter { event ->
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN -> {
                                            resizeStartRawX = event.rawX
                                            resizeStartRawY = event.rawY
                                            resizeStartW = boxWidthDp
                                            resizeStartH = boxHeightDp
                                            resizeDragged = false
                                            true
                                        }
                                        MotionEvent.ACTION_MOVE -> {
                                            val dxPx = event.rawX - resizeStartRawX
                                            val dyPx = event.rawY - resizeStartRawY
                                            if (!resizeDragged && hypot(dxPx.toDouble(), dyPx.toDouble()) > touchSlop) {
                                                resizeDragged = true
                                            }
                                            if (resizeDragged) {
                                                val dxDp = dxPx / density.density
                                                val dyDp = dyPx / density.density
                                                boxWidthDp = (resizeStartW + dxDp).coerceIn(215f, maxScreenWidthDp)
                                                boxHeightDp = (resizeStartH + dyDp).coerceIn(220f, maxScreenHeightDp)
                                            }
                                            true
                                        }
                                        MotionEvent.ACTION_UP -> {
                                            if (!resizeDragged) {
                                                if (boxWidthDp < 260f) {
                                                    boxWidthDp = minOf(305f, maxScreenWidthDp)
                                                    boxHeightDp = minOf(375f, maxScreenHeightDp)
                                                } else if (boxWidthDp < maxScreenWidthDp - 18f) {
                                                    boxWidthDp = maxScreenWidthDp
                                                    boxHeightDp = minOf(520f, maxScreenHeightDp)
                                                } else {
                                                    boxWidthDp = 225f
                                                    boxHeightDp = 245f
                                                }
                                            }
                                            true
                                        }
                                        MotionEvent.ACTION_CANCEL -> true
                                        else -> false
                                    }
                                },
                            shape = RoundedCornerShape(9.dp),
                            color = BgInset,
                            border = BorderStroke(1.dp, SkyBlueBorder)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenInFull,
                                    contentDescription = "Resize floating window",
                                    tint = SkyBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayGuildHeroAndOverview(
    clanId: String,
    clanInfo: ClanInfoUiState?,
    guildGroups: List<GroupUiState>,
    scale: Float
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

    Column(verticalArrangement = Arrangement.spacedBy((8f * scale).dp)) {
        // Guild Hero Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape((13f * scale).dp),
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
                    .padding((10f * scale).dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((8f * scale).dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size((36f * scale).dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0xCC0B1222))
                            .border(1.dp, Color(0x2E7C9EE2), RoundedCornerShape(9.dp))
                            .padding(2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.guild_emblem_ff),
                            contentDescription = clanName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy((4f * scale).dp)) {
                        Text(
                            text = clanName,
                            fontSize = (12.5f * scale).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy((4f * scale).dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OverlayMetaPill("ID $clanId", scale)
                            OverlayMetaPill("LV.${clanInfo?.level ?: 1}", scale)
                            OverlayMetaPill(region, scale)
                            if (clanInfo != null && clanInfo.memberCount > 0) {
                                OverlayMetaPill("${clanInfo.memberCount}/${clanInfo.capacity}", scale)
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.padding(start = (6f * scale).dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "GLORY",
                        fontSize = (7.5f * scale).sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMuted
                    )
                    Text(
                        text = "$totalGlory",
                        fontSize = (14f * scale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = GoldPrimary
                    )
                    Text(
                        text = "+$displayedGained Gained",
                        fontSize = (8.5f * scale).sp,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldGreen
                    )
                }
            }
        }

        // 3-Card Overview Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy((6f * scale).dp)
        ) {
            OverlayOverviewMiniCard(
                label = "GROUPS",
                value = "${guildGroups.size}",
                icon = Icons.Rounded.Layers,
                accentColor = SkyBlue,
                bgSoft = SkyBlueSoft,
                border = SkyBlueBorder,
                scale = scale,
                modifier = Modifier.weight(1f)
            )
            OverlayOverviewMiniCard(
                label = "ACTIVE",
                value = "$activeGroups",
                icon = Icons.Rounded.Shield,
                accentColor = EmeraldGreen,
                bgSoft = EmeraldSoft,
                border = EmeraldBorder,
                scale = scale,
                modifier = Modifier.weight(1f)
            )
            OverlayOverviewMiniCard(
                label = "BOTS",
                value = "$totalBots",
                icon = Icons.Rounded.Groups,
                accentColor = SoftPurple,
                bgSoft = SoftPurpleSoft,
                border = SoftPurpleBorder,
                scale = scale,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun OverlayMetaPill(text: String, scale: Float) {
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = Color(0xD9111D34),
        border = BorderStroke(1.dp, Color(0x2E6892E4))
    ) {
        Text(
            text = text,
            fontSize = (8f * scale).sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFFB1C4E6),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = (4.5f * scale).dp, vertical = (1.5f * scale).dp)
        )
    }
}

@Composable
private fun OverlayOverviewMiniCard(
    label: String,
    value: String,
    icon: ImageVector,
    accentColor: Color,
    bgSoft: Color,
    border: Color,
    scale: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape((10f * scale).dp),
        color = BgCard,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier.padding((7f * scale).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy((6f * scale).dp)
        ) {
            Box(
                modifier = Modifier
                    .size((22f * scale).dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(bgSoft)
                    .border(1.dp, border, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size((12f * scale).dp))
            }
            Column {
                Text(
                    text = label,
                    fontSize = (7f * scale).sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    fontSize = (12.5f * scale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
private fun OverlaySquadGroupCard(
    group: GroupUiState,
    nowSec: Long,
    scale: Float,
    onRestart: () -> Unit,
    onTogglePause: () -> Unit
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
        shape = RoundedCornerShape((13f * scale).dp),
        color = BgCard,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding((10f * scale).dp),
            verticalArrangement = Arrangement.spacedBy((8f * scale).dp)
        ) {
            // Group Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((5f * scale).dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size((21f * scale).dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(GoldSoft)
                            .border(1.dp, GoldBorder, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.SportsEsports,
                            contentDescription = null,
                            tint = GoldPrimary,
                            modifier = Modifier.size((12f * scale).dp)
                        )
                    }
                    Text(
                        text = "Group #${group.groupId.takeLast(6)}",
                        fontSize = (11f * scale).sp,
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
                            text = group.region,
                            fontSize = (8f * scale).sp,
                            fontWeight = FontWeight.Bold,
                            color = GoldPrimary,
                            modifier = Modifier.padding(horizontal = (5f * scale).dp, vertical = 1.dp)
                        )
                    }
                    Text(
                        text = "S:${group.totalMatchesStarted} D:${group.totalMatches}",
                        fontSize = (8.5f * scale).sp,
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
                        modifier = Modifier.padding(horizontal = (6f * scale).dp, vertical = (2.5f * scale).dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size((4.5f * scale).dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = group.status,
                            fontSize = (8f * scale).sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            maxLines = 1
                        )
                    }
                }
            }

            // 4-Stat Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy((5f * scale).dp)
            ) {
                OverlayInsetStatCell("SQUAD", "${group.bots.size}/${Constants.TEAM_SIZE}", scale, Modifier.weight(1f))
                OverlayInsetStatCell("LIVE", "${group.activeBotsCount}/${group.bots.size}", scale, Modifier.weight(1f), EmeraldGreen)
                OverlayInsetStatCell("GLORY", "${group.groupGlory}", scale, Modifier.weight(1f), GoldPrimary)
                OverlayInsetStatCell(
                    label = "TIME",
                    value = timerStr,
                    scale = scale,
                    modifier = Modifier.weight(1f),
                    valueColor = if (uptimeSec >= Constants.GROUP_LIFETIME_SEC - 180L) GoldPrimary else SkyBlue
                )
            }

            // 2-Column Bot Mini Cards Grid
            Column(verticalArrangement = Arrangement.spacedBy((6f * scale).dp)) {
                group.bots.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy((6f * scale).dp)
                    ) {
                        pair.forEach { bot ->
                            OverlayBotMiniCard(bot = bot, scale = scale, modifier = Modifier.weight(1f))
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // Restart + Pause Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy((6f * scale).dp)
            ) {
                OutlinedButton(
                    onClick = onRestart,
                    modifier = Modifier
                        .weight(1f)
                        .height((34f * scale).coerceAtLeast(26f).dp),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, GoldBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = GoldSoft,
                        contentColor = Color(0xFFF3D272)
                    )
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size((12f * scale).dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Restart", fontSize = (10f * scale).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onTogglePause,
                    modifier = Modifier
                        .weight(1f)
                        .height((34f * scale).coerceAtLeast(26f).dp),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, if (group.isPaused) EmeraldBorder else BorderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (group.isPaused) EmeraldSoft else Color(0xFF151E30),
                        contentColor = if (group.isPaused) EmeraldGreen else Color(0xFFE2E9F7)
                    )
                ) {
                    Icon(
                        imageVector = if (group.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size((12f * scale).dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = if (group.isPaused) "Resume" else "Pause",
                        fontSize = (10f * scale).sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayInsetStatCell(
    label: String,
    value: String,
    scale: Float,
    modifier: Modifier = Modifier,
    valueColor: Color = TextPrimary
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape((8f * scale).dp),
        color = BgInset,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = (6f * scale).dp, vertical = (5f * scale).dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = label,
                fontSize = (7f * scale).sp,
                fontWeight = FontWeight.Bold,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontSize = (10.5f * scale).sp,
                fontWeight = FontWeight.ExtraBold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OverlayBotMiniCard(
    bot: BotUiState,
    scale: Float,
    modifier: Modifier = Modifier
) {
    val dotColor = when (bot.status) {
        BotStatus.ONLINE, BotStatus.IN_MATCH -> EmeraldGreen
        BotStatus.IN_TEAM, BotStatus.SEARCHING, BotStatus.CONNECTING -> GoldPrimary
        BotStatus.PAUSED -> TextMuted
        BotStatus.ERROR, BotStatus.OFFLINE -> CrimsonRed
    }
    val statusText = bot.status.displayLabel()

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape((9f * scale).dp),
        color = BgInset,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding((7f * scale).dp),
            verticalArrangement = Arrangement.spacedBy((4f * scale).dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((4f * scale).dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size((11f * scale).dp)
                    )
                    Text(
                        text = bot.nickname.ifBlank { bot.accountId },
                        fontSize = (9.5f * scale).sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size((4.5f * scale).dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = statusText,
                        fontSize = (7.5f * scale).sp,
                        fontWeight = FontWeight.Bold,
                        color = dotColor,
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
                    fontSize = (8f * scale).sp,
                    fontWeight = FontWeight.Medium,
                    color = EmeraldGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EmojiEvents,
                        contentDescription = null,
                        tint = GoldPrimary,
                        modifier = Modifier.size((9.5f * scale).dp)
                    )
                    Text(
                        text = "${bot.botGlory}",
                        fontSize = (8.5f * scale).sp,
                        fontWeight = FontWeight.Bold,
                        color = GoldPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayHeaderIconBtn(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = BgInset,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Box(
            modifier = Modifier.size(29.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = desc,
                tint = TextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun MiniActionPill(
    label: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(9.dp),
        color = BgInset,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1
            )
        }
    }
}
