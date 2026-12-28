package com.expressivelists

import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
    if (createdKey != null) {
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
    val selecting = LocalCardSelection.current?.active == true
    val gridColumns = remember(data.prefs.grid) { GridCells.Fixed(if (data.prefs.grid) 2 else 1) }
    Box(Modifier.fillMaxSize().cardScrollFalloff(androidx.compose.material3.MaterialTheme.colorScheme.background, selecting, headerInset + 14.dp, rampInset = (headerInset - 14.dp).coerceAtLeast(0.dp))) {
    LazyVerticalGrid(columns = gridColumns, state = state,
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 136.dp)) {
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
        items(cards, key = { it.value.key }, span = { GridItemSpan(if (it.value.group != null) maxLineSpan else 1) }, contentType = { if (it.value.group != null) "group" else "list" }) { item ->
            val card = item.value
            CardMotion(item.fresh, item.removedAt != null,
                Modifier.animateItem(fadeInSpec = null, fadeOutSpec = androidx.compose.animation.core.tween(160), placementSpec = spring(stiffness = 380f, dampingRatio = .86f))) {
                if (card.list != null) ListCard(card.list, data.prefs.showProgress, dark, data.prefs.grid,
                    { onList(card.list) }, { onListEdit(card.list) })
                else card.group?.let { g -> GroupStack(g, card.children,
                    if (item.removedAt != null) card.children else sortedByGroup[g.id].orEmpty(),
                    g.id in expandedGroups, data.prefs.showProgress, dark,
                    { onToggle(g) }, { onGroupEdit(g) }, onList, onListEdit, existingListIds) }
            }
        }
    }
    if (cards.isEmpty()) Column(Modifier.fillMaxSize().padding(top = headerInset + 48.dp)) {
        EmptyState(Icons.Outlined.Checklist, if (data.lists.isEmpty()) "A little space for everything" else "No lists found",
            if (data.lists.isEmpty()) "Books to read. Places to go. Ideas to keep.\nCreate your first list with the + button." else "Try another search or change your filters.",
            if (data.lists.isEmpty()) "Try sample lists" else null, onSamples)
    }
    }
}
