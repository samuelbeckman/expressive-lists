package com.expressivelists

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

enum class Kind(val label: String, val icon: ImageVector, val tint: Color, val cardColours: List<Color>, val ringColour: Color) {
    BOOK("Books", Icons.Outlined.MenuBook, Color(0xFFD4E5D8), listOf(Color(0xFF08758A), Color(0xFF45B4C5), Color(0xFF07576B)), Color(0xFF90EAD0)),
    FILM("Films", Icons.Outlined.Theaters, Color(0xFFE2DCEF), listOf(Color(0xFF514478), Color(0xFFA18AC8), Color(0xFF514179)), Color(0xFFD1BAFF)),
    TV("TV", Icons.Outlined.Tv, Color(0xFFDADFF0), listOf(Color(0xFF4B5889), Color(0xFF8D9BC7), Color(0xFF374975)), Color(0xFFD1BAFF)),
    RECIPE("Recipes", Icons.Outlined.Restaurant, Color(0xFFF4DDCA), listOf(Color(0xFFE17654), Color(0xFFFFAA87), Color(0xFFC05B40)), Color(0xFFFFD08C)),
    TRAVEL("Travel", Icons.Outlined.Flight, Color(0xFFD8E8EF), listOf(Color(0xFF176D96), Color(0xFF59B8DF), Color(0xFF135C7C)), Color(0xFFA0E9F4)),
    CUSTOM("Custom", Icons.Outlined.Checklist, Color(0xFFECE3D2), listOf(Color(0xFF5F7A66), Color(0xFF95BA95), Color(0xFF42664C)), Color(0xFFA0E9F4))
}
@Immutable data class Entry(val id: String = UUID.randomUUID().toString(), val title: String, val notes: String = "", val status: String = "Planned", val rating: Double = 0.0, val metadata: ItemMetadata? = null, val listyData: String? = null,
    val addedAt: Long? = null, val completedAt: Long? = null, val completionDate: LocalDate? = null,
) {
    // Old Listy imports already preserve these values in the source record. Read them without
    // changing the serialized library or invalidating existing cloud sync checkpoints.
    private val listyDates by lazy(LazyThreadSafetyMode.PUBLICATION) { listyData?.let(ListyImport::history) }
    internal val originalAddedAt get() = addedAt ?: listyDates?.addedAt
    private val originalCompletedAt get() = completedAt ?: listyDates?.completedAt
    internal val recordedCompletionDate get() =
        if (status == COMPLETED) completionDate ?: listyDates?.completedAt?.takeIf { completedAt == null }?.utcDate() else null
    internal val orderingTime get() =
        (if (status == COMPLETED) originalCompletedAt ?: completionDate?.utcMillis() else null) ?: originalAddedAt
    internal val releaseOrder get() = (metadata?.releaseDate ?: listyDates?.releaseDate
        ?: metadata?.year?.let { LocalDate.of(it, 1, 1) })?.toEpochDay()
}
@Immutable data class Collection(val id: String = UUID.randomUUID().toString(), val title: String, val kind: Kind, val entries: List<Entry> = emptyList(), val updated: Long = System.currentTimeMillis(), val listyData: String? = null, val groupId: String? = null, val appearance: Appearance = Appearance(), val year: Int? = null, val pinned: Boolean = false, val archived: Boolean = false, val hideCompleted: Boolean = false) {
    val done: Int by lazy(LazyThreadSafetyMode.PUBLICATION) { entries.count { it.status == COMPLETED } }
    val progress: Float get() = if (entries.isEmpty()) 0f else done.toFloat() / entries.size
}
@Immutable data class Preferences(val theme: String = "System", val colour: String = "Ocean", val sort: String = "Recently Updated", val grid: Boolean = false, val showProgress: Boolean = true, val expandedGroups: List<String> = emptyList())
@Immutable data class Appearance(val colour: String? = null, val icon: String? = null, val emoji: String = "")
@Immutable data class ListGroup(val id: String = UUID.randomUUID().toString(), val title: String, val appearance: Appearance = Appearance(), val pinned: Boolean = false)
@Immutable data class AppData(val lists: List<Collection>, val prefs: Preferences = Preferences(), val groups: List<ListGroup> = emptyList())
fun AppData.deleteGroup(id: String) = copy(prefs = prefs.copy(expandedGroups = prefs.expandedGroups - id), groups = groups.filterNot { it.id == id }, lists = lists.map { if (it.groupId == id) it.copy(groupId = null) else it })
fun AppData.groupLists(id: String) = lists.filter { it.groupId == id && !it.archived }
private fun appearanceJson(a: Appearance) = JSONObject().put("colour", a.colour).put("icon", a.icon).put("emoji", a.emoji)
private fun readAppearance(o: JSONObject?) = Appearance(
    o?.takeIf { !it.isNull("colour") }?.optString("colour")?.takeIf { it in colours },
    o?.takeIf { !it.isNull("icon") }?.optString("icon")?.takeIf { v -> v == "LISTS" || Kind.entries.any { it.name == v } },
    o?.takeIf { !it.isNull("emoji") }?.optString("emoji", "")?.take(16) ?: ""
)
const val MAX_BACKUP_CHARS = 50_000_000

