package com.markxailabs.markora.plaud

/** Plaud MCP constants (C-06, D-01..D-03). */
object PlaudConstants {
    const val HOST = "mcp.plaud.ai"
    const val BASE = "https://mcp.plaud.ai"
    const val PATH_REGISTER = "/register"
    const val PATH_AUTHORIZE = "/authorize"
    const val PATH_TOKEN = "/token"
    const val PATH_REVOKE = "/revoke"
    const val PATH_MCP = "/mcp"
    const val RESOURCE = "https://mcp.plaud.ai/mcp"
    const val SCOPES = "files-all file-sources file-notes file-audio"
    const val MCP_PROTOCOL = "2025-06-18"

    /** The exact redirect the server accepted with 201 (D-01); never the spine's rejected path (CONTEXT D-01). */
    const val ANDROID_REDIRECT = "com.markxailabs.markora:/oauth/callback"
    const val LIST_PAGE_SIZE = 100
    const val JSON_CAP_BYTES = 16 * 1024 * 1024
    const val PENDING_TTL_MS = 600_000L

    /** The only `list_recordings` schema major this client understands; anything else is ApiChanged (D-03). */
    const val SCHEMA_MAJOR = "1"
}

/**
 * The read-only tools the client may call (D-14 layer 1). The client accepts only this enum: there is no
 * String tool-name parameter anywhere, so a write tool cannot be named.
 */
enum class PlaudTool(val wireName: String) {
    GET_CURRENT_USER("get_current_user"),
    LIST_RECORDINGS("list_recordings"),
    GET_RECORDING("get_recording"),
    LIST_FOLDER("list_folder"),

    /**
     * Plaud's reshaped MCP read tools (2026-12-06): `get_file` resolves downloads (02-22), `list_files` is wired in 02-23,
     * `get_note`/`get_transcript` are never called in Phase 2; the enum is settled once in 02-24 (D-14).
     */
    LIST_FILES("list_files"),
    GET_FILE("get_file"),
    GET_NOTE("get_note"),
    GET_TRANSCRIPT("get_transcript"),
}
