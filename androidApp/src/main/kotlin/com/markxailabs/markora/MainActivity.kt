package com.markxailabs.markora

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

class MainActivity : ComponentActivity() {
    private var accepted by mutableStateOf(false)
    private var status by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val marker = File(filesDir, "consent-v$CONSENT_VERSION")
        accepted = marker.exists() // decided before the first composition (C-03)
        if (!accepted) Log.i(TAG, "CONSENT_SHOWN v$CONSENT_VERSION")

        setContent {
            App(
                consentAccepted = accepted,
                onAccept = {
                    marker.createNewFile()
                    accepted = true
                },
                status = status,
            )
        }
    }

    private companion object {
        const val TAG = "markora"
    }
}
