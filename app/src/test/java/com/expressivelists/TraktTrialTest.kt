package com.expressivelists

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import okhttp3.Request
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.SocketTimeoutException
import java.util.Base64
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class TraktTrialTest {
    private fun result(type: String, id: Int, title: String) =
        """{"type":"$type","$type":{"title":"$title","year":2020,"ids":{"trakt":$id,"tmdb":42}}}"""

    @Test fun exactThenBroaderDeduplicatesAndFiltersByType() = runBlocking {
        val requests = mutableListOf<Request>()
        val provider = TraktLookup("fixture-key", fetch = { request ->
            requests += request
            if (request.url.encodedPath.endsWith("/exact")) "[${result("show", 5, "Exact")},${result("movie", 5, "Wrong")}]"
            else "[${result("show", 5, "Duplicate")},${result("show", 6, "Broader")}]"
        })
        val results = provider.search(Kind.TV, "Same: (Title)")
        assertEquals(listOf("Exact", "Broader"), results.map { it.canonicalTitle })
        assertEquals(listOf("/search/show/exact", "/search/show"), requests.map { it.url.encodedPath })
        assertEquals(listOf("Same: (Title)", "Same\\: \\(Title\\)"), requests.map { it.url.queryParameter("query") })
        assertTrue(requests.all { it.header("trakt-api-version") == "2" && it.header("Authorization") == null })
    }

    @Test fun discoveryKeepsMatureAndUnratedTitles() {
        fun rated(id: Int, rating: String) = result("movie", id, "Film $id")
            .replace(""""year":2020""", """"year":2020,"certification":"$rating"""")
        val raw = "[${rated(1, "PG-13")},${rated(2, "R")},${rated(3, "NR")},${result("movie", 4, "Unknown")}]"
        assertEquals(listOf("1", "2", "3", "4"), TraktParser.results(raw, "movie").map { it.providerId })
    }

    @Test fun detailUsesCorrectTypeAndMapsFieldsWithoutConfusingIdsOrRatings(): Unit = runBlocking {
        val snapshot = TraktParser.results("[${result("show", 5, "Fixture") }]", "show").single()
        val provider = TraktLookup("fixture-key", fetch = { request ->
            assertEquals("/shows/5", request.url.encodedPath)
            assertEquals("full", request.url.queryParameter("extended"))
            """{"title":"Fixture","ids":{"trakt":5,"tmdb":42,"slug":"fixture-2020"},
               "first_aired":"2020-11-06T00:00:00.000Z","overview":"A synopsis","rating":8.7,
               "images":{"poster":["image.tmdb.org/images/wrong.webp","walter-r2.trakt.tv/images/poster.webp"]}}"""
        })
        val detail = provider.detail(snapshot)
        assertEquals("tv", detail.mediaType)
        assertEquals("5", detail.providerId)
        assertEquals("42", detail.tmdbId)
        assertEquals("https://trakt.tv/shows/fixture-2020", detail.sourceUrl)
        assertEquals("https://walter-r2.trakt.tv/images/poster.webp", detail.artworkUrl)
        assertEquals(LocalDate.of(2020, 11, 6), detail.releaseDate)
        assertEquals("A synopsis", detail.overview)
        assertEquals(0.0, Entry(title = detail.canonicalTitle, metadata = detail).rating, 0.0)
        assertEquals(detail, MetadataCodec.decode(MetadataCodec.encode(detail)))
        assertThrows(IllegalArgumentException::class.java) {
            MetadataCodec.decode(MetadataCodec.encode(detail).put("artworkUrl", "https://image.tmdb.org/t/p/w342/a.jpg"))
        }
    }

    @Test fun idMatchingDistinguishesTypesAndRequiresOneCandidate() = runBlocking {
        val legacy = mixedTrialLibrary().lists.first().entries.first().metadata!!
        val good = result("movie", 5, "Fixture")
        val wrongType = result("show", 5, "Fixture")
        val wrongExternalId = good.replace("\"tmdb\":42", "\"tmdb\":56")
        var raw = "[$good,$good,$wrongType,$wrongExternalId]"
        val provider = TraktLookup("fixture-key", fetch = {
            assertEquals("/search/tmdb/42", it.url.encodedPath)
            assertEquals("movie", it.url.queryParameter("type"))
            raw
        })
        val matched = (provider.match(legacy) as TraktMatch.Found).item
        assertEquals(legacy, legacy.linkTrakt(matched).copy(linkedTraktId = null))
        raw = "[$wrongType,$wrongExternalId]"
        assertEquals(TraktMatch.Missing, provider.match(legacy))
        raw = "[$good,${result("movie", 6, "Another")}]"
        assertEquals(TraktMatch.Ambiguous, provider.match(legacy))
    }

    @Test fun rateLimitsBlockRequestsUntilResetAndMissingKeyFailsLocally() = runBlocking {
        var calls = 0
        var nanos = 0L
        val provider = TraktLookup("fixture-key", fetch = {
            if (++calls == 1) throw LookupFailure("rate limit", 429, 30, "2026-12-01T00:00:45Z")
            "[]"
        }, nanoTime = { nanos }, now = { Instant.parse("2026-12-01T00:00:00Z") })
        assertEquals(429, (runCatching { provider.search(Kind.FILM, "Title") }.exceptionOrNull() as LookupFailure).status)
        nanos = TimeUnit.SECONDS.toNanos(40)
        assertEquals(429, (runCatching { provider.search(Kind.FILM, "Title") }.exceptionOrNull() as LookupFailure).status)
        assertEquals(1, calls)
        nanos = TimeUnit.SECONDS.toNanos(46)
        assertTrue(provider.search(Kind.FILM, "Title").isEmpty())
        assertEquals(3, calls)
        val unavailable = TraktLookup("", fetch = { error("A missing ID must not call any provider") })
        assertTrue(runCatching { unavailable.search(Kind.FILM, "Title") }.exceptionOrNull() is LookupFailure)
    }

    @Test fun cancellationStopsBothSearchRequests() = runBlocking {
        val started = CompletableDeferred<Unit>()
        var calls = 0
        val provider = TraktLookup("fixture-key", fetch = {
            calls++
            if (calls == 2) started.complete(Unit)
            awaitCancellation()
        })
        val request = launch {
            try {
                provider.search(Kind.FILM, "Title")
                fail("Expected cancellation")
            } catch (error: CancellationException) {
                throw error
            }
        }
        started.await()
        request.cancelAndJoin()
        assertEquals(2, calls)
    }

    @Test fun failedDetailDoesNotReturnARecordForAnotherTraktId(): Unit = runBlocking {
        val item = TraktParser.results("[${result("movie", 5, "Fixture")}]", "movie").single()
        val mismatch = TraktLookup("fixture-key", fetch = { """{"title":"Wrong","ids":{"trakt":7}}""" })
        assertTrue(runCatching { mismatch.detail(item) }.exceptionOrNull() is LookupFailure)
        val timeout = TraktLookup("fixture-key", fetch = { throw SocketTimeoutException() })
        assertTrue(runCatching { timeout.detail(item) }.exceptionOrNull() is SocketTimeoutException)
    }

    @Test fun embeddedArtworkIsUsedWithoutContactingEitherProvider() = runBlocking {
        val restored = ImportFile.decode(Codec.encode(mixedTrialLibrary())).data
        val repo = MetadataRepository(client = okhttp3.OkHttpClient.Builder()
            .addInterceptor { error("Embedded artwork must not trigger a request") }.build())
        for (entry in restored.lists.flatMap { it.entries }.filter { it.metadata != null }) {
            val metadata = checkNotNull(entry.metadata)
            assertArrayEquals(Base64.getDecoder().decode(metadata.artworkData), repo.artwork(metadata))
        }
    }

    @Test fun mediaCdnAcceptsCurrentAndLegacyPosterPaths() {
        assertTrue(MetadataCodec.safeTraktArtworkUrl("https://media.trakt.tv/movies/287071/medium/poster.webp"))
        assertTrue(MetadataCodec.safeTraktArtworkUrl("https://media.trakt.tv/images/shows/1/posters/thumb/sample.jpg.webp"))
        assertTrue(MetadataCodec.safeTraktArtworkUrl("https://walter-r2.trakt.tv/images/poster.webp"))
        assertFalse(MetadataCodec.safeTraktArtworkUrl("https://media.trakt.tv.evil.test/movies/287071/medium/poster.webp"))
        assertFalse(MetadataCodec.safeTraktArtworkUrl("https://media.trakt.tv/movies/287071/medium/fanart.webp"))
    }

    @Test fun historicalVersionOneShapeStillImports() {
        // Field shape emitted by the v1 writer at b6f442b.
        val raw = """{"version":1,"settings":{"theme":"Dark","colour":"Peach","sort":"Progress","grid":true,
            "showProgress":false},"lists":[{"id":"old-list","title":"Old films","kind":"FILM","updated":12345,
            "entries":[{"id":"old-entry","title":"My title","notes":"Private note","status":"Completed","rating":4}]}]}"""
        val imported = ImportFile.decode(raw).data
        assertEquals(Preferences("Dark", "Peach", "Progress", true, false), imported.prefs)
        assertEquals(Collection("old-list", "Old films", Kind.FILM,
            listOf(Entry("old-entry", "My title", "Private note", COMPLETED, 4.0)), updated = 12345),
            imported.lists.single())
    }

    @Test fun mixedBackupRetainsAllPersonalAndProviderDataAndLegacyVersionsRemainReadable() {
        val original = mixedTrialLibrary()
        val backup = Codec.encode(original)
        assertEquals(6, JSONObject(backup).getInt("version"))
        assertEquals(6, LibraryStoreCodec.pack(original).version)
        assertEquals(original, ImportFile.decode(backup).data)
        val legacy = original.copy(lists = original.lists.take(1))
        assertEquals(5, LibraryStoreCodec.pack(legacy).version)
        for (version in 1..5) {
            val raw = JSONObject(Codec.encode(legacy)).put("version", version).toString()
            assertEquals(legacy, ImportFile.decode(raw).data)
        }
        val list = legacy.lists.single()
        val entry = list.entries.first()
        val candidate = TraktParser.results("[${result("movie", 5, "Fixture") }]", "movie").single()
        val linked = entry.copy(metadata = entry.metadata!!.linkTrakt(candidate))
        assertTrue(linked.isTraktLinkOf(entry))
        assertFalse(linked.copy(notes = "edited").isTraktLinkOf(entry))
        val updated = legacy.copy(lists = listOf(list.putEntry(linked)))
        assertEquals(legacy, updated.copy(lists = listOf(updated.lists.single().putEntry(entry))))
        assertEquals(6, LibraryStoreCodec.pack(updated).version)
        assertEquals(updated, ImportFile.decode(Codec.encode(updated)).data)
    }
}

internal fun mixedTrialLibrary(): AppData {
    val art = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aWqUAAAAASUVORK5CYII="
    val group = ListGroup(id = "g", title = "Fixture group", pinned = true)
    val legacy = ItemMetadata("tmdb", "42", "Fixture", "movie", 1991, overview = "Legacy synopsis",
        sourceUrl = "https://www.themoviedb.org/movie/42", artworkData = art, releaseDate = LocalDate.of(1991, 4, 5))
    val trakt = ItemMetadata("trakt", "42", "Different fixture", "tv", 2021, overview = "Trakt synopsis",
        artworkUrl = "https://walter-r2.trakt.tv/images/fixture.webp", sourceUrl = "https://trakt.tv/shows/42",
        artworkData = art, tmdbId = "77")
    return AppData(listOf(
        Collection(id = "a", title = "Films", kind = Kind.FILM, groupId = "g", updated = 177, pinned = true, year = 1991,
            hideCompleted = true, entries = listOf(
                Entry("a1", " My edit ", "Private note\n", COMPLETED, 4.5, legacy, addedAt = 100, completedAt = 110,
                    completionDate = LocalDate.of(2020, 4, 2)), Entry("a2", "Other", addedAt = 101))),
        Collection(id = "b", title = "Shows", kind = Kind.TV, updated = 155, archived = true,
            entries = listOf(Entry("b1", "Personal title", "More notes", "In Progress", 3.5, trakt, addedAt = 250))),
    ), Preferences(sort = "Name", grid = true, expandedGroups = listOf("g")), listOf(group))
}
