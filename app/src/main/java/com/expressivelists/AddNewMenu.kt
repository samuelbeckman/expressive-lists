package com.expressivelists

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Measured against the real floating button, without moving or scaling any text. */
@Composable internal fun AddNewMenu(state: PanelState, content: @Composable ColumnScope.() -> Unit) {
    val progress = remember { Animatable(0f) }
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing
    val topInset = insets.getTop(density)
    val leftInset = insets.getLeft(density, androidx.compose.ui.unit.LayoutDirection.Ltr)
    val rightInset = insets.getRight(density, androidx.compose.ui.unit.LayoutDirection.Ltr)
    BackHandler { state.dismiss() }
    LaunchedEffect(state.expanded) {
        progress.animateTo(if (state.expanded) 1f else 0f, spring(dampingRatio = .82f, stiffness = 420f))
        if (!state.expanded) state.kind = null
    }
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .18f * progress.value.coerceIn(0f, 1f)))
            .pointerInput(Unit) { detectTapGestures { state.dismiss() } }
            .semantics { contentDescription = "Dismiss Add New menu"; onClick { state.dismiss(); true } })
        SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
            val button = state.bounds["floating-add"] ?: return@SubcomposeLayout layout(constraints.maxWidth, constraints.maxHeight) {}
            val margin = 20.dp.roundToPx()
            val gap = 12.dp.roundToPx()
            val width = minOf(380.dp.roundToPx(), constraints.maxWidth - leftInset - rightInset - margin * 2).coerceAtLeast(1)
            val available = (button.top.roundToInt() - topInset - gap - 12.dp.roundToPx()).coerceAtLeast(1)
            val panel = subcompose("actions") {
                val shape = RoundedCornerShape(26.dp)
                Column(Modifier.fillMaxWidth()
                    .graphicsLayer { translationY = (1f - progress.value) * 28.dp.toPx(); alpha = progress.value.coerceIn(0f, 1f) }
                    .drawWithContent { clipRect(left = -24.dp.toPx(), right = size.width + 24.dp.toPx(), bottom = size.height + 24.dp.toPx(), top = -24.dp.toPx() + (size.height + 48.dp.toPx()) * (1f - progress.value.coerceIn(0f, 1f))) { this@drawWithContent.drawContent() } }
                    .shadow(18.dp, shape, ambientColor = scheme.primary.copy(alpha = .12f), spotColor = Color.Black.copy(alpha = .24f))
                    .background(scheme.surfaceContainerHigh, shape)
                    .border(1.dp, scheme.onSurface.copy(alpha = .18f), shape)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .semantics { paneTitle = "Add New" }
                    .verticalScroll(rememberScrollState()).padding(8.dp), content = content)
            }.single().measure(Constraints(minWidth = width, maxWidth = width, maxHeight = available))
            val x = (button.center.x - width / 2f).coerceIn((leftInset + margin).toFloat(), (constraints.maxWidth - rightInset - margin - width).toFloat())
            val y = button.top - gap - panel.height
            state.bounds["add-new-panel"] = Rect(x, y, x + width, y + panel.height)
            val close = subcompose("close") {
                Box(Modifier.fillMaxSize().shadow(12.dp, CircleShape, ambientColor = scheme.primary.copy(alpha = .12f), spotColor = scheme.primary.copy(alpha = .25f))
                    .luminousElasticClickable(shape = CircleShape, onClick = { state.expanded = !state.expanded }), contentAlignment = Alignment.Center) {
                    FloatingAddFace(Modifier.fillMaxSize(), "Close Add New menu", rotation = 45f * progress.value)
                }
            }.single().measure(Constraints.fixed(button.width.roundToInt(), button.height.roundToInt()))
            layout(constraints.maxWidth, constraints.maxHeight) {
                panel.placeRelative(x.roundToInt(), y.roundToInt())
                close.placeRelative(button.left.roundToInt(), button.top.roundToInt())
            }
        }
    }
}

@Composable internal fun AddNewRow(title: String, subtitle: String, icon: ImageVector, tile: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(44.dp).background(tile, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(27.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable internal fun AddNewChoices(onList: () -> Unit, onGroup: () -> Unit) {
    AddNewRow("New list", "Collect books, films and more", Icons.Outlined.Checklist, Color(0xFF327D85), onList)
    HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .10f))
    AddNewRow("New group", "Organise your lists together", Icons.Outlined.Layers, Color(0xFF79638F), onGroup)
}
