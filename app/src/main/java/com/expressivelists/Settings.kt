package com.expressivelists

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable internal fun SettingsScreen(prefs: Preferences, onBack: () -> Unit, onChange: (Preferences) -> Unit, onExport: () -> Unit, onImport: () -> Unit, onInfo: (String) -> Unit, accountSync: AutomaticSync, onCloudSync: () -> Unit, adaptive: AdaptiveLayout = AdaptiveLayout(0f, 1f), category: String, onCategory: (String) -> Unit, sidebarScroll: ScrollState, settingsScroll: ScrollState, cloudSidebarActive: Boolean, cloudSidebarSelection: State<Float>, cloudDetail: (@Composable (Boolean) -> Unit)? = null) {
    val panels = LocalPanels.current
    val context = androidx.compose.ui.platform.LocalContext.current

    var debugVisible by rememberSaveable { mutableStateOf(false) }
    var debugCollapsedScroll by rememberSaveable { mutableIntStateOf(0) }
    var previousDebugVisible by remember { mutableStateOf(debugVisible) }
    LaunchedEffect(debugVisible) {
        if (previousDebugVisible == debugVisible) return@LaunchedEffect
        previousDebugVisible = debugVisible
        val distance = with(androidx.compose.ui.unit.Density(context.resources.displayMetrics.density)) { 190.dp.roundToPx() }
        val target = debugCollapsedScroll + if (debugVisible) distance else 0
        settingsScroll.scroll {
            animate(settingsScroll.value.toFloat(), target.toFloat(), animationSpec = spring(dampingRatio = .9f, stiffness = 260f)) { value, _ ->
                scrollBy(value - settingsScroll.value)
            }
        }
    }
    val heading: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            FilledIconButton(onBack, Modifier.size(52.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
                Icon(Icons.Outlined.ArrowBack, if (cloudDetail == null) "Back to My Lists" else "Back to Settings categories", Modifier.size(26.dp))
            }
            Text("Settings", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
        }
    }
    val cloud: @Composable (Boolean) -> Unit = { sidebar ->
        if (!BuildConfig.PUBLIC_LOCAL && !BuildConfig.SYNC_DISABLED && !BuildConfig.TRAKT_TRIAL) {
            CloudSyncSettingsCard(accountSync, onCloudSync, sidebar = sidebar, sharedSource = !sidebar && cloudDetail == null,
                sidebarSelected = sidebar && cloudSidebarActive,
                sidebarSelection = if (sidebar) cloudSidebarSelection.value else 0f)
        }
    }
    val account: @Composable (Boolean) -> Unit = { expanded ->
        if (!BuildConfig.PUBLIC_LOCAL) SettingsGroup("Account") {
            if (BuildConfig.TRAKT_TRIAL || BuildConfig.SYNC_DISABLED) {
                Text("Account sync is paused in this build.", Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium)
            } else AccountSettingsRow(accountSync, expanded = expanded)
        }
    }
    val data: @Composable (Boolean) -> Unit = { showHeading ->
        SettingsGroup("Data", showHeading = showHeading) {
            Setting(Icons.Outlined.FileUpload, "Export Data", "Back up your lists, items and settings", "") { onExport() }
            InsetDivider()
            Setting(Icons.Outlined.FileDownload, "Import Data", "Import a backup or Listy JSON", "") { onImport() }
        }
    }
    var showMoreColours by rememberSaveable { mutableStateOf(prefs.colour in additionalThemeColours) }
    val toggleMoreColours = { showMoreColours = !showMoreColours }
    val appearance: @Composable () -> Unit = {
        SettingsGroup("Appearance") {
            SettingPanelRow("settings-theme", prefs)
            InsetDivider()
            ColourThemePicker(prefs.colour, showMoreColours, toggleMoreColours) { onChange(prefs.copy(colour = it)) }
        }
    }
    val preferences: @Composable (Boolean) -> Unit = { showHeading ->
        SettingsGroup("Preferences", showHeading = showHeading) {
            SettingPanelRow("settings-sort", prefs)
            InsetDivider()
            SettingPanelRow("settings-view", prefs)
            InsetDivider()
            Row(Modifier.fillMaxWidth().toggleable(value = prefs.showProgress, role = Role.Switch, onValueChange = { onChange(prefs.copy(showProgress = it)) }).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                SettingIcon(Icons.Outlined.DonutLarge)
                SettingText("Show Progress", "Completion rings on your lists", Modifier.weight(1f).padding(horizontal = 14.dp))
                Switch(prefs.showProgress, onCheckedChange = null, modifier = Modifier.clearAndSetSemantics { })
            }
        }
    }
    val about: @Composable (Boolean) -> Unit = { showHeading ->
        SettingsGroup("About", showHeading = showHeading) {
            SettingPanelRow("settings-data", prefs)
            InsetDivider()
            val identity = settingsIdentity("settings-about", prefs)
            Box(Modifier.fillMaxWidth().panelSource("settings-about").clip(RoundedCornerShape(20.dp))
                .combinedClickable(onClick = { panels.show("settings-about", "settings-about") }, onLongClick = { if (BuildConfig.DEBUG && !BuildConfig.TRAKT_TRIAL && !BuildConfig.TRAKT_STAGING) { if (!debugVisible) debugCollapsedScroll = settingsScroll.value; debugVisible = !debugVisible } })) {
                SettingsRowFace(identity.icon, identity.title, identity.subtitle, identity.value)
            }
        }
    }
    val debug: @Composable () -> Unit = {
        AnimatedVisibility(BuildConfig.DEBUG && debugVisible, enter = expandVertically(spring(dampingRatio = .9f, stiffness = 260f)) + fadeIn(), exit = shrinkVertically(spring(dampingRatio = .9f, stiffness = 260f)) + fadeOut()) {
            SettingsGroup("Debug") {
                Setting(Icons.Outlined.PlayArrow, "Launch animation preview", "Replay the launch icon", "") {
                    context.startActivity(android.content.Intent().setClassName(context, "com.expressivelists.LaunchPreviewActivity"))
                }
            }
        }

    }
    val categoryStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val movableCloud = remember {
        movableContentOf<@Composable (Boolean) -> Unit, Boolean> { detail, embedded -> detail(embedded) }
    }
    if (adaptive.settings) {
        Row(Modifier.fillMaxSize().statusBarsPadding().padding(top = 8.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight().padding(end = 12.dp)) {
                heading()
                Column(
                    Modifier.fillMaxSize().padding(top = 8.dp)
                        .verticalScroll(sidebarScroll).navigationBarsPadding().padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    account(true)
                    cloud(true)
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(
                            "Appearance" to Icons.Outlined.Palette,
                            "Data" to Icons.Outlined.FileDownload,
                            "Preferences" to Icons.Outlined.Sort,
                            "About" to Icons.Outlined.Info,
                        ).forEach { (label, icon) ->
                            key(label) {
                                SettingsCategoryRow(
                                    label, icon, currentCategory = label == category,
                                    cloudActive = cloudSidebarActive, cloudSelection = cloudSidebarSelection,
                                ) {
                                    onCategory(label)
                                    if (cloudDetail != null) onBack()
                                }
                            }
                        }
                    }
                }
            }
            val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
            Box(Modifier.weight(1f).fillMaxHeight().padding(start = 12.dp).clipToBounds()) {
                val pane = Modifier.fillMaxSize()
                    .expandedSettingsPaneSlide(if (cloudDetail != null) direction else -direction)
                if (cloudDetail != null) {
                    Box(pane) { movableCloud(cloudDetail, true) }
                } else AnimatedContent(
                    category, pane, label = "settings category",
                    transitionSpec = { settingsPaneEnter(direction) togetherWith settingsPaneExit(direction) },
                ) { current ->
                    categoryStates.SaveableStateProvider(current) {
                        Column(Modifier.fillMaxSize()) {
                            Box(
                                Modifier.fillMaxWidth().heightIn(min = 68.dp)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(current, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
                            }
                            Column(
                                Modifier.fillMaxSize().padding(top = if (current == "Appearance") 8.dp else 36.dp)
                                    .verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                when (current) {
                                    "Appearance" -> WideAppearance(prefs, showMoreColours, toggleMoreColours, onChange)
                                    "Data" -> data(false)
                                    "Preferences" -> preferences(false)
                                    else -> { about(false); debug() }
                                }
                            }
                        }
                    }
                }
            }
        }
    } else if (cloudDetail != null) {
        movableCloud(cloudDetail, false)
    } else {
        Column(Modifier.verticalScroll(settingsScroll).padding(
            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp,
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp,
        ), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            heading()
            cloud(false)
            account(false)
            data(true)
            appearance()
            preferences(true)
            about(true)
            debug()
        }
    }
}

