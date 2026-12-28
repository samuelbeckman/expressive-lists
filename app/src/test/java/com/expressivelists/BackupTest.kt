package com.expressivelists

import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    @Test fun everyColourThemePersistsWithoutChangingListData() {
        assertEquals(WALLPAPER_THEME, themeColours.first())
        assertEquals("Sage", themeColours[1])
        assertFalse(WALLPAPER_THEME in colours)
        val list = Collection(title = "Preserved", kind = Kind.BOOK, entries = listOf(Entry(title = "Book", rating = 3.5)))
        for (colour in themeColours) {
            val data = AppData(listOf(list), Preferences(colour = colour))
            assertEquals(data, Codec.decode(Codec.encode(data)))
        }
    }

    @Test fun backupRetainsUnicodeNotesStatusesRatingsAndPreferences() {
        val source = AppData(listOf(Collection(title = "Books 📚", kind = Kind.BOOK, entries = listOf(Entry(title = "Dune", notes = "Line one\nLine two: café", status = "Completed", rating = 5.0), Entry(title = "Next read", status = "In Progress")))), Preferences("Dark", "Ocean", "Name", true, false))
        assertEquals(source, Codec.decode(Codec.encode(source)))
        assertEquals(.5f, source.lists.single().progress)
    }
    @Test fun emptyListHasZeroProgress() { assertEquals(0f, Collection(title = "Empty", kind = Kind.CUSTOM).progress) }
    @Test fun backupRejectsUnknownVersionAndMissingStructure() {
        assertThrows(Exception::class.java) { Codec.decode("{\"version\":99,\"lists\":[]}") }
        assertThrows(Exception::class.java) { Codec.decode("{\"version\":1}") }
        assertThrows(Exception::class.java) { Codec.decode("Not JSON") }
    }
    @Test fun backupRejectsDuplicateIdentityAndInvalidStatuses() {
        val list = Collection(title = "Books", kind = Kind.BOOK, entries = listOf(Entry(title = "Dune")))
        assertThrows(Exception::class.java) { Codec.decode(Codec.encode(AppData(listOf(list, list)))) }
        assertThrows(Exception::class.java) { Codec.decode(Codec.encode(AppData(listOf(list))).replace("Planned", "Unknown")) }
        assertThrows(Exception::class.java) { Codec.decode(Codec.encode(AppData(listOf(list))).replace("\"rating\": 0", "\"rating\": 8")) }
    }
}
