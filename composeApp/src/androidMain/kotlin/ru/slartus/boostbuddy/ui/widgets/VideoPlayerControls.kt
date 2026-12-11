package ru.slartus.boostbuddy.ui.widgets

import android.graphics.Color as PlatformColor
import android.util.Log
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastForEach
import ru.slartus.boostbuddy.BuildConfig
import ru.slartus.boostbuddy.R
import ru.slartus.boostbuddy.data.repositories.models.VideoScaleMode
import ru.slartus.boostbuddy.ui.common.BackHandlerEffect
import ru.slartus.boostbuddy.ui.common.LocalPlatformConfiguration
import ru.slartus.boostbuddy.utils.Platform
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.slartus.boostbuddy.ui.common.noRippleClickable
import ru.slartus.boostbuddy.ui.theme.LightColorScheme
import ru.slartus.boostbuddy.ui.tv.TvAction
import ru.slartus.boostbuddy.ui.tv.TvDesign
import ru.slartus.boostbuddy.ui.tv.TvSurface
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

private val HIDE_CONTROLLER_DELAY = 5.seconds
private val SEEK_INCREMENT = 5.seconds
private val DOUBLE_TAP_SEEK = 10.seconds
private val SEEK_FEEDBACK_TIMEOUT = 1.seconds
private const val SKIP_STEP_MS = 15_000L
private const val LIVE_ELAPSED_TICK_MS = 1_000L

internal sealed interface PlaybackMode {
    data object Vod : PlaybackMode
    data class Live(val startedAtSeconds: Long?) : PlaybackMode
}

private val PlaybackMode.isLive: Boolean
    get() = this is PlaybackMode.Live

// Pinch-in трактуем как «жест выхода» — любое уменьшение zoom относительно
// начала pinch-сессии возвращает видео в дефолт (1f без смещения). Это даёт
// предсказуемый способ выйти из любого «застрявшего» масштабированного/
// смещённого состояния, особенно на эмуляторе, где Ctrl+drag даёт дёрганные
// pointer-события и pinch-in редко доводит zoom до 1f сам по себе.
// Если хочется тонкая подстройка zoom — это pinch-out от 1f, не in.
private const val ZOOM_SNAP_THRESHOLD = 1.05f
private const val PINCH_DECREASE_NOISE = 0.05f
private const val ZOOM_MAX = 5f
private const val ZOOM_BADGE_AUTOHIDE_MS = 1500L

private fun Float.isZoomed(): Boolean = this > 1f

@OptIn(UnstableApi::class)
private fun VideoScaleMode.toResizeMode(): Int = when (this) {
    VideoScaleMode.Fit -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    VideoScaleMode.Fill -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    VideoScaleMode.Stretch -> AspectRatioFrameLayout.RESIZE_MODE_FILL
}

private enum class SeekDirection { FORWARD, BACKWARD }

private data class SeekFeedback(val direction: SeekDirection, val seconds: Int)

private class JobHolder {
    var job: Job? = null
}

