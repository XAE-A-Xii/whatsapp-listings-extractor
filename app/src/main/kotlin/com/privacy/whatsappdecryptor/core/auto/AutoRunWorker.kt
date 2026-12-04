package com.privacy.whatsappdecryptor.core.auto

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class AutoRunWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // TODO(Task 8): decrypt newest backup, build 15-day inventory, overwrite CSV/ZIP outputs, notify.
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "daily_auto_run"
    }
}
