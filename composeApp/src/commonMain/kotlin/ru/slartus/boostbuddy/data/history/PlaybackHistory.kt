package ru.slartus.boostbuddy.data.history

import com.russhwolf.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PlaybackKey(
    val accountId: String,
    val creatorId: String,
    val postId: String,
    val videoId: String,
) {
    internal val storageKey: String
        get() = accountPrefix(accountId) + listOf(creatorId, postId, videoId).joinToString("") { part(it) }

    internal companion object {
        fun accountPrefix(accountId: String) = "playback.v1." + part(accountId)
        private fun part(value: String) = "${value.length}:$value"
    }
}

@Serializable
data class PlaybackEntry(
    val key: PlaybackKey,
    val title: String,
    val positionMs: Long,
    val durationMs: Long,
    val lastWatchedAt: Long,
    val completed: Boolean,
    val hiddenFromContinueWatching: Boolean = false,
    val createdAt: Long = 0,
) {
    internal val resumePositionMs: Long
        get() = if (completed) 0 else positionMs

    internal fun resumeAfterIdle(nowMs: Long): Long =
        rewindAfterLongPause(resumePositionMs, nowMs - lastWatchedAt)

    internal val showInContinueWatching: Boolean
        get() = resumePositionMs >= 30_000L && !hiddenFromContinueWatching
}

internal fun rewindAfterLongPause(positionMs: Long, pausedMillis: Long): Long {
    val rewindMs = if (pausedMillis >= 60 * 60 * 1_000L) 15_000L else 0L
    return (positionMs.coerceAtLeast(0L) - rewindMs).coerceAtLeast(0L)
}

@Serializable
data class LibraryVideo(
    val key: PlaybackKey,
    val title: String,
    val createdAt: Long = 0,
    val thumbnail: String? = null,
)

@Serializable
data class FavoriteVideo(val video: LibraryVideo, val addedAt: Long)

data class PlaybackSample(val positionMs: Long, val durationMs: Long, val ended: Boolean)

internal fun PlaybackSample.toEntry(key: PlaybackKey, title: String, now: Long, createdAt: Long = 0): PlaybackEntry {
    val duration = durationMs.coerceAtLeast(0L)
    val position = positionMs.coerceAtLeast(0L).let { if (duration > 0L) it.coerceAtMost(duration) else it }
    val completed = ended || (duration > 0L && position >= duration - duration / 20)
    return PlaybackEntry(key, title, position, duration, now, completed, createdAt = createdAt)
}

internal class PlaybackHistory(
    private val settings: Settings,
    private val json: Json,
    private val applicationScope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val changes = MutableStateFlow(0L)

    fun observe(accountId: String): Flow<List<PlaybackEntry>> =
        changes.map { list(accountId) }.distinctUntilChanged()

    fun observeFavorites(accountId: String): Flow<List<FavoriteVideo>> =
        changes.map {
            withContext(Dispatchers.IO) {
                val prefix = favoritePrefix(accountId)
                settings.keys.asSequence()
                    .filter { it.startsWith(prefix) }
                    .mapNotNull { key -> read<FavoriteVideo>(key) }
                    .filter { it.video.key.accountId == accountId }
                    .sortedByDescending { it.addedAt }
                    .toList()
            }
        }.distinctUntilChanged()

    suspend fun toggleFavorite(video: LibraryVideo, addedAt: Long) = mutate {
        val storageKey = favoriteKey(video.key)
        if (hasKey(storageKey)) remove(storageKey) else putString(storageKey, json.encodeToString(FavoriteVideo(video, addedAt)))
    }

    suspend fun removeEntry(key: PlaybackKey) = mutate { remove(key.storageKey) }

    suspend fun setContinueWatchingHidden(key: PlaybackKey, hidden: Boolean) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val entry = readEntry(key.storageKey) ?: return@withContext
            if (entry.key != key || entry.hiddenFromContinueWatching == hidden) return@withContext
            settings.putString(key.storageKey, json.encodeToString(entry.copy(hiddenFromContinueWatching = hidden)))
            changes.value += 1
        }
    }

    suspend fun clearHistory(accountId: String) = mutate {
        val prefix = PlaybackKey.accountPrefix(accountId)
        keys.filter { it.startsWith(prefix) }.forEach(::remove)
    }

    suspend fun cachedCatalog(accountId: String): List<LibraryVideo> = withContext(Dispatchers.IO) {
        read<List<LibraryVideo>>(catalogKey(accountId)).orEmpty().filter { it.key.accountId == accountId }
    }

    suspend fun cacheCatalog(accountId: String, videos: List<LibraryVideo>) = withContext(Dispatchers.IO) {
        val recent = videos.filter { it.key.accountId == accountId }.sortedByDescending { it.createdAt }.take(120)
        if (recent.isNotEmpty()) settings.putString(catalogKey(accountId), json.encodeToString(recent))
    }

    private suspend fun mutate(change: Settings.() -> Unit) = mutex.withLock {
        withContext(Dispatchers.IO) {
            settings.change()
            changes.value += 1
        }
    }

    private fun favoritePrefix(accountId: String) = "favorite." + PlaybackKey.accountPrefix(accountId)
    private fun favoriteKey(key: PlaybackKey) = "favorite." + key.storageKey
    private fun catalogKey(accountId: String) = "catalog." + PlaybackKey.accountPrefix(accountId)

    suspend fun get(key: PlaybackKey): PlaybackEntry? = mutex.withLock {
        withContext(Dispatchers.IO) { readEntry(key.storageKey)?.takeIf { it.key == key } }
    }

    fun record(entry: PlaybackEntry) {
        // Acquire the lock in callback order. The application owns pending writes when a player closes.
        applicationScope.launch(start = CoroutineStart.UNDISPATCHED) { save(entry) }
    }

    internal suspend fun save(entry: PlaybackEntry) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val storageKey = entry.key.storageKey
            val previous = readEntry(storageKey)
            // Samples update progress. Visibility is an explicit action and survives pending writes.
            val updated = entry.copy(
                hiddenFromContinueWatching = previous?.hiddenFromContinueWatching == true,
                createdAt = entry.createdAt.takeIf { it > 0 } ?: previous?.createdAt ?: 0L,
            )
            if (previous?.copy(lastWatchedAt = entry.lastWatchedAt) == updated) return@withContext
            settings.putString(storageKey, json.encodeToString(updated))
            changes.value += 1
        }
    }

    private suspend fun list(accountId: String): List<PlaybackEntry> = mutex.withLock {
        withContext(Dispatchers.IO) {
            val prefix = PlaybackKey.accountPrefix(accountId)
            settings.keys.asSequence()
                .filter { it.startsWith(prefix) }
                .mapNotNull(::readEntry)
                .filter { it.key.accountId == accountId }
                .sortedByDescending { it.lastWatchedAt }
                .toList()
        }
    }

    private fun readEntry(storageKey: String): PlaybackEntry? = read(storageKey)

    private inline fun <reified T> read(storageKey: String): T? {
        val value = settings.getStringOrNull(storageKey) ?: return null
        return try {
            json.decodeFromString<T>(value)
        } catch (_: SerializationException) {
            null
        }
    }
}
