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
    /**
     * `list_files` page_size, always sent explicitly (D-03 amendment 2026-12-06; Plaud refuses below 10). The list's end
     * is judged against the page_size Plaud ECHOES, never this value (a server may clamp it, C-07).
     */
    const val LIST_PAGE_SIZE = 50

    /** The sync's hard page cap (C-07): more pages than this with a next page still pending is INCOMPLETE (`page-cap`). */
    const val MAX_LIST_PAGES = 500
    const val JSON_CAP_BYTES = 16 * 1024 * 1024
    const val PENDING_TTL_MS = 600_000L
}

/**
 * The read-only tools the client may call (D-14 layer 1): exactly the five read tools Plaud's live server offers
 * (D-14 amendment 2026-12-06). The client accepts only this enum: there is no String tool-name parameter anywhere,
 * so a write tool cannot be named. `list_files` lists, `get_file` resolves downloads; `get_note`/`get_transcript`
 * are never called in Phase 2.
 */
enum class PlaudTool(val wireName: String) {
    GET_CURRENT_USER("get_current_user"),
    LIST_FILES("list_files"),
    GET_FILE("get_file"),
    GET_NOTE("get_note"),
    GET_TRANSCRIPT("get_transcript"),
}