internal fun settingsSelectionMotion(): TweenSpec<Float> = tween(260, easing = FastOutSlowInEasing)

internal fun settingsSelectionShape(restingRadius: androidx.compose.ui.unit.Dp, selection: Float) =
    RoundedCornerShape(object : CornerSize {
        override fun toPx(shapeSize: Size, density: Density): Float {
            val resting = with(density) { restingRadius.toPx() }
            return resting + (shapeSize.minDimension / 2f - resting) * selection
        }
    })

@Composable
private fun SettingsCategoryRow(
    label: String, icon: ImageVector, currentCategory: Boolean,
    cloudActive: Boolean, cloudSelection: State<Float>, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val categorySelection by animateFloatAsState(
        if (currentCategory) 1f else 0f, settingsSelectionMotion(), label = "category selection",
    )
    val selection = categorySelection * (1f - cloudSelection.value)
    Surface(
        shape = settingsSelectionShape(18.dp, selection),
        color = lerp(colors.surface, lerp(colors.surface, colors.primary, .22f), selection),
        contentColor = lerp(colors.onSurface, colors.onPrimaryContainer, selection),
    ) {
        Row(
            Modifier.fillMaxWidth().selectable(currentCategory && !cloudActive, role = Role.Tab, onClick = onClick)
                .heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(icon, null)
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            Icon(Icons.Outlined.ChevronRight, null, Modifier.graphicsLayer { alpha = 1f - selection })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WideAppearance(
    prefs: Preferences, expanded: Boolean, onToggle: () -> Unit, onChange: (Preferences) -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints {
        val columns = if (maxWidth >= 300.dp * fontScale.coerceAtMost(1.65f)) 4 else 2
        val segmentedTheme = maxWidth >= 266.dp * fontScale
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsGroup("Theme") {
                if (segmentedTheme) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(12.dp)) {
                        themes.forEachIndexed { index, name ->
                            SegmentedButton(
                                selected = prefs.theme == name,
                                onClick = { onChange(prefs.copy(theme = name)) },
                                shape = SegmentedButtonDefaults.itemShape(index, themes.size),
                                label = { Text(name) },
                            )
                        }
                    }
                } else {
                    FlowRow(
                        Modifier.fillMaxWidth().selectableGroup().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        themes.forEach { name ->
                            FilterChip(prefs.theme == name, { onChange(prefs.copy(theme = name)) }, { Text(name) })
                        }
                    }
                }
            }
            SettingsGroup("Colour theme") {
                val wallpaper = wallpaperSwatchColors(androidx.compose.ui.platform.LocalContext.current)
                Column(Modifier.fillMaxWidth().selectableGroup().padding(12.dp)) {
                    ColourGrid(primaryThemeColours, columns, prefs.colour, wallpaper) { onChange(prefs.copy(colour = it)) }
                    MoreColours(expanded, onToggle, columns, prefs.colour, wallpaper) { onChange(prefs.copy(colour = it)) }
                }
            }
        }
    }
}

