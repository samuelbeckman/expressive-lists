package com.expressivelists

import java.security.MessageDigest

/** Cloud copies exclude reproducible cover caches, never original metadata or ratings. */
internal object SyncPayload {
    const val MAX_BYTES = 800_000
    fun encode(data: AppData): String = Codec.encode(data.copy(lists = data.lists.map { l -> l.copy(entries = l.entries.map { e ->
        e.copy(metadata = e.metadata?.let { if (it.artworkUrl != null) it.copy(artworkData = null) else it })
    }) }))
    fun hash(payload: String) = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    fun checked(data: AppData): String = encode(data).also { if (it.toByteArray(Charsets.UTF_8).size > MAX_BYTES) throw LibrarySyncSizeException() }
    fun restore(payload: String, local: AppData): AppData {
        val caches = local.lists.flatMap { it.entries }.associateBy { it.id }
        val remote = Codec.decode(payload)
        return remote.copy(lists = remote.lists.map { l -> l.copy(entries = l.entries.map { e ->
            val cached = caches[e.id]?.metadata
            if (e.metadata?.artworkData == null && e.metadata != null && cached != null && cached.identity == e.metadata.identity && cached.artworkUrl == e.metadata.artworkUrl)
                e.copy(metadata = e.metadata.copy(artworkData = cached.artworkData)) else e
        }) })
    }
}

internal class LibrarySyncSizeException : IllegalArgumentException("Saved on this device")
