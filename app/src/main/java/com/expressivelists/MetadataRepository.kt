package com.expressivelists

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class LookupFailure(
    message: String,
    val status: Int? = null,
    val retryAfterSeconds: Long? = null,
    val rateLimitReset: String? = null,
) : IOException(message)

internal object MetadataParsers {
    fun books(raw: String): List<ItemMetadata> {
        val docs = JSONObject(raw).getJSONArray("docs")
        return (0 until minOf(docs.length(), 12)).mapNotNull { i ->
            val d = docs.getJSONObject(i); val key = d.optString("key"); val title = if (d.isNull("title")) "" else d.optString("title").trim().take(300)
            if (!key.matches(Regex("/works/OL[0-9]+W")) || title.isEmpty()) null else {
                val authors = d.optJSONArray("author_name") ?: JSONArray()
                ItemMetadata("openlibrary", key, title, "book", d.validYear("first_publish_year"),
                    (0 until minOf(authors.length(), 10)).map { authors.getString(it).take(300) },
                    artworkUrl = d.optLong("cover_i").takeIf { it > 0 }?.let { "https://covers.openlibrary.org/b/id/$it-M.jpg?default=false" },
                    sourceUrl = "https://openlibrary.org$key")
            }
        }.distinctBy { it.providerId }
    }
    fun movies(raw: String, television: Boolean = false): List<ItemMetadata> {
        val array = JSONObject(raw).getJSONArray("results")
        return (0 until minOf(array.length(), 12)).mapNotNull { i ->
            val d = array.getJSONObject(i); val id = d.optLong("id"); val titleKey = if (television) "name" else "title"; val title = if (d.isNull(titleKey)) "" else d.optString(titleKey).trim().take(300)
            val date = d.optString(if (television) "first_air_date" else "release_date")
            if (id <= 0 || title.isEmpty()) null else ItemMetadata("tmdb", id.toString(), title, if (television) "tv" else "movie", date.take(4).toIntOrNull()?.takeIf { it in 1..9999 },
                overview = d.optString("overview").take(10000), artworkUrl = d.optString("poster_path").takeIf { it.matches(Regex("/[A-Za-z0-9._-]+")) }?.let { "https://image.tmdb.org/t/p/w342$it" },
                sourceUrl = "https://www.themoviedb.org/${if (television) "tv" else "movie"}/$id", releaseDate = parseCalendarDate(date))
        }.distinctBy { it.providerId }
    }
    private fun JSONObject.validYear(key: String) = optInt(key).takeIf { it in 1..9999 }
}

