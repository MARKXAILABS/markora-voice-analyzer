package com.markxailabs.markora.transcript

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Why a stretch of the recording is in an upload (D-07): a known voice, the end of the part before, or the part itself. */
enum class SpanRole { SAMPLE, OVERLAP, CORE }

/**
 * One stretch `[srcStartMs, srcEndMs)` of the recording, in original audio time (C-04). An upload is an ordered list
 * of these. A packet belongs to the span its first sample lies in, so spans that touch share no packet and lose none.
 */
@Serializable
data class Span(val role: SpanRole, val srcStartMs: Long, val srcEndMs: Long)

/**
 * Where a moment of an upload came from (C-04, T-08). [spans] is what was sent, in order; stretches of core may have gaps
 * between them. A packet is off by less than its own length, because a span takes the packets that begin inside it. That
 * does not add up over the spans as long as each but the last is whole packets long, which every span of the plan is.
 */
class TimeMap(private val spans: List<Span>) {
    /** Where each span ends in the upload. */
    private val ends = spans.runningFold(0L) { at, span -> at + span.srcEndMs - span.srcStartMs }.drop(1)

    init {
        require(spans.isNotEmpty()) { "an upload without a span" }
    }

    /** At or past the end of the upload it is the end of the last span. */
    fun toSourceMs(uploadMs: Long): Long = indexAt(uploadMs).let { minOf(spans[it].srcEndMs, spans[it].srcEndMs - ends[it] + uploadMs) }

    fun roleAt(uploadMs: Long): SpanRole = spans[indexAt(uploadMs)].role

    /** A time on a border belongs to the later span. */
    private fun indexAt(uploadMs: Long): Int = ends.indexOfFirst { uploadMs < it }.let { if (it < 0) spans.lastIndex else it }
}

/** The spans as compact JSON. Stored, and hashed into the payload key: its form never changes (C-04). */
fun spansJson(spans: List<Span>): String = Json.encodeToString(spans)
