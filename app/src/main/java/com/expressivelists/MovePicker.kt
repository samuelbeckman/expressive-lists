package com.expressivelists

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal sealed interface MoveDestination {
    val groupId: String?
    val label: String

    data object MyLists : MoveDestination {
        override val groupId: String? = null
        override val label: String = "My Lists"
    }

    data class Group(val id: String, val title: String) : MoveDestination {
        override val groupId: String = id
        override val label: String = title
    }
}

internal data class MovePickerModel(
    val eligibleLists: List<Collection>,
    val title: String,
    val contextTitle: String,
    val contextSubtitle: String,
    val showGroupContributionNote: Boolean,
    val currentDestination: MoveDestination?,
) {
    val singleList: Collection? get() = eligibleLists.singleOrNull()
}

internal fun moveConfirmLabel(destination: MoveDestination?): String =
    destination?.let { "Move to ${it.label}" } ?: "Move here"

internal fun canSelectMoveDestination(model: MovePickerModel, destination: MoveDestination): Boolean {
    if (model.eligibleLists.isEmpty()) return false
    return model.currentDestination?.groupId != destination.groupId || model.currentDestination == null
}

internal fun buildMovePickerModel(
    data: AppData,
    eligibleLists: List<Collection>,
    selectedGroupIds: Set<String> = emptySet(),
): MovePickerModel {
    val uniqueLists = eligibleLists.distinctBy { it.id }
    val groupsById = data.groups.associateBy { it.id }
    val showGroupNote = selectedGroupIds.isNotEmpty() && data.lists.any {
        !it.archived && it.groupId != null && it.groupId in selectedGroupIds
    }
    fun destinationFor(groupId: String?): MoveDestination =
        groupId?.let { groupsById[it] }?.let { MoveDestination.Group(it.id, it.title) } ?: MoveDestination.MyLists

    val distinctLocations = uniqueLists.map { destinationFor(it.groupId) }.distinctBy { it.groupId }
    val currentDestination = if (distinctLocations.size == 1) distinctLocations.first() else null

    val title = when (uniqueLists.size) {
        0 -> "Move lists"
        1 -> "Move list"
        else -> "Move ${uniqueLists.size} lists"
    }
    val single = uniqueLists.singleOrNull()
    val contextTitle = when {
        single != null -> single.title
        uniqueLists.isEmpty() -> "No active lists selected"
        else -> "${uniqueLists.size} lists selected"
    }
    val contextSubtitle = when {
        uniqueLists.isEmpty() -> "Select a list or a group with active lists"
        currentDestination != null -> "Currently in ${currentDestination.label}"
        else -> "From multiple locations"
    }
    return MovePickerModel(
        eligibleLists = uniqueLists,
        title = title,
        contextTitle = contextTitle,
        contextSubtitle = contextSubtitle,
        showGroupContributionNote = showGroupNote,
        currentDestination = currentDestination,
    )
}

internal fun AppData.moveSingleList(listId: String, destination: String?, now: Long = System.currentTimeMillis()): AppData {
    require(destination == null || groups.any { it.id == destination }) { "Group no longer exists." }
    return copy(lists = lists.map {
        if (it.id == listId && it.groupId != destination) it.copy(groupId = destination, updated = now) else it
    })
}

private fun groupTileIcon(group: ListGroup) =
    Collection(title = "", kind = Kind.CUSTOM, appearance = group.appearance.copy(icon = group.appearance.icon ?: "LISTS")).cardIcon

