package com.smartbattery.admin

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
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

/** Firebase HTTP error, carrying the status code. */
class FirebaseHttpException(val code: Int) : IOException("Firebase HTTP $code")

/** Why a Firebase read/write failed — so the UI can say it in Bengali. */
enum class AdminFailure {
    /** HTTP 401/403: the Database secret is wrong or expired. */
    WRONG_SECRET,
    /** No network / DNS / connection failure. */
    OFFLINE,
    /** Any other HTTP status, or a broken response. */
    HTTP_ERROR
}

/** Result of one Firebase read/write: a value, or a classified failure. */
sealed interface AdminResult<out T> {
    data class Ok<T>(val value: T) : AdminResult<T>
    data class Failed(val failure: AdminFailure, val httpCode: Int? = null) : AdminResult<Nothing>
}

/** Maps a thrown error to an [AdminResult.Failed] with the right reason. */
private fun mapError(e: Throwable): AdminResult.Failed = when (e) {
    is FirebaseHttpException -> when (e.code) {
        401, 403 -> AdminResult.Failed(AdminFailure.WRONG_SECRET, e.code)
        else -> AdminResult.Failed(AdminFailure.HTTP_ERROR, e.code)
    }
    is IOException -> AdminResult.Failed(AdminFailure.OFFLINE)
    else -> AdminResult.Failed(AdminFailure.HTTP_ERROR)
}

/**
 * Firebase control for the Admin app, plain REST (no Firebase SDK).
 *
 * Reads and writes use the Database secret (`?auth=<secret>`), which
 * authenticates as admin and bypasses the database rules — that is
 * exactly why the rules can keep `.write: false` for everyone else.
 * A wrong secret therefore fails with HTTP 401, and an offline phone
 * fails with an IOException: the two are now told apart (see
 * [AdminFailure]) instead of both collapsing into "পড়া যায়নি".
 *
 * The secret is NEVER hardcoded and NEVER stored anywhere except the
 * admin phone's own DataStore (see [AdminStore]). It is typed in once
 * by the owner, in the Admin app.
 */
object AdminFirebase {

    const val DATABASE_URL = "https://menarultech-default-rtdb.firebaseio.com"

    /** Current status. Ok(default ON) when the node was never set yet. */
    suspend fun fetchStatus(secret: String): AdminResult<AdminRemoteStatus> =
        withContext(Dispatchers.IO) {
            runCatching {
                val text = httpGet(statusUrl(secret))
                if (text.isBlank() || text.trim() == "null") {
                    AdminRemoteStatus(enabled = true, message = "")
                } else {
                    parseStatus(JSONObject(text))
                }
            }.fold(
                onSuccess = { AdminResult.Ok(it) },
                onFailure = { mapError(it) }
            )
        }

    private fun parseStatus(json: JSONObject): AdminRemoteStatus =
        AdminRemoteStatus(
            enabled = json.optBoolean("enabled", true),
            message = json.optString("message", "")
        )

    private fun parseUpdate(json: JSONObject): AdminUpdateInfo =
        AdminUpdateInfo(
            versionCode = json.optLong("versionCode", 0),
            versionName = json.optString("versionName", ""),
            apkUrl = json.optString("apkUrl", ""),
            notes = json.optString("notes", "")
        )

