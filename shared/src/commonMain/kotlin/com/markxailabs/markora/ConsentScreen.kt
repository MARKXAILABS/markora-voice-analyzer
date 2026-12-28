package com.markxailabs.markora

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/**
 * Recording-consent notice v1 (C-03 draft wording; the operator approves it at 01-13).
 * A wording change bumps [CONSENT_VERSION].
 */
@Composable
fun ConsentScreen(onAccept: () -> Unit) {
    val notice = buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("Recording consent.") }
        append(
            " ${AppConfig.APP_NAME} transcribes and summarises recordings that may include other people. " +
                "Recording laws differ by place, and some require everyone's consent. " +
                "You are responsible for getting consent where you record. " +
                "Audio and transcripts stay on your devices and your own Google Drive. " +
                "They are sent only to the speech-to-text and AI providers you choose, using your own keys.",
        )
    }
    // Scrollable so the Fold cover screen fits the whole notice and the button.
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text(notice, style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onAccept, modifier = Modifier.fillMaxWidth()) { Text("I understand") }
    }
}
