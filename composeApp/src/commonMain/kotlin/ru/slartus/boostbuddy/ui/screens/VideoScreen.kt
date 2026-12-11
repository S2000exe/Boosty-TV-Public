package ru.slartus.boostbuddy.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.abs
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import ru.slartus.boostbuddy.components.blog.text
import ru.slartus.boostbuddy.components.video.PlaybackProblem
import ru.slartus.boostbuddy.components.video.VideoComponent
import ru.slartus.boostbuddy.components.video.downloadableOptions
import ru.slartus.boostbuddy.components.video.timeCodeMs
import ru.slartus.boostbuddy.components.video.usableOptions
import ru.slartus.boostbuddy.data.repositories.models.PlayerUrl
import ru.slartus.boostbuddy.data.repositories.models.VideoQuality
import ru.slartus.boostbuddy.data.repositories.models.VideoScaleMode
import ru.slartus.boostbuddy.ui.common.HideSystemBarsEffect
import ru.slartus.boostbuddy.ui.common.BackHandlerEffect
import ru.slartus.boostbuddy.ui.common.isTvPlatform
import ru.slartus.boostbuddy.ui.common.rememberTvInitialFocus
import ru.slartus.boostbuddy.ui.common.tvFocusHighlight
import ru.slartus.boostbuddy.ui.tv.TvAction
import ru.slartus.boostbuddy.ui.tv.TvBrandMark
import ru.slartus.boostbuddy.ui.tv.TvDesign
import ru.slartus.boostbuddy.ui.tv.TvPanel
import ru.slartus.boostbuddy.ui.tv.TvLiveChat
import ru.slartus.boostbuddy.ui.common.LocalPlatformConfiguration
import ru.slartus.boostbuddy.ui.widgets.VideoPlayer
import ru.slartus.boostbuddy.utils.Platform
import kotlin.math.roundToInt

private val PLAYBACK_SPEED_PRESETS: List<Float> = listOf(
    0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f
)
private const val PLAYBACK_SPEED_MIN = 0.5f
private const val PLAYBACK_SPEED_MAX = 3f
private const val PLAYBACK_SPEED_STEP = 0.05f
private const val PLAYBACK_SPEED_EPSILON = 0.005f

private fun Float.matchesSpeed(other: Float): Boolean = abs(this - other) < PLAYBACK_SPEED_EPSILON

