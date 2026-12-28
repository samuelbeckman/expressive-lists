package com.expressivelists

import org.junit.Assert.*
import org.junit.Test

class BatchCardsTest {
    @Test fun batchPinTogglesExplicitCardsAndPreservesChildren() {
        val group = ListGroup(id = "g", title = "Group")
        val child = Collection(id = "child", title = "Child", kind = Kind.BOOK, groupId = "g")
        val loose = Collection(id = "loose", title = "Loose", kind = Kind.FILM, pinned = true)
        val data = AppData(listOf(child, loose), groups = listOf(group))
        val keys = setOf(groupKey("g"), listKey("loose"))
        val pinned = data.pinCards(keys)
        assertTrue(pinned.groups.single().pinned)
        assertTrue(pinned.lists.last().pinned)
        assertEquals(child, pinned.lists.first())
        val unpinned = pinned.pinCards(keys)
        assertFalse(unpinned.groups.single().pinned)
        assertFalse(unpinned.lists.last().pinned)
        assertEquals(unpinned, Codec.decode(Codec.encode(unpinned)))
    }

    private val group = ListGroup(id = "g", title = "2026")
    private val target = ListGroup(id = "target", title = "Family")
    private val child = Collection(id = "child", title = "Read", kind = Kind.BOOK, groupId = "g", pinned = true, year = 2026,
        appearance = Appearance("Rose", "TV", "📚"), entries = listOf(Entry(title = "Dune", rating = 4.5, notes = "Keep me")))
    private val archived = child.copy(id = "archived", archived = true)
    private val loose = child.copy(id = "loose", groupId = null)
    private val data = AppData(listOf(child, archived, loose), Preferences(expandedGroups = listOf("g")), listOf(group, target))

    @Test fun moveGroupAndExplicitChildDeduplicatesAndPreservesEverything() {
        val keys = setOf(groupKey("g"), listKey("child"), listKey("loose"))
        assertEquals(2, data.batchLists(keys).size)
        val moved = data.moveCards(keys, "target")
        assertEquals(listOf(child.copy(groupId = "target"), archived, loose.copy(groupId = "target")), moved.lists)
        assertEquals(data.groups, moved.groups)
        assertTrue("target" in moved.prefs.expandedGroups)
        assertEquals(moved, Codec.decode(Codec.encode(moved)))
    }
    @Test fun deletingGroupKeepsActiveAndArchivedContents() {
        val deleted = data.deleteCards(setOf(groupKey("g")))
        assertEquals(data.lists.map { it.copy(groupId = null) }, deleted.lists)
        assertEquals(listOf(target), deleted.groups)
        assertFalse("g" in deleted.prefs.expandedGroups)
    }
    @Test fun deletingGroupAndExplicitListOnlyDeletesExplicitList() {
        val deleted = data.deleteCards(setOf(groupKey("g"), listKey("child")))
        assertEquals(listOf(archived.copy(groupId = null), loose), deleted.lists)
        assertEquals(listOf(target), deleted.groups)
    }
    @Test fun moveBackToHomePreservesPinAppearanceAndContents() {
        assertEquals(child.copy(groupId = null), data.moveCards(setOf(listKey("child")), null).lists.first())
        assertEquals(data, data.moveCards(setOf(listKey("child")), "g"))
    }
    @Test(expected = IllegalArgumentException::class) fun invalidDestinationCannotOrphanLists() {
        data.moveCards(setOf(listKey("child")), "missing")
    }
    @Test fun staleSelectionsAndEmptySelectionsAreHarmless() {
        assertEquals(data, data.deleteCards(setOf(listKey("missing"), groupKey("missing"))))
        assertEquals(data, data.deleteCards(emptySet()))
        assertEquals(data, data.moveCards(emptySet(), null))
    }
}
