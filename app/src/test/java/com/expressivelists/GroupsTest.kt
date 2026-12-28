package com.expressivelists

import org.junit.Assert.*
import org.junit.Test

class GroupsTest {
    @Test fun listsIconRoundTripsWithoutChangingLookupType() {
        val list = Collection(title = "Reading", kind = Kind.BOOK, appearance = Appearance(icon = "LISTS"))
        val data = AppData(listOf(list), groups = listOf(ListGroup(title = "Group", appearance = Appearance(icon = "LISTS"))))
        val restored = Codec.decode(Codec.encode(data))
        assertEquals(data, restored)
        assertEquals(Kind.BOOK, restored.lists.single().kind)
        assertEquals("LISTS", restored.groups.single().appearance.icon)
    }

    @Test fun appearanceMembershipAndArchiveRoundTrip() {
        val group = ListGroup(title = "Books", pinned = true, appearance = Appearance("Plum", "BOOK", "📚"))
        val list = Collection(title = "Read", kind = Kind.BOOK, groupId = group.id, year = 2026, pinned = true, appearance = Appearance("Forest", "TRAVEL"), entries = listOf(Entry(title = "Dune", rating = 4.5)))
        val data = AppData(listOf(list, list.copy(id = "archived", archived = true)), groups = listOf(group))
        assertEquals(data, Codec.decode(Codec.encode(data)))
        assertEquals(1, data.groupLists(group.id).size)
        assertEquals(1, data.groupLists(group.id).sumOf { it.entries.size })
        val renamed = data.copy(groups = listOf(group.copy(title = "Reading")))
        assertEquals(group.id, renamed.lists.first().groupId)
        val deleted = renamed.deleteGroup(group.id)
        assertTrue(deleted.groups.isEmpty())
        assertTrue(deleted.lists.all { it.groupId == null })
        assertEquals(data.lists.map { it.entries }, deleted.lists.map { it.entries })
    }
    @Test fun archivedViewIncludesGroupedLists() {
        val list = Collection(title = "Grouped", kind = Kind.BOOK, groupId = "books", archived = true)
        assertTrue(list.visibleAt(null, archivedView = true, searching = false))
        assertFalse(list.visibleAt("books", archivedView = false, searching = false))
        assertTrue(list.copy(archived = false).visibleAt("books", archivedView = false, searching = false))
        assertFalse(list.copy(archived = false).visibleAt(null, archivedView = false, searching = false))
    }
    @Test fun olderBackupLoadsStandalone() {
        val old = """{"version":1,"lists":[{"id":"old","title":"Books","kind":"BOOK","entries":[{"id":"e","title":"Dune","status":"Completed"}]}]}"""
        val data = Codec.decode(old)
        assertNull(data.lists.single().groupId)
        assertNull(data.lists.single().year)
        assertEquals(Appearance(), data.lists.single().appearance)
        assertEquals("Dune", data.lists.single().entries.single().title)
    }
    @Test fun movingAndRestoringRetainsContentsAndType() {
        val group = ListGroup(title = "Family")
        val list = Collection(title = "Films", kind = Kind.FILM, entries = listOf(Entry(title = "Arrival", rating = 5.0)))
        val moved = list.copy(groupId = group.id)
        val data = AppData(listOf(moved), groups = listOf(group))
        assertEquals(list.entries, data.groupLists(group.id).single().entries)
        assertEquals(Kind.FILM, moved.kind)
        assertTrue(data.copy(lists = listOf(moved.copy(archived = true))).groupLists(group.id).isEmpty())
        val restored = moved.copy(archived = true).copy(archived = false)
        assertEquals(moved, restored)
        val imported = ImportFile.decode(Codec.encode(data)).applyTo(AppData(emptyList()))
        assertEquals(data, imported)
        assertEquals(list, moved.copy(groupId = null))
    }
    @Test fun inlineGroupStatePersistsIndependentlyOfNavigationAndRenaming() {
        val group = ListGroup(id = "books", title = "Books")
        val other = ListGroup(id = "films", title = "Films")
        val data = AppData(emptyList(), Preferences(expandedGroups = listOf(group.id, other.id)), listOf(group, other))
        assertEquals(data, Codec.decode(Codec.encode(data)))
        assertEquals(listOf("books", "films"), Codec.decode(Codec.encode(data.copy(groups = listOf(group.copy(title = "Reading"), other)))).prefs.expandedGroups)
        assertEquals(0, PageRoute("home").depth)
        assertEquals(2, PageRoute("home", "child").depth)
    }
}
