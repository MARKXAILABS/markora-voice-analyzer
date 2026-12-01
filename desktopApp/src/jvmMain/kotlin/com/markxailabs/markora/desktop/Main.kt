package com.markxailabs.markora.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.markxailabs.markora.App
import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.CONSENT_VERSION

fun main() {
    val dir = ConsentMarker.dataDir()
    val accepted = ConsentMarker.isAccepted(dir) // decided before the first composition (C-03)
    if (!accepted) println("markora CONSENT_SHOWN v$CONSENT_VERSION")

    application {
        var consentAccepted by remember { mutableStateOf(accepted) }
        Window(onCloseRequest = ::exitApplication, title = AppConfig.APP_NAME) {
            App(
                consentAccepted = consentAccepted,
                onAccept = {
                    ConsentMarker.accept(dir)
                    consentAccepted = true
                },
            )
        }
    }
}
