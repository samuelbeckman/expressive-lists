@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.expressivelists

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Collection.cardColours get() = appearance.colour?.let { palette(it) } ?: kind.cardColours
val Collection.cardIcon get() = if (appearance.icon == "LISTS") Icons.Outlined.FormatListBulleted else Kind.entries.find { it.name == appearance.icon }?.icon ?: kind.icon
private val DefaultPalette: List<Color> = run {
    val base = Color(0xFF4D606C)
    listOf(base, androidx.compose.ui.graphics.lerp(base, Color.White, .16f), androidx.compose.ui.graphics.lerp(base, Color.Black, .18f))
}
private val CachedPalettes: Map<String, List<Color>> = mapOf(
    "Sage" to Color(0xFF466B57), "Lavender" to Color(0xFF68518B), "Ocean" to Color(0xFF086878),
    "Peach" to Color(0xFF995038), "Coral" to Color(0xFFA23E39), "Rose" to Color(0xFF963F68),
    "Amber" to Color(0xFF805D15), "Forest" to Color(0xFF225C3D), "Sky" to Color(0xFF22638F),
    "Indigo" to Color(0xFF404D91), "Plum" to Color(0xFF753F82),
).mapValues { (_, base) ->
    listOf(base, androidx.compose.ui.graphics.lerp(base, Color.White, .16f), androidx.compose.ui.graphics.lerp(base, Color.Black, .18f))
}
fun palette(name: String): List<Color> = CachedPalettes[name] ?: DefaultPalette

internal fun expandedGroupColours(collapsed: List<Color>): List<Color> {
    val base = collapsed.firstOrNull() ?: DefaultPalette.first()
    val luma = 0.299f * base.red + 0.587f * base.green + 0.114f * base.blue
    val grey = Color(luma, luma, luma, 1f)
    val muted = androidx.compose.ui.graphics.lerp(base, grey, 0.28f)
    return listOf(
        androidx.compose.ui.graphics.lerp(muted, Color.White, 0.15f),
        androidx.compose.ui.graphics.lerp(muted, Color.White, 0.23f),
        androidx.compose.ui.graphics.lerp(muted, Color.White, 0.05f),
    )
}

internal fun groupCardColours(collapsed: List<Color>, expandProgress: Float): List<Color> {
    val t = expandProgress.coerceIn(0f, 1f)
    if (t <= 0f) return collapsed
    val expanded = expandedGroupColours(collapsed)
    if (t >= 1f) return expanded
    return List(minOf(collapsed.size, expanded.size)) { i ->
        androidx.compose.ui.graphics.lerp(collapsed[i], expanded[i], t)
    }
}

internal fun expandedGroupHighlightColours(base: Color, expandProgress: Float): Pair<Color, Color> {
    val t = expandProgress.coerceIn(0f, 1f)
    val collapsed = Color.White.copy(alpha = 0.12f)
    if (t <= 0f) return collapsed to collapsed
    val tint = androidx.compose.ui.graphics.lerp(base, Color.White, 0.62f)
    val top = androidx.compose.ui.graphics.lerp(collapsed, tint.copy(alpha = 0.64f), t)
    val bottom = androidx.compose.ui.graphics.lerp(collapsed, tint.copy(alpha = 0.34f), t)
    return top to bottom
}

