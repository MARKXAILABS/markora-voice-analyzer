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
import com.markxailabs.markora.core.SystemClock
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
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
        val endMs = deadlineMs(SystemClock.nowMs()) // before the graph is built, which takes some of the time
        wakeIfConsented(app.consentAccepted) {
            app.gate.held(endMs) { app.graph.wakeAndWait(WakeReason.WORKER) }
        }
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
        private const val ONCE_TRANSCRIPT_NAME = "markora-wake-once-transcript"
        private const val LEFT_NAME = "markora-wake-left"

        /** UI-SPEC Copywriting Contract: the worker channel (older Android only). */
        const val CHANNEL_NAME = "Downloads"
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 1000 // clear of the alert ids (AlertKind ordinals)
        private val IN_FLIGHT = setOf(VaultState.WAITING, VaultState.DOWNLOADING, VaultState.VERIFYING)
        private val TRANSCRIPT_IN_FLIGHT = setOf(TranscriptState.QUEUED, TranscriptState.TRANSCRIBING)

        /** How long the worker waits: WorkManager stops it at about 10 minutes. */
        private val LIMIT = 9.minutes

        /**
         * When a run that began at [startMs] may lose its process, on the app's clock (D-01): with too little time left the
         * transcription lane starts no new part, because a part that is cut off is paid for twice. Every run names it to
         * [com.markxailabs.markora.transcribe.AndroidGate], also when the app is on the screen, which the user may leave.
         */
        internal fun deadlineMs(startMs: Long): Long = startMs + LIMIT.inWholeMilliseconds

        /** Before consent [wake], and the graph it would build, is never touched (D-26); after it, at most [limit]. */
        internal suspend fun wakeIfConsented(accepted: Boolean, limit: Duration = LIMIT, wake: suspend () -> Unit) {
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
         * C-05 "one-time on enqueue": when downloads or transcripts appear, one more run as soon as there is a network, so
         * they do not wait up to 30 minutes if the user leaves the app or the network drops. KEEP: at most one of each kind
         * is queued or running.
         */
        suspend fun runOnceOnEnqueue(ctx: Context, rows: Flow<List<RecordingRowModel>>) =
            downloadsAppear(rows).collect { name -> runOnce(ctx, name, ExistingWorkPolicy.KEEP) }

        private fun runOnce(ctx: Context, name: String, policy: ExistingWorkPolicy) {
            val request = OneTimeWorkRequestBuilder<WakeWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(name, policy, request)
        }

        /** The app has left the screen, so nothing holds its process any more: [appLeft], with WorkManager. */
        suspend fun runOnLeaving(ctx: Context, outstanding: suspend () -> Boolean) =
            appLeft(outstanding) { name, policy -> runOnce(ctx, name, policy) }

        /**
         * D-01: one run for the part that may be under way, if a transcript is [outstanding]. Under a name of its own, so that no
         * run from before swallows it, and with REPLACE, because that run may be the one of an earlier leave, with little time
         * left. What the replaced run waited for goes on in the app's scope, and the new run waits for it with its own 9 minutes.
         */
        internal suspend fun appLeft(outstanding: suspend () -> Boolean, enqueue: (name: String, policy: ExistingWorkPolicy) -> Unit) {
            if (outstanding()) enqueue(LEFT_NAME, ExistingWorkPolicy.REPLACE)
        }

        /**
         * The name of a run each time the library goes from no download outstanding to at least one, and the same for
         * transcripts. The two are watched and named apart: a transcript often appears while the run for its download is
         * still going, and that one may have too little time left for it.
         */
        internal fun downloadsAppear(rows: Flow<List<RecordingRowModel>>): Flow<String> = merge(
            rows.appears(ONCE_NAME) { it.vaultState in IN_FLIGHT },
            rows.appears(ONCE_TRANSCRIPT_NAME) { it.transcriptState in TRANSCRIPT_IN_FLIGHT },
        )

        private fun Flow<List<RecordingRowModel>>.appears(name: String, outstanding: (RecordingRowModel) -> Boolean): Flow<String> =
            map { it.any(outstanding) }.distinctUntilChanged().filter { it }.map { name }
    }
}
