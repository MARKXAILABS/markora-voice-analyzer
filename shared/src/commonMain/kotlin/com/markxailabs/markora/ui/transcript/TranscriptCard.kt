package com.markxailabs.markora.ui.transcript

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.markxailabs.markora.transcript.SttPrice
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.transcript.WHOLE_FILE_MAX_BYTES
import com.markxailabs.markora.transcript.WHOLE_FILE_MAX_MS
import com.markxailabs.markora.transcript.transcriptPct
import com.markxailabs.markora.transcript.transcriptStateWord
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.detail.StatusCard
import com.markxailabs.markora.ui.detail.StatusCardCopy
import com.markxailabs.markora.ui.glyph
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.library.formatDuration
import com.markxailabs.markora.ui.tint

const val TRANSCRIPT_CARD_TAG = "transcript-card"

/** For a caller that knows no run (the shell always does): what [ui] alone says. */
internal fun cardOf(ui: TranscriptUi, durationMs: Long?): TranscriptCardModel? = when (ui) {
    TranscriptUi.Empty -> TranscriptCardModel(CardState.NotTranscribed(durationMs, SttPrice.aboutUsdOf(durationMs, "multi")))
    TranscriptUi.Waiting -> TranscriptCardModel(CardState.Transcribing)
    else -> null
}

/**
 * The one card on the screen (UI-SPEC Surface 5), or null. Without the audio [here] nothing can be sent, so there is nothing
 * to offer; without [canAsk] neither. Over a transcript that is there only a newer run has something to say.
 */
internal fun cardToShow(card: TranscriptCardModel?, ui: TranscriptUi, here: Boolean, canAsk: Boolean): TranscriptCardModel? = when {
    ui == TranscriptUi.Loading -> null
    ui == TranscriptUi.Unreadable -> TranscriptCardModel(CardState.Unreadable)
    here && card?.transcriptId != null -> card
    ui is TranscriptUi.Loaded -> TranscriptCardModel(CardState.NoSpeech).takeIf { ui.lines.isEmpty() }
    else -> card?.takeIf { here && (canAsk || ui == TranscriptUi.Waiting) }
}

/** The word, glyph and colour of the badge; null: the badge has no such state. */
private val CardState.badge: TranscriptState?
    get() = when (this) {
        CardState.NeedsKey, is CardState.NotTranscribed, is CardState.NotHere -> TranscriptState.NOT_TRANSCRIBED
        is CardState.Queued, CardState.WaitsForApp -> TranscriptState.QUEUED
        CardState.Transcribing -> TranscriptState.TRANSCRIBING
        is CardState.OnHold -> TranscriptState.ON_HOLD
        is CardState.Failed, CardState.NeedsUpdate, is CardState.AnswerLost, CardState.TooLong, CardState.TooLarge -> TranscriptState.FAILED
        CardState.NoSpeech -> TranscriptState.NO_SPEECH
        CardState.Unreadable -> null
    }

/** Every sentence of the card. [again]: an older transcript stands below it, and the card is a notice about the next one. */
internal fun transcriptCardCopy(card: TranscriptCardModel, again: Boolean, time: (Long) -> String): StatusCardCopy {
    val state = card.state
    val headline = when {
        again -> when (state.badge) {
            TranscriptState.QUEUED -> "New transcript queued"
            TranscriptState.TRANSCRIBING -> "Transcribing again"
            TranscriptState.ON_HOLD -> "New transcript on hold"
            else -> "New transcript failed"
        }
        state is CardState.NotHere -> "Not transcribed here"
        state is CardState.AnswerLost -> "Deepgram's answer was lost"
        state == CardState.TooLong -> TOO_LONG
        state == CardState.TooLarge -> TOO_LARGE
        else -> state.badge?.let { transcriptStateWord(it, transcriptPct(card.partsDone, card.partsTotal)) } ?: "Couldn't open this transcript"
    }
    val body = listOfNotNull(
        "Deepgram's first answer didn't arrive, so this ${if (card.partsTotal > 1) "part" else "recording"} is being sent again.".takeIf { card.sentAgain },
        "Deepgram's answer was lost.".takeIf { again && state is CardState.AnswerLost },
        "$TOO_LONG.".takeIf { again && state == CardState.TooLong },
        "$TOO_LARGE.".takeIf { again && state == CardState.TooLarge },
        why(card, time),
        when {
            !again -> null
            state.badge == TranscriptState.FAILED -> "The transcript below is unchanged."
            else -> "The transcript below stays until the new one is ready."
        },
    )
    return StatusCardCopy(state.badge?.glyph ?: Glyphs.Warning, headline, body.joinToString(" "), card.act?.label)
}

