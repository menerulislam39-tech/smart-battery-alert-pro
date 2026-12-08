package com.smartbattery.alert

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
 *
 * README-checked (RikkaApps/Shizuku-API README, read 2026-12-08):
 * the UserService needs NO <service> entry in AndroidManifest — the
 * Shizuku server spawns it by component name; only ShizukuProvider
 * is declared there. The service implements destroy() (AIDL id
 * 16777114): the server calls it when the service is replaced, and
 * this helper calls it after each one-shot command, because
 * unbindUserService alone does NOT kill the process. version()
 * tracks the app's own versionCode, so an app update always starts
 * a fresh service instead of reusing a stale privileged process
 * running old code. tag() is set so the service identity survives
 * ProGuard/R8 renames (the class name alone would not).
 */
object ShizukuHelper {

    /**
     * The result of one attempt to grant the battery-optimization
     * exemption with Shizuku or root. Every step fails differently,
     * so the Setup screen can show WHY it did not work instead of one
     * generic "হয়নি". `via` in [Success] is "Shizuku" or "রুট".
     * Nested here on purpose: SetupScreen uses it as
     * ShizukuHelper.WhitelistTestResult.
     */
    sealed class WhitelistTestResult {
        data class Success(val via: String) : WhitelistTestResult()
        object NoPrivilege : WhitelistTestResult()
        data class BindFailed(val reason: String) : WhitelistTestResult()
        data class CommandFailed(val exitCode: Int) : WhitelistTestResult()
        object VerifyFailed : WhitelistTestResult()
        object ShizukuNotRunning : WhitelistTestResult()
        object ShizukuNotGranted : WhitelistTestResult()

        fun message(): String = when (this) {
            is Success -> "ব্যাটারি ছাড় চালু হয়েছে ✓ ($via দিয়ে)"
            NoPrivilege -> "বিশেষ অধিকার নেই — Shizuku অনুমতি দাও, বা রুট অনুমতি দাও, তারপর আবার চাপো"
            is BindFailed -> "Shizuku সার্ভিসে যুক্ত হওয়া যায়নি — $reason"
            is CommandFailed -> "ছাড় দেওয়ার কমান্ড ব্যর্থ হয়েছে (exit code: $exitCode) — Shizuku সার্ভার চালু আছে কিনা দেখো, তারপর আবার চাপো"
            VerifyFailed -> "কমান্ড চলেছে, কিন্তু যাচাইয়ে ছাড় চালু দেখাচ্ছে না — ২ নম্বর ধাপ থেকে সিস্টেম পেজে গিয়ে হাতে করো"
            ShizukuNotRunning -> "Shizuku চালু নেই — Shizuku অ্যাপ খুলে Start করো (ইনস্টল না থাকলে আগে ইনস্টল করো)"
            ShizukuNotGranted -> "Shizuku অনুমতি হয়নি — Shizuku অ্যাপে গিয়ে এই অ্যাপকে Allow করো"
        }
    }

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
     * Every step fails differently ([WhitelistTestResult]): Shizuku
     * state → bind → command exit code → verify. Shizuku is tried
     * first; root is tried only if Shizuku is not granted — and only
     * when root is already known-good or never tested yet (a denial
     * is never re-tested, so the Magisk prompt cannot pop again on
     * every tap). Returns [WhitelistTestResult.Success] only when
     * the exemption is really on afterwards.
     */
    suspend fun grantBatteryExemption(context: Context): WhitelistTestResult =
        withContext(Dispatchers.IO) {
            val pkg = context.packageName
            val command = arrayOf("cmd", "deviceidle", "whitelist", "+$pkg")
            val state = shizukuState(context)
            if (state == ShizukuState.GRANTED) {
                return@withContext grantViaShizuku(context, command)
            }
            when (val rootResult = grantViaSu(context, command)) {
                null -> when (state) {
                    ShizukuState.NOT_INSTALLED,
                    ShizukuState.NOT_RUNNING -> WhitelistTestResult.ShizukuNotRunning
                    ShizukuState.NO_PERMISSION -> WhitelistTestResult.ShizukuNotGranted
                    // Unreachable: GRANTED was handled above.
                    ShizukuState.GRANTED -> WhitelistTestResult.ShizukuNotRunning
                }
                else -> rootResult
            }
        }

