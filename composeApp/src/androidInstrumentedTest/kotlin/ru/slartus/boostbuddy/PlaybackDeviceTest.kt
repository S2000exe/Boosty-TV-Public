package ru.slartus.boostbuddy

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.slartus.boostbuddy.data.Inject
import ru.slartus.boostbuddy.data.history.PlaybackHistory
import ru.slartus.boostbuddy.data.history.PlaybackKey
import ru.slartus.boostbuddy.data.history.toEntry
import ru.slartus.boostbuddy.ui.widgets.playbackSample

@RunWith(AndroidJUnit4::class)
class PlaybackDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val key = PlaybackKey("ci-device-profile", "fixture", "fixture-post", "fixture-video")

    @Test
    fun restoresPositionWithMedia3() {
        val phase = InstrumentationRegistry.getArguments().getString("phase")
        val video = File(instrumentation.targetContext.cacheDir, "ci-playback.mp4")
        instrumentation.context.assets.open("ci-playback.mp4").use { input ->
            video.outputStream().use { output -> input.copyTo(output) }
        }
        try {
            when (phase) {
                "save" -> savePosition(video)
                "restore" -> restorePosition(video)
                else -> {
                    savePosition(video)
                    restorePosition(video)
                }
            }
        } finally {
            video.delete()
        }
    }

    private fun savePosition(video: File) {
        val history = Inject.instance<PlaybackHistory>()
        runBlocking { history.clearHistory(key.accountId) }
        val player = ReadyPlayer(video, 7_000L)
        try {
            val sample = player.readSample()
            assertEquals(7_000L, sample.positionMs)
            assertTrue(sample.durationMs > sample.positionMs)
            history.record(sample.toEntry(key, "CI fixture", 1L))
            runBlocking {
                withTimeout(5_000L) {
                    history.observe(key.accountId).first { entries -> entries.any { it.key == key } }
                }
            }
        } finally {
            player.release()
        }
    }

    private fun restorePosition(video: File) {
        val history = Inject.instance<PlaybackHistory>()
        val entry = runBlocking { requireNotNull(history.get(key)) }
        assertEquals(7_000L, entry.resumePositionMs)
        val player = ReadyPlayer(video, entry.resumePositionMs)
        try {
            assertEquals(entry.resumePositionMs, player.readSample().positionMs)
        } finally {
            player.release()
            runBlocking { history.clearHistory(key.accountId) }
        }
    }

    private inner class ReadyPlayer(video: File, position: Long) {
        private lateinit var player: ExoPlayer
        private val ready = CountDownLatch(1)
        private var error: PlaybackException? = null

        init {
            instrumentation.runOnMainSync {
                player = ExoPlayer.Builder(instrumentation.targetContext).build().apply {
                    addListener(object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_READY) ready.countDown()
                        }

                        override fun onPlayerError(failure: PlaybackException) {
                            error = failure
                            ready.countDown()
                        }
                    })
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(video)), position)
                    prepare()
                }
            }
        }

        fun readSample(): ru.slartus.boostbuddy.data.history.PlaybackSample {
            assertTrue("Media3 reached playback readiness", ready.await(20, TimeUnit.SECONDS))
            error?.let { throw AssertionError("Media3 could not load the fixture", it) }
            var sample: ru.slartus.boostbuddy.data.history.PlaybackSample? = null
            instrumentation.runOnMainSync { sample = player.playbackSample() }
            assertNotNull(sample)
            return requireNotNull(sample)
        }

        fun release() = instrumentation.runOnMainSync { player.release() }
    }
}
