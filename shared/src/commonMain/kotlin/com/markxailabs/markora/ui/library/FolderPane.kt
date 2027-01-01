package com.markxailabs.markora.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.db.FolderWithCount
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.library.FolderResult
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.QuietTextButton
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.TabularNumbers
import com.markxailabs.markora.ui.settings.glyphTag
import com.markxailabs.markora.ui.transcript.NOT_SAVED
import kotlinx.coroutines.launch

const val FOLDER_PANE_TAG = "folder-pane"
const val FOLDER_OVERFLOW_TAG = "folder-overflow"

/**
 * The folder drawer / column (UI-SPEC Folder drawer, D-23, E4). Smart views first ("All recordings", "Unfiled"),
 * then "Folders": name (ellipsized) + trailing Caption count; Plaud-mirrored folders add "Plaud" + the mic glyph and
 * have no overflow (sync owns them); local folders have Rename and Delete. "Add folder" ends the section. The current
 * view uses the SELECTED language (M3 pill + weight 600). Scrolls; stateless apart from its dialogs.
 */
@Composable
fun FolderPane(
    folders: List<FolderWithCount>,
    selected: FolderFilter,
    onSelect: (FolderFilter) -> Unit,
    onAdd: suspend (String) -> FolderResult,
    onRename: suspend (String, String) -> FolderResult,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<FolderWithCount?>(null) }
    Column(
        modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(Space.sm).testTag(FOLDER_PANE_TAG),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        ViewItem("All recordings", selected == FolderFilter.All) { onSelect(FolderFilter.All) }
        ViewItem("Unfiled", selected == FolderFilter.Unfiled) { onSelect(FolderFilter.Unfiled) }
        Text("Folders", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = Space.md, vertical = Space.sm))
        for (f in folders) {
            FolderItem(f, selected == FolderFilter.Id(f.id), { onSelect(FolderFilter.Id(f.id)) }, { renaming = f }, { onDelete(f.id) })
        }
        QuietButton(onClick = { adding = true }, label = "Add folder", modifier = Modifier.padding(horizontal = Space.md, vertical = Space.sm))
    }
    if (adding) {
        NameDialog("New folder", "Folder name", "", "Create folder", "Don't create folder", onDismiss = { adding = false }, onConfirm = onAdd)
    }
    renaming?.let { f ->
        NameDialog("Rename folder", "Folder name", f.name, "Rename folder", "Keep name", onDismiss = { renaming = null }) { onRename(f.id, it) }
    }
}

@Composable
private fun ViewItem(label: String, selected: Boolean, onClick: () -> Unit) = NavigationDrawerItem(
    label = { Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    selected = selected,
    onClick = onClick,
)

@Composable
private fun FolderItem(f: FolderWithCount, selected: Boolean, onClick: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val caption = MaterialTheme.typography.bodySmall.merge(TabularNumbers)
    NavigationDrawerItem(
        label = { Text(f.name, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        selected = selected,
        onClick = onClick,
        badge = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                if (f.sourceKind == "PLAUD") {
                    Icon(Glyphs.Mic, contentDescription = null, tint = c.onSurfaceVariant, modifier = Modifier.size(16.dp).testTag(glyphTag(Glyphs.Mic)))
                    Text("Plaud", style = caption, color = c.onSurfaceVariant)
                }
                Text(f.count.toString(), style = caption, color = c.onSurfaceVariant)
                if (f.sourceKind == "USER") FolderMenu(f.name, onRename, onDelete)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderMenu(name: String, onRename: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = { PlainTooltip { Text("Folder options") } },
            state = rememberTooltipState(),
        ) {
            IconButton(onClick = { open = true }, modifier = Modifier.testTag(FOLDER_OVERFLOW_TAG)) {
                Icon(Glyphs.MoreVert, contentDescription = "Options for $name")
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Rename") }, onClick = { open = false; onRename() })
            // Reversible (soft delete + Undo snackbar), so no confirm dialog (UI-SPEC Emphasis Map).
            DropdownMenuItem(text = { Text("Delete") }, onClick = { open = false; onDelete() })
        }
    }
}

/**
 * The one name dialog (UI-SPEC "Folder and title dialogs"): New folder, Rename folder, Rename recording, Rename speaker. What
 * [onConfirm] does not accept keeps the dialog open with an inline line ("Enter a name." / "A folder with this name already
 * exists." / that it was not saved), never a disabled button. [extra] sits under the field (Rename recording's "Use original
 * title"); [hint] is the line there while nothing is wrong, and says what an empty name does where one is accepted.
 */
@Composable
fun NameDialog(
    title: String,
    fieldLabel: String,
    initial: String,
    confirmLabel: String,
    dismissLabel: String,
    onDismiss: () -> Unit,
    extra: (@Composable () -> Unit)? = null,
    hint: String? = null,
    onConfirm: suspend (String) -> FolderResult,
) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) } // a second click while the first is answered does nothing (P4-WR-03)
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = null
                    },
                    label = { Text(fieldLabel) },
                    singleLine = true,
                    isError = error != null,
                    supportingText = (error ?: hint)?.let { line -> { Text(line) } },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                extra?.invoke()
            }
            LaunchedEffect(focus) { focus.requestFocus() }
        },
        dismissButton = { QuietTextButton(onClick = onDismiss, label = dismissLabel) },
        confirmButton = {
            QuietTextButton(
                onClick = {
                    if (!saving) {
                        saving = true
                        scope.launch {
                            error = when (onConfirm(text)) {
                                is FolderResult.Ok, FolderResult.NotEditable -> return@launch onDismiss() // stays saving: it is closing
                                FolderResult.EmptyName -> "Enter a name."
                                FolderResult.DuplicateName -> "A folder with this name already exists."
                                FolderResult.NotSaved -> NOT_SAVED
                            }
                            saving = false
                        }
                    }
                },
                label = confirmLabel,
            )
        },
    )
}
