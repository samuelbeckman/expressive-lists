@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.expressivelists

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.animation.*
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import android.graphics.drawable.ColorDrawable
import androidx.compose.ui.graphics.toArgb
import android.os.Bundle
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.core.view.WindowCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MetadataRepository.initialize(applicationContext)
        enableEdgeToEdge()
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        setContent { ListsApp() }
    }
}

@Composable
fun ListsApp() {
    val owner = if (BuildConfig.SHARED_CLOUD_CLIENT) rememberSharedLibraryOwner(LocalContext.current) else null
    key(owner) { ListsSession(owner) }
}

@Composable
private fun ListsSession(owner: String?) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val store = remember { LocalStore(context) }
    val initialLoad = remember { runCatching { store.load() } }
    var data by remember { mutableStateOf(initialLoad.getOrNull() ?: AppData(emptyList())) }
    var loadFailed by remember { mutableStateOf(initialLoad.isFailure) }
    var page by rememberSaveable { mutableStateOf("home") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var collapsedBrowserGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var navigationBusy by remember { mutableStateOf(false) }
    var queuedBack by remember { mutableStateOf(false) }
    var gestureBackActive by remember { mutableStateOf(false) }
    var predictiveCloudPreview by remember { mutableStateOf<PageRoute?>(null) }
    var skipPageTransition by remember { mutableStateOf(false) }
    var createdCardKey by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCardAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val screenStates = rememberSaveableStateHolder()
    var settingsCategory by rememberSaveable { mutableStateOf("Appearance") }
    val settingsSidebarScroll = rememberScrollState()
    val compactSettingsScroll = rememberScrollState()
    val homeGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val browserState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val undoState = remember {
        val key = "expressive_lists"
        androidx.lifecycle.ViewModelProvider(context as ComponentActivity)["undo-$key", UndoState::class.java]
    }
    var deletionUndo by undoState.pending
    val cardTitleWidths = remember { HashMap<String, Int>() }
    val panels = rememberSaveable(saver = PanelSaver) { PanelState() }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedCards by rememberSaveable { mutableStateOf(emptyList<String>()) }
    fun clearSelection() { selecting = false; selectedCards = emptyList() }
    fun toggleSelection(key: String) {
        selectedCards = if (key in selectedCards) selectedCards - key else selectedCards + key
        if (selectedCards.isEmpty()) selecting = false
    }
    var lastSelectionCount by remember { mutableIntStateOf(1) }
    SideEffect { if (selectedCards.isNotEmpty()) lastSelectionCount = selectedCards.size }
    fun afterPanel(action: () -> Unit) { pendingCardAction = action; panels.dismiss() }
    fun navigate(destination: String, listId: String? = null) {
        if (navigationBusy || panels.kind != null) return
        if (destination == page && listId == selectedId) return
        navigationBusy = true
        focus.clearFocus(force = true); keyboard?.hide()
        if (listId != selectedId) collapsedBrowserGroup = null
        page = destination; selectedId = listId
    }

    var newListGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingGroup = editingGroupId?.let { id -> data.groups.find { it.id == id } }
    var editingListId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingList = editingListId?.let { id -> data.lists.find { it.id == id } }
    var editingItemId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingItem = editingItemId?.let { id -> data.lists.firstNotNullOfOrNull { l -> l.entries.find { it.id == id } } }
    var editingParentListId by rememberSaveable { mutableStateOf<String?>(null) }
    val itemList = editingParentListId?.let { id -> data.lists.find { it.id == id } }
    var menuListId by rememberSaveable { mutableStateOf<String?>(null) }
    val menuList = menuListId?.let { id -> data.lists.find { it.id == id } }
    var info by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf<ImportFile?>(null) }
    var homeSearchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(page) { if (page.startsWith("group-")) page = "home"; if (page == "search") { page = "home"; homeSearchOpen = true } }
    var type by rememberSaveable { mutableStateOf("All") }
    var status by rememberSaveable { mutableStateOf("All") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val backupFeedback = remember { SnackbarHostState() }
    val dark = data.prefs.theme == "Dark" || (data.prefs.theme == "System" && isSystemInDarkTheme())
    val scheme = listsColors(context, data.prefs.colour, dark)
    DisposableEffect(scheme.background, dark) {
        val window = (context as Activity).window
        window.setBackgroundDrawable(ColorDrawable(scheme.background.toArgb()))
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        onDispose { }
    }
    fun save(next: AppData): Boolean {
        if (loadFailed) { info = "Your saved data could not be read. Import a valid backup before making changes so the existing file is preserved."; return false }
        return try { store.save(next); data = next; true } catch (e: Exception) { info = e.message ?: "Could not save your changes."; false }
    }
    val syncLocal by rememberUpdatedState(data)
    val syncBlocked by rememberUpdatedState(deletionUndo != null || loadFailed)
    val safeSyncRestore = (panels.kind == null || panels.kind == "account") && !navigationBusy && !gestureBackActive && !selecting && importing == null && !busy && info == null && pendingCardAction == null
    val syncSafe by rememberUpdatedState(safeSyncRestore)
    val syncRestore by rememberUpdatedState<(AppData) -> Boolean>({ next ->
        if (save(next)) {
            if (selectedId != null && next.lists.none { it.id == selectedId }) selectedId = null
            true
        } else false
    })
    val accountSync = remember { AutomaticSync(context, scope, { syncLocal }, { syncRestore(it) }, { syncBlocked }, { syncSafe }, owner) }
    BindAutomaticSync(accountSync, context)
    var lastRequestedData by remember { mutableStateOf(data) }
    LaunchedEffect(data) {
        if (data !== lastRequestedData) {
            lastRequestedData = data
            accountSync.request()
        }
    }
    var hadUndo by remember { mutableStateOf(deletionUndo != null) }
    LaunchedEffect(deletionUndo) {
        val active = deletionUndo != null
        if (hadUndo && !active) accountSync.request()
        hadUndo = active
    }
    LaunchedEffect(safeSyncRestore, accountSync.deferredRestore) {
        if (safeSyncRestore && accountSync.deferredRestore) accountSync.request()
    }
    LaunchedEffect(deletionUndo?.deadline) {
        val undo = deletionUndo ?: return@LaunchedEffect
        kotlinx.coroutines.delay((undo.deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        if (deletionUndo?.deadline == undo.deadline) deletionUndo = null
    }
    fun deleteWithUndo(next: AppData): Boolean {
        val before = data
        if (!save(next)) return false
        deletionUndo = DeletionUndo(before, next)
        return true
    }
    fun updateList(next: Collection): Boolean = save(data.copy(lists = data.lists.map { if (it.id == next.id) next.copy(updated = System.currentTimeMillis()) else it }))
    fun preferences(next: Preferences) { save(data.copy(prefs = next)) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val snapshot = data
            val result = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(Codec.encode(snapshot)) } } }
            busy = false
            backupFeedback.showSnackbar(
                BackupFeedback(
                    message = if (result.isSuccess) "Backup exported" else "Export failed. Please try another location.",
                    isError = result.isFailure,
                ),
            )
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching {
                context.contentResolver.openInputStream(uri)!!.bufferedReader().use { reader ->
                    val text = StringBuilder(); val buffer = CharArray(8192)
                    while (true) { val count = reader.read(buffer); if (count < 0) break; text.append(buffer, 0, count); require(text.length <= MAX_BACKUP_CHARS) { "Backup is too large (maximum 50 MB)." } }
                    ImportFile.decode(text.toString())
                }
            } }
            busy = false
            result.onSuccess { if (it.fromListy && loadFailed) info = "Recover your saved data from an Expressive Lists backup before adding Listy lists. Your current data has not changed." else importing = it }.onFailure { info = "Could not import this backup. ${it.message ?: "Invalid file."} Your current lists have not changed." }
        }
    }
    if (selectedCards.isNotEmpty()) {
        LaunchedEffect(data) {
            val valid = data.lists.mapTo(HashSet(data.lists.size + data.groups.size)) { listKey(it.id) }.apply {
                data.groups.forEach { add(groupKey(it.id)) }
            }
            selectedCards = selectedCards.filter { it in valid }
            if (selectedCards.isEmpty()) selecting = false
        }
    }
    val selected = selectedId?.let { id -> data.lists.find { it.id == id } }
    MaterialTheme(colorScheme = scheme, typography = listsTypography()) {
        val itemShared = remember { ItemSharedRegistry() }
        CompositionLocalProvider(LocalItemShared provides itemShared, LocalPanels provides panels, LocalCardTitleWidths provides cardTitleWidths) {
        // Remain opaque beneath fading/sliding pages and rounded predictive-back layers.
        BoxWithConstraints(Modifier.fillMaxSize().background(scheme.background)) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val safeInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
        val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
        val availableWidth = maxWidth - safeInsets.calculateLeftPadding(layoutDirection) -
            safeInsets.calculateRightPadding(layoutDirection)
        val adaptive = AdaptiveLayout((availableWidth - 48.dp).coerceAtMost(1440.dp).value, density.fontScale)
        val wideOverview = adaptive.overviewColumns == 2
        val wideSettings = AdaptiveLayout((availableWidth - 32.dp).coerceAtMost(1440.dp).value, density.fontScale)
        // Both route layers can draw the sidebar during the detail transition.
        val cloudSidebarSelection = animateFloatAsState(
            if (wideSettings.settings && page == "cloud-sync") 1f else 0f,
            settingsSelectionMotion(), label = "Cloud sync sidebar selection",
        )
        val addAlignment = if (wideOverview) Alignment.BottomEnd else Alignment.BottomCenter
        val addEndPadding = if (wideOverview) 24.dp + safeInsets.calculateRightPadding(layoutDirection) else 0.dp
        val route = PageRoute(page, selectedId)
        val pageTransition = updateTransition(route, label = "pageNavigation")
        val transitionBusy = pageTransition.currentState != pageTransition.targetState || pageTransition.isRunning
        SideEffect { navigationBusy = transitionBusy }
        LaunchedEffect(route, gestureBackActive) {
            if (!gestureBackActive) {
                withFrameNanos { }
                skipPageTransition = false
            }
        }
        BackHandler(navigationBusy && panels.popupCount == 0) { if (route.depth > 0) queuedBack = true }
        LaunchedEffect(navigationBusy, queuedBack) {
            if (!navigationBusy && queuedBack) {
                queuedBack = false
                if (route.depth > 0) navigate(route.parent.page, route.parent.listId)
            }
        }
        val renderPage: @Composable (PageRoute) -> Unit = { displayedRoute ->
        val displayedPage = displayedRoute.page
        val archivedView = displayedPage == "archived"
        val searching = displayedPage == "home" && homeSearchOpen
        val homeListState = androidx.compose.foundation.lazy.rememberLazyListState()
        val searchListState = androidx.compose.foundation.lazy.rememberLazyListState()
        var lastSearchQuery by rememberSaveable { mutableStateOf(query) }
        LaunchedEffect(query) { if (searching && lastSearchQuery != query) searchListState.scrollToItem(0); lastSearchQuery = query }
        val snapshot = remember(displayedRoute.listId) { data.lists.find { it.id == displayedRoute.listId } }
        val selected = data.lists.find { it.id == displayedRoute.listId } ?: snapshot
        val isHome = displayedPage == "home" && selected == null
        val split = adaptive.split && displayedPage == "home" && selected != null
        val visible = remember(data, archivedView, displayedPage, type, status) {
            data.lists.filter { list ->
                list.visibleAt(null, archivedView, displayedPage == "home") &&
                    (type == "All" || list.kind.label == type) && when (status) {
                        "Completed" -> list.entries.isNotEmpty() && list.done == list.entries.size
                        "In Progress" -> list.entries.any { it.status == "In Progress" } || (list.done > 0 && list.done < list.entries.size)
                        else -> true
                    }
            }
        }
        val sorted = remember(visible, data.prefs.sort) {
            val ordered = when (data.prefs.sort) {
                "Name" -> visible.sortedBy { it.title.lowercase() }
                "Progress" -> visible.sortedByDescending { it.progress }
                "Year" -> visible.sortedByDescending { it.year ?: 0 }
                else -> visible.sortedByDescending { it.updated }
            }
            ordered.sortedByDescending { it.pinned }
        }
        val homeMatching = remember(sorted, archivedView) { sorted.filter { archivedView || it.groupId == null } }
        val homeGroups = remember(displayedPage, data, type, status, visible) {
            if (displayedPage == "home") {
                val visibleGroups = visible.mapNotNullTo(HashSet()) { it.groupId }
                data.groups.filter { (type == "All" && status == "All") || it.id in visibleGroups }
                    .sortedByDescending { it.pinned }
            } else emptyList()
        }
        val openListMenu: (Collection) -> Unit = { list ->
            menuListId = list.id
            panels.show("menu", "list-${list.id}")
        }
        val openGroupMenu: (ListGroup) -> Unit = { group ->
            editingGroupId = group.id
            panels.show("group-menu", "list-group-${group.id}")
        }
        val toggleGroup: (ListGroup) -> Unit = { group ->
            val expanded = data.prefs.expandedGroups
            preferences(data.prefs.copy(expandedGroups = if (group.id in expanded) expanded - group.id else expanded + group.id))
        }
        val isCloudSettings = displayedPage == "cloud-sync"
        val isSettings = displayedPage == "settings" || isCloudSettings
        val expandedSettings = isSettings && wideSettings.settings
        val edgeTreatment = if (expandedSettings) Modifier else Modifier.systemBarFalloffs(scheme.background)
        Surface(Modifier.fillMaxSize().then(edgeTreatment), color = scheme.background) {
            Box {
                if (expandedSettings) {
                    val leftInset = safeInsets.calculateLeftPadding(layoutDirection)
                    val rightInset = safeInsets.calculateRightPadding(layoutDirection)
                    val sidebarBackground = lerp(scheme.background, scheme.primary, .08f)
                    Canvas(Modifier.matchParentSize()) {
                        // Keep the seam aligned with the weighted panes even with asymmetric cutouts.
                        val middle = (size.width + leftInset.toPx() - rightInset.toPx()) / 2
                        if (layoutDirection == LayoutDirection.Ltr) {
                            drawRect(sidebarBackground, size = Size(middle, size.height))
                        } else {
                            drawRect(sidebarBackground, topLeft = Offset(middle, 0f), size = Size(size.width - middle, size.height))
                        }
                    }
                }
                Scaffold(contentWindowInsets = WindowInsets(0), containerColor = Color.Transparent) { padding ->
                    Column(Modifier.padding(padding).padding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()).padding(top = if (isSettings || isHome) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()).widthIn(max = if (wideOverview || split || isSettings && wideSettings.settings) 1440.dp else 720.dp).fillMaxSize().align(Alignment.TopCenter).padding(horizontal = if (isSettings) 16.dp else 24.dp)) {
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (loadFailed) Text("Saved data needs recovery. Import a backup in Settings.", color = scheme.error)
                        when {
                            isSettings -> SettingsScreen(data.prefs, onBack = { navigate(if (isCloudSettings) "settings" else "home") }, onChange = ::preferences,
                                onExport = { exporter.launch("Expressive-Lists-backup.json") }, onImport = { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, onInfo = { info = it }, accountSync = accountSync, onCloudSync = { navigate("cloud-sync") }, adaptive = wideSettings, category = settingsCategory, onCategory = { settingsCategory = it },
                                sidebarScroll = settingsSidebarScroll, settingsScroll = compactSettingsScroll,
                                cloudSidebarActive = page == "cloud-sync", cloudSidebarSelection = cloudSidebarSelection,
                                cloudDetail = if (isCloudSettings) ({ embedded ->
                                    CloudSyncBillingPanel(accountSync, { navigate("settings") }, embedded, data)
                                }) else null)
                            selected != null -> {
                                val detailLayout = if (displayedPage == "home") adaptive else AdaptiveLayout(0f, density.fontScale)
                                val addItem = {
                                    editingParentListId = selected.id
                                    editingItemId = null
                                    panels.show("item", "floating-add")
                                }
                                if (split) {
                                    HomeHeader(
                                        onFiltersOpen = { panels.show("filters", "filters") },
                                        onSearch = { query = ""; homeSearchOpen = true; navigate("home") },
                                        onSettings = { navigate("settings") },
                                        wide = true,
                                    )
                                }
                                AdaptiveListLayout(detailLayout, browser = {
                                    val browseLists = if (selected.groupId == null && homeMatching.none { it.id == selected.id }) homeMatching + selected else homeMatching
                                    val browseGroups = (homeGroups + data.groups.filter { it.id == selected.groupId }).distinctBy { it.id }
                                    val browseSorted = if (sorted.none { it.id == selected.id }) sorted + selected else sorted
                                    val browsePrefs = selected.groupId?.let { id ->
                                        val expanded = data.prefs.expandedGroups
                                        data.prefs.copy(expandedGroups = if (id == collapsedBrowserGroup) expanded - id else (expanded + id).distinct())
                                    } ?: data.prefs
                                    Box(Modifier.weight(1f)) {
                                        HomeCards(
                                            browseLists, browseGroups, browseSorted, data.copy(prefs = browsePrefs), dark,
                                            createdCardKey, { createdCardKey = null }, {}, 0.dp, {}, { navigate("archived") },
                                            browserState, { navigate("home", it.id) }, openListMenu, openGroupMenu,
                                            { group ->
                                                if (group.id == selected.groupId) {
                                                    collapsedBrowserGroup = if (collapsedBrowserGroup == group.id) null else group.id
                                                } else toggleGroup(group)
                                            },
                                            browser = true, activeListId = selected.id,
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { editingListId = null; newListGroupId = null; panels.show("list", "browser-new-list") },
                                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp)
                                            .panelSource("browser-new-list"),
                                    ) {
                                        Icon(Icons.Outlined.Add, null)
                                        Spacer(Modifier.width(8.dp))
                                        Text("New list")
                                    }
                                }, detail = {
                                    val detailAlpha = remember { androidx.compose.animation.core.Animatable(1f) }
                                    LaunchedEffect(selected.id) {
                                        if (split) {
                                            detailAlpha.snapTo(.72f)
                                            detailAlpha.animateTo(1f, tween(220))
                                        }
                                    }
                                    Box(Modifier.fillMaxSize()) {
                                        Column(Modifier.graphicsLayer { alpha = if (split) detailAlpha.value else 1f }) {
                                            DetailScreen(selected, data.prefs.showProgress, dark,
                                                !split && data.prefs.grid && selected.groupId == null,
                                                onBack = { navigate(displayedPage) },
                                                onEdit = { menuListId = selected.id; panels.show("menu", "detail-menu") },
                                                onAdd = addItem,
                                                onEntry = { editingParentListId = selected.id; editingItemId = it.id; panels.show("item", "entry-${it.id}") },
                                                onToggle = { updateList(selected.toggleEntry(it.id)) },
                                                wide = split, groupName = data.groups.find { it.id == selected.groupId }?.title,
                                            )
                                        }
                                        if (split && deletionUndo == null) {
                                            Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(bottom = 16.dp)) {
                                                FloatingAddButton("Add item", addItem)
                                            }
                                        }
                                    }
                                })
                            }
                            else -> {
                                val headerInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + if (wideOverview) 64.dp else 96.dp
                                val filterChipsRow: @Composable () -> Unit = {
                                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Choice(type, listOf("All") + Kind.entries.map { it.label }, { type = it }, "Type")
                                        Choice(data.prefs.sort, sorts, { preferences(data.prefs.copy(sort = it)) }, "Sort")
                                        if (status != "All") AssistChip(onClick = { panels.show("filters", "search-filters") }, label = { Text(status) }, modifier = Modifier.panelSource("search-filters"))
                                    }
                                }
                                val chrome: @Composable () -> Unit = { Column {
                                if (displayedPage == "home") {
                                    AnimatedContent(selecting, modifier = Modifier.fillMaxWidth(), label = "selectionToolbar", transitionSpec = {
                                        (fadeIn(tween(220, delayMillis = 60)) + slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it / 8 }) togetherWith
                                            (fadeOut(tween(140)) + slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { -it / 8 })
                                    }) { batch ->
                                    if (batch) BatchToolbar(if (selectedCards.isEmpty()) lastSelectionCount else selectedCards.size, ::clearSelection,
                                        { if (selecting) panels.show("batch-move", "batch-move") }, { if (selecting) panels.show("batch-delete", "batch-delete") }, { if (save(data.pinCards(selectedCards.toSet()))) clearSelection() })
                                    else HomeHeader(
                                        onFiltersOpen = { panels.show("filters", "filters") },
                                        onSearch = { query = ""; homeSearchOpen = true },
                                        onSettings = { navigate("settings") },
                                        wide = wideOverview,
                                    )
                                    }
                                }
                                if (archivedView) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton({ navigate("home") }) { Icon(Icons.Outlined.ArrowBack, "Back to My Lists") }
                                        Text("Archived", style = MaterialTheme.typography.headlineLarge)
                                    }
                                }
                                AnimatedVisibility(type != "All" || status != "All", enter = expandVertically(tween(300)) + fadeIn(tween(250)), exit = shrinkVertically(tween(300)) + fadeOut(tween(200))) {
                                    filterChipsRow()
                                }
                                } }
                                run {
                                    val searchMatching = remember(sorted, query) {
                                        sorted.filter { query.isBlank() || it.title.contains(query, true) || it.entries.any { e -> e.title.contains(query, true) || e.notes.contains(query, true) } }
                                    }
                                    val searchGroups = remember(displayedPage, data, query, type, status, visible) {
                                        if (displayedPage == "home") data.groups.filter { g -> (query.isBlank() || g.title.contains(query, true)) && (type == "All" && status == "All" || data.groupLists(g.id).any { l -> visible.any { it.id == l.id } }) }.sortedByDescending { it.pinned } else emptyList()
                                    }
                                    val selection = remember(displayedPage, selecting, selectedCards) {
                                        if (displayedPage == "home") CardSelection(selecting, selectedCards.toSet(),
                                            ::toggleSelection,
                                            { key -> focus.clearFocus(force = true); keyboard?.hide(); selecting = true; selectedCards = listOf(key) }) else null
                                    }
                                    CompositionLocalProvider(LocalCardSelection provides selection) {
                                    if (isHome) {
                                        // Keep HomeCards and HomeSearchOverlay mounted across search open/close for fluid morphing.
                                        HomeSearchOverlay(
                                            open = homeSearchOpen,
                                            predictiveBackEnabled = displayedRoute == route && !navigationBusy &&
                                                panels.kind == null && panels.popupCount == 0 && info == null && importing == null,
                                            onGestureActiveChanged = { gestureBackActive = it },
                                            query = query,
                                            onQuery = { query = it },
                                            onClose = { homeSearchOpen = false; focus.clearFocus(force = true); keyboard?.hide() },
                                            backgroundColor = scheme.background,
                                            modifier = Modifier.weight(1f),
                                            results = {
                                                filterChipsRow()
                                                if (searchMatching.isEmpty() && searchGroups.isEmpty()) {
                                                    EmptyState(Icons.Outlined.Checklist, if (data.lists.isEmpty()) "A little space for everything" else "No lists found", if (data.lists.isEmpty()) "Books to read. Places to go. Ideas to keep.\nCreate your first list with the + button." else "Try another search or change your filters.", if (data.lists.isEmpty()) "Try sample lists" else null) { save(demoData().copy(prefs = data.prefs, groups = data.groups)) }
                                                } else {
                                                    val searchScrolled by remember(searchListState) { derivedStateOf { searchListState.firstVisibleItemIndex > 0 || searchListState.firstVisibleItemScrollOffset > 0 } }
                                                    LazyColumn(
                                                        modifier = Modifier.weight(1f).cardScrollFalloff(scheme.background, searchScrolled),
                                                        state = searchListState,
                                                        contentPadding = PaddingValues(top = 8.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 136.dp),
                                                    ) {
                                                        items(searchGroups, key = { "group-" + it.id }) { g ->
                                                            Box(Modifier.padding(bottom = 16.dp).animateItem()) {
                                                                GroupCard(g, data.groupLists(g.id), {
                                                                    preferences(data.prefs.copy(expandedGroups = (data.prefs.expandedGroups + g.id).distinct()))
                                                                    homeSearchOpen = false
                                                                }, { editingGroupId = g.id; panels.show("group-menu", "list-group-" + g.id) })
                                                            }
                                                        }
                                                        searchMatching.forEach { l ->
                                                            val matchingEntries = if (query.isBlank()) emptyList() else l.matchingEntries(query)
                                                            item(key = "search-list-${l.id}", contentType = "list") {
                                                                Column(Modifier.animateItem().padding(bottom = if (matchingEntries.isEmpty()) 16.dp else 0.dp)) {
                                                                    Text((data.groups.find { it.id == l.groupId }?.title ?: "My Lists") + " · " + l.title, style = MaterialTheme.typography.labelMedium)
                                                                    ListCard(l, data.prefs.showProgress, dark, false, { navigate(displayedPage, l.id) }, { menuListId = l.id; panels.show("menu", "list-${l.id}") })
                                                                }
                                                            }
                                                            items(matchingEntries, key = { "search-entry-${l.id.length}-${l.id}${it.id}" }, contentType = { "entry" }) { e ->
                                                                EntryRow(e, l.kind, {
                                                                    if (!selecting) {
                                                                        editingParentListId = l.id
                                                                        editingItemId = e.id
                                                                        panels.show("item", "entry-${e.id}")
                                                                    }
                                                                }, { if (!selecting) updateList(l.toggleEntry(e.id)) },
                                                                    Modifier.animateItem().padding(bottom = if (e.id == matchingEntries.last().id) 16.dp else 0.dp))
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                        ) {
                                            Box(Modifier.fillMaxSize()) {
                                                HomeCards(homeMatching, homeGroups, sorted, data, dark, createdCardKey, { createdCardKey = null },
                                                    onSamples = { save(demoData().copy(prefs = data.prefs, groups = data.groups)) },
                                                    state = homeGridState, headerInset = headerInset, header = { if (!selecting) chrome() else Spacer(Modifier.height(96.dp)) }, onArchive = { navigate("archived") },
                                                    onList = { navigate("home", it.id) },
                                                    onListEdit = { menuListId = it.id; panels.show("menu", "list-${it.id}") },
                                                    onGroupEdit = { editingGroupId = it.id; panels.show("group-menu", "list-group-${it.id}") },
                                                    onToggle = toggleGroup, wide = wideOverview)
                                                androidx.compose.animation.AnimatedVisibility(selecting, modifier = Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(180)) + slideInVertically { -it / 4 }, exit = fadeOut(tween(140))) {
                                                    val toolbarScrim = remember(scheme.background) {
                                                        Brush.verticalGradient(
                                                            0.00f to scheme.background.copy(alpha = .86f),
                                                            0.52f to scheme.background.copy(alpha = .72f),
                                                            0.76f to scheme.background.copy(alpha = .32f),
                                                            0.91f to scheme.background.copy(alpha = .08f),
                                                            1.00f to Color.Transparent,
                                                        )
                                                    }
                                                    Column(Modifier.fillMaxWidth().background(toolbarScrim).statusBarsPadding().padding(bottom = 16.dp)) {
                                                        BatchToolbar(if (selectedCards.isEmpty()) lastSelectionCount else selectedCards.size, ::clearSelection,
                                                            { panels.show("batch-move", "batch-move") }, { panels.show("batch-delete", "batch-delete") }, { if (save(data.pinCards(selectedCards.toSet()))) clearSelection() })
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                    chrome()
                                    if (homeMatching.isEmpty()) {
                                        EmptyState(Icons.Outlined.Checklist, if (data.lists.isEmpty()) "A little space for everything" else "No lists found", if (data.lists.isEmpty()) "Books to read. Places to go. Ideas to keep.\nCreate your first list with the + button." else "Try another search or change your filters.", if (data.lists.isEmpty() && !archivedView) "Try sample lists" else null) { save(demoData().copy(prefs = data.prefs, groups = data.groups)) }
                                    } else {
                                        val listScrolled by remember(homeListState) { derivedStateOf { homeListState.firstVisibleItemIndex > 0 || homeListState.firstVisibleItemScrollOffset > 0 } }
                                        LazyColumn(modifier = Modifier.cardScrollFalloff(scheme.background, listScrolled), state = homeListState, verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(top = 8.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 136.dp)) {
                                        items(homeMatching, key = { it.id }) { l ->
                                            ListCard(l, data.prefs.showProgress, dark, false, { navigate(displayedPage, l.id) }, { menuListId = l.id; panels.show("menu", "list-${l.id}") })
                                        }
                                    }
                                    }
                                    }
                                    }

                                }
                            }
                        }
                    }
                }
            }
        }
        }
        fun usesSplit(route: PageRoute) = adaptive.split && route.page == "home" && route.listId != null
        val pinOverlayAdd = route.hasAdd && !usesSplit(route) && (pageTransition.currentState.hasAdd || skipPageTransition)
        Box(Modifier.fillMaxSize().then(if (panels.kind != null) Modifier.clearAndSetSemantics { } else Modifier)
            .pointerInput(transitionBusy, gestureBackActive) {
                if (transitionBusy || gestureBackActive) awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }) {
            PredictiveBackScene(
                holdPreviewOnCommit = route.page == "cloud-sync",
                enabled = route.depth > 0 && !navigationBusy && panels.kind == null && panels.popupCount == 0 && info == null && importing == null,
                onGestureActiveChanged = { active ->
                    if (active && route.page == "cloud-sync") predictiveCloudPreview = route.parent
                    if (!active) predictiveCloudPreview = null
                    gestureBackActive = active
                },
                onBack = { gesture ->
                    skipPageTransition = gesture
                    navigate(route.parent.page, route.parent.listId)
                },
                previous = {
                    val cloudPreview = predictiveCloudPreview
                    val backRoute = cloudPreview ?: route.parent
                    Box(Modifier.fillMaxSize()) {
                        // The preview can overlap the committed Settings composition briefly.
                        // Its isolated state key avoids reparenting the live page during that handoff.
                        if (cloudPreview != null) renderPage(backRoute)
                        else screenStates.SaveableStateProvider(backRoute.key) { renderPage(backRoute) }
                        if (backRoute.hasAdd && !usesSplit(backRoute) && !selecting && deletionUndo == null) {
                            Box(Modifier.align(addAlignment).navigationBarsPadding().padding(top = 8.dp, bottom = 16.dp, end = addEndPadding), contentAlignment = Alignment.Center) {
                                FloatingAddButtonPreview()
                            }
                        }
                    }
                },
            ) {
                SharedTransitionLayout(Modifier.fillMaxSize()) {
                    val shared = this
                    val cloudPair = isCloudNavigation(pageTransition.currentState, pageTransition.targetState)
                    val activeSharedListId = pageTransition.targetState.listId ?: pageTransition.currentState.listId
                    pageTransition.AnimatedContent(
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            if (skipPageTransition || usesSplit(initialState) && usesSplit(targetState)) EnterTransition.None togetherWith ExitTransition.None
                            else if (isCloudNavigation(initialState, targetState)) {
                                if (wideSettings.settings) EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished
                                else fadeIn(tween(220, delayMillis = 100)) togetherWith fadeOut(tween(160))
                            }
                            else if (wideOverview || usesSplit(initialState) || usesSplit(targetState)) {
                                // Leaving a wide page immediately avoids drawing two dense hierarchies
                                // over one another during the transition.
                                (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) {
                                        if (targetState.depth < initialState.depth) -it / 40 else it / 40
                                    }) togetherWith ExitTransition.None
                            } else {
                                val back = targetState.depth < initialState.depth
                                (slideInHorizontally(tween(300)) { if (back) -it / 12 else it / 10 } + fadeIn(tween(280))) togetherWith
                                    (slideOutHorizontally(tween(300)) { if (back) it / 10 else -it / 14 } + fadeOut(tween(240)))
                            }
                        },
                        contentKey = { it.key },
                    ) { displayedRoute ->
                        CompositionLocalProvider(
                            LocalPageSharedScope provides if (skipPageTransition || gestureBackActive && !cloudPair) null
                                else PageSharedScope(
                                    shared, this, activeSharedListId.takeUnless { adaptive.split }, cloudPair,
                                    shareCloudCard = !wideSettings.settings,
                                ),
                            LocalCaptureCardTitles provides (!wideOverview && displayedRoute == route && route.listId == null && !transitionBusy && !gestureBackActive),
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                screenStates.SaveableStateProvider(displayedRoute.key) { renderPage(displayedRoute) }
                                if (displayedRoute.hasAdd && !usesSplit(displayedRoute) && (!pinOverlayAdd || gestureBackActive) && !selecting && deletionUndo == null) {
                                    Box(Modifier.align(addAlignment).navigationBarsPadding().padding(top = 8.dp, bottom = 16.dp, end = addEndPadding), contentAlignment = Alignment.Center) {
                                        FloatingAddButtonPreview()
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Pin one live + across Home↔Detail and resting states; ride with the page during Home↔Settings/Archived transitions.
            if (pinOverlayAdd && !gestureBackActive && !selecting && deletionUndo == null) {
                Box(Modifier.align(addAlignment).navigationBarsPadding().padding(top = 8.dp, bottom = 16.dp, end = addEndPadding), contentAlignment = Alignment.Center) {
                    FloatingAddButton(if (selected == null) "Create list" else "Add item") {
                        if (!navigationBusy && panels.kind == null) {
                            if (selected == null) { editingListId = null; newListGroupId = null; panels.show(if (page == "home") "add-menu" else "list", "floating-add") }
                            else { editingParentListId = selected.id; editingItemId = null; panels.show("item", "floating-add") }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            AnimatedVisibility(deletionUndo != null, enter = fadeIn(tween(180)) + slideInVertically(tween(240)) { it / 3 }, exit = fadeOut(tween(220))) {
                val pending = rememberUpdatedState(deletionUndo)
                var shown by remember { mutableStateOf(deletionUndo) }
                if (pending.value != null) shown = pending.value
                shown?.let { undo -> Box(Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 20.dp)) {
                    DeletionUndoBar(undo, onUndo = {
                        if (android.os.SystemClock.elapsedRealtime() < undo.deadline && save(undo.restore(data))) deletionUndo = null
                    }, onExpired = { if (deletionUndo == undo) deletionUndo = null })
                } }
            }
        }
        MorphPanelHost(panels, sharedItem = editingItem, sharedKind = itemList?.kind, sharedAccountSync = accountSync, wrapItemContent = editingItem != null, onClosed = {
            pendingCardAction?.let { action -> pendingCardAction = null; action() }
        }, sourceReplica = if (panels.source.startsWith("settings-")) ({ SettingsPanelSourceFace(panels.source,data.prefs,accountSync) }) else null, footer = {
            if (panels.kind == "filters") Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ type = "All"; status = "All" }) { Text("Reset filters") }
                Button({ panels.dismiss() }) { Text("Done") }
            }
        }) {
            when (panels.kind) {
                "account" -> AccountPanel(accountSync, deletionUndo != null)
                "batch-move" -> {
                    val keys = selectedCards.toSet()
                    val eligible = data.batchLists(keys)
                    val selectedGroupIds = data.groups.filter { groupKey(it.id) in keys }.map { it.id }.toSet()
                    MoveDestinationPanel(
                        data = data,
                        eligibleLists = eligible,
                        selectedGroupIds = selectedGroupIds,
                        onDismiss = panels::dismiss,
                        onConfirm = { destination ->
                            val next = try {
                                data.moveCards(keys, destination)
                            } catch (e: Exception) {
                                info = e.message ?: "Could not save your changes."
                                return@MoveDestinationPanel false
                            }
                            if (save(next)) {
                                pendingCardAction = { clearSelection() }
                                panels.dismiss()
                                true
                            } else false
                        },
                    )
                }
                "batch-delete" -> {
                    val keys = selectedCards.toSet()
                    val lists = data.lists.filter { listKey(it.id) in keys }
                    val groups = data.groups.count { groupKey(it.id) in keys }
                    val targets = buildList {
                        if (lists.isNotEmpty()) add("${lists.size} ${if (lists.size == 1) "list" else "lists"} and ${if (lists.size == 1) "its" else "their"} ${lists.sumOf { it.entries.size }} items")
                        if (groups > 0) add("$groups ${if (groups == 1) "group" else "groups"}")
                    }.joinToString(" and ")
                    EditorHeading("Delete selected cards?", "Delete $targets? You can undo this for 5 seconds." +
                        if (groups > 0) " Lists inside selected groups will be kept and moved to My Lists, unless you also selected those lists." else "")
                    Button({ afterPanel { if (deleteWithUndo(data.deleteCards(keys))) clearSelection() } }, colors = ButtonDefaults.buttonColors(containerColor = scheme.error)) { Text("Delete selected cards") }
                    TextButton(panels::dismiss) { Text("Cancel") }
                }
                "settings-theme","settings-sort","settings-view","settings-data","settings-about","settings-sources" ->
                    SettingsPanel(panels.kind!!,data.prefs,::preferences,panels)
                "filters" -> {
                    Text("Filters", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    FilterControls(type, status, data.prefs, { type = it }, { status = it }, ::preferences)

                }
                "add-menu" -> AddNewChoices(
                    onList = { if (panels.expanded && panels.kind == "add-menu") { editingListId = null; panels.source = "add-new-panel"; panels.replace("list") } },
                    onGroup = { if (panels.expanded && panels.kind == "add-menu") { editingGroupId = null; panels.source = "add-new-panel"; panels.replace("group") } },
                )
                "group" -> GroupEditor(editingGroup, panels::dismiss) { g -> afterPanel {
                    if (save(data.copy(groups = if (editingGroup == null) data.groups + g else data.groups.map { if (it.id == g.id) g else it })) && editingGroup == null) createdCardKey = groupKey(g.id)
                } }
                "group-menu" -> if (editingGroup != null) {
                    GroupMenuHeader(editingGroup, data.groupLists(editingGroup.id), panels::dismiss)
                    GroupMenuAction("Add list to group", Icons.Outlined.AddBox, chevron = true) { newListGroupId = editingGroup.id; editingListId = null; panels.replace("list") }
                    GroupMenuAction("Edit group", Icons.Outlined.Edit, chevron = true) { panels.replace("group") }
                    GroupMenuAction(if (editingGroup.pinned) "Unpin" else "Pin to top", Icons.Outlined.PushPin) { panels.commit { save(data.copy(groups = data.groups.map { if (it.id == editingGroup.id) it.copy(pinned = !it.pinned) else it })) } }
                    GroupMenuPosition(data.groups.indexOfFirst { it.id == editingGroup.id }, data.groups.size) { delta ->
                        val groups = data.groups.toMutableList()
                        val from = groups.indexOfFirst { it.id == editingGroup.id }
                        val to = from + delta
                        if (from >= 0 && to in groups.indices) { java.util.Collections.swap(groups, from, to); save(data.copy(groups = groups)) }
                    }
                    HorizontalDivider(color = scheme.onSurface.copy(alpha = .10f))
                    GroupMenuAction("Delete group", Icons.Outlined.DeleteOutline, destructive = true) { panels.replace("delete-group") }
                }
                "delete-group" -> if (editingGroup != null) {
                    EditorHeading("Delete group?", "Its lists and all their items will be kept and moved back to My Lists.")
                    Button({ afterPanel { if (deleteWithUndo(data.deleteGroup(editingGroup.id))) { page = "home"; selectedId = null } } }) { Text("Delete group, keep lists") }
                }
                "move" -> if (menuList != null) {
                    MoveDestinationPanel(
                        data = data,
                        eligibleLists = listOf(menuList),
                        onDismiss = panels::dismiss,
                        onConfirm = { destination ->
                            val next = try {
                                data.moveSingleList(menuList.id, destination)
                            } catch (e: Exception) {
                                info = e.message ?: "Could not save your changes."
                                return@MoveDestinationPanel false
                            }
                            if (save(next)) {
                                panels.dismiss()
                                true
                            } else false
                        },
                    )
                }
                "menu" -> if (menuList != null) {
                    ListMenuHeader(menuList, panels::dismiss)
                    GroupMenuAction("Edit list", Icons.Outlined.Edit, chevron = true) { editingListId = menuList.id; panels.replace("list") }
                    GroupMenuAction("Move to group", Icons.AutoMirrored.Outlined.DriveFileMove, chevron = true) { panels.replace("move") }
                    GroupMenuAction(if (menuList.pinned) "Unpin" else "Pin to top", Icons.Outlined.PushPin) { panels.commit { updateList(menuList.copy(pinned = !menuList.pinned)) } }
                    GroupMenuAction(if (menuList.archived) "Restore list" else "Archive list", if (menuList.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive) { panels.commit { updateList(menuList.copy(archived = !menuList.archived)); selectedId = null } }
                    HorizontalDivider(color = scheme.onSurface.copy(alpha = .10f))
                    GroupMenuAction("Delete list", Icons.Outlined.DeleteOutline, destructive = true) { editingListId = menuList.id; panels.replace("delete") }
                }
                "delete" -> if (editingList != null) {
                    EditorHeading("Delete list?", "Remove ${editingList.title} and its ${editingList.entries.size} items? You can undo this for 5 seconds.")
                    Button(onClick = { afterPanel {
                        if (deleteWithUndo(data.copy(lists = data.lists.filterNot { it.id == editingList.id })) && selectedId == editingList.id) selectedId = null
                    } }, colors = ButtonDefaults.buttonColors(containerColor = scheme.error), modifier = Modifier.fillMaxWidth()) { Text("Delete list") }
                    TextButton(panels::dismiss) { Text("Keep list") }
                }
                "item" -> if (itemList != null) ItemEditorForm(itemList.kind, editingItem, onDismiss = panels::dismiss, onSave = { entry -> panels.commit {
                    val next = itemList.putEntry(entry)
                    if (editingItem != null && entry.isTraktLinkOf(editingItem)) {
                        save(data.copy(lists = data.lists.map { if (it.id == next.id) next else it }))
                    } else updateList(next)
                } }, onDelete = { entry -> panels.commit { updateList(itemList.copy(entries = itemList.entries.filterNot { it.id == entry.id })) } })
                "list" -> ListEditorForm(editingList, onDismiss = panels::dismiss, onSave = { next -> afterPanel {
                    if (editingList == null) {
                        if (save(data.copy(lists = data.lists + next, prefs = if (next.groupId == null) data.prefs else data.prefs.copy(expandedGroups = (data.prefs.expandedGroups + next.groupId).distinct())))) createdCardKey = next.groupId?.let(::groupKey) ?: listKey(next.id)
                    } else updateList(next)
                } }, onDelete = { old -> afterPanel { if (deleteWithUndo(data.copy(lists = data.lists.filterNot { it.id == old.id })) && selectedId == old.id) selectedId = null } },
                    groups = data.groups, defaultGroup = newListGroupId,
                    onCreateGroup = { g -> save(data.copy(groups = data.groups + g)) })
            }
        }
        // Draw once above the page transitions, bottom falloff and panel backdrop.
        SnackbarHost(
            hostState = backupFeedback,
            modifier = Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(bottom = if (route.hasAdd || deletionUndo != null) 88.dp else 16.dp),
        ) { data -> BackupFeedbackPill(data.visuals as BackupFeedback) }
        BackHandler(selecting && panels.kind == null) { clearSelection() }
        SyncConflictDialog(accountSync, safeSyncRestore && deletionUndo == null)
        info?.let { message -> AlertDialog(onDismissRequest = { info = null }, title = { Text("Expressive Lists") }, text = { Text(message) }, confirmButton = { TextButton(onClick = { info = null }) { Text("Got it") } }) }
        importing?.let { file ->
            val additions = file.newLists(data)
            val skipped = file.data.lists.size - additions.size
            AlertDialog(onDismissRequest = { importing = null },
                title = { Text(if (file.fromListy) "Import from Listy?" else "Restore backup?") },
                text = { Text(buildString {
                    if (BuildConfig.TRAKT_STAGING) append("This changes the lists in this test build. Use only a test backup.\n\n")
                    if (file.fromListy) {
                        append("Add ${additions.size} lists with ${additions.sumOf { it.entries.size }} items. Your existing lists and settings will be kept.")
                        if (skipped > 0) append("\n\n$skipped previously imported lists will be skipped.")
                        append("\n\nCovers, authors, descriptions and completion states are retained. Listy provider scores stay separate from your personal ratings. Pins, dates and extra source fields are retained in backups.")
                    } else {
                        append("Replace your current ${data.lists.size} lists and settings with ${file.data.lists.size} lists from this backup? Export your current data first if you want to keep it.")
                    }
                }, modifier = Modifier.verticalScroll(rememberScrollState())) },
                confirmButton = { TextButton(enabled = !file.fromListy || additions.isNotEmpty(), onClick = {
                    try {
                        val next = file.applyTo(data)
                        store.save(next); data = next; loadFailed = false; selectedId = null; importing = null
                        scope.launch { backupFeedback.showSnackbar(BackupFeedback(if (file.fromListy) "Imported ${additions.size} lists from Listy" else "Backup restored")) }
                    } catch (e: Exception) { info = "Import failed. ${e.message ?: "Please try again."} Your current lists have not changed."; importing = null }
                }) { Text(if (file.fromListy) "Import lists" else "Replace and restore") } },
                dismissButton = { TextButton(onClick = { importing = null }) { Text("Cancel") } })
        }
        }
        }
    }
}

@Composable fun Choice(value: String, choices: List<String>, onChoose: (String) -> Unit, label: String) {
    var expanded by remember { mutableStateOf(false) }
    ObservePopup(expanded)
    Box { AssistChip(onClick = { expanded = true }, label = { Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis) }, trailingIcon = { Icon(Icons.Outlined.ExpandMore, label, Modifier.size(18.dp)) }); DropdownMenu(expanded, { expanded = false }) { choices.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { onChoose(option); expanded = false }, trailingIcon = { if (value == option) Icon(Icons.Outlined.Check, null) }) } } }
}
private val CardShape = RoundedCornerShape(26.dp)
private val CardIconShape = RoundedCornerShape(18.dp)
private val CardOutlineDefault = Color.White.copy(alpha = .12f)
private val CardIconTintBg = Color.White.copy(alpha = .17f)
private val CardRingTrack = Color.White.copy(alpha = .18f)
private val GroupSheenBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = .10f), Color.Transparent, Color.Black.copy(alpha = .08f)))

@Composable fun ListCard(list: Collection, showProgress: Boolean, dark: Boolean, compact: Boolean, onClick: (() -> Unit)?, onEdit: (() -> Unit)?, titleMaxWidth: androidx.compose.ui.unit.Dp? = null, subtitle: String? = null, group: Boolean = false, pinned: Boolean = list.pinned, chevronRotation: Float = 0f, expandProgress: Float = 0f, adaptive: Boolean = false, active: Boolean = false) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
    val selection = LocalCardSelection.current.takeIf { onClick != null }
    val batchActive = selection?.active == true
    val selectionKey = if (group) groupKey(list.id.removePrefix("group-")) else listKey(list.id)
    val checked = batchActive && selectionKey in selection.keys
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val expandAmount = if (group) expandProgress.coerceIn(0f, 1f) else 0f
    val outlineWidth = if (batchActive) animateDpAsState(if (checked) 3.dp else 1.dp, tween(220), label = "selectedOutlineWidth").value else 1.dp
    val outlineColor = if (batchActive) animateColorAsState(if (checked) MaterialTheme.colorScheme.primary else CardOutlineDefault, tween(220), label = "selectedOutlineColour").value else CardOutlineDefault
    val colours = list.cardColours
    val firstColour = colours.first()
    val restingBrush = remember(colours, group) {
        if (group) Brush.linearGradient(colours) else Brush.verticalGradient(listOf(colours.first(), colours.last()))
    }
    val cardBrush = if (expandAmount > 0f) Brush.linearGradient(groupCardColours(colours, expandAmount)) else restingBrush
    val borderModifier = if (expandAmount > 0f && !(batchActive && checked)) {
        val (hlTop, hlBottom) = expandedGroupHighlightColours(firstColour, expandAmount)
        Modifier.border((1f + 0.5f * expandAmount).dp, Brush.verticalGradient(listOf(hlTop, hlBottom)), CardShape)
    } else if (active) {
        Modifier.border(3.dp, MaterialTheme.colorScheme.inversePrimary, CardShape)
    } else {
        Modifier.border(outlineWidth, outlineColor, CardShape)
    }
    val touch = if (onClick != null) Modifier.luminousElasticClickable(
        shape = CardShape, maxStretchPercent = .06f, maxTranslateDp = 1.8.dp,
        onColoredSurface = true, excludedTopEndSize = if (onEdit != null) 48.dp else 0.dp,
        onLongClick = selection?.let { { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); if (it.active) it.toggle(selectionKey) else it.begin(selectionKey) } },
        onClick = { if (selection?.active == true) selection.toggle(selectionKey) else onClick() },
    ) else Modifier.clip(CardShape)
    Box(Modifier.then(if (batchActive || active) Modifier.semantics { selected = checked || active } else Modifier).sharedListPart(list.id, "surface").fillMaxWidth().height(if (adaptive) (100 + (androidx.compose.ui.platform.LocalDensity.current.fontScale - 1f).coerceAtLeast(0f) * 38).dp else if (compact) 196.dp else 112.dp)
        .shadow(5.dp, CardShape, ambientColor = firstColour.copy(alpha = .12f), spotColor = firstColour.copy(alpha = .16f))
        .then(touch).background(cardBrush).then(borderModifier)) {
        if (group) Box(Modifier.matchParentSize().graphicsLayer { alpha = 1f - 0.35f * expandAmount }.background(GroupSheenBrush))
        if (onEdit != null) {
            if (batchActive) {
                IconToggleButton(checked, { selection.toggle(selectionKey) }, Modifier.align(Alignment.TopEnd).size(48.dp).semantics { contentDescription = "Select ${list.title}" }) {
                    Box(Modifier.size(24.dp).background(if (checked) Color.White else Color.Transparent, CircleShape).border(2.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
                        androidx.compose.animation.AnimatedVisibility(checked, enter = fadeIn(tween(140)) + scaleIn(initialScale = .65f), exit = fadeOut(tween(120))) {
                            Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = firstColour)
                        }
                    }
                }
            } else {
                IconButton(onEdit, Modifier.align(Alignment.TopEnd).size(48.dp).panelSource("list-${list.id}")) { CardOverflowGlyph("Actions for ${list.title}") }
            }
        }
        val progress = list.progress
        if (compact) Column(Modifier.padding(20.dp).align(Alignment.CenterStart), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list.appearance.emoji.isNotBlank()) Text(list.appearance.emoji, fontSize = 28.sp) else Icon(list.cardIcon, null, Modifier.size(30.dp).sharedListPart(list.id, "icon")); Text(list.title, modifier = Modifier.cardTitle(list.id, source = onClick != null, captureWidth = true).then(if (titleMaxWidth != null) Modifier.widthIn(max = titleMaxWidth) else Modifier), fontSize = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis); Text("${if (pinned) "Pinned · " else ""}${list.entries.size} items", fontSize = 13.sp)
            if (showProgress) LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth(), strokeCap = StrokeCap.Round)
        } else Row(Modifier.fillMaxSize().padding(start = if (adaptive) 12.dp else 20.dp, end = if (adaptive) 13.dp else 26.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(if (adaptive) 42.dp else 56.dp).background(CardIconTintBg, CardIconShape), contentAlignment = Alignment.Center) { if (list.appearance.emoji.isNotBlank()) Text(list.appearance.emoji, fontSize = 28.sp) else Icon(list.cardIcon, null, Modifier.size(30.dp).sharedListPart(list.id, "icon")) }
            Spacer(Modifier.width(if (adaptive) 10.dp else 16.dp))
            val titleSize = if (adaptive) 18.sp else if (!group && list.groupId != null) 19.sp else 25.sp
            Column(Modifier.weight(1f)) { Text(list.title, modifier = Modifier.cardTitle(list.id, source = onClick != null, captureWidth = false), fontSize = titleSize, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis); Spacer(Modifier.height(5.dp)); Text(subtitle ?: "${if (pinned) "Pinned · " else ""}${list.entries.size} ${if (list.entries.size == 1) "item" else "items"}", style = MaterialTheme.typography.bodyMedium) }
            if (group) Icon(Icons.Outlined.ChevronRight, "Toggle group", Modifier.rotate(chevronRotation))
            if (showProgress) Box(Modifier.padding(start = 8.dp, top = 14.dp).size(if (adaptive) 44.dp else 56.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxSize(), color = if (list.appearance.colour == null) list.kind.ringColour else Color.White, strokeWidth = 5.dp, trackColor = CardRingTrack, strokeCap = StrokeCap.Round); Text("${(progress * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.Medium) }
        }
    } }
}
@Composable fun ColumnScope.EmptyState(icon: ImageVector, title: String, subtitle: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(90.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = .08f), CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(38.dp), tint = MaterialTheme.colorScheme.primary) }
        Spacer(Modifier.height(22.dp)); Text(title, fontSize = 21.sp, fontWeight = FontWeight.SemiBold); Spacer(Modifier.height(10.dp)); Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) TextButton(onAction, Modifier.padding(top = 14.dp)) { Text(action) }
    }
}
@Composable fun DetailScreen(list: Collection, showProgress: Boolean, dark: Boolean, compact: Boolean, onBack: () -> Unit, onEdit: () -> Unit, onAdd: () -> Unit, onEntry: (Entry) -> Unit, onToggle: (Entry) -> Unit, wide: Boolean = false, groupName: String? = null) {
    var detailQuery by rememberSaveable(list.id) { mutableStateOf("") }
    var detailFilter by rememberSaveable(list.id) { mutableStateOf("All") }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Back") }; if (wide && groupName != null) Text(groupName, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis) else Spacer(Modifier.weight(1f)); PanelIconButton("detail-menu", Icons.Outlined.MoreHoriz, "List actions", onEdit) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = if (wide) 12.dp else 24.dp)) {
        // The list layout matches the Home card exactly, including the optional ring's width.
        // Grid titles retain their original column width when the surface expands to full width.
        val density = androidx.compose.ui.platform.LocalDensity.current
        val gridTitleWidth = LocalCardTitleWidths.current[list.id]?.let { with(density) { it.toDp() } }
            ?: ((maxWidth - 12.dp) / 2 - 40.dp).coerceAtLeast(1.dp)
        ListCard(list, showProgress, dark, compact, onClick = null, onEdit = null,
            titleMaxWidth = if (compact) gridTitleWidth else null, adaptive = wide)
    }
    Text("${list.done} of ${list.entries.size} completed", Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    LinearProgressIndicator(progress = { list.progress }, Modifier.fillMaxWidth(), strokeCap = StrokeCap.Round)
    if (list.entries.isEmpty()) { Text("Your list is ready. Add something you want to keep track of.", Modifier.padding(top = 24.dp)); TextButton(onAdd) { Text("Add first item") } }
    val entryScroll = androidx.compose.foundation.lazy.rememberLazyListState()
    val entriesScrolled by remember { derivedStateOf { entryScroll.firstVisibleItemIndex > 0 || entryScroll.firstVisibleItemScrollOffset > 0 } }
    var completedExpanded by rememberSaveable(list.id, list.hideCompleted) { mutableStateOf(false) }
    val (unfiltered, hiddenCompleted) = remember(list) { list.entrySections() }
    val (mainEntries, completedEntries) = remember(unfiltered, hiddenCompleted, wide, detailFilter, detailQuery) {
        if (!wide || detailFilter == "All" && detailQuery.isBlank()) {
            unfiltered to hiddenCompleted
        } else {
            val matching = (unfiltered + hiddenCompleted).filter { entry ->
                (detailFilter != "Completed" || entry.status == "Completed") &&
                    (entry.title.contains(detailQuery, true) || entry.notes.contains(detailQuery, true))
            }
            if (detailFilter == "Completed") matching to emptyList()
            else matching.filter { !list.hideCompleted || it.status != "Completed" } to
                matching.filter { list.hideCompleted && it.status == "Completed" }
        }
    }
    var previousFirstId by remember(list.id) { mutableStateOf(mainEntries.firstOrNull()?.id) }
    SideEffect {
        val firstId = mainEntries.firstOrNull()?.id
        if (firstId != null && firstId != previousFirstId &&
            entryScroll.firstVisibleItemIndex == 0 && entryScroll.firstVisibleItemScrollOffset == 0
        ) {
            // Keep the top edge anchored as an item moves or is inserted above the previous first row.
            entryScroll.requestScrollToItem(0)
        }
        previousFirstId = firstId
    }
    LazyColumn(
        state = entryScroll,
        modifier = Modifier.cardScrollFalloff(MaterialTheme.colorScheme.background, entriesScrolled, 56.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = if (wide) 10.dp else 24.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (wide) 96.dp else 136.dp),
    ) {
        if (wide) item(key = "detail-search") {
            Column {
                SoftField(detailQuery, { detailQuery = it }, "Search this list")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(detailFilter == "All", { detailFilter = "All" }, label = { Text("All ${list.entries.size}") })
                    FilterChip(detailFilter == "Completed", { detailFilter = "Completed" }, label = { Text("Completed ${list.done}") })
                }
            }
        }
        items(mainEntries, key = { "entry-${it.id}" }, contentType = { "entry" }) { e ->
            EntryRow(e, list.kind, { onEntry(e) }, { onToggle(e) }, Modifier.animateItem())
        }
        if (completedEntries.isNotEmpty()) {
            item(key = "completed-section") {
                FilledTonalButton(
                    onClick = { completedExpanded = !completedExpanded },
                    modifier = Modifier.animateItem().fillMaxWidth().semantics {
                        stateDescription = if (completedExpanded) "Expanded" else "Collapsed"
                    },
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Text("Completed (${completedEntries.size})", Modifier.weight(1f))
                    Icon(if (completedExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                }
            }
            if (completedExpanded) {
                items(completedEntries, key = { "entry-${it.id}" }, contentType = { "entry" }) { e ->
                    EntryRow(e, list.kind, { onEntry(e) }, { onToggle(e) }, Modifier.animateItem())
                }
            }
        }
    }
}
@Composable fun EntryRow(entry: Entry, kind: Kind, onClick: () -> Unit, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick = onClick, shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = .85f), modifier = modifier.fillMaxWidth().padding(top = 4.dp).panelSource("entry-${entry.id}")) {
        EntryRowBody(entry, kind, onToggle)
    }
}
@Composable internal fun EntryRowBody(entry: Entry, kind: Kind, onToggle: () -> Unit, replica: Boolean = false) {
        val identity = if (replica) Modifier.graphicsLayer { alpha = 0f } else Modifier
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (entry.metadata != null) MetadataArtwork(entry.metadata, kind, Modifier.size(width = 46.dp, height = 64.dp).then(if (replica) identity else Modifier.itemSharedPart(entry.id, "art")))
            else Box(Modifier.size(46.dp).then(if (replica) identity else Modifier.itemSharedPart(entry.id, "art")).background(kind.tint, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Icon(kind.icon, null, tint = Color(0xFF3E4C45)) }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(entry.title, modifier = if (replica) identity else Modifier.itemSharedPart(entry.id, "title"), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!entry.metadata?.subtitle.isNullOrBlank()) Text(entry.metadata!!.subtitle, modifier = if (replica) identity else Modifier.itemSharedPart(entry.id, "subtitle"), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(entry.status + if (entry.rating > 0) " · ${ratingLabel(entry.rating)}/5" else "", modifier = if (entry.metadata?.subtitle.isNullOrBlank()) (if (replica) identity else Modifier.itemSharedPart(entry.id, "subtitle")) else Modifier, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                if (kind.recordsCompletionDate) entry.recordedCompletionDate?.let { date ->
                    Text(date.displayDate(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (entry.notes.isNotBlank()) Text(entry.notes, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Checkbox(checked = entry.status == "Completed", onCheckedChange = { onToggle() })
        }
}