internal const val TRAKT_LIBRARY_VERSION = 6

internal val AppData.libraryVersion: Int
    get() = if (lists.any { list -> list.entries.any { entry ->
        entry.metadata?.let { it.provider == "trakt" || it.linkedTraktId != null } == true
    } }) TRAKT_LIBRARY_VERSION else 5

object Codec {
    fun encode(data: AppData): String = JSONObject().put("version", data.libraryVersion)
        .put("groups", encodeGroups(data.groups))
        .put("settings", encodeSettings(data.prefs))
        .put("lists", JSONArray().apply { data.lists.forEach { put(encodeList(it)) } }).toString(2)

    fun decode(raw: String): AppData {
        require(raw.length <= MAX_BACKUP_CHARS) { "Backup is too large (maximum 50 MB)." }
        val root = JSONObject(raw)
        require(root.getInt("version") in 1..TRAKT_LIBRARY_VERSION) { "This backup version is not supported." }
        val a = root.getJSONArray("lists")
        require(a.length() <= 1000) { "Too many lists." }
        val lists = (0 until a.length()).map { decodeList(a.getJSONObject(it)) }
        require(lists.map { it.id }.distinct().size == lists.size)
        val prefs = decodeSettings(root.optJSONObject("settings"))
        val groups = decodeGroups(root.optJSONArray("groups"))
        return normalizeGroups(lists, prefs, groups)
    }

    internal fun encodeSettings(prefs: Preferences): JSONObject = JSONObject()
        .put("theme", prefs.theme).put("colour", prefs.colour).put("sort", prefs.sort)
        .put("grid", prefs.grid).put("showProgress", prefs.showProgress).put("expandedGroups", JSONArray(prefs.expandedGroups))

    internal fun decodeSettings(o: JSONObject?): Preferences {
        val p = o ?: JSONObject()
        val prefs = Preferences(
            p.optString("theme", "System"), p.optString("colour", "Ocean"), p.optString("sort", "Recently Updated"),
            p.optBoolean("grid"), p.optBoolean("showProgress", true),
            p.optJSONArray("expandedGroups")?.let { a -> (0 until a.length()).map { a.getString(it) }.distinct() } ?: emptyList()
        )
        require(prefs.theme in themes && prefs.colour in themeColours && prefs.sort in sorts) { "Invalid settings." }
        return prefs
    }

