package com.expressivelists
import org.junit.Assert.*
import org.junit.Test
class DeletionUndoTest {
    private val g = ListGroup(id = "g", title = "Books")
    private val a = Collection(id = "a", title = "Reading", kind = Kind.BOOK, groupId = "g", entries = listOf(Entry(title = "Dune", rating = 4.5)))
    private val b = a.copy(id = "b", title = "Other", groupId = null)
    private val before = AppData(listOf(a,b), Preferences(expandedGroups = listOf("g")), listOf(g))
    @Test fun restoresDeletedListWithoutOverwritingLaterEdits() {
        val after = before.deleteCards(setOf(listKey("a")))
        val changed = after.copy(lists = listOf(b.copy(title = "Edited", pinned = true)))
        val restored = DeletionUndo(before, after, 5000).restore(changed)
        assertEquals(a, restored.lists.first()); assertEquals("Edited",restored.lists.last().title); assertTrue(restored.lists.last().pinned)
    }
    @Test fun restoresGroupAndMembershipIncludingArchivedChildren() {
        val data = before.copy(lists = before.lists + a.copy(id = "archived", archived = true))
        val deleted = data.deleteGroup("g")
        assertEquals(data, DeletionUndo(data,deleted,5000).restore(deleted))
    }
    @Test fun preservesMovesMadeAfterGroupDeletion() {
        val after = before.deleteGroup("g")
        val other = ListGroup(id = "other", title = "Other")
        val changed = after.copy(groups = listOf(other), lists = after.lists.map { if (it.id == "a") it.copy(groupId = "other") else it })
        val restored = DeletionUndo(before,after,5000).restore(changed)
        assertEquals("other",restored.lists.first().groupId)
        assertEquals(listOf(g,other),restored.groups)
    }
    @Test fun restoresBatchWithoutDuplicatingExistingIds() {
        val after = before.deleteCards(setOf(groupKey("g"),listKey("a")))
        val undo = DeletionUndo(before,after,5000)
        assertEquals(before,undo.restore(after))
        assertEquals(before,undo.restore(before))
    }
}