@Composable
internal fun VideoScreen(component: VideoComponent) {
    val state by component.viewStates.subscribeAsState()
    val tv = isTvPlatform()
    val statusVisible = state.recovering || state.playbackProblem != null
    val controlsBlocked = statusVisible || state.streamEnded
    var showChat by remember { mutableStateOf(false) }
    val chatOpen = showChat && tv && state.isLive && !controlsBlocked

    if (tv || !controlsBlocked) HideSystemBarsEffect()

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        state.postData?.let { postData ->
            val qualityOptions = remember(postData) { postData.playerUrls.usableOptions() }
            val downloadOptions = remember(postData) { postData.playerUrls.downloadableOptions() }
            VideoPlayer(
                vid = postData.vid,
                playerUrl = state.playerUrl,
                title = if (tv) state.displayTitle ?: postData.title else postData.title,
                postTitle = if (tv) "" else state.postTitle.orEmpty(),
                description = if (tv) state.postDescription.orEmpty() else "",
                position = state.initialPositionMs ?: postData.timeCodeMs,
                playbackSpeed = state.playbackSpeed,
                scaleMode = state.scaleMode,
                compatibleTvVideoOutput = tv && state.compatibleTvVideoOutput,
                isLive = state.isLive,
                liveStartedAtSeconds = state.liveStartedAtSeconds,
                retryToken = state.retryToken,
                controlsEnabled = !controlsBlocked && !chatOpen,
                onVideoStateChange = component::onVideoStateChanged,
                onContentPositionChange = component::onContentPositionChange,
                onPlaybackSample = component::onPlaybackSample,
                onStopClick = component::onStopClicked,
                onSettingsClick = component::onSettingsClicked,
            )

            if (state.settingsSheetVisible && !controlsBlocked) {
                PlayerSettingsSheet(
                    qualities = qualityOptions,
                    downloadOptions = if (state.isLive) emptyList() else downloadOptions,
                    currentQuality = state.playerUrl.quality,
                    currentSpeed = state.playbackSpeed,
                    speedAvailable = !state.isLive,
                    currentScaleMode = state.scaleMode,
                    onQualitySelected = { component.onQualityItemClicked(it) },
                    onSpeedSelected = { component.onPlaybackSpeedSelected(it) },
                    onScaleModeSelected = { component.onScaleModeSelected(it) },
                    onDownloadSelected = { component.onDownloadQualitySelected(it) },
                    onRestartPlayer = if (tv) component::onRestartPlayerClicked else null,
                    videoOutputLabel = if (state.compatibleTvVideoOutput) "Совместимый" else "Системный",
                    onToggleVideoOutput = if (tv) component::onToggleVideoOutput else null,
                    onOpenChat = if (tv && state.isLive) {
                        {
                            component.onSettingsSheetDismissed()
                            showChat = true
                        }
                    } else null,
                    onDismiss = { component.onSettingsSheetDismissed() },
                )
            }
        }

        val opening = state.postData == null && state.loading
        BackHandlerEffect(
            enabled = state.streamEnded || (opening && !controlsBlocked),
            block = component::onStopClicked,
        )

        if (state.loading && !controlsBlocked) {
            if (tv) {
                Column(
                    modifier = Modifier.align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.85f), TvDesign.pill)
                        .padding(horizontal = 32.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (opening) TvBrandMark(Modifier.size(56.dp))
                    CircularProgressIndicator(Modifier.size(32.dp), color = TvDesign.accent)
                    Text("Загружаем видео…", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    if (opening) {
                        val focus = rememberTvInitialFocus()
                        TvAction("Назад", component::onStopClicked, Modifier.focusRequester(focus))
                    }
                }
            } else {
                CircularProgressIndicator(Modifier.align(Alignment.Center).size(58.dp))
            }
        }

        if (state.streamEnded) {
            StreamEndedOverlay(
                modifier = Modifier.fillMaxSize(),
                onCloseClick = component::onStopClicked,
            )
        }

        if (statusVisible) {
            PlaybackStatusOverlay(
                modifier = Modifier.fillMaxSize(),
                problem = state.playbackProblem,
                onRetryClick = if (state.playbackProblem?.canRetry == true) component::onRetryClicked else null,
                onCloseClick = component::onStopClicked,
            )
        }

        if (chatOpen) {
            BackHandlerEffect(enabled = true) { showChat = false }
            TvLiveChat(
                load = component::loadLiveChat,
                onClose = { showChat = false },
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(.38f),
            )
        }
    }
}

@Composable
private fun StreamEndedOverlay(
    onCloseClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.85f))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {},
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Стрим завершён",
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            if (isTvPlatform()) {
                val focus = rememberTvInitialFocus()
                TvAction("Закрыть", onCloseClick, Modifier.focusRequester(focus))
            } else Button(onClick = onCloseClick) {
                Text(text = "Закрыть")
            }
        }
    }
}

