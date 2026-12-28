package com.expressivelists

import org.json.JSONArray
import org.json.JSONObject

/** Limits matching sync-service/api.mjs so client and server agree before any upload begins. */
internal object SyncStoreLimits {
    const val CHUNK_BYTES = 262_144
    const val ART_CHARS = 65_540
    const val MANIFEST_BYTES = 2_000_000
    const val LIBRARY_BYTES = 64L * 1_048_576L
    const val HASH_REQUEST_BATCH = 1_500
    // Keep each HTTP upload batch comfortably under default 1 MB proxy limits while still packing multiple objects.
    const val UPLOAD_BATCH_BYTES = 750_000
    const val UPLOAD_BATCH_ITEMS = 500
    const val RESPONSE_MAX_BYTES = 5_000_000
    const val LISTS_MAX = 1_000
    const val CHUNKS_PER_LIST_MAX = 1_024
    const val ART_PER_LIST_MAX = 10_000
}

internal data class ManifestListRef(
    val id: String,
    val chunks: List<String>,
    val art: List<String>,
)

internal data class ParsedManifest(
    val version: Int,
    val libraryHash: String,
    val settings: Preferences,
    val groups: List<ListGroup>,
    val lists: List<ManifestListRef>,
) {
    val allChunkHashes: List<String> get() = lists.flatMapTo(LinkedHashSet()) { it.chunks }.toList()
    val allArtHashes: List<String> get() = lists.flatMapTo(LinkedHashSet()) { it.art }.toList()
}

internal data class PackedLibrary(
    val version: Int,
    val manifestJson: String,
    val libraryHash: String,
    val listRefs: List<ManifestListRef>,
    val chunks: Map<String, String>,
    val art: Map<String, String>,
    val totalBytes: Long,
)

/**
 * Packs a library into content-addressed per-list chunks, separate embedded artwork objects,
 * and a compact manifest. Reproducible provider cover caches (with artworkUrl) stay excluded
 * from cloud storage and are restored from matching local caches on download.
 */
internal object LibraryStoreCodec {
    private val HEX_HASH = Regex("^[0-9a-f]{64}$")

    fun pack(data: AppData): PackedLibrary {
        val chunks = LinkedHashMap<String, String>()
        val art = LinkedHashMap<String, String>()
        val seenIds = HashSet<String>()
        val listRefs = data.lists.map { list ->
            require(list.id.isNotBlank() && list.id.length <= 160 && seenIds.add(list.id)) { "Invalid list ID." }
            val listArt = LinkedHashSet<String>()
            val listObj = Codec.encodeList(list) { m ->
                when {
                    m.artworkUrl != null -> MetadataCodec.encode(m.copy(artworkData = null))
                    m.artworkData != null -> {
                        val artHash = SyncPayload.hash(m.artworkData)
                        art[artHash] = m.artworkData
                        listArt += artHash
                        MetadataCodec.encode(m.copy(artworkData = null)).put("artworkRef", artHash)
                    }
                    else -> MetadataCodec.encode(m)
                }
            }
            val listJson = canonicalJson(listObj)
            val listChunks = splitUtf8Chunks(listJson, SyncStoreLimits.CHUNK_BYTES).map { chunk ->
                val chunkHash = SyncPayload.hash(chunk)
                chunks[chunkHash] = chunk
                chunkHash
            }
            ManifestListRef(list.id, listChunks, listArt.toList())
        }

        val version = data.libraryVersion
        val body = JSONObject()
            .put("format", 1)
            .put("version", version)
            .put("settings", Codec.encodeSettings(data.prefs))
            .put("groups", Codec.encodeGroups(data.groups))
            .put("lists", JSONArray().apply {
                listRefs.forEach { ref ->
                    put(JSONObject().put("id", ref.id).put("chunks", JSONArray(ref.chunks)).put("art", JSONArray(ref.art)))
                }
            })
        val libraryHash = SyncPayload.hash(canonicalJson(body))
        body.put("libraryHash", libraryHash)
        val manifestJson = canonicalJson(body)

        var totalBytes = manifestJson.toByteArray(Charsets.UTF_8).size.toLong()
        chunks.values.forEach { totalBytes += it.toByteArray(Charsets.UTF_8).size.toLong() }
        art.values.forEach { totalBytes += it.toByteArray(Charsets.UTF_8).size.toLong() }
        return PackedLibrary(version, manifestJson, libraryHash, listRefs, chunks, art, totalBytes)
    }

