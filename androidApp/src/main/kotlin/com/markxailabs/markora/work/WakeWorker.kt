package com.markxailabs.markora.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.markxailabs.markora.MainApplication
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * The Android background wake (D-04, D-30, C-05): WorkManager runs this every 30 minutes on any network and it only
 * calls [com.markxailabs.markora.app.AppGraph.wake]; the job table is the scheduler of record. No foreground service:
 * Range resume makes WorkManager's ~10-minute window harmless: the worker stops waiting at 9 minutes, the pass goes on
 * in the app's scope while the process lives, and if the process dies the next wake resumes.
 * Before consent it opens nothing (D-26). WorkManager reschedules after a reboot by itself.
 */
class WakeWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as MainApplication
        wakeIfConsented(app.consentAccepted) { app.graph.wakeAndWait(WakeReason.WORKER) }
        return Result.success()
    }

    /** Only used where WorkManager runs work as a foreground service (expedited work before API 31). */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val app = applicationContext as MainApplication
        // ponytail: the library's current rows; a just-built graph may not have loaded them yet (n = 0).
        val n = if (app.consentAccepted) app.graph.library.rows.value.count { it.vaultState in IN_FLIGHT } else 0
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(app, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (n == 1) "Downloading 1 recording" else "Downloading $n recordings")
            .setOngoing(true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification)
    }

    companion object {
        const val UNIQUE_NAME = "markora-wake"
        private const val ONCE_NAME = "markora-wake-once"

        /** UI-SPEC Copywriting Contract: the worker channel (older Android only). */
        const val CHANNEL_NAME = "Downloads"
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 1000 // clear of the alert ids (AlertKind ordinals)
        private val IN_FLIGHT = setOf(VaultState.WAITING, VaultState.DOWNLOADING, VaultState.VERIFYING)

        /** Before consent [wake], and the graph it would build, is never touched (D-26); after it, at most [limit]. */
        internal suspend fun wakeIfConsented(accepted: Boolean, limit: Duration = 9.minutes, wake: suspend () -> Unit) {
            if (accepted) withTimeoutOrNull(limit) { wake() }
        }

        /** Every app start calls this; KEEP leaves an existing schedule (and its next run time) alone. */
        fun schedule(ctx: Context) {
            val request = PeriodicWorkRequestBuilder<WakeWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /**
         * C-05 "one-time on enqueue": when downloads appear, one more run as soon as there is a network, so they do not
         * wait up to 30 minutes if the user leaves the app or the network drops. KEEP: at most one is queued or running.
         */
        suspend fun runOnceOnEnqueue(ctx: Context, rows: Flow<List<RecordingRowModel>>) = downloadsAppear(rows).collect {
            val request = OneTimeWorkRequestBuilder<WakeWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(ONCE_NAME, ExistingWorkPolicy.KEEP, request)
        }

        /** One signal each time the library goes from no download outstanding to at least one. */
        internal fun downloadsAppear(rows: Flow<List<RecordingRowModel>>): Flow<Unit> =
            rows.map { list -> list.any { it.vaultState in IN_FLIGHT } }.distinctUntilChanged().filter { it }.map { }
    }
}
