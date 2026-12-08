package com.smartbattery.alert

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import com.smartbattery.alert.ui.screens.DashboardScreen
import com.smartbattery.alert.ui.screens.DisabledScreen
import com.smartbattery.alert.ui.screens.GuideScreen
import com.smartbattery.alert.ui.screens.HistoryScreen
import com.smartbattery.alert.ui.screens.SettingsScreen
import com.smartbattery.alert.ui.screens.SetupScreen
import com.smartbattery.alert.ui.theme.SmartBatteryAlertProTheme

private enum class Screen { DASHBOARD, SETTINGS, SETUP, GUIDE, HISTORY }

class MainActivity : ComponentActivity() {

    private val viewModel: BatteryViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshNow()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        // Live Firebase stream (SSE): while this screen is open, an
        // admin change to the kill switch or the update arrives at
        // once — no reopening, no polling. repeatOnLifecycle cancels
        // the stream the moment the app goes to the background and
        // restarts it when it comes back. No service, no WorkManager,
        // nothing runs while the app is not on screen.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.startLiveStream()
                try {
                    awaitCancellation()
                } finally {
                    viewModel.stopLiveStream()
                }
            }
        }
        setContent {
            SmartBatteryAlertProTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    // First launch opens the permission checklist (Setup);
                    // afterwards the dashboard. setupDone is null until
                    // DataStore loads — the real value decides, never the
                    // "not loaded yet" placeholder.
                    val setupDone by viewModel.setupDone.collectAsState()
                    var screen by remember { mutableStateOf<Screen?>(null) }
                    LaunchedEffect(setupDone) {
                        val done = setupDone ?: return@LaunchedEffect
                        if (screen == null) {
                            screen = if (done) Screen.DASHBOARD else Screen.SETUP
                        }
                    }
                    val battery by viewModel.battery.collectAsState()
                    val settings by viewModel.settings.collectAsState()
                    val alarmPlaying by viewModel.alarmPlaying.collectAsState()
                    val notificationGranted by viewModel.notificationPermission.collectAsState()
                    val batteryOptimizationExempt by viewModel.batteryOptimizationExempt.collectAsState()
                    val fullScreenIntentAllowed by viewModel.fullScreenIntentAllowed.collectAsState()
                    val canInstallUnknownApps by viewModel.canInstallUnknownApps.collectAsState()
                    val estimate by viewModel.chargingEstimate.collectAsState()
                    val history by viewModel.history.collectAsState()
                    val updateAvailable by viewModel.updateAvailable.collectAsState()
                    val updateCheckStatus by viewModel.updateCheckStatus.collectAsState()
                    val updateDownloadState by viewModel.updateDownloadState.collectAsState()
                    val remoteStatus by viewModel.remoteStatus.collectAsState()
                    // Admin kill switch: while off, the whole app is
                    // replaced by the "অ্যাপটি বন্ধ আছে" screen.
                    val remoteDisabled = remoteStatus?.enabled == false
                    if (remoteDisabled) {
                        DisabledScreen(
                            message = remoteStatus?.message.orEmpty(),
                            onRecheck = { viewModel.refreshNow() }
                        )
                    } else when (screen) {
                        null -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator() }
                        Screen.SETUP -> SetupScreen(
                            notificationGranted = notificationGranted,
                            batteryOptimizationExempt = batteryOptimizationExempt,
                            fullScreenIntentAllowed = fullScreenIntentAllowed,
                            canInstallUnknownApps = canInstallUnknownApps,
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onDone = {
                                viewModel.setSetupDone()
                                screen = Screen.DASHBOARD
                            }
                        )
                        Screen.DASHBOARD -> DashboardScreen(
                            battery = battery,
                            settings = settings,
                            alarmPlaying = alarmPlaying,
                            notificationGranted = notificationGranted,
                            estimate = estimate,
                            viewModel = viewModel,
                            updateAvailable = updateAvailable,
                            updateDownloadState = updateDownloadState,
                            onOpenSettings = { screen = Screen.SETTINGS },
                            onOpenSetup = { screen = Screen.SETUP },
                            onOpenGuide = { screen = Screen.GUIDE },
                            onOpenHistory = { screen = Screen.HISTORY },
                            onDownloadUpdate = { viewModel.downloadAndInstallUpdate() },
                            onDismissUpdate = { viewModel.dismissUpdate() }
                        )
                        Screen.SETTINGS -> SettingsScreen(
                            settings = settings,
                            viewModel = viewModel,
                            updateAvailable = updateAvailable,
                            updateCheckStatus = updateCheckStatus,
                            updateDownloadState = updateDownloadState,
                            onCheckUpdate = { viewModel.checkForUpdate(manual = true) },
                            onDownloadUpdate = { viewModel.downloadAndInstallUpdate() },
                            onBack = { screen = Screen.DASHBOARD }
                        )
                        Screen.GUIDE -> GuideScreen(
                            onBack = { screen = Screen.DASHBOARD }
                        )
                        Screen.HISTORY -> HistoryScreen(
                            sessions = history,
                            onClear = { viewModel.clearHistory() },
                            onBack = { screen = Screen.DASHBOARD }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshNow()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
