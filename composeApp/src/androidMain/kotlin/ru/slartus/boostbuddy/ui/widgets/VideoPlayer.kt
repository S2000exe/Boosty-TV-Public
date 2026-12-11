package ru.slartus.boostbuddy.ui.widgets

import android.annotation.SuppressLint
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.session.MediaSession
import androidx.media3.common.PlaybackException
import io.github.aakira.napier.Napier
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import ru.slartus.boostbuddy.BuildConfig
import ru.slartus.boostbuddy.components.video.PlaybackProblem
import ru.slartus.boostbuddy.components.video.VideoState
import ru.slartus.boostbuddy.data.history.PlaybackSample
import ru.slartus.boostbuddy.data.history.rewindAfterLongPause
import ru.slartus.boostbuddy.data.repositories.models.PlayerUrl
import ru.slartus.boostbuddy.data.repositories.models.VideoQuality
import ru.slartus.boostbuddy.data.repositories.models.VideoScaleMode
import ru.slartus.boostbuddy.ui.common.KeepScreenOnEffect
import ru.slartus.boostbuddy.ui.common.isTvPlatform

private const val SEEK_UPDATE_INTERVAL_MS = 1_000L
private const val HISTORY_CHECKPOINT_MS = 8_000L
private const val FIRST_FRAME_TIMEOUT_MS = 8_000L

private class PlaybackResumeState(var positionMs: Long) {
    var playWhenReady = true
    var pausedAtMs: Long? = null
    var lastCheckpoint: PlaybackSample? = null
}

private class VideoOutputState {
    var renderedFrame = false
    var playingWithoutFrameSinceMs: Long? = null
}

