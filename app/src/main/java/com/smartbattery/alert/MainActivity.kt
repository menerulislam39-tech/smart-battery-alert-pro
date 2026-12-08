package com.smartbattery.alert

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import com.smartbattery.alert.ui.components.NavGlyph
import com.smartbattery.alert.ui.components.NavKind
import com.smartbattery.alert.ui.screens.DashboardScreen
import com.smartbattery.alert.ui.screens.DisabledScreen
import com.smartbattery.alert.ui.screens.GuideScreen
import com.smartbattery.alert.ui.screens.HistoryScreen
import com.smartbattery.alert.ui.screens.SettingsScreen
import com.smartbattery.alert.ui.screens.SetupScreen
import com.smartbattery.alert.ui.theme.ElectricGreen
import com.smartbattery.alert.ui.theme.SmartBatteryAlertProTheme

private enum class Screen { DASHBOARD, SETTINGS, SETUP, GUIDE, HISTORY }

class MainActivity : ComponentActivity() {

    private val viewModel: BatteryViewModel by viewModels()

    /**
     * True only when the notification request was started from the Setup
     * checklist's "অনুমতি দাও" button. There is no automatic request
     * on launch any more (code 7) — a launch-time denial used to yank
     * the user to the system settings page. The launcher callback uses
     * this flag to decide whether a permanently-denied permission
     * should open the system settings page.
     */
    private var notificationRequestFromSetup = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshNow()
        // Checklist tap, but the system showed no dialog: the permission
        // is permanently denied ("don't ask again" from an earlier
        // build, or denied before this checklist existed). The launcher
        // silently does nothing in that state, so take the user to the
        // exact notification settings page instead of leaving the
        // checklist stuck on "not granted" for ever.
        if (notificationRequestFromSetup &&
            !NotificationHelper.hasPermission(this) &&
            !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            PermissionChecker.openNotificationSettings(this)
        }
        notificationRequestFromSetup = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No automatic notification request on launch any more (code 7):
        // the Setup checklist asks for it with its own button, and a
        // launch-time denial used to yank the user to the system
        // settings page.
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
                    // afterwards the dashboard — unless a permission the
                    // alarm needs is still missing (see below). setupDone
                    // is null until DataStore loads — the real value
                    // decides, never the "not loaded yet" placeholder.
                    val setupDone by viewModel.setupDone.collectAsState()
                    var screen by remember { mutableStateOf<Screen?>(null) }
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
                    // The checklist is not first-launch-only: setupDone
                    // survives app updates, so a user who updated without
                    // ever granting a permission would otherwise never see
                    // the checklist again. While any alarm-critical
                    // permission is still missing, open Setup on every
                    // launch — the "ড্যাশবোর্ডে যাও" button always lets
                    // the user skip. ("Install unknown apps" is left out
                    // on purpose: it is only for in-app updates, not for
                    // alarms.) Overlay comes from the ViewModel flow
                    // (re-checked in refreshNow on every onResume), so
                    // returning from a settings page updates this row
                    // even when no other permission changed.
                    val fullScreenNeeded =
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                    val overlayGranted by viewModel.overlayGranted.collectAsState()
                    val permissionsMissing = !notificationGranted ||
                        !batteryOptimizationExempt ||
                        !overlayGranted ||
                        (fullScreenNeeded && !fullScreenIntentAllowed)
                    LaunchedEffect(setupDone, permissionsMissing) {
                        val done = setupDone ?: return@LaunchedEffect
                        if (screen == null) {
                            screen = if (!done || permissionsMissing) Screen.SETUP else Screen.DASHBOARD
                        } else if (screen == Screen.DASHBOARD && permissionsMissing) {
                            // A permission was revoked while the app was
                            // open on the dashboard: go back to Setup
                            // instead of leaving the dashboard with a
                            // broken alarm path. (From other screens the
                            // user stays put; the nav brings them back.)
                            screen = Screen.SETUP
                        }
                    }
                    // Admin kill switch: while off, the whole app is
                    // replaced by the "অ্যাপটি বন্ধ আছে" screen.
                    val remoteDisabled = remoteStatus?.enabled == false
                    // Bottom nav (Home / History / Guide / Settings)
                    // shows on the main screens only — not on Setup
                    // (first-launch checklist) or the disabled screen.
                    val showBottomNav = !remoteDisabled && screen != null &&
                        screen != Screen.SETUP
                    Column(Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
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
                            overlayGranted = overlayGranted,
                            fullScreenIntentAllowed = fullScreenIntentAllowed,
                            canInstallUnknownApps = canInstallUnknownApps,
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationRequestFromSetup = true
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
                            onOpenSetup = { screen = Screen.SETUP }
                        )
                        Screen.GUIDE -> GuideScreen(
                            onBack = { screen = Screen.DASHBOARD }
                        )
                        Screen.HISTORY -> HistoryScreen(
                            sessions = history,
                            onClear = { viewModel.clearHistory() }
                        )
                    }
                        }
                        if (showBottomNav) {
                            BottomNav(
                                current = screen ?: Screen.DASHBOARD,
                                onSelect = { screen = it }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshNow()
    }
}

/** Bottom nav (the design's Home / History / Guide / Settings).
 * The design's 4th tab is Analytics — the app has no analytics
 * screen, so Guide takes its place. */
@Composable
private fun BottomNav(current: Screen, onSelect: (Screen) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        BottomNavItem(
            kind = NavKind.HOME, label = "হোম",
            active = current == Screen.DASHBOARD
        ) { onSelect(Screen.DASHBOARD) }
        BottomNavItem(
            kind = NavKind.HISTORY, label = "ইতিহাস",
            active = current == Screen.HISTORY
        ) { onSelect(Screen.HISTORY) }
        BottomNavItem(
            kind = NavKind.GUIDE, label = "গাইড",
            active = current == Screen.GUIDE
        ) { onSelect(Screen.GUIDE) }
        BottomNavItem(
            kind = NavKind.SETTINGS, label = "সেটিংস",
            active = current == Screen.SETTINGS
        ) { onSelect(Screen.SETTINGS) }
    }
}

@Composable
private fun BottomNavItem(
    kind: NavKind,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        NavGlyph(kind = kind, active = active)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) ElectricGreen else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
