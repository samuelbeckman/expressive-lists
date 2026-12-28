package com.expressivelists

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test

class MovePickerAndGroupAppearanceTest {
    private fun chroma(c: Color): Float = maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)
    private fun contrastWithWhite(c: Color): Float = 1.05f / (c.luminance() + 0.05f)

    @Test
    fun expandedGroupColoursWorkAcrossEntirePaletteAndRemainReadable() {
        val allNames = colours + listOf("UnknownFallback")
        allNames.forEach { name ->
            val collapsed = palette(name)
            assertEquals("Collapsed progress=0 must match exactly for $name", collapsed, groupCardColours(collapsed, 0f))
            assertEquals("Undershoot progress must clamp for $name", collapsed, groupCardColours(collapsed, -0.15f))

            val expanded = groupCardColours(collapsed, 1f)
            assertEquals("Overshoot progress must clamp for $name", expanded, groupCardColours(collapsed, 1.18f))
            assertEquals(3, expanded.size)

            // Expanded card is softer (higher luminance) and less saturated (lower chroma) on its base stop.
            assertTrue("$name expanded stop 0 should be lighter", expanded[0].luminance() > collapsed[0].luminance())
            assertTrue("$name expanded stop 2 should be lighter", expanded[2].luminance() > collapsed[2].luminance())
            if (chroma(collapsed[0]) > 0.05f) {
                assertTrue("$name expanded stop 0 should be less saturated", chroma(expanded[0]) < chroma(collapsed[0]))
            }

            // Readable white text/icons across every stop of every colour in the palette.
            expanded.forEachIndexed { idx, stop ->
                assertTrue(
                    "$name stop $idx contrast with white (${contrastWithWhite(stop)}) too low",
                    contrastWithWhite(stop) >= 3.5f,
                )
            }

            // Subtle edge highlight animates from collapsed outline to tinted rim.
            val (top0, bottom0) = expandedGroupHighlightColours(collapsed.first(), 0f)
            val (top1, bottom1) = expandedGroupHighlightColours(collapsed.first(), 1f)
            val expectedCollapsed = Color.White.copy(alpha = 0.12f)
            assertEquals(expectedCollapsed, top0)
            assertEquals(expectedCollapsed, bottom0)
            assertTrue("$name expanded top edge highlight should be stronger", top1.alpha > top0.alpha)
            assertTrue("$name expanded top edge should be brighter than bottom edge", top1.alpha > bottom1.alpha)
        }
    }

    private val g2026 = ListGroup(id = "g26", title = "2026", appearance = Appearance(colour = "Ocean"))
    private val g2025 = ListGroup(id = "g25", title = "2025", appearance = Appearance(colour = "Coral"))
    private val gEmpty = ListGroup(id = "gEmpty", title = "Empty", appearance = Appearance(colour = "Sage"))
    private val loose = Collection(
        id = "l1",
        title = "Movies to Watch",
        kind = Kind.FILM,
        entries = listOf(Entry(id = "e1", title = "Dune", notes = "IMAX", status = "Completed", rating = 4.5)),
        appearance = Appearance(colour = "Lavender", icon = "FILM"),
        pinned = true,
    )
    private val in2026A = Collection(id = "l2", title = "Books 2026", kind = Kind.BOOK, groupId = "g26")
    private val in2026B = Collection(id = "l3", title = "Films 2026", kind = Kind.FILM, groupId = "g26")
    private val archivedIn2026 = Collection(id = "l4", title = "Old Draft", kind = Kind.CUSTOM, groupId = "g26", archived = true)
    private val baseData = AppData(
        lists = listOf(loose, in2026A, in2026B, archivedIn2026),
        prefs = Preferences(expandedGroups = listOf("g26")),
        groups = listOf(g2026, g2025, gEmpty),
    )

    @Test
    fun singleListInMyListsMarksMyListsAsCurrentAndBlocksRedundantMove() {
        val model = buildMovePickerModel(baseData, listOf(loose))
        assertEquals("Move list", model.title)
        assertEquals("Movies to Watch", model.contextTitle)
        assertEquals("Currently in My Lists", model.contextSubtitle)
        assertFalse(model.showGroupContributionNote)
        assertEquals(MoveDestination.MyLists, model.currentDestination)
        assertFalse(canSelectMoveDestination(model, MoveDestination.MyLists))
        assertTrue(canSelectMoveDestination(model, MoveDestination.Group("g26", "2026")))
        assertEquals("Move here", moveConfirmLabel(null))
        assertEquals("Move to 2026", moveConfirmLabel(MoveDestination.Group("g26", "2026")))
        assertEquals("Move to My Lists", moveConfirmLabel(MoveDestination.MyLists))
    }

    @Test
    fun singleListInGroupMarksGroupAsCurrentAndAllowsMovingBackToMyLists() {
        val model = buildMovePickerModel(baseData, listOf(in2026A))
        assertEquals("Move list", model.title)
        assertEquals("Books 2026", model.contextTitle)
        assertEquals("Currently in 2026", model.contextSubtitle)
        assertEquals(MoveDestination.Group("g26", "2026"), model.currentDestination)
        assertFalse(canSelectMoveDestination(model, MoveDestination.Group("g26", "2026")))
        assertTrue(canSelectMoveDestination(model, MoveDestination.MyLists))
        assertTrue(canSelectMoveDestination(model, MoveDestination.Group("g25", "2025")))
    }

    @Test
    fun mixedSourceSelectionDoesNotMarkAnyDestinationCurrentAndSkipsAlreadyPlacedLists() {
        val keys = setOf(listKey(loose.id), listKey(in2026A.id))
        val eligible = baseData.batchLists(keys)
        val model = buildMovePickerModel(baseData, eligible, emptySet())
        assertEquals("Move 2 lists", model.title)
        assertEquals("2 lists selected", model.contextTitle)
        assertEquals("From multiple locations", model.contextSubtitle)
        assertFalse(model.showGroupContributionNote)
        assertNull(model.currentDestination)
        assertTrue(canSelectMoveDestination(model, MoveDestination.MyLists))
        assertTrue(canSelectMoveDestination(model, MoveDestination.Group("g26", "2026")))
        assertTrue(canSelectMoveDestination(model, MoveDestination.Group("g25", "2025")))

        val movedTo2026 = baseData.moveCards(keys, "g26")
        assertEquals("g26", movedTo2026.lists.first { it.id == loose.id }.groupId)
        assertEquals(in2026A, movedTo2026.lists.first { it.id == in2026A.id })

        val movedToMyLists = baseData.moveCards(keys, null)
        assertNull(movedToMyLists.lists.first { it.id == in2026A.id }.groupId)
        assertEquals(loose, movedToMyLists.lists.first { it.id == loose.id })
    }

    @Test
    fun groupContributionNoteAppearsOnlyWhenSelectedGroupsContributeActiveLists() {
        // Group + one of its own lists selected: unique active count is 2 (archived excluded), note shown.
        val keys = setOf(groupKey(g2026.id), listKey(in2026A.id))
        val eligible = baseData.batchLists(keys)
        val model = buildMovePickerModel(baseData, eligible, setOf(g2026.id))
        assertEquals("Move 2 lists", model.title)
        assertTrue(model.showGroupContributionNote)
        assertEquals(MoveDestination.Group("g26", "2026"), model.currentDestination)
        assertFalse(canSelectMoveDestination(model, MoveDestination.Group("g26", "2026")))
        assertTrue(canSelectMoveDestination(model, MoveDestination.MyLists))

        // Empty group only: no active lists contributed -> note hidden, destinations disabled.
        val emptyEligible = baseData.batchLists(setOf(groupKey(gEmpty.id)))
        val emptyModel = buildMovePickerModel(baseData, emptyEligible, setOf(gEmpty.id))
        assertEquals(0, emptyModel.eligibleLists.size)
        assertFalse(emptyModel.showGroupContributionNote)
        assertFalse(canSelectMoveDestination(emptyModel, MoveDestination.MyLists))
    }

    @Test
    fun singleListMovePreservesFieldsAndExpandedGroupsAndValidatesGroup() {
        val moved = baseData.moveSingleList(loose.id, "g25", now = 123456L)
        val updated = moved.lists.first { it.id == loose.id }
        assertEquals("g25", updated.groupId)
        assertEquals(loose.id, updated.id)
        assertEquals(loose.entries, updated.entries)
        assertEquals(loose.appearance, updated.appearance)
        assertEquals(loose.pinned, updated.pinned)
        assertEquals(123456L, updated.updated)
        assertEquals(baseData.prefs.expandedGroups, moved.prefs.expandedGroups)
        assertEquals(baseData.groups, moved.groups)

        // Archived list keeps archived flag when moved via single-list move.
        val movedArchived = baseData.moveSingleList(archivedIn2026.id, null, now = 999L)
        val arch = movedArchived.lists.first { it.id == archivedIn2026.id }
        assertNull(arch.groupId)
        assertTrue(arch.archived)

        assertThrows(IllegalArgumentException::class.java) {
            baseData.moveSingleList(loose.id, "does-not-exist")
        }
    }

    @Test
    fun defaultGroupCardColoursMatchCustomFallback() {
        val defaultGroup = ListGroup(id = "gDef", title = "2024", appearance = Appearance())
        assertEquals(Kind.CUSTOM.cardColours, defaultGroup.cardColours)
        assertEquals(palette("Coral"), g2025.cardColours)
    }
}
