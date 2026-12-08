package com.smartbattery.alert

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Admin-set kill switch, read from the owner's Firebase Realtime Database. */
data class RemoteStatus(
    val enabled: Boolean,
    val message: String
)

/** Firebase Realtime Database HTTP error, carrying the status code so
    callers can tell "wrong rules / not public yet" (401/403) apart
    from a network failure. */
class FirebaseHttpException(val code: Int) : Exception("Firebase HTTP $code")

/**
 * Firebase control, plain REST (no Firebase SDK) — the same style as
 * [AppUpdater] (one HttpURLConnection GET, org.json parsing).
 *
 * - GET smartbattery/status.json -> {enabled, message} (kill switch)
 * - GET smartbattery/update.json -> {versionCode, versionName, apkUrl, notes}
 * - GET smartbattery.json + "Accept: text/event-stream" -> a live SSE
 *   stream of the whole smartbattery tree (see [streamControl])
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
        runCatching { parseStatus(JSONObject(text)) }.getOrNull()
    }

    /** Null = no remote update info (missing node / offline / broken). */
    suspend fun fetchRemoteUpdate(): UpdateInfo? = withContext(Dispatchers.IO) {
        val text = runCatching { httpGet("$DATABASE_URL/smartbattery/update.json") }.getOrNull()
            ?: return@withContext null
        if (text.isBlank() || text.trim() == "null") return@withContext null
        runCatching { parseUpdate(JSONObject(text)) }.getOrNull()
            ?.takeIf { it.versionCode > 0 && it.apkUrl.isNotBlank() }
    }

    private fun parseStatus(json: JSONObject): RemoteStatus =
        RemoteStatus(
            enabled = json.optBoolean("enabled", true),
            message = json.optString("message", "")
        )

    private fun parseUpdate(json: JSONObject): UpdateInfo =
        UpdateInfo(
            versionCode = json.optLong("versionCode", 0),
            versionName = json.optString("versionName", "").ifBlank { "নতুন ভার্সন" },
            apkUrl = json.optString("apkUrl", ""),
            notes = json.optString("notes", "")
        )

    /**
     * Live stream of the whole smartbattery tree over Firebase's REST
     * streaming (Server-Sent Events) — no SDK, no new dependency.
     *
     * Firebase sends one `event: put` with the full tree right after
     * connecting, then a `put`/`patch` for every change, so an admin
     * edit arrives at once instead of waiting for the next check.
     * `keep-alive` events and `: ...` comment lines are ignored.
     *
     * Runs until [isActive] is false or the caller's job is cancelled
     * (the socket is disconnected on cancel, so the blocking read
     * ends at once). On a network drop it reconnects with backoff —
     * 2 s, 5 s, 10 s, then 30 s at most — but only while [isActive]
     * is still true. Callbacks run on the IO thread; StateFlow
     * assignment is safe there, anything else belongs in a coroutine
     * the caller launches.
     */
    suspend fun streamControl(
        onStatus: (RemoteStatus) -> Unit,
        onUpdate: (UpdateInfo) -> Unit,
        isActive: () -> Boolean
    ) = withContext(Dispatchers.IO) {
        var lastStatus: RemoteStatus? = null
        var lastUpdate: UpdateInfo? = null

        /** Applies one streamed change to the cached state. */
        fun applyPut(path: String, data: Any?) {
            when {
                path == "/" -> {
                    val obj = data as? JSONObject ?: return
                    (obj.opt("status") as? JSONObject)?.let {
                        lastStatus = parseStatus(it)
                        lastStatus?.let(onStatus)
                    }
                    (obj.opt("update") as? JSONObject)?.let {
                        val parsed = parseUpdate(it)
                        if (parsed.versionCode > 0 && parsed.apkUrl.isNotBlank()) {
                            lastUpdate = parsed
                            lastUpdate?.let(onUpdate)
                        }
                    }
                }
                path == "/status" -> {
                    val obj = data as? JSONObject ?: return
                    lastStatus = parseStatus(obj)
                    lastStatus?.let(onStatus)
                }
                path == "/update" -> {
                    val obj = data as? JSONObject ?: return
                    val parsed = parseUpdate(obj)
                    if (parsed.versionCode > 0 && parsed.apkUrl.isNotBlank()) {
                        lastUpdate = parsed
                        lastUpdate?.let(onUpdate)
                    }
                }
                path.startsWith("/status/") -> {
                    val base = lastStatus ?: RemoteStatus(enabled = true, message = "")
                    lastStatus = when (path.removePrefix("/status/")) {
                        "enabled" -> base.copy(enabled = data as? Boolean ?: return)
                        "message" -> base.copy(message = data as? String ?: return)
                        else -> return
                    }
                    lastStatus?.let(onStatus)
                }
                path.startsWith("/update/") -> {
                    // A patch can arrive before any full tree (e.g. a
                    // reconnect mid-edit): keep its fields on an empty
                    // base instead of dropping them, and only notify
                    // once the update is complete enough to use.
                    val base = lastUpdate ?: UpdateInfo(0, "", "", "")
                    lastUpdate = when (path.removePrefix("/update/")) {
                        "versionCode" -> base.copy(versionCode = (data as? Number)?.toLong() ?: return)
                        "versionName" -> base.copy(versionName = data as? String ?: return)
                        "apkUrl" -> base.copy(apkUrl = data as? String ?: return)
                        "notes" -> base.copy(notes = data as? String ?: return)
                        else -> return
                    }
                    lastUpdate?.let {
                        if (it.versionCode > 0 && it.apkUrl.isNotBlank()) onUpdate(it)
                    }
                }
            }
        }

        /** A patch carries several relative paths under one base path. */
        fun applyPatch(path: String, data: Any?) {
            val obj = data as? JSONObject ?: return
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val fullPath = if (path == "/") "/$key" else "$path/$key"
                applyPut(fullPath, obj.opt(key))
            }
        }

        val backoffs = longArrayOf(2_000L, 5_000L, 10_000L, 30_000L)
        var failures = 0
        var authRevoked = false
        while (isActive()) {
            var receivedEvent = false
            try {
                val connection = openStream("$DATABASE_URL/smartbattery.json")
                try {
                    // Unblock the read below the moment the caller
                    // cancels — otherwise readLine() would hang.
                    currentCoroutineContext()[Job]?.invokeOnCompletion {
                        connection.disconnect()
                    }
                    val reader = connection.inputStream.bufferedReader()
                    var event: String? = null
                    val dataLines = StringBuilder()
                    while (isActive()) {
                        val line = reader.readLine() ?: break
                        when {
                            line.isBlank() -> {
                                if (event == "auth_revoked") {
                                    // Permission revoked: reconnecting
                                    // cannot fix it — stop the stream
                                    // like a 401/403 below.
                                    authRevoked = true
                                    break
                                }
                                if (event == "cancel") {
                                    // Firebase cancelled this stream:
                                    // drop the connection and reconnect
                                    // with backoff below.
                                    break
                                }
                                if ((event == "put" || event == "patch") &&
                                    dataLines.isNotEmpty()
                                ) {
                                    receivedEvent = true
                                    val json = runCatching {
                                        JSONObject(dataLines.toString())
                                    }.getOrNull()
                                    if (json != null) {
                                        val path = json.optString("path", "")
                                        val data = json.opt("data")
                                        if (event == "put") applyPut(path, data)
                                        else applyPatch(path, data)
                                    }
                                }
                                event = null
                                dataLines.clear()
                            }
                            line.startsWith("event:") -> {
                                event = line.removePrefix("event:").trim()
                            }
                            line.startsWith("data:") -> {
                                if (dataLines.isNotEmpty()) dataLines.append('\n')
                                dataLines.append(line.removePrefix("data:").trim())
                            }
                            // ": ..." comments and keep-alive lines: ignore.
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseHttpException) {
                // 401/403 = the database rules do not allow public read
                // yet (or the node is private). Retrying every few
                // seconds cannot fix that — it only burns battery and
                // data while the app is open. Stop the stream; the
                // one-shot fetches (foreground check + 15-min backup)
                // keep refreshing the cache, and the stream restarts
                // on the next foreground return once the rules are fixed.
                if (e.code == 401 || e.code == 403) return@withContext
                // Any other HTTP error: fall through to the backoff below.
            } catch (_: Exception) {
                // Network drop: fall through to the backoff below.
            }
            if (authRevoked) return@withContext
            if (!isActive()) break
            if (receivedEvent) failures = 0
            delay(backoffs[minOf(failures, backoffs.lastIndex)])
            failures++
        }
    }

    /** Opens the SSE stream. readTimeout 0 = the socket stays open. */
    private fun openStream(urlString: String): HttpURLConnection {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 0
            instanceFollowRedirects = true
            setRequestProperty("Accept", "text/event-stream")
        }
        val code = connection.responseCode
        if (code !in 200..299) {
            connection.disconnect()
            throw FirebaseHttpException(code)
        }
        return connection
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
            if (code !in 200..299) throw FirebaseHttpException(code)
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
