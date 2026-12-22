package com.antigravity.note.library.sync

import android.accounts.Account
import android.content.Context
import android.util.Log
import com.antigravity.note.library.backup.gdrive.GoogleDriveAuthStorage
import com.google.android.gms.auth.GoogleAuthUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class FreeTierGuardException(message: String) : Exception(message)

class CloudSyncClient(
    private val context: Context,
    private val storage: CloudSyncStorage,
    private val gdriveAuthStorage: GoogleDriveAuthStorage,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun encodeKeyPath(objKey: String): String {
        return objKey.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
    }

    suspend fun getFreshIdToken(forceRefresh: Boolean = false): String = withContext(Dispatchers.IO) {
        val email = gdriveAuthStorage.getAccountEmail()
            ?: throw IllegalStateException("Connect your Google account first.")
        val webClientId = storage.webClientId
        if (webClientId.isBlank()) {
            throw IllegalStateException("Add your Google Web Client ID in Cloud Sync settings.")
        }

        if (forceRefresh) {
            storage.cachedIdToken?.let { old ->
                try { GoogleAuthUtil.clearToken(context, old) } catch (_: Exception) {}
                storage.cachedIdToken = null
            }
        }

        try {
            val token = GoogleAuthUtil.getToken(
                context,
                Account(email, "com.google"),
                "audience:server:client_id:$webClientId"
            )
            if (!token.isNullOrBlank()) {
                storage.cachedIdToken = token
                return@withContext token
            }
        } catch (e: Exception) {
            Log.d("CloudSync", "GoogleAuthUtil ID token fetch fallback: ${e.message}")
            if (e is CancellationException) throw e
        }

        storage.cachedIdToken?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Unable to mint Google ID token. Re-sign in to Google account.")
    }

    private suspend fun executeAuthed(buildReq: (token: String) -> Request): Response = withContext(Dispatchers.IO) {
        val tok = getFreshIdToken(forceRefresh = false)
        val first = httpClient.newCall(buildReq(tok)).execute()
        if (first.code != 401) return@withContext first
        first.close()
        val refreshed = getFreshIdToken(forceRefresh = true)
        httpClient.newCall(buildReq(refreshed)).execute()
    }

    private fun checkResponseGuard(response: Response, bodyText: String) {
        if (response.code == 429) {
            throw FreeTierGuardException("Cloud sync paused safely by $0.00 guard: $bodyText")
        }
    }

    suspend fun fetchQuota(): Result<SyncQuotaStatus> = withContext(Dispatchers.IO) {
        try {
            val base = storage.workerBaseUrl
            if (base.isBlank()) return@withContext Result.failure(IllegalStateException("Worker URL not set"))
            executeAuthed { token ->
                Request.Builder()
                    .url("$base/v1/quota")
                    .header("Authorization", "Bearer $token")
                    .header("X-InkFlow-Device-Id", storage.getDeviceId())
                    .get()
                    .build()
            }.use { resp ->
                val text = resp.body?.string().orEmpty()
                checkResponseGuard(resp, text)
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Quota HTTP ${resp.code}: $text"))
                }
                Result.success(json.decodeFromString(SyncQuotaStatus.serializer(), text))
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun fetchChanges(sinceRev: Long, limit: Int = 250): Result<SyncChangesResponse> = withContext(Dispatchers.IO) {
        try {
            val base = storage.workerBaseUrl
            executeAuthed { token ->
                Request.Builder()
                    .url("$base/v1/changes?sinceRev=$sinceRev&limit=$limit")
                    .header("Authorization", "Bearer $token")
                    .header("X-InkFlow-Device-Id", storage.getDeviceId())
                    .get()
                    .build()
            }.use { resp ->
                val text = resp.body?.string().orEmpty()
                checkResponseGuard(resp, text)
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Changes HTTP ${resp.code}: $text"))
                }
                Result.success(json.decodeFromString(SyncChangesResponse.serializer(), text))
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun putObject(
        objKey: String,
        bytes: ByteArray,
        contentType: String = "application/octet-stream"
    ): Result<SyncPutResponse> = withContext(Dispatchers.IO) {
        try {
            val base = storage.workerBaseUrl
            val encoded = encodeKeyPath(objKey)
            executeAuthed { token ->
                Request.Builder()
                    .url("$base/v1/objects/$encoded")
                    .header("Authorization", "Bearer $token")
                    .header("X-InkFlow-Device-Id", storage.getDeviceId())
                    .put(bytes.toRequestBody(contentType.toMediaType()))
                    .build()
            }.use { resp ->
                val text = resp.body?.string().orEmpty()
                checkResponseGuard(resp, text)
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("PUT $objKey HTTP ${resp.code}: $text"))
                }
                Result.success(json.decodeFromString(SyncPutResponse.serializer(), text))
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun getObject(objKey: String): Result<Pair<ByteArray, String?>> = withContext(Dispatchers.IO) {
        try {
            val base = storage.workerBaseUrl
            val encoded = encodeKeyPath(objKey)
            executeAuthed { token ->
                Request.Builder()
                    .url("$base/v1/objects/$encoded")
                    .header("Authorization", "Bearer $token")
                    .header("X-InkFlow-Device-Id", storage.getDeviceId())
                    .get()
                    .build()
            }.use { resp ->
                if (resp.code == 429) {
                    val err = resp.body?.string().orEmpty()
                    throw FreeTierGuardException("Cloud sync paused safely by $0.00 guard: $err")
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("GET $objKey HTTP ${resp.code}"))
                }
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                val sha = resp.header("X-InkFlow-Sha256")
                Result.success(bytes to sha)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun openWebSocket(
        onDeltaMessage: (objKey: String, rev: Long, deviceId: String?) -> Unit,
        onConnected: () -> Unit,
        onDisconnected: (reason: String) -> Unit
    ): Result<WebSocket> = withContext(Dispatchers.IO) {
        try {
            val base = storage.workerBaseUrl
            val ticket = executeAuthed { token ->
                Request.Builder()
                    .url("$base/v1/ws-ticket")
                    .header("Authorization", "Bearer $token")
                    .header("X-InkFlow-Device-Id", storage.getDeviceId())
                    .post(ByteArray(0).toRequestBody("application/json".toMediaType()))
                    .build()
            }.use { resp ->
                val text = resp.body?.string().orEmpty()
                checkResponseGuard(resp, text)
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("WS ticket HTTP ${resp.code}: $text"))
                }
                json.decodeFromString(SyncWsTicketResponse.serializer(), text).ticket
            }

            val wsUrl = base.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") +
                "/v1/ws?ticket=$ticket"
            val req = Request.Builder().url(wsUrl).build()
            val ws = httpClient.newWebSocket(req, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    onConnected()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    try {
                        val obj = org.json.JSONObject(text)
                        if (obj.optString("type") == "delta") {
                            val key = obj.optString("objKey")
                            val rev = obj.optLong("rev", 0L)
                            val dev = obj.optString("deviceId").takeIf { it.isNotBlank() }
                            if (key.isNotBlank() && dev != storage.getDeviceId()) {
                                onDeltaMessage(key, rev, dev)
                            }
                        }
                    } catch (_: Exception) {}
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    onDisconnected(reason.ifBlank { "closed($code)" })
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    onDisconnected(t.message ?: "connection failed")
                }
            })
            Result.success(ws)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }
}
