package com.smartbattery.alert

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.IBinder
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Shizuku / root — the optional advanced step in the Setup checklist.
 *
 * This is what the user kept calling "সুজুকি পারমিশন": Shizuku (or
 * root) lets the app grant ITSELF the battery-optimization exemption
 * with one shell command, instead of the user hunting for the right
 * system page. Shizuku runs as shell (uid 2000) via wireless
 * debugging or root; plain root runs as uid 0.
 *
 * Only ONE privileged thing is ever done here: `cmd deviceidle
 * whitelist +<this app>` — the battery-optimization exemption.
 * Nothing is installed, no system file is changed, no other setting
 * is touched. Without Shizuku and without root the app works exactly
 * as before (the user grants the exemption by hand from the checklist).
 *
 * No Accessibility anywhere — this is the sanctioned route for
 * advanced system control instead. No foreground service, no
 * keep-alive, no polling: every check here runs only when the Setup
 * screen is open or the user taps a button, on Dispatchers.IO.
 *
 * Shizuku API 13.1.5 (Maven Central, verified): `api` + `provider`
 * artifacts, `ShizukuProvider` in the manifest, `moe.shizuku
 * .privileged.api` in <queries>. minSdk is 26, so the 13.1.0
 * desugaring requirement (min API 23 only) does not apply.
 * Shell commands run through the official UserService path
 * (Shizuku.bindUserService + ShellUserService): Shizuku.newProcess
 * is private in 13.1.5 — "Prepare to remove Shizuku#newProcess,
 * developers should have to use UserService instead" (official
 * changelog) — so newProcess is not used anywhere.
 */
object ShizukuHelper {

    /** The Shizuku manager app's package. */
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    /** Request code for Shizuku.requestPermission. */
    private const val REQUEST_CODE = 1001

    /** How long a privileged command may run before it is killed. */
    private const val COMMAND_TIMEOUT_SECONDS = 10L

    /**
     * Last `su -c id` result, if the user ever tested it. Cached so
     * the Setup screen can show "রুট: আছে ✓" without prompting again,
     * and so granting re-uses a known-good root instead of prompting
     * twice. Null = never tested.
     */
    @Volatile
    private var lastRootAccess: Boolean? = null

    enum class ShizukuState {
        /** Shizuku app is not installed. */
        NOT_INSTALLED,
        /** Installed, but its server is not running (needs Start). */
        NOT_RUNNING,
        /** Running, but this app has not been allowed yet. */
        NO_PERMISSION,
        /** Running and this app is allowed. */
        GRANTED
    }

    enum class RootState {
        /** No su binary found. */
        NOT_FOUND,
        /** su binary exists, but access has not been tested yet. */
        PRESENT,
        /** `su -c id` returned uid=0. */
        GRANTED,
        /** su exists but the test did not return uid=0. */
        NO_ACCESS
    }

    data class PrivilegeState(
        val shizuku: ShizukuState,
        val root: RootState
    )

    /** Cheap snapshot for the Setup screen: no prompts, no waiting on
     * a Magisk dialog — the `su -c id` access test runs only when the
     * user taps "রুট পরীক্ষা করো" or "অটো ছাড় দাও". */
    suspend fun snapshot(context: Context): PrivilegeState = withContext(Dispatchers.IO) {
        val root = when (lastRootAccess) {
            true -> RootState.GRANTED
            false -> RootState.NO_ACCESS
            null -> rootPresence()
        }
        PrivilegeState(
            shizuku = shizukuState(context),
            root = root
        )
    }

