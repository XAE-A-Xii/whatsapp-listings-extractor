package com.privacy.whatsappdecryptor.core.auto

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object AutoRunSettings {

    private const val PREFS_NAME = "auto_run_prefs"
    private const val KEY_ENABLED = "auto_run_enabled"
    private const val KEY_BACKUP_TREE_URI = "backup_tree_uri"
    private const val KEY_OUTPUT_TREE_URI = "output_tree_uri"
    private const val AUTO_RUN_HOUR = 3

    fun isEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_ENABLED, false)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun backupTreeUri(context: Context): Uri? {
        val raw = prefs(context).getString(KEY_BACKUP_TREE_URI, null) ?: return null
        return raw.takeIf { it.isNotBlank() }?.let(Uri::parse)
    }

    fun setBackupTreeUri(context: Context, uri: Uri?) {
        if (uri == null) {
            prefs(context).edit().remove(KEY_BACKUP_TREE_URI).apply()
            return
        }
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        prefs(context).edit().putString(KEY_BACKUP_TREE_URI, uri.toString()).apply()
    }

    fun outputTreeUri(context: Context): Uri? {
        val raw = prefs(context).getString(KEY_OUTPUT_TREE_URI, null) ?: return null
        return raw.takeIf { it.isNotBlank() }?.let(Uri::parse)
    }

    fun setOutputTreeUri(context: Context, uri: Uri?) {
        if (uri == null) {
            prefs(context).edit().remove(KEY_OUTPUT_TREE_URI).apply()
            return
        }
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        prefs(context).edit().putString(KEY_OUTPUT_TREE_URI, uri.toString()).apply()
    }

    fun schedule(context: Context) {
        val initialDelayMillis = millisUntilNext(AUTO_RUN_HOUR, ZonedDateTime.now())
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .setRequiresStorageNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<AutoRunWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelayMillis, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            AutoRunWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(AutoRunWorker.WORK_NAME)
    }

    // check: hour=3, now=2026-12-04T02:00 -> next=2026-12-04T03:00 -> 3_600_000 ms (1 h)
    // check: hour=3, now=2026-12-04T04:00 -> next=2026-12-05T03:00 -> 82_800_000 ms (23 h)
    fun millisUntilNext(hour: Int, now: ZonedDateTime): Long {
        require(hour in 0..23) { "Hour must be in 0..23, got $hour" }
        val todayTarget = now.toLocalDate().atTime(hour, 0).atZone(now.zone)
        val nextTarget = if (now.isBefore(todayTarget)) {
            todayTarget
        } else {
            now.toLocalDate().plusDays(1).atTime(hour, 0).atZone(now.zone)
        }
        return Duration.between(now, nextTarget).toMillis().coerceAtLeast(0L)
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
