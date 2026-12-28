package com.expressivelists

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.random.Random

internal interface ScreenMetadataProvider {
    suspend fun search(kind: Kind, query: String): List<ItemMetadata>
}

internal class TmdbLookup(
    private val backendUrl: String,
    private val fetch: suspend (Request) -> String,
) : ScreenMetadataProvider {
    override suspend fun search(kind: Kind, query: String): List<ItemMetadata> {
        val base = backendUrl.toHttpUrlOrNull()
            ?: throw LookupFailure("TMDB lookup is unavailable in this build. You can add a title manually.")
        if (base.scheme != "https") throw LookupFailure("Online lookup needs a secure service connection.")
        val url = base.newBuilder().addPathSegments("v1/search")
            .addQueryParameter("type", if (kind == Kind.TV) "tv" else "movie")
            .addQueryParameter("q", query).build()
        return MetadataParsers.movies(fetch(metadataRequest(url)), television = kind == Kind.TV)
    }
}

internal class TraktLookup(
    private val clientId: String,
    private val fetch: suspend (Request) -> String,
    private val nanoTime: () -> Long = System::nanoTime,
    private val now: () -> Instant = Instant::now,
    private val jitter: () -> Long = { Random.nextLong(0, 5) },
) : ScreenMetadataProvider {
    private val api = "https://api.trakt.tv/".toHttpUrl()
    private var limitedAtNanos: Long? = null
    private var pauseNanos = 0L
    private var consecutiveRateLimits = 0

    override suspend fun search(kind: Kind, query: String): List<ItemMetadata> = coroutineScope {
        require(kind == Kind.FILM || kind == Kind.TV)
        val type = if (kind == Kind.TV) "show" else "movie"
        val exact = async { TraktParser.results(query(type, query, exact = true), type) }
        val broader = async { TraktParser.results(query(type, query, exact = false), type) }
        (exact.await() + broader.await()).distinctBy { it.identity }.take(12)
    }

    private suspend fun query(type: String, query: String, exact: Boolean): String {
        val url = api.newBuilder().addPathSegments("search/$type")
        if (exact) url.addPathSegment("exact")
        return get(url.addQueryParameter("query", if (exact) query else escapeTraktQuery(query)).addQueryParameter("extended", "full")
            .addQueryParameter("limit", if (exact) "12" else "30").build())
    }

    suspend fun detail(item: ItemMetadata): ItemMetadata {
        require(item.provider == "trakt" && MetadataCodec.validExternalId(item.providerId))
        val type = if (item.mediaType == "tv") "show" else "movie"
        val url = api.newBuilder().addPathSegments("${type}s/${item.providerId}")
            .addQueryParameter("extended", "full").build()
        val detail = TraktParser.item(JSONObject(get(url)), type)
        if (detail?.identity != item.identity) throw LookupFailure("Trakt returned an unexpected title. The search details are still available.")
        return detail.copy(tmdbId = detail.tmdbId ?: item.tmdbId)
    }

    suspend fun match(legacy: ItemMetadata): TraktMatch {
        require(legacy.provider == "tmdb" && legacy.mediaType in setOf("movie", "tv"))
        val tmdbId = legacy.providerId
        if (!MetadataCodec.validExternalId(tmdbId)) return TraktMatch.Missing
        val type = if (legacy.mediaType == "tv") "show" else "movie"
        val url = api.newBuilder().addPathSegments("search/tmdb/$tmdbId").addQueryParameter("type", type).build()
        val results = try {
            get(url)
        } catch (e: LookupFailure) {
            if (e.status == 404) return TraktMatch.Missing
            throw e
        }
        return matchTraktExternalId(legacy, TraktParser.results(results, type))
    }

    private suspend fun get(url: HttpUrl): String {
        if (clientId.isBlank()) throw LookupFailure("Trakt lookup needs the trial’s development Client ID. Set it in Settings → About → Data sources.")
        checkCooldown()
        val request = metadataRequest(url).newBuilder()
            .header("Content-Type", "application/json")
            .header("trakt-api-key", clientId).header("trakt-api-version", "2").build()
        return try {
            fetch(request).also { resetBackoffIfReady() }
        } catch (e: LookupFailure) {
            if (e.status == 429) recordRateLimit(e)
            throw e
        }
    }

    @Synchronized private fun checkCooldown() {
        if (isCoolingDown()) throw LookupFailure("Trakt is rate limiting requests. Please try again later.", 429)
    }

    private fun isCoolingDown() = limitedAtNanos?.let { nanoTime() - it < pauseNanos } == true

    @Synchronized private fun resetBackoffIfReady() {
        if (!isCoolingDown()) consecutiveRateLimits = 0
    }

    @Synchronized private fun recordRateLimit(error: LookupFailure) {
        val reset = error.rateLimitReset?.let {
            runCatching { java.time.Duration.between(now(), Instant.parse(it)).seconds + 1 }.getOrNull()
        }?.takeIf { it > 0 }
        val fallback = (15L shl consecutiveRateLimits) + jitter()
        val seconds = maxOf(error.retryAfterSeconds ?: 0L, reset ?: 0L).takeIf { it > 0 } ?: fallback
        val at = nanoTime()
        val remaining = limitedAtNanos?.let { pauseNanos - (at - it) } ?: 0L
        limitedAtNanos = at
        pauseNanos = maxOf(remaining, TimeUnit.SECONDS.toNanos(seconds))
        consecutiveRateLimits = (consecutiveRateLimits + 1).coerceAtMost(4)
    }
}