    fun isShizukuInstalled(context: Context): Boolean {
        return try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0) != null
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    /** Shizuku status. Every Shizuku call is guarded: calling the API
     * while the binder is dead throws IllegalStateException. */
    fun shizukuState(context: Context): ShizukuState {
        return try {
            if (!isShizukuInstalled(context)) return ShizukuState.NOT_INSTALLED
            if (!Shizuku.pingBinder()) return ShizukuState.NOT_RUNNING
            if (Shizuku.isPreV11()) return ShizukuState.NOT_RUNNING
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                ShizukuState.GRANTED
            } else {
                ShizukuState.NO_PERMISSION
            }
        } catch (_: Exception) {
            ShizukuState.NOT_RUNNING
        }
    }

    /** Only checks whether a su binary EXISTS — never prompts. */
    fun rootPresence(): RootState {
        return try {
            val suExists = File("/system/bin/su").exists() ||
                File("/system/xbin/su").exists() ||
                whichSu()
            if (suExists) RootState.PRESENT else RootState.NOT_FOUND
        } catch (_: Exception) {
            RootState.NOT_FOUND
        }
    }

    private fun whichSu(): Boolean {
        return try {
            val out = runCommand(arrayOf("which", "su")) ?: return false
            out.isNotBlank()
        } catch (_: Exception) {
            false
        }
    }

    /** Runs `su -c id` — this MAY show the Magisk/root prompt, so it
     * is only called from a user tap, never from a background check. */
    suspend fun testRootAccess(): Boolean = withContext(Dispatchers.IO) {
        val ok = runCommand(arrayOf("su", "-c", "id"))?.contains("uid=0") == true
        lastRootAccess = ok
        ok
    }

    /** Asks Shizuku for permission (the Shizuku app shows its own
     * Allow dialog). Returns false when the binder is dead. The
     * result arrives through the OnRequestPermissionResultListener
     * registered by the Setup screen. */
    fun requestShizukuPermission(): Boolean {
        return try {
            if (!Shizuku.pingBinder()) return false
            Shizuku.requestPermission(REQUEST_CODE)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun addPermissionListener(listener: Shizuku.OnRequestPermissionResultListener) {
        runCatching { Shizuku.addRequestPermissionResultListener(listener) }
    }

    fun removePermissionListener(listener: Shizuku.OnRequestPermissionResultListener) {
        runCatching { Shizuku.removeRequestPermissionResultListener(listener) }
    }

    /**
     * Grants the battery-optimization exemption WITH Shizuku or root,
     * then VERIFIES it with the same check the checklist row uses.
     * Returns true only when the exemption is really on afterwards.
     * Shizuku is tried first; root is tried only if the user already
     * allowed it (testRootAccess prompts, so it runs here only after
     * the user tapped the button).
     */
    suspend fun grantBatteryExemption(context: Context): Boolean =
        withContext(Dispatchers.IO) {
            val pkg = context.packageName
            val command = arrayOf("cmd", "deviceidle", "whitelist", "+$pkg")
            // Root is tested only once: if the user already denied it
            // (lastRootAccess == false), testRootAccess() would pop the
            // Magisk prompt again on every tap — so a denial is never
            // re-tested here. Shizuku is tried first; root only when
            // it is already known-good or never tested yet.
            val ran = when {
                shizukuState(context) == ShizukuState.GRANTED -> runViaShizuku(context, command)
                lastRootAccess == true -> runViaSu(command)
                lastRootAccess == null && rootPresence() == RootState.PRESENT && testRootAccess() ->
                    runViaSu(command)
                else -> false
            }
            if (!ran) return@withContext false
            PermissionChecker.isIgnoringBatteryOptimizations(context)
        }

    /**
     * Runs one shell command through the Shizuku UserService
     * (ShellUserService, bound with daemon(false) so it stops when
     * the app process dies). The bind is asynchronous, so the
     * ServiceConnection hands the binder over through a latch with
     * the same 10-second cap as every other command here; the service
     * is unbound again right after the single call, whatever the
     * outcome. Any failure returns false — the caller falls back to
     * root, then to the system battery page. Never throws.
     */
    private fun runViaShizuku(context: Context, command: Array<String>): Boolean {
        if (shizukuState(context) != ShizukuState.GRANTED) return false
        return try {
            val args = Shizuku.UserServiceArgs(
                ComponentName(context.packageName, ShellUserService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("shellService")
                .tag("SbaShellService")
                .version(1)
                .debuggable(false)
            val latch = CountDownLatch(1)
            val binderRef = AtomicReference<IBinder?>(null)
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                    binderRef.set(binder)
                    latch.countDown()
                }

                override fun onServiceDisconnected(name: ComponentName) {
                    binderRef.set(null)
                }
            }
            Shizuku.bindUserService(args, connection)
            val connected = latch.await(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            val binder = binderRef.get()
            if (!connected || binder == null) {
                runCatching { Shizuku.unbindUserService(args, connection, true) }
                return false
            }
            val ok = try {
                IShellService.Stub.asInterface(binder).runCommand(command) == 0
            } catch (_: Exception) {
                false
            }
            runCatching { Shizuku.unbindUserService(args, connection, true) }
            ok
        } catch (_: Exception) {
            false
        }
    }

    private fun runViaSu(command: Array<String>): Boolean {
        // su -c takes a single command string.
        return runCommand(arrayOf("su", "-c", command.joinToString(" "))) != null
    }

    /** Runs a plain command, waits at most the timeout, returns its
     * stdout (empty string when it printed nothing), or null when it
     * failed / timed out. Never throws. */
    private fun runCommand(command: Array<String>): String? {
        return try {
            val process = Runtime.getRuntime().exec(command)
            val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return null
            }
            if (process.exitValue() != 0) return null
            process.inputStream.bufferedReader().readText()
        } catch (_: Exception) {
            null
        }
    }

    /** Opens the Shizuku manager app so the user can press Start
     * (wireless debugging / root). False when it is not installed. */
    fun openShizukuApp(context: Context): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
            ?: return false
        return PermissionChecker.openPage(context, launch)
    }

    /** Opens Shizuku on the Play Store (market app first, web
     * fallback). Used when Shizuku is not installed at all. */
    fun openShizukuPlayStore(context: Context): Boolean {
        val market = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=$SHIZUKU_PACKAGE")
        )
        if (PermissionChecker.openPage(context, market)) return true
        val web = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$SHIZUKU_PACKAGE")
        )
        if (PermissionChecker.openPage(context, web)) return true
        Toast.makeText(
            context,
            "Play Store খুলছে না — Shizuku লিখে সার্চ করো",
            Toast.LENGTH_LONG
        ).show()
        return false
    }
}
