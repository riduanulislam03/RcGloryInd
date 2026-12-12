package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.example.service.RcGloryService
import com.example.ui.DashboardScreen
import com.example.ui.DashboardViewModel
import com.example.ui.theme.RcGloryTheme

class MainActivity : ComponentActivity() {

    private val viewModel: DashboardViewModel by viewModels()
    private var promptedBatteryThisEntry = false

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        RcGloryService.start(this)
        promptBatteryOptimizationIfNeeded()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                RcGloryService.start(this)
                promptBatteryOptimizationIfNeeded()
            }
        } else {
            RcGloryService.start(this)
            promptBatteryOptimizationIfNeeded()
        }

        setContent {
            RcGloryTheme {
                DashboardScreen(viewModel = viewModel)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        RcGloryService.hideOverlay(this)
    }

    override fun onResume() {
        super.onResume()
        val app = application as RcGloryApplication
        if (app.engine.engineRunning.value && !app.engine.allPaused.value) {
            app.networkOptimizer.acquireLocks()
            app.networkOptimizer.refreshNetworkState()
        }
        viewModel.refreshPermissionsStatus()
        app.updateManager.triggerImmediateCheck()
    }

    override fun onStop() {
        super.onStop()
        val app = application as RcGloryApplication
        if (!isChangingConfigurations &&
            Settings.canDrawOverlays(this) &&
            app.engine.engineRunning.value &&
            app.engine.groups.value.isNotEmpty()
        ) {
            RcGloryService.showOverlay(this)
        }
    }

    @SuppressLint("BatteryLife")
    private fun promptBatteryOptimizationIfNeeded() {
        if (promptedBatteryThisEntry) return
        val pm = getSystemService(POWER_SERVICE) as? PowerManager ?: return
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        promptedBatteryThisEntry = true
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
            )
        } catch (_: Exception) {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }
}
