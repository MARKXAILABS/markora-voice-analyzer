package com.markxailabs.markora.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.markxailabs.markora.App
import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.CONSENT_VERSION
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.desktop.player.main as audioCheck
import com.markxailabs.markora.ui.shell.AdaptiveShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

fun main(args: Array<String>) {
    // D-21/D-32: the decode check through the packaged app's own launcher and runtime (jpackage strips bin/java).
    if (args.firstOrNull() == "--audio-check") return audioCheck(args.copyOfRange(1, args.size))
    AppLog.sink = { System.err.println(it) } // C-01 Mac sink: the operator run captures stderr
    val dir = ConsentMarker.dataDir()
    val accepted = ConsentMarker.isAccepted(dir) // decided before the first composition (C-03)
    if (!accepted) println("markora CONSENT_SHOWN v$CONSENT_VERSION")
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    application {
        var consentAccepted by remember { mutableStateOf(accepted) }
        // ONE graph per process (C-02), built only once consent holds (D-26): nothing is opened before it.
        val graph = remember(consentAccepted) { if (consentAccepted) AppGraph.create(DesktopPlatform(dir), appScope) else null }
        LaunchedEffect(graph) { graph?.let { g -> appScope.launch { g.wake(WakeReason.APP_OPEN) } } }

        Window(onCloseRequest = ::exitApplication, title = AppConfig.APP_NAME) {
            WindowSizeFact()
            App(
                consentAccepted = consentAccepted,
                onAccept = {
                    ConsentMarker.accept(dir)
                    consentAccepted = true
                },
                content = {
                    graph?.let { g -> AdaptiveShell(g.library, g.settings, newPlayer = g.platform::newPlayer) }
                },
            )
        }
    }
}

/** M3 width classes: the same 600 dp line the shell splits into two panes at (D-25). */
internal fun windowClass(widthDp: Int): String = when {
    widthDp < 600 -> "compact"
    widthDp < 840 -> "medium"
    else -> "expanded"
}

/** C-01 `FACT WINDOW mac`: at first composition and on each width-class change, measured from the window itself. */
@Composable
private fun WindowSizeFact() {
    val info = LocalWindowInfo.current
    val density = LocalDensity.current
    LaunchedEffect(info, density) {
        snapshotFlow { info.containerSize }
            .filter { it.width > 0 && it.height > 0 }
            .distinctUntilChangedBy { windowClass((it.width / density.density).toInt()) }
            .collect {
                val w = (it.width / density.density).toInt()
                val h = (it.height / density.density).toInt()
                AppLog.fact("WINDOW mac", "widthDp=$w heightDp=$h class=${windowClass(w)}")
            }
    }
}
