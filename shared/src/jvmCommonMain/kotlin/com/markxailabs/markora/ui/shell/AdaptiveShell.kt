package com.markxailabs.markora.ui.shell

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.rememberCoroutineScope
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.ui.library.FolderPane
import kotlinx.coroutines.launch
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldValue
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.markxailabs.markora.app.LibraryController
import com.markxailabs.markora.app.LibraryRoute
import com.markxailabs.markora.app.RecordingRoute
import com.markxailabs.markora.app.SettingsController
import com.markxailabs.markora.app.SettingsRoute
import com.markxailabs.markora.player.Player
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.detail.DetailActions
import com.markxailabs.markora.ui.detail.RecordingDetail
import com.markxailabs.markora.ui.library.DateText
import com.markxailabs.markora.ui.library.LibraryActions
import com.markxailabs.markora.ui.library.LibraryScreen
import com.markxailabs.markora.ui.library.LibraryUiState
import com.markxailabs.markora.ui.library.LocalDateText
import com.markxailabs.markora.ui.settings.AccountState
import com.markxailabs.markora.ui.settings.SettingsScreen
import com.markxailabs.markora.ui.settings.glyphTag
import com.markxailabs.markora.ui.transcript.TranscriptActions
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.vault.VaultState
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first

const val LIST_PANE_TAG = "list-pane"
const val DETAIL_PANE_TAG = "detail-pane"
const val FOLDER_COLUMN_TAG = "folder-column"

/** UI-SPEC assumption 5 / D-25: two panes from 600 dp (the Fold inner screen), one below. */
fun isTwoPane(info: WindowAdaptiveInfo): Boolean = info.windowSizeClass.isWidthAtLeastBreakpoint(600)

/** UI-SPEC assumption 6: the folder column is permanent from 1200 dp (a wide Mac window); a drawer below. */
fun hasFolderColumn(info: WindowAdaptiveInfo): Boolean = info.windowSizeClass.isWidthAtLeastBreakpoint(1200)

const val FOLDER_COLUMN_WIDTH_DP = 240

/** System zone and locale, 12/24 h from the locale (UI-SPEC Row). Read once per composition of the shell. */
object SystemDateText : DateText {
    private fun zone() = ZoneId.systemDefault()
    private val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    private val date = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
    private val chipDay = DateTimeFormatter.ofPattern("d MMM yyyy")

    override fun time(ms: Long): String = time.format(Instant.ofEpochMilli(ms).atZone(zone()))
    override fun dateTime(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone()).let { "${date.format(it)}, ${time.format(it)}" }
    override fun day(epochDay: Long): String = chipDay.format(LocalDate.ofEpochDay(epochDay))
}