@OptIn(UnstableApi::class)
@Composable
internal fun VideoPlayerChrome(
    exoPlayer: ExoPlayer,
    surfaceSource: String?,
    compatibleTvVideoOutput: Boolean,
    playWhenReady: State<Boolean>,
    title: String,
    postTitle: String,
    description: String,
    playingPosition: Long,
    isEnded: Boolean,
    playbackMode: PlaybackMode,
    scaleMode: VideoScaleMode,
    controlsEnabled: Boolean,
    onStopClick: () -> Unit,
    onSettingsClick: (() -> Unit)? = null,
) {
    val isLive = playbackMode.isLive
    val coroutineScope = rememberCoroutineScope()
    val controllerState = rememberVideoControllerState()
    val focusRequester = remember { FocusRequester() }
    val isAtv = LocalPlatformConfiguration.current.platform == Platform.AndroidTV
    val mobileOrientation = if (isAtv) null else LocalConfiguration.current.orientation
    val controlsFocus = remember { FocusRequester() }
    val timelineFocus = remember { FocusRequester() }
    var timelineFocused by remember { mutableStateOf(false) }
    var duration by remember(exoPlayer) { mutableLongStateOf(exoPlayer.contentDuration) }
    var seekable by remember(exoPlayer) { mutableStateOf(exoPlayer.isCurrentMediaItemSeekable) }
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                duration = player.contentDuration
                seekable = player.isCurrentMediaItemSeekable
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }
    val seekIncrementMs = if (isAtv) SKIP_STEP_MS else SEEK_INCREMENT.inWholeMilliseconds
    var playerSize by remember { mutableStateOf(IntSize.Zero) }

    val seekState = remember { SeekState() }

    var zoom by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    val resetZoom = remember {
        {
            zoom = 1f
            offsetX = 0f
            offsetY = 0f
        }
    }

    var zoomBadgeVisible by remember { mutableStateOf(false) }
    var isInitialZoom by remember { mutableStateOf(true) }
    LaunchedEffect(zoom) {
        // Первая композиция стартует с zoom=1f — без визуального шума пропускаем.
        if (isInitialZoom) {
            isInitialZoom = false
            return@LaunchedEffect
        }
        // После снапа к 1f бейдж не должен мигать «x1.0» — сразу прячем.
        if (!zoom.isZoomed()) {
            zoomBadgeVisible = false
            return@LaunchedEffect
        }
        zoomBadgeVisible = true
        delay(ZOOM_BADGE_AUTOHIDE_MS)
        zoomBadgeVisible = false
    }

    var seekFeedback by remember { mutableStateOf<SeekFeedback?>(null) }
    val seekFeedbackJobHolder = remember { JobHolder() }

    val applySeekTick by rememberUpdatedState<(Offset) -> Unit> { offset ->
        if (isLive) return@rememberUpdatedState
        val width = playerSize.width
        if (width <= 0) return@rememberUpdatedState
        val direction = if (offset.x > width / 2f) {
            SeekDirection.FORWARD
        } else {
            SeekDirection.BACKWARD
        }
        val previous = seekFeedback
        // Пока активна серия в одну сторону — игнорируем тапы в противоположную половину,
        // чтобы случайный/промазанный тап не разворачивал перемотку назад.
        if (previous != null && previous.direction != direction) {
            return@rememberUpdatedState
        }
        val seekMs = DOUBLE_TAP_SEEK.toLong(DurationUnit.MILLISECONDS)
        val newSeconds = if (previous?.direction == direction) {
            previous.seconds + DOUBLE_TAP_SEEK.inWholeSeconds.toInt()
        } else {
            DOUBLE_TAP_SEEK.inWholeSeconds.toInt()
        }
        seekFeedback = SeekFeedback(direction, newSeconds)
        val target = when (direction) {
            SeekDirection.FORWARD -> exoPlayer.currentPosition + seekMs
            SeekDirection.BACKWARD -> exoPlayer.currentPosition - seekMs
        }
        exoPlayer.seekTo(target.coerceAtLeast(0L))
        controllerState.hide()

        seekFeedbackJobHolder.job?.cancel()
        seekFeedbackJobHolder.job = coroutineScope.launch {
            delay(SEEK_FEEDBACK_TIMEOUT)
            seekFeedback = null
        }
    }

    val controlsVisible = controlsEnabled && controllerState.isVisible
    BackHandlerEffect(enabled = isAtv && controlsVisible) {
        controllerState.hide()
    }

    LaunchedEffect(isEnded) {
        if (isEnded) {
            controllerState.show()
        }
    }
    val togglePlayback = {
        val playing = exoPlayer.playWhenReady && exoPlayer.playbackState != Player.STATE_ENDED
        if (BuildConfig.DEBUG) Log.d("BoostyTvPlayback", "toggle requested=${exoPlayer.playWhenReady} state=${exoPlayer.playbackState}")
        if (playing) {
            exoPlayer.pausePlayer()
            controllerState.show()
        } else {
            exoPlayer.startPlayer()
            if (controllerState.isVisible || !isAtv) controllerState.showWithAutoHide()
        }
    }
    fun seek(positionMs: Long) {
        val target = if (duration > 0) positionMs.coerceIn(0, duration) else positionMs.coerceAtLeast(0)
        exoPlayer.setSeekParameters(SeekParameters.EXACT)
        exoPlayer.seekTo(target)
    }

    val playerKeys = Modifier.onPlayerKeyEvent(
        onUpClick = controllerState::showWithAutoHide,
        onDownClick = onSettingsClick,
        onPauseClick = {
            exoPlayer.pausePlayer()
            controllerState.show()
        },
        onPlayClick = {
            exoPlayer.startPlayer()
            if (controllerState.isVisible || !isAtv) controllerState.showWithAutoHide()
        },
        onPlayPauseClick = togglePlayback,
        onLeftClick = { longPress ->
            if (!isLive) {
                val delta = (seekIncrementMs * seekState.calcSeekMultiplier(longPress)).toLong()
                seek(exoPlayer.currentPosition - delta)
                if (!isAtv) controllerState.showWithAutoHide()
            }
        },
        onRightClick = { longPress ->
            if (!isLive) {
                val delta = (seekIncrementMs * seekState.calcSeekMultiplier(longPress)).toLong()
                seek(exoPlayer.currentPosition + delta)
                if (!isAtv) controllerState.showWithAutoHide()
            }
        },
        onStopClick = onStopClick,
        onSettingsClick = onSettingsClick,
    )
    Box {
        // Rebind the phone surface after a source change or rotation so a paused frame is visible.
        key(exoPlayer, surfaceSource, compatibleTvVideoOutput, mobileOrientation) {
            AndroidView(
                modifier = if (isAtv) Modifier.fillMaxSize() else {
                    Modifier.focusRequester(focusRequester).then(if (controlsEnabled) playerKeys else Modifier)
                        .focusable()
                        .onSizeChanged { playerSize = it }
                        .pointerInput(controlsEnabled) {
                            if (!controlsEnabled) return@pointerInput
                            // detectTransformGestures триггерится на одиночных
                            // касаниях и фантомных pointer-событиях (например при
                            // закрытии ModalBottomSheet, на эмуляторе, при auto-hide
                            // контроллера). Поэтому считаем пальцы вручную и входим
                            // в zoom/pan обработку ТОЛЬКО когда реально был pinch
                            // (≥2 пальцев) ИЛИ видео уже зумлено. Single-finger tap
                            // на не-зумленном видео должен полностью игнорироваться
                            // этим блоком — его обработает detectTapGestures ниже.
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                var pinchStartZoom: Float? = null
                                var sawMultiTouch = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.none { it.pressed }) break
                                    val pressedCount = event.changes.count { it.pressed }
                                    if (pressedCount >= 2) sawMultiTouch = true
                                    // Pinch уже начался (≥2 пальцев) и один поднялся —
                                    // завершаем жест целиком, иначе оставшийся палец
                                    // интерпретируется как single-finger pan.
                                    if (pinchStartZoom != null && pressedCount < 2) break
                                    if (pressedCount >= 2 && pinchStartZoom == null) {
                                        pinchStartZoom = zoom
                                    }
                                    if (pressedCount < 2 && !zoom.isZoomed()) continue
                                    if (!event.changes.fastAny { it.positionChanged() }) continue
                                    val zoomChange =
                                        if (pressedCount >= 2) event.calculateZoom() else 1f
                                    val panChange = event.calculatePan()
                                    val newZoom = (zoom * zoomChange).coerceIn(1f, ZOOM_MAX)
                                    if (newZoom.isZoomed()) {
                                        val maxOffsetX =
                                            (playerSize.width * (newZoom - 1f)) / 2f
                                        val maxOffsetY =
                                            (playerSize.height * (newZoom - 1f)) / 2f
                                        offsetX = (offsetX + panChange.x)
                                            .coerceIn(-maxOffsetX, maxOffsetX)
                                        offsetY = (offsetY + panChange.y)
                                            .coerceIn(-maxOffsetY, maxOffsetY)
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                    zoom = newZoom
                                    event.changes.fastForEach { it.consume() }
                                }
                                // Snap-reset только после реального pinch-жеста.
                                // Иначе любой тап «дёргал» zoom/offset на округлении.
                                if (sawMultiTouch) {
                                    val startZoom = pinchStartZoom
                                    val zoomDecreased = startZoom != null &&
                                            zoom < startZoom - PINCH_DECREASE_NOISE
                                    if (zoom < ZOOM_SNAP_THRESHOLD || zoomDecreased) {
                                        resetZoom()
                                    }
                                }
                            }
                        }
                        .pointerInput(controlsEnabled) {
                            if (!controlsEnabled) return@pointerInput
                            detectTapGestures(
                                onTap = { offset ->
                                    if (seekFeedback != null) {
                                        applySeekTick(offset)
                                    } else if (controllerState.isVisible) {
                                        controllerState.hide()
                                    } else {
                                        controllerState.showWithAutoHide()
                                    }
                                },
                                onDoubleTap = { offset ->
                                    // Любое нестандартное состояние (зум или
                                    // случайно накопленный pan по уже зумнутому,
                                    // потом сброшенному видео) — двойной тап
                                    // сбрасывает. Дефолт — seek по половине.
                                    if (zoom.isZoomed() || offsetX != 0f || offsetY != 0f) {
                                        resetZoom()
                                    } else {
                                        applySeekTick(offset)
                                    }
                                },
                            )
                        }
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offsetX
                            translationY = offsetY
                        }
                },
                factory = { context ->
                    val playerView = if (compatibleTvVideoOutput) {
                        LayoutInflater.from(context).inflate(R.layout.boosty_compatible_player_view, null) as PlayerView
                    } else {
                        PlayerView(context)
                    }
                    playerView.apply {
                        id = R.id.boosty_player_view
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(PlatformColor.BLACK)
                        controllerAutoShow = false
                        useController = false
                        hideController()
                        if (isAtv) {
                            isFocusable = false
                            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        }
                        setShowNextButton(false)
                        setShowPreviousButton(false)
                        setShowFastForwardButton(false)
                        setShowRewindButton(false)
                        player = exoPlayer
                    }
                },
                onRelease = { it.player = null },
                update = { playerView ->
                    if (playerView.player !== exoPlayer) {
                        playerView.useController = false
                        playerView.hideController()
                        playerView.player = exoPlayer
                    }
                    playerView.resizeMode = scaleMode.toResizeMode()
                },
            )
        }

        if (isAtv && controlsEnabled && !controlsVisible) {
            Box(
                Modifier.matchParentSize().focusRequester(focusRequester)
                    .then(playerKeys).focusable(),
            )
        }

        AnimatedVisibility(
            visible = seekFeedback != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            seekFeedback?.let { feedback ->
                SeekFeedbackOverlay(feedback)
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = if (isAtv) EnterTransition.None else fadeIn(),
            exit = if (isAtv) ExitTransition.None else fadeOut(),
        ) {
            Box(Modifier.fillMaxSize().then(if (isAtv) Modifier.background(Brush.verticalGradient(
                0f to Color.Black.copy(alpha = .76f),
                .40f to Color.Transparent,
                1f to Color.Black.copy(alpha = .92f),
            )) else Modifier)) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(horizontal = if (isAtv) 48.dp else 16.dp, vertical = if (isAtv) 27.dp else 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isLive) {
                        LiveBadge(isControllerVisible = true)
                    }
                    if (postTitle.isNotEmpty() && !isAtv) {
                        Text(
                            modifier = Modifier.weight(1f),
                            text = postTitle,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    if (zoom.isZoomed()) {
                        ZoomChip(
                            zoom = zoom,
                            onClick = {
                                controllerState.showWithAutoHide()
                                resetZoom()
                            },
                        )
                    }
                    if (!isAtv && onSettingsClick != null) {
                        PlayerQualityButton(
                            onClick = {
                                controllerState.showWithAutoHide()
                                onSettingsClick()
                            },
                        )
                    }
                }

                if (!isAtv) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!isLive) {
                            MobileSeekButton(
                                icon = Icons.Filled.FastRewind,
                                description = "Назад на 15 секунд",
                                enabled = seekable,
                                onClick = {
                                    seek(exoPlayer.currentPosition - SKIP_STEP_MS)
                                    controllerState.showWithAutoHide()
                                },
                            )
                        }
                        PlayerPlayStateIcon(
                            modifier = Modifier.noRippleClickable(onClick = togglePlayback),
                            playing = playWhenReady.value && !isEnded,
                        )
                        if (!isLive) {
                            MobileSeekButton(
                                icon = Icons.Filled.FastForward,
                                description = "Вперёд на 15 секунд",
                                enabled = seekable,
                                onClick = {
                                    seek(exoPlayer.currentPosition + SKIP_STEP_MS)
                                    controllerState.showWithAutoHide()
                                },
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(horizontal = if (isAtv) 48.dp else 16.dp, vertical = if (isAtv) 28.dp else 16.dp)
                        .onPreviewKeyEvent { event ->
                            if (!isAtv) return@onPreviewKeyEvent false
                            val key = event.nativeKeyEvent
                            if (key.keyCode == KeyEvent.KEYCODE_DPAD_UP && !isLive && duration > 0) {
                                if (key.action == KeyEvent.ACTION_DOWN && !timelineFocused) timelineFocus.requestFocus()
                                true
                            } else {
                                if (controllerState.isAutoHideActive) controllerState.scheduleAutoHide()
                                false
                            }
                        },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlayerControllerView(
                        modifier = Modifier.fillMaxWidth(),
                        title = title.takeIf { it != postTitle }.orEmpty(),
                        description = description,
                        playingPosition = playingPosition,
                        playingDuration = duration,
                        playbackMode = playbackMode,
                        isTv = isAtv,
                        playbackControls = controlsFocus,
                        timeline = timelineFocus,
                        onTimelineFocus = { focused ->
                            val leftTimeline = timelineFocused && !focused
                            timelineFocused = focused
                            if (focused) controllerState.show()
                            else if (leftTimeline && controllerState.isVisible && playWhenReady.value) {
                                controllerState.showWithAutoHide()
                            }
                        },
                        onSeek = ::seek,
                    )
                    if (isAtv) {
                        val canSeek = !isLive && duration > 0L && seekable
                        val playing = playWhenReady.value && !isEnded
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (canSeek) {
                                TvPlayerAction(Icons.Filled.FastRewind, "Назад на 15 секунд",
                                    { seek(exoPlayer.currentPosition - SKIP_STEP_MS) }, step = true)
                            }
                            TvPlayerAction(
                                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                if (playing) "Пауза" else "Воспроизвести",
                                togglePlayback,
                                Modifier.focusRequester(controlsFocus).onPreviewKeyEvent { event ->
                                    val key = event.nativeKeyEvent
                                    when (key.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) togglePlayback()
                                            true
                                        }

                                        else -> false
                                    }
                                },
                                selected = true,
                            )
                            if (canSeek) {
                                TvPlayerAction(Icons.Filled.FastForward, "Вперёд на 15 секунд",
                                    { seek(exoPlayer.currentPosition + SKIP_STEP_MS) }, step = true)
                            }
                            onSettingsClick?.let { TvAction("Настройки", it) }
                            if (canSeek) {
                                TvAction("Смотреть с начала", {
                                    seek(0L)
                                    exoPlayer.play()
                                    controlsFocus.requestFocus()
                                    controllerState.showWithAutoHide()
                                })
                            }
                        }
                        LaunchedEffect(controlsVisible) {
                            if (controlsVisible) {
                                withFrameNanos { }
                                controlsFocus.requestFocus()
                            }
                        }
                    }
                }
            }
        }

        // Бейдж рисуется ПОСЛЕ controllerState, иначе fillMaxSize-overlay
        // контроллера перехватывает клики по нему.
        AnimatedVisibility(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 16.dp),
            visible = zoomBadgeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            ZoomBadge(zoom = zoom, onClick = resetZoom)
        }
    }

    LaunchedEffect(controlsEnabled, controlsVisible) {
        if (controlsEnabled && !controlsVisible) {
            timelineFocused = false
            focusRequester.requestFocus()
        }
    }
}

