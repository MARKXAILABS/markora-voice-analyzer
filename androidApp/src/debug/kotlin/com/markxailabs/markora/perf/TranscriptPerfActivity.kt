package com.markxailabs.markora.perf

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.markxailabs.markora.app.TranscriptFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.File

/**
 * Shows the transcript in a database file of the cache folder on the app's own detail, for the device suite (T-18). The file is
 * made on the Mac and put there by the session of 03-24. This screen knows no other folder, and [TranscriptFile] refuses a vault's.
 */
class TranscriptPerfActivity : ComponentActivity() {
    lateinit var transcript: TranscriptFile
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        transcript = TranscriptFile(File(cacheDir, "vault.db").toPath(), CoroutineScope(Dispatchers.Default))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) // half a minute of scrolling is longer than some screens stay on
        setContent { transcript.Screen() }
    }

    override fun onDestroy() {
        super.onDestroy()
        transcript.close()
    }
}
