package com.smartbattery.alert

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Always-on monitor service (code 10): Smart Event Mode-এ ব্যাটারি %
 * আর WiFi নজরদারি — অ্যাপ কেটে দিলেও (swipe-away) বাঁচে।
 *
 * কেন লাগলো: ব্যাটারি % আগে শুধু BatteryViewModel-এর dynamic
 * ACTION_BATTERY_CHANGED রিসিভার দেখত — সেটা প্রসেসের ভেতরে, তাই
 * কেটে দিলে আর কেউ লেভেল দেখত না; ১৫ মিনিটের WorkManager ব্যাকআপই
 * একমাত্র জাল ছিল, আর Doze + HyperOS সেটা ঘণ্টার পর ঘণ্টা পিছিয়ে
 * দেয়। এই সার্ভিস প্রসেস বাঁচিয়ে রাখে, তাই রিসিভার আর WiFi
 * NetworkCallback দুটোই কেটে দেওয়ার পরেও চলে।
 *
 * চালু হয়: অ্যাপ খুললে (ViewModel-এর settings collector),
 * BOOT_COMPLETED-এ, চার্জার লাগানো/খোলায় (manifest receiver),
 * ৫ মিনিটের রিমাইন্ডার / snooze-এ, আর ১৫ মিনিটের ব্যাকআপ
 * worker-এ — যেকোনো একটা পথেই না-চললে আবার চালু হয়।
 *
 * বন্ধ হয় শুধু: mode = BACKGROUND OFF, বা "অ্যাপ সম্পূর্ণ বন্ধ" ON।
 * চার্জার খুললে বন্ধ হয় না — সার্ভিস চার্জের সাথে বাঁধা নয়, সবসময়
 * চলে (ইউজারের কথা, কোড ১০)।
 *
 * Type specialUse: মনিটরিং mediaPlayback / dataSync / health —
 * কোনো টাইপেই পড়ে না; Android 14+ specialUse-এর subtype property
 * ছাড়া চালু হতে দেয় না (manifest-এ ঘোষিত)। ব্যাকগ্রাউন্ড থেকে
 * চালু করতে গেলে Android 12+ FGS-start বাধা দিতে পারে — BOOT_COMPLETED
 * সেই বাধার ছাড়ের তালিকায় আছে, আর SYSTEM_ALERT_WINDOW পারমিশন
 * থাকলেও ছাড় আছে; তবুও না-পারলে start() নীরবে ব্যর্থ হয় (ক্র্যাশ
 * নয়) — ব্যাকআপ worker আর পরের বার অ্যাপ খোলা তখন জাল হিসেবে থাকে।
 *
 * খরচ: ইভেন্ট-চালিত শোনা — কোনো পোলিং নেই, কোনো wake lock নেই।
 * সার্ভিস শুধু ব্যাটারি/WiFi ইভেন্ট এলে জাগে; বাকি সময় ঘুমায়।
 * দৃশ্যমান খরচ একটাই — স্থায়ী নোটিফিকেশন ("Smart Battery Alert Pro
 * চালু আছে")। সৎ সীমা: Force Stop করলে কোনো অ্যাপই কিছু করতে পারে
 * না; HyperOS চরম মেমোরি চাপে মেরে ফেললে START_STICKY + receiver +
 * worker আবার চালু করে। মনিটর নোটিফিকেশনের চ্যানেল বন্ধ করলে
 * সার্ভিসও বন্ধ হয়ে যেতে পারে — তাই চ্যানেলটা বন্ধ করো না।
 */
class MonitorService : Service() {

    companion object {
        const val ACTION_START = "com.smartbattery.alert.ACTION_START_MONITOR"
        const val ACTION_STOP = "com.smartbattery.alert.ACTION_STOP_MONITOR"

        /** True while the service process-side exists. */
        @Volatile
        var isRunning = false
            private set

        /** Start it if it is not already running. Never crashes:
         * a refused background start just means the backup worker /
         * next app-open is the safety net. */
        fun start(context: Context) {
            val intent = Intent(context, MonitorService::class.java)
                .setAction(ACTION_START)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    @Suppress("DEPRECATION")
                    context.startService(intent)
                }
            } catch (_: Exception) {
                // ForegroundServiceStartNotAllowedException (Android 12+
                // background start) and friends: swallow, do not crash.
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, MonitorService::class.java))
            }
        }

        /**
         * Start/stop to match these settings. Called whenever settings
         * change (ViewModel), so the service follows mode + fully-stopped
         * without any polling of its own.
         */
        fun sync(context: Context, settings: AppSettings) {
            val shouldRun =
                settings.mode == OperatingMode.SMART_EVENT && !settings.appFullyStopped
            if (shouldRun) {
                if (!isRunning) start(context)
            } else {
                if (isRunning) stop(context)
            }
        }

        /** Read the real settings, then sync. For receiver/worker call sites. */
        suspend fun ensureRunning(context: Context) {
            val repository = SettingsRepository(context.applicationContext)
            sync(context.applicationContext, repository.settings.first())
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val registrationLock = Any()

    /** True once the battery receiver + WiFi callback are registered. */
    private var listenersRegistered = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_BATTERY_CHANGED) return
            val info = BatteryManagerHelper.fromIntent(intent, context.applicationContext)
            // UI-independent path: the engine (mutex + DataStore fired
            // set) makes double-feeding from here and the ViewModel
            // safe — a threshold can never ring twice from it.
            serviceScope.launch {
                BatteryAlertEngine.handleReading(context.applicationContext, info)
                ChargeSessionTracker.onReading(context.applicationContext, info)
                // ETA samples (code 11): persist the charging-rate
                // samples so the dashboard ETA is ready the moment the
                // app reopens after a swipe-kill — the ViewModel used
                // to keep them only in memory, so they died with the
                // process and the ETA showed "Calculating…" until new
                // samples grew.
                SettingsRepository(context.applicationContext).recordChargeSample(
                    System.currentTimeMillis(), info.levelPercent, info.isCharging
                )
            }
            BatteryWidgetProvider.updateAll(context.applicationContext, info)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Foreground at once: a background startForegroundService call
        // must promote within seconds, or the system kills the service.
        startAsForeground()
        serviceScope.launch {
            val repository = SettingsRepository(applicationContext)
            val settings = repository.settings.first()
            if (settings.mode != OperatingMode.SMART_EVENT || settings.appFullyStopped) {
                // Started, but the user does not want monitoring —
                // stop right away instead of lingering.
                stopSelf()
                return@launch
            }
            registerListeners()
            BatteryAlertEngine.scheduleBackupWork(applicationContext, settings)
        }
        // Null intent = the system restarted us after a kill
        // (START_STICKY): same path — promote, re-check, re-register.
        return START_STICKY
    }

    private fun startAsForeground() {
        val notification = NotificationHelper.monitorNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NotificationHelper.NOTIFICATION_ID_MONITOR,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NotificationHelper.NOTIFICATION_ID_MONITOR, notification)
        }
    }

    private fun registerListeners() {
        synchronized(registrationLock) {
            if (listenersRegistered) return
            ContextCompat.registerReceiver(
                this, batteryReceiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            // Singleton guard: the ViewModel may already hold the same
            // callback while the app is open — register() is a no-op then.
            ConnectionMonitor.register(applicationContext)
            listenersRegistered = true
        }
    }

    override fun onDestroy() {
        synchronized(registrationLock) {
            if (listenersRegistered) {
                runCatching { unregisterReceiver(batteryReceiver) }
                // Sole-owner cleanup: the ViewModel's collector
                // unregisters on the same mode/stopped transitions,
                // and its onCleared() skips unregistering while this
                // service is running — so this never steals the
                // callback from a live dashboard.
                ConnectionMonitor.unregister(applicationContext)
                listenersRegistered = false
            }
        }
        serviceScope.cancel()
        isRunning = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
