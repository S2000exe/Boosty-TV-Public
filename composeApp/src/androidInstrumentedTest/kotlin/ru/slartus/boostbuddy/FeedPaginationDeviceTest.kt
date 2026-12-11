package ru.slartus.boostbuddy

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import java.io.IOException
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.slartus.boostbuddy.components.common.ProgressState
import ru.slartus.boostbuddy.components.feed.FeedPostItem
import ru.slartus.boostbuddy.components.feed.PostsFeedComponent
import ru.slartus.boostbuddy.data.Inject
import ru.slartus.boostbuddy.data.repositories.SettingsRepository
import ru.slartus.boostbuddy.data.repositories.models.Extra
import ru.slartus.boostbuddy.data.repositories.models.Posts

@RunWith(AndroidJUnit4::class)
class FeedPaginationDeviceTest {
    private val device = InstrumentationRegistry.getInstrumentation()

    @Test
    fun retriesTheSamePageOnceAndStopsOnARepeatedCursor() {
        val settings = Inject.instance<SettingsRepository>()
        assertFalse("Fixture requires a fresh app without a session", settings.hasLocalSession)
        lateinit var feed: FixtureFeed
        device.runOnMainSync { feed = FixtureFeed() }
        try {
            runBlocking { settings.putAccessToken("local-fixture") }
            device.runOnMainSync { feed.start() }
            device.runOnMainSync {
                assertEquals(Extra("older", false), feed.viewStates.value.cursor)
                feed.next()
                feed.next()
            }
            runBlocking { withTimeout(5_000) { feed.pageStarted.await() } }
            device.runOnMainSync {
                assertEquals(listOf(null, "older"), feed.offsets)
                assertEquals(Extra("older", false), feed.viewStates.value.cursor)
                assertTrue(feed.viewStates.value.items.last() is FeedPostItem.LoadingItem)
                feed.finishFailedPage.complete(Unit)
            }
            runBlocking { withTimeout(5_000) { feed.pageFailed.await() } }
            device.runOnMainSync {
                assertEquals(Extra("older", false), feed.viewStates.value.cursor)
                assertTrue(feed.viewStates.value.items.last() is FeedPostItem.ErrorItem)
                feed.onErrorItemClicked()
            }
            runBlocking { withTimeout(5_000) { feed.retried.await() } }
            device.runOnMainSync {
                assertEquals(listOf(null, "older", "older"), feed.offsets)
                assertNull(feed.viewStates.value.cursor)
                feed.next()
                assertEquals(3, feed.offsets.size)
            }
        } finally {
            device.runOnMainSync { feed.scope.cancel() }
            runBlocking { settings.putAccessToken(null) }
        }
    }

    private data class State(
        val cursor: Extra? = null,
        val items: ImmutableList<FeedPostItem> = persistentListOf(),
    )

    private class FixtureFeed : PostsFeedComponent<State, Unit>(
        DefaultComponentContext(LifecycleRegistry()), State(),
    ) {
        val offsets = mutableListOf<String?>()
        val pageStarted = CompletableDeferred<Unit>()
        val finishFailedPage = CompletableDeferred<Unit>()
        val pageFailed = CompletableDeferred<Unit>()
        val retried = CompletableDeferred<Unit>()

        override val extra get() = viewState.cursor
        override val viewStateItems get() = viewState.items

        fun start() = tokenChanged("local-fixture")
        fun next() = fetchNext()

        override suspend fun fetch(offset: String?): Result<Posts> {
            offsets += offset
            if (offset != null && offsets.size == 2) {
                pageStarted.complete(Unit)
                finishFailedPage.await()
                return Result.failure(IOException("fixture unavailable"))
            }
            return Result.success(Posts(emptyList(), Extra("older", false)))
        }

        override fun onProgressStateChanged(progressState: ProgressState) = Unit

        override fun onNewItems(items: ImmutableList<FeedPostItem>, extra: Extra?) {
            viewState = State(extra, items)
            if (items.lastOrNull() is FeedPostItem.ErrorItem) pageFailed.complete(Unit)
            if (offsets.size == 3 && extra == null) retried.complete(Unit)
        }
    }
}
