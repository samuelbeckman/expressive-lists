package com.expressivelists

import org.junit.Assert.*
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class EntryChronologyTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-10T14:30:00Z"), ZoneId.of("Australia/Sydney"))
    private val today = LocalDate.of(2026, 12, 11)

    @Test fun additionsAndStatusChangesReorderWhileNotesAndRatingKeepDates() {
        val first = Entry(title = "First", addedAt = 10)
        val second = Entry(title = "Second", addedAt = 20)
        val third = Entry(title = "Third", addedAt = 30)
        val list = Collection(title = "Films", kind = Kind.FILM, entries = listOf(first, second)).putEntry(third)
        assertEquals(listOf(third, second, first), list.orderedEntries)

        val completed = first.withStatus(COMPLETED, list.kind, clock = clock)
        assertEquals(today, completed.completionDate)
        assertEquals(clock.millis(), completed.completedAt)
        assertEquals(listOf(third, second, completed), list.putEntry(completed).orderedEntries)
        val edited = completed.copy(notes = "Keep this", rating = 4.5).withStatus(COMPLETED, list.kind)
        assertEquals(completed.completedAt, edited.completedAt)
        assertEquals(today, edited.completionDate)
        assertEquals(listOf(third, second, edited), list.putEntry(edited).orderedEntries)
        assertEquals(listOf(third, second, first), list.putEntry(edited.withStatus("Planned", list.kind))
            .orderedEntries.map { it.copy(notes = "", rating = 0.0) })
    }

    @Test fun dateEditsReorderAndRecompletionReplacesDate() {
        val item = Entry(title = "Book", addedAt = clock.millis() - 1)
        val other = Entry(title = "Another book", addedAt = 20, status = COMPLETED, completedAt = clock.millis() - 2)
        val list = Collection(title = "Reading", kind = Kind.BOOK, entries = listOf(item, other))
        val completed = item.withStatus(COMPLETED, Kind.BOOK, clock = clock)
        assertEquals(today, completed.recordedCompletionDate)
        assertEquals(listOf(completed, other), list.putEntry(completed).orderedEntries)
        val historical = completed.withStatus(COMPLETED, Kind.BOOK, LocalDate.of(2020, 6, 3), clock)
        assertEquals(listOf(other, historical), list.putEntry(historical).orderedEntries)
        val unchecked = list.putEntry(historical).toggleEntry(item.id).entries.first()
        assertNull(unchecked.completionDate)
        assertNull(unchecked.completedAt)
        assertEquals(item.addedAt, unchecked.addedAt)
        val tomorrow = Clock.offset(clock, java.time.Duration.ofDays(1))
        val again = unchecked.withStatus(COMPLETED, Kind.BOOK, clock = tomorrow)
        assertEquals(today.plusDays(1), again.recordedCompletionDate)
        assertNull(item.withStatus(COMPLETED, Kind.CUSTOM, clock = clock).completionDate)
    }

    @Test fun unfinishedItemsStayAboveRecentlyCompletedItemsInDetailsAndSearch() {
        val earlier = Entry(title = "Film A", addedAt = 10)
        val next = Entry(title = "Film B", addedAt = 20, status = "In Progress")
        val finished = Entry(title = "Film C", addedAt = 30, status = COMPLETED, completedAt = 40)
        val justFinished = earlier.withStatus(COMPLETED, Kind.FILM, clock = clock)
        val list = Collection(title = "Films", kind = Kind.FILM, entries = listOf(finished, next, justFinished))

        val expected = listOf(next, justFinished, finished)
        assertEquals(expected, list.entrySections().first)
        assertEquals(expected, list.matchingEntries("Film"))
        val unchecked = list.toggleEntry(justFinished.id)
        assertEquals(listOf(next.id, earlier.id, finished.id), unchecked.orderedEntries.map { it.id })
        assertEquals(listOf(next.id, earlier.id), unchecked.copy(hideCompleted = true).entrySections().first.map { it.id })
    }

    @Test fun tiedAddedTimesUseReleaseDateThenYearAndStableUnknownOrder() {
        fun movie(title: String, year: Int? = null, date: LocalDate? = null) = Entry(
            title = title, addedAt = 100, metadata = ItemMetadata(
                "tmdb", title, title, "movie", year, sourceUrl = "https://www.themoviedb.org/movie/1",
                releaseDate = date,
            ),
        )
        val fall = movie("Fall", 2025, LocalDate.of(2025, 9, 1))
        val spring = movie("Spring", 2025, LocalDate.of(2025, 4, 1))
        val nextYear = movie("Year only", 2026)
        val unknown = movie("Unknown")
        val another = movie("Also unknown")
        val list = Collection(title = "Films", kind = Kind.FILM, entries = listOf(unknown, spring, nextYear, another, fall))
        val restored = Codec.decode(Codec.encode(AppData(listOf(list)))).lists.single()
        assertEquals(listOf(nextYear, fall, spring, unknown, another), restored.orderedEntries)
    }

    @Test fun hiddenEntriesStaySearchableAndKeepProgressAndArtworkThroughBackupAndSync() {
        val metadata = ItemMetadata(
            "tmdb", "1", "Film", "movie", 2024, overview = "Description",
            sourceUrl = "https://www.themoviedb.org/movie/1", artworkData = "/9j/AAAAAAAA",
        )
        val film = Entry(title = "Film", notes = "Searchable note", rating = 3.5, metadata = metadata, addedAt = 10)
            .withStatus(COMPLETED, Kind.FILM, clock = clock)
        val next = Entry(title = "Next", addedAt = 20)
        val list = Collection(title = "Films", kind = Kind.FILM, entries = listOf(film, next), hideCompleted = true)
        val data = AppData(listOf(list))
        val packed = LibraryStoreCodec.packChecked(data)
        val cloud = LibraryStoreCodec.unpack(LibraryStoreCodec.parseManifest(packed.manifestJson), packed.chunks, packed.art, AppData(emptyList()))
        val legacyCloud = SyncPayload.restore(SyncPayload.encode(data), AppData(emptyList()))
        for (restored in listOf(Codec.decode(Codec.encode(data)), cloud, legacyCloud)) {
            assertEquals(data, restored)
            val result = restored.lists.single()
            assertEquals(listOf(next) to listOf(film), result.entrySections())
            assertEquals(listOf(film), result.matchingEntries("searchable"))
            assertEquals(1, result.done)
            assertEquals(0.5f, result.progress, 0f)
            val (main, hidden) = result.toggleEntry(film.id).entrySections()
            assertEquals(listOf(next.id, film.id), main.map { it.id })
            assertTrue(hidden.isEmpty())
            assertEquals(today, result.entries.first().recordedCompletionDate)
        }
    }

    @Test fun oldNativeBackupKeepsUnknownDatesAndDefaultVisibility() {
        val raw = """{"version":1,"lists":[{"id":"list","title":"Books","kind":"BOOK","updated":500,
            "entries":[{"id":"item","title":"Book","status":"Completed"}]}]}"""
        val list = Codec.decode(raw).lists.single()
        assertFalse(list.hideCompleted)
        val book = list.entries.single()
        assertNull(book.orderingTime)
        assertNull(book.withStatus(COMPLETED, Kind.BOOK, clock = clock).recordedCompletionDate)
        val encoded = Codec.encode(AppData(listOf(list)))
        assertFalse(encoded.contains("addedAt"))
        assertFalse(encoded.contains("hideCompleted"))
    }
}
