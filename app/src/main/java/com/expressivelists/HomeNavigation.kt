package com.expressivelists

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Add
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun FloatingAddButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(72.dp).panelSource("floating-add")
            .shadow(12.dp, CircleShape, clip = false, ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = .12f), spotColor = MaterialTheme.colorScheme.primary.copy(alpha = .25f))
            .luminousElasticClickable(shape = CircleShape, maxStretchPercent = .08f, maxTranslateDp = 2.dp, onClick = onClick)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) { FloatingAddFace(Modifier.matchParentSize(), label) }
}

/** Non-interactive preview rendered on the underlying Home layer during predictive back from pages without Add. */
@Composable
internal fun FloatingAddButtonPreview() {
    Box(
        Modifier.size(72.dp)
            .shadow(12.dp, CircleShape, clip = false, ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = .12f), spotColor = MaterialTheme.colorScheme.primary.copy(alpha = .25f))
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) { FloatingAddFace(Modifier.matchParentSize()) }
}

/** The same glass painter is used by the real button and its reverse-morph endpoint. */
@Composable
internal fun FloatingAddFace(modifier: Modifier, label: String? = null, rotation: Float = 0f) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    Box(modifier.glass(CircleShape, MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (dark) .72f else .58f), .92f, shadowElevation = 0.dp), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Add, label, Modifier.size(31.dp).rotate(rotation), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
internal fun HomeHeader(
    onFiltersOpen: (Boolean) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    wide: Boolean = false,
) {
    val fontScale = LocalDensity.current.fontScale
    val colors = IconButtonDefaults.iconButtonColors(
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .65f),
        contentColor = MaterialTheme.colorScheme.onSurface,
    )
    val controls: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onSearch, Modifier.size(48.dp).homeSearchSource(), colors = colors) { Icon(Icons.Outlined.Search, "Search") }
            IconButton({ onFiltersOpen(true) }, Modifier.size(48.dp).panelSource("filters"), colors = colors) { Icon(Icons.Outlined.FilterList, "Filters") }
            IconButton(onSettings, Modifier.size(48.dp), colors = colors) { Icon(Icons.Outlined.Settings, "Settings") }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = if (wide) 6.dp else 22.dp, bottom = if (wide) 8.dp else 26.dp).homeSearchHeaderFade()) {
        // Keep all touch targets intact; move controls onto a second row when text needs room.
        if (maxWidth >= (180 * fontScale + 152).dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("My Lists", Modifier.weight(1f), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                controls()
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("My Lists", fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { controls() }
            }
        }
    }
}

@Composable
internal fun FilterControls(
    type: String, status: String, prefs: Preferences,
    onType: (String) -> Unit, onStatus: (String) -> Unit, onPreferences: (Preferences) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Type", style = MaterialTheme.typography.labelLarge)
        TypeChips(type, includeAll = true, onChoose = onType)
        Text("Status", style = MaterialTheme.typography.labelLarge)
        SelectionChips(status, listOf("All", "In Progress", "Completed"), onStatus)
        Text("Sort by", style = MaterialTheme.typography.labelLarge)
        SelectionChips(prefs.sort, sorts) { onPreferences(prefs.copy(sort = it)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Show progress", Modifier.weight(1f))
            Switch(prefs.showProgress, { onPreferences(prefs.copy(showProgress = it)) })
        }
    }
}

@Composable
internal fun PanelIconButton(id: String, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).panelSource(id)
        .luminousElasticClickable(shape = CircleShape, onClick = onClick)
        .glass(CircleShape, MaterialTheme.colorScheme.surfaceContainerHigh, .7f, shadowElevation = 3.dp), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.primary)
    }
}


/** Shared endpoint painter for card controls and their panel's closing replica. */
@Composable
internal fun CardOverflowGlyph(label: String? = null, tint: Color = Color.White) {
    Icon(Icons.Outlined.MoreHoriz, label, Modifier.size(24.dp), tint = tint)
}
