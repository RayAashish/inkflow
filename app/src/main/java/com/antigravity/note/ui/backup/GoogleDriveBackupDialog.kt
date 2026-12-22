package com.antigravity.note.ui.backup

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.antigravity.note.library.sync.CloudSyncEngine
import com.antigravity.note.library.sync.LiveSyncState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.antigravity.note.library.backup.gdrive.DriveFileItem
import com.antigravity.note.library.backup.gdrive.GoogleDriveAuthStorage
import com.antigravity.note.library.backup.gdrive.GoogleDriveBackupEngine
import com.antigravity.note.library.backup.gdrive.GoogleDriveClient
import com.antigravity.note.library.backup.gdrive.GoogleDriveRestoreEngine
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GoogleDriveBackupDialog(
    authStorage: GoogleDriveAuthStorage,
    backupEngine: GoogleDriveBackupEngine,
    restoreEngine: GoogleDriveRestoreEngine,
    driveClient: GoogleDriveClient,
    onRestoreCompleted: () -> Unit,
    onImportFileRequest: (() -> Unit)? = null,
    cloudSyncEngine: CloudSyncEngine? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isBackingUp by remember { mutableStateOf(false) }
    var isRestoring by remember { mutableStateOf(false) }
    var progressPercent by remember { mutableFloatStateOf(0f) }
    var progressMessage by remember { mutableStateOf("") }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var showTokenDialog by remember { mutableStateOf(false) }

    var useVisibleFolder by remember { mutableStateOf(authStorage.isUseVisibleFolder()) }
    var lastBackupTime by remember { mutableStateOf(authStorage.getLastBackupTime()) }
    var lastBackupSize by remember { mutableStateOf(authStorage.getLastBackupSize()) }
    var lastBackupHash by remember { mutableStateOf(authStorage.getLastBackupHash()) }
    var apiKey by remember { mutableStateOf(authStorage.getApiKey()) }
    var accountEmail by remember { mutableStateOf(authStorage.getAccountEmail() ?: "Not signed in") }
    var hasToken by remember { mutableStateOf(authStorage.getAccessToken() != null) }
    var isConnectingAccount by remember { mutableStateOf(false) }
    var authErrorBanner by remember { mutableStateOf<String?>(null) }
    var pendingAuthEmail by remember { mutableStateOf<String?>(null) }

    val signingSha1 = remember { getAppSigningSha1(context) }
    val importFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val tmp = java.io.File(context.cacheDir, "manual_restore_${System.currentTimeMillis()}.zip")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { out -> input.copyTo(out) }
                    }
                    val res = restoreEngine.restoreFromZipFile(tmp)
                    tmp.delete()
                    withContext(Dispatchers.Main) {
                        if (res.isSuccess) {
                            Toast.makeText(context, "Restored notes from archive!", Toast.LENGTH_SHORT).show()
                            onRestoreCompleted()
                        } else {
                            Toast.makeText(context, "Import failed: ${res.exceptionOrNull()?.message ?: "Invalid file"}", Toast.LENGTH_LONG).show()
                        }
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Import failed: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    // Cloud query state
    var remoteBackupItem by remember { mutableStateOf<DriveFileItem?>(null) }
    var isCheckingRemote by remember { mutableStateOf(false) }

    val dateFormat = remember { SimpleDateFormat("MMM dd, yyyy  hh:mm a", Locale.getDefault()) }

    val checkRemoteBackup = {
        if (hasToken && !isBackingUp && !isRestoring) {
            isCheckingRemote = true
            scope.launch {
                val res = driveClient.queryLatestBackup(useVisibleFolder)
                isCheckingRemote = false
                if (res.isSuccess) {
                    remoteBackupItem = res.getOrNull()
                }
            }
        }
    }

    lateinit var fetchTokenForAccount: (Account, String) -> Unit

    // 1. Recoverable Consent Launcher (Launches native Google Drive OAuth permission prompt!)
    val recoverableAuthLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val email = pendingAuthEmail ?: accountEmail.takeIf { it.contains("@") }
        if (res.resultCode == Activity.RESULT_OK && !email.isNullOrBlank()) {
            authErrorBanner = null
            fetchTokenForAccount(Account(email, "com.google"), email)
        } else {
            isConnectingAccount = false
            authErrorBanner = "Google Drive permission was not granted (result=${res.resultCode}). Tap Sign In or use OAuth Token key."
        }
    }

    fetchTokenForAccount = { acctObj: Account, displayEmail: String ->
        isConnectingAccount = true
        pendingAuthEmail = displayEmail
        scope.launch(Dispatchers.IO) {
            try {
                val token = GoogleAuthUtil.getToken(
                    context,
                    acctObj,
                    "oauth2:${com.antigravity.note.library.backup.gdrive.GoogleDriveConfig.SCOPE_FILE}"
                )
                    if (!token.isNullOrBlank()) {
                    authStorage.saveAccountEmail(displayEmail)
                    authStorage.saveAccessToken(token)
                    authStorage.setUseVisibleFolder(true)
                    // Also pre-mint a Google ID token for Cloudflare Live Sync when Web Client ID is set
                    cloudSyncEngine?.let { syncEngine ->
                        val webId = syncEngine.storage.webClientId
                        if (webId.isNotBlank()) {
                            runCatching {
                                val idTok = GoogleAuthUtil.getToken(
                                    context,
                                    acctObj,
                                    "audience:server:client_id:$webId"
                                )
                                if (!idTok.isNullOrBlank()) {
                                    syncEngine.storage.cachedIdToken = idTok
                                }
                            }
                        }
                    }
                    withContext(Dispatchers.Main) {
                        accountEmail = displayEmail
                        useVisibleFolder = true
                        hasToken = true
                        isConnectingAccount = false
                        authErrorBanner = null
                        checkRemoteBackup()
                        cloudSyncEngine?.startLiveConnection()
                        Toast.makeText(context, "Google connected (Drive + Live Sync): $displayEmail", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        isConnectingAccount = false
                        authErrorBanner = "Google Play Services returned an empty Drive token for $displayEmail."
                    }
                }
            } catch (recoverable: UserRecoverableAuthException) {
                val consentIntent = recoverable.intent
                withContext(Dispatchers.Main) {
                    if (consentIntent != null) {
                        recoverableAuthLauncher.launch(consentIntent)
                    } else {
                        isConnectingAccount = false
                        authErrorBanner = "Google requested Drive permission, but no consent dialog was returned."
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isConnectingAccount = false
                    authErrorBanner = "Google Token Error (${e.javaClass.simpleName}): ${e.message ?: "Verify Google Play Services & OAuth SHA-1"}"
                }
            }
        }
    }

    // 2. Direct Android System Account Chooser (Fallback when Play Services GoogleSignIn hits error 10 / 12500)
    val accountPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val chosenName = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            val chosenType = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE) ?: "com.google"
            if (!chosenName.isNullOrBlank()) {
                fetchTokenForAccount(Account(chosenName, chosenType), chosenName)
            } else {
                isConnectingAccount = false
                authErrorBanner = "No Google account was selected from Android Accounts."
            }
        } else {
            isConnectingAccount = false
        }
    }

    val launchSystemAccountPicker: () -> Unit = {
        authErrorBanner = null
        try {
            val pickerIntent = AccountManager.newChooseAccountIntent(
                null,
                null,
                arrayOf("com.google"),
                null,
                null,
                null,
                null
            )
            accountPickerLauncher.launch(pickerIntent)
        } catch (e: Exception) {
            isConnectingAccount = false
            authErrorBanner = "System account picker unavailable: ${e.message}"
        }
    }

    // 3. GoogleSignIn Launcher (parses ApiException even when resultCode != RESULT_OK!)
    val signInLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            account?.idToken?.takeIf { it.isNotBlank() }?.let { idTok ->
                cloudSyncEngine?.storage?.cachedIdToken = idTok
            }
            val email = account?.email
            val acctObj = account?.account ?: email?.let { Account(it, "com.google") }
            if (acctObj != null && !email.isNullOrBlank()) {
                fetchTokenForAccount(acctObj, email)
            } else {
                launchSystemAccountPicker()
            }
        } catch (e: ApiException) {
            isConnectingAccount = false
            val code = e.statusCode
            when (code) {
                GoogleSignInStatusCodes.SIGN_IN_CANCELLED -> {
                    authErrorBanner = null
                    Toast.makeText(context, "Sign in cancelled", Toast.LENGTH_SHORT).show()
                }
                CommonStatusCodes.DEVELOPER_ERROR, GoogleSignInStatusCodes.SIGN_IN_FAILED -> {
                    authErrorBanner = "GoogleSignIn code $code (${GoogleSignInStatusCodes.getStatusCodeString(code)}): Trying Android Account Picker — if still rejected by GCP OAuth, register SHA-1 below or paste an OAuth token."
                    launchSystemAccountPicker()
                }
                else -> {
                    authErrorBanner = "Google Sign-In failed ($code: ${CommonStatusCodes.getStatusCodeString(code)}). You can try 'System Account' or tap the Key button."
                }
            }
        } catch (e: Exception) {
            isConnectingAccount = false
            authErrorBanner = "Sign-In failed: ${e.message}"
        }
    }

    val launchGoogleSignIn: () -> Unit = {
        authErrorBanner = null
        val playStatus = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        if (playStatus != ConnectionResult.SUCCESS) {
            authErrorBanner = "Google Play Services unavailable (code $playStatus). Use Manual Token (Key icon) or Local Backup."
        } else {
            isConnectingAccount = true
            try {
                val gsoBuilder = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                    .requestEmail()
                    .requestScopes(Scope(com.antigravity.note.library.backup.gdrive.GoogleDriveConfig.SCOPE_FILE))
                cloudSyncEngine?.storage?.webClientId?.takeIf { it.endsWith(".apps.googleusercontent.com") }?.let { webId ->
                    gsoBuilder.requestIdToken(webId)
                }
                val gso = gsoBuilder.build()
                val client = GoogleSignIn.getClient(context, gso)
                // Sign out stale cached GoogleSignIn session first so account chooser always opens cleanly
                client.signOut().addOnCompleteListener {
                    signInLauncher.launch(client.signInIntent)
                }
            } catch (e: Exception) {
                launchSystemAccountPicker()
            }
        }
    }

    Dialog(onDismissRequest = { if (!isBackingUp && !isRestoring) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE8F5E9)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cloud,
                                contentDescription = "Google Drive",
                                tint = Color(0xFF2E7D32),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = "Cloud Sync & Backup Hub",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Live multi-device sync + Google Drive extra backup",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, enabled = !isBackingUp && !isRestoring) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Live Multi-Device Sync Card (Cloudflare Workers + D1 + R2 with $0.00 Free-Tier Guard)
                if (cloudSyncEngine != null) {
                    val syncStatus by cloudSyncEngine.status.collectAsState()
                    var workerUrlInput by remember { mutableStateOf(cloudSyncEngine.storage.workerBaseUrl) }
                    var webClientIdInput by remember { mutableStateOf(cloudSyncEngine.storage.webClientId) }
                    var liveSyncToggle by remember { mutableStateOf(cloudSyncEngine.storage.isLiveSyncEnabled) }
                    var showSyncConfig by remember { mutableStateOf(!cloudSyncEngine.storage.isConfigured()) }

                    val badgeColor = when (syncStatus.state) {
                        LiveSyncState.LIVE -> Color(0xFF10B981)
                        LiveSyncState.SYNCING, LiveSyncState.CONNECTING -> Color(0xFF2563EB)
                        LiveSyncState.GUARD_PAUSED -> Color(0xFFD97706)
                        LiveSyncState.ERROR -> Color(0xFFDC2626)
                        else -> Color(0xFF64748B)
                    }

                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFF2563EB).copy(alpha = 0.08f)
                        ),
                        border = BorderStroke(1.dp, Color(0xFF2563EB).copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Live Multi-Device Sync (Cloudflare R2)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = syncStatus.message,
                                        fontSize = 11.sp,
                                        color = badgeColor,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = badgeColor.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = when (syncStatus.state) {
                                            LiveSyncState.LIVE -> "LIVE"
                                            LiveSyncState.SYNCING -> "SYNCING"
                                            LiveSyncState.CONNECTING -> "CONNECTING"
                                            LiveSyncState.GUARD_PAUSED -> "$0 GUARD"
                                            LiveSyncState.ERROR -> "ERROR"
                                            LiveSyncState.DISCONNECTED -> "IDLE"
                                            LiveSyncState.NOT_CONFIGURED -> "SETUP"
                                        },
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            syncStatus.quota?.let { q ->
                                val storageMb = q.storedBytes / (1024f * 1024f)
                                val maxStorageGb = q.maxStorageBytes / (1000f * 1000f * 1000f)
                                Text(
                                    text = "$0.00 Guard · Storage: ${"%.1f".format(storageMb)} MB / ${"%.1f".format(maxStorageGb)} GB · Writes: ${q.classAOps}/${q.maxClassAOps} · Reads: ${q.classBOps}/${q.maxClassBOps}",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LinearProgressIndicator(
                                    progress = { (q.storedBytes.toFloat() / q.maxStorageBytes.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = if (q.guardTriggered) Color(0xFFD97706) else Color(0xFF10B981)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Auto Live Sync", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    Switch(
                                        checked = liveSyncToggle,
                                        onCheckedChange = { enabled ->
                                            liveSyncToggle = enabled
                                            cloudSyncEngine.storage.isLiveSyncEnabled = enabled
                                            if (enabled) cloudSyncEngine.startLiveConnection() else cloudSyncEngine.stopLiveConnection()
                                        }
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(onClick = { showSyncConfig = !showSyncConfig }) {
                                        Text(if (showSyncConfig) "Hide Keys" else "Configure", fontSize = 11.sp)
                                    }
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val res = cloudSyncEngine.syncNow("manual-ui")
                                                if (res.isFailure) {
                                                    Toast.makeText(
                                                        context,
                                                        res.exceptionOrNull()?.message ?: "Sync failed",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                } else {
                                                    Toast.makeText(context, "Live sync complete!", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
                                        enabled = cloudSyncEngine.storage.isConfigured() && syncStatus.state != LiveSyncState.SYNCING,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Sync Now", fontSize = 11.sp)
                                    }
                                }
                            }

                            if (showSyncConfig) {
                                OutlinedTextField(
                                    value = workerUrlInput,
                                    onValueChange = { workerUrlInput = it },
                                    label = { Text("Cloudflare Worker URL", fontSize = 11.sp) },
                                    placeholder = { Text("https://inkflow-sync.<subdomain>.workers.dev", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = webClientIdInput,
                                    onValueChange = { webClientIdInput = it },
                                    label = { Text("Google Web OAuth Client ID", fontSize = 11.sp) },
                                    placeholder = { Text("...apps.googleusercontent.com", fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        cloudSyncEngine.storage.workerBaseUrl = workerUrlInput
                                        cloudSyncEngine.storage.webClientId = webClientIdInput
                                        cloudSyncEngine.startLiveConnection()
                                        Toast.makeText(context, "Saved Live Sync endpoint!", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Save & Connect Live Sync", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Account Info Card (Extra Independent Backup: Google Drive)
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Google Account",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = accountEmail,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (hasToken) "Status: Connected" else "Status: Not signed in",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (hasToken) Color(0xFF2E7D32) else Color(0xFFBA1A1A),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = launchGoogleSignIn,
                                    enabled = !isConnectingAccount,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    if (isConnectingAccount) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                                    } else {
                                        Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (hasToken) "Switch" else "Sign In", style = MaterialTheme.typography.labelSmall)
                                    }
                                }

                                OutlinedButton(
                                    onClick = { showTokenDialog = true },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(14.dp))
                                }
                            }
                        }

                        if (authErrorBanner != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFBA1A1A).copy(alpha = 0.09f),
                                border = BorderStroke(1.dp, Color(0xFFBA1A1A).copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = authErrorBanner!!,
                                        fontSize = 11.sp,
                                        color = Color(0xFFBA1A1A),
                                        fontWeight = FontWeight.Medium
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(
                                            onClick = launchSystemAccountPicker,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.height(30.dp)
                                        ) {
                                            Text("System Account", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        if (!signingSha1.isNullOrBlank()) {
                                            OutlinedButton(
                                                onClick = {
                                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                    cb?.setPrimaryClip(ClipData.newPlainText("App SHA-1", signingSha1))
                                                    Toast.makeText(context, "Copied SHA-1: $signingSha1", Toast.LENGTH_LONG).show()
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier.height(30.dp)
                                            ) {
                                                Text("Copy SHA-1", fontSize = 11.sp)
                                            }
                                        }
                                    }
                                    if (!signingSha1.isNullOrBlank()) {
                                        Text(
                                            text = "SHA-1: $signingSha1",
                                            fontSize = 9.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Cloud Backup Status Card (Prominent Cloud Fetching Section)
                if (hasToken) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (remoteBackupItem != null) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (remoteBackupItem != null) Icons.Default.CloudDone else Icons.Default.Cloud,
                                        contentDescription = null,
                                        tint = if (remoteBackupItem != null) Color(0xFF2E7D32) else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = if (remoteBackupItem != null) "Cloud Backup in Google Drive" else "Cloud Backup Search",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (remoteBackupItem != null) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (isCheckingRemote) {
                                                "Searching Drive for inkflow_vault_backup.zip..."
                                            } else if (remoteBackupItem != null) {
                                                "${remoteBackupItem?.name} (${(remoteBackupItem?.size ?: 0L) / 1024} KB)"
                                            } else {
                                                "No backup archive found in this Drive account yet"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = checkRemoteBackup,
                                    enabled = !isCheckingRemote && !isBackingUp && !isRestoring,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    if (isCheckingRemote) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Default.Refresh, contentDescription = "Check Drive", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }

                            if (remoteBackupItem != null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = { showRestoreConfirm = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1976D2)),
                                    enabled = !isBackingUp && !isRestoring,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(40.dp)
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("📥 Fetch & Restore Notes from Drive", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }

                // WhatsApp-Style Local Snapshot Stats Card
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(
                                    text = "Device Last Backup",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (lastBackupTime > 0) dateFormat.format(Date(lastBackupTime)) else "Never",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Size",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (lastBackupSize > 0) "${lastBackupSize / 1024} KB" else "--",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        if (!lastBackupHash.isNullOrEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Security,
                                    contentDescription = null,
                                    tint = Color(0xFF2E7D32),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "SHA-256: ${lastBackupHash?.take(16)}...",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Storage target folder switch
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (useVisibleFolder) "Dedicated Visible Folder" else "AppDataFolder (Hidden)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (useVisibleFolder) {
                                    "Backup file visible in Google Drive root ('drive.file')"
                                } else {
                                    "Sandboxed private folder ('drive.appdata')"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = useVisibleFolder,
                            onCheckedChange = {
                                useVisibleFolder = it
                                authStorage.setUseVisibleFolder(it)
                                checkRemoteBackup()
                            }
                        )
                    }
                }

                // Progress indicator during operation
                if (isBackingUp || isRestoring) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = progressMessage,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { progressPercent },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Action Buttons: Restore & Back Up Now
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showRestoreConfirm = true },
                        enabled = !isBackingUp && !isRestoring && hasToken,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restore")
                    }

                    Button(
                        onClick = {
                            if (!hasToken) {
                                showTokenDialog = true
                                return@Button
                            }
                            isBackingUp = true
                            progressPercent = 0.05f
                            progressMessage = "Preparing backup snapshot..."
                            scope.launch {
                                val result = backupEngine.uploadBackup(forceFullSnapshot = true) { p, msg ->
                                    progressPercent = p
                                    progressMessage = msg
                                }
                                isBackingUp = false
                                if (result.isSuccess) {
                                    val data = result.getOrThrow()
                                    lastBackupTime = authStorage.getLastBackupTime()
                                    lastBackupSize = authStorage.getLastBackupSize()
                                    lastBackupHash = authStorage.getLastBackupHash()
                                    checkRemoteBackup()
                                    Toast.makeText(context, "Backup uploaded (${data.bytesUploaded / 1024} KB)!", Toast.LENGTH_LONG).show()
                                } else {
                                    val err = result.exceptionOrNull()?.message ?: "Unknown error"
                                    Toast.makeText(context, "Backup failed: $err", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        enabled = !isBackingUp && !isRestoring,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        if (isBackingUp) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Back Up Now")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Direct File Import Button
                OutlinedButton(
                    onClick = {
                        if (onImportFileRequest != null) {
                            onImportFileRequest()
                        } else {
                            importFilePicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                        }
                    },
                    enabled = !isBackingUp && !isRestoring,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("📂 Import Notes from File (.zip)", fontSize = 13.sp)
                }
            }
        }
    }

    // Confirmation dialog before Restore
    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            title = { Text("Restore notes from Google Drive?") },
            text = {
                Text(
                    "This will restore all notes and media from the Google Drive backup archive and rebuild the note library on this device. Local files will be updated to match the cloud snapshot."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreConfirm = false
                        isRestoring = true
                        progressPercent = 0.05f
                        progressMessage = "Connecting to Google Drive..."
                        scope.launch {
                            val result = restoreEngine.restoreBackup { p, msg ->
                                progressPercent = p
                                progressMessage = msg
                            }
                            isRestoring = false
                            if (result.isSuccess) {
                                val data = result.getOrThrow()
                                Toast.makeText(
                                    context,
                                    "Successfully restored ${data.restoredNotebooks} notebooks (${data.restoredPages} pages)!",
                                    Toast.LENGTH_LONG
                                ).show()
                                onRestoreCompleted()
                                onDismiss()
                            } else {
                                val err = result.exceptionOrNull()?.message ?: "Unknown error"
                                Toast.makeText(context, "Restore failed: $err", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                ) {
                    Text("Proceed with Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Token configuration dialog
    if (showTokenDialog) {
        var tokenInput by remember { mutableStateOf(authStorage.getAccessToken().orEmpty()) }
        var emailInput by remember { mutableStateOf(authStorage.getAccountEmail() ?: "2002raysi@gmail.com") }
        var apiKeyInput by remember { mutableStateOf(authStorage.getApiKey()) }

        AlertDialog(
            onDismissRequest = { showTokenDialog = false },
            title = { Text("Google Drive Credentials") },
            text = {
                Column {
                    Text(
                        "Google Drive API v3 requires an OAuth2 User Access Token to upload or restore private user files. Your Google API key is configured for project quotas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = emailInput,
                        onValueChange = { emailInput = it },
                        label = { Text("Account Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("Google Drive API Key") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Need a token? (Takes 30s):",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://developers.google.com/oauthplayground"))
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Visit developers.google.com/oauthplayground", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Text("Generate Online ↗", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                    }

                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = { Text("OAuth Bearer Token") },
                        placeholder = { Text("ya29.a0...") },
                        trailingIcon = {
                            TextButton(
                                onClick = {
                                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                    val clip = clipboard?.primaryClip?.getItemAt(0)?.text?.toString()
                                    if (!clip.isNullOrBlank()) {
                                        tokenInput = clip.trim()
                                        Toast.makeText(context, "Pasted token from clipboard", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            ) {
                                Text("Paste", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        },
                        supportingText = {
                            Text("Step: In Playground -> select Drive API v3 -> Authorize -> Exchange code -> Copy Access Token (ya29...)", fontSize = 10.sp)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        authStorage.saveAccessToken(tokenInput.trim().ifEmpty { null })
                        authStorage.saveAccountEmail(emailInput.trim().ifEmpty { null })
                        authStorage.saveApiKey(apiKeyInput.trim().ifEmpty { null })
                        apiKey = apiKeyInput.trim()
                        accountEmail = emailInput.trim().ifEmpty { "Connected Account" }
                        hasToken = authStorage.getAccessToken() != null
                        showTokenDialog = false
                        checkRemoteBackup()
                        Toast.makeText(context, "Google Drive credentials saved", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Save")
                }
            },
                dismissButton = {
                    if (hasToken) {
                        TextButton(
                            onClick = {
                                authStorage.clearAuth()
                                runCatching {
                                    val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
                                    GoogleSignIn.getClient(context, gso).signOut()
                                }
                                hasToken = false
                                remoteBackupItem = null
                                accountEmail = "Not signed in"
                                showTokenDialog = false
                                Toast.makeText(context, "Signed out of Google Drive", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Text("Sign Out", color = Color(0xFFBA1A1A))
                        }
                    } else {
                        TextButton(onClick = { showTokenDialog = false }) {
                            Text("Cancel")
                        }
                    }
                }
            )
    }
}

private fun getAppSigningSha1(context: Context): String? {
    return try {
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }
        val sig = pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull() ?: return null
        val digest = MessageDigest.getInstance("SHA-1").digest(sig.toByteArray())
        digest.joinToString(":") { b -> "%02X".format(b) }
    } catch (_: Throwable) {
        null
    }
}
