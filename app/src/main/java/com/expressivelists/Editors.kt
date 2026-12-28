@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.expressivelists

import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun SelectionChips(value: String, choices: List<String>, onChoose: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { choice -> FilterChip(value == choice, { onChoose(choice) }, label = { Text(choice) }, shape = RoundedCornerShape(14.dp), border = chipBorder(value == choice), colors = chipColors()) }
    }
}

@Composable
internal fun TypeChips(value: String, includeAll: Boolean = false, onChoose: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (includeAll) FilterChip(value == "All", { onChoose("All") }, label = { Text("All") }, shape = RoundedCornerShape(14.dp), border = chipBorder(value == "All"), colors = chipColors())
        Kind.entries.forEach { kind ->
            FilterChip(value == kind.label, { onChoose(kind.label) }, label = { Text(kind.label) },
                leadingIcon = { Icon(kind.icon, null, Modifier.size(18.dp)) }, shape = RoundedCornerShape(14.dp), border = chipBorder(value == kind.label), colors = chipColors())
        }
    }
}

@Composable
internal fun EditorHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun SoftField(value: String, onValueChange: (String) -> Unit, label: String, lines: Int = 1, capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences, modifier: Modifier = Modifier) {
    TextField(value, onValueChange, label = { Text(label) }, modifier = modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(capitalization = capitalization),
        singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 6,
        shape = RoundedCornerShape(18.dp), colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = .08f),
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ))
}

@Composable
internal fun FormActions(label: String, enabled: Boolean, onDismiss: () -> Unit, onSave: () -> Unit) {
    // Vertical actions remain legible even at the largest accessibility font sizes.
    Button(onSave, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = RoundedCornerShape(18.dp)) { Text(label) }
    TextButton(onDismiss, Modifier.fillMaxWidth()) { Text("Cancel") }
}

@Composable
internal fun ListEditorForm(existing: Collection?, onDismiss: () -> Unit, onSave: (Collection) -> Unit, onDelete: (Collection) -> Unit, groups: List<ListGroup> = emptyList(), defaultGroup: String? = null, onCreateGroup: (ListGroup) -> Unit = {}) {
    var title by rememberSaveable(existing?.id) { mutableStateOf(existing?.title ?: "") }
    var kind by rememberSaveable(existing?.id) { mutableStateOf(existing?.kind?.name ?: "BOOK") }
    var groupId by rememberSaveable(existing?.id) { mutableStateOf(if (existing != null) existing.groupId else defaultGroup) }
    var year by rememberSaveable(existing?.id) { mutableStateOf(existing?.year?.toString() ?: "") }
    var appearance by remember { mutableStateOf(existing?.appearance ?: Appearance()) }
    var hideCompleted by rememberSaveable(existing?.id) { mutableStateOf(existing?.hideCompleted ?: false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    EditorHeading(if (existing == null) "New list" else "Edit list", "A little space for what matters.")
    SoftField(title, { title = it.take(160) }, "List name")
    Text("List type", style = MaterialTheme.typography.labelLarge)
    TypeChips(Kind.valueOf(kind).label) { label -> kind = Kind.entries.first { it.label == label }.name }
    var newGroup by remember { mutableStateOf(false) }
    var newGroupName by rememberSaveable { mutableStateOf("") }
    if (newGroup) AlertDialog(onDismissRequest = { newGroup = false }, title = { Text("New group") }, text = { SoftField(newGroupName, { newGroupName = it.take(160) }, "Group name") }, confirmButton = { TextButton(enabled = newGroupName.isNotBlank(), onClick = { val g = ListGroup(title = newGroupName.trim()); onCreateGroup(g); groupId = g.id; newGroup = false; newGroupName = "" }) { Text("Create group") } }, dismissButton = { TextButton({ newGroup = false }) { Text("Cancel") } })
    var groupMenu by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ groupMenu = true }) { Text("Group: " + (groups.find { it.id == groupId }?.title ?: "None")) }
        DropdownMenu(groupMenu, { groupMenu = false }) {
            DropdownMenuItem(text = { Text("None") }, onClick = { groupId = null; groupMenu = false })
            groups.forEach { g -> DropdownMenuItem(text = { Text(g.title) }, onClick = { groupId = g.id; groupMenu = false }) }
            DropdownMenuItem(text = { Text("Create new group") }, onClick = { groupMenu = false; newGroup = true })
        }
    }
    SoftField(year, { year = it.filter(Char::isDigit).take(4) }, "Year (optional)")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
            value = hideCompleted, role = androidx.compose.ui.semantics.Role.Switch,
            onValueChange = { hideCompleted = it },
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("Hide completed")
        Switch(checked = hideCompleted, onCheckedChange = null)
    }
    ListCard(Collection(title = title.ifBlank { "List preview" }, kind = Kind.valueOf(kind), appearance = appearance), true, false, false, null, null)
    AppearanceEditor(appearance) { appearance = it }
    FormActions(if (existing == null) "Create list" else "Save changes", title.isNotBlank() && (year.isEmpty() || year.toIntOrNull() in 1..9999), onDismiss) { onSave((existing ?: Collection(title = title, kind = Kind.valueOf(kind))).copy(title = title.trim(), kind = Kind.valueOf(kind), groupId = groupId, year = year.toIntOrNull(), appearance = appearance, hideCompleted = hideCompleted)) }
    if (existing != null) {
        if (confirmDelete) {
            Text("Delete this list and its ${existing.entries.size} items? This cannot be undone.", color = MaterialTheme.colorScheme.error)
            Button({ onDelete(existing) }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Delete list") }
            TextButton({ confirmDelete = false }) { Text("Keep list") }
        } else TextButton({ confirmDelete = true }) { Text("Delete list", color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun chipBorder(selected: Boolean) = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (selected) .22f else .08f))

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
)