internal sealed interface TraktMatch {
    data object Missing : TraktMatch
    data object Ambiguous : TraktMatch
    data class Found(val item: ItemMetadata) : TraktMatch
}

internal fun matchTraktExternalId(legacy: ItemMetadata, candidates: List<ItemMetadata>): TraktMatch {
    val matches = candidates.filter {
        it.provider == "trakt" && it.mediaType == legacy.mediaType && it.tmdbId == legacy.providerId
    }.distinctBy { it.identity }
    return when (matches.size) {
        0 -> TraktMatch.Missing
        1 -> TraktMatch.Found(matches.single())
        else -> TraktMatch.Ambiguous
    }
}

/** Attach a verified identity without replacing any legacy provider content or personal fields. */
internal fun ItemMetadata.linkTrakt(candidate: ItemMetadata): ItemMetadata {
    require(linkedTraktId == null && provider == "tmdb" && matchTraktExternalId(this, listOf(candidate)) is TraktMatch.Found)
    return copy(linkedTraktId = candidate.providerId)
}

internal fun Entry.isTraktLinkOf(previous: Entry): Boolean {
    val link = metadata?.linkedTraktId ?: return false
    if (previous.metadata?.linkedTraktId != null || !MetadataCodec.validExternalId(link)) return false
    return copy(metadata = metadata.copy(linkedTraktId = null)) == previous
}

internal object TraktParser {
    fun results(raw: String, type: String): List<ItemMetadata> {
        val array = JSONArray(raw)
        return (0 until array.length()).mapNotNull { i ->
            val wrapper = array.optJSONObject(i)
            val row = wrapper?.takeIf { it.optString("type") == type }?.optJSONObject(type) ?: return@mapNotNull null
            item(row, type)
        }
    }

    fun item(row: JSONObject, type: String): ItemMetadata? {
        require(type in setOf("movie", "show"))
        val ids = row.optJSONObject("ids") ?: return null
        val id = ids.optString("trakt").takeIf(MetadataCodec::validExternalId) ?: return null
        val title = row.text("title").take(300).ifBlank { return null }
        val date = parseCalendarDate(row.text(if (type == "movie") "released" else "first_aired").substringBefore('T'))
        val media = if (type == "movie") "movie" else "tv"
        val slug = ids.text("slug").takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,180}")) }
        val posters = row.optJSONObject("images")?.optJSONArray("poster")
        val artwork = (0 until (posters?.length() ?: 0)).firstNotNullOfOrNull { i ->
            val value = posters?.optString(i).orEmpty()
            val url = if (value.startsWith("https://")) value else "https://$value"
            url.takeIf(MetadataCodec::safeTraktArtworkUrl)
        }
        return ItemMetadata(
            provider = "trakt", providerId = id, canonicalTitle = title, mediaType = media,
            year = row.optInt("year").takeIf { it in 1..9999 } ?: date?.year,
            overview = row.text("overview").take(10000), artworkUrl = artwork,
            sourceUrl = "https://trakt.tv/${type}s/${slug ?: id}", releaseDate = date,
            tmdbId = ids.optString("tmdb").takeIf(MetadataCodec::validExternalId),
        )
    }

    private fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key).trim()
}

internal fun metadataRequest(url: HttpUrl) = Request.Builder().url(url)
    .header("User-Agent", if (BuildConfig.OPEN_LIBRARY_CONTACT.isNotBlank() &&
        url.host in setOf("openlibrary.org", "covers.openlibrary.org")) {
        "ExpressiveLists/${BuildConfig.VERSION_NAME} (${BuildConfig.OPEN_LIBRARY_CONTACT})"
    } else "ExpressiveLists/${BuildConfig.VERSION_NAME}").build()

// The broader endpoint interprets these characters as search operators.
internal fun escapeTraktQuery(query: String): String = buildString {
    for (char in query) {
        if (char in "\\+-&|!(){}[]^\"~*?:/") append('\\')
        append(char)
    }
}
