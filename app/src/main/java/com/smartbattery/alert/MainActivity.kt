package com.smartbattery.alert

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.smartbattery.alert.ui.screens.DashboardScreen
import com.smartbattery.alert.ui.screens.SettingsScreen
import com.smartbattery.alert.ui.screens.SetupScreen
import com.smartbattery.alert.ui.theme.SmartBatteryAlertProTheme

private enum class Screen { DASHBOARD, SETTINGS, SETUP }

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
        setContent {
            SmartBatteryAlertProTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var screen by remember { mutableStateOf(Screen.DASHBOARD) }
                    val battery by viewModel.battery.collectAsState()
                    val settings by viewModel.settings.collectAsState()
                    val alarmPlaying by viewModel.alarmPlaying.collectAsState()
                    val notificationGranted by viewModel.notificationPermission.collectAsState()
                    val estimate by viewModel.chargingEstimate.collectAsState()
                    when (screen) {
                        Screen.DASHBOARD -> DashboardScreen(
                            battery = battery,
                            settings = settings,
                            alarmPlaying = alarmPlaying,
                            notificationGranted = notificationGranted,
                            estimate = estimate,
                            viewModel = viewModel,
                            onOpenSettings = { screen = Screen.SETTINGS },
                            onOpenSetup = { screen = Screen.SETUP }
                        )
                        Screen.SETTINGS -> SettingsScreen(
                            settings = settings,
                            viewModel = viewModel,
                            onBack = { screen = Screen.DASHBOARD }
                        )
                        Screen.SETUP -> SetupScreen(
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
