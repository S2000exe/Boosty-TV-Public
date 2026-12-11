package ru.slartus.boostbuddy.ui.widgets

import androidx.compose.runtime.Composable
import ru.slartus.boostbuddy.components.video.VideoState
import ru.slartus.boostbuddy.data.history.PlaybackSample
import ru.slartus.boostbuddy.data.repositories.models.PlayerUrl
import ru.slartus.boostbuddy.data.repositories.models.VideoScaleMode

@Composable
expect fun VideoPlayer(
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
)