@Composable
private fun PlaybackStatusOverlay(
    problem: PlaybackProblem?,
    onRetryClick: (() -> Unit)?,
    onCloseClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val title = when (problem) {
        null -> "Восстанавливаем воспроизведение"
        PlaybackProblem.Network -> "Проблема с подключением"
        PlaybackProblem.Source -> "Источник видео недоступен"
        PlaybackProblem.Access -> "Нет доступа к публикации"
        PlaybackProblem.SignIn -> "Нужно снова войти в Boosty"
        PlaybackProblem.Decoder -> "Не удалось декодировать видео"
        PlaybackProblem.Unknown -> "Не удалось воспроизвести видео"
    }
    val message = when (problem) {
        PlaybackProblem.Network -> "Проверьте интернет и нажмите «Повторить»."
        PlaybackProblem.SignIn -> "Вернитесь назад и проверьте вход в аккаунт."
        PlaybackProblem.Access -> "Проверьте, доступна ли публикация вашему аккаунту."
        else -> null
    }
    val tv = isTvPlatform()
    val content: @Composable () -> Unit = {
        Box(
            modifier = modifier
                .background(Color.Black.copy(alpha = 0.85f))
                .then(
                    if (tv) Modifier else Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = {},
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = if (tv) 48.dp else 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (problem == null) CircularProgressIndicator(Modifier.size(32.dp), color = TvDesign.accent)
                Text(
                    text = title,
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                message?.let {
                    Text(it, color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (tv) {
                        key(onRetryClick != null) {
                            val focus = rememberTvInitialFocus()
                            if (onRetryClick != null) {
                                TvAction("Повторить", onRetryClick, Modifier.focusRequester(focus), selected = true)
                                TvAction("Закрыть", onCloseClick)
                            } else {
                                TvAction("Закрыть", onCloseClick, Modifier.focusRequester(focus))
                            }
                        }
                    } else {
                        onRetryClick?.let { Button(onClick = it) { Text("Повторить") } }
                        Button(onClick = onCloseClick) { Text("Закрыть") }
                    }
                }
            }
        }
    }
    Dialog(
        onDismissRequest = onCloseClick,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) { content() }
}

private enum class SettingsSection { Root, Quality, Speed, Scale, Download }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSettingsSheet(
    qualities: List<PlayerUrl>,
    downloadOptions: List<PlayerUrl>,
    currentQuality: VideoQuality,
    currentSpeed: Float,
    speedAvailable: Boolean,
    currentScaleMode: VideoScaleMode,
    onQualitySelected: (PlayerUrl) -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onScaleModeSelected: (VideoScaleMode) -> Unit,
    onDownloadSelected: (PlayerUrl) -> Unit,
    onRestartPlayer: (() -> Unit)?,
    videoOutputLabel: String,
    onToggleVideoOutput: (() -> Unit)?,
    onOpenChat: (() -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var section by remember { mutableStateOf(SettingsSection.Root) }
    val tv = isTvPlatform()
    val settingsContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (tv) Modifier else Modifier.verticalScroll(rememberScrollState()))
        ) {
            if (!tv) SettingsSheetHeader(section = section, onBack = { section = SettingsSection.Root })
            when (section) {
                SettingsSection.Root -> SettingsRootPanel(
                    qualityLabel = currentQuality.text,
                    speedLabel = formatSpeed(currentSpeed),
                    scaleLabel = currentScaleMode.shortLabel,
                    downloadAvailable = downloadOptions.isNotEmpty(),
                    speedAvailable = speedAvailable,
                    onQualityClick = { section = SettingsSection.Quality },
                    onSpeedClick = { section = SettingsSection.Speed },
                    onScaleClick = { section = SettingsSection.Scale },
                    onDownloadClick = { section = SettingsSection.Download },
                    onRestartPlayer = onRestartPlayer,
                    videoOutputLabel = videoOutputLabel,
                    onToggleVideoOutput = onToggleVideoOutput,
                    onOpenChat = onOpenChat,
                )

                SettingsSection.Quality -> QualityPanel(
                    qualities = qualities,
                    currentQuality = currentQuality,
                    onSelected = onQualitySelected,
                )

                SettingsSection.Speed -> SpeedPanel(
                    currentSpeed = currentSpeed,
                    onSelected = onSpeedSelected,
                )

                SettingsSection.Scale -> ScaleModePanel(
                    currentScaleMode = currentScaleMode,
                    onSelected = onScaleModeSelected,
                )

                SettingsSection.Download -> DownloadPanel(
                    qualities = downloadOptions,
                    onSelected = onDownloadSelected,
                )
            }
        }
    }
    if (tv) {
        val root = section == SettingsSection.Root
        val title = when (section) {
            SettingsSection.Root -> "Настройки плеера"
            SettingsSection.Quality -> "Качество"
            SettingsSection.Speed -> "Скорость воспроизведения"
            SettingsSection.Scale -> "Масштаб"
            SettingsSection.Download -> "Скачать видео"
        }
        TvPanel(title, onDismiss = { if (root) onDismiss() else section = SettingsSection.Root },
            closeLabel = if (root) "Закрыть" else "Назад") {
            settingsContent()
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            modifier = modifier.navigationBarsPadding(),
            onDismissRequest = onDismiss,
            sheetState = sheetState,
        ) { settingsContent() }
    }
}