    fun checkLimits(packed: PackedLibrary): PackedLibrary {
        if (packed.listRefs.size > SyncStoreLimits.LISTS_MAX) throw LibrarySyncSizeException()
        if (packed.listRefs.any { it.chunks.isEmpty() || it.chunks.size > SyncStoreLimits.CHUNKS_PER_LIST_MAX || it.art.size > SyncStoreLimits.ART_PER_LIST_MAX }) {
            throw LibrarySyncSizeException()
        }
        if (packed.manifestJson.toByteArray(Charsets.UTF_8).size > SyncStoreLimits.MANIFEST_BYTES) throw LibrarySyncSizeException()
        if (packed.totalBytes > SyncStoreLimits.LIBRARY_BYTES) throw LibrarySyncSizeException()
        if (packed.art.values.any { it.length > SyncStoreLimits.ART_CHARS }) throw LibrarySyncSizeException()
        return packed
    }

    fun packChecked(data: AppData): PackedLibrary = checkLimits(pack(data))

    fun parseManifest(raw: String): ParsedManifest {
        require(raw.toByteArray(Charsets.UTF_8).size <= SyncStoreLimits.MANIFEST_BYTES) { "Manifest is too large." }
        val root = JSONObject(raw)
        require(root.getInt("format") == 1) { "Cloud data uses an unsupported sync format. Update the app." }
        val version = root.getInt("version")
        require(version in 1..TRAKT_LIBRARY_VERSION) { "This cloud library version is not supported." }
        val declaredHash = root.getString("libraryHash")
        require(HEX_HASH.matches(declaredHash)) { "Invalid cloud manifest hash." }

        val withoutHash = JSONObject(raw).apply { remove("libraryHash") }
        require(SyncPayload.hash(canonicalJson(withoutHash)) == declaredHash) { "Cloud manifest integrity check failed." }

        val settings = Codec.decodeSettings(root.getJSONObject("settings"))
        val groups = Codec.decodeGroups(root.getJSONArray("groups"))
        val listsArray = root.getJSONArray("lists")
        require(listsArray.length() <= SyncStoreLimits.LISTS_MAX) { "Too many lists." }
        val seenIds = HashSet<String>()
        val lists = (0 until listsArray.length()).map { i ->
            val o = listsArray.getJSONObject(i)
            val id = o.getString("id")
            require(id.isNotBlank() && id.length <= 160 && seenIds.add(id)) { "Invalid list reference." }
            val chunksArray = o.getJSONArray("chunks")
            require(chunksArray.length() in 1..SyncStoreLimits.CHUNKS_PER_LIST_MAX) { "Invalid list chunks." }
            val chunkHashes = (0 until chunksArray.length()).map { j ->
                chunksArray.getString(j).also { require(HEX_HASH.matches(it)) { "Invalid chunk hash." } }
            }
            val artArray = o.getJSONArray("art")
            require(artArray.length() <= SyncStoreLimits.ART_PER_LIST_MAX) { "Too many artwork objects." }
            val artHashes = (0 until artArray.length()).map { j ->
                artArray.getString(j).also { require(HEX_HASH.matches(it)) { "Invalid artwork hash." } }
            }
            require(artHashes.distinct().size == artHashes.size) { "Duplicate artwork reference." }
            ManifestListRef(id, chunkHashes, artHashes)
        }
        return ParsedManifest(version, declaredHash, settings, groups, lists)
    }

