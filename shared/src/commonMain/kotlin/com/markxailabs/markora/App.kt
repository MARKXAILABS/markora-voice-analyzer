package com.markxailabs.markora

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Bump when the consent wording changes; hosts store `consent-v$CONSENT_VERSION` (C-03). */
const val CONSENT_VERSION = 1

/** App entry shared by both hosts (C-03). */
@Composable
fun App(consentAccepted: Boolean, onAccept: () -> Unit, status: String = "") {
    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            // Android draws edge-to-edge (enforced from targetSdk 35); keep content off the system
            // bars and cutouts. Zero insets on desktop.
            Box(Modifier.safeDrawingPadding()) {
                if (!consentAccepted) {
                    ConsentScreen(onAccept)
                } else {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(AppConfig.APP_NAME, style = MaterialTheme.typography.headlineMedium)
                        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
