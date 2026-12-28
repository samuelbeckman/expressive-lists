package com.expressivelists

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate

class ListyImportTest {
    private fun canonical(value: Any?): Any? = when (value) {
        is JSONObject -> value.keys().asSequence().sorted().associateWith { canonical(value.get(it)) }
        is JSONArray -> (0 until value.length()).map { canonical(value.get(it)) }
        else -> value
    }
    private fun JSONObject.sameContent(other: JSONObject) = canonical(this) == canonical(other)

    private fun fixture(): JSONObject = JSONObject("""{
      "engine_version":25,"appLocale":"en-AU","date_export":"3/12/26 19:52:06",
      "lists":[
        {"title":"Reading","type":"Books","create":"7/1/26 19:41:54","update":"8/10/26 22:19:55","customOrderIndex":2,
         "items":[{"title":"A Book","type":"Books","marked":true,"pinned":true,"dateAdded":"8/10/26 22:19:43","dateDone":"8/10/26 22:19:57","notes":"My own note","description":"Publisher description","url":"https://www.goodreads.com/book/show/123-example","attributes":[{"key":"AUTHOR","value":"An Author"},{"key":"YEAR","value":"2021"},{"key":"RATING","value":"3.88"},{"key":"COVER","value":"https://m.media-amazon.com/images/example.jpg"},{"key":"PAGES","value":"325"}]}]},
        {"title":"Watch","type":"Movies","create":"2/3/26 14:05:10","update":"22/8/26 21:03:05","items":[
          {"title":"A Movie ","type":"Movies","marked":false,"description":"Film overview","url":"https://www.themoviedb.org/movie/123-example?language=en&","attributes":[{"key":"RATING","value":"7.8"},{"key":"DATE","value":"2025"},{"key":"COVER","value":"https://image.tmdb.org/t/p/original/example.jpg"},{"key":"GENRE","value":"Drama"}]},
          {"title":"A Series","type":"TV Shows","marked":true,"url":"https://www.themoviedb.org/tv/456-example","attributes":[]}]},
        {"title":"Other","type":"Unrecognised category","items":[{"title":"An idea","marked":false,"url":"javascript:alert(1)","attributes":[{"key":"COVER","value":"http://127.0.0.1/private"}],"extraFutureField":{"keep":true}}]},
        {"title":"Empty","type":"Recipes","items":[]}
      ]} """)

    @Test fun mapsCategoriesCompletionProviderIdentityAndSeparateNotes() {
        val result = ImportFile.decode(fixture().toString())
        assertTrue(result.fromListy)
        val book = result.data.lists[0].entries.single()
        assertEquals(Kind.BOOK, result.data.lists[0].kind)
        assertEquals("Completed", book.status)
        assertEquals("My own note", book.notes)
        assertEquals(Instant.parse("2026-10-08T22:19:43Z").toEpochMilli(), book.addedAt)
        assertEquals(Instant.parse("2026-10-08T22:19:57Z").toEpochMilli(), book.completedAt)
        assertEquals(LocalDate.of(2026, 10, 8), book.recordedCompletionDate)
        val oldImport = book.copy(addedAt = null, completedAt = null, completionDate = null)
        assertEquals(book.addedAt, oldImport.originalAddedAt)
        assertEquals(book.completedAt, oldImport.orderingTime)
        assertEquals(book.completionDate, oldImport.recordedCompletionDate)
        assertNull(oldImport.withStatus("Planned", Kind.BOOK).recordedCompletionDate)
        assertNull(result.data.lists[1].entries[1].recordedCompletionDate)
        assertEquals(0.0, book.rating, 0.0)
        assertEquals("Publisher description", book.metadata!!.overview)
        assertEquals(listOf("An Author"), book.metadata.creators)
        assertEquals(2021, book.metadata.year)
        assertEquals("listy", book.metadata.provider)
        assertEquals("3.88", JSONObject(book.listyData!!).getJSONArray("attributes").getJSONObject(2).getString("value"))
        assertEquals(Instant.parse("2026-10-08T22:19:55Z").toEpochMilli(), result.data.lists[0].updated)
        val film = result.data.lists[1].entries[0]
        assertEquals("Planned", film.status)
        assertEquals("A Movie ", film.title) // Preserve original text, including trailing whitespace.
        assertEquals("tmdb", film.metadata!!.provider)
        assertEquals("123", film.metadata.providerId)
        assertEquals("movie", film.metadata.mediaType)
        assertEquals("tv", result.data.lists[1].entries[1].metadata!!.mediaType)
        assertEquals(Kind.CUSTOM, result.data.lists[2].kind)
        assertNull(result.data.lists[2].entries.single().metadata!!.artworkUrl)
        assertEquals("https://listy.is", result.data.lists[2].entries.single().metadata!!.sourceUrl)
        assertEquals(Kind.RECIPE, result.data.lists[3].kind)
    }

