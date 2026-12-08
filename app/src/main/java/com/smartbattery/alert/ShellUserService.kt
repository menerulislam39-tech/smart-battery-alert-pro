package com.smartbattery.alert

import android.content.Context
import java.util.concurrent.TimeUnit

/**
 * Shizuku UserService: runs shell commands with the shell/root
 * identity Shizuku provides.
 *
 * This is the official replacement for the removed Shizuku.newProcess
 * API (private in Shizuku API 13.1.5). Shizuku starts this service in
 * its own privileged process via Shizuku.bindUserService — it is NOT
 * declared in AndroidManifest (the Shizuku server spawns it by
 * component name) and it never runs in the app's own process.
 *
 * Only one command is ever run here: `cmd deviceidle whitelist
 * +<this app>` (see ShizukuHelper.grantBatteryExemption). The service
 * is bound with daemon(false), so it stops when the app process dies;
 * every bind is unbound again right after the single command.
 *
 * Both constructors exist on purpose: Shizuku v13 tries the Context
 * constructor first and falls back to the default one (official
 * README). The Context is not used — the command needs no app state.
 */
class ShellUserService() : IShellService.Stub() {

    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this()

    override fun runCommand(command: Array<String>): Int {
        return try {
            val process = Runtime.getRuntime().exec(command)
            val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return -1
            }
            // Drain both streams after exit so a full pipe buffer can
            // never block anything (this command prints almost nothing).
            runCatching { process.inputStream.bufferedReader().readText() }
            runCatching { process.errorStream.bufferedReader().readText() }
            process.exitValue()
        } catch (_: Exception) {
            -1
        }
    }

    private companion object {
        const val COMMAND_TIMEOUT_SECONDS = 10L
    }
}
