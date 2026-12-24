package com.markxailabs.markora.work

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * Device suite (02-12, D-04/D-30): the periodic wake is ONE unique work. Scheduling again (every app start does)
 * keeps the existing one. The test never cancels it: on the operator's phone it is the real schedule.
 */
@RunWith(AndroidJUnit4::class)
class WakeScheduleTest {
    @Test
    fun scheduleTwiceKeepsOneThirtyMinuteConnectedWork() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        WakeWorker.schedule(ctx)
        WakeWorker.schedule(ctx)
        val infos = WorkManager.getInstance(ctx).getWorkInfosForUniqueWork(WakeWorker.UNIQUE_NAME).get(10, TimeUnit.SECONDS)
        assertEquals("works named ${WakeWorker.UNIQUE_NAME}: ${infos.map { it.state }}", 1, infos.size)
        val info = infos.single()
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertEquals(TimeUnit.MINUTES.toMillis(30), info.periodicityInfo?.repeatIntervalMillis)
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
    }
}
