package com.privacy.whatsappdecryptor.core.inventory

import android.content.Context
import com.privacy.whatsappdecryptor.core.database.AndroidWhatsAppDatabaseReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

class InventoryPipeline(private val context: Context) {
    /** Builds or reuses the window's inventory, pruning stale listings DBs after a rebuild. */
    suspend fun buildStore(
        sourceDb: File,
        days: Long,
        forceRefresh: Boolean,
        onProgress: ((Int, String) -> Unit)? = null,
        alsoKeepDays: Long? = null
    ): Pair<File, File> = withContext(Dispatchers.IO) {
        buildStore(sourceDb, days, forceRefresh, onProgress, onPrepared = {}, alsoKeepDays = alsoKeepDays)
    }

    internal suspend fun buildStore(
        sourceDb: File,
        days: Long,
        forceRefresh: Boolean,
        onProgress: ((Int, String) -> Unit)?,
        onPrepared: (StreamingInventoryStore) -> Unit,
        alsoKeepDays: Long? = null
    ): Pair<File, File> {
        val activeDir = File(context.noBackupFilesDir, "active_inventory").apply { mkdirs() }
        val listingsDb = File(activeDir, InventoryWindow.databaseName(days))
        val cacheDir = File(context.noBackupFilesDir, "inventory_cache").apply { mkdirs() }
        val parsedCacheDb = File(cacheDir, "parsed-text.db")

        if (listingsDb.exists() && !forceRefresh) {
            return Pair(listingsDb, parsedCacheDb)
        }

        listingsDb.delete()
        File(listingsDb.parentFile, "${listingsDb.name}-wal").delete()
        File(listingsDb.parentFile, "${listingsDb.name}-shm").delete()
        File(listingsDb.parentFile, "${listingsDb.name}-journal").delete()
        val scanContext = coroutineContext
        AndroidWhatsAppDatabaseReader.open(sourceDb).use { reader ->
            val latest = reader.latestBackupTimestamp() ?: error("No messages found in this backup")
            val latestDate = Instant.ofEpochMilli(latest).atZone(ZoneId.systemDefault()).toLocalDate()
            val cutoff = InventoryWindow.cutoff(latestDate, days)
            val cutoffMs = cutoff.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

            withInventoryStore(listingsDb, parsedCacheDb) { store ->
                var groupDetail = ""
                reader.scanInventoryMessages(cutoffMs, { done, total, name ->
                    scanContext.ensureActive()
                    groupDetail = "Groups: $done / $total • Since $cutoff\n$name"
                    onProgress?.invoke(store.processed, groupDetail)
                }) { message ->
                    scanContext.ensureActive()
                    store.add(message)
                    if (store.processed % 500 == 0) {
                        onProgress?.invoke(
                            store.processed,
                            "$groupDetail\nListings: ${store.extracted} • Reused texts: ${store.reused}"
                        )
                    }
                }
                onProgress?.invoke(store.processed, "Preparing deduplicated inventory…")
                store.prepare()
                onPrepared(store)
            }
        }
        val existingNames = activeDir.list()?.toList().orEmpty()
        staleListingDbs(existingNames, days, alsoKeepDays).forEach { name ->
            File(activeDir, name).delete()
        }
        return Pair(listingsDb, parsedCacheDb)
    }

    /** Streams the master CSV to [out] and returns the number of rows written. */
    suspend fun writeMasterCsv(
        listingsDb: File,
        parsedCacheDb: File,
        out: OutputStream,
        onRow: (Int) -> Unit = {}
    ): Int = withContext(Dispatchers.IO) {
        withInventoryStore(listingsDb, parsedCacheDb) { store ->
            writeMasterCsv(store, out, onRow)
        }
    }

    internal suspend fun writeMasterCsv(
        store: StreamingInventoryStore,
        out: OutputStream,
        onRow: (Int) -> Unit
    ): Int {
        val exportContext = coroutineContext
        var written = 0
        InventoryCsvWriter.writeCsv(out) { emit ->
            store.forEachRow { row ->
                exportContext.ensureActive()
                emit(row)
                written++
                onRow(written)
            }
        }
        return written
    }

    /**
     * Writes the project ZIP, closes [out], and returns the number of projects.
     * [onProject] receives a zero-based index before each entry is written.
     */
    suspend fun writeAllProjectsZip(
        listingsDb: File,
        parsedCacheDb: File,
        days: Long,
        out: OutputStream,
        onProject: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): Int = withContext(Dispatchers.IO) {
        withInventoryStore(listingsDb, parsedCacheDb) { store ->
            writeAllProjectsZip(store, store.getProjectSummaries(), days, out, onProject)
        }
    }

    internal suspend fun writeAllProjectsZip(
        store: StreamingInventoryStore,
        summaries: List<ProjectInventorySummary>,
        days: Long,
        out: OutputStream,
        onProject: (Int, Int, String) -> Unit
    ): Int {
        ZipOutputStream(out).use { zos ->
            summaries.forEachIndexed { index, proj ->
                coroutineContext.ensureActive()
                onProject(index, summaries.size, proj.society)
                val entry = ZipEntry(InventoryCsvWriter.subExcelFileName(proj.society, days))
                zos.putNextEntry(entry)
                InventoryCsvWriter.writeCsv(zos) { emit ->
                    store.forEachRowForProject(proj.society) { row ->
                        emit(row)
                    }
                }
                zos.closeEntry()
            }
        }
        return summaries.size
    }
}

internal inline fun <T> withInventoryStore(
    listingsDb: File,
    parsedCacheDb: File,
    block: (StreamingInventoryStore) -> T
): T = AndroidInventorySql(listingsDb).use { work ->
    AndroidInventorySql(parsedCacheDb).use { cache ->
        StreamingInventoryStore(work, cache).use(block)
    }
}

// check: staleListingDbs(listOf("listings_15d.db", "listings_15d.db-wal", "listings_30d.db", "listings_45d.db", "listings_45d.db-shm", "listings_1m.db", "other.txt"), 30L) == listOf("listings_45d.db", "listings_45d.db-shm", "listings_1m.db")
// check: staleListingDbs(listOf("listings_15d.db", "listings_45d.db", "listings_45d.db-wal", "listings_30d.db"), 15L, alsoKeepDays = 45L) == listOf("listings_30d.db")
internal fun staleListingDbs(
    fileNames: List<String>,
    keepDays: Long,
    alsoKeepDays: Long? = null
): List<String> {
    val keepBases = setOfNotNull(
        InventoryWindow.databaseName(keepDays),
        InventoryWindow.databaseName(InventoryWindow.FIFTEEN_DAYS),
        alsoKeepDays?.let(InventoryWindow::databaseName)
    )
    val keepNames = keepBases.flatMapTo(HashSet()) { base ->
        listOf(base, "$base-wal", "$base-shm", "$base-journal")
    }
    return fileNames.filter { name ->
        val isListingDb = name.startsWith("listings_") && (
            name.endsWith(".db") ||
                name.endsWith(".db-wal") ||
                name.endsWith(".db-shm") ||
                name.endsWith(".db-journal")
            )
        isListingDb && name !in keepNames
    }
}