    internal fun encodeGroups(groups: List<ListGroup>): JSONArray = JSONArray().apply {
        groups.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("appearance", appearanceJson(it.appearance)).put("pinned", it.pinned)) }
    }

    internal fun decodeGroups(ga: JSONArray?): List<ListGroup> {
        val array = ga ?: JSONArray()
        require(array.length() <= 1000)
        val groups = (0 until array.length()).map {
            val g = array.getJSONObject(it)
            ListGroup(checked(g.getString("id"), 160), checked(g.getString("title"), 160), readAppearance(g.optJSONObject("appearance")), g.optBoolean("pinned"))
        }
        require(groups.map { it.id }.distinct().size == groups.size)
        return groups
    }

    internal fun encodeList(list: Collection, encodeMetadata: (ItemMetadata) -> JSONObject = MetadataCodec::encode): JSONObject =
        JSONObject().put("id", list.id).put("title", list.title).put("kind", list.kind.name).put("updated", list.updated)
            .put("groupId", list.groupId).put("appearance", appearanceJson(list.appearance)).put("year", list.year)
            .put("pinned", list.pinned).put("archived", list.archived)
            .apply { if (list.hideCompleted) put("hideCompleted", true) }
            .apply { list.listyData?.let { put("listy", JSONObject(it)) } }
            .put("entries", JSONArray().apply {
                list.entries.forEach { e ->
                    put(JSONObject().put("id", e.id).put("title", e.title).put("notes", e.notes).put("status", e.status).put("rating", e.rating)
                        .put("addedAt", e.addedAt).put("completedAt", e.completedAt).put("completionDate", e.completionDate?.toString())
                        .apply { e.metadata?.let { put("metadata", encodeMetadata(it)) }; e.listyData?.let { put("listy", JSONObject(it)) } })
                }
            })

    internal fun decodeList(o: JSONObject, decodeMetadata: (JSONObject) -> ItemMetadata = MetadataCodec::decode): Collection {
        val entries = o.getJSONArray("entries")
        require(entries.length() <= 10000) { "Too many items in a list." }
        val items = (0 until entries.length()).map { j ->
            val e = entries.getJSONObject(j)
            val status = e.getString("status"); require(status in statuses)
            val rating = if (e.has("rating")) e.getDouble("rating") else 0.0; require(validRating(rating)) { "Invalid rating." }
            Entry(e.getString("id"), checked(e.getString("title"), 300), e.optString("notes").also { require(it.length <= 10000) },
                status, rating, e.optJSONObject("metadata")?.let(decodeMetadata), e.optJSONObject("listy")?.toString(),
                if (e.isNull("addedAt")) null else e.getLong("addedAt"),
                if (status != COMPLETED || e.isNull("completedAt")) null else e.getLong("completedAt"),
                if (status == COMPLETED) parseCalendarDate(e.optString("completionDate")) else null)
        }.also { list -> require(list.map { it.id }.distinct().size == list.size) }
        val groupId = if (o.isNull("groupId")) null else o.optString("groupId").takeIf { it.isNotBlank() }
        val year = if (o.has("year") && !o.isNull("year")) o.getInt("year").also { require(it in 1..9999) } else null
        return Collection(o.getString("id"), checked(o.getString("title"), 160), Kind.valueOf(o.getString("kind")), items,
            o.optLong("updated", System.currentTimeMillis()), o.optJSONObject("listy")?.toString(), groupId,
            readAppearance(o.optJSONObject("appearance")), year, o.optBoolean("pinned"), o.optBoolean("archived"), o.optBoolean("hideCompleted"))
    }

    internal fun normalizeGroups(lists: List<Collection>, prefs: Preferences, groups: List<ListGroup>): AppData =
        AppData(lists.map { if (it.groupId != null && groups.none { g -> g.id == it.groupId }) it.copy(groupId = null) else it }, prefs, groups)

    private fun checked(value: String, max: Int): String { require(value.isNotBlank() && value.length <= max); return value }
}
val statuses = listOf("Planned", "In Progress", "Completed")
val sorts = listOf("Recently Updated", "Name", "Progress", "Year")
val themes = listOf("System", "Light", "Dark")
const val WALLPAPER_THEME = "Wallpaper"
val colours = listOf("Sage", "Lavender", "Ocean", "Peach", "Coral", "Rose", "Amber", "Forest", "Sky", "Indigo", "Plum", "Slate")
val themeColours = listOf(WALLPAPER_THEME) + colours
class LocalStore(context: Context) {
    private val store = context.getSharedPreferences(if (BuildConfig.TRAKT_STAGING) "expressive_lists_staging" else "expressive_lists", Context.MODE_PRIVATE)
    fun load(): AppData? = store.getString("data", null)?.let(Codec::decode)
    fun save(data: AppData) { check(store.edit().putString("data", Codec.encode(data)).commit()) { "Could not save your changes. Please check available storage." } }
}
fun demoData() = AppData(listOf(
    Collection(title = "Books", kind = Kind.BOOK, entries = listOf(Entry(title = "Project Hail Mary", notes = "Andy Weir", status = "Completed", rating = 5.0), Entry(title = "Dune", notes = "Frank Herbert", status = "In Progress"), Entry(title = "The Midnight Library", notes = "Matt Haig"))),
    Collection(title = "Films", kind = Kind.FILM, entries = listOf(Entry(title = "Dune: Part Two", notes = "Denis Villeneuve · 2024", status = "Completed", rating = 5.0), Entry(title = "Interstellar", notes = "Christopher Nolan · 2014"))),
    Collection(title = "Recipes", kind = Kind.RECIPE, entries = listOf(Entry(title = "Chicken burgers", notes = "Try a cornflake crumb and a light yoghurt sauce."), Entry(title = "Mango frozen yoghurt", status = "Completed"))),
    Collection(title = "Travel", kind = Kind.TRAVEL, entries = listOf(Entry(title = "Tasmania", notes = "St Helens, Penguin and Stanley", status = "In Progress")))
))

fun validRating(value: Double) = value.isFinite() && value in 0.0..5.0 && value * 2 == kotlin.math.floor(value * 2)
fun ratingLabel(value: Double) = if (value == value.toInt().toDouble()) value.toInt().toString() else value.toString()