/** One shared, opaque rounded group; rows do not paint nested rectangular surfaces. */
@Composable internal fun SettingsGroup(title: String, cardModifier: Modifier = Modifier, showHeading: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showHeading) {
            Text(title.uppercase(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
        }
        Column(Modifier.fillMaxWidth().then(cardModifier).clip(RoundedCornerShape(24.dp))
            .background(lerp(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface, .045f)), content = content)
    }
}
@Composable internal fun InsetDivider() {
    HorizontalDivider(Modifier.padding(start = 74.dp, end = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
}
@Composable internal fun SettingIcon(icon: ImageVector) {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}
@Composable internal fun SettingText(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable private fun Setting(icon: ImageVector, title: String, subtitle: String, value: String, sourceId: String? = null, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().then(if (sourceId != null) Modifier.panelSource(sourceId) else Modifier)
        .clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick)) {
        SettingsRowFace(icon,title,subtitle,value)
    }
}
@Composable private fun SettingsRowFace(icon: ImageVector, title: String, subtitle: String, value: String) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelLarge
        val wordWidth = remember(value, measurer, style, density) {
            val pixels = value.split(' ', '-').maxOf { word ->
                measurer.measure(AnnotatedString(word), style, softWrap = false).size.width
            }
            with(density) { pixels.toDp() }
        }
        // The regular pill can grow to fit one word, up to a bounded share of the row.
        // Move it below the description when keeping the row inline would split a word.
        val minPillWidth = wordWidth + 25.dp
        val inlineLimit = maxWidth * .37f
        val valueMaxWidth = (maxWidth * .29f).coerceAtMost(152.dp)
            .coerceAtLeast(minPillWidth).coerceAtMost(inlineLimit)
        if (value.isNotEmpty() && minPillWidth > inlineLimit) {
            val stackedMaxWidth = maxWidth - 58.dp
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingIcon(icon)
                    SettingText(title, subtitle, Modifier.weight(1f).padding(start = 14.dp))
                }
                SettingsValuePill(value, stackedMaxWidth, Modifier.align(Alignment.End))
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SettingIcon(icon)
                SettingText(title, subtitle, Modifier.weight(1f).padding(horizontal = 14.dp))
                if (value.isNotEmpty()) SettingsValuePill(value, valueMaxWidth)
                else Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SettingsValuePill(value: String, maxWidth: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.widthIn(max = maxWidth.coerceAtLeast(0.dp)).clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(value, style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer, textAlign = TextAlign.Center)
    }
}
private data class SettingsIdentity(val icon: ImageVector,val title: String,val subtitle: String,val value: String = "")
private fun settingsIdentity(id: String,prefs: Preferences) = when(id) {
    "settings-account" -> SettingsIdentity(Icons.Outlined.PersonOutline,"Account","Google sign-in and optional sync")
    "settings-theme" -> SettingsIdentity(Icons.Outlined.Contrast,"Theme",prefs.theme,prefs.theme)
    "settings-sort" -> SettingsIdentity(Icons.Outlined.Sort,"Default Sort","The default order for your lists",prefs.sort)
    "settings-view" -> SettingsIdentity(Icons.Outlined.GridView,"Default View","Grid applies to ungrouped lists",if (prefs.grid) "Grid" else "Lists")
    "settings-data" -> SettingsIdentity(Icons.Outlined.PrivacyTip,"Your Data","How this early build handles your lists")
    else -> SettingsIdentity(Icons.Outlined.Info,"About","Version, credits and data sources",BuildConfig.VERSION_NAME)
}
@Composable private fun SettingPanelRow(id: String,prefs: Preferences) {
    val panel = LocalPanels.current
    val identity = settingsIdentity(id,prefs)
    Setting(identity.icon,identity.title,identity.subtitle,identity.value,sourceId = id) { panel.show(id,id) }
}
@Composable internal fun SettingsPanelSourceFace(id: String,prefs: Preferences, sync: AutomaticSync) {
    if (id == "settings-account") AccountRowFace(sync) else {
    val identity = settingsIdentity(id,prefs)
    SettingsRowFace(identity.icon,identity.title,identity.subtitle,identity.value)
    }
}
@Composable internal fun SettingsPanel(kind: String,prefs: Preferences,onChange: (Preferences) -> Unit,panels: PanelState) {
    val heading = when(kind) { "settings-theme" -> "Theme"; "settings-sort" -> "Default Sort"; "settings-view" -> "Default View"; "settings-data" -> "Your Data"; "settings-sources" -> "Data sources"; else -> "About Expressive Lists" }
    Text(heading,style = MaterialTheme.typography.headlineSmall,fontWeight = FontWeight.SemiBold)
    when(kind) {
        "settings-theme","settings-sort","settings-view" -> {
            if (kind == "settings-view") Text("Grid shows ungrouped lists in two columns, including pinned lists. Groups and lists inside groups stay full-width.",style = MaterialTheme.typography.bodyMedium,color = MaterialTheme.colorScheme.onSurfaceVariant)
            val choices = when(kind) { "settings-theme" -> themes; "settings-sort" -> sorts; else -> listOf("Lists","Grid") }
            val selected = when(kind) { "settings-theme" -> prefs.theme; "settings-sort" -> prefs.sort; else -> if(prefs.grid) "Grid" else "Lists" }
            choices.forEach { choice ->
                val choose = { panels.commit { onChange(when(kind) { "settings-theme" -> prefs.copy(theme = choice); "settings-sort" -> prefs.copy(sort = choice); else -> prefs.copy(grid = choice == "Grid") }) } }
                Row(Modifier.fillMaxWidth().selectable(selected == choice,role = Role.RadioButton,onClick = choose).heightIn(min = 56.dp),verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected == choice,onClick = null)
                    Text(choice,Modifier.padding(start = 12.dp),style = MaterialTheme.typography.bodyLarge)
                }
            }
            TextButton(panels::dismiss) { Text("Cancel") }
        }
        "settings-data" -> {
            if (BuildConfig.PLAY_STORE) {
                Text("All local features are free and work without an account. Optional paid cloud sync uses Google sign-in through Firebase Authentication and stores your lists on the Expressive Lists server. Server administrators can access synced content; sync is not end-to-end encrypted. Purchase verification uses Google Play and your Expressive Lists account. Losing sync access does not remove your local lists, and cloud export and account deletion remain available without a plan. Deleting your app account does not cancel a Play subscription. Online title searches use Trakt or Open Library and their image services. Backup files may include personal notes, metadata and artwork; keep them private.")
                if (BuildConfig.PUBLIC_PRIVACY_URL.isNotBlank()) {
                    val uri = androidx.compose.ui.platform.LocalUriHandler.current
                    TextButton({ uri.openUri(BuildConfig.PUBLIC_PRIVACY_URL) }) { Text("Privacy policy") }
                }
                TextButton(panels::dismiss) { Text("Done") }
                return
            }
            if (BuildConfig.PUBLIC_LOCAL) {
                Text("Lists and settings live on this device. Online searches send the search text to Trakt or Open Library, and their image servers supply artwork. Backup files can include notes, metadata and artwork. Choose where to store them and who can access them.")
                if (BuildConfig.PUBLIC_PRIVACY_URL.isNotBlank()) {
                    val uri = androidx.compose.ui.platform.LocalUriHandler.current
                    TextButton({ uri.openUri(BuildConfig.PUBLIC_PRIVACY_URL) }) { Text("Privacy policy") }
                }
                TextButton(panels::dismiss) { Text("Done") }
                return
            }
            if (BuildConfig.TRAKT_TRIAL) {
                Text("This trial stores its library in a separate app. Use synthetic lists and backups. Account sync is disabled in this APK. Book searches go to Open Library. Movie and TV searches go to the selected provider and its image servers. Backups include notes and may contain provider metadata and artwork. Keep trial backups private.")
                TextButton(panels::dismiss) { Text("Done") }
                return
            }
            if (BuildConfig.TRAKT_STAGING) {
                Text("This staging app sends synthetic lists to ${BuildConfig.SYNC_API_BASE_URL}. Keep your personal backup in the review app.")
                TextButton(panels::dismiss) { Text("Done") }
                return
            }
            val cloudStorage = if (BuildConfig.SYNC_API_BASE_URL.isNotBlank()) "Account sync sends your library to your account on the Expressive Lists server at lists.plte.link. Server administrators can access cloud content, and server backups may retain earlier copies after cloud deletion." else "Account sync sends your library to your account's private Firestore document. Firebase project administrators can access cloud content."
            Text("Your lists and settings are stored in this app's private local storage. Online lookups send your search text to Open Library for books or the selected movie and TV provider (Trakt or our TMDB metadata service). Provider image servers supply covers and posters. Your notes, status and ratings stay on this device unless you export them or enable account sync. Optional Google sign-in uses Firebase Authentication; $cloudStorage This is not end-to-end encrypted. No analytics or advertising SDK is included. Exported backups contain all item notes in plain text. Uninstalling the app removes its local data, so export a backup first.")
            TextButton(panels::dismiss) { Text("Done") }
        }
        "settings-sources" -> {
            androidx.activity.compose.BackHandler { panels.replace("settings-about") }
            if (BuildConfig.TRAKT_LOOKUP_ENABLED) {
                if (!BuildConfig.PUBLIC_DISTRIBUTION) TrialProviderSettings()
                ProviderAttribution("trakt")
            }
            if (!BuildConfig.PUBLIC_DISTRIBUTION) ProviderAttribution("tmdb")
            ProviderAttribution("openlibrary")
            TextButton({ panels.replace("settings-about") }) { Text("Back") }
        }
        else -> {
            Text("Version ${BuildConfig.VERSION_NAME}\nBuilt with Kotlin and Jetpack Compose. Material Icons: Apache License 2.0.")
            TextButton({ panels.replace("settings-sources") }) { Text("Data sources") }
            TextButton(panels::dismiss) { Text("Done") }
        }
    }
}
private val primaryThemeColours = themeColours.take(8)
private val additionalThemeColours = themeColours.drop(primaryThemeColours.size)