    /**
     * The Shizuku path, step by step: bind the UserService, run the
     * one command, check its exit code, then verify the exemption.
     * The service is released (destroy + unbind) whatever happens.
     */
    private fun grantViaShizuku(
        context: Context,
        command: Array<String>
    ): WhitelistTestResult {
        when (val bound = bindShellService(context)) {
            is ShellBind.Failed -> return WhitelistTestResult.BindFailed(bound.reason)
            is ShellBind.Bound -> {
                var exitCode: Int
                try {
                    exitCode = bound.handle.service.runCommand(command)
                } catch (_: Exception) {
                    // Binder died mid-call (RemoteException and friends):
                    // the command's outcome is unknown.
                    exitCode = -1
                } finally {
                    bound.handle.release()
                }
                if (exitCode != 0) return WhitelistTestResult.CommandFailed(exitCode)
                if (!PermissionChecker.isIgnoringBatteryOptimizations(context)) {
                    return WhitelistTestResult.VerifyFailed
                }
                return WhitelistTestResult.Success("Shizuku")
            }
        }
    }

    /**
     * The root path. Returns null when root is not available at all
     * (no su binary, or denied before — never re-prompted), so the
     * caller falls back to reporting the Shizuku state. Otherwise
     * returns the step's own result: [WhitelistTestResult.NoPrivilege]
     * when the user just denied the su prompt,
     * [WhitelistTestResult.CommandFailed] with the su exit code (-1
     * when su itself failed or timed out), or Success/VerifyFailed.
     */
    private suspend fun grantViaSu(
        context: Context,
        command: Array<String>
    ): WhitelistTestResult? {
        if (lastRootAccess == false) return null
        if (lastRootAccess == null) {
            if (rootPresence() != RootState.PRESENT) return null
            // May pop the Magisk prompt — only runs from the user's tap.
            if (!testRootAccess()) return WhitelistTestResult.NoPrivilege
        }
        val exitCode = runSuCommand(command)
        if (exitCode != 0) return WhitelistTestResult.CommandFailed(exitCode)
        if (!PermissionChecker.isIgnoringBatteryOptimizations(context)) {
            return WhitelistTestResult.VerifyFailed
        }
        return WhitelistTestResult.Success("রুট")
    }

    /**
     * Bengali diagnosis of the Shizuku path, step by step: installed?
     * binder alive? permission? bind-only test (binds the service
     * and releases it again — runs NO command) + its outcome, and
     * whether the exemption is on right now. Runs on IO; never
     * prompts, never runs a command. The bind test runs only when
     * Shizuku is GRANTED — otherwise it reports why it was skipped.
     */
    suspend fun diagnoseShizuku(context: Context): String = withContext(Dispatchers.IO) {
        val lines = ArrayList<String>()
        val installed = isShizukuInstalled(context)
        lines += if (installed) "Shizuku ইনস্টল: আছে ✓" else "Shizuku ইনস্টল: নেই ✗"
        val binderAlive = try {
            Shizuku.pingBinder()
        } catch (_: Exception) {
            false
        }
        lines += if (binderAlive) "Shizuku সার্ভার (binder): চালু আছে ✓" else "Shizuku সার্ভার (binder): বন্ধ ✗"
        val state = shizukuState(context)
        lines += when (state) {
            ShizukuState.GRANTED -> "অনুমতি: দেওয়া আছে ✓"
            ShizukuState.NO_PERMISSION -> "অনুমতি: হয়নি ✗ — Shizuku অ্যাপে Allow করো"
            ShizukuState.NOT_RUNNING -> "অনুমতি: যাচাই করা যায়নি — সার্ভার বন্ধ"
            ShizukuState.NOT_INSTALLED -> "অনুমতি: যাচাই করা যায়নি — ইনস্টল নেই"
        }
        lines += when (rootPresence()) {
            RootState.GRANTED -> "রুট: আছে ✓"
            RootState.PRESENT -> "রুট: আছে মনে হচ্ছে (এখনো পরীক্ষা হয়নি)"
            RootState.NO_ACCESS -> "রুট: অনুমতি হয়নি"
            RootState.NOT_FOUND -> "রুট: নেই"
        }
        if (state == ShizukuState.GRANTED) {
            when (val bound = bindShellService(context)) {
                is ShellBind.Bound -> {
                    bound.handle.release()
                    lines += "Bind পরীক্ষা (কমান্ড ছাড়া): সফল ✓ — Shizuku সার্ভিস চালু হচ্ছে"
                }
                is ShellBind.Failed -> {
                    lines += "Bind পরীক্ষা (কমান্ড ছাড়া): ব্যর্থ ✗ — ${bound.reason}"
                }
            }
        } else {
            val skipReason = when (state) {
                ShizukuState.NOT_INSTALLED -> "Shizuku ইনস্টল নেই"
                ShizukuState.NOT_RUNNING -> "Shizuku সার্ভার বন্ধ"
                ShizukuState.NO_PERMISSION -> "Shizuku অনুমতি হয়নি"
                // Unreachable: GRANTED was handled above.
                ShizukuState.GRANTED -> "অজানা কারণ"
            }
            lines += "Bind পরীক্ষা (কমান্ড ছাড়া): করা হয়নি — $skipReason"
        }
        val exempt = PermissionChecker.isIgnoringBatteryOptimizations(context)
        lines += if (exempt) "ব্যাটারি ছাড় এখন: চালু আছে ✓" else "ব্যাটারি ছাড় এখন: বন্ধ ✗"
        lines.joinToString("\n")
    }