@Composable
actual fun VideoPlayer(
    vid: String,
    playerUrl: PlayerUrl,
    title: String,
    postTitle: String,
    description: String,
    position: Long,
    playbackSpeed: Float,
    scaleMode: VideoScaleMode,
    compatibleTvVideoOutput: Boolean,
    isLive: Boolean,
    liveStartedAtSeconds: Long?,
    retryToken: Int,
    controlsEnabled: Boolean,
    onVideoStateChange: (VideoState) -> Unit,
    onContentPositionChange: (Long) -> Unit,
    onPlaybackSample: (PlaybackSample) -> Unit,
    onStopClick: () -> Unit,
    onSettingsClick: (() -> Unit)?
) {
    val context = LocalContext.current
    val tv = isTvPlatform()
    val resume = remember(vid) { PlaybackResumeState(position.coerceAtLeast(0L)) }
    var playingPosition by remember(vid) { mutableLongStateOf(resume.positionMs) }

    var isEnded by remember { mutableStateOf(false) }
    val playRequested = remember { mutableStateOf(false) }
    var playerRestart by remember(vid) { mutableIntStateOf(0) }
    var retriedVideoOutput by remember(vid, retryToken) { mutableStateOf(false) }

    val exoPlayer = rememberPlayer(
        vid = vid,
        retryToken = retryToken,
        playerRestart = playerRestart,
        onVideoStateChange = { state ->
            onVideoStateChange(state)
            isEnded = state == VideoState.Ended
        },
        onContentPositionChange = {
            playingPosition = it
            onContentPositionChange(it)
        }
    )
    var isPlayingVideo by remember(exoPlayer) { mutableStateOf(false) }
    if (isPlayingVideo) KeepScreenOnEffect()

    val videoOutput = remember(exoPlayer) { VideoOutputState() }
    val reportVideoState by rememberUpdatedState(onVideoStateChange)
    val monitorOutput by rememberUpdatedState(controlsEnabled)

    LaunchedEffect(exoPlayer) {
        while (isActive) {
            if (exoPlayer.playerError == null && !exoPlayer.currentTimeline.isEmpty) {
                playingPosition = exoPlayer.contentPosition
                if (!isLive) resume.positionMs = playingPosition
            }
            if (monitorOutput && !videoOutput.renderedFrame && exoPlayer.isPlaying &&
                exoPlayer.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)
            ) {
                val now = SystemClock.elapsedRealtime()
                val since = videoOutput.playingWithoutFrameSinceMs ?: now
                videoOutput.playingWithoutFrameSinceMs = since
                if (now - since >= FIRST_FRAME_TIMEOUT_MS) {
                    if (retriedVideoOutput) {
                        exoPlayer.pause()
                        reportVideoState(VideoState.Error(PlaybackProblem.Decoder))
                    } else {
                        retriedVideoOutput = true
                        playerRestart++
                    }
                    break
                }
            } else {
                videoOutput.playingWithoutFrameSinceMs = null
            }
            delay(SEEK_UPDATE_INTERVAL_MS)
        }
    }

    val recordProgress by rememberUpdatedState(onPlaybackSample)
    fun checkpoint() {
        if (isLive || exoPlayer.playerError != null) return
        exoPlayer.playbackSample()?.let { sample ->
            resume.positionMs = sample.positionMs
            if (sample != resume.lastCheckpoint) {
                resume.lastCheckpoint = sample
                recordProgress(sample)
            }
        }
    }

    LaunchedEffect(exoPlayer) {
        while (isActive) {
            delay(HISTORY_CHECKPOINT_MS)
            if (exoPlayer.isPlaying) checkpoint()
        }
    }

    exoPlayer.observeLifeCycle(
        onBackground = ::checkpoint,
        onForegroundAfterStop = {
            if (tv && controlsEnabled && exoPlayer.playerError == null &&
                exoPlayer.playbackState != Player.STATE_ENDED
            ) {
                retriedVideoOutput = false
                playerRestart++
            }
        },
    )

    DisposableEffect(exoPlayer) {
        val mediaSession = MediaSession.Builder(context, exoPlayer)
            .setId("boosty-player-${System.identityHashCode(exoPlayer)}")
            .build()
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                resume.playWhenReady = playWhenReady
                playRequested.value = playWhenReady
                if (tv && !isLive) {
                    val now = SystemClock.elapsedRealtime()
                    if (playWhenReady) {
                        val pausedAt = resume.pausedAtMs
                        resume.pausedAtMs = null
                        if (pausedAt != null && exoPlayer.isCurrentMediaItemSeekable) {
                            val positionMs = exoPlayer.contentPosition
                            val target = rewindAfterLongPause(positionMs, now - pausedAt)
                            if (target < positionMs) exoPlayer.seekTo(target)
                        }
                    } else if (resume.pausedAtMs == null) {
                        resume.pausedAtMs = now
                    }
                }
                if (BuildConfig.DEBUG) Log.d("BoostyTvPlayback", "playWhenReady=$playWhenReady reason=$reason")
            }

            override fun onRenderedFirstFrame() {
                if (BuildConfig.DEBUG) Log.d("BoostyTvPlayback", "first frame at ${exoPlayer.contentPosition} ms")
                videoOutput.renderedFrame = true
                retriedVideoOutput = false
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (tv && resume.pausedAtMs != null && reason == Player.DISCONTINUITY_REASON_SEEK) {
                    resume.pausedAtMs = SystemClock.elapsedRealtime()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (BuildConfig.DEBUG) Log.d("BoostyTvPlayback", "isPlaying=$isPlaying")
            }

            override fun onEvents(player: Player, events: Player.Events) {
                isPlayingVideo = player.isPlaying && player.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)
                val playbackState = player.playbackState
                if (events.contains(Player.EVENT_POSITION_DISCONTINUITY) ||
                    events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) ||
                    (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) &&
                        (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED))
                ) {
                    checkpoint()
                }
            }
        }
        exoPlayer.addListener(listener)
        exoPlayer.apply {
            val startPosition = if (isLive && resume.positionMs <= 0L) C.TIME_UNSET else resume.positionMs
            if (BuildConfig.DEBUG) Log.d("BoostyTvPlayback", "prepare retry=$retryToken positionMs=$startPosition play=${resume.playWhenReady}")
            replaceSource(vid, title, playerUrl, startPosition)
            playWhenReady = resume.playWhenReady
            prepare()
        }
        onDispose {
            checkpoint()
            exoPlayer.removeListener(listener)
            mediaSession.release()
            exoPlayer.release()
        }
    }

    var loadedUrl by remember(exoPlayer) { mutableStateOf(playerUrl) }
    LaunchedEffect(exoPlayer, playerUrl) {
        if (playerUrl == loadedUrl) return@LaunchedEffect
        loadedUrl = playerUrl
        videoOutput.renderedFrame = false
        videoOutput.playingWithoutFrameSinceMs = null
        retriedVideoOutput = false
        // Set the quality and start position together so history never sees a transient zero.
        val startPosition = if (isLive) C.TIME_UNSET else exoPlayer.contentPosition
        exoPlayer.replaceSource(vid, title, playerUrl, startPosition)
        exoPlayer.prepare()
    }

    LaunchedEffect(exoPlayer, playbackSpeed) {
        exoPlayer.setPlaybackSpeed(playbackSpeed)
    }

    val playbackMode = remember(isLive, liveStartedAtSeconds) {
        if (isLive) PlaybackMode.Live(liveStartedAtSeconds) else PlaybackMode.Vod
    }
    VideoPlayerChrome(
        exoPlayer = exoPlayer,
        surfaceSource = if (tv) null else playerUrl.url,
        compatibleTvVideoOutput = compatibleTvVideoOutput,
        playWhenReady = playRequested,
        title = title,
        postTitle = postTitle,
        description = description,
        playingPosition = playingPosition,
        isEnded = isEnded,
        playbackMode = playbackMode,
        scaleMode = scaleMode,
        controlsEnabled = controlsEnabled,
        onStopClick = onStopClick,
        onSettingsClick = onSettingsClick,
    )
}

