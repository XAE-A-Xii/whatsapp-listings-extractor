package com.privacy.whatsappdecryptor.core.auto

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.privacy.whatsappdecryptor.WhatsAppDecryptorApp
import com.privacy.whatsappdecryptor.core.inventory.CustomProjectRepository
import com.privacy.whatsappdecryptor.core.inventory.InventoryLock
import com.privacy.whatsappdecryptor.core.inventory.InventoryPipeline
import com.privacy.whatsappdecryptor.core.inventory.InventoryWindow
import com.privacy.whatsappdecryptor.core.keystore.KeyStorageManager
import com.privacy.whatsappdecryptor.core.service.BackupDecryptor
import com.privacy.whatsappdecryptor.core.service.DecryptionForegroundService
import com.privacy.whatsappdecryptor.core.service.DecryptionProgressState
import com.privacy.whatsappdecryptor.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class AutoRunWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            runInventory()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            failure(e.localizedMessage ?: "Daily inventory failed")
        }
    }

    private suspend fun runInventory(): Result {
        val context = applicationContext
        // A run already queued when the user switched auto-run off: stop quietly.
        if (!AutoRunSettings.isEnabled(context)) {
            AutoRunSettings.cancel(context)
            return Result.success()
        }
        val backupTree = AutoRunSettings.backupTreeUri(context)
            ?: return failure("Backup folder is missing")
        val outputTree = AutoRunSettings.outputTreeUri(context)
            ?: return failure("Output folder is missing")
        val key = KeyStorageManager.retrieveKey(context)
            ?: return failure("Remembered backup key is missing or invalidated")

        val backup = try {
            findBackup(backupTree)
                ?: return failure("No backup found in ${folderName(backupTree)}")
        } catch (_: SecurityException) {
            return failure(BACKUP_ACCESS_LOST)
        }
        val prefs = context.getSharedPreferences("auto_run_prefs", Context.MODE_PRIVATE)
        if (backup.modified == prefs.getLong(LAST_PROCESSED_MODIFIED, Long.MIN_VALUE)) {
            return Result.success()
        }

        if (!InventoryLock.mutex.tryLock()) return Result.retry()
        try {
            when (DecryptionForegroundService.progressState.value) {
                is DecryptionProgressState.CheckingStorage,
                DecryptionProgressState.ReadingHeader,
                is DecryptionProgressState.Decrypting,
                DecryptionProgressState.ValidatingDatabase -> return Result.retry()
                DecryptionProgressState.Idle,
                is DecryptionProgressState.Complete,
                is DecryptionProgressState.Error -> Unit
            }

            setForeground(
                ForegroundInfo(
                    PROGRESS_NOTIFICATION_ID,
                    notification("Building the 15-day inventory…")
                        .setOngoing(true)
                        .setSilent(true)
                        .setProgress(0, 0, true)
                        .build(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            )

            val sourceDb = try {
                BackupDecryptor.decrypt(context, backup.uri, key)
            } catch (_: SecurityException) {
                return failure(BACKUP_ACCESS_LOST)
            }
            CustomProjectRepository.loadAndSync(context)
            val manualDays = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                .getLong("scan_window_days", InventoryWindow.ONE_MONTH)
                .takeIf { it in InventoryWindow.MIN_DAYS..InventoryWindow.MAX_DAYS }
                ?: InventoryWindow.ONE_MONTH
            val pipeline = InventoryPipeline(context)
            val (listingsDb, parsedCacheDb) = pipeline.buildStore(
                sourceDb, DAYS, forceRefresh = true, alsoKeepDays = manualDays
            )

            val (rows, projects) = try {
                writeOutputs(pipeline, listingsDb, parsedCacheDb, outputTree)
            } catch (_: SecurityException) {
                return failure("Folder access lost — pick the output folder again")
            } catch (_: IOException) {
                return Result.retry()
            }
            currentCoroutineContext().ensureActive()

            notifyResult("Inventory ready: $rows listings, $projects projects")
            prefs.edit().putLong(LAST_PROCESSED_MODIFIED, backup.modified).apply()
            return Result.success()
        } finally {
            InventoryLock.mutex.unlock()
        }
    }

    private data class Backup(val uri: Uri, val modified: Long)

    private suspend fun findBackup(tree: Uri): Backup? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(
            tree, DocumentsContract.getTreeDocumentId(tree)
        )
        val columns = arrayOf(
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_SIZE
        )
        var newest: Backup? = null
        applicationContext.contentResolver.query(children, columns, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)
            val idIndex = cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)
            val modifiedIndex = cursor.getColumnIndexOrThrow(Document.COLUMN_LAST_MODIFIED)
            while (cursor.moveToNext()) {
                currentCoroutineContext().ensureActive()
                if (cursor.getString(nameIndex) != BACKUP_NAME) continue
                val modified = cursor.getLong(modifiedIndex)
                if (newest == null || modified > newest.modified) {
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(idIndex))
                    newest = Backup(uri, modified)
                }
            }
        }
        return newest
    }

    private fun folderName(tree: Uri): String {
        val id = DocumentsContract.getTreeDocumentId(tree)
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, id)
        val columns = arrayOf(Document.COLUMN_DISPLAY_NAME)
        return applicationContext.contentResolver.query(folder, columns, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: id.substringAfterLast(':').substringAfterLast('/').ifBlank { id }
    }

    private suspend fun writeOutputs(
        pipeline: InventoryPipeline,
        listingsDb: File,
        parsedCacheDb: File,
        outputTree: Uri
    ): Pair<Int, Int> {
        val stagingDir = File(applicationContext.cacheDir, "auto_run").apply { mkdirs() }
        val csv = File(stagingDir, CSV_NAME)
        val zip = File(stagingDir, ZIP_NAME)
        try {
            val rows = csv.outputStream().use { out ->
                pipeline.writeMasterCsv(listingsDb, parsedCacheDb, out)
            }
            val projects = zip.outputStream().use { out ->
                pipeline.writeAllProjectsZip(listingsDb, parsedCacheDb, DAYS, out)
            }

            // Both staging streams have closed before opening either destination in truncate mode.
            val writer = OutputFolderWriter(applicationContext.contentResolver, outputTree)
            val csvUri = writer.findOrCreateChild(CSV_NAME, "text/csv")
            val zipUri = writer.findOrCreateChild(ZIP_NAME, "application/zip")
            writer.copyFrom(csv, csvUri)
            writer.copyFrom(zip, zipUri)
            return rows to projects
        } finally {
            csv.delete()
            zip.delete()
        }
    }

    private fun failure(message: String): Result {
        notifyResult(message, needsFix = true)
        return Result.failure()
    }

    private fun notifyResult(message: String, needsFix: Boolean = false) {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val openApp = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val detail = if (needsFix) "$message\nOpen app to fix" else message
        val result = notification(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .apply {
                if (needsFix) addAction(0, "Open app to fix", openApp)
            }
            .build()
        context.getSystemService(NotificationManager::class.java).notify(RESULT_NOTIFICATION_ID, result)
    }

    private fun notification(message: String): NotificationCompat.Builder =
        NotificationCompat.Builder(applicationContext, WhatsAppDecryptorApp.AUTO_RUN_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Daily inventory")
            .setContentText(message)

    companion object {
        const val WORK_NAME = "daily_auto_run"
        private const val DAYS = InventoryWindow.FIFTEEN_DAYS
        private const val BACKUP_NAME = "msgstore.db.crypt15"
        private const val CSV_NAME = "Master Inventory 15d.csv"
        private const val ZIP_NAME = "All Projects 15d.zip"
        private const val LAST_PROCESSED_MODIFIED = "last_processed_backup_modified"
        private const val BACKUP_ACCESS_LOST = "Folder access lost — pick the backup folder again"
        private const val PROGRESS_NOTIFICATION_ID = 2001
        private const val RESULT_NOTIFICATION_ID = 2002
    }
}
