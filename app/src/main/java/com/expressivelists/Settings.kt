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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable internal fun SettingsScreen(prefs: Preferences, onBack: () -> Unit, onChange: (Preferences) -> Unit, onExport: () -> Unit, onImport: () -> Unit, onInfo: (String) -> Unit, accountSync: AutomaticSync) {
    val panels = LocalPanels.current
    val context = androidx.compose.ui.platform.LocalContext.current

    var debugVisible by rememberSaveable { mutableStateOf(false) }
    val settingsScroll = rememberScrollState()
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
    Column(Modifier.verticalScroll(settingsScroll).padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            FilledIconButton(onBack, Modifier.size(52.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
                Icon(Icons.Outlined.ArrowBack, "Back to My Lists", Modifier.size(26.dp))
            }
            Text("Settings", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
        }
        if (!BuildConfig.PUBLIC_LOCAL) SettingsGroup("Account") {
            if (BuildConfig.TRAKT_TRIAL || BuildConfig.SYNC_DISABLED) {
                Text("Account sync is paused in this build.", Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium)
            } else AccountSettingsRow(accountSync)
        }
        SettingsGroup("Data") {
            Setting(Icons.Outlined.FileUpload, "Export Data", "Back up your lists, items and settings", "") { onExport() }
            if (!BuildConfig.TRAKT_STAGING) {
                InsetDivider()
                Setting(Icons.Outlined.FileDownload, "Import Data", "Import Expressive Lists or Listy JSON", "") { onImport() }
            }
        }
        SettingsGroup("Appearance") {
            SettingPanelRow("settings-theme", prefs)
            InsetDivider()
            ColourThemePicker(prefs.colour) { onChange(prefs.copy(colour = it)) }
        }
        SettingsGroup("Preferences") {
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
        SettingsGroup("About") {
            SettingPanelRow("settings-data", prefs)
            InsetDivider()
            val identity = settingsIdentity("settings-about", prefs)
            Box(Modifier.fillMaxWidth().panelSource("settings-about").clip(RoundedCornerShape(20.dp))
                .combinedClickable(onClick = { panels.show("settings-about", "settings-about") }, onLongClick = { if (BuildConfig.DEBUG && !BuildConfig.TRAKT_TRIAL && !BuildConfig.TRAKT_STAGING) { if (!debugVisible) debugCollapsedScroll = settingsScroll.value; debugVisible = !debugVisible } })) {
                SettingsRowFace(identity.icon, identity.title, identity.subtitle, identity.value)
            }
        }
        AnimatedVisibility(BuildConfig.DEBUG && debugVisible, enter = expandVertically(spring(dampingRatio = .9f, stiffness = 260f)) + fadeIn(), exit = shrinkVertically(spring(dampingRatio = .9f, stiffness = 260f)) + fadeOut()) {
            SettingsGroup("Debug") {
                Setting(Icons.Outlined.PlayArrow, "Launch animation preview", "Replay the launch icon", "") {
                    context.startActivity(android.content.Intent().setClassName(context, "com.expressivelists.LaunchPreviewActivity"))
                }
            }
        }

    }

}

/** One shared, opaque rounded group; rows do not paint nested rectangular surfaces. */
@Composable private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(lerp(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface, .045f)).padding(top = 18.dp, bottom = 8.dp)) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        Spacer(Modifier.height(4.dp))
        content()
    }
}
@Composable private fun InsetDivider() {
    HorizontalDivider(Modifier.padding(start = 74.dp, end = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
}
@Composable private fun SettingIcon(icon: ImageVector) {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}
@Composable private fun SettingText(title: String, subtitle: String, modifier: Modifier = Modifier) {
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
    Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingIcon(icon)
        SettingText(title, subtitle, Modifier.weight(1f).padding(horizontal = 14.dp))
        if (value.isNotEmpty()) Box(Modifier.widthIn(max = 106.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        } else Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
            if (BuildConfig.PUBLIC_LOCAL) {
                Text("Lists and settings live on this device. Online searches send the search text to Trakt or Open Library, and their image servers supply artwork. Backup files can include notes, metadata and artwork. Choose where to store them and who can access them.")
                if (BuildConfig.PUBLIC_PRIVACY_URL.isNotBlank()) {
                    val uri = androidx.compose.ui.platform.LocalUriHandler.current
                    TextButton({ uri.openUri(BuildConfig.PUBLIC_PRIVACY_URL) }) { Text("Privacy policy") }
                }
                TextButton(panels::dismiss) { Text("Done") }
                return
            }
        }
        "settings-sources" -> {
            androidx.activity.compose.BackHandler { panels.replace("settings-about") }
            if (BuildConfig.TRAKT_LOOKUP_ENABLED) {
                if (!BuildConfig.PUBLIC_LOCAL) TrialProviderSettings()
                ProviderAttribution("trakt")
            }
            if (!BuildConfig.PUBLIC_LOCAL) ProviderAttribution("tmdb")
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
@Composable private fun ColourThemePicker(selected: String, onSelect: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    var viewportWidth by remember { mutableIntStateOf(0) }
    val wallpaperColors = wallpaperSwatchColors(context)
    LaunchedEffect(selected, viewportWidth) {
        if (viewportWidth > 0) {
            val centre = with(density) { (16 + themeColours.indexOf(selected).coerceAtLeast(0) * 84 + 38).dp.toPx() }
            scroll.animateScrollTo((centre - viewportWidth / 2f).toInt().coerceAtLeast(0))
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            SettingIcon(Icons.Outlined.Palette)
            SettingText("Colour theme", "Personalise the look of the app", Modifier.padding(start = 14.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().onSizeChanged { viewportWidth = it.width }.horizontalScroll(scroll).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            themeColours.forEach { name ->
                val active = name == selected
                val swatchBg = if (name == WALLPAPER_THEME) {
                    Modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(wallpaperColors.first, wallpaperColors.second)))
                } else {
                    Modifier.background(accentFor(name))
                }
                Column(Modifier.width(76.dp).selectable(active, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.RadioButton, onClick = { onSelect(name) }).padding(vertical = 4.dp).semantics { contentDescription = "$name colour theme" }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(56.dp).clip(CircleShape).then(swatchBg).border(if (active) 3.dp else 0.dp, if (active) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                        if (active) Icon(Icons.Outlined.Check, null, Modifier.size(26.dp), tint = Color.White)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(name, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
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
