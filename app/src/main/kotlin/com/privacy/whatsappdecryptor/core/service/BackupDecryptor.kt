package com.privacy.whatsappdecryptor.core.service

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.privacy.whatsappdecryptor.core.crypto.Crypt15StreamingDecryptor
import com.privacy.whatsappdecryptor.core.database.AndroidWhatsAppDatabaseReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

object BackupDecryptor {

    internal const val STAGING_FILE_NAME = "msgstore_staging.db"
    internal const val TARGET_FILE_NAME = "msgstore_decrypted.db"

    /** Decrypts [source] into noBackupFilesDir/msgstore_decrypted.db via a staging file, validates it, and returns the target file. */
    suspend fun decrypt(
        context: Context,
        source: Uri,
        hexKey: String,
        onProgress: (processed: Long, total: Long) -> Unit = { _, _ -> }
    ): File = decrypt(
        context = context,
        source = source,
        hexKey = hexKey,
        onReadingHeader = {},
        onValidating = {},
        onProgress = onProgress
    )

    /**
     * Decrypts [source] into noBackupFilesDir/msgstore_decrypted.db via a staging file, validates it,
     * and invokes stage callbacks before header parsing and database validation.
     */
    suspend fun decrypt(
        context: Context,
        source: Uri,
        hexKey: String,
        onReadingHeader: () -> Unit,
        onValidating: () -> Unit,
        onProgress: (processed: Long, total: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()

        val noBackupDir = context.noBackupFilesDir
        val stagingFile = File(noBackupDir, STAGING_FILE_NAME)
        val targetFile = File(noBackupDir, TARGET_FILE_NAME)

        try {
            val fileSize = queryFileSize(context, source)
            coroutineContext.ensureActive()

            val storageCheck = StoragePreflight.checkStorage(noBackupDir, fileSize)
            if (!storageCheck.hasEnoughSpace) {
                val msg = "Insufficient storage space: need ~${StoragePreflight.formatBytes(storageCheck.requiredBytes)}, " +
                    "only ${StoragePreflight.formatBytes(storageCheck.availableBytes)} available."
                throw IllegalStateException(msg)
            }

            coroutineContext.ensureActive()
            onReadingHeader()

            context.contentResolver.openInputStream(source)?.use { inputStream ->
                Crypt15StreamingDecryptor.decrypt(
                    inputStream = inputStream,
                    outputFile = stagingFile,
                    hexKey = hexKey,
                    totalBytes = fileSize,
                    onProgress = { processed, total ->
                        coroutineContext.ensureActive()
                        onProgress(processed, total)
                    }
                )
            } ?: throw IllegalStateException("Unable to open input stream for selected backup file")

            coroutineContext.ensureActive()
            onValidating()

            AndroidWhatsAppDatabaseReader.open(stagingFile).use { }
            coroutineContext.ensureActive()

            if (targetFile.exists()) targetFile.delete()
            if (!stagingFile.renameTo(targetFile)) {
                throw IllegalStateException("Failed to rename decrypted staging database to target file")
            }

            targetFile
        } catch (t: Throwable) {
            if (stagingFile.exists()) stagingFile.delete()
            if (t is CancellationException) throw t
            // Crypt15StreamingDecryptor wraps any Exception thrown from onProgress (including CancellationException).
            if (!coroutineContext.isActive || hasCancellationCause(t)) {
                coroutineContext.ensureActive()
                throw CancellationException("Decryption cancelled", t)
            }
            throw t
        }
    }

    private fun queryFileSize(context: Context, source: Uri): Long {
        var fileSize = -1L
        context.contentResolver.query(source, null, null, null, null)?.use { cursor ->
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (sizeIndex != -1 && cursor.moveToFirst()) {
                fileSize = cursor.getLong(sizeIndex)
            }
        }
        return fileSize
    }

    private fun hasCancellationCause(t: Throwable): Boolean {
        var current: Throwable? = t.cause
        while (current != null) {
            if (current is CancellationException) return true
            current = current.cause
        }
        return false
    }
}