@Composable
internal fun ColumnScope.MoveDestinationPanel(
    data: AppData,
    eligibleLists: List<Collection>,
    selectedGroupIds: Set<String> = emptySet(),
    onDismiss: () -> Unit,
    onConfirm: (destinationGroupId: String?) -> Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val liveModel = remember(data.groups, eligibleLists, selectedGroupIds) {
        buildMovePickerModel(data, eligibleLists, selectedGroupIds)
    }
    val selectionKey = remember(eligibleLists, selectedGroupIds) {
        eligibleLists.map { it.id } to selectedGroupIds
    }
    var selected by remember(selectionKey) { mutableStateOf<MoveDestination?>(null) }
    var submitting by remember(selectionKey) { mutableStateOf(false) }
    var frozenModel by remember(selectionKey) { mutableStateOf<MovePickerModel?>(null) }
    val model = if (submitting) frozenModel ?: liveModel else liveModel

    // If the currently chosen destination disappears or becomes invalid after a live update, clear it.
    LaunchedEffect(data.groups, liveModel.currentDestination, submitting) {
        if (submitting) return@LaunchedEffect
        val chosen = selected ?: return@LaunchedEffect
        val exists = chosen is MoveDestination.MyLists || data.groups.any { it.id == chosen.groupId }
        if (!exists || !canSelectMoveDestination(liveModel, chosen)) selected = null
    }

    // Header (pinned above scrollable destinations)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = model.title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(
            onClick = { if (!submitting) onDismiss() },
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = "Close move picker",
                modifier = Modifier.size(22.dp),
                tint = scheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.height(2.dp))
    Text(
        text = "Choose a destination",
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant,
    )

    Spacer(Modifier.height(14.dp))
    MoveContextPreview(model)

    if (model.showGroupContributionNote) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Moves the lists inside your selected groups. The groups stay in place.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }

    Spacer(Modifier.height(14.dp))
    HorizontalDivider(color = scheme.onSurface.copy(alpha = 0.10f))
    Spacer(Modifier.height(10.dp))

    // Scrollable destinations list (fills only needed height, scrolls when tall/large font)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val myListsDest = MoveDestination.MyLists
        val myListsCurrent = model.currentDestination is MoveDestination.MyLists
        MoveDestinationRow(
            title = myListsDest.label,
            subtitle = "Outside any group",
            isCurrent = myListsCurrent,
            isSelected = selected is MoveDestination.MyLists,
            enabled = !submitting && canSelectMoveDestination(model, myListsDest),
            dark = dark,
            leading = {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (dark) Color.White.copy(alpha = 0.09f) else scheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Home,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = scheme.onSurfaceVariant,
                    )
                }
            },
            onSelect = { selected = myListsDest },
        )

        data.groups.forEach { group ->
            val dest = MoveDestination.Group(group.id, group.title)
            val isCurrent = model.currentDestination?.groupId == group.id
            val isSelected = selected?.groupId == group.id && selected is MoveDestination.Group
            val activeCount = data.groupLists(group.id).size
            val tileColor = group.cardColours.first()
            MoveDestinationRow(
                title = group.title,
                subtitle = "$activeCount ${if (activeCount == 1) "list" else "lists"}",
                isCurrent = isCurrent,
                isSelected = isSelected,
                enabled = !submitting && canSelectMoveDestination(model, dest),
                dark = dark,
                leading = {
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(tileColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (group.appearance.emoji.isNotBlank()) {
                            Text(group.appearance.emoji, fontSize = 20.sp)
                        } else {
                            Icon(
                                groupTileIcon(group),
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = Color.White,
                            )
                        }
                    }
                },
                onSelect = { selected = dest },
            )
        }
    }

    // Confirmation button (pinned below scrollable destinations)
    Spacer(Modifier.height(14.dp))
    val activeDestination = selected
    Button(
        onClick = {
            if (submitting || activeDestination == null || model.eligibleLists.isEmpty()) return@Button
            frozenModel = model
            submitting = true
            val succeeded = onConfirm(activeDestination.groupId)
            if (!succeeded) {
                submitting = false
                frozenModel = null
            }
        },
        enabled = activeDestination != null && model.eligibleLists.isNotEmpty() && !submitting,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = scheme.primary,
            contentColor = scheme.onPrimary,
            disabledContainerColor = scheme.onSurface.copy(alpha = 0.10f),
            disabledContentColor = scheme.onSurface.copy(alpha = 0.38f),
        ),
    ) {
        Text(
            text = moveConfirmLabel(activeDestination),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MoveContextPreview(model: MovePickerModel) {
    val scheme = MaterialTheme.colorScheme
    val single = model.singleList
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (single != null) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(single.cardColours.first()),
                contentAlignment = Alignment.Center,
            ) {
                if (single.appearance.emoji.isNotBlank()) {
                    Text(single.appearance.emoji, fontSize = 20.sp)
                } else {
                    Icon(
                        single.cardIcon,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = Color.White,
                    )
                }
            }
        } else {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.DriveFileMove,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = scheme.onPrimaryContainer,
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = model.contextTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = model.contextSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MoveDestinationRow(
    title: String,
    subtitle: String,
    isCurrent: Boolean,
    isSelected: Boolean,
    enabled: Boolean,
    dark: Boolean,
    leading: @Composable () -> Unit,
    onSelect: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val rowBg = if (isSelected) {
        scheme.primaryContainer.copy(alpha = if (dark) 0.44f else 0.52f)
    } else {
        Color.Transparent
    }
    val rowBorder = if (isSelected) {
        scheme.primary.copy(alpha = if (dark) 0.58f else 0.48f)
    } else {
        Color.Transparent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(rowBg, shape)
            .border(1.dp, rowBorder, shape)
            .then(
                if (isCurrent) {
                    Modifier.semantics { stateDescription = "Current location" }
                } else {
                    Modifier.selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = onSelect,
                    )
                },
            )
            .heightIn(min = 60.dp)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isCurrent) scheme.onSurface.copy(alpha = 0.72f) else scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isCurrent) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (dark) Color.White.copy(alpha = 0.09f) else scheme.surfaceContainerHigh)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Current",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        } else {
            MoveRadioIndicator(selected = isSelected)
        }
    }
}

@Composable
private fun MoveRadioIndicator(selected: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .padding(end = 4.dp)
            .size(22.dp)
            .border(
                width = if (selected) 2.dp else 1.5.dp,
                color = if (selected) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.58f),
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(10.dp)
                    .background(scheme.primary, CircleShape),
            )
        }
    }
}