@Composable
private fun PlayerControllerView(
    title: String,
    description: String,
    playingPosition: Long,
    playingDuration: Long,
    playbackMode: PlaybackMode,
    isTv: Boolean,
    playbackControls: FocusRequester,
    timeline: FocusRequester,
    onTimelineFocus: (Boolean) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (title.isNotEmpty()) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (description.isNotBlank()) {
                Text(description, color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
        }
        when (playbackMode) {
            PlaybackMode.Vod -> if (playingDuration > 0L) {
                if (isTv) {
                    TvTimeline(playingPosition, playingDuration, playbackControls, timeline, onTimelineFocus, onSeek)
                } else {
                    VodProgress(playingPosition, playingDuration, onSeek)
                }
            }
            is PlaybackMode.Live -> LiveElapsed(startedAtSeconds = playbackMode.startedAtSeconds)
        }
    }
}

@Composable
private fun VodProgress(
    playingPosition: Long,
    playingDuration: Long,
    onSeek: (Long) -> Unit,
) {
    var previewMs by remember { mutableStateOf<Long?>(null) }
    var pendingMs by remember { mutableStateOf<Long?>(null) }
    val target = pendingMs
    LaunchedEffect(target, playingPosition) {
        if (target != null && kotlin.math.abs(playingPosition - target) <= 1_500L) pendingMs = null
    }
    LaunchedEffect(target) {
        if (target != null) {
            delay(2_000)
            pendingMs = null
        }
    }

    val position = (previewMs ?: pendingMs ?: playingPosition).coerceIn(0L, playingDuration)
    fun seekTo(newPosition: Long) {
        val clamped = newPosition.coerceIn(0L, playingDuration)
        pendingMs = clamped
        previewMs = null
        onSeek(clamped)
    }
    Slider(
        modifier = Modifier.fillMaxWidth(),
        value = position.toFloat(),
        valueRange = 0f..playingDuration.toFloat(),
        onValueChange = { previewMs = it.toLong() },
        onValueChangeFinished = { previewMs?.let { seekTo(it) } },
    )
    Row {
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = "${formatDuration(position)} / ${formatDuration(playingDuration)}",
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun TvTimeline(
    playingPosition: Long,
    duration: Long,
    playbackControls: FocusRequester,
    timeline: FocusRequester,
    onFocus: (Boolean) -> Unit,
    onSeek: (Long) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Long?>(null) }
    val position = (preview ?: playingPosition).coerceIn(0L, duration)
    val confirm: () -> Boolean = {
        val target = preview
        preview = null
        val focusMoved = playbackControls.requestFocus()
        target?.let(onSeek)
        focusMoved
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier.fillMaxWidth().height(48.dp)
                .focusRequester(timeline)
                .focusProperties { down = playbackControls }
                .onFocusChanged {
                    focused = it.isFocused
                    if (!focused) preview = null
                    onFocus(focused)
                }
                .semantics {
                    contentDescription = "Шкала перемотки"
                    progressBarRangeInfo = ProgressBarRangeInfo(position.toFloat(), 0f..duration.toFloat())
                    onClick(label = "Перейти к отметке", action = confirm)
                    setProgress { value ->
                        onSeek(value.toLong().coerceIn(0L, duration))
                        true
                    }
                }
                .onPreviewKeyEvent { event ->
                    val key = event.nativeKeyEvent
                    when (key.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (key.action == KeyEvent.ACTION_DOWN) {
                                val step = if (key.repeatCount >= 4) 30_000L else SKIP_STEP_MS
                                val base = preview ?: playingPosition
                                val delta = if (key.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -step else step
                                preview = (base + delta).coerceIn(0L, duration)
                            }
                            true
                        }

                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            if (key.action == KeyEvent.ACTION_UP) confirm()
                            true
                        }

                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (key.action == KeyEvent.ACTION_DOWN) playbackControls.requestFocus()
                            true
                        }

                        else -> false
                    }
                }
                .focusable()
                .background(TvDesign.surface, TvDesign.pill)
                .border(if (focused) 3.dp else 1.dp, if (focused) TvDesign.text else TvDesign.hairline, TvDesign.pill)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            LinearProgressIndicator(
                progress = { position.toFloat() / duration.toFloat() },
                modifier = Modifier.fillMaxWidth(),
                color = TvDesign.accent,
                trackColor = TvDesign.raised,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                if (focused) "← → Выбрать отметку · OK Перейти" else "↑ Перемотка",
                color = TvDesign.muted,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "${formatDuration(position)} / ${formatDuration(duration)}",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun LiveElapsed(startedAtSeconds: Long?) {
    val elapsedMs by rememberLiveElapsedMs(startedAtSeconds)
    Row {
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = formatDuration(elapsedMs),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium
        )
    }
}

@Composable
private fun rememberLiveElapsedMs(startedAtSeconds: Long?): State<Long> =
    produceState(initialValue = 0L, startedAtSeconds) {
        if (startedAtSeconds == null) {
            value = 0L
            return@produceState
        }
        while (isActive) {
            value = (System.currentTimeMillis() - startedAtSeconds * 1000L).coerceAtLeast(0L)
            delay(LIVE_ELAPSED_TICK_MS)
        }
    }

@Composable
private fun SeekFeedbackOverlay(
    feedback: SeekFeedback,
    modifier: Modifier = Modifier,
) {
    val isForward = feedback.direction == SeekDirection.FORWARD
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.5f)
                .align(if (isForward) Alignment.CenterEnd else Alignment.CenterStart)
                .background(
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(24.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = if (isForward) {
                        Icons.Filled.FastForward
                    } else {
                        Icons.Filled.FastRewind
                    },
                    contentDescription = null,
                    tint = LightColorScheme.background,
                    modifier = Modifier.size(48.dp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${feedback.seconds} сек",
                    color = LightColorScheme.background,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun TvPlayerAction(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    step: Boolean = false,
) {
    val color = if (selected) TvDesign.onAccent else TvDesign.text
    TvSurface(onClick, modifier.semantics { contentDescription = description }, selected, 1.025f, pill = true) {
        Row(
            Modifier.height(48.dp).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
            if (step) Text("15", color = color, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun MobileSeekButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(52.dp)
            .semantics { contentDescription = description }
            .background(Color.Black.copy(alpha = .55f), CircleShape),
        colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = .38f)),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text("15", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun PlayerPlayStateIcon(
    playing: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(68.dp)
            .background(
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f),
                shape = CircleShape
            )
            .padding(16.dp)
    ) {
        Icon(
            modifier = Modifier.fillMaxSize(),
            tint = LightColorScheme.background,
            imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (playing) "Пауза" else "Воспроизвести"
        )
    }
}

@Composable
private fun ZoomBadge(
    zoom: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(64.dp)
            .background(
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f),
                shape = CircleShape,
            )
            .noRippleClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = formatZoom(zoom),
            color = LightColorScheme.background,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun ZoomChip(
    zoom: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .background(
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f),
                shape = CircleShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = formatZoom(zoom),
            color = LightColorScheme.background,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun formatZoom(zoom: Float): String {
    val tenths = (zoom * 10f).roundToInt()
    val whole = tenths / 10
    val rem = tenths % 10
    return "x$whole.$rem"
}

@Composable
private fun PlayerQualityButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .size(48.dp)
            .background(
                color = MaterialTheme.colorScheme.scrim.copy(
                    alpha = if (isFocused) 0.85f else 0.5f
                ),
                shape = CircleShape,
            )
            .focusable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(10.dp),
    ) {
        Icon(
            modifier = Modifier.fillMaxSize(),
            tint = LightColorScheme.background,
            imageVector = Icons.Filled.Settings,
            contentDescription = "Качество видео",
        )
    }
}

private fun Modifier.onPlayerKeyEvent(
    onUpClick: () -> Unit,
    onDownClick: (() -> Unit)?,
    onPauseClick: () -> Unit,
    onPlayClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onLeftClick: (longPress: Boolean) -> Unit,
    onRightClick: (longPress: Boolean) -> Unit,
    onStopClick: () -> Unit,
    onSettingsClick: (() -> Unit)? = null,
): Modifier = onKeyEvent { keyEvent ->
    if (!isOwnKeyCode(keyEvent)) return@onKeyEvent false
    if (keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && onDownClick == null) {
        return@onKeyEvent false
    }

    val nativeEvent = keyEvent.nativeKeyEvent
    if (nativeEvent.action != KeyEvent.ACTION_DOWN) return@onKeyEvent true
    val longPress = nativeEvent.repeatCount > 0
    when (nativeEvent.keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> {
            onUpClick()
            true
        }

        KeyEvent.KEYCODE_DPAD_DOWN -> {
            onDownClick?.invoke()
            onDownClick != null
        }

        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD -> {
            onLeftClick(longPress)
            true
        }

        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_MEDIA_STEP_FORWARD -> {
            onRightClick(longPress)
            true
        }

        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
            if (!longPress) onPlayPauseClick()
            true
        }

        KeyEvent.KEYCODE_MEDIA_PLAY -> {
            onPlayClick()
            true
        }

        KeyEvent.KEYCODE_MEDIA_PAUSE -> {
            onPauseClick()
            true
        }

        KeyEvent.KEYCODE_MEDIA_STOP -> {
            onStopClick()
            true
        }

        KeyEvent.KEYCODE_SETTINGS,
        KeyEvent.KEYCODE_INFO,
        KeyEvent.KEYCODE_MENU -> {
            onSettingsClick?.invoke()
            onSettingsClick != null
        }

        else -> false
    }
}

private fun isOwnKeyCode(keyEvent: androidx.compose.ui.input.key.KeyEvent): Boolean =
    when (keyEvent.nativeKeyEvent.keyCode) {
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_STOP,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD,
        KeyEvent.KEYCODE_MEDIA_STEP_FORWARD,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_SETTINGS,
        KeyEvent.KEYCODE_INFO,
        KeyEvent.KEYCODE_MENU -> true

        else -> false
    }

@Stable
private class VideoControllerState(
    private val scope: CoroutineScope
) {
    var isVisible by mutableStateOf(false)
        private set

    private var hideJob: Job? = null

    val isAutoHideActive: Boolean
        get() = hideJob?.isActive == true

    fun show() {
        hideJob?.cancel()
        isVisible = true
    }

    fun hide() {
        hideJob?.cancel()
        isVisible = false
    }

    fun showWithAutoHide() {
        show()
        scheduleAutoHide()
    }

    fun scheduleAutoHide() {
        hideJob?.cancel()
        hideJob = scope.launch {
            runCatching {
                delay(HIDE_CONTROLLER_DELAY)
                isVisible = false
            }
        }
    }
}

@Composable
private fun rememberVideoControllerState(): VideoControllerState {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        VideoControllerState(scope)
    }
}