private const val UNKNOWN_COST = "The length of this recording isn't known, so the cost can't be estimated."
private const val PAID_KEPT = "Your paid result is kept."
private const val TOO_LONG = "This file is too long to transcribe in this format"
private const val TOO_LARGE = "This file is too large to transcribe in this format"

private fun why(card: TranscriptCardModel, time: (Long) -> String): String {
    val done = "${card.partsDone} of ${card.partsTotal} parts ${if (card.partsDone == 1L) "is" else "are"} done"
    val someDone = card.partsDone > 0 && card.partsTotal > 1
    return when (val state = card.state) {
        CardState.NeedsKey -> "Add your Deepgram key in Settings to transcribe this recording."
        is CardState.NotTranscribed ->
            if (state.durationMs == null || state.price == null) UNKNOWN_COST else "This recording is ${formatDuration(state.durationMs)}, ${state.price} at Deepgram."
        is CardState.NotHere -> {
            val cost = state.price?.let { "${it.replaceFirstChar(Char::uppercase)} at Deepgram." } ?: UNKNOWN_COST
            "$cost Your ${if (state.onMac) "other device" else "Mac"} may already have done this; this is a separate charge."
        }
        is CardState.Queued -> if (state.retryAtMs == null) {
            "It starts when the recordings before it are done."
        } else {
            listOfNotNull(
                when (state.fault) {
                    RunFault.NO_CONNECTION -> "No connection."
                    RunFault.BUSY -> "Deepgram is busy."
                    RunFault.PROVIDER -> "Deepgram had a problem."
                    else -> null // this device's own trouble: no cause that would send the user to look at the network
                },
                "Trying again at ${time(state.retryAtMs)}.",
                state.eachTry?.let { "Each try may cost $it." }, // S-2: whether Deepgram bills a broken upload could not be found out
            ).joinToString(" ")
        }
        CardState.WaitsForApp -> "It continues when the app is open."
        CardState.Transcribing ->
            if (card.partsTotal > 1) "$done. The transcript appears here when all of them are." else "The transcript appears here when it's done. You can listen meanwhile."
        is CardState.OnHold -> when (state.why) {
            Hold.NO_KEY -> "Add your Deepgram key in Settings."
            Hold.KEY_REFUSED -> "Deepgram refused your key. Check it in Settings."
            Hold.NO_CREDIT -> "Your Deepgram credit is used up. Add credit at Deepgram, then try again."
        }
        is CardState.Failed -> {
            val reason = when (state.fault) {
                RunFault.REFUSED_AUDIO -> "Deepgram couldn't read this audio."
                RunFault.NO_CONNECTION -> "Couldn't reach Deepgram after several tries."
                RunFault.PROVIDER -> "Deepgram had a problem several times."
                RunFault.BUSY, RunFault.DEVICE -> "This device couldn't finish the job after several tries."
            }
            val cost = when {
                card.partsTotal > 0 && card.partsDone >= card.partsTotal -> PAID_KEPT
                state.price == null -> UNKNOWN_COST
                someDone -> "$done and kept. Retry does only the rest, ${state.price}."
                else -> "Trying again may cost ${state.price}."
            }
            "$reason $cost"
        }
        CardState.NeedsUpdate -> "Needs an app update. $PAID_KEPT"
        is CardState.AnswerLost -> listOfNotNull(
            "$done and kept.".takeIf { someDone },
            "We can't tell whether Deepgram charged for this. Trying again may cost ${state.price}.",
            state.unsentPrice?.takeIf { state.unsentParts > 0 }?.let {
                if (state.unsentParts == 1L) "The 1 part not sent yet comes after it, $it more." else "The ${state.unsentParts} parts not sent yet come after it, $it more."
            },
        ).joinToString(" ")
        CardState.NoSpeech -> "There were no words to write down. The audio is kept, and you can still play it."
        CardState.TooLong -> "Files in this format can be up to ${WHOLE_FILE_MAX_MS / 60_000} minutes. Nothing was sent to Deepgram."
        CardState.TooLarge -> "Files in this format can be up to ${WHOLE_FILE_MAX_BYTES / 1_000_000_000} GB. Nothing was sent to Deepgram."
        CardState.Unreadable -> "It is still stored on this device. Close the recording and open it again."
    }
}

/** Why there is no transcript, or no new one, with at most one act and its price in the sentence above it. */
@Composable
internal fun TranscriptCard(card: TranscriptCardModel, again: Boolean, onAct: () -> Unit) {
    StatusCard(
        transcriptCardCopy(card, again, LocalDateText.current::time),
        // To the edges of the column, so its glyph and the title start on one line.
        Modifier.widthIn(max = LINE_MAX_WIDTH).fillMaxWidth().padding(bottom = Space.md).testTag(TRANSCRIPT_CARD_TAG),
        card.state.badge?.tint ?: MaterialTheme.colorScheme.onSurfaceVariant,
        onAct,
    )
}
