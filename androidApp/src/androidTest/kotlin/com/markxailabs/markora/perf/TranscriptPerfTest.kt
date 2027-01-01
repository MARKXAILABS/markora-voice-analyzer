package com.markxailabs.markora.perf

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Window
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.markxailabs.markora.app.TranscriptFile
import com.markxailabs.markora.assertScreenOnAndUnlocked
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * Device suite (03-38, run on the Fold in 03-24): the budgets of D-15 with thirty hours of made-up transcript and sound (T-18).
 * It prints numbers and asserts none: a missed budget is a line with `met=no`. A case is red when a file is absent, when the
 * screen crashes, or when what it timed did not happen. Every line also goes into `perf-result.txt` in the cache folder, under the
 * time at which the suite began. The engine's own seek is in no number, and the two files are in memory from being put there.
 */
@RunWith(AndroidJUnit4::class)
class TranscriptPerfTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun theFilesAreThere() {
        for (name in listOf("vault.db", "audio-30h.ogg")) {
            assertTrue("$name is not in the app's cache folder: put both files of shared/build/perf there first", File(target.cacheDir, name).length() > 0)
        }
        save() // an old result is gone as soon as anything runs
    }

    /** Runs [act] on the main thread with a new screen whose database is open, as the app's is before a recording is tapped. */
    private fun <T> screen(act: suspend (TranscriptPerfActivity) -> T): T {
        assertScreenOnAndUnlocked(target)
        return ActivityScenario.launch(TranscriptPerfActivity::class.java).use { scenario ->
            lateinit var activity: TranscriptPerfActivity
            scenario.onActivity { activity = it }
            runBlocking {
                withTimeout(120_000) {
                    withContext(Dispatchers.Main) {
                        activity.transcript.ready()
                        act(activity)
                    }
                }
            }
        }
    }

    private suspend fun ms(act: suspend () -> Unit): Long {
        val from = SystemClock.elapsedRealtimeNanos()
        act()
        return (SystemClock.elapsedRealtimeNanos() - from) / 1_000_000
    }

    private fun put(name: String, number: String, more: String = "", budget: Int? = null, below: Boolean = false) {
        val n = number.toDouble()
        val met = budget != null && if (below) n < budget else n <= budget
        lines[name] = "PROOF $name: $number$more" + if (budget == null) "" else " target=$budget met=${if (met) "yes" else "no"}"
        println(lines[name])
        save()
    }

    private fun putRuns(name: String, runs: List<Long>, budget: Int? = null) {
        println("$name of each run: ${runs.joinToString(" ")}")
        put(name, "${runs.sorted()[runs.size / 2]}", " worst=${runs.max()}", budget)
    }

    private fun save() = File(target.cacheDir, "perf-result.txt").writeText((listOf(STARTED) + ORDER.mapNotNull { lines[it] }).joinToString("\n", postfix = "\n"))

    /** A finger in the middle of the screen, where some line is. */
    private fun tap(activity: TranscriptPerfActivity) {
        val view = activity.window.decorView
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, view.width / 2f, view.height / 2f, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            view.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun firstText() = putRuns("first_text_ms", List(5) { screen { a -> ms { a.transcript.open() } } }, budget = 1_000)

    /** The jump and the tap together, until the tapped line has the mark. */
    @Test
    fun jumpAndTapAtHour29() {
        val runs = List(5) {
            screen { a ->
                a.transcript.open()
                ms {
                    a.transcript.goTo(HOUR_29)
                    tap(a)
                    a.transcript.marked(HOUR_29)
                }
            }
        }
        putRuns("tap_hour29_ms", runs, budget = 300)
    }

    /** With the 200 ms that the bar waits for another letter. */
    @Test
    fun findOverAllLines() {
        val runs = List(5) {
            screen { a ->
                a.transcript.open()
                ms { assertTrue("places to find", a.transcript.find("table") > 1_000) }
            }
        }
        putRuns("find_ms", runs)
    }

    @OptIn(InternalComposeTracingApi::class)
    private class Composed : CompositionTracer {
        val names = CopyOnWriteArrayList<String>()
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
            names += info
        }

        override fun traceEventEnd() = Unit
        override fun isTraceInProgress() = true
        fun count(part: String) = names.count { part in it }
    }

    @OptIn(InternalComposeTracingApi::class)
    @Test
    fun positionTicksRecomposeNothing() = screen { a ->
        a.transcript.open()
        a.transcript.goTo(HOUR_29)
        tap(a)
        val start = a.transcript.marked(HOUR_29)
        a.transcript.playAt(start)
        delay(1_000) // the tap's ripple and its follow-up end
        val composed = Composed()
        Composer.setTracer(composed)
        try {
            for (tick in 1..100) a.transcript.playAt(start + tick * 30) // a line lasts about 3,480 ms
            val again = composed.count("ui.transcript.")
            assertTrue("the ticks reached the screen", composed.count("ui.player.PlayerBar ") > 0)
            a.transcript.playAt(start + 3_600)
            assertTrue("the count works: another line is drawn again", composed.count("ui.transcript.TranscriptLineItem") > 0)
            put("line_recompositions", "$again", budget = 0)
        } finally {
            Composer.setTracer(null)
        }
    }

    /** Thirty seconds at seven screens a second. Late is what Android calls late: a frame that took longer than its own deadline. */
    @Test
    fun fastScrollLateFrames() {
        assertTrue("a frame has a deadline from Android 12 on", Build.VERSION.SDK_INT >= 31)
        val frames = AtomicInteger()
        val late = AtomicInteger()
        val lost = AtomicInteger()
        val listener = Window.OnFrameMetricsAvailableListener { _, m, dropped ->
            lost.addAndGet(dropped) // frames that this was not told about
            frames.incrementAndGet()
            if (m.getMetric(FrameMetrics.TOTAL_DURATION) > m.getMetric(FrameMetrics.DEADLINE)) late.incrementAndGet()
        }
        val reports = HandlerThread("frames").apply { start() }
        try {
            screen { a ->
                a.transcript.open()
                delay(1_000)
                a.window.addOnFrameMetricsAvailableListener(listener, Handler(reports.looper))
                a.transcript.scroll(dpPerSecond = 6_000, forMs = 30_000)
                delay(200) // the last reports
                a.window.removeOnFrameMetricsAvailableListener(listener)
            }
        } finally {
            reports.quitSafely()
        }
        assertTrue("${frames.get()} frames in 30 s: the list did not scroll", frames.get() > 900)
        val pct = String.format(Locale.ROOT, "%.2f", 100.0 * late.get() / frames.get())
        put("late_frames_pct", pct, " frames=${frames.get()} late=${late.get()} lost=${lost.get()}", budget = 1, below = true)
    }

    @Test
    fun loadThirtyHourAudio() = put("load_30h_file_ms", "$firstLoad", budget = 3_000)

    /** The most that the heap grows while the page index is read, with what is garbage by then. */
    @Test
    fun readerMemory() {
        firstLoad // the first reading is the one that is timed, whichever case comes first
        fun used() = Runtime.getRuntime().run { totalMemory() - freeMemory() }
        repeat(2) { Runtime.getRuntime().gc() }
        Thread.sleep(200)
        val before = used()
        val most = AtomicLong(before)
        val reading = AtomicBoolean(true)
        val watch = thread {
            while (reading.get()) {
                most.accumulateAndGet(used(), ::maxOf)
                Thread.sleep(2)
            }
        }
        try {
            load()
        } finally {
            reading.set(false)
            watch.join()
        }
        put("reader_memory_mb", "${(most.get() - before) / 1_000_000}")
    }

    private companion object {
        const val HOUR_29 = 29 * 3_600_000L
        val ORDER = listOf("first_text_ms", "tap_hour29_ms", "find_ms", "line_recompositions", "late_frames_pct", "load_30h_file_ms", "reader_memory_mb")
        val STARTED = Instant.now().toString()
        val lines = ConcurrentHashMap<String, String>()

        fun load() {
            val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "audio-30h.ogg").toPath()
            assertEquals("thirty hours", 30 * 3_600_000L, TranscriptFile.measureAudio(file))
        }

        /** One run, and the first of this process. */
        val firstLoad: Long by lazy {
            val from = SystemClock.elapsedRealtimeNanos()
            load()
            (SystemClock.elapsedRealtimeNanos() - from) / 1_000_000
        }
    }
}