@Composable
private fun SettingsSheetHeader(
    section: SettingsSection,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (section != SettingsSection.Root) {
            IconButton(
                modifier = Modifier.align(Alignment.CenterStart),
                onClick = onBack,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Назад",
                )
            }
        }
        Text(
            text = when (section) {
                SettingsSection.Root -> "Настройки воспроизведения"
                SettingsSection.Quality -> "Качество"
                SettingsSection.Speed -> "Скорость воспроизведения"
                SettingsSection.Scale -> "Масштаб"
                SettingsSection.Download -> "Скачать видео"
            },
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun SettingsRootPanel(
    qualityLabel: String,
    speedLabel: String,
    scaleLabel: String,
    downloadAvailable: Boolean,
    speedAvailable: Boolean,
    onQualityClick: () -> Unit,
    onSpeedClick: () -> Unit,
    onScaleClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onRestartPlayer: (() -> Unit)?,
    videoOutputLabel: String,
    onToggleVideoOutput: (() -> Unit)?,
    onOpenChat: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        onOpenChat?.let {
            SettingsRootRow(title = "Чат эфира", value = "", onClick = it)
        }
        SettingsRootRow(
            title = "Качество",
            value = qualityLabel,
            onClick = onQualityClick,
        )
        if (speedAvailable) {
            SettingsRootRow(
                title = "Скорость воспроизведения",
                value = speedLabel,
                onClick = onSpeedClick,
            )
        }
        SettingsRootRow(
            title = "Масштаб",
            value = scaleLabel,
            onClick = onScaleClick,
        )
        onRestartPlayer?.let {
            SettingsRootRow(title = "Перезапустить плеер", value = "", onClick = it)
        }
        onToggleVideoOutput?.let {
            SettingsRootRow(title = "Вывод видео", value = videoOutputLabel, onClick = it)
        }
        if (downloadAvailable) {
            SettingsRootRow(
                title = "Скачать видео",
                value = "",
                onClick = onDownloadClick,
            )
        }
    }
}

@Composable
private fun SettingsRootRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .tvFocusHighlight(TvDesign.shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            modifier = Modifier.weight(1f),
            text = title,
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
        )
    }
}

@Composable
private fun QualityPanel(
    qualities: List<PlayerUrl>,
    currentQuality: VideoQuality,
    onSelected: (PlayerUrl) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        qualities.forEach { item ->
            CheckmarkRow(
                title = item.quality.text,
                checked = item.quality == currentQuality,
                onClick = { onSelected(item) },
            )
        }
    }
}

@Composable
private fun ScaleModePanel(
    currentScaleMode: VideoScaleMode,
    onSelected: (VideoScaleMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        VideoScaleMode.entries.forEach { scaleMode ->
            CheckmarkRow(
                title = scaleMode.fullLabel,
                checked = scaleMode == currentScaleMode,
                onClick = { onSelected(scaleMode) },
            )
        }
    }
}

private val VideoScaleMode.shortLabel: String
    get() = when (this) {
        VideoScaleMode.Fit -> "Вписать"
        VideoScaleMode.Fill -> "Заполнить"
        VideoScaleMode.Stretch -> "Растянуть"
    }

private val VideoScaleMode.fullLabel: String
    get() = when (this) {
        VideoScaleMode.Fit -> "Вписать (без обрезки)"
        VideoScaleMode.Fill -> "Заполнить (с обрезкой краёв)"
        VideoScaleMode.Stretch -> "Растянуть (с искажением пропорций)"
    }

