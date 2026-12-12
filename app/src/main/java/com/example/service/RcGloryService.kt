package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.RcGloryApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RcGloryService : Service() {

    companion object {
        const val CHANNEL_ID = "rc_glory_host"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.example.action.START_HOST"
        const val ACTION_PAUSE_ALL = "com.example.action.PAUSE_ALL"
        const val ACTION_RESUME_ALL = "com.example.action.RESUME_ALL"
        const val ACTION_STOP_HOST = "com.example.action.STOP_HOST"
        const val ACTION_SHOW_OVERLAY = "com.example.action.SHOW_OVERLAY"
        const val ACTION_SHOW_OVERLAY_FORCE = "com.example.action.SHOW_OVERLAY_FORCE"
        const val ACTION_HIDE_OVERLAY = "com.example.action.HIDE_OVERLAY"

        @Volatile
        private var activeInstance: RcGloryService? = null

        fun start(context: Context) {
            val intent = Intent(context, RcGloryService::class.java).apply {
                action = ACTION_START
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun showOverlay(context: Context, force: Boolean = false) {
            val running = activeInstance
            if (running != null) {
                running.showOverlayDirect(force)
                return
            }
            val intent = Intent(context, RcGloryService::class.java).apply {
                action = if (force) ACTION_SHOW_OVERLAY_FORCE else ACTION_SHOW_OVERLAY
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun hideOverlay(context: Context) {
            val running = activeInstance
            if (running != null) {
                running.hideOverlayDirect()
                return
            }
            // Service not running yet; nothing to hide (reset via static flag not needed)
        }
    }

    private val serviceExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + serviceExceptionHandler)
    private var monitorJob: Job? = null
    private var keepAliveJob: Job? = null
    private var lastNotification: Notification? = null
    private lateinit var overlayManager: FloatingOverlayManager

    private val powerStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val app = application as? RcGloryApplication ?: return
            if (app.engine.engineRunning.value && !app.engine.allPaused.value) {
                app.networkOptimizer.acquireLocks()
                app.networkOptimizer.refreshNetworkState()
                val act = intent?.action
                if (act == Intent.ACTION_SCREEN_ON || act == PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED) {
                    app.networkOptimizer.evictAllConnections()
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun promoteToForeground() {
        createNotificationChannel()
        val notif = lastNotification ?: buildNotification(0, 0, 0L, true, 0L).also {
            lastNotification = it
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
    }

    fun showOverlayDirect(force: Boolean) {
        val app = application as? RcGloryApplication ?: return
        app.networkOptimizer.acquireLocks()
        if (force || app.engine.engineRunning.value) {
            overlayManager.show(forceIfDismissed = force, startMinimized = !force)
        }
    }

    fun hideOverlayDirect() {
        if (::overlayManager.isInitialized) {
            overlayManager.resetDismissFlag()
            overlayManager.hide(byUser = false)
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        // Must promote to foreground immediately before doing heavy work or overlay setup
        promoteToForeground()

        val app = application as RcGloryApplication
        overlayManager = FloatingOverlayManager(
            context = this,
            engine = app.engine,
            networkOptimizer = app.networkOptimizer,
            onOpenApp = {
                val open = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                startActivity(open)
            },
            onStopHost = {
                app.networkOptimizer.releaseLocks()
                app.engine.stopHost()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        )
        app.networkOptimizer.acquireLocks()
        registerPowerReceiver()
        serviceScope.launch {
            app.engine.initializeAndAutoload()
        }
        startNotificationUpdater()
        startKeepAliveLoop()
    }

    private fun registerPowerReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                powerStateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Satisfy startForegroundService() contract on EVERY onStartCommand delivery
        promoteToForeground()
        val app = application as RcGloryApplication
        when (intent?.action) {
            ACTION_PAUSE_ALL -> app.engine.pauseAll()
            ACTION_RESUME_ALL -> {
                app.networkOptimizer.acquireLocks()
                app.engine.resumeAll()
            }
            ACTION_SHOW_OVERLAY -> {
                app.networkOptimizer.acquireLocks()
                if (app.engine.engineRunning.value) {
                    overlayManager.show(forceIfDismissed = false, startMinimized = true)
                }
            }
            ACTION_SHOW_OVERLAY_FORCE -> {
                app.networkOptimizer.acquireLocks()
                overlayManager.show(forceIfDismissed = true, startMinimized = false)
            }
            ACTION_HIDE_OVERLAY -> {
                overlayManager.resetDismissFlag()
                overlayManager.hide(byUser = false)
            }
            ACTION_STOP_HOST -> {
                overlayManager.destroy()
                app.networkOptimizer.releaseLocks()
                app.engine.stopHost()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                app.networkOptimizer.acquireLocks()
                app.engine.startHost()
            }
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val app = application as? RcGloryApplication
        app?.engine?.addLog("warn", "[SERVICE] OS dataSync FGS timeout reached; stopping foreground gracefully")
        overlayManager.destroy()
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf(startId)
    }

    private fun startKeepAliveLoop() {
        val app = application as RcGloryApplication
        keepAliveJob?.cancel()
        keepAliveJob = serviceScope.launch {
            while (isActive) {
                if (app.engine.engineRunning.value && !app.engine.allPaused.value) {
                    app.networkOptimizer.acquireLocks()
                }
                delay(8_000L)
            }
        }
    }

    private fun startNotificationUpdater() {
        val app = application as RcGloryApplication
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            combine(
                app.engine.overviewStats,
                app.networkOptimizer.telemetry,
                app.engine.allPaused
            ) { stats, tel, paused ->
                Triple(stats, tel, paused)
            }
                .conflate()
                .collect { (stats, tel, paused) ->
                    val notif = buildNotification(
                        activeGroups = stats.activeGroups,
                        activeBots = stats.activeBots,
                        totalMatches = stats.totalGlory,
                        boostOn = tel.boostActive,
                        rttMs = tel.lastPingRttMs,
                        isPaused = paused
                    )
                    lastNotification = notif
                    nm.notify(NOTIFICATION_ID, notif)
                    delay(1500L)
                }
        }
    }

    private fun buildNotification(
        activeGroups: Int,
        activeBots: Int,
        totalMatches: Long,
        boostOn: Boolean,
        rttMs: Long,
        isPaused: Boolean = false
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleAction = if (isPaused) {
            val pi = serviceActionPendingIntent(1, ACTION_RESUME_ALL)
            NotificationCompat.Action.Builder(0, getString(R.string.action_resume_all), pi).build()
        } else {
            val pi = serviceActionPendingIntent(1, ACTION_PAUSE_ALL)
            NotificationCompat.Action.Builder(0, getString(R.string.action_pause_all), pi).build()
        }

        val stopPi = serviceActionPendingIntent(2, ACTION_STOP_HOST)
        val stopAction = NotificationCompat.Action.Builder(0, getString(R.string.action_stop_host), stopPi).build()

        val popupPi = serviceActionPendingIntent(3, ACTION_SHOW_OVERLAY_FORCE)
        val popupAction = NotificationCompat.Action.Builder(0, getString(R.string.action_show_popup), popupPi).build()

        val boostLabel = if (boostOn) {
            if (rttMs > 0L) "Boost ${rttMs}ms" else "Boost ON"
        } else "Boost OFF"
        val statusText = "Squads: $activeGroups · Bots: $activeBots · Total Match: $totalMatches · $boostLabel"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(statusText))
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(toggleAction)
            .addAction(popupAction)
            .addAction(stopAction)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(ch)
        }
    }

    private fun serviceActionPendingIntent(requestCode: Int, actionStr: String): PendingIntent {
        val intent = Intent(this, RcGloryService::class.java).apply { action = actionStr }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(this, requestCode, intent, flags)
        } else {
            PendingIntent.getService(this, requestCode, intent, flags)
        }
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        if (::overlayManager.isInitialized) {
            overlayManager.destroy()
        }
        runCatching { unregisterReceiver(powerStateReceiver) }
        keepAliveJob?.cancel()
        monitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}