    @Test fun mergesWithoutChangingExistingDataAndSkipsReimportedLists() {
        val original = demoData().copy(prefs = Preferences("Dark", "Plum", "Name", true, false))
        val file = ImportFile.decode(fixture().toString())
        val merged = file.applyTo(original)
        assertEquals(original.prefs, merged.prefs)
        assertEquals(original.lists, merged.lists.take(original.lists.size))
        assertEquals(original.lists.size + 4, merged.lists.size)
        assertEquals(merged, ImportFile.decode(fixture().toString()).applyTo(merged))
        val changed = JSONObject(fixture().toString()).apply { getJSONArray("lists").getJSONObject(0).put("update", "3/12/26 19:52:06") }
        assertEquals(merged, ImportFile.decode(changed.toString()).applyTo(merged))
        val native = ImportFile.decode(Codec.encode(original))
        assertFalse(native.fromListy)
        assertEquals(original, native.applyTo(merged))
    }

    @Test fun preservesEverySourceFieldThroughEditSaveAndNativeExportImport() {
        val file = ImportFile.decode(fixture().toString())
        val list = file.data.lists.first()
        val entry = list.entries.single()
        val changed = file.data.copy(lists = listOf(list.copy(entries = listOf(entry.copy(notes = "Edited note", rating = 3.5)))))
        val restored = Codec.decode(Codec.encode(changed))
        assertEquals(changed, restored)
        assertTrue(JSONObject(entry.listyData!!).sameContent(fixture().getJSONArray("lists").getJSONObject(0).getJSONArray("items").getJSONObject(0)))
        assertEquals(entry.metadata, restored.lists.single().entries.single().metadata)
        assertEquals(3.5, restored.lists.single().entries.single().rating, 0.0)
    }

    @Test fun duplicateSourceRowsRemainDistinctAndInvalidFilesFailAtomically() {
        val root = fixture()
        val list = root.getJSONArray("lists").getJSONObject(0)
        list.getJSONArray("items").put(JSONObject(list.getJSONArray("items").getJSONObject(0).toString()))
        root.getJSONArray("lists").put(JSONObject(list.toString()))
        val imported = ImportFile.decode(root.toString()).data
        assertEquals(5, imported.lists.map { it.id }.distinct().size)
        assertEquals(2, imported.lists[0].entries.map { it.id }.distinct().size)
        list.getJSONArray("items").getJSONObject(1).remove("marked")
        assertThrows(Exception::class.java) { ImportFile.decode(root.toString()) }
        assertThrows(Exception::class.java) { ImportFile.decode("{\"lists\":[]}") }
        assertThrows(Exception::class.java) { ImportFile.decode(fixture().put("lists", JSONArray().put(JSONObject().put("title", "Bad"))).toString()) }
        assertThrows(Exception::class.java) { ImportFile.decode("x".repeat(MAX_BACKUP_CHARS + 1)) }
    }

    @Test fun completeExportRetainsSourceRecordsAndCounts() {
        // Optional local validation of a user's export; personal exports are never added to the repository.
        val raw = System.getenv("LISTY_TEST_EXPORT")?.let { File(it).readText() } ?: fixture().toString()
        val root = JSONObject(raw)
        val file = ImportFile.decode(raw)
        val restored = Codec.decode(Codec.encode(file.data))
        assertEquals(root.getJSONArray("lists").length(), restored.lists.size)
        root.getJSONArray("lists").let { lists -> (0 until lists.length()).forEach { i ->
            val source = lists.getJSONObject(i)
            val target = restored.lists[i]
            assertEquals(source.getJSONArray("items").length(), target.entries.size)
            target.entries.forEachIndexed { j, entry ->
                assertTrue(source.getJSONArray("items").getJSONObject(j).sameContent(JSONObject(entry.listyData!!)))
            }
            val header = JSONObject(source.toString()).apply { remove("items") }
            assertTrue(header.sameContent(JSONObject(target.listyData!!)))
        } }
        assertEquals(file.data, restored)
        println("Validated Listy export: ${restored.lists.size} lists, ${restored.lists.sumOf { it.entries.size }} items")
    }
}
