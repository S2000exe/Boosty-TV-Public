package ru.slartus.boostbuddy.components.video

import androidx.compose.runtime.Stable
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.lifecycle.doOnDestroy
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.Clock
import io.ktor.http.HttpStatusCode
import ru.slartus.boostbuddy.components.BaseComponent
import ru.slartus.boostbuddy.components.video.VideoState.Buffering
import ru.slartus.boostbuddy.components.video.VideoState.Ended
import ru.slartus.boostbuddy.components.video.VideoState.Error
import ru.slartus.boostbuddy.components.video.VideoState.Idle
import ru.slartus.boostbuddy.components.video.VideoState.Ready
import ru.slartus.boostbuddy.components.blog.text
import ru.slartus.boostbuddy.data.Inject
import ru.slartus.boostbuddy.data.history.PlaybackHistory
import ru.slartus.boostbuddy.data.history.PlaybackKey
import ru.slartus.boostbuddy.data.history.PlaybackSample
import ru.slartus.boostbuddy.data.history.toEntry
import ru.slartus.boostbuddy.data.repositories.PostRepository
import ru.slartus.boostbuddy.data.repositories.ProfileRepository
import ru.slartus.boostbuddy.data.repositories.SettingsRepository
import ru.slartus.boostbuddy.data.repositories.StreamRepository
import ru.slartus.boostbuddy.data.repositories.VideoRepository
import ru.slartus.boostbuddy.data.repositories.models.Content
import ru.slartus.boostbuddy.data.repositories.models.LiveChatMessage
import ru.slartus.boostbuddy.data.repositories.models.PlayerUrl
import ru.slartus.boostbuddy.data.repositories.models.Post
import ru.slartus.boostbuddy.data.repositories.models.videoDescription
import ru.slartus.boostbuddy.data.repositories.models.videoDisplayTitle
import ru.slartus.boostbuddy.data.repositories.models.VideoScaleMode
import ru.slartus.boostbuddy.utils.Platform
import ru.slartus.boostbuddy.utils.PlatformConfiguration
import ru.slartus.boostbuddy.utils.ServerException

@Stable
interface VideoComponent {
    val viewStates: Value<VideoViewState>
    fun onVideoStateChanged(videoState: VideoState)
    fun onContentPositionChange(position: Long)
    fun onPlaybackSample(sample: PlaybackSample)
    fun onStopClicked()
    fun onSettingsClicked()
    fun onSettingsSheetDismissed()
    fun onQualityItemClicked(playerUrl: PlayerUrl)
    fun onPlaybackSpeedSelected(speed: Float)
    fun onScaleModeSelected(scaleMode: VideoScaleMode)
    fun onDownloadQualitySelected(playerUrl: PlayerUrl)
    fun onRetryClicked()
    fun onRestartPlayerClicked() = Unit
    fun onToggleVideoOutput() = Unit
    suspend fun loadLiveChat(): Result<List<LiveChatMessage>> =
        Result.failure(IllegalStateException("Chat is unavailable"))
}

data class VideoViewState(
    val postData: Content.OkVideo?,
    val postTitle: String? = null,
    val displayTitle: String? = null,
    val postDescription: String? = null,
    val initialPositionMs: Long? = null,
    val playerUrl: PlayerUrl,
    val loading: Boolean = true,
    val settingsSheetVisible: Boolean = false,
    val playbackSpeed: Float = 1f,
    val scaleMode: VideoScaleMode = VideoScaleMode.Default,
    val compatibleTvVideoOutput: Boolean = true,
    val isLive: Boolean = false,
    val liveStartedAtSeconds: Long? = null,
    val streamEnded: Boolean = false,
    val playbackProblem: PlaybackProblem? = null,
    val recovering: Boolean = false,
    val retryToken: Int = 0,
)

val Content.OkVideo.timeCodeMs: Long get() = timeCode * 1000

sealed interface VideoState {
    data object Idle : VideoState
    data object Buffering : VideoState
    data object Ready : VideoState
    data object Ended : VideoState
    data class Error(val problem: PlaybackProblem) : VideoState
}

enum class PlaybackProblem {
    Network, Source, Access, SignIn, Decoder, Unknown;

    internal val canRetry: Boolean get() = this != Access && this != SignIn
    internal val canRetryAutomatically: Boolean get() = canRetry && this != Decoder
}

