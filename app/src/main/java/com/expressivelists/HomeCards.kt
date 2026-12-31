package com.expressivelists

import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton

private data class HomeCard(val list: Collection? = null, val group: ListGroup? = null, val children: List<Collection> = emptyList()) {
    val key get() = list?.let { listKey(it.id) } ?: groupKey(group!!.id)
}

/** Individual grid keys let each neighbour follow Clock's placement spring, including pinned lists. */
@Composable internal fun HomeCards(
    lists: List<Collection>, groups: List<ListGroup>, sorted: List<Collection>, data: AppData, dark: Boolean, createdKey: String?, onRevealed: () -> Unit, onSamples: () -> Unit, headerInset: Dp, header: @Composable () -> Unit, onArchive: () -> Unit, state: LazyGridState,
    onList: (Collection) -> Unit, onListEdit: (Collection) -> Unit,
    onGroupEdit: (ListGroup) -> Unit, onToggle: (ListGroup) -> Unit,
    wide: Boolean = false, browser: Boolean = false, activeListId: String? = null,
) {
    val allByGroup = remember(data.lists) { data.lists.filter { !it.archived && it.groupId != null }.groupBy { it.groupId!! } }
    val sortedByGroup = remember(sorted) { sorted.filter { it.groupId != null }.groupBy { it.groupId!! } }
    val existingListIds = remember(data.lists) { data.lists.mapTo(HashSet(data.lists.size)) { it.id } }
    val expandedGroups = remember(data.prefs.expandedGroups) { data.prefs.expandedGroups.toSet() }
    val source = remember(lists, groups, allByGroup) {
        lists.filter { it.pinned }.map { HomeCard(list = it) } +
            groups.map { HomeCard(group = it, children = allByGroup[it.id].orEmpty()) } +
            lists.filterNot { it.pinned }.map { HomeCard(list = it) }
    }
    val cards = rememberMovingCards(source, { it.key }, { card -> card.list == null || card.list.id !in existingListIds })
    if (!wide && createdKey != null) {
        LaunchedEffect(createdKey, cards) {
            val cardIndex = cards.indexOfFirst { it.value.key == createdKey }
            val index = if (cardIndex >= 0) cardIndex + 2 else -1
            if (index >= 0) {
                val visible = state.layoutInfo.visibleItemsInfo
                if (visible.isNotEmpty() && index !in visible.first().index..visible.last().index) state.scrollToItem(index)
                onRevealed()
            }
        }
    }
    LaunchedEffect(activeListId) {
        if (activeListId == null) return@LaunchedEffect
        val index = cards.indexOfFirst { card ->
            card.value.list?.id == activeListId || card.value.children.any { it.id == activeListId }
        }
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index + 2 }) {
            state.scrollToItem(index + 2)
        }
    }
    val selecting = LocalCardSelection.current?.active == true
    val gridColumns = GridCells.Fixed(if (!browser && !wide && data.prefs.grid) 2 else 1)
    val renderCard: @Composable (MovingCard<HomeCard>, Modifier) -> Unit = { item, modifier ->
        val card = item.value
        CardMotion(item.fresh, item.removedAt != null, modifier) {
            if (card.list != null) ListCard(card.list, data.prefs.showProgress, dark, data.prefs.grid && !wide && !browser,
                { onList(card.list) }, { onListEdit(card.list) }, adaptive = wide || browser,
                active = card.list.id == activeListId)
            else card.group?.let { g -> GroupStack(g, card.children,
                if (item.removedAt != null) card.children else sortedByGroup[g.id].orEmpty(),
                g.id in expandedGroups, data.prefs.showProgress, dark,
                { onToggle(g) }, { onGroupEdit(g) }, onList, onListEdit, existingListIds,
                browser = browser, activeListId = activeListId, reboundColumn = wide) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().cardScrollFalloff(androidx.compose.material3.MaterialTheme.colorScheme.background,
        selecting, headerInset + 14.dp, rampInset = (headerInset - 14.dp).coerceAtLeast(0.dp))) {
    val emptyInGrid = maxHeight < 520.dp * LocalDensity.current.fontScale
    val emptyContent: @Composable ColumnScope.() -> Unit = {
        EmptyState(Icons.Outlined.Checklist, if (data.lists.isEmpty()) "A little space for everything" else "No lists found",
            if (data.lists.isEmpty()) "Books to read. Places to go. Ideas to keep.\nCreate your first list with the + button." else "Try another search or change your filters.",
            if (data.lists.isEmpty()) "Try sample lists" else null, onSamples)
    }
    LazyVerticalGrid(columns = gridColumns, state = state,
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(top = if (browser) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (wide || browser) 96.dp else 136.dp)) {
        item(key = "home-heading", span = { GridItemSpan(maxLineSpan) }, contentType = "heading") { header() }
        item(key = "home-archive", span = { GridItemSpan(maxLineSpan) }, contentType = "archive") {
            val selecting = LocalCardSelection.current?.active == true
            val alpha by androidx.compose.animation.core.animateFloatAsState(if (selecting) 0f else 1f,
                androidx.compose.animation.core.tween(220), label = "archiveSelectionFade")
            Box(Modifier.fillMaxWidth().animateItem(fadeInSpec = null, fadeOutSpec = null,
                placementSpec = spring(stiffness = 380f, dampingRatio = .86f))) {
                TextButton(onArchive, enabled = !selecting, modifier = Modifier.graphicsLayer { this.alpha = alpha }
                    .then(if (selecting) Modifier.clearAndSetSemantics { } else Modifier)) { Text("Archived") }
            }
        }
        if (cards.isEmpty() && emptyInGrid) {
            item(key = "home-empty", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), content = emptyContent)
            }
        }
        if (wide && cards.isNotEmpty()) {
            item(key = "home-columns", contentType = "columns") {
                // Keep the visual reading order. Lane assignment depends on ordering,
                // so expanding a group cannot move cards between columns.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(2) { column ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            for (index in column until cards.size step 2) {
                                val item = cards[index]
                                key(item.value.key) {
                                    val reveal = remember { BringIntoViewRequester() }
                                    renderCard(item, Modifier.bringIntoViewRequester(reveal))
                                    if (item.value.key == createdKey) {
                                        LaunchedEffect(reveal) {
                                            withFrameNanos { }
                                            reveal.bringIntoView()
                                            onRevealed()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            items(cards, key = { it.value.key }, span = {
                GridItemSpan(if (it.value.group != null) maxLineSpan else 1)
            }, contentType = { if (it.value.group != null) "group" else "list" }) { item ->
                renderCard(item, Modifier.animateItem(fadeInSpec = null,
                    fadeOutSpec = androidx.compose.animation.core.tween(160),
                    placementSpec = spring(stiffness = 380f, dampingRatio = .86f)))
            }
        }
    }
    if (cards.isEmpty() && !emptyInGrid) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical)),
            content = emptyContent)
    }
    }
}
