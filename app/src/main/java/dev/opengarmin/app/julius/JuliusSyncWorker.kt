package dev.opengarmin.app.julius

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.opengarmin.app.settings.PulseSettings
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Drains [JuliusSyncOutbox] to the local JULIUS HTTPS receiver whenever the
 * phone has network connectivity.
 */
class JuliusSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = PulseSettings(applicationContext)
        if (!settings.juliusSyncEnabled) {
            return Result.success()
        }
        val url = settings.juliusSyncUrl.trim()
        val token = settings.juliusSyncToken.trim()
        if (url.isEmpty() || token.isEmpty()) {
            return Result.success()
        }

        val outbox = JuliusSyncOutbox.forContext(applicationContext)
        if (outbox.pendingCount() == 0) {
            return Result.success()
        }

        val client = JuliusSyncClient()
        val summary = client.flushOutbox(outbox, url, token)
        Log.d(
            TAG,
            "flush uploaded=${summary.uploaded} dedup=${summary.deduplicated} failed=${summary.failed}",
        )

        val remaining = outbox.pendingCount()
        return if (summary.failed == 0) {
            settings.recordJuliusSyncSuccess(
                uploadedDelta = summary.uploaded,
                deduplicatedDelta = summary.deduplicated,
                pendingRemaining = remaining,
            )
            Result.success()
        } else {
            settings.recordJuliusSyncError(
                error = summary.lastError ?: "Upload failed",
                pendingRemaining = remaining,
            )
            if (runAttemptCount < 6) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val TAG = "JuliusSync"
        private const val UNIQUE_WORK_NAME = "julius_fit_upload"

        fun enqueueFileAndSchedule(
            context: Context,
            file: File,
            fitType: String,
            itemUid: String = "",
        ) {
            val appCtx = context.applicationContext
            val outbox = JuliusSyncOutbox.forContext(appCtx)
            val queued = outbox.enqueueFile(file, fitType = fitType, itemUid = itemUid)
            if (queued || outbox.pendingCount() > 0) {
                schedule(appCtx)
            }
        }

        fun schedule(context: Context, replace: Boolean = false) {
            val appCtx = context.applicationContext
            val settings = PulseSettings(appCtx)
            if (!settings.juliusSyncEnabled || settings.juliusSyncUrl.isBlank()) return

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<JuliusSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE
            WorkManager.getInstance(appCtx).enqueueUniqueWork(UNIQUE_WORK_NAME, policy, req)
        }
    }
}