/** Cancellable calls plus query-scoped effects prevent stale responses from updating the UI. */
internal class MetadataRepository(
    backendUrl: String = BuildConfig.METADATA_API_BASE_URL,
    private val context: Context? = null,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false).retryOnConnectionFailure(false).build(),
) {
    private val trialPrefs = context?.takeIf { BuildConfig.TRAKT_LOOKUP_ENABLED }
        ?.getSharedPreferences(if (BuildConfig.TRAKT_STAGING) "metadata_staging" else "metadata_trial", Context.MODE_PRIVATE)
    val screenProviderName get() = if (BuildConfig.PUBLIC_DISTRIBUTION ||
        BuildConfig.TRAKT_LOOKUP_ENABLED && trialPrefs?.getBoolean("use_tmdb", false) != true) "trakt" else "tmdb"
    private val configuredTraktId get() = if (BuildConfig.PUBLIC_DISTRIBUTION) BuildConfig.TRAKT_DEV_CLIENT_ID
        else trialPrefs?.getString("trakt_id", BuildConfig.TRAKT_DEV_CLIENT_ID).orEmpty()
    val hasTraktClientId get() = configuredTraktId.isNotBlank()
    val hasBuiltInTrialId get() = BuildConfig.TRAKT_DEV_CLIENT_ID.isNotBlank()
    fun configureTrial(useTmdb: Boolean, clientId: String? = null) {
        checkNotNull(trialPrefs).edit().putBoolean("use_tmdb", useTmdb).apply {
            clientId?.let { putString("trakt_id", it) }
        }.apply()
    }

    private val tmdb = TmdbLookup(backendUrl, ::json)
    private var traktId = ""
    private var trakt = TraktLookup(traktId, ::json)
    private fun traktLookup(): TraktLookup {
        val id = configuredTraktId
        if (traktId != id) {
            traktId = id
            trakt = TraktLookup(id, ::json)
            resultsCache.keys.removeAll { it.startsWith("trakt:") }
        }
        return trakt
    }

    private val searchMutex = Mutex()
    private var lastLegacySearchNanos = 0L
    private data class SearchResult(val items: List<ItemMetadata>, val cachedAt: Long)
    private val resultsCache = linkedMapOf<String, SearchResult>()
    private val imageCache = linkedMapOf<String, ByteArray>()
    private val imageMutex = Mutex()
    private val traktPosters = context?.cacheDir?.let { File(it, "trakt-posters") }
    fun supports(kind: Kind) = kind in setOf(Kind.BOOK, Kind.FILM, Kind.TV)
    suspend fun search(kind: Kind, query: String): List<ItemMetadata> = searchMutex.withLock {
        if (!supports(kind)) return@withLock emptyList()
        val provider = if (kind == Kind.BOOK) "openlibrary" else screenProviderName
        val traktProvider = if (provider == "trakt") traktLookup() else null
        val key = "$provider:${kind.name}:${query.trim().lowercase()}"
        resultsCache[key]?.takeIf {
            provider != "trakt" || System.nanoTime() - it.cachedAt < TimeUnit.MINUTES.toNanos(10)
        }?.let { return@withLock it.items }
        if (provider != "trakt") {
            // Preserve Open Library's anonymous pacing and the existing TMDB search pacing.
            val remaining = 1100L - (System.nanoTime() - lastLegacySearchNanos) / 1_000_000
            if (remaining > 0) delay(remaining)
            currentCoroutineContext().ensureActive()
            lastLegacySearchNanos = System.nanoTime()
        }
        val result = if (kind == Kind.BOOK) {
            val url = HttpUrl.Builder().scheme("https").host("openlibrary.org").addPathSegment("search.json")
                .addQueryParameter("q", query).addQueryParameter("fields", "key,title,author_name,first_publish_year,cover_i")
                .addQueryParameter("limit", "12").build()
            MetadataParsers.books(json(metadataRequest(url)))
        } else if (traktProvider != null) {
            withTimeoutOrNull(15_000) { traktProvider.search(kind, query) }
                ?: throw LookupFailure("Trakt lookup timed out. Please try again.")
        } else tmdb.search(kind, query)
        currentCoroutineContext().ensureActive()
        if (resultsCache.size >= 30) resultsCache.remove(resultsCache.keys.first())
        resultsCache[key] = SearchResult(result, System.nanoTime())
        result
    }

    suspend fun detail(item: ItemMetadata): ItemMetadata = searchMutex.withLock { traktLookup().detail(item) }

    suspend fun matchTrakt(legacy: ItemMetadata) = searchMutex.withLock { traktLookup().match(legacy) }

    private suspend fun json(request: Request) = fetch(request, 2_000_000).toString(Charsets.UTF_8)

    suspend fun artwork(m: ItemMetadata): ByteArray? {
        m.artworkData?.let { return withContext(Dispatchers.Default) { runCatching { Base64.getDecoder().decode(it) }.getOrNull() } }
        val isTrakt = m.provider == "trakt"
        val url = m.artworkUrl?.takeIf {
            if (isTrakt) MetadataCodec.safeTraktArtworkUrl(it) else MetadataCodec.safeArtworkUrl(it)
        } ?: return null
        val imageUrl = url.toHttpUrl()
        if (BuildConfig.PUBLIC_DISTRIBUTION && !isTrakt && imageUrl.host != "covers.openlibrary.org") return null
        return imageMutex.withLock {
            imageCache[url]?.let { return@withLock it }
            val cachedFile = if (isTrakt) traktPosters?.let { File(it, SyncPayload.hash(url) + ".jpg") } else null
            if (cachedFile != null) {
                withContext(Dispatchers.IO) {
                    if (cachedFile.length() in 8L..MetadataCodec.MAX_ARTWORK_BYTES.toLong()) {
                        runCatching { cachedFile.readBytes().also { cachedFile.setLastModified(System.currentTimeMillis()) } }.getOrNull()
                    } else null
                }?.let { return@withLock it }
            }
            val raw = fetch(metadataRequest(imageUrl), 2_000_000)
            val bytes = withContext(Dispatchers.Default) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                val options = BitmapFactory.Options().apply {
                    inSampleSize = 1
                    while (bounds.outWidth / inSampleSize > 512 || bounds.outHeight / inSampleSize > 768) inSampleSize *= 2
                }
                val original = BitmapFactory.decodeByteArray(raw, 0, raw.size, options) ?: return@withContext null
                val scale = minOf(1f, 320f / maxOf(original.width, original.height))
                val thumb = Bitmap.createScaledBitmap(original, (original.width * scale).toInt().coerceAtLeast(1), (original.height * scale).toInt().coerceAtLeast(1), true)
                try {
                    var quality = 85
                    val stream = ByteArrayOutputStream()
                    do { stream.reset(); thumb.compress(Bitmap.CompressFormat.JPEG, quality, stream); quality -= 15 } while (stream.size() > MetadataCodec.MAX_ARTWORK_BYTES && quality >= 25)
                    stream.toByteArray().takeIf { it.size <= MetadataCodec.MAX_ARTWORK_BYTES }
                } finally { if (thumb !== original) thumb.recycle(); original.recycle() }
            }
            if (bytes != null) {
                if (imageCache.size >= 30) imageCache.remove(imageCache.keys.first())
                imageCache[url] = bytes
                if (cachedFile != null) withContext(Dispatchers.IO) { savePoster(cachedFile, bytes) }
            }
            bytes
        }
    }
    private fun savePoster(file: File, bytes: ByteArray) {
        try {
            val folder = checkNotNull(file.parentFile)
            folder.mkdirs()
            val temp = File.createTempFile("poster-", ".tmp", folder)
            try {
                temp.writeBytes(bytes)
                if (temp.renameTo(file)) {
                    folder.listFiles()?.filter { it.extension in setOf("jpg", "tmp") }
                        ?.sortedByDescending { it.lastModified() }?.drop(128)?.forEach { it.delete() }
                }
            } finally { temp.delete() }
        } catch (_: IOException) {
            // The bounded memory cache still serves this poster for this session.
        }
    }

    suspend fun withSavedArtwork(m: ItemMetadata): ItemMetadata = try {
        withTimeout(8000) { artwork(m)?.let { m.copy(artworkData = Base64.getEncoder().encodeToString(it)) } ?: m }
    } catch (e: TimeoutCancellationException) { m }
      catch (e: CancellationException) { throw e }
      catch (_: IOException) { m }

    private suspend fun fetch(request: Request, maxBytes: Int): ByteArray = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (continuation.isActive) continuation.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        if (!it.isSuccessful) {
                            val message = when (it.code) {
                                401, 403 -> "The lookup provider could not authorise this request."
                                429 -> "The provider is busy. Please try again later."
                                else -> "Lookup is temporarily unavailable. Please try again."
                            }
                            val retryAfter = it.header("Retry-After")?.toLongOrNull()?.takeIf { seconds -> seconds >= 0 }
                            val reset = it.header("X-Ratelimit")?.let { header ->
                                runCatching { JSONObject(header).optString("until") }.getOrNull()
                            }
                            throw LookupFailure(message, it.code, retryAfter, reset)
                        }
                        val body = it.body ?: throw IOException("Empty response")
                        body.byteStream().use { input ->
                            val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
                            while (true) { val n = input.read(buffer); if (n < 0) break; if (out.size() + n > maxBytes) throw IOException("Response too large"); out.write(buffer, 0, n) }
                            out.toByteArray()
                        }
                    }
                }
                if (continuation.isActive) result.fold({ continuation.resume(it) }, { continuation.resumeWithException(it) })
            }
        })
    }
    companion object {
        @Volatile private var appContext: Context? = null
        fun initialize(context: Context) { appContext = context.applicationContext }
        val shared by lazy { MetadataRepository(context = appContext) }
    }
}
