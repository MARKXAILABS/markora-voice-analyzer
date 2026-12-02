package com.markxailabs.markora.spike

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.helpers.MessageAccumulator
import com.anthropic.models.messages.CacheControlEphemeral
import com.anthropic.models.messages.Message
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.Model
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.TextBlockParam
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@Serializable
data class SpikeOut(val title: String, val items: List<String>)

/**
 * D-23 device spike: anthropic-java 3.16.0 on Android with OkHttp 5 resolved (Ktor on the same
 * classpath). Run only through scripts/run-sdk-spike.sh, which writes the key over stdin into the
 * app's private files/spike-key; it is read once and deleted at once (C-04, C11). Never an
 * instrumentation argument: adbd logs command lines. Logs token counts only, never the key.
 */
@RunWith(AndroidJUnit4::class)
class AnthropicSdkSpikeTest {

    @Test fun okhttpIs5() = spike("okhttpIs5") {
        assertTrue("OkHttp ${okhttp3.OkHttp.VERSION}", okhttp3.OkHttp.VERSION.startsWith("5."))
        "okhttp=${okhttp3.OkHttp.VERSION}"
    }

    @Test fun streamingArrivesInPieces() = spike("streamingArrivesInPieces") {
        val params = haiku().addUserMessage("Count from 1 to 30, one number per line.").build()
        val acc = MessageAccumulator.create()
        var textDeltas = 0
        client.messages().createStreaming(params).use { stream ->
            stream.stream().forEach { event ->
                acc.accumulate(event)
                if (event.isContentBlockDelta() && event.asContentBlockDelta().delta().isText()) textDeltas++
            }
        }
        val message = acc.message()
        assertTrue("text deltas=$textDeltas", textDeltas >= 2)
        assertTrue("empty streamed text", text(message).isNotBlank())
        "deltas=$textDeltas ${tokens(message)}"
    }

    @Test fun structuredOutputParses() = spike("structuredOutputParses") {
        val params = haiku()
            .outputConfig(SpikeOut::class.java)
            .addUserMessage("Give a short title and exactly three items for a grocery list.")
            .build()
        val message = client.messages().create(params)
        val typed = message.content().firstNotNullOf { it.text().orElse(null) }.text()
        assertTrue("SDK title empty", typed.title.isNotBlank())
        // D-23 asks for kotlinx.serialization on the same class: decode the raw JSON too.
        val raw = message.rawMessage
        val decoded = Json.decodeFromString<SpikeOut>(text(raw))
        assertEquals(typed, decoded)
        "items=${decoded.items.size} ${tokens(raw)}"
    }

    @Test fun cacheReadOnSecondCall() = spike("cacheReadOnSecondCall") {
        val system = TextBlockParam.builder()
            .text(CACHE_PREFIX)
            .cacheControl(CacheControlEphemeral.builder().build())
            .build()
        fun call() = client.messages().create(
            haiku().systemOfTextBlockParams(listOf(system)).addUserMessage("Reply with the word ok.").build(),
        )
        val first = call()
        val second = call()
        val read = second.usage().cacheReadInputTokens().orElse(0L)
        assertTrue("second call cache_read_input_tokens=$read", read > 0)
        "first[${tokens(first)}] second[${tokens(second)}]"
    }

    @Test fun opusSmoke() = spike("opusSmoke") {
        val message = client.messages().create(
            MessageCreateParams.builder()
                .model(Model.CLAUDE_OPUS_5_5)
                .maxTokens(2048L)
                .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
                .addUserMessage("Reply with one short sentence about the sea.")
                .build(),
        )
        assertTrue("empty Opus reply (stop_reason=${message.stopReason()})", text(message).isNotBlank())
        tokens(message)
    }

    // Haiku calls: maxTokens 2048, effort low; no temperature/top_p/top_k (rejected on API 2026-10-21).
    private fun haiku(): MessageCreateParams.Builder = MessageCreateParams.builder()
        .model(Model.CLAUDE_HAIKU_5_5)
        .maxTokens(2048L)
        .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())

    private fun text(message: Message) =
        message.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("")

    private fun tokens(message: Message): String = message.usage().let { u ->
        "in=${u.inputTokens()} out=${u.outputTokens()} " +
            "cache_write=${u.cacheCreationInputTokens().orElse(0L)} cache_read=${u.cacheReadInputTokens().orElse(0L)}"
    }

    /** Logs `SPIKE <name> PASS|FAIL <numbers>` under tag markora; a failure logs the exception class only. */
    private fun spike(name: String, body: () -> String) {
        try {
            Log.i(TAG, "SPIKE $name PASS ${body()}")
        } catch (t: Throwable) {
            Log.i(TAG, "SPIKE $name FAIL ${t.javaClass.simpleName}")
            throw t
        }
    }

    companion object {
        private const val TAG = "markora"

        /** Synthetic, deterministic system prefix well above the 2,000-token floor the plan sets. */
        private val CACHE_PREFIX = (1..400).joinToString(" ") {
            "Fixture line $it: this synthetic sentence exists only to make the cached prefix long."
        }

        private val clientLazy = lazy {
            val file = java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "spike-key")
            val key = try {
                if (file.exists()) file.readText().trim() else ""
            } finally {
                file.delete() // read once, delete at once
            }
            require(key.isNotBlank()) {
                "spike key file missing or blank (files/spike-key in the app's private dir): run scripts/run-sdk-spike.sh"
            }
            AnthropicOkHttpClient.builder().apiKey(key).build()
        }
        private val client: AnthropicClient by clientLazy

        @JvmStatic @AfterClass fun closeClient() {
            if (clientLazy.isInitialized()) clientLazy.value.close()
        }
    }
}
