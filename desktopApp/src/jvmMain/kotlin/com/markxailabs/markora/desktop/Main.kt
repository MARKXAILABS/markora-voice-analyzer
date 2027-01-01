package com.markxailabs.markora.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.markxailabs.markora.App
import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.CONSENT_VERSION
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.desktop.player.main as audioCheck
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.shell.AdaptiveShell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.awt.Desktop
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.desktop.AppReopenedListener
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** D-04: the background sync interval while the app runs, window shown or hidden in the tray. */
private val SYNC_INTERVAL = 30.minutes

/** D-16: how long a quit waits for an open correction to be stored. */
private val QUIT_WAIT = 3.seconds

fun main(args: Array<String>) {
    // D-21/D-32: the decode check through the packaged app's own launcher and runtime (jpackage strips bin/java).
    if (args.firstOrNull() == "--audio-check") return audioCheck(args.copyOfRange(1, args.size))
    // UI-SPEC "Mac specifics": the tray icon is a monochrome template image, drawn by macOS for a light or dark
    // menu bar. JDK 21's CTrayIcon reads this property once, so it is set before any AWT class loads.
    System.setProperty("apple.awt.enableTemplateImages", "true")
    AppLog.sink = { System.err.println(it) } // C-01 Mac sink: the operator run captures stderr
    val dir = ConsentMarker.dataDir()
    // T-14 / D-30: one process per vault, decided before anything else touches the data dir.
    val instance = SingleInstance.acquire(dir) ?: run {
        println("markora SECOND_INSTANCE")
        exitProcess(0)
    }
    val accepted = ConsentMarker.isAccepted(dir) // decided before the first composition (C-03)
    if (!accepted) println("markora CONSENT_SHOWN v$CONSENT_VERSION")
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val quitting = AtomicBoolean()

    application(exitProcessOnExit = false) {
        var consentAccepted by remember { mutableStateOf(accepted) }
        // ONE graph per process (C-02), built only once consent holds (D-26): nothing is opened before it.
        val host = remember(consentAccepted) {
            if (!consentAccepted) return@remember null
            val platform = DesktopPlatform(dir)
            platform to AppGraph.create(platform, appScope)
        }
        val graph = host?.second
        var windowVisible by remember { mutableStateOf(true) }
        var bringToFront by remember { mutableStateOf(0) }
        val settingsRequests = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
        fun showWindow() {
            windowVisible = true
            bringToFront++
        }

        LaunchedEffect(graph) {
            val g = graph ?: return@LaunchedEffect
            appScope.launch { g.wake(WakeReason.APP_OPEN) }
            appScope.syncTicker(SYNC_INTERVAL, g::wake) // keeps running while the window is hidden (D-04)
        }
        DisposableEffect(Unit) {
            // Clicking the Dock icon while the window is in the tray brings it back.
            val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop().takeIf { it.isSupported(Desktop.Action.APP_EVENT_REOPENED) } else null
            val listener = AppReopenedListener { showWindow() }
            desktop?.addAppEventListener(listener)
            onDispose { desktop?.removeAppEventListener(listener) }
        }

        if (host != null) {
            val (platform, g) = host
            DisposableEffect(g) {
                // Cmd+Q, the Dock's Quit and a logout ask AWT, never the tray. performQuit ends the process, as AWT does without a handler.
                val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop().takeIf { it.isSupported(Desktop.Action.APP_QUIT_HANDLER) } else null
                desktop?.setQuitHandler { _, response -> quit(g.transcript::flushDraft, appScope, quitting, response::performQuit) }
                onDispose { desktop?.setQuitHandler(null) }
            }
            val kinds by remember(g) {
                combine(g.library.alerts, platform.alertNotifier.kinds) { a, k -> a.mapTo(HashSet()) { it.kind } + k }
            }.collectAsState(emptySet())
            Tray(icon = rememberVectorPainter(Glyphs.Mic), tooltip = AppConfig.APP_NAME) {
                for (entry in trayMenu(AppConfig.APP_NAME, kinds)) {
                    Item(entry.label) {
                        when (entry.action) {
                            TrayAction.OpenWindow -> showWindow()
                            TrayAction.OpenSettings -> {
                                showWindow()
                                settingsRequests.tryEmit(Unit)
                            }
                            TrayAction.SyncNow -> g.library.syncNow()
                            TrayAction.Quit -> quit(g.transcript::flushDraft, appScope, quitting) { EventQueue.invokeLater { exitApplication() } }
                        }
                    }
                }
            }
        }

        Window(
            visible = windowVisible,
            onCloseRequest = { closeWindow(graph?.let { it.transcript::flushDraft }, appScope, hide = { windowVisible = false }, exit = ::exitApplication) },
            title = AppConfig.APP_NAME,
        ) {
            LaunchedEffect(bringToFront) { if (bringToFront > 0) window.toFront() }
            WindowSizeFact()
            // File › Import…, the toolbar Import button and drag-drop all reach the same shared importer (D-17, C-13).
            val openImport: () -> Unit = {
                graph?.let { g ->
                    val dialog = FileDialog(window, "Import", FileDialog.LOAD).apply {
                        isMultipleMode = true
                        isVisible = true // modal: returns once the user picks or cancels
                    }
                    val uris = dialog.files.map { it.toURI().toString() }
                    if (uris.isNotEmpty()) importBatchFor(uris).let { (sources, refused) -> g.library.import(sources, refused) }
                }
            }
            if (graph != null) {
                val settingsUi by graph.settings.state.collectAsState()
                MenuBar {
                    Menu("File") {
                        Item("Import…", shortcut = KeyShortcut(Key.O, meta = true), onClick = openImport)
                        Item("Sync Now", shortcut = KeyShortcut(Key.R, meta = true), onClick = graph.library::syncNow)
                        // UI-SPEC "Mac specifics" (DRIVE-BUILD: FALLBACK): only once a watched folder exists; opens it in Finder.
                        if (settingsUi.watchedFolder?.name != null) {
                            Item("Open Inbox Folder", onClick = { graph.prefs.watchedFolder?.let { openInFinder(it) } })
                        }
                    }
                }
            }
            App(
                consentAccepted = consentAccepted,
                onAccept = {
                    ConsentMarker.accept(dir)
                    consentAccepted = true
                },
                content = {
                    graph?.let { g ->
                        DropArea(onDrop = { uris -> importBatchFor(uris).let { (sources, refused) -> g.library.import(sources, refused) } }) {
                            AdaptiveShell(
                                g.library, g.settings, newPlayer = g.platform::newPlayer,
                                onImportRequest = openImport, openSettings = settingsRequests,
                            )
                        }
                    }
                },
            )
        }
    }
    instance.close() // also keeps the lock reachable for the whole run
    exitProcess(0)
}

