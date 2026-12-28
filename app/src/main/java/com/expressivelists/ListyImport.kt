package com.expressivelists

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.time.temporal.ChronoField
import java.util.Locale
import java.util.UUID

/** Native backups restore; third-party exports append without changing existing lists or preferences. */
data class ImportFile(val data: AppData, val fromListy: Boolean) {
    fun newLists(current: AppData) = data.lists.filter { imported -> current.lists.none { it.id == imported.id } }
    fun applyTo(current: AppData): AppData {
        if (!fromListy) return data
        val result = current.copy(lists = current.lists + newLists(current))
        require(result.lists.size <= 1000) { "Import would exceed the limit of 1,000 lists." }
        require(Codec.encode(result).length <= MAX_BACKUP_CHARS) { "Combined data is too large (maximum 50 MB)." }
        return result
    }
    companion object {
        fun decode(raw: String): ImportFile {
            require(raw.length <= MAX_BACKUP_CHARS) { "Backup is too large (maximum 50 MB)." }
            val root = JSONObject(raw.removePrefix("\uFEFF"))
            return if (root.has("version")) ImportFile(Codec.decode(root.toString()), false)
            else {
                require(root.has("engine_version") && root.getInt("engine_version") > 0 && root.has("date_export")) { "This is not an Expressive Lists backup or a supported Listy export." }
                ImportFile(ListyImport.decode(root), true)
            }
        }
    }
}

internal object ListyImport {
    // Listy's en-AU export uses two-digit years. Fix the pivot to 2000, independent of device locale/date.
    private val exportDate = DateTimeFormatterBuilder().appendPattern("d/M/")
        .appendValueReduced(ChronoField.YEAR, 2, 2, 2000).appendPattern(" HH:mm:ss")
        .toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)

    fun decode(root: JSONObject): AppData {
        val lists = root.getJSONArray("lists")
        require(lists.length() <= 1000) { "Too many lists." }
        val listOccurrences = mutableMapOf<String, Int>()
        val imported = objects(lists).map { list ->
            val title = text(list, "title", 160)
            val type = text(list, "type", 100)
            val identity = "$type\u0000$title\u0000${list.optString("create")}"
            val listId = stableId("list", identity, listOccurrences)
            val items = list.getJSONArray("items")
            require(items.length() <= 10000) { "Too many items in $title." }
            val itemOccurrences = mutableMapOf<String, Int>()
            val entries = objects(items).map { item ->
                val itemTitle = text(item, "title", 300)
                val attributes = item.optJSONArray("attributes") ?: JSONArray()
                val values = objects(attributes).associate { it.getString("key") to it.getString("value") }
                val url = item.optString("url").ifBlank { values["URL"].orEmpty() }
                val id = stableId(listId, "$itemTitle\u0000${item.optString("dateAdded")}\u0000$url", itemOccurrences)
                require(item.get("marked") is Boolean) { "Invalid completion flag for $itemTitle." }
                val notes = item.optString("notes", "").also { require(it.length <= 10000) { "Notes are too long for $itemTitle." } }
                val history = history(item, values["DATE"])
                val completed = item.getBoolean("marked")
                val listKind = kind(type)
                Entry(id, itemTitle, notes, if (completed) COMPLETED else "Planned",
                    // Attribute RATING is a provider/community score, not a personal star rating.
                    rating = 0.0, metadata = metadata(item, values, id, kind(item.optString("type", type)), url),
                    listyData = item.toString(), addedAt = history.addedAt,
                    completedAt = history.completedAt.takeIf { completed },
                    completionDate = history.completedAt?.takeIf { completed && listKind.recordsCompletionDate }?.utcDate())
            }
            // The original list record retains dates, ordering and unknown fields without duplicating items.
            val original = JSONObject(list.toString()).apply { remove("items") }
            Collection(listId, title, kind(type), entries, timestamp(list.optString("update"))
                ?: timestamp(list.optString("create")) ?: 0L, original.toString())
        }
        // Use the native validator too, so an accepted import can always be saved and reopened.
        return Codec.decode(Codec.encode(AppData(imported)))
    }

    private fun metadata(item: JSONObject, values: Map<String, String>, id: String, kind: Kind, url: String): ItemMetadata {
        val title = item.getString("title")
        val overview = item.optString("description").ifBlank { values["DESCRIPTION"].orEmpty() }
        require(overview.length <= 10000) { "Description is too long for $title." }
        val author = values["AUTHOR"]?.takeIf { it.isNotBlank() }
        require(author == null || author.length <= 300) { "Author is too long for $title." }
        val year = (values["YEAR"] ?: values["DATE"])?.take(4)?.toIntOrNull()?.takeIf { it in 1..9999 }
        val tmdb = runCatching {
            val uri = URI(url)
            if (!MetadataCodec.safeSourceUrl(url) || uri.host != "www.themoviedb.org") null
            else Regex("^/(movie|tv)/(\\d+)(?:-[^/]*)?/?$").matchEntire(uri.path)
        }.getOrNull()
        val media = when (kind) { Kind.BOOK -> "book"; Kind.FILM -> "movie"; Kind.TV -> "tv"; Kind.RECIPE -> "recipe"; Kind.TRAVEL -> "travel"; Kind.CUSTOM -> "custom" }
        val useTmdb = tmdb != null && tmdb.groupValues[1] == media
        val source = if (useTmdb) "https://www.themoviedb.org/$media/${tmdb!!.groupValues[2]}"
            else url.takeIf(MetadataCodec::safeImportedLink) ?: "https://listy.is"
        return ItemMetadata(if (useTmdb) "tmdb" else "listy", if (useTmdb) tmdb!!.groupValues[2] else id,
            title, media, year, listOfNotNull(author), overview,
            values["COVER"]?.takeIf(MetadataCodec::safeArtworkUrl), source,
            releaseDate = values["DATE"]?.let(::parseCalendarDate))
    }

    private fun kind(value: String) = when (value.lowercase(Locale.ROOT)) {
        "books", "book" -> Kind.BOOK
        "movies", "films", "movie", "film" -> Kind.FILM
        "tv shows", "tv", "series" -> Kind.TV
        "recipes", "recipe" -> Kind.RECIPE
        "travel", "places" -> Kind.TRAVEL
        else -> Kind.CUSTOM
    }
    private fun text(o: JSONObject, key: String, max: Int) = o.getString(key).also {
        require(it.isNotBlank() && it.length <= max) { "Missing or invalid $key in Listy export." }
    }
    private fun objects(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }
    private fun stableId(scope: String, identity: String, occurrences: MutableMap<String, Int>): String {
        val occurrence = occurrences[identity] ?: 0
        occurrences[identity] = occurrence + 1
        return UUID.nameUUIDFromBytes("expressive-lists:listy:$scope\u0000$identity\u0000$occurrence".toByteArray(Charsets.UTF_8)).toString()
    }
    internal data class History(val addedAt: Long?, val completedAt: Long?, val releaseDate: LocalDate?)

    fun history(raw: String): History? = runCatching {
        val item = JSONObject(raw)
        val date = item.optJSONArray("attributes")?.let(::objects)
            ?.firstOrNull { it.optString("key") == "DATE" }?.optString("value")
        history(item, date)
    }.getOrNull()

    private fun history(item: JSONObject, releaseDate: String?) = History(
        timestamp(item.optString("dateAdded")),
        timestamp(item.optString("dateDone")),
        releaseDate?.let(::parseCalendarDate),
    )

    // The export contains no timezone; UTC preserves ordering consistently across devices.
    private fun timestamp(raw: String) = runCatching { LocalDateTime.parse(raw, exportDate).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
}