@Composable fun AppearanceEditor(value: Appearance, onChange: (Appearance) -> Unit) {
    Text("Appearance", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        colours.forEach { c -> FilterChip(value.colour == c, { onChange(value.copy(colour = c)) }, label = { Text(c) }, leadingIcon = { Box(Modifier.size(14.dp).background(palette(c).first(), RoundedCornerShape(7.dp))) }) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(value.icon == "LISTS", { onChange(value.copy(icon = "LISTS", emoji = "")) }, label = { Icon(Icons.Outlined.FormatListBulleted, "Lists") })
        Kind.entries.forEach { k -> FilterChip(value.icon == k.name, { onChange(value.copy(icon = k.name, emoji = "")) }, label = { Icon(k.icon, k.label) }) }
    }
    SoftField(value.emoji, { onChange(value.copy(emoji = it.take(16))) }, "Emoji (optional)")
    TextButton({ onChange(Appearance()) }) { Text("Reset appearance to default") }
}
val ListGroup.cardColours get() = appearance.colour?.let { palette(it) } ?: Kind.CUSTOM.cardColours

@Composable fun GroupCard(group: ListGroup, children: List<Collection>, onOpen: () -> Unit, onEdit: () -> Unit, stackPreview: Boolean = true, chevronRotation: Float = 0f, expandProgress: Float = 0f) {
    val headerList = remember(group.id, group.title, group.appearance) {
        Collection(id = "group-" + group.id, title = group.title, kind = Kind.CUSTOM, appearance = group.appearance.copy(icon = group.appearance.icon ?: "LISTS"))
    }
    val subtitle = remember(children) { groupCountLabel(children) }
    Box(Modifier.padding(bottom = if (stackPreview) 6.dp else 0.dp)) {
        if (stackPreview) Box(Modifier.matchParentSize().padding(horizontal = 10.dp).offset(y = 6.dp).background(group.cardColours.first().copy(alpha = .24f), RoundedCornerShape(26.dp)))
        ListCard(headerList, false, false, false, onOpen, onEdit,
            subtitle = subtitle, group = true, pinned = group.pinned, chevronRotation = chevronRotation, expandProgress = expandProgress)
    }
}
@Composable fun GroupEditor(existing: ListGroup?, onDismiss: () -> Unit, onSave: (ListGroup) -> Unit) {
    var title by rememberSaveable(existing?.id) { mutableStateOf(existing?.title ?: "") }
    var appearance by remember { mutableStateOf(existing?.appearance ?: Appearance()) }
    EditorHeading(if (existing == null) "New group" else "Edit group", "Organise lists in a space of their own.")
    SoftField(title, { title = it.take(160) }, "Group name")
    GroupCard((existing ?: ListGroup(title = title)).copy(title = title.ifBlank { "Group preview" }, appearance = appearance), emptyList(), {}, {})
    AppearanceEditor(appearance) { appearance = it }
    FormActions("Save group", title.isNotBlank(), onDismiss) { onSave((existing ?: ListGroup(title = title)).copy(title = title.trim(), appearance = appearance)) }
}

fun groupCountLabel(children: List<Collection>): String {
    val count = children.sumOf { it.entries.size }
    return "${children.size} ${if (children.size == 1) "list" else "lists"} · $count ${if (count == 1) "item" else "items"}"
}

fun Collection.visibleAt(group: String?, archivedView: Boolean, searching: Boolean) = archived == archivedView && (archivedView || searching || groupId == group)


// One measured lazy-list item owns the header, previews and children. The same cards
// travel between their tucked and open positions; no duplicate exit/enter layers.
// Spring displacement also measures the item, moving every subsequent item with it.
@Composable
fun GroupStack(
    group: ListGroup, allChildren: List<Collection>, children: List<Collection>,
    expanded: Boolean, showProgress: Boolean, dark: Boolean,
    onToggle: () -> Unit, onEdit: () -> Unit,
    onList: (Collection) -> Unit, onListEdit: (Collection) -> Unit, existingListIds: Set<String>,
) {
    val progress by animateFloatAsState(
        if (expanded) 1f else 0f,
        spring(dampingRatio = .72f, stiffness = 290f, visibilityThreshold = .001f),
        label = "group-stack-${group.id}",
    )
    // When collapsed and at rest, only the 6dp tucked edge peeks beneath the header; skip
    // composing all hidden interactive child ListCards until the group is actually opening.
    if (!expanded && progress < .001f) {
        val peekShape = remember { RoundedCornerShape(26.dp) }
        Box(Modifier.fillMaxWidth().padding(bottom = if (children.isEmpty()) 0.dp else 6.dp).semantics { stateDescription = "Collapsed" }) {
            if (children.isNotEmpty()) {
                val peekList = children.last()
                val colours = peekList.cardColours
                val brush = remember(colours) { androidx.compose.ui.graphics.Brush.verticalGradient(listOf(colours.first(), colours.last())) }
                Box(Modifier.matchParentSize().padding(horizontal = 12.dp).offset(y = if (children.size == 1) 3.dp else 6.dp)
                    .graphicsLayer { alpha = .32f }.background(brush, peekShape))
            }
            GroupCard(group, allChildren, onToggle, onEdit, stackPreview = false, chevronRotation = 0f)
        }
        return
    }
    val moving = rememberMovingCards(children, { it.id }, { it.id !in existingListIds })
    val slots = moving.mapIndexed { index, item -> key(item.value.id) {
        animateFloatAsState(index.toFloat(), spring(dampingRatio = .86f, stiffness = 380f), label = "childSlot").value
    } }
    val stackHeight by animateFloatAsState(if (moving.isEmpty()) 88f else moving.size * 124f, spring(dampingRatio = .86f, stiffness = 380f), label = "stackHeight")
    // Until the spring settles, only the stable group header is interactive.
    val interactive = expanded && kotlin.math.abs(progress - 1f) < .001f
    Layout(
        modifier = Modifier.fillMaxWidth().clipToBounds().semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        content = {
            if (moving.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(76.dp).padding(horizontal = 12.dp)
                    .then(if (!interactive) Modifier.clearAndSetSemantics { } else Modifier)
                    .graphicsLayer { alpha = progress.coerceIn(0f, 1f) },
                    contentAlignment = Alignment.CenterStart) {
                    Text(if (allChildren.isEmpty()) "Your group is ready. Add a list from its menu." else "No lists match your filters.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
             } else moving.forEach { item ->
                val list = item.value
                key(list.id) {
                    CardMotion(item.fresh, item.removedAt != null, Modifier.fillMaxWidth()
                        .then(if (!interactive) Modifier.clearAndSetSemantics { }.graphicsLayer { alpha = .32f + .68f * progress.coerceIn(0f, 1f) } else Modifier)) {
                        ListCard(list, showProgress, dark, false,
                            if (interactive) ({ onList(list) }) else null,
                            if (interactive) ({ onListEdit(list) }) else null)
                    }
                }
            }
            GroupCard(group, allChildren, onToggle, onEdit, stackPreview = false,
                chevronRotation = 90f * progress, expandProgress = progress.coerceIn(0f, 1f))
        },
    ) { measurables, constraints ->
        val inset = 12.dp.roundToPx()
        val gap = 12.dp.roundToPx()
        val width = constraints.maxWidth
        val header = measurables.last().measure(constraints.copy(minWidth = width, minHeight = 0))
        val cards = measurables.dropLast(1).map {
            it.measure(constraints.copy(minWidth = width - inset * 2, maxWidth = width - inset * 2, minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
        }
        val tucked = if (moving.isEmpty()) 0 else 6.dp.roundToPx()
        val openHeight = stackHeight.dp.roundToPx()
        val displacement = (tucked + (openHeight - tucked) * progress).roundToInt().coerceAtLeast(0)
        layout(width, header.height + displacement) {
            var openY = header.height + gap
            cards.forEachIndexed { index, card ->
                val tuckedY = if (moving.isEmpty()) header.height - card.height else (3.dp.roundToPx() * (index + 1)).coerceAtMost(tucked)
                val targetY = if (moving.isEmpty()) openY else header.height + gap + (slots[index] * (112.dp.roundToPx() + gap)).roundToInt()
                val y = (tuckedY + (targetY - tuckedY) * progress).roundToInt()
                card.placeRelative(inset, y)
                openY += card.height + gap
            }
            // Header always draws last and covers the gathering cards.
            header.placeRelative(0, 0)
        }
    }
}
