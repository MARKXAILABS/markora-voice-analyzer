package com.markxailabs.markora

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import org.junit.Assert.assertTrue

/**
 * 02-12: Android resumes no Activity while the display is off or the lock screen is up, so an ActivityScenario
 * test then fails deep inside androidx.test with "never becomes RESUMED (last STOPPED)". Proven on the Fold:
 * awake and unlocked passes, dozing fails, awake behind the lock screen fails. This names the cause up front.
 */
fun assertScreenOnAndUnlocked(context: Context) {
    val interactive = context.getSystemService(PowerManager::class.java).isInteractive
    val locked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
    assertTrue(
        "precondition: wake and unlock the phone (screen on=$interactive, locked=$locked); Android resumes no Activity otherwise",
        interactive && !locked,
    )
}