    fun unpack(manifest: ParsedManifest, chunks: Map<String, String>, art: Map<String, String>, local: AppData): AppData {
        val localEntries = local.lists.flatMap { it.entries }.associateBy { it.id }
        val decodedLists = manifest.lists.map { ref ->
            val listJson = buildString {
                ref.chunks.forEach { hash ->
                    append(checkNotNull(chunks[hash]) { "Missing list chunk." })
                }
            }
            val obj = JSONObject(listJson)
            require(obj.getString("id") == ref.id) { "List identifier mismatch." }
            val allowedArt = ref.art.toSet()
            val list = Codec.decodeList(obj) { metaObj ->
                val artRef = if (metaObj.isNull("artworkRef")) null else metaObj.optString("artworkRef").takeIf { it.isNotBlank() }
                if (artRef != null) {
                    require(HEX_HASH.matches(artRef) && artRef in allowedArt) { "Undeclared artwork reference." }
                    val artData = checkNotNull(art[artRef]) { "Missing artwork object." }
                    val resolved = JSONObject(metaObj.toString()).apply {
                        remove("artworkRef")
                        put("artworkData", artData)
                    }
                    MetadataCodec.decode(resolved)
                } else {
                    MetadataCodec.decode(metaObj)
                }
            }
            list.copy(entries = list.entries.map { e ->
                val cached = localEntries[e.id]?.metadata
                if (e.metadata?.artworkData == null && e.metadata != null &&
                    cached != null && cached.identity == e.metadata.identity &&
                    cached.artworkUrl == e.metadata.artworkUrl
                ) {
                    e.copy(metadata = e.metadata.copy(artworkData = cached.artworkData))
                } else e
            })
        }
        require(decodedLists.map { it.id }.distinct().size == decodedLists.size) { "Duplicate list IDs." }
        return Codec.normalizeGroups(decodedLists, manifest.settings, manifest.groups)
    }

    /** Indexes existing device artwork by SHA-256 so downloads avoid re-fetching artwork already on this phone. */
    fun localArtCache(data: AppData): Map<String, String> {
        val cache = LinkedHashMap<String, String>()
        data.lists.forEach { list ->
            list.entries.forEach { entry ->
                val artData = entry.metadata?.artworkData
                if (artData != null) cache[SyncPayload.hash(artData)] = artData
            }
        }
        return cache
    }

    internal fun splitUtf8Chunks(text: String, maxBytes: Int = SyncStoreLimits.CHUNK_BYTES): List<String> {
        require(maxBytes >= 4)
        require(text.isNotEmpty())
        val out = mutableListOf<String>()
        var start = 0
        var bytes = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            val cpBytes = when {
                cp <= 0x7F -> 1
                cp <= 0x7FF -> 2
                cp <= 0xFFFF -> 3
                else -> 4
            }
            if (bytes + cpBytes > maxBytes && i > start) {
                out += text.substring(start, i)
                start = i
                bytes = 0
            }
            bytes += cpBytes
            i += charCount
        }
        if (start < text.length) out += text.substring(start)
        return out
    }

    internal fun canonicalJson(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> value.keys().asSequence().toList().sorted().joinToString(",", "{", "}") { k ->
            "${quoteJson(k)}:${canonicalJson(value.get(k))}"
        }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { i -> canonicalJson(value.get(i)) }
        is String -> quoteJson(value)
        is Boolean -> value.toString()
        is Number -> formatNumber(value)
        else -> quoteJson(value.toString())
    }

    private fun quoteJson(s: String): String = buildString(s.length + 2) {
        append('"')
        for (c in s) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
        append('"')
    }

    private fun formatNumber(n: Number): String = when (n) {
        is Double -> {
            require(n.isFinite())
            val l = n.toLong()
            if (n == l.toDouble()) l.toString() else n.toString()
        }
        is Float -> {
            require(n.isFinite())
            val l = n.toLong()
            if (n == l.toFloat()) l.toString() else n.toString()
        }
        else -> n.toString()
    }
}
