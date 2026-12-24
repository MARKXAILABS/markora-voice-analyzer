package com.markxailabs.markora

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.markxailabs.markora.ui.AppTheme

/** Bump when the consent wording changes; hosts store `consent-v$CONSENT_VERSION` (C-03). */
const val CONSENT_VERSION = 1

/**
 * App entry shared by both hosts (C-13, D-24): the app theme and the consent gate. Once consent is given the
 * host's [content] owns the whole main screen (the hosts pass `AdaptiveShell` in 02-11/02-12); commonMain never
 * references the JC `AppGraph` type.
 */
@Composable
fun App(consentAccepted: Boolean, onAccept: () -> Unit, content: @Composable () -> Unit) {
    AppTheme {
        Surface(Modifier.fillMaxSize()) {
            // Android draws edge-to-edge (enforced from targetSdk 35); keep content off the system
            // bars and cutouts. Zero insets on desktop.
            Box(Modifier.safeDrawingPadding()) {
                if (!consentAccepted) ConsentScreen(onAccept) else content()
            }
        }
    }
}
