package com.markxailabs.markora.ui

import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.Backlog
import com.markxailabs.markora.app.NoKeyNote
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.transcript.transcriptStateWord
import com.markxailabs.markora.ui.alerts.alertCopy
import com.markxailabs.markora.ui.alerts.backlogQuestion
import com.markxailabs.markora.ui.library.FilterPanel
import com.markxailabs.markora.ui.settings.AccountRow
import com.markxailabs.markora.ui.settings.AccountState
import com.markxailabs.markora.ui.settings.SettingsActions
import com.markxailabs.markora.ui.settings.SettingsScreen
import com.markxailabs.markora.ui.settings.SettingsUiState
import com.markxailabs.markora.ui.transcript.CardState
import com.markxailabs.markora.ui.transcript.Hold
import com.markxailabs.markora.ui.transcript.RunFault
import com.markxailabs.markora.ui.transcript.TranscribeDialog
import com.markxailabs.markora.ui.transcript.TranscriptCardModel
import com.markxailabs.markora.ui.transcript.TranscriptUpdated
import com.markxailabs.markora.ui.transcript.transcriptCardCopy
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** M-13, the "Never" of the UI-SPEC: over every text in the code of both apps, and over every sentence this phase puts together from them. */
@OptIn(ExperimentalTestApi::class)
class CopyRulesTest {
    private val never = mapOf(
        "claims the words are exact" to Regex("""\b(verbatim|exact(ly)?|word[- ]for[- ]word)\b""", RegexOption.IGNORE_CASE),
        "says what Deepgram did not charge" to Regex("""\b(not?|never|nothing|without|won't|isn't|aren't|wasn't|weren't|didn't|doesn't)\b[^.]{0,40}\b(charg|billed|cost(s|ed)?\b(?! can't))|free of charge|\bfor free\b|\brefund""", RegexOption.IGNORE_CASE),
        "a cost without about" to Regex("""(?<![Aa]bout )(US\$|\bUSD\b|\bdollars?\b)"""),
        "what the scan against deletion forbids" to Regex("""or\s+replace|replace\s+into""", RegexOption.IGNORE_CASE),
    )

    /** About the audio file, which is kept bit for bit, and from Phase 2: no claim about a transcript. */
    private val ofPhase2 = "The file is safe and kept exactly as it arrived. Open the recording on your other device, or import an m4a, mp3, wav, ogg or opus copy."

    private fun broken(text: String): List<String> = never.filterValues { it.containsMatchIn(text) }.keys.map { "$it: $text" }

    /** What the phase puts on the screen from parts, in every state that changes a word of it. */
    private fun built(): Set<String> = buildSet {
        val prices = listOf("about US$0.05", null)
        val states = listOf(CardState.NeedsKey, CardState.WaitsForApp, CardState.Transcribing, CardState.NeedsUpdate, CardState.NoSpeech, CardState.TooLong, CardState.TooLarge, CardState.Unreadable, CardState.Queued()) +
            prices.flatMap { p ->
                listOf(CardState.NotTranscribed(if (p == null) null else 600_000, p), CardState.NotHere(p, onMac = true), CardState.NotHere(p, onMac = false), CardState.AnswerLost("about US$0.05", if (p == null) 0 else 4, p)) +
                    RunFault.entries.flatMap { listOf(CardState.Queued(1_764_000_000_000L, it, p), CardState.Failed(it, p)) }
            } + Hold.entries.map { CardState.OnHold(it) }
        for (state in states) for (again in listOf(false, true)) for ((done, total) in listOf(0L to 1L, 1L to 8L, 3L to 8L)) for (sent in listOf(false, true)) {
            val copy = transcriptCardCopy(TranscriptCardModel(state, "run", done, total, sent), again, { "14:05" })
            addAll(listOfNotNull(copy.headline, copy.body, copy.action))
        }
        val backlogs = listOf(Backlog(listOf("a"), 60_000, 60_000, 0), Backlog(listOf("a", "b", "c"), 50_400_000, 50_640_000, 1), Backlog(listOf("a", "b", "c"), 60_000, 60_000, 2), Backlog(listOf("a"), 0, 0, 1), Backlog(listOf("a", "b"), 0, 0, 2))
        for (b in backlogs) {
            backlogQuestion(b).let { add(it.title); addAll(it.body); add(it.confirm) }
            for (kind in AlertKind.entries) for (note in NoKeyNote.entries) alertCopy(AppAlert(kind, b.ids.size, 1, note, b)).let { c -> add(c.headline); add(c.body); addAll(c.actions.map { it.label }) }
        }
        for (e in 0..2) for (n in 0..2) add(TranscriptUpdated(e, n).message)
        for (s in TranscriptState.entries) for (pct in listOf(null, 40)) add(transcriptStateWord(s, pct))
        // What only a screen puts together is read from the screen.
        fun ComposeUiTest.read() = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
            val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
            add(out.single().layoutInput.text.text)
        }
        for (length in listOf(null, 600_000L)) for (again in listOf(false, true)) for (kept in listOf(false, true)) inFrame(400, 900, content = { TranscribeDialog(length, again, { kept }, {}, {}) }) { read() }
        for (on in listOf(false, true)) inFrame(400, 1_600, content = { SettingsScreen(SettingsUiState(AccountRow(AccountState.CONNECTED), emptyList(), isMac = on, nowMs = 1, transcribesNew = on), SettingsActions()) }) { read() }
        inFrame(400, 1_600, content = { Surface { FilterPanel(LibraryQuery(), {}) } }) { read() }
    }

    @Test
    fun copyRules() {
        // The rules are seen to find what they are for, and to let pass what the UI-SPEC fixes.
        for (bad in listOf("An exact transcript", "Word for word", "You were not charged.", "Nothing was charged for this.", "It costs US$0.05", "Retry for US$1.00", "Save or Replace", "replace into it")) {
            assertEquals(1, broken(bad).size, "control: $bad")
        }
        for (fixed in listOf("We can't tell whether Deepgram charged for this.", "Your Deepgram account is charged, or its free credit is used.", "About 14 hours, about US$4.40", "so the cost can't be estimated.")) {
            assertEquals(emptyList(), broken(fixed), "control: $fixed")
        }

        val literal = Regex("\"\"\".*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"", RegexOption.DOT_MATCHES_ALL)
        val written = productSources.values.flatMap { code -> literal.findAll(code).map { it.value.trim('"') }.toList() }.toSet()
        val built = built()
        assertTrue(written.size > 1_000 && "Transcribe recording" in written && ofPhase2 in written, "control: ${written.size} texts in the code")
        assertTrue(built.any { "about US$" in it } && built.any { it.startsWith("We can't tell") } && "Use kept transcript" in built && built.size > 100, "control: ${built.size} sentences")
        val hits = (written - ofPhase2 + built).flatMap { broken(it) }
        assertEquals(emptyList(), hits)

        val scan = ProcessBuilder("bash", "scripts/no-delete-scan.sh").directory(repository).redirectErrorStream(true).start()
        val said = scan.inputStream.bufferedReader().readText()
        assertTrue(scan.waitFor(60, TimeUnit.SECONDS), "the scan against deletion did not end")
        assertEquals(0, scan.exitValue(), said)
        println("PROOF M-13: ${written.size} texts in the code and ${built.size} sentences put together from them, ${never.size} rules, ${hits.size} hits; the scan against deletion ended with ${scan.exitValue()} pass=yes")
    }
}
