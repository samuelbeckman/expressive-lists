package com.expressivelists

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal fun listKey(id: String) = "list:$id"
internal fun groupKey(id: String) = "group:$id"
internal fun AppData.batchLists(keys: Set<String>): List<Collection> = lists.filter {
    listKey(it.id) in keys || (!it.archived && it.groupId?.let { id -> groupKey(id) in keys } == true)
}
internal fun AppData.moveCards(keys: Set<String>, destination: String?): AppData {
    require(destination == null || groups.any { it.id == destination }) { "Group no longer exists." }
    val ids = batchLists(keys).map { it.id }.toSet()
    return copy(lists = lists.map { if (it.id in ids && it.groupId != destination) it.copy(groupId = destination) else it },
        prefs = if (destination == null) prefs else prefs.copy(expandedGroups = (prefs.expandedGroups + destination).distinct()))
}
internal fun AppData.deleteCards(keys: Set<String>): AppData {
    val removedGroups = groups.filter { groupKey(it.id) in keys }.map { it.id }.toSet()
    return copy(groups = groups.filterNot { it.id in removedGroups },
        lists = lists.filterNot { listKey(it.id) in keys }.map { if (it.groupId in removedGroups) it.copy(groupId = null) else it },
        prefs = prefs.copy(expandedGroups = prefs.expandedGroups.filterNot { it in removedGroups }))
}
internal fun AppData.pinCards(keys: Set<String>): AppData {
    val allPinned = lists.filter { listKey(it.id) in keys }.all { it.pinned } && groups.filter { groupKey(it.id) in keys }.all { it.pinned }
    return copy(lists = lists.map { if (listKey(it.id) in keys) it.copy(pinned = !allPinned) else it },
        groups = groups.map { if (groupKey(it.id) in keys) it.copy(pinned = !allPinned) else it })
}
@Immutable internal data class CardSelection(val active: Boolean, val keys: Set<String>, val toggle: (String) -> Unit, val begin: (String) -> Unit)
internal val LocalCardSelection = compositionLocalOf<CardSelection?> { null }

@Composable internal fun BatchToolbar(count: Int, onClose: () -> Unit, onMove: () -> Unit, onDelete: () -> Unit, onPin: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 26.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClose) { Icon(Icons.Outlined.Close, "Exit selection") }
        Text("$count selected", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        IconButton(onPin, enabled = count > 0) { Icon(Icons.Outlined.PushPin, "Pin or unpin selected") }
        IconButton(onMove, enabled = count > 0, modifier = Modifier.panelSource("batch-move")) { Icon(Icons.Outlined.DriveFileMove, "Move selected") }
        IconButton(onDelete, enabled = count > 0, modifier = Modifier.panelSource("batch-delete")) { Icon(Icons.Outlined.DeleteOutline, "Delete selected") }
    }
}
