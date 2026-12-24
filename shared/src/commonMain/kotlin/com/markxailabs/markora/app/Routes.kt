package com.markxailabs.markora.app

import kotlinx.serialization.Serializable

/** Type-safe Navigation Compose routes (C-13). [RecordingRoute.atMs] is the Phase-3 "open at this moment" hook. */
@Serializable
data object LibraryRoute

@Serializable
data class RecordingRoute(val id: String, val atMs: Long? = null)

@Serializable
data object SettingsRoute
