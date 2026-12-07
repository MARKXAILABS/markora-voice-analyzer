package com.markxailabs.markora

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.markxailabs.markora.core.AppLog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Device suite (02-12): every `FACT WINDOW` line names the screen WindowManager reports (a folding feature means
 * the inner screen). The 02-12 gate reads these lines for the cover/inner widths and the 600 dp breakpoint check.
 */
@RunWith(AndroidJUnit4::class)
class WindowFactTest {
    @Test
    fun everyWindowFactNamesTheScreenWindowManagerReports() {
        assertScreenOnAndUnlocked(InstrumentationRegistry.getInstrumentation().targetContext)
        val lines = CopyOnWriteArrayList<String>()
        val old = AppLog.sink
        AppLog.sink = { lines += it; old(it) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                var activity: MainActivity? = null
                scenario.onActivity { activity = it }
                val layout = runBlocking {
                    withTimeout(5_000) { WindowInfoTracker.getOrCreate(activity!!).windowLayoutInfo(activity!!).first() }
                }
                val expected = if (layout.displayFeatures.any { it is FoldingFeature }) "inner" else "cover"
                Thread.sleep(1_500) // let the activity log what it logs on create
                val facts = lines.filter { it.startsWith("FACT WINDOW ") }
                println("WINDOWFACT expected=$expected facts=$facts")
                assertTrue("no FACT WINDOW line", facts.isNotEmpty())
                for (f in facts) assertEquals(f, "FACT WINDOW $expected", f.substringBefore(':'))
            }
        } finally {
            AppLog.sink = old
        }
    }
}
