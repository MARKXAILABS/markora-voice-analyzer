package com.markxailabs.markora

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.SystemClock
import com.markxailabs.markora.transcribe.AndroidGate
import com.markxailabs.markora.work.WakeWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.lang.ref.WeakReference

/**
 * The process (T-14: the only one; no component declares `android:process`). It owns the ONE [AppGraph] (C-02),
 * built on first use, so a fold, an unfold, a recreated activity and the background worker all share one database,
 * one job runner and one token mutex. Nothing touches the graph before consent (D-26, LEGAL-01): MainActivity reads
 * it only after the consent gate.
 */
class MainApplication : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Whether a part of a transcript may be sent now (D-01). It knows the activities and the workers, so it is here and not in the graph. */
    val gate = AndroidGate(SystemClock)

    /** Fails before consent, whoever asks (LEGAL-01); a failed read is not remembered, so the next one after consent builds it. */
    val graph: AppGraph by lazy {
        check(consentAccepted) { "the graph was asked for before consent" }
        AppGraph.create(AndroidPlatform(this) { current?.get() }, appScope, partGate = gate)
            .also { g -> appScope.launch { WakeWorker.runOnceOnEnqueue(this@MainApplication, g.library.rows) } }
    }

    /** The consent marker MainActivity writes (C-03); the graph is never built while this is false. */
    val consentAccepted: Boolean get() = File(filesDir, "consent-v$CONSENT_VERSION").exists()

    @Volatile private var current: WeakReference<Activity>? = null

    override fun onCreate() {
        super.onCreate()
        AppLog.sink = { Log.i(TAG, it) } // C-01 Android sink: the Fold run captures `adb logcat -s markora:I`
        WakeWorker.schedule(this) // D-04: the 30-minute wake (KEEP, so a restart never shifts it)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = track(activity)
            override fun onActivityStarted(activity: Activity) = gate.started()
            override fun onActivityResumed(activity: Activity) = track(activity)
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) {
                gate.stopped()
                // An activity that is only made anew is back in a moment.
                if (gate.onScreen || activity.isChangingConfigurations || !consentAccepted) return
                appScope.launch { WakeWorker.runOnLeaving(this@MainApplication, graph::transcriptOutstanding) }
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) {
                if (current?.get() === activity) current = null
            }
        })
    }

    private fun track(activity: Activity) {
        current = WeakReference(activity)
    }

    private companion object {
        const val TAG = "markora"
    }
}
