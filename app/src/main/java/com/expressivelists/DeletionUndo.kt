package com.expressivelists

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

internal class UndoState : ViewModel() { val pending = mutableStateOf<DeletionUndo?>(null) }

/** Restore only the deletion delta, never overwrite edits made during the Undo window. */
internal data class DeletionUndo(val before: AppData, val after: AppData, val deadline: Long = SystemClock.elapsedRealtime() + 5000) {
    val listIds = before.lists.map { it.id }.toSet() - after.lists.map { it.id }.toSet()
    val groupIds = before.groups.map { it.id }.toSet() - after.groups.map { it.id }.toSet()
    val label get() = if (groupIds.isEmpty()) "${listIds.size} ${if (listIds.size == 1) "list" else "lists"} deleted" else if (listIds.isEmpty()) "${groupIds.size} ${if (groupIds.size == 1) "group" else "groups"} deleted" else "Cards deleted"
    fun restore(current: AppData): AppData {
        val groups = current.groups.toMutableList()
        before.groups.forEachIndexed { index, g -> if (g.id in groupIds && groups.none { it.id == g.id }) groups.add(index.coerceAtMost(groups.size), g) }
        val lists = current.lists.toMutableList()
        before.lists.forEachIndexed { index, l -> if (l.id in listIds && lists.none { it.id == l.id }) lists.add(index.coerceAtMost(lists.size), l.copy(groupId = l.groupId?.takeIf { id -> groups.any { it.id == id } })) }
        val membership = before.lists.filter { it.groupId in groupIds }.associate { it.id to it.groupId }
        return current.copy(groups = groups, lists = lists.map { l -> if (l.id in membership && l.groupId == null) l.copy(groupId = membership[l.id]) else l },
            prefs = current.prefs.copy(expandedGroups = (current.prefs.expandedGroups + before.prefs.expandedGroups.filter { it in groupIds }).distinct()))
    }
}

@Composable internal fun DeletionUndoBar(undo: DeletionUndo, onUndo: () -> Unit, onExpired: () -> Unit) {
    var remaining by remember(undo) { mutableFloatStateOf(((undo.deadline - SystemClock.elapsedRealtime()) / 5000f).coerceIn(0f, 1f)) }
    LaunchedEffect(undo) {
        while (true) {
            withFrameNanos { }
            remaining = ((undo.deadline - SystemClock.elapsedRealtime()) / 5000f).coerceIn(0f, 1f)
            if (remaining <= 0f) { onExpired(); break }
        }
    }
    val colour = MaterialTheme.colorScheme.primary
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 6.dp, shadowElevation = 8.dp) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).widthIn(max = 420.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(32.dp).semantics { contentDescription = "Undo expires in ${ceil(remaining * 5).toInt()} seconds" }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) { drawArc(colour.copy(alpha = .15f), 0f, 360f, false, style = Stroke(3.dp.toPx())); drawArc(colour, -90f, remaining * 360, false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)) }
                Text(ceil(remaining * 5).toInt().coerceAtLeast(1).toString(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.clearAndSetSemantics { })
            }
            Text(undo.label, style = MaterialTheme.typography.bodyMedium)
            TextButton(onUndo, enabled = remaining > 0f) { Text("Undo") }
        }
    }
}
