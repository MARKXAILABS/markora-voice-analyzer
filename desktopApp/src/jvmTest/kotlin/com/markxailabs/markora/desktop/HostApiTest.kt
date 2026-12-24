package com.markxailabs.markora.desktop

import androidx.compose.runtime.Composable
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.LibraryController
import com.markxailabs.markora.app.PlatformServices
import com.markxailabs.markora.app.SettingsController
import com.markxailabs.markora.player.Player
import com.markxailabs.markora.ui.shell.AdaptiveShell
import kotlinx.coroutines.CoroutineScope
import kotlin.test.assertNotNull
import kotlin.test.Test

/**
 * Host compile proof (C-02, B1): this module has nothing but implementation(project(":shared")), so these two
 * lines compile only if AppGraph.create, AdaptiveShell and the types in their signatures (CoroutineScope,
 * WindowAdaptiveInfo) are visible to a host, and the host never needs an HTTP engine artifact.
 */
class HostApiTest {
    @Test
    fun hostCompilesAgainstSharedApi() {
        val make: (PlatformServices, CoroutineScope) -> AppGraph = { p, s -> AppGraph.create(p, s) }
        val shell: @Composable (LibraryController, SettingsController, () -> Player) -> Unit = { l, st, np -> AdaptiveShell(l, st, np) }
        assertNotNull(make)
        assertNotNull(shell)
    }
}