@Composable
private fun DownloadPanel(
    qualities: List<PlayerUrl>,
    onSelected: (PlayerUrl) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        qualities.forEach { item ->
            CheckmarkRow(
                title = item.quality.text,
                checked = false,
                onClick = { onSelected(item) },
            )
        }
    }
}

@Composable
private fun SpeedPanel(
    currentSpeed: Float,
    onSelected: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isAtv = LocalPlatformConfiguration.current.platform == Platform.AndroidTV
    if (isAtv) {
        SpeedPanelTv(
            currentSpeed = currentSpeed,
            onSelected = onSelected,
            modifier = modifier,
        )
    } else {
        SpeedPanelMobile(
            currentSpeed = currentSpeed,
            onSelected = onSelected,
            modifier = modifier,
        )
    }
}

@Composable
private fun SpeedPanelTv(
    currentSpeed: Float,
    onSelected: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        PLAYBACK_SPEED_PRESETS.forEach { preset ->
            CheckmarkRow(
                title = formatSpeed(preset),
                checked = preset.matchesSpeed(currentSpeed),
                onClick = { onSelected(preset) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedPanelMobile(
    currentSpeed: Float,
    onSelected: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Локальный буфер во время drag слайдера: чтобы не писать в Settings и не дёргать ExoPlayer
    // на каждое микро-движение пальца. Запись — только на отпускании или явном клике.
    var dragValue by remember(currentSpeed) { mutableFloatStateOf(currentSpeed) }
    val displaySpeed = dragValue.coerceIn(PLAYBACK_SPEED_MIN, PLAYBACK_SPEED_MAX)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            text = formatSpeed(displaySpeed),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    val next = roundSpeed(
                        (displaySpeed - PLAYBACK_SPEED_STEP).coerceAtLeast(PLAYBACK_SPEED_MIN)
                    )
                    dragValue = next
                    onSelected(next)
                },
                enabled = displaySpeed > PLAYBACK_SPEED_MIN,
            ) {
                Icon(Icons.Filled.Remove, contentDescription = "Уменьшить скорость")
            }
            Slider(
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                value = displaySpeed,
                valueRange = PLAYBACK_SPEED_MIN..PLAYBACK_SPEED_MAX,
                onValueChange = { dragValue = it },
                onValueChangeFinished = { onSelected(roundSpeed(dragValue)) },
            )
            IconButton(
                onClick = {
                    val next = roundSpeed(
                        (displaySpeed + PLAYBACK_SPEED_STEP).coerceAtMost(PLAYBACK_SPEED_MAX)
                    )
                    dragValue = next
                    onSelected(next)
                },
                enabled = displaySpeed < PLAYBACK_SPEED_MAX,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Увеличить скорость")
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PLAYBACK_SPEED_PRESETS.forEach { preset ->
                val selected = preset.matchesSpeed(currentSpeed)
                if (selected) {
                    FilterChip(
                        selected = true,
                        onClick = { onSelected(preset) },
                        label = { Text(formatSpeed(preset)) },
                    )
                } else {
                    AssistChip(
                        onClick = { onSelected(preset) },
                        label = { Text(formatSpeed(preset)) },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CheckmarkRow(
    title: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked) {
            Icon(imageVector = Icons.Filled.Check, contentDescription = null)
        } else {
            Box(Modifier.size(24.dp))
        }
        Spacer(Modifier.width(16.dp))
        Text(text = title)
    }
}

private fun formatSpeed(speed: Float): String {
    val rounded = roundSpeed(speed)
    val text = if (rounded == rounded.toInt().toFloat()) {
        rounded.toInt().toString()
    } else {
        val cents = (rounded * 100).roundToInt()
        if (cents % 10 == 0) {
            "${cents / 100}.${(cents / 10) % 10}"
        } else {
            "${cents / 100}.${((cents / 10) % 10)}${cents % 10}"
        }
    }
    return "${text}x"
}

private fun roundSpeed(speed: Float): Float =
    ((speed * 100).roundToInt() / 100f)