@OptIn(UnstableApi::class)
private fun ExoPlayer.replaceSource(mediaId: String, title: String, playerUrl: PlayerUrl, startPosition: Long) {
    val item = MediaItem.Builder()
        .setUri(playerUrl.url)
        .setMediaId(mediaId)
        .setMediaMetadata(MediaMetadata.Builder().setDisplayTitle(title).build())
        .build()
    val source = when (playerUrl.quality) {
        VideoQuality.HLS -> HlsMediaSource.Factory(DefaultHttpDataSource.Factory()).createMediaSource(item)
        VideoQuality.DASH -> DashMediaSource.Factory(DefaultHttpDataSource.Factory()).createMediaSource(item)
        else -> null
    }
    if (source == null) setMediaItem(item, startPosition) else setMediaSource(source, startPosition)
}

@SuppressLint("ComposableNaming")
@Composable
private fun ExoPlayer.observeLifeCycle(onBackground: () -> Unit, onForegroundAfterStop: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val saveOnBackground by rememberUpdatedState(onBackground)
    val restoreOnForeground by rememberUpdatedState(onForegroundAfterStop)

    DisposableEffect(this, lifecycleOwner) {
        var stopped = false
        val observer = object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                when (event) {
                    Lifecycle.Event.ON_PAUSE,
                    Lifecycle.Event.ON_STOP -> {
                        if (event == Lifecycle.Event.ON_STOP) stopped = true
                        if (BuildConfig.DEBUG) Log.d("BoostyTvPlayback", "lifecycle $event")
                        saveOnBackground()
                        pause()
                    }

                    Lifecycle.Event.ON_START -> if (stopped) {
                        stopped = false
                        restoreOnForeground()
                    }

                    else -> Unit
                }
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun rememberPlayer(
    vid: String,
    retryToken: Int,
    playerRestart: Int,
    onVideoStateChange: (VideoState) -> Unit,
    onContentPositionChange: (Long) -> Unit,
): ExoPlayer {
    val context = LocalContext.current
    return remember(vid, retryToken, playerRestart) {
        ExoPlayer.Builder(context)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
                addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        super.onEvents(player, events)
                        onContentPositionChange(player.contentPosition)
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        super.onPlaybackStateChanged(playbackState)
                        if (BuildConfig.DEBUG) Log.d("BoostyTvPlayback", "state=$playbackState retry=$retryToken")
                        when (playbackState) {
                            ExoPlayer.STATE_IDLE -> onVideoStateChange(VideoState.Idle)
                            ExoPlayer.STATE_BUFFERING -> onVideoStateChange(VideoState.Buffering)
                            ExoPlayer.STATE_READY -> onVideoStateChange(VideoState.Ready)
                            ExoPlayer.STATE_ENDED -> onVideoStateChange(VideoState.Ended)
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        Napier.w("Media3 error code=${error.errorCode}", tag = LOG_TAG)
                        if (BuildConfig.DEBUG) Log.d("BoostyTvPlayback", "error=${error.errorCode} retry=$retryToken")
                        onVideoStateChange(VideoState.Error(error.toPlaybackProblem()))
                    }
                })
            }
    }
}

private fun PlaybackException.toPlaybackProblem(): PlaybackProblem = when (errorCode) {
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> PlaybackProblem.Network
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> PlaybackProblem.Source
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> PlaybackProblem.Decoder
    else -> PlaybackProblem.Unknown
}

internal fun Player.playbackSample(): PlaybackSample? {
    if (currentTimeline.isEmpty) return null
    return PlaybackSample(contentPosition, contentDuration, playbackState == Player.STATE_ENDED)
}

private const val LOG_TAG = "VideoPlayer"

internal fun ExoPlayer.startPlayer() {
    if (playbackState == Player.STATE_ENDED) seekToDefaultPosition()
    playWhenReady = true
    play()
}

internal fun ExoPlayer.pausePlayer() {
    playWhenReady = false
    pause()
}
