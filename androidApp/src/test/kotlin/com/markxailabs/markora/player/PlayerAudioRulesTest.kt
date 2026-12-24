package com.markxailabs.markora.player

import android.os.Build
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Field

/**
 * P1-WR-10: a private recording must not go on aloud when the headphones disconnect. ExoPlayer pauses then only when its
 * builder was told to, and has no getter for it, so this reads the builder's own fields (Media3 is pinned to 1.11.1).
 */
class PlayerAudioRulesTest {
    /**
     * Made without its constructor, which needs a Looper that a plain JVM has not; the setters do not. Its class
     * initializer asks whether this is an emulator, so Build.DEVICE (null here, and final) has to be a name first.
     */
    private val builder: ExoPlayer.Builder = run {
        val type = Class.forName("sun.misc.Unsafe")
        val unsafe = type.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        fun call(name: String, vararg args: Pair<Class<*>, Any?>): Any? =
            type.getMethod(name, *args.map { it.first }.toTypedArray()).invoke(unsafe, *args.map { it.second }.toTypedArray())
        val device = Field::class.java to Build::class.java.getDeclaredField("DEVICE")
        call("putObject", Any::class.java to call("staticFieldBase", device), Long::class.java to call("staticFieldOffset", device), Any::class.java to "jvm")
        call("allocateInstance", Class::class.java to ExoPlayer.Builder::class.java) as ExoPlayer.Builder
    }

    private fun setting(name: String): Any? = ExoPlayer.Builder::class.java.getDeclaredField(name).apply { isAccessible = true }.get(builder)

    @Test
    fun playbackPausesWhenTheHeadphonesDisconnect() {
        builder.forRecordings()
        assertEquals(true, setting("handleAudioBecomingNoisy"))
    }

    @Test
    fun speechThatGivesWayToOtherAudio() {
        builder.forRecordings()
        assertEquals(true, setting("handleAudioFocus"))
        assertEquals(C.AUDIO_CONTENT_TYPE_SPEECH, (setting("audioAttributes") as AudioAttributes).contentType)
    }
}
