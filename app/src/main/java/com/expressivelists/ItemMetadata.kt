package com.expressivelists

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.time.LocalDate
import java.util.Base64

/** Provider facts stay separate from the editable title and the user's private notes. */
@Immutable data class ItemMetadata(
    val provider: String,
    val providerId: String,
    val canonicalTitle: String,
    val mediaType: String,
    val year: Int? = null,
    val creators: List<String> = emptyList(),
    val overview: String = "",
    val artworkUrl: String? = null,
    val sourceUrl: String,
    val artworkData: String? = null,
    val releaseDate: LocalDate? = null,
    val tmdbId: String? = null,
    val linkedTraktId: String? = null,
) {
    val providerName get() = when (provider) { "openlibrary" -> "Open Library"; "listy" -> "Imported from Listy"; "trakt" -> "Trakt"; else -> "TMDB" }
    internal val identity get() = MediaIdentity(provider, mediaType, providerId)
    val subtitle get() = (creators.take(3) + listOfNotNull(year?.toString())).joinToString(" · ")
}

internal data class MediaIdentity(val provider: String, val mediaType: String, val id: String)

object MetadataCodec {
    const val MAX_ARTWORK_BYTES = 49_152
    fun encode(m: ItemMetadata) = JSONObject().put("provider", m.provider).put("providerId", m.providerId)
        .put("canonicalTitle", m.canonicalTitle).put("mediaType", m.mediaType).put("year", m.year)
        .put("creators", JSONArray(m.creators)).put("overview", m.overview).put("artworkUrl", m.artworkUrl)
        .put("sourceUrl", m.sourceUrl).put("artworkData", m.artworkData).put("releaseDate", m.releaseDate?.toString())
        .put("tmdbId", m.tmdbId).put("linkedTraktId", m.linkedTraktId)
    fun decode(o: JSONObject): ItemMetadata {
        val provider = o.getString("provider"); require(provider in setOf("openlibrary", "tmdb", "listy", "trakt")) { "Unknown metadata provider." }
        val id = o.getString("providerId"); require(id.isNotBlank() && id.length <= 160)
        require(provider != "trakt" || validExternalId(id))
        val title = o.getString("canonicalTitle"); require(title.isNotBlank() && title.length <= 300)
        val media = o.getString("mediaType"); require(when (provider) { "openlibrary" -> media == "book"; "listy" -> media in setOf("book", "movie", "tv", "recipe", "travel", "custom"); else -> media in setOf("movie", "tv") })
        val year = if (o.isNull("year")) null else o.getInt("year").also { require(it in 1..9999) }
        val array = o.optJSONArray("creators") ?: JSONArray(); require(array.length() <= 10)
        val creators = (0 until array.length()).map { array.getString(it).also { name -> require(name.length <= 300) } }
        val overview = o.optString("overview"); require(overview.length <= 10000)
        val url = o.optional("artworkUrl"); require(url == null || if (provider == "trakt") safeTraktArtworkUrl(url) else safeArtworkUrl(url)) { "Invalid artwork address." }
        val source = o.getString("sourceUrl")
        require(when (provider) {
            "trakt" -> safeUrl(source, setOf("trakt.tv", "app.trakt.tv"))
            "listy" -> safeImportedLink(source)
            else -> safeSourceUrl(source)
        }) { "Invalid source address." }
        val tmdbId = o.optional("tmdbId")
        val linkedTraktId = o.optional("linkedTraktId")
        require(tmdbId == null || (provider == "trakt" && validExternalId(tmdbId)))
        require(linkedTraktId == null || (provider == "tmdb" && validExternalId(linkedTraktId)))
        val art = o.optional("artworkData")
        if (art != null) {
            require(art.length <= MAX_ARTWORK_BYTES * 4 / 3 + 4) { "Artwork is too large." }
            val bytes = Base64.getDecoder().decode(art)
            require(bytes.size <= MAX_ARTWORK_BYTES && bytes.size >= 8)
            require((bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte()) || bytes.take(8).toByteArray().contentEquals(byteArrayOf(137.toByte(),80,78,71,13,10,26,10))) { "Invalid artwork." }
        }
        return ItemMetadata(provider, id, title, media, year, creators, overview, url, source, art, parseCalendarDate(o.optString("releaseDate")), tmdbId, linkedTraktId)
    }
    private fun JSONObject.optional(key: String) = if (isNull(key)) null else getString(key).takeIf { it.isNotBlank() }
    // Known image hosts present in Listy exports; other original URLs remain in the preserved source record.
    fun safeArtworkUrl(url: String) = safeUrl(url, setOf("covers.openlibrary.org", "image.tmdb.org", "m.media-amazon.com", "images-na.ssl-images-amazon.com", "i.gr-assets.com", "www.recipetineats.com"))
    internal fun validExternalId(id: String) = id.matches(Regex("[1-9][0-9]{0,18}")) && id.toLongOrNull() != null
    internal fun safeTraktArtworkUrl(url: String) = runCatching {
        val uri = URI(url)
        val host = uri.host ?: return@runCatching false
        // Live summaries use media.trakt.tv; the Images guide also shows the older /images/ URLs.
        val legacyPath = host.endsWith(".trakt.tv") && uri.rawPath.startsWith("/images/")
        val livePath = host == "media.trakt.tv" &&
            uri.rawPath.matches(Regex("/(?:movies|shows)/[0-9]+/[a-z-]+/poster\\.webp"))
        val posterPath = legacyPath || livePath
        posterPath && safeUrl(url, setOf(host))
    }.getOrDefault(false)
    fun safeSourceUrl(url: String) = safeUrl(url, setOf("openlibrary.org", "www.themoviedb.org"))
    fun safeImportedLink(url: String) = runCatching {
        val uri = URI(url)
        val host = uri.host ?: return@runCatching false
        url.length <= 2048 && uri.scheme == "https" && uri.userInfo == null && uri.port in setOf(-1, 443) &&
            host.contains('.') && !host.endsWith(".local") && !host.endsWith(".localhost") &&
            !host.matches(Regex("[0-9.]+")) && !host.contains(':')
    }.getOrDefault(false)
    private fun safeUrl(url: String, hosts: Set<String>) = runCatching {
        val uri = URI(url)
        url.length <= 2048 && uri.scheme == "https" && uri.host in hosts && uri.userInfo == null && uri.port in setOf(-1, 443)
    }.getOrDefault(false)
}