    /** The app's own versionCode: Shizuku starts a fresh UserService
     * when this changes and calls destroy() on the old one (README),
     * so the privileged process can never keep running stale code
     * from an older APK. BuildConfig is not generated for this app,
     * so the versionCode is read from the PackageManager instead of
     * being hardcoded. Falls back to 1 when it cannot be read. */
    private fun userServiceVersion(context: Context): Int {
        return try {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                info.versionCode
            }
        } catch (_: Exception) {
            1
        }
    }

    /** Outcome of one bind attempt (no command run yet). */
    private sealed class ShellBind {
        data class Bound(val handle: ShellServiceHandle) : ShellBind()
        data class Failed(val reason: String) : ShellBind()
    }

    /** One bound ShellUserService, plus everything needed to release
     * it again. */
    private class ShellServiceHandle(
        val service: IShellService,
        private val args: Shizuku.UserServiceArgs,
        private val connection: ServiceConnection
    ) {
        /** Best-effort release: ask the privileged process to exit
         * first (destroy() ends in System.exit(0)), then unbind.
         * unbindUserService alone does NOT kill the process (README),
         * so without destroy() a shell-uid process would linger after
         * every one-shot command. The process may already be dead —
         * both calls are guarded. */
        fun release() {
            runCatching { service.destroy() }
            runCatching { Shizuku.unbindUserService(args, connection, true) }
        }
    }

    /**
     * Binds ShellUserService through Shizuku — command NOT run here,
     * so diagnoseShizuku can test the bind on its own. The bind is
     * asynchronous, so the ServiceConnection hands the binder over
     * through a latch with the same 10-second cap as every other
     * command here. A timeout reports BindFailed("সময় শেষ — Shizuku
     * সাড়া দিচ্ছে না"); a missing binder reports BindFailed too.
     * Never throws.
     */
    private fun bindShellService(context: Context): ShellBind {
        if (shizukuState(context) != ShizukuState.GRANTED) {
            return ShellBind.Failed("Shizuku অনুমতি নেই বা সার্ভার বন্ধ")
        }
        return try {
            val args = Shizuku.UserServiceArgs(
                ComponentName(context.packageName, ShellUserService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("shellService")
                .tag("SbaShellService")
                .version(userServiceVersion(context))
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
            if (!connected) {
                runCatching { Shizuku.unbindUserService(args, connection, true) }
                return ShellBind.Failed("সময় শেষ — Shizuku সাড়া দিচ্ছে না")
            }
            if (binder == null) {
                runCatching { Shizuku.unbindUserService(args, connection, true) }
                return ShellBind.Failed("সার্ভিস যুক্ত হলো না (binder পাওয়া যায়নি)")
            }
            ShellBind.Bound(
                ShellServiceHandle(IShellService.Stub.asInterface(binder), args, connection)
            )
        } catch (_: Exception) {
            ShellBind.Failed("bind করতে গিয়ে ভুল হয়েছে")
        }
    }

    /** Runs one command via `su -c`, returns its exit code, or -1
     * when su failed / timed out. Never throws. */
    private fun runSuCommand(command: Array<String>): Int {
        // su -c takes a single command string.
        return runCommandExit(arrayOf("su", "-c", command.joinToString(" ")))
    }

    /** Runs a plain command, waits at most the timeout, returns its
     * exit code, or -1 when it failed / timed out. Both streams are
     * drained after exit so a full pipe buffer can never block
     * anything. Never throws. */
    private fun runCommandExit(command: Array<String>): Int {
        return try {
            val process = Runtime.getRuntime().exec(command)
            val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return -1
            }
            runCatching { process.inputStream.bufferedReader().readText() }
            runCatching { process.errorStream.bufferedReader().readText() }
            process.exitValue()
        } catch (_: Exception) {
            -1
        }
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
