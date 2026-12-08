package com.smartbattery.alert

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Admin-set kill switch, read from the owner's Firebase Realtime Database. */
data class RemoteStatus(
    val enabled: Boolean,
    val message: String
)

/**
 * Firebase control, plain REST (no Firebase SDK) — the same style as
 * [AppUpdater] (one HttpURLConnection GET, org.json parsing).
 *
 * - GET smartbattery/status.json -> {enabled, message} (kill switch)
 * - GET smartbattery/update.json -> {versionCode, versionName, apkUrl, notes}
 *
 * Both nodes are public-read in the database rules, so the user app
 * needs NO secret and sends nothing anywhere. A missing node, an
 * offline phone, or a broken response all mean "no change": the caller
 * keeps the previous state (fail-open — a network outage must never
 * kill the app by itself).
 */
object FirebaseControl {

    const val DATABASE_URL = "https://menarultech-default-rtdb.firebaseio.com"

    /** Null = could not be read (offline / broken). Caller keeps the old state. */
    suspend fun fetchStatus(): RemoteStatus? = withContext(Dispatchers.IO) {
        val text = runCatching { httpGet("$DATABASE_URL/smartbattery/status.json") }.getOrNull()
            ?: return@withContext null
        if (text.isBlank() || text.trim() == "null") {
            // Node never set yet: the app is on, no message.
            return@withContext RemoteStatus(enabled = true, message = "")
        }
        runCatching {
            val json = JSONObject(text)
            RemoteStatus(
                enabled = json.optBoolean("enabled", true),
                message = json.optString("message", "")
            )
        }.getOrNull()
    }

    /** Null = no remote update info (missing node / offline / broken). */
    suspend fun fetchRemoteUpdate(): UpdateInfo? = withContext(Dispatchers.IO) {
        val text = runCatching { httpGet("$DATABASE_URL/smartbattery/update.json") }.getOrNull()
            ?: return@withContext null
        if (text.isBlank() || text.trim() == "null") return@withContext null
        runCatching {
            val json = JSONObject(text)
            UpdateInfo(
                versionCode = json.getLong("versionCode"),
                versionName = json.optString("versionName", ""),
                apkUrl = json.getString("apkUrl"),
                notes = json.optString("notes", "")
            )
        }.getOrNull()
    }

    private fun httpGet(urlString: String): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/json")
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
