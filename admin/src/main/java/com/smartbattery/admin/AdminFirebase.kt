package com.smartbattery.admin

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Admin-set kill switch, as stored in Firebase. */
data class AdminRemoteStatus(
    val enabled: Boolean,
    val message: String
)

/** Update info, as stored in Firebase. */
data class AdminUpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val notes: String
)

/**
 * Firebase control for the Admin app, plain REST (no Firebase SDK).
 *
 * Reads and writes use the Database secret (`?auth=<secret>`), which
 * authenticates as admin and bypasses the database rules — that is
 * exactly why the rules can keep `.write: false` for everyone else.
 *
 * The secret is NEVER hardcoded and NEVER stored anywhere except the
 * admin phone's own DataStore (see [AdminStore]). It is typed in once
 * by the owner, in the Admin app.
 */
object AdminFirebase {

    const val DATABASE_URL = "https://menarultech-default-rtdb.firebaseio.com"

    /** Current status, or null when it cannot be read (offline / bad secret). */
    suspend fun fetchStatus(secret: String): AdminRemoteStatus? = withContext(Dispatchers.IO) {
        val text = runCatching { httpGet(statusUrl(secret)) }.getOrNull() ?: return@withContext null
        if (text.isBlank() || text.trim() == "null") {
            return@withContext AdminRemoteStatus(enabled = true, message = "")
        }
        runCatching {
            val json = JSONObject(text)
            AdminRemoteStatus(
                enabled = json.optBoolean("enabled", true),
                message = json.optString("message", "")
            )
        }.getOrNull()
    }

    /** True when the save was accepted by Firebase. */
    suspend fun saveStatus(secret: String, status: AdminRemoteStatus): Boolean =
        withContext(Dispatchers.IO) {
            val body = JSONObject().apply {
                put("enabled", status.enabled)
                put("message", status.message)
            }.toString()
            httpPut(statusUrl(secret), body)
        }

    /** Current update info, or null when it cannot be read. */
    suspend fun fetchUpdate(secret: String): AdminUpdateInfo? = withContext(Dispatchers.IO) {
        val text = runCatching { httpGet(updateUrl(secret)) }.getOrNull() ?: return@withContext null
        if (text.isBlank() || text.trim() == "null") return@withContext null
        runCatching {
            val json = JSONObject(text)
            AdminUpdateInfo(
                versionCode = json.getLong("versionCode"),
                versionName = json.optString("versionName", ""),
                apkUrl = json.getString("apkUrl"),
                notes = json.optString("notes", "")
            )
        }.getOrNull()
    }

    /** True when the save was accepted by Firebase. */
    suspend fun saveUpdate(secret: String, info: AdminUpdateInfo): Boolean =
        withContext(Dispatchers.IO) {
            val body = JSONObject().apply {
                put("versionCode", info.versionCode)
                put("versionName", info.versionName)
                put("apkUrl", info.apkUrl)
                put("notes", info.notes)
            }.toString()
            httpPut(updateUrl(secret), body)
        }

    private fun statusUrl(secret: String) =
        "$DATABASE_URL/smartbattery/status.json?auth=${encode(secret)}"

    private fun updateUrl(secret: String) =
        "$DATABASE_URL/smartbattery/update.json?auth=${encode(secret)}"

    private fun encode(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8") }.getOrDefault(value)

    private fun httpGet(urlString: String): String {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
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

    /** PUTs a JSON body. True only on HTTP 2xx. */
    private fun httpPut(urlString: String, body: String): Boolean {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            requestMethod = "PUT"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            return connection.responseCode in 200..299
        } catch (_: Exception) {
            return false
        } finally {
            connection.disconnect()
        }
    }
}