/**
 * The app shell (C-13, D-25): a navigation suite (bottom bar on compact, rail from 600 dp; Library and
 * Settings, the selected one with its filled glyph and weight 600) around a type-safe NavHost, and the library
 * as a list-detail scaffold (two panes from 600 dp, list 360 dp; one pane below, the detail covering the list
 * with Back). It takes controllers, never the AppGraph, and owns the one [Player] it gets from [newPlayer]
 * (closed when the shell leaves composition); no ViewModel or Activity holds an engine (D-29).
 * [windowAdaptiveInfo] is injectable so tests render any width. Each emission of [openSettings] navigates to
 * Settings, each of [openRecording] to a recording and its moment (actions from outside the window's own navigation).
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun AdaptiveShell(
    library: LibraryController,
    settings: SettingsController,
    newPlayer: () -> Player,
    onImportRequest: () -> Unit = {},
    // V2 breakpoints: the default (V1) tops out at 840 dp, so the 1200 dp folder column would never appear.
    windowAdaptiveInfo: WindowAdaptiveInfo = currentWindowAdaptiveInfoV2(),
    openSettings: Flow<Unit> = emptyFlow(),
    openRecording: Flow<RecordingRoute> = emptyFlow(),
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val onSettings = entry?.destination?.hasRoute<SettingsRoute>() == true
    val twoPane = isTwoPane(windowAdaptiveInfo)

    // Above the NavHost: a destination leaves composition when another opens, and Settings must not stop playback (P3-WR-20).
    val player = remember { newPlayer().also(library::attach) }
    DisposableEffect(player) { onDispose { player.close() } }
    // The last speed survives a restart (UI-SPEC assumption 12); both engines keep it across loads.
    LaunchedEffect(player) {
        val saved = library.playbackSpeed.value
        if (player.state.value.speed != saved) player.setSpeed(saved)
        // The saved value, "off" too, and then each change: Android's service keeps the last one it was sent (03-10).
        library.skipSilence.collect(player::setSkipSilence)
    }

    fun goTo(route: Any) = nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    // A host request to show Settings (the Mac tray's "Plaud sign-in expired. Reconnect…", UI-SPEC E8).
    LaunchedEffect(openSettings) { openSettings.collect { goTo(SettingsRoute) } }
    // Not goTo: its restoreState would bring back the recording of the route before, with the old moment.
    LaunchedEffect(openRecording) {
        openRecording.collect { route -> nav.navigate(route) { popUpTo(nav.graph.findStartDestination().id) } }
    }

    CompositionLocalProvider(LocalDateText provides SystemDateText) {
        NavigationSuiteScaffold(
            navigationSuiteItems = {
                item(
                    selected = !onSettings,
                    onClick = { goTo(LibraryRoute) },
                    icon = { NavGlyph(if (!onSettings) Glyphs.LibraryMusicFilled else Glyphs.LibraryMusic) },
                    label = { Text("Library", fontWeight = if (!onSettings) FontWeight.SemiBold else FontWeight.Normal) },
                )
                item(
                    selected = onSettings,
                    onClick = { goTo(SettingsRoute) },
                    icon = { NavGlyph(if (onSettings) Glyphs.SettingsFilled else Glyphs.Settings) },
                    label = { Text("Settings", fontWeight = if (onSettings) FontWeight.SemiBold else FontWeight.Normal) },
                )
            },
            modifier = Modifier.transcriptKeys(settings.state.collectAsState().value.isMac) {
                library.transcript?.takeIf { !onSettings && it.ui.value is TranscriptUi.Loaded }?.actions
            },
            layoutType = if (twoPane) NavigationSuiteType.NavigationRail else NavigationSuiteType.NavigationBar,
        ) {
            NavHost(nav, startDestination = LibraryRoute) {
                composable<LibraryRoute> { LibraryPanes(library, settings, player, onImportRequest, windowAdaptiveInfo) { goTo(SettingsRoute) } }
                composable<RecordingRoute> { e ->
                    // Once per request: coming back from Settings must not undo what the user opened or played since.
                    var opened by rememberSaveable { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        if (opened) return@LaunchedEffect
                        val (id, atMs) = e.toRoute<RecordingRoute>()
                        library.select(id)
                        if (atMs != null) {
                            library.rows.first { rows -> rows.any { it.id == id } } // a cold start has not read the library yet
                            library.goTo(id, player, atMs)
                        }
                        opened = true
                    }
                    LibraryPanes(library, settings, player, onImportRequest, windowAdaptiveInfo) { goTo(SettingsRoute) }
                }
                composable<SettingsRoute> {
                    val state by settings.state.collectAsState()
                    SettingsScreen(state, settings.actions)
                }
            }
        }
    }
}

/**
 * UI-SPEC "Keyboard and pointer (Mac)": Cmd+F and Cmd+Z, with Ctrl where it is no Mac, for the transcript that is [open]. A text
 * field that has the focus takes its own undo before. No act that spends may get a key here.
 *
 * Compose gives a key to what has the focus and to what is around that, so to nothing here while nothing has it, as after a field
 * is gone. Then the shell takes it. Nobody sees or hears that, and it is no stop for Tab while something inside has the focus.
 */
@Composable
private fun Modifier.transcriptKeys(isMac: Boolean, open: () -> TranscriptActions?): Modifier {
    val self = remember { FocusRequester() }
    var somewhere by remember { mutableStateOf(false) }
    var inside by remember { mutableStateOf(false) }
    val window = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(somewhere, window) { if (window && !somewhere) self.requestFocus() }
    return onKeyEvent { e ->
        val (command, other) = if (isMac) e.isMetaPressed to e.isCtrlPressed else e.isCtrlPressed to e.isMetaPressed
        val actions = if (e.type == KeyEventType.KeyDown && command && !other && !e.isShiftPressed && !e.isAltPressed) open() else null
        val act = when (e.key) {
            Key.F -> actions?.onFind
            Key.Z -> actions?.takeIf { it.canUndo.value }?.let { it::undoLast }
            else -> null
        }
        act?.invoke()
        act != null
    }.focusRequester(self).onFocusChanged {
        somewhere = it.hasFocus
        inside = it.hasFocus && !it.isFocused
    }.focusProperties { canFocus = !inside }.focusTarget()
}

