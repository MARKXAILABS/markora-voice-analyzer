package com.markxailabs.markora.fakes

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.client.request.HttpResponseData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Fake Plaud MCP server (C-15, 02-01 scope): initialize + session id, `get_current_user`, paged
 * `list_recordings` with `schema_version`/`coverage`/`sources`, `get_recording` with a presigned URL whose
 * query carries `X-Amz-Signature=SENTINEL`. JSON replies only; every call must carry the current bearer and,
 * after initialize, the session id. List items also carry a nested `download_url` so a missing strip shows.
 */
class FakePlaud(
    private val bearer: String,
    private val s3Host: String,
    val userId: String = "u1",
) {
    class Rec(
        val fileId: String,
        val name: String,
        val createdAtMs: Long,
        val durationMs: Long,
        val downloadAvailable: Boolean = true,
    )

    val recordings = mutableListOf<Rec>()
    var pageSize = 100
    private val session = "sess-7f1c"

    fun presignedUrl(fileId: String) =
        "https://$s3Host/audio/$fileId.ogg?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Expires=3600&X-Amz-Signature=SENTINEL"

    fun handle(scope: MockRequestHandleScope, r: FakeNet.Request): HttpResponseData = with(scope) {
        if (r.method != "POST" || r.path != "/mcp") return respond("", HttpStatusCode.NotFound)
        if (r.headers[HttpHeaders.Authorization]?.singleOrNull() != "Bearer $bearer") return respond("", HttpStatusCode.Unauthorized)
        val msg = Json.parseToJsonElement(r.body).jsonObject
        val method = msg["method"]!!.jsonPrimitive.content
        if (method != "initialize" && r.headers["Mcp-Session-Id"]?.singleOrNull() != session) {
            return respond("", HttpStatusCode.BadRequest)
        }
        val id = msg["id"]
        if (id == null) return respond("", HttpStatusCode.Accepted) // notification
        val result: JsonElement = when (method) {
            "initialize" -> buildJsonObject {
                put("protocolVersion", "2025-06-18")
                putJsonObject("capabilities") { }
                putJsonObject("serverInfo") { put("name", "fake-plaud") }
            }
            "tools/call" -> tool(msg["params"]!!.jsonObject)
            else -> return respond("", HttpStatusCode.BadRequest)
        }
        val reply = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("result", result)
        }
        respond(
            reply.toString(),
            HttpStatusCode.OK,
            headersOf(HttpHeaders.ContentType to listOf("application/json"), "Mcp-Session-Id" to listOf(session)),
        )
    }

    private fun tool(params: JsonObject): JsonObject {
        val args = params["arguments"]?.jsonObject ?: JsonObject(emptyMap())
        val sc: JsonObject = when (params["name"]!!.jsonPrimitive.content) {
            "get_current_user" -> buildJsonObject {
                put("id", userId)
                put("region", "ap-southeast-1")
            }
            "list_recordings" -> {
                val limit = args["limit"]!!.jsonPrimitive.int.coerceAtMost(pageSize)
                val start = args["cursor"]?.jsonPrimitive?.content?.toInt() ?: 0
                val page = recordings.drop(start).take(limit)
                val next = start + page.size
                buildJsonObject {
                    put("schema_version", "1")
                    put("recordings", buildJsonArray {
                        for (rec in page) add(buildJsonObject {
                            put("file_id", rec.fileId)
                            put("name", rec.name)
                            put("created_at_ms", rec.createdAtMs)
                            put("updated_at_ms", rec.createdAtMs + 1000)
                            put("duration_ms", rec.durationMs)
                            putJsonArray("content_types") { add(JsonPrimitive("AUDIO")); add(JsonPrimitive("SUMMARY")) }
                            putJsonObject("extra") { put("download_url", presignedUrl(rec.fileId)) }
                        })
                    })
                    if (next < recordings.size) put("next_cursor", next.toString())
                    putJsonObject("coverage") { put("complete", next >= recordings.size) }
                    putJsonArray("sources") { add(JsonPrimitive("note")) }
                }
            }
            "get_recording" -> {
                val fileId = args["file_id"]!!.jsonPrimitive.content
                val rec = recordings.first { it.fileId == fileId }
                buildJsonObject {
                    putJsonObject("metadata") {
                        put("file_id", rec.fileId)
                        put("duration_ms", rec.durationMs)
                    }
                    putJsonArray("contents") {
                        add(buildJsonObject { put("content_type", "SUMMARY") })
                        add(buildJsonObject {
                            put("content_type", "AUDIO")
                            put("download_available", rec.downloadAvailable)
                            if (rec.downloadAvailable) put("download_url", presignedUrl(rec.fileId))
                            put("download_expires_at", "2026-12-05T13:00:00Z")
                        })
                    }
                }
            }
            else -> return buildJsonObject {
                put("isError", true)
                putJsonObject("structuredContent") { putJsonObject("error") { put("code", "UNSUPPORTED") } }
            }
        }
        return buildJsonObject {
            put("content", JsonArray(emptyList()))
            put("structuredContent", sc)
            put("isError", false)
        }
    }

    companion object {
        const val HOST = "mcp.plaud.ai"
    }
}
