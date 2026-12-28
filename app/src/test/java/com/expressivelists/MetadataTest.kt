package com.expressivelists

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MetadataTest {
    private val image = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jB1sAAAAASUVORK5CYII="
    private val metadata = ItemMetadata("openlibrary", "/works/OL1W", "A Book", "book", 2020, listOf("An Author"), "Provider description", "https://covers.openlibrary.org/b/id/1-M.jpg", "https://openlibrary.org/works/OL1W", image)
    @Test fun selectedMetadataAndArtworkSurviveSaveReopenExportImportAndEdits() {
        val entry=Entry(title="My title",notes="My own notes",metadata=metadata)
        val original=AppData(listOf(Collection(title="Books",kind=Kind.BOOK,entries=listOf(entry))))
        val saved=Codec.decode(Codec.encode(original)) // same codec used by LocalStore and JSON backup
        assertEquals(original,saved)
        val edited=saved.lists.single().entries.single().copy(notes="Changed notes",status="Completed",rating = 5.0)
        val restored=Codec.decode(Codec.encode(saved.copy(lists=listOf(saved.lists.single().copy(entries=listOf(edited))))))
        assertEquals(metadata,restored.lists.single().entries.single().metadata)
        assertEquals("Changed notes",restored.lists.single().entries.single().notes)
        assertEquals(image,restored.lists.single().entries.single().metadata?.artworkData)
    }
    @Test fun legacyVersionOneEntriesRemainReadableWithoutMigrationLoss() {
        val original=AppData(listOf(Collection(title="Legacy",kind=Kind.CUSTOM,entries=listOf(Entry(title="Manual",notes="Keep me")))))
        val json=JSONObject(Codec.encode(original)).put("version",1)
        assertEquals(original,Codec.decode(json.toString()))
        assertNull(Codec.decode(json.toString()).lists.single().entries.single().metadata)
    }
    @Test fun rejectsCorruptArtworkUntrustedUrlsAndMismatchedProviderData() {
        for(field in listOf("artworkUrl","sourceUrl")) assertThrows(Exception::class.java) { MetadataCodec.decode(MetadataCodec.encode(metadata).put(field,"http://127.0.0.1/private")) }
        assertThrows(Exception::class.java) { MetadataCodec.decode(MetadataCodec.encode(metadata).put("artworkData","not base64")) }
        assertThrows(Exception::class.java) { MetadataCodec.decode(MetadataCodec.encode(metadata).put("mediaType","movie")) }
        assertThrows(Exception::class.java) { MetadataCodec.decode(MetadataCodec.encode(metadata).put("artworkData","A".repeat(100000))) }
    }
    @Test fun parsesRealProviderShapesWithMissingArtworkAndDates() {
        val books=MetadataParsers.books("""{"docs":[{"key":"/works/OL1W","title":"Dune","author_name":["Frank Herbert"],"first_publish_year":1965,"cover_i":123},{"key":"/works/OL2W","title":"No cover"}]}""")
        assertEquals("Frank Herbert",books.first().creators.single());assertEquals(1965,books.first().year);assertNull(books.last().artworkUrl)
        val movie=MetadataParsers.movies("""{"results":[{"id":438631,"title":"Dune","release_date":"2021-10-22","poster_path":"/abc.jpg"}]}""").single()
        assertEquals("tmdb",movie.provider);assertEquals("438631",movie.providerId);assertEquals(2021,movie.year)
        val tv=MetadataParsers.movies("""{"results":[{"id":95396,"name":"Severance","first_air_date":"2022-02-18","poster_path":null}]}""",television=true).single()
        assertEquals("tv",tv.mediaType);assertEquals("Severance",tv.canonicalTitle);assertNull(tv.artworkUrl)
    }
}
