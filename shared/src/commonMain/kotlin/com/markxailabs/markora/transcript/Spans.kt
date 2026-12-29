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

/** The spans as compact JSON. Stored, and hashed into the payload key: its form never changes (C-04). */
fun spansJson(spans: List<Span>): String = Json.encodeToString(spans)
