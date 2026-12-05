package com.markxailabs.markora.desktop

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.markxailabs.markora.App
import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.CONSENT_VERSION
import com.markxailabs.markora.desktop.player.main as audioCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun main(args: Array<String>) {
    // D-21/D-32: the decode check through the packaged app's own launcher and runtime (jpackage strips bin/java).
    if (args.firstOrNull() == "--audio-check") return audioCheck(args.copyOfRange(1, args.size))
    val dir = ConsentMarker.dataDir()
    val accepted = ConsentMarker.isAccepted(dir) // decided before the first composition (C-03)
    if (!accepted) println("markora CONSENT_SHOWN v$CONSENT_VERSION")

    application {
        var consentAccepted by remember { mutableStateOf(accepted) }
        var status by remember { mutableStateOf("") }
        val canDrop by rememberUpdatedState(consentAccepted) // drops are refused until consent (D-26)
        val scope = rememberCoroutineScope()
        val dropTarget = remember {
            object : DragAndDropTarget {
                @OptIn(ExperimentalComposeUiApi::class) // only dragData() is experimental (C7)
                override fun onDrop(event: DragAndDropEvent): Boolean {
                    if (!canDrop) return false
                    val uris = (event.dragData() as? DragData.FilesList)?.readFiles() ?: return false
                    scope.launch {
                        for (uri in uris) status = withContext(Dispatchers.IO) { importDropped(uri, dir.resolve("import")) }
                    }
                    return true
                }
            }
        }
        Window(onCloseRequest = ::exitApplication, title = AppConfig.APP_NAME) {
            Box(Modifier.fillMaxSize().dragAndDropTarget(shouldStartDragAndDrop = { canDrop }, target = dropTarget)) {
                App(
                    consentAccepted = consentAccepted,
                    onAccept = {
                        ConsentMarker.accept(dir)
                        consentAccepted = true
                    },
                    content = {
                        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(AppConfig.APP_NAME, style = MaterialTheme.typography.headlineMedium)
                            if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
                        }
                    },
                )
            }
        }
    }
}

/** Imports one dropped URI; logs the C-03 line (never the file name) and returns the status text. */
private fun importDropped(uri: String, importDir: java.nio.file.Path): String = try {
    val src = pathFromDropUri(uri)
    val r = importFile(src, importDir)
    println("markora IMPORT_OK mime=${r.mime} bytes=${r.bytes} sha256=${r.sha256}")
    "Imported ${src.fileName}: ${r.bytes} bytes, SHA-256 ${r.sha256}"
} catch (e: Exception) {
    System.err.println("markora IMPORT_FAILED reason=${e.javaClass.simpleName}")
    "Import failed (${e.javaClass.simpleName})"
}