@Composable
private fun NavGlyph(g: androidx.compose.ui.graphics.vector.ImageVector) =
    Icon(g, contentDescription = null, modifier = Modifier.testTag(glyphTag(g)))

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun LibraryPanes(
    library: LibraryController,
    settings: SettingsController,
    player: Player,
    onImportRequest: () -> Unit,
    info: WindowAdaptiveInfo,
    onShowSyncDetails: () -> Unit,
) {
    val rows by library.rows.collectAsState()
    val visible by library.visible.collectAsState()
    val alerts by library.alerts.collectAsState()
    val account by settings.state.collectAsState()
    val selectedId by library.selected.collectAsState()
    val syncing by library.syncing.collectAsState()
    val empty by library.empty.collectAsState()
    val lastSynced by library.lastSyncedAtMs.collectAsState()
    val query by library.query.collectAsState()
    val calendarOpen by library.calendarOpen.collectAsState()
    val twoPane = isTwoPane(info)
    val engine = library.engine
    var month by remember { mutableStateOf(YearMonth.from(engine.today())) }
    // Counts come from the same Room Flow as the list (E2-loading): no separate query, no spinner.
    val day by library.day.collectAsState()
    val grid = remember(rows, month, query.dayEpoch, day) { engine.monthGrid(month, engine.countsByDay(rows), query.dayEpoch) }
    val selected = rows.firstOrNull { it.id == selectedId }
    val folders by library.folders.collectAsState()
    val column = hasFolderColumn(info)
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val title = when (val f = query.folder) {
        FolderFilter.All -> "All recordings"
        FolderFilter.Unfiled -> "Unfiled"
        is FolderFilter.Id -> folders.firstOrNull { it.id == f.id }?.name ?: "All recordings"
    }

    // The player's state goes to the detail as a flow: read here, its position would draw both panes again many times a second (T-18).
    val loadedId by library.loadedId.collectAsState()
    val speed by library.playbackSpeed.collectAsState()
    val transcript = library.transcript
    val transcriptUi = transcript?.ui?.collectAsState()?.value ?: TranscriptUi.Empty
    val transcriptCard = transcript?.card?.collectAsState()?.value
    val currentLine = transcript?.currentLine?.collectAsState()?.value
    // A recording that is not the loaded one shows a fresh bar, not the previous recording's position.
    val fresh = remember(selected?.id, selected?.durationMs, speed) {
        MutableStateFlow(PlayerState(PlayerStatus.IDLE, 0, selected?.durationMs, speed, null))
    }
    val id = selected?.id
    val skipSilence by library.skipSilence.collectAsState()
    val detailActions = remember(library, player, id, loadedId, skipSilence) {
        DetailActions(
            onPlayPause = {
                when {
                    id == null -> Unit
                    id != loadedId -> library.play(id, player)
                    player.state.value.status == PlayerStatus.PLAYING -> player.pause()
                    else -> player.play()
                }
            },
            onSeek = player::seekTo,
            onSkip = player::skipBy,
            onSpeed = {
                player.setSpeed(it)
                library.setPlaybackSpeed(it)
            },
            skipSilence = skipSilence,
            onSkipSilence = library::setSkipSilence,
            onRetryDownload = library::retryDownload,
            onRetryPlayback = { if (id != null) library.play(id, player) },
            onRename = { t -> if (id != null) library.renameRecording(id, t) },
            onUseOriginalTitle = { if (id != null) library.useOriginalTitle(id) },
            onMove = { folder -> if (id != null) library.moveRecording(id, folder) },
            onAddFolder = library::createFolder,
            onFileDetails = if (id == null) null else ({ library.fileDetails(id) }),
            onOpenSettings = onShowSyncDetails,
        )
    }

    val showDetail = selectedId != null
    // Single pane: system Back (and the detail's Back arrow) returns to the list (UI-SPEC Shell).
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = !twoPane && showDetail,
        onBackCompleted = { library.select(null) },
    )

    val base = calculatePaneScaffoldDirective(info)
    val directive = if (twoPane) {
        base.copy(maxHorizontalPartitions = 2, defaultPanePreferredWidth = 360.dp)
    } else {
        base.copy(maxHorizontalPartitions = 1)
    }
    val expanded = PaneAdaptedValue.Expanded
    val hidden = PaneAdaptedValue.Hidden
    val value = when {
        twoPane -> ThreePaneScaffoldValue(primary = expanded, secondary = expanded, tertiary = hidden)
        showDetail -> ThreePaneScaffoldValue(primary = expanded, secondary = hidden, tertiary = hidden)
        else -> ThreePaneScaffoldValue(primary = hidden, secondary = expanded, tertiary = hidden)
    }
    val listState = rememberLazyListState()

    // The folders and the panes stand in a row from 1200 dp and around a drawer below. They move between the two, so an edge that
    // is dragged over that width takes away no place in a text, no open dialog and no name being typed (SC-WR-03).
    val foldersNow by rememberUpdatedState<@Composable (Modifier) -> Unit> { m ->
        FolderPane(
            folders = folders,
            selected = query.folder,
            onSelect = { f ->
                library.setQuery(query.copy(folder = f))
                scope.launch { drawer.close() }
            },
            onAdd = library::createFolder,
            onRename = library::renameFolder,
            onDelete = { id -> scope.launch { library.deleteFolder(id) } },
            modifier = m,
        )
    }
    val panesNow by rememberUpdatedState<@Composable () -> Unit> {
        ListDetailPaneScaffold(
            directive = directive,
            value = value,
            listPane = {
                AnimatedPane(Modifier.testTag(LIST_PANE_TAG)) {
                    LibraryScreen(
                        state = LibraryUiState(
                            rows = visible.rows,
                            groups = visible.groups,
                            totalCount = rows.size,
                            safeCount = rows.count { it.vaultState == VaultState.SAFE || it.vaultState == VaultState.CANT_PLAY_HERE },
                            selectedId = if (twoPane) selectedId else null,
                            syncing = syncing,
                            empty = empty,
                            lastSyncedAtMs = lastSynced,
                            nowMs = System.currentTimeMillis(),
                            alerts = alerts,
                            title = title,
                            query = query,
                            calendar = grid,
                            calendarOpen = calendarOpen,
                        ),
                        actions = LibraryActions(
                            onOpen = library::select,
                            onRetry = library::retryDownload,
                            onImport = onImportRequest,
                            onSyncNow = library::syncNow,
                            // The empty state's "Connect Plaud" only while no account is connected (WINDOWS #9, Connect part).
                            onConnectPlaud = if (account.plaud.state == AccountState.NOT_CONNECTED) settings::connectPlaud else null,
                            onReconnectPlaud = settings::reconnectPlaud,
                            onReconnectDrive = settings::reconnectDrive,
                            onShowSyncDetails = onShowSyncDetails,
                            onShowAffected = library::showAffected,
                            onShowFailed = library::showFailed,
                            onOpenSettings = onShowSyncDetails,
                            onTryNow = library::tryNow,
                            onTranscribeAll = library::transcribeAll,
                            onNotNow = library::notNow,
                            onQuery = library::setQuery,
                            onClearFilters = { library.setQuery(query.cleared()) },
                            onReadAgain = library::tryReading,
                            onToggleCalendar = library::toggleCalendar,
                            onCalendarMonth = { d -> month = if (d == 0) YearMonth.from(engine.today()) else month.plusMonths(d.toLong()) },
                            onFolders = if (column) null else ({ scope.launch { drawer.open() } }),
                            onUndoFolderDelete = { token -> scope.launch { library.undoDeleteFolder(token) } },
                        ),
                        compact = !twoPane,
                        importNotices = library.importResults,
                        folderNotices = library.folderDeletes,
                        listState = listState,
                    )
                }
            },
            detailPane = {
                AnimatedPane(Modifier.testTag(DETAIL_PANE_TAG)) {
                    RecordingDetail(
                        row = selected,
                        player = if (id != null && id == loadedId) player.state else fresh,
                        actions = detailActions,
                        onBack = if (twoPane) null else ({ library.select(null) }),
                        folders = folders,
                        transcript = transcriptUi,
                        currentLine = currentLine,
                        transcriptActions = transcript?.actions ?: TranscriptActions(),
                        transcriptCard = transcriptCard,
                    )
                }
            },
        )
    }
    val folderPane = remember { movableContentOf { m: Modifier -> foldersNow(m) } }
    val panes = remember { movableContentOf { panesNow() } }
    if (column) {
        Row {
            Surface(Modifier.width(FOLDER_COLUMN_WIDTH_DP.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                folderPane(Modifier.fillMaxWidth().testTag(FOLDER_COLUMN_TAG))
            }
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            panes()
        }
    } else {
        // Swipe only closes it: an edge swipe must not fight the list or system Back.
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = drawer.isOpen,
            drawerContent = { ModalDrawerSheet { folderPane(Modifier) } },
        ) { panes() }
    }
}
