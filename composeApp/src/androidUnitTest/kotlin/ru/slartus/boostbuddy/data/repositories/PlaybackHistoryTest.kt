package ru.slartus.boostbuddy.data.repositories

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import ru.slartus.boostbuddy.components.history.HistoryState
import ru.slartus.boostbuddy.components.history.LibraryTab
import ru.slartus.boostbuddy.data.history.PlaybackHistory
import ru.slartus.boostbuddy.data.history.LibraryVideo
import ru.slartus.boostbuddy.data.history.PlaybackKey
import ru.slartus.boostbuddy.data.history.PlaybackSample
import ru.slartus.boostbuddy.data.history.toEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaybackHistoryTest {
    private val key = PlaybackKey("account", "creator", "post", "first-video")

    @Test
    fun tvResumeRewindsAfterAnHourOfInactivity() {
        val lastWatchedAt = 10_000L
        val hour = 3_600_000L
        val entry = PlaybackSample(42_000, 100_000, false).toEntry(key, "Видео", lastWatchedAt)

        assertEquals(42_000L, entry.resumeAfterIdle(lastWatchedAt + hour - 1))
        assertEquals(27_000L, entry.resumeAfterIdle(lastWatchedAt + hour))
        assertEquals(42_000L, entry.resumeAfterIdle(lastWatchedAt - 1))
        assertEquals(0L, entry.copy(positionMs = 10_000L).resumeAfterIdle(lastWatchedAt + hour))
        assertEquals(0L, entry.copy(completed = true).resumeAfterIdle(lastWatchedAt + hour))
    }

    @Test
    fun savesProgressAcrossRepositoryInstances() = runBlocking {
        val storage = InMemorySettings()
        val first = PlaybackHistory(storage, Json, this)
        first.save(PlaybackSample(42_123, 100_000, false).toEntry(key, "Видео", 123))

        val reopened = PlaybackHistory(storage, Json, this)
        val restored = reopened.get(key)
        assertEquals(42_123L, restored?.resumePositionMs)
        assertEquals(100_000L, restored?.durationMs)
        assertEquals(123L, restored?.lastWatchedAt)
    }

    @Test
    fun separatesAccountsAndVideosWithinTheSamePost() = runBlocking {
        val storage = InMemorySettings()
        val history = PlaybackHistory(storage, Json, this)
        val otherAccount = key.copy(accountId = "account-two")
        val otherVideo = key.copy(videoId = "second-video")
        history.save(PlaybackSample(10_000, 100_000, false).toEntry(key, "First", 1))
        history.save(PlaybackSample(20_000, 100_000, false).toEntry(otherVideo, "Second", 2))
        history.save(PlaybackSample(30_000, 100_000, false).toEntry(otherAccount, "Other", 3))

        assertEquals(listOf(otherVideo, key), history.observe(key.accountId).first().map { it.key })
        assertEquals(listOf(otherAccount), history.observe(otherAccount.accountId).first().map { it.key })
        assertEquals(10_000L, history.get(key)?.resumePositionMs)
        assertEquals(30_000L, history.get(otherAccount)?.resumePositionMs)
    }

    @Test
    fun clearsOnlyTheActiveHistoryAndKeepsFavorites() = runBlocking {
        val store = InMemorySettings()
        val history = PlaybackHistory(store, Json, this)
        val other = key.copy(accountId = "other")
        val video = LibraryVideo(key, "Видео")
        history.save(PlaybackSample(20, 100, false).toEntry(key, video.title, 1L))
        history.save(PlaybackSample(20, 100, false).toEntry(other, video.title, 1L))
        history.toggleFavorite(video, 2L)

        history.clearHistory(key.accountId)
        val reopened = PlaybackHistory(store, Json, this)
        assertNull(reopened.get(key))
        assertEquals(20L, reopened.get(other)?.positionMs)
        assertEquals(listOf(video), reopened.observeFavorites(key.accountId).first().map { it.video })
        reopened.toggleFavorite(video, 3L)
        assertTrue(reopened.observeFavorites(key.accountId).first().isEmpty())
    }

    @Test
    fun ignoresDamagedRecords() = runBlocking {
        val storage = InMemorySettings()
        storage.putString(key.storageKey, "invalid JSON")
        val history = PlaybackHistory(storage, Json, this)

        assertNull(history.get(key))
        assertTrue(history.observe(key.accountId).first().isEmpty())
    }

    @Test
    fun startsCompletedVideosFromBeginning() {
        val incomplete = PlaybackSample(94_999, 100_000, false).toEntry(key, "Видео", 123)
        assertFalse(incomplete.completed)
        assertEquals(94_999L, incomplete.resumePositionMs)

        val completed = PlaybackSample(95_000, 100_000, false).toEntry(key, "Видео", 123)
        assertTrue(completed.completed)
        assertEquals(0L, completed.resumePositionMs)
    }

    @Test
    fun continueWatchingOnlyShowsVideosWithAResumePosition() {
        val partial = PlaybackSample(30_000, 100_000, false).toEntry(key, "Недосмотренное", 2, createdAt = 1_700_000_000L)
        val brief = PlaybackSample(29_999, 100_000, false)
            .toEntry(key.copy(videoId = "brief"), "Короткий просмотр", 4)
        val done = PlaybackSample(95_000, 100_000, false)
            .toEntry(key.copy(videoId = "done"), "Просмотренное", 3)
        val untouched = PlaybackSample(0, 100_000, false)
            .toEntry(key.copy(videoId = "untouched"), "Открытое", 1)
        val history = HistoryState(LibraryTab.History, entries = listOf(done, partial, untouched, brief))

        val unfinished = history.copy(tab = LibraryTab.ContinueWatching).videos.single()
        assertEquals(key, unfinished.key)
        assertEquals(1_700_000_000L, unfinished.createdAt)
        assertEquals(4, history.videos.size)
    }

    @Test
    fun hidingFromContinueWatchingSurvivesNewSamplesAndKeepsHistory() = runBlocking {
        val storage = InMemorySettings()
        val first = PlaybackHistory(storage, Json, this)
        first.save(PlaybackSample(32_000, 100_000, false).toEntry(key, "Видео", 1))
        first.setContinueWatchingHidden(key, true)

        val reopened = PlaybackHistory(storage, Json, this)
        reopened.save(PlaybackSample(35_000, 100_000, false).toEntry(key, "Видео", 2))
        val entries = reopened.observe(key.accountId).first()
        val state = HistoryState(LibraryTab.ContinueWatching, entries = entries)
        assertTrue(state.videos.isEmpty())
        assertEquals(listOf(key), state.copy(tab = LibraryTab.History).videos.map { it.key })
        assertEquals(35_000L, reopened.get(key)?.resumePositionMs)

        reopened.setContinueWatchingHidden(key, false)
        val restored = reopened.observe(key.accountId).first()
        assertEquals(listOf(key), state.copy(entries = restored).videos.map { it.key })
    }

    @Test
    fun clampsInvalidValuesAndRespectsExplicitEnd() {
        val unknown = PlaybackSample(-1, -1, false).toEntry(key, "Видео", 0)
        assertEquals(0L, unknown.durationMs)
        assertEquals(0L, unknown.positionMs)
        assertFalse(unknown.completed)
        assertTrue(PlaybackSample(10, -1, true).toEntry(key, "Видео", 0).completed)
        assertEquals(10L, PlaybackSample(11, 10, false).toEntry(key, "Видео", 0).positionMs)
    }
}