    /**
     * Live stream of the whole smartbattery tree over Firebase's REST
     * streaming (Server-Sent Events) — no SDK, no new dependency.
     *
     * Authenticated with the stored Database secret (`?auth=`), so it
     * works even before the public-read rules are published. Firebase
     * sends one `event: put` with the full tree right after
     * connecting, then a `put`/`patch` for every change, so values
     * changed elsewhere arrive at once while the Admin screen is open.
     *
     * Runs until [isActive] is false or the caller's job is cancelled
     * (the socket is disconnected on cancel, so the blocking read
     * ends at once). On a network drop it reconnects with backoff —
     * 2 s, 5 s, 10 s, then 30 s at most — but only while [isActive]
     * is still true. Callbacks run on the IO thread; StateFlow
     * assignment is safe there.
     *
     * On HTTP 401/403 (wrong secret) it does NOT reconnect in a loop:
     * retrying a wrong secret every few seconds only burns battery
     * and data. It calls [onAuthError] once and stops — the user
     * fixes the secret and the stream restarts from the new save.
     */
    suspend fun streamControl(
        secret: String,
        onStatus: (AdminRemoteStatus) -> Unit,
        onUpdate: (AdminUpdateInfo) -> Unit,
        isActive: () -> Boolean,
        onAuthError: () -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        var lastStatus: AdminRemoteStatus? = null
        var lastUpdate: AdminUpdateInfo? = null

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
                    val base = lastStatus ?: AdminRemoteStatus(enabled = true, message = "")
                    lastStatus = when (path.removePrefix("/status/")) {
                        "enabled" -> base.copy(enabled = data as? Boolean ?: return)
                        "message" -> base.copy(message = data as? String ?: return)
                        else -> return
                    }
                    lastStatus?.let(onStatus)
                }
                path.startsWith("/update/") -> {
                    val base = lastUpdate ?: return
                    lastUpdate = when (path.removePrefix("/update/")) {
                        "versionCode" -> base.copy(versionCode = (data as? Number)?.toLong() ?: return)
                        "versionName" -> base.copy(versionName = data as? String ?: return)
                        "apkUrl" -> base.copy(apkUrl = data as? String ?: return)
                        "notes" -> base.copy(notes = data as? String ?: return)
                        else -> return
                    }
                    lastUpdate?.let(onUpdate)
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
        while (isActive()) {
            var receivedEvent = false
            try {
                val connection = openStream("$DATABASE_URL/smartbattery.json?auth=${encode(secret)}")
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
                // Wrong secret: never fixed by retrying. Tell the
                // caller once and stop the stream.
                if (e.code == 401 || e.code == 403) {
                    runCatching { onAuthError() }
                    return@withContext
                }
                // Any other HTTP error: fall through to the backoff below.
            } catch (_: Exception) {
                // Network drop: fall through to the backoff below.
            }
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

    /** Writes the status switch + message to Firebase. */
    suspend fun saveStatus(secret: String, status: AdminRemoteStatus): AdminResult<Unit> =
        withContext(Dispatchers.IO) {
            val body = JSONObject().apply {
                put("enabled", status.enabled)
                put("message", status.message)
            }.toString()
            runCatching { httpPut(statusUrl(secret), body) }.fold(
                onSuccess = { AdminResult.Ok(Unit) },
                onFailure = { mapError(it) }
            )
        }

    /** Current update info, or Ok(null) when the node was never set. */
    suspend fun fetchUpdate(secret: String): AdminResult<AdminUpdateInfo?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val text = httpGet(updateUrl(secret))
                if (text.isBlank() || text.trim() == "null") return@runCatching null
                parseUpdate(JSONObject(text))
                    .takeIf { it.versionCode > 0 && it.apkUrl.isNotBlank() }
            }.fold(
                onSuccess = { AdminResult.Ok(it) },
                onFailure = { mapError(it) }
            )
        }

    /** Writes the update info to Firebase. */
    suspend fun saveUpdate(secret: String, info: AdminUpdateInfo): AdminResult<Unit> =
        withContext(Dispatchers.IO) {
            val body = JSONObject().apply {
                put("versionCode", info.versionCode)
                put("versionName", info.versionName)
                put("apkUrl", info.apkUrl)
                put("notes", info.notes)
            }.toString()
            runCatching { httpPut(updateUrl(secret), body) }.fold(
                onSuccess = { AdminResult.Ok(Unit) },
                onFailure = { mapError(it) }
            )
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
            if (code !in 200..299) throw FirebaseHttpException(code)
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    /** PUTs a JSON body. Throws on failure (see [mapError]). */
    private fun httpPut(urlString: String, body: String) {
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
            val code = connection.responseCode
            if (code !in 200..299) throw FirebaseHttpException(code)
        } finally {
            connection.disconnect()
        }
    }
}