/**
 * The only way out once a graph exists (D-16): an open correction is stored, for at most [QUIT_WAIT], then [scope] is cancelled,
 * which stops the timer, the sync and the jobs (the vault resumes next launch, D-07), then [exit]. It returns at once, so the
 * window never freezes. [once] belongs to the process: a second quit while the first still saves changes nothing.
 */
internal fun quit(flush: suspend () -> Unit, scope: CoroutineScope, once: AtomicBoolean, exit: () -> Unit) {
    if (!once.compareAndSet(false, true)) return
    val saving = scope.save(flush)
    scope.launch {
        withTimeoutOrNull(QUIT_WAIT) { saving.join() } // only the wait is cut short: a save that cannot be cancelled holds nothing up
        scope.cancel()
        exit()
    }
}

/**
 * The close button. D-04: it hides the window to the tray once the app runs, and a hidden editor is a left one, so its text is
 * stored (D-16); the window does not wait for that. Before consent ([flush] is null) there is nothing to keep running or to save.
 */
internal fun closeWindow(flush: (suspend () -> Unit)?, scope: CoroutineScope, hide: () -> Unit, exit: () -> Unit) {
    if (flush == null) return exit()
    scope.save(flush)
    hide()
}

/** A save that fails is logged by class name only, and never takes the app down or keeps it from ending. */
private fun CoroutineScope.save(flush: suspend () -> Unit): Job = launch {
    try {
        flush()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.event("transcript.flush", "outcome" to "FAILED", "error" to e::class.simpleName)
    }
}

/** Finder shows the folder; a folder that is gone (Drive for desktop not running) is logged by class name only. */
private fun openInFinder(dir: java.nio.file.Path) {
    try {
        Desktop.getDesktop().open(dir.toFile())
    } catch (e: Exception) {
        AppLog.event("menu.inbox", "open" to "FAILED", "error" to e::class.simpleName)
    }
}

/** Drag-drop anywhere in the window (D-17): files go to [onDrop]; the full-window overlay shows while a drag is inside. */
@OptIn(ExperimentalComposeUiApi::class) // only dragData() is experimental (C7)
@Composable
private fun DropArea(onDrop: (List<String>) -> Unit, content: @Composable () -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    val drop by rememberUpdatedState(onDrop)
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { dragging = true }
            override fun onExited(event: DragAndDropEvent) { dragging = false }
            override fun onEnded(event: DragAndDropEvent) { dragging = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                dragging = false
                val uris = (event.dragData() as? DragData.FilesList)?.readFiles() ?: return false
                drop(uris)
                return true
            }
        }
    }
    Box(Modifier.fillMaxSize().dragAndDropTarget(shouldStartDragAndDrop = { it.dragData() is DragData.FilesList }, target = target)) {
        content()
        if (dragging) DropOverlay()
    }
}

/** UI-SPEC "Mac specifics": `surface` at 92 %, a 2 dp dashed `outline` border inset 16 dp, two centred lines. */
@Composable
private fun DropOverlay() {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxSize().background(colors.surface.copy(alpha = 0.92f)).padding(16.dp).drawBehind {
            val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
            drawRect(colors.outline, style = Stroke(width = 2.dp.toPx(), pathEffect = dash))
        },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Drop audio files to import", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
            Text("m4a, mp3, wav, ogg, opus", style = MaterialTheme.typography.bodyMedium)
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
