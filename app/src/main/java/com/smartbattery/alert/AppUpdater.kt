package com.smartbattery.alert

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** One row from the update feed (version.json on menarul.cc.cd). */
data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val notes: String
)

sealed interface UpdateCheckResult {
    /** Already on the newest version. */
    data object NoUpdate : UpdateCheckResult

    /** A newer version is available. */
    data class Available(val info: UpdateInfo) : UpdateCheckResult

    /** Offline, server down, or the file is broken — try again later. */
    data object CheckFailed : UpdateCheckResult
}

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data object Downloading : UpdateDownloadState
    data class Failed(val message: String) : UpdateDownloadState
}

/**
 * In-app updater: checks one small JSON file on the user's own site
 * (menarul.cc.cd) and, when a newer versionCode exists, downloads the
 * APK and opens the system install prompt.
 *
 * - The check is one plain GET, no tracking, no analytics, no account.
 * - The server side (version.json + APK hosting) is set up separately;
 *   this is only the client. The next release MUST have a higher
 *   versionCode than the installed one, or no update is ever offered.
 */
object AppUpdater {

    const val VERSION_URL = "https://menarul.cc.cd/battery-update/version.json"

    /** The installed versionCode. */
    fun installedVersionCode(context: Context): Long {
        val info = readPackageInfo(context) ?: return 0
        return PackageInfoCompat.getLongVersionCode(info)
    }

    fun installedVersionName(context: Context): String {
        val info = readPackageInfo(context) ?: return ""
        return info.versionName.orEmpty()
    }

    private fun readPackageInfo(context: Context) = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
    }.getOrNull()

    /** Fetches version.json and compares versionCode. Any error means CheckFailed. */
    suspend fun check(context: Context): UpdateCheckResult = withContext(Dispatchers.IO) {
        val installed = installedVersionCode(context)
        val text = runCatching { httpGet(VERSION_URL) }.getOrNull()
            ?: return@withContext UpdateCheckResult.CheckFailed
        val parsed = runCatching {
            val json = JSONObject(text)
            UpdateInfo(
                versionCode = json.getLong("versionCode"),
                versionName = json.optString("versionName", "").ifBlank { "নতুন ভার্সন" },
                apkUrl = json.getString("apkUrl"),
                notes = json.optString("notes", "")
            )
        }.getOrNull() ?: return@withContext UpdateCheckResult.CheckFailed
        if (parsed.versionCode > installed) UpdateCheckResult.Available(parsed)
        else UpdateCheckResult.NoUpdate
    }

    /**
     * Downloads the APK to the app's private Download folder.
     * Returns the file, or null on any error.
     *
     * Integrity, checked before the file is ever offered for install:
     * the URL must be https (an http feed could be swapped
     * mid-download), the size must match Content-Length when the
     * server sends one (a half-downloaded file used to pass the old
     * "length > 0" check and die in the installer with an
     * un-explainable "parse error"), and the file must actually parse
     * as an APK of THIS app.
     */
    suspend fun downloadApk(context: Context, apkUrl: String): File? = withContext(Dispatchers.IO) {
        if (!apkUrl.startsWith("https://")) return@withContext null
        runCatching {
            val targetDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: context.filesDir
            if (!targetDir.exists()) targetDir.mkdirs()
            val outFile = File(targetDir, "smart-battery-alert-pro-update.apk")
            val connection = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "SmartBatteryAlertPro/${installedVersionName(context)}")
            }
            try {
                if (connection.responseCode !in 200..299) return@runCatching null
                val expectedLength = connection.contentLengthLong
                connection.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                }
                if (expectedLength > 0 && outFile.length() != expectedLength) {
                    outFile.delete()
                    return@runCatching null
                }
            } finally {
                connection.disconnect()
            }
            if (!outFile.exists() || outFile.length() <= 0) return@runCatching null
            val pkg = runCatching {
                context.packageManager.getPackageArchiveInfo(outFile.path, 0)
            }.getOrNull()
            if (pkg?.packageName != context.packageName) {
                outFile.delete()
                return@runCatching null
            }
            outFile
        }.getOrNull()
    }

    /** True when Android will let this app install APKs (the "install unknown apps" switch). */
    fun canInstallUnknown(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    /** Opens the system screen where the user turns on "install unknown apps" for this app.
     * Returns false when the page has no handler or could not open —
     * the caller (PermissionChecker) then falls back to App info
     * instead of leaving the user staring at a dead button. */
    fun openUnknownSourcesSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            if (intent.resolveActivity(context.packageManager) == null) return false
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    /** Opens the system install prompt for a downloaded APK.
     * Returns false when the install switch is off or no installer
     * handles the file — the caller shows the failure instead of
     * crashing on the startActivity. */
    fun installApk(context: Context, apkFile: File): Boolean {
        if (!canInstallUnknown(context)) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun httpGet(urlString: String): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "SmartBatteryAlertPro")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