internal class VideoComponentImpl(
    componentContext: ComponentContext,
    private val blogUrl: String,
    private val postId: String,
    postData: Content.OkVideo,
    playerUrl: PlayerUrl,
    private val liveBlogUrl: String? = null,
    liveStartedAtSeconds: Long? = null,
    private var historyKey: PlaybackKey? = null,
    loadedPost: Post? = null,
    private val onStopClicked: () -> Unit
) : BaseComponent<VideoViewState, Any>(
    componentContext,
    VideoViewState(
        postData = null,
        playerUrl = playerUrl,
        isLive = liveBlogUrl != null,
        liveStartedAtSeconds = liveStartedAtSeconds,
    )
), VideoComponent {

    private val videoId = postData.id
    private val history by Inject.lazy<PlaybackHistory>()
    private val profiles by Inject.lazy<ProfileRepository>()
    private val videoRepository by Inject.lazy<VideoRepository>()
    private val postRepository by Inject.lazy<PostRepository>()
    private val streamRepository by Inject.lazy<StreamRepository>()
    private val settingsRepository by Inject.lazy<SettingsRepository>()
    private val platformConfiguration by Inject.lazy<PlatformConfiguration>()
    private val timeCodeManager = TimeCodeManager(
        scope = scope,
        videoRepository = videoRepository,
    )
    private val liveStreamModel: LiveStreamComponentModel? = liveBlogUrl?.let { url ->
        LiveStreamComponentModel(
            scope = scope,
            streamRepository = streamRepository,
            blogUrl = url,
        )
    }
    private var bufferingDebounceJob: Job? = null
    private var autoRecoveryAttempted = false
    private var recoveryResetJob: Job? = null
    private var recoverJob: Job? = null
    private var recoveryTimeoutJob: Job? = null
    private var postCreatedAt = loadedPost?.createdAt ?: 0L

    init {
        if (liveStreamModel != null) {
            viewState = viewState.copy(
                postData = postData,
                postTitle = postData.title,
                loading = false,
            )
            timeCodeManager.setContentId(postData.id)
            liveStreamModel.startHeartbeat()
            lifecycle.doOnDestroy { liveStreamModel.stopHeartbeat() }
        } else {
            refreshData(
                blogUrl = blogUrl,
                postId = postId,
                postData = postData,
                loadedPost = loadedPost,
            )
        }
        subscribePlaybackSpeed()
        subscribeScaleMode()
        if (platformConfiguration.platform == Platform.AndroidTV) {
            scope.launch {
                settingsRepository.compatibleTvVideoOutput.collect { enabled ->
                    if (viewState.compatibleTvVideoOutput != enabled) {
                        viewState = viewState.copy(
                            compatibleTvVideoOutput = enabled,
                            settingsSheetVisible = false,
                            retryToken = viewState.retryToken + 1,
                        )
                    }
                }
            }
        }
    }

    private fun subscribeScaleMode() {
        scope.launch {
            settingsRepository.appSettingsFlow
                .map { it.videoScaleMode }
                .distinctUntilChanged()
                .collect { scaleMode ->
                    viewState = viewState.copy(scaleMode = scaleMode)
                }
        }
    }

    private fun subscribePlaybackSpeed() {
        scope.launch {
            settingsRepository.appSettingsFlow
                .map { it.preferredPlaybackSpeed }
                .distinctUntilChanged()
                .collect { speed ->
                    viewState = viewState.copy(playbackSpeed = speed)
                    enforceLiveSpeed()
                }
        }
    }

    // Live-стрим всегда играет на 1x. Sync state update + async settings write —
    // иначе round-trip через settings flow даёт лаг ~100-300ms, юзер видит 3x
    // (унаследовано из VOD-сессии) до сброса.
    private fun enforceLiveSpeed() {
        liveStreamModel ?: return
        if (viewState.playbackSpeed == 1f) return
        viewState = viewState.copy(playbackSpeed = 1f)
        scope.launch {
            settingsRepository.setPreferredPlaybackSpeed(1f)
        }
    }

    override fun onVideoStateChanged(videoState: VideoState) {
        if (videoState != Ready) recoveryResetJob?.cancel()
        when (videoState) {
            Idle -> {
                cancelLoadingDebounce()
                if (viewState.playbackProblem == null) viewState = viewState.copy(loading = true)
            }

            Buffering -> showBufferingLoadingDebounced()
            Ready -> {
                cancelLoadingDebounce()
                recoveryTimeoutJob?.cancel()
                viewState = viewState.copy(loading = false, playbackProblem = null, recovering = false)
                if (autoRecoveryAttempted) {
                    recoveryResetJob?.cancel()
                    recoveryResetJob = scope.launch {
                        delay(RECOVERY_RESET_MS)
                        autoRecoveryAttempted = false
                    }
                }
            }

            Ended -> {
                cancelLoadingDebounce()
                recoveryTimeoutJob?.cancel()
                recoverJob?.cancel()
                viewState = viewState.copy(loading = false, playbackProblem = null, recovering = false)
                handlePlaybackEnded()
            }
            is Error -> {
                cancelLoadingDebounce()
                if (recoverJob?.isActive == true) return
                if (autoRecoveryAttempted || !videoState.problem.canRetryAutomatically) {
                    showPlaybackProblem(videoState.problem)
                } else {
                    recoverPlayback(videoState.problem)
                }
            }
        }
    }

    // Тонкий буфер у HLS live даёт частые короткие BUFFERING→READY циклы между
    // сегментами — без дебаунса лоадер мигает на каждом сегменте.
    private fun showBufferingLoadingDebounced() {
        if (viewState.loading) return
        bufferingDebounceJob?.cancel()
        bufferingDebounceJob = scope.launch {
            delay(LOADING_DEBOUNCE_MS)
            viewState = viewState.copy(loading = true)
        }
    }

    private fun cancelLoadingDebounce() {
        bufferingDebounceJob?.cancel()
        bufferingDebounceJob = null
    }

    override fun onRetryClicked() {
        val problem = viewState.playbackProblem ?: return
        if (problem.canRetry) recoverPlayback(problem)
    }

    override fun onToggleVideoOutput() {
        scope.launch { settingsRepository.setCompatibleTvVideoOutput(!viewState.compatibleTvVideoOutput) }
    }

    override fun onRestartPlayerClicked() {
        if (viewState.playbackProblem != null || viewState.recovering) return
        viewState = viewState.copy(
            settingsSheetVisible = false,
            loading = true,
            retryToken = viewState.retryToken + 1,
        )
    }

    override suspend fun loadLiveChat(): Result<List<LiveChatMessage>> {
        val blog = liveBlogUrl ?: return super<VideoComponent>.loadLiveChat()
        return streamRepository.fetchChat(blog)
    }

    private fun recoverPlayback(problem: PlaybackProblem) {
        if (recoverJob?.isActive == true) return
        autoRecoveryAttempted = true
        recoveryTimeoutJob?.cancel()
        recoveryTimeoutJob = scope.launch {
            delay(RECOVERY_TIMEOUT_MS)
            recoverJob?.cancel()
            showPlaybackProblem(problem)
        }
        viewState = viewState.copy(playbackProblem = null, loading = true, recovering = true, settingsSheetVisible = false)
        recoverJob = scope.launch {
            val fresh = fetchFreshPlayback(problem)
            currentCoroutineContext().ensureActive()
            when (fresh) {
                is PlaybackSource.Available -> viewState = viewState.copy(
                    postData = fresh.video,
                    playerUrl = fresh.url,
                    retryToken = viewState.retryToken + 1,
                )
                is PlaybackSource.Unavailable -> showPlaybackProblem(fresh.problem)
            }
        }
    }

    private fun showPlaybackProblem(problem: PlaybackProblem) {
        recoveryTimeoutJob?.cancel()
        cancelLoadingDebounce()
        viewState = viewState.copy(playbackProblem = problem, loading = false, recovering = false, settingsSheetVisible = false)
    }

    private suspend fun fetchFreshPlayback(previousProblem: PlaybackProblem): PlaybackSource {
        val preferred = viewState.playerUrl.quality
        val video = if (liveBlogUrl != null) {
            streamRepository.fetchActive(liveBlogUrl).getOrElse {
                return PlaybackSource.Unavailable(it.toPlaybackProblem(previousProblem))
            }?.video
        } else {
            val post = postRepository.getPost(blogUrl, postId).getOrElse {
                return PlaybackSource.Unavailable(it.toPlaybackProblem(previousProblem))
            }
            if (!post.hasAccess) return PlaybackSource.Unavailable(PlaybackProblem.Access)
            post.data.filterIsInstance<Content.OkVideo>().find { it.id == videoId }
        } ?: return PlaybackSource.Unavailable(PlaybackProblem.Source)
        val url = video.playerUrls.pickPlayerUrl(preferred)
            ?: return PlaybackSource.Unavailable(PlaybackProblem.Source)
        return PlaybackSource.Available(video, url)
    }

    private fun handlePlaybackEnded() {
        val model = liveStreamModel ?: return
        if (viewState.streamEnded) return
        viewState = viewState.copy(streamEnded = true, loading = false)
        model.stopHeartbeat()
    }

    override fun onContentPositionChange(position: Long) {
        if (liveStreamModel != null) return
        if (platformConfiguration.platform != Platform.AndroidTV) timeCodeManager.onPositionChanged(position)
    }

    override fun onPlaybackSample(sample: PlaybackSample) {
        val key = historyKey ?: return
        val video = viewState.postData ?: return
        val title = viewState.displayTitle ?: videoDisplayTitle(viewState.postTitle, video.title)
        history.record(sample.toEntry(key, title, Clock.System.now().toEpochMilliseconds(), postCreatedAt))
    }

    override fun onStopClicked() {
        if (liveStreamModel != null) {
            liveStreamModel.stopHeartbeat()
        } else if (platformConfiguration.platform != Platform.AndroidTV) {
            timeCodeManager.putLastPosition()
        }
        onStopClicked.invoke()
    }

    override fun onSettingsClicked() {
        viewState = viewState.copy(settingsSheetVisible = true)
    }

    override fun onSettingsSheetDismissed() {
        viewState = viewState.copy(settingsSheetVisible = false)
    }

    override fun onQualityItemClicked(playerUrl: PlayerUrl) {
        scope.launch {
            settingsRepository.setPreferredQuality(playerUrl.quality)
        }
        viewState = viewState.copy(
            playerUrl = playerUrl,
            settingsSheetVisible = false,
        )
    }

    override fun onPlaybackSpeedSelected(speed: Float) {
        // Запись в Settings — единственная точка истины. State обновится через
        // subscribePlaybackSpeed-коллектор, иначе будут два writer'а на одно поле.
        scope.launch {
            settingsRepository.setPreferredPlaybackSpeed(speed)
        }
    }

    override fun onScaleModeSelected(scaleMode: VideoScaleMode) {
        scope.launch {
            settingsRepository.setVideoScaleMode(scaleMode)
        }
    }

    override fun onDownloadQualitySelected(playerUrl: PlayerUrl) {
        val title = viewState.postData?.title.orEmpty()
        val fileName = buildDownloadFileName(title, playerUrl)
        platformConfiguration.downloadFile(
            url = playerUrl.url,
            fileName = fileName,
            mimeType = "video/mp4",
            onError = null,
        )
        viewState = viewState.copy(settingsSheetVisible = false)
    }

    private fun buildDownloadFileName(title: String, playerUrl: PlayerUrl): String {
        val safeTitle = title
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_")
            .trim()
            .ifEmpty { "video" }
            .take(80)
        return "${safeTitle}_${playerUrl.quality.text}.mp4"
    }

    private fun refreshData(
        blogUrl: String,
        postId: String,
        postData: Content.OkVideo,
        loadedPost: Post?,
    ) {
        scope.launch {
            val knownKey = historyKey
            val profile = if (platformConfiguration.platform == Platform.AndroidTV && knownKey == null) {
                async { withTimeoutOrNull(4_000L) { profiles.playbackAccountId() } }
            } else {
                null
            }
            val post = loadedPost ?: postRepository.getPost(blogUrl, postId).getOrNull()
            currentCoroutineContext().ensureActive()
            if (post?.hasAccess == false) {
                profile?.cancel()
                showPlaybackProblem(PlaybackProblem.Access)
                return@launch
            }
            val videos = post?.data?.filterIsInstance<Content.OkVideo>().orEmpty()
            val index = videos.indexOfFirst { it.id == postData.id }
            val refreshData = videos.getOrNull(index) ?: postData
            historyKey = knownKey ?: profile?.await()?.let { accountId ->
                PlaybackKey(accountId, blogUrl, postId, refreshData.id)
            }
            val previous = historyKey?.let { history.get(it) }
            postCreatedAt = post?.createdAt ?: previous?.createdAt ?: 0L
            val initialPosition = if (platformConfiguration.platform == Platform.AndroidTV) {
                previous?.resumeAfterIdle(Clock.System.now().toEpochMilliseconds()) ?: 0L
            } else {
                null
            }
            timeCodeManager.setContentId(refreshData.id)
            viewState = viewState.copy(
                postData = refreshData,
                postTitle = post?.title ?: previous?.title,
                displayTitle = if (post == null && previous != null) {
                    videoDisplayTitle(previous.title, refreshData.title)
                } else videoDisplayTitle(post?.title, refreshData.title, index.coerceAtLeast(0), videos.size),
                postDescription = post?.videoDescription(),
                initialPositionMs = initialPosition,
                playerUrl = refreshData.playerUrls.pickPlayerUrl(viewState.playerUrl.quality) ?: viewState.playerUrl,
                loading = false,
            )
        }
    }

    private companion object {
        private const val LOADING_DEBOUNCE_MS = 500L
        private const val RECOVERY_RESET_MS = 15_000L
        private const val RECOVERY_TIMEOUT_MS = 35_000L
    }
}

private sealed interface PlaybackSource {
    data class Available(val video: Content.OkVideo, val url: PlayerUrl) : PlaybackSource
    data class Unavailable(val problem: PlaybackProblem) : PlaybackSource
}

private fun Throwable.toPlaybackProblem(previousProblem: PlaybackProblem): PlaybackProblem = when (this) {
    is ServerException.Unauthorized -> PlaybackProblem.SignIn
    is ServerException.Request -> when (code) {
        HttpStatusCode.Forbidden -> PlaybackProblem.Access
        HttpStatusCode.NotFound, HttpStatusCode.Gone -> PlaybackProblem.Source
        else -> previousProblem
    }
    else -> previousProblem
}
