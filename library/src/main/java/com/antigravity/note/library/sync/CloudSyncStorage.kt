package com.antigravity.note.library.sync

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.UUID

/**
 * Stores non-secret Cloudflare Worker URL, Google Web Client ID, device ID, sync revision cursor,
 * local SHA-256 object hash cache (for zero-op dedupe), and encrypted short-lived Google ID token.
 * NOTE: Zero R2 keys or Cloudflare API tokens ever live in the Android app.
 */
class CloudSyncStorage(private val context: Context) {

    private val prefs: SharedPreferences by lazy {
        try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "inkflow_cloud_sync_prefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            context.getSharedPreferences("inkflow_cloud_sync_prefs", Context.MODE_PRIVATE)
        }
    }

    private val hashPrefs: SharedPreferences by lazy {
        context.getSharedPreferences("inkflow_cloud_sync_hashes", Context.MODE_PRIVATE)
    }

    fun getDeviceId(): String {
        val existing = prefs.getString("device_id", null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString().take(12)
        prefs.edit().putString("device_id", created).apply()
        return created
    }

    companion object {
        // Public Cloudflare Worker endpoint & OAuth Web Client ID (zero secrets!)
        const val DEFAULT_WORKER_BASE_URL = "https://inkflow-sync.inkflow-sync-worker.workers.dev"
        const val DEFAULT_WEB_CLIENT_ID = "662174002466-1v983cms7h167bnp03smaio7o4mcjj80.apps.googleusercontent.com"
    }

    var workerBaseUrl: String
        get() = prefs.getString("worker_base_url", DEFAULT_WORKER_BASE_URL)?.trim()?.trimEnd('/').orEmpty().ifBlank { DEFAULT_WORKER_BASE_URL }
        set(value) = prefs.edit().putString("worker_base_url", value.trim().trimEnd('/')).apply()

    var webClientId: String
        get() = prefs.getString("web_client_id", DEFAULT_WEB_CLIENT_ID)?.trim().orEmpty().ifBlank { DEFAULT_WEB_CLIENT_ID }
        set(value) = prefs.edit().putString("web_client_id", value.trim()).apply()

    var isLiveSyncEnabled: Boolean
        get() = prefs.getBoolean("live_sync_enabled", true)
        set(value) = prefs.edit().putBoolean("live_sync_enabled", value).apply()

    var lastSyncedRev: Long
        get() = prefs.getLong("last_synced_rev", 0L)
        set(value) = prefs.edit().putLong("last_synced_rev", value).apply()

    var lastSyncedAtMs: Long
        get() = prefs.getLong("last_synced_at_ms", 0L)
        set(value) = prefs.edit().putLong("last_synced_at_ms", value).apply()

    var cachedIdToken: String?
        get() = prefs.getString("cached_id_token", null)
        set(value) = prefs.edit().putString("cached_id_token", value).apply()

    fun getCachedObjectHash(objKey: String): String? = hashPrefs.getString(objKey, null)

    fun saveCachedObjectHash(objKey: String, sha256: String) {
        hashPrefs.edit().putString(objKey, sha256).apply()
    }

    fun clearCachedObjectHash(objKey: String) {
        hashPrefs.edit().remove(objKey).apply()
    }

    fun isConfigured(): Boolean = workerBaseUrl.startsWith("https://") && webClientId.endsWith(".apps.googleusercontent.com")

    fun resetCursor() {
        prefs.edit().putLong("last_synced_rev", 0L).apply()
        hashPrefs.edit().clear().apply()
    }
}
