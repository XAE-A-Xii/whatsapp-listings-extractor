package com.privacy.whatsappdecryptor.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.privacy.whatsappdecryptor.core.auto.AutoRunSettings
import com.privacy.whatsappdecryptor.core.keystore.KeyStorageManager
import com.privacy.whatsappdecryptor.core.service.StoragePreflight
import com.privacy.whatsappdecryptor.ui.theme.Spacing
import com.privacy.whatsappdecryptor.ui.theme.WhatsAppDecryptorTheme
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    decryptedFile: File?,
    privacyModeEnabled: Boolean,
    onTogglePrivacyMode: (Boolean) -> Unit,
    onPurgeDecryptedData: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showPurgeDialog by remember { mutableStateOf(false) }
    var hasRememberedKey by remember { mutableStateOf(false) }
    var autoRunEnabled by remember { mutableStateOf(false) }
    var backupTreeUri by remember { mutableStateOf<Uri?>(null) }
    var outputTreeUri by remember { mutableStateOf<Uri?>(null) }

    fun syncAutoRunSchedule(
        enabled: Boolean,
        hasKey: Boolean,
        backupUri: Uri?,
        outputUri: Uri?
    ) {
        if (!enabled || !hasKey) {
            AutoRunSettings.cancel(context)
        } else if (backupUri != null && outputUri != null) {
            AutoRunSettings.schedule(context)
        }
    }

    LaunchedEffect(Unit) {
        val remembered = KeyStorageManager.hasRememberedKey(context)
        hasRememberedKey = remembered
        backupTreeUri = AutoRunSettings.backupTreeUri(context)
        outputTreeUri = AutoRunSettings.outputTreeUri(context)
        val savedEnabled = AutoRunSettings.isEnabled(context)
        if (savedEnabled && !remembered) {
            AutoRunSettings.setEnabled(context, false)
            AutoRunSettings.cancel(context)
            autoRunEnabled = false
        } else {
            autoRunEnabled = savedEnabled
        }
    }

    val backupFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            AutoRunSettings.setBackupTreeUri(context, uri)
            backupTreeUri = uri
            syncAutoRunSchedule(
                enabled = autoRunEnabled,
                hasKey = hasRememberedKey,
                backupUri = uri,
                outputUri = outputTreeUri
            )
        }
    }

    val outputFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            AutoRunSettings.setOutputTreeUri(context, uri)
            outputTreeUri = uri
            syncAutoRunSchedule(
                enabled = autoRunEnabled,
                hasKey = hasRememberedKey,
                backupUri = backupTreeUri,
                outputUri = uri
            )
        }
    }

    val backupFolderName = remember(backupTreeUri) { resolveTreeFolderName(context, backupTreeUri) }
    val outputFolderName = remember(outputTreeUri) { resolveTreeFolderName(context, outputTreeUri) }

    if (showPurgeDialog) {
        AlertDialog(
            onDismissRequest = { showPurgeDialog = false },
            icon = {
                Icon(
                    Icons.Default.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(Spacing.xl)
                )
            },
            title = {
                Text(
                    "Purge Decrypted Data?",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    "This will immediately delete the decrypted SQLite database from app-private storage and return to setup. " +
                            "Your original .crypt15 backup file will remain completely untouched."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPurgeDialog = false
                        onPurgeDecryptedData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(Spacing.sm),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Purge Now", color = MaterialTheme.colorScheme.onError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showPurgeDialog = false },
                    shape = RoundedCornerShape(Spacing.sm),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Settings & Privacy",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(Spacing.md)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg)
        ) {
            // Section 1: Security & Privacy
            Text(
                text = "Privacy & Hardening",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                shape = RoundedCornerShape(Spacing.md),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Privacy Screen (FLAG_SECURE)", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Blocks screenshots and masks app preview in Android recent apps switcher.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(Spacing.xs))
                        Switch(
                            checked = privacyModeEnabled,
                            onCheckedChange = onTogglePrivacyMode
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Network Activity", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Zero network permissions. This app has no internet capability.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(Spacing.xs))
                        Badge(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                            Text(
                                "100% Offline",
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = Spacing.xxs)
                            )
                        }
                    }
                }
            }

            // Section 2: Keystore
            Text(
                text = "Backup Key Storage",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                shape = RoundedCornerShape(Spacing.md),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Android Keystore Key", fontWeight = FontWeight.SemiBold)
                            Text(
                                if (hasRememberedKey) "64-digit key is saved in hardware-backed Keystore"
                                else "Session-only (no key currently saved)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (hasRememberedKey) {
                        OutlinedButton(
                            onClick = {
                                KeyStorageManager.clearKey(context)
                                hasRememberedKey = false
                                if (autoRunEnabled) {
                                    autoRunEnabled = false
                                    AutoRunSettings.setEnabled(context, false)
                                    AutoRunSettings.cancel(context)
                                }
                            },
                            shape = RoundedCornerShape(Spacing.sm),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Default.KeyOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(Spacing.xs))
                            Text("Forget Saved Key", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Section 3: Daily auto-run
            DailyAutoRunSection(
                enabled = autoRunEnabled,
                hasRememberedKey = hasRememberedKey,
                backupFolderName = backupFolderName,
                outputFolderName = outputFolderName,
                onToggleEnabled = { requested ->
                    if (!hasRememberedKey) {
                        autoRunEnabled = false
                        AutoRunSettings.setEnabled(context, false)
                        AutoRunSettings.cancel(context)
                    } else {
                        autoRunEnabled = requested
                        AutoRunSettings.setEnabled(context, requested)
                        syncAutoRunSchedule(
                            enabled = requested,
                            hasKey = hasRememberedKey,
                            backupUri = backupTreeUri,
                            outputUri = outputTreeUri
                        )
                    }
                },
                onPickBackupFolder = {
                    backupFolderLauncher.launch(backupTreeUri ?: defaultBackupInitialUri())
                },
                onPickOutputFolder = {
                    outputFolderLauncher.launch(outputTreeUri)
                }
            )

            // Section 4: Storage & Purge
            Text(
                text = "Decrypted Storage",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                shape = RoundedCornerShape(Spacing.md),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    val fileSize = decryptedFile?.length() ?: 0L
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Decrypted SQLite Database", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Stored securely in context.noBackupFilesDir",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = StoragePreflight.formatBytes(fileSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Button(
                        onClick = { showPurgeDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(Spacing.sm)
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(Spacing.xs))
                        Text("Purge Decrypted Data Now", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun DailyAutoRunSection(
    enabled: Boolean,
    hasRememberedKey: Boolean,
    backupFolderName: String?,
    outputFolderName: String?,
    onToggleEnabled: (Boolean) -> Unit,
    onPickBackupFolder: () -> Unit,
    onPickOutputFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg)
    ) {
        Text(
            text = "Daily auto-run",
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )

        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer
            ),
            shape = RoundedCornerShape(Spacing.md),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Build inventory every morning", fontWeight = FontWeight.SemiBold)
                        if (!hasRememberedKey) {
                            Text(
                                text = "Turn on 'Remember key' first — the daily run needs it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(Spacing.xs))
                    Switch(
                        checked = enabled && hasRememberedKey,
                        onCheckedChange = onToggleEnabled,
                        enabled = hasRememberedKey
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                FolderPickerRow(
                    title = "WhatsApp backup folder",
                    folderName = backupFolderName,
                    hintText = "Android/media/com.whatsapp/WhatsApp/Databases",
                    onPick = onPickBackupFolder
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                FolderPickerRow(
                    title = "Save CSVs to",
                    folderName = outputFolderName,
                    onPick = onPickOutputFolder
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                Text(
                    text = "Runs around 3 am. Overwrites Master Inventory 15d.csv and All Projects 15d.zip.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun FolderPickerRow(
    title: String,
    folderName: String?,
    hintText: String? = null,
    onPick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPick)
            .padding(vertical = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(
                text = folderName ?: "Not set",
                style = MaterialTheme.typography.bodySmall,
                color = if (folderName != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hintText != null) {
                Text(
                    text = hintText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(Spacing.xs))
        OutlinedButton(
            onClick = onPick,
            shape = RoundedCornerShape(Spacing.sm),
            contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = Spacing.xs),
            modifier = Modifier.defaultMinSize(minHeight = 40.dp)
        ) {
            Icon(
                imageVector = Icons.Default.FolderOpen,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(Spacing.xxs))
            Text(if (folderName != null) "Change" else "Choose")
        }
    }
}

private fun defaultBackupInitialUri(): Uri = DocumentsContract.buildDocumentUri(
    "com.android.externalstorage.documents",
    "primary:Android/media/com.whatsapp/WhatsApp/Databases"
)

private fun resolveTreeFolderName(context: Context, treeUri: Uri?): String? {
    if (treeUri == null) return null
    val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
    if (docId != null) {
        val docUri = runCatching {
            DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        }.getOrNull()
        if (docUri != null) {
            val queried = runCatching {
                context.contentResolver.query(
                    docUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    if (idx != -1 && cursor.moveToFirst()) cursor.getString(idx) else null
                }
            }.getOrNull()
            if (!queried.isNullOrBlank()) return queried
        }
        val fallback = docId.substringAfter(':').substringAfterLast('/')
        if (fallback.isNotBlank()) return fallback
    }
    return treeUri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: treeUri.toString()
}

@Preview(name = "Fold6 cover", widthDp = 369, heightDp = 905, showBackground = true)
@Preview(name = "Fold6 inner", widthDp = 707, heightDp = 823, showBackground = true)
@Composable
private fun DailyAutoRunSectionPreview() {
    WhatsAppDecryptorTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.padding(Spacing.md)) {
                DailyAutoRunSection(
                    enabled = true,
                    hasRememberedKey = true,
                    backupFolderName = "Databases",
                    outputFolderName = "Inventory Exports",
                    onToggleEnabled = {},
                    onPickBackupFolder = {},
                    onPickOutputFolder = {}
                )
            }
        }
    }
}

@Preview(name = "Fold6 cover (no key)", widthDp = 369, heightDp = 905, showBackground = true)
@Preview(name = "Fold6 inner (no key)", widthDp = 707, heightDp = 823, showBackground = true)
@Composable
private fun DailyAutoRunSectionNoKeyPreview() {
    WhatsAppDecryptorTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.padding(Spacing.md)) {
                DailyAutoRunSection(
                    enabled = false,
                    hasRememberedKey = false,
                    backupFolderName = null,
                    outputFolderName = null,
                    onToggleEnabled = {},
                    onPickBackupFolder = {},
                    onPickOutputFolder = {}
                )
            }
        }
    }
}