@Composable private fun ColourThemePicker(
    selected: String, expanded: Boolean, onToggle: () -> Unit, onSelect: (String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    var viewportWidth by remember { mutableIntStateOf(0) }
    val wallpaperColors = wallpaperSwatchColors(context)
    val selectedPrimaryIndex = primaryThemeColours.indexOf(selected)
    val swatchWidth = 76.dp * density.fontScale.coerceAtLeast(1f)
    LaunchedEffect(selectedPrimaryIndex, viewportWidth, swatchWidth) {
        if (viewportWidth > 0 && selectedPrimaryIndex >= 0) {
            val centre = with(density) { (16.dp + (swatchWidth + 8.dp) * selectedPrimaryIndex + swatchWidth / 2).toPx() }
            scroll.animateScrollTo((centre - viewportWidth / 2f).toInt().coerceAtLeast(0))
        }
    }
    Column(Modifier.fillMaxWidth().selectableGroup().padding(vertical = 12.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            SettingIcon(Icons.Outlined.Palette)
            SettingText("Colour theme", "Personalise the look of the app", Modifier.padding(start = 14.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().onSizeChanged { viewportWidth = it.width }.horizontalScroll(scroll).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            primaryThemeColours.forEach { name ->
                ColourSwatch(name, name == selected, wallpaperColors, Modifier.width(swatchWidth)) { onSelect(name) }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val columns = when {
                maxWidth >= 288.dp * density.fontScale -> 4
                maxWidth >= 216.dp * density.fontScale -> 3
                else -> 2
            }
            MoreColours(expanded, onToggle, columns, selected, wallpaperColors, onSelect)
        }
    }
}

@Composable
private fun MoreColours(
    expanded: Boolean, onToggle: () -> Unit, columns: Int,
    selected: String, wallpaper: Pair<Color, Color>, onSelect: (String) -> Unit,
) {
    val easing = FastOutSlowInEasing
    Column(Modifier.fillMaxWidth()) {
        // Keep the toggle in place so it can be tapped again while the rows are moving.
        TextButton(onToggle, Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
            Text(if (expanded) "Show less" else "More colours")
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(275, easing = easing), expandFrom = Alignment.Top) +
                fadeIn(tween(205, delayMillis = 45, easing = easing)),
            exit = shrinkVertically(tween(275, easing = easing), shrinkTowards = Alignment.Top) +
                fadeOut(tween(165, easing = easing)),
            label = "additional colour themes",
        ) {
            Box(Modifier.padding(top = 4.dp, bottom = 4.dp)
                .then(if (expanded) Modifier else Modifier.clearAndSetSemantics { })) {
                ColourGrid(additionalThemeColours, columns, selected, wallpaper,
                    enabled = expanded, onSelect = onSelect)
            }
        }
    }
}

@Composable
private fun ColourGrid(
    names: List<String>, columns: Int, selected: String, wallpaper: Pair<Color, Color>,
    enabled: Boolean = true, onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        names.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { name ->
                    ColourSwatch(name, selected == name, wallpaper, Modifier.weight(1f), enabled) { onSelect(name) }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ColourSwatch(name: String, active: Boolean, wallpaperColors: Pair<Color, Color>,
                         modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val swatchBg = if (name == WALLPAPER_THEME) {
        Modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(wallpaperColors.first, wallpaperColors.second)))
    } else {
        Modifier.background(accentFor(name))
    }
    Column(modifier.selectable(active, interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = enabled, role = Role.RadioButton, onClick = onClick).padding(vertical = 4.dp).semantics { contentDescription = "$name colour theme" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(CircleShape).then(swatchBg).border(if (active) 3.dp else 0.dp, if (active) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
            if (active) Icon(Icons.Outlined.Check, null, Modifier.size(26.dp), tint = Color.White)
        }
        Spacer(Modifier.height(6.dp))
        Text(name, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
}


@Composable
private fun TrialProviderSettings() {
    val repository = remember { MetadataRepository.shared }
    var selected by remember { mutableStateOf(repository.screenProviderName) }
    var clientId by remember { mutableStateOf("") }
    var hasClientId by remember { mutableStateOf(repository.hasTraktClientId) }
    val validId = clientId.trim().matches(Regex("[A-Za-z0-9_-]{16,160}"))
    Text("Movie and TV lookup", style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("trakt" to "Trakt", "tmdb" to "TMDB").forEach { (provider, label) ->
            FilterChip(selected = selected == provider, onClick = {
                repository.configureTrial(useTmdb = provider == "tmdb")
                selected = provider
            }, label = { Text(label) })
        }
    }
    if (selected == "trakt") {
        Text("Trakt search can include explicit titles. It preserves mature-rated and unrated results.",
            style = MaterialTheme.typography.bodySmall)
        Text(if (hasClientId && repository.hasBuiltInTrialId) "Development access is configured for this APK."
            else if (hasClientId) "Development Client ID saved on this device." else "Enter the authorized Expressive Lists development Client ID to enable Trakt lookups.",
            style = MaterialTheme.typography.bodySmall)
        SoftField(clientId, { clientId = it.take(160) }, "Trakt development Client ID")
        Row {
            TextButton(onClick = {
                repository.configureTrial(useTmdb = false, clientId = clientId.trim())
                clientId = ""; hasClientId = true
            }, enabled = validId) { Text("Save ID") }
            if (hasClientId) TextButton({
                repository.configureTrial(useTmdb = false, clientId = "")
                clientId = ""; hasClientId = false
            }) { Text("Clear ID") }
        }
    } else if (BuildConfig.METADATA_API_BASE_URL.isBlank()) {
        Text("This build has no TMDB comparison service configured.", style = MaterialTheme.typography.bodySmall)
    }
}
