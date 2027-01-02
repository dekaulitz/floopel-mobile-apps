package com.floopel.feature.traveler.core.network

import com.floopel.feature.traveler.data.remote.isAppsSuccessEnvelope

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.time.TimeSource
import kotlinx.serialization.json.*

/** Session-memory page reads only; bounded, short lived and never persisted to disk. */
internal class TravelerReadCache(
    private val ttlMillis: Long = 10_000,
    private val maximumEntries: Int = 96,
    private val nowMillis: () -> Long = monotonicClock(),
) {
    init { require(ttlMillis > 0 && maximumEntries > 0) }
    internal data class Key(val path: String, val authorization: String?)
    private data class Entry(val value: ApiOutcome.Success, val at: Long, val lifetime: Long)
    private val lock = Mutex()
    private val entries = linkedMapOf<Key, Entry>()
    private var generation = 0L
    private val revisions = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val revision: Long get() = revisions.value
    private var freshReaders = 0
    internal suspend fun generation() = lock.withLock { generation }
    internal suspend fun get(key: Key): ApiOutcome.Success? = lock.withLock {
        if (freshReaders > 0) return@withLock null
        val entry = entries.remove(key) ?: return@withLock null
        if (nowMillis() - entry.at !in 0 until entry.lifetime) return@withLock null
        entries[key] = entry
        entry.value
    }
    internal suspend fun put(key: Key, value: ApiOutcome.Success, epoch: Long, maxAgeSeconds: Long? = null) = lock.withLock {
        if (epoch != generation) return@withLock
        entries.remove(key)
        if (value.responseBody.length > 262_144) return@withLock
        val envelope = runCatching { Json.parseToJsonElement(value.responseBody) as? JsonObject }.getOrNull()
        if (envelope == null || !envelope.isAppsSuccessEnvelope() || "data" !in envelope) return@withLock
        val lifetime = if (maxAgeSeconds != null && maxAgeSeconds <= ttlMillis / 1000)
            maxAgeSeconds.coerceAtLeast(0) * 1000 else ttlMillis
        if (lifetime > 0) entries[key] = Entry(value, nowMillis(), lifetime)
        while (entries.size > maximumEntries || entries.values.sumOf { it.value.responseBody.length } > 2_097_152)
            entries.remove(entries.keys.first())
    }
    suspend fun clear() = lock.withLock { entries.clear(); generation++; revisions.value = generation }
    /** A fresh rejection/no-store response also fences older in-flight reads from restoring the entry. */
    internal suspend fun remove(key: Key) { lock.withLock { entries.remove(key); generation++ } }
    suspend fun withFreshReads(block: suspend () -> Unit) {
        // An older response already in flight must not overwrite a manual refresh.
        lock.withLock { generation++; freshReaders++ }
        try { block() } finally { withContext(NonCancellable) { lock.withLock { freshReaders-- } } }
    }
    internal fun eligible(path: String): Boolean {
        // Only catalog reads. Nested resources may contain discussions, saved status,
        // private drafts or permissions and must never inherit the parent policy.
        if (!path.startsWith("/api/apps/v1/")) return false
        val route = path.substringBefore('?').removePrefix("/api/apps/v1/")
        val query = path.substringAfter('?', "").split('&')
        if (query.any { it.substringBefore('=') in locationParameters }) return false
        if (route == "itineraries") return "source=curated" in query
        if (route == "search") return true
        if (route == "locations/nearest" || route == "collections/for-you") return false
        val parts = route.split('/')
        return parts.first() in catalogResources && (parts.size <= 2 ||
            parts.size == 3 && parts.last() == "content" && parts.first() in contentParents)
    }

    private companion object {
        val locationParameters = setOf("lat", "lng", "latitude", "longitude", "radius_m", "bbox")
        val catalogResources = setOf("locations", "spots", "collections", "content")
        val contentParents = setOf("locations", "spots")
    }
}

private fun monotonicClock(): () -> Long {
    val start = TimeSource.Monotonic.markNow()
    return { start.elapsedNow().inWholeMilliseconds }
}
