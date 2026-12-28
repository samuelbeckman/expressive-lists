package com.expressivelists

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal fun listMenuSubtitle(list: Collection): String {
    val count = "${list.entries.size} ${if (list.entries.size == 1) "item" else "items"}"
    return when {
        list.archived -> "Archived · $count"
        list.entries.isEmpty() -> count
        else -> "$count · ${list.done} completed"
    }
}

@Composable internal fun ListMenuHeader(list: Collection, close: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(48.dp).background(list.cardColours.first(), RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
            if (list.appearance.emoji.isNotBlank()) Text(list.appearance.emoji)
            else Icon(list.cardIcon, null, Modifier.size(28.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text(list.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listMenuSubtitle(list), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(close) { Icon(Icons.Outlined.Close, "Close list menu") }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .10f))
}

@Composable internal fun GroupMenuHeader(group: ListGroup, lists: List<Collection>, close: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(48.dp).background(palette(group.appearance.colour ?: "Ocean").first(), RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
            if (group.appearance.emoji.isNotBlank()) Text(group.appearance.emoji)
            else Icon(Collection(title = "", kind = Kind.CUSTOM, appearance = group.appearance.copy(icon = group.appearance.icon ?: "LISTS")).cardIcon, null, Modifier.size(28.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text(group.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(groupCountLabel(lists), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(close) { Icon(Icons.Outlined.Close, "Close group menu") }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .10f))
}
@Composable internal fun GroupMenuAction(title: String, icon: ImageVector, chevron: Boolean = false, destructive: Boolean = false, action: () -> Unit) {
    val color = if (destructive) Color(0xFFEF7775) else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().clickable(onClick = action).heightIn(min = 52.dp).padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null, Modifier.size(24.dp), tint = color)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = color)
        if (chevron) Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable internal fun GroupMenuPosition(index: Int, count: Int, move: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Outlined.SwapVert, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface)
        Text("Position", Modifier.weight(1f).padding(start = 8.dp), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
        FilledTonalIconButton({ move(-1) }, enabled = index > 0, shape = RoundedCornerShape(14.dp)) { Icon(Icons.Outlined.ArrowUpward, "Move group up") }
        FilledTonalIconButton({ move(1) }, enabled = index >= 0 && index < count - 1, shape = RoundedCornerShape(14.dp)) { Icon(Icons.Outlined.ArrowDownward, "Move group down") }
    }
}
