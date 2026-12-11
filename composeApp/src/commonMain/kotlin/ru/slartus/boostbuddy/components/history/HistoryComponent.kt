package ru.slartus.boostbuddy.components.history

import com.arkivanov.decompose.ComponentContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.serialization.Serializable
import ru.slartus.boostbuddy.components.BaseComponent
import ru.slartus.boostbuddy.components.filter.Filter
import ru.slartus.boostbuddy.components.video.pickPlayerUrl
import ru.slartus.boostbuddy.data.Inject
import ru.slartus.boostbuddy.data.history.FavoriteVideo
import ru.slartus.boostbuddy.data.history.LibraryVideo
import ru.slartus.boostbuddy.data.history.PlaybackEntry
import ru.slartus.boostbuddy.data.history.PlaybackHistory
import ru.slartus.boostbuddy.data.history.PlaybackKey
import ru.slartus.boostbuddy.data.repositories.FeedRepository
import ru.slartus.boostbuddy.data.repositories.PostRepository
import ru.slartus.boostbuddy.data.repositories.ProfileRepository
import ru.slartus.boostbuddy.data.repositories.SettingsRepository
import ru.slartus.boostbuddy.data.repositories.models.Content
import ru.slartus.boostbuddy.data.repositories.models.PlayerUrl
import ru.slartus.boostbuddy.data.repositories.models.Post
import ru.slartus.boostbuddy.data.repositories.models.videoDisplayTitle

@Serializable
enum class LibraryTab { Catalog, History, Favorites, ContinueWatching }

enum class WatchFilter { All, Watched, Unwatched }

enum class CatalogSort { Newest, Oldest, RecentlyWatched }

data class HistoryState(
    val tab: LibraryTab,
    val entries: List<PlaybackEntry> = emptyList(),
    val favorites: List<FavoriteVideo> = emptyList(),
    val catalog: List<LibraryVideo> = emptyList(),
    val query: String = "",
    val author: String? = null,
    val watchFilter: WatchFilter = WatchFilter.All,
    val sort: CatalogSort = CatalogSort.Newest,
    val loading: Boolean = true,
    val catalogLoading: Boolean = false,
    val hasMore: Boolean = false,
    val opening: Boolean = false,
    val message: String? = null,
    val catalogMessage: String? = null,
) {
    val videos: List<LibraryVideo>
        get() = when (tab) {
            LibraryTab.History -> entries.sortedBy { it.completed }.map { LibraryVideo(it.key, it.title) }
            LibraryTab.ContinueWatching -> {
                val byKey = catalog.associateBy { it.key }
                entries.filter { it.showInContinueWatching }.map { entry ->
                    val cached = byKey[entry.key]
                    LibraryVideo(
                        key = entry.key,
                        title = entry.title,
                        createdAt = entry.createdAt.takeIf { it > 0 } ?: cached?.createdAt ?: 0L,
                        thumbnail = cached?.thumbnail,
                    )
                }
            }
            LibraryTab.Favorites -> favorites.map { it.video }
            LibraryTab.Catalog -> filterCatalog(catalog, entries, query, author, watchFilter, sort)
        }
}

internal fun filterCatalog(
    videos: List<LibraryVideo>,
    history: List<PlaybackEntry>,
    query: String,
    author: String?,
    watchFilter: WatchFilter,
    sort: CatalogSort,
): List<LibraryVideo> {
    val watched = history.associateBy { it.key }
    val terms = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val filtered = videos.filter { video ->
        val completed = watched[video.key]?.completed == true
        (author == null || author == video.key.creatorId) &&
            (watchFilter == WatchFilter.All || completed == (watchFilter == WatchFilter.Watched)) &&
            terms.all { video.title.contains(it, ignoreCase = true) }
    }
    return when (sort) {
        CatalogSort.Newest -> filtered.sortedByDescending { it.createdAt }
        CatalogSort.Oldest -> filtered.sortedBy { it.createdAt }
        CatalogSort.RecentlyWatched -> filtered.sortedWith(
            compareByDescending<LibraryVideo> { watched[it.key]?.lastWatchedAt ?: 0L }
                .thenByDescending { it.createdAt }
        )
    }
}

class HistoryComponent internal constructor(
    componentContext: ComponentContext,
    initialTab: LibraryTab,
    private val onPlay: (PlaybackKey, Post, Content.OkVideo, PlayerUrl) -> Unit,
    val onBack: () -> Unit,
) : BaseComponent<HistoryState, Unit>(componentContext, HistoryState(tab = initialTab)) {
    private val history by Inject.lazy<PlaybackHistory>()
    private val profiles by Inject.lazy<ProfileRepository>()
    private val posts by Inject.lazy<PostRepository>()
    private val feed by Inject.lazy<FeedRepository>()
    private val settings by Inject.lazy<SettingsRepository>()
    private var loadJob: Job? = null
    private var openJob: Job? = null
    private var catalogJob: Job? = null
    private var accountId: String? = null
    private var nextCursor: String? = null
    private var catalogStarted = false
    private val consumedCursors = mutableSetOf<String?>()
    var selectedKey: PlaybackKey? = null
        private set

    init {
        reload()
    }

    fun reload() {
        loadJob?.cancel()
        catalogJob?.cancel()
        accountId = null
        catalogStarted = false
        viewState = HistoryState(tab = viewState.tab)
        loadJob = scope.launch {
            val id = profiles.playbackAccountId()
            if (id == null) {
                viewState = viewState.copy(
                    loading = false,
                    message = "Не удалось подтвердить аккаунт. Проверьте подключение к Boosty.",
                )
                return@launch
            }
            accountId = id
            val cached = history.cachedCatalog(id)
            viewState = viewState.copy(catalog = cached, loading = false)
            if (viewState.tab == LibraryTab.Catalog) loadCatalog(reset = true)
            combine(history.observe(id), history.observeFavorites(id), ::Pair).collect { (entries, favorites) ->
                viewState = viewState.copy(entries = entries, favorites = favorites)
            }
        }
    }

    fun retry() {
        val video = viewState.videos.firstOrNull { it.key == selectedKey }
        if (video == null) reload() else open(video)
    }

    fun showTab(tab: LibraryTab) {
        if (tab == viewState.tab) return
        selectedKey = null
        viewState = viewState.copy(tab = tab, message = null)
        if (tab == LibraryTab.Catalog && !catalogStarted) loadCatalog(reset = true)
    }

    fun search(query: String) {
        if (query == viewState.query) return
        viewState = viewState.copy(query = query, author = null)
        loadCatalog(reset = true, debounce = true)
    }

    fun filterByAuthor(author: String?) { viewState = viewState.copy(author = author) }
    fun filterByWatchState(filter: WatchFilter) { viewState = viewState.copy(watchFilter = filter) }
    fun sortBy(sort: CatalogSort) { viewState = viewState.copy(sort = sort) }

    fun refreshCatalog() {
        if (!viewState.catalogLoading && !viewState.loading) {
            if (accountId == null) reload() else loadCatalog(reset = true)
        }
    }

    fun loadMore() {
        val reset = !catalogStarted || nextCursor == null
        loadCatalog(reset = reset)
    }

    private fun loadCatalog(reset: Boolean, debounce: Boolean = false) {
        val id = accountId ?: return
        if (!reset && catalogJob?.isActive == true) return
        catalogJob?.cancel()
        val query = viewState.query.trim()
        viewState = viewState.copy(catalogLoading = true, catalogMessage = null)
        catalogJob = scope.launch {
            if (debounce) delay(450)
            if (reset) {
                nextCursor = null
                consumedCursors.clear()
            }
            var accumulated = if (reset) emptyList() else viewState.catalog
            repeat(3) {
                val cursor = nextCursor
                val response = if (query.isEmpty()) {
                    feed.getData(cursor, Filter())
                } else {
                    feed.searchData(cursor, Filter(), query)
                }
                currentCoroutineContext().ensureActive()
                val page = response.getOrNull()
                if (page == null) {
                    viewState = viewState.copy(
                        catalogLoading = false,
                        catalogMessage = "Не удалось обновить список видео.",
                    )
                    return@launch
                }
                catalogStarted = true
                consumedCursors.add(cursor)
                nextCursor = page.extra?.takeUnless { it.isLast }?.offset
                    ?.takeUnless { it.isBlank() || it in consumedCursors }
                val found = page.items.flatMap { it.libraryVideos(id) }
                accumulated = (accumulated + found).distinctBy { it.key }
                viewState = viewState.copy(catalog = accumulated, hasMore = nextCursor != null)
                if (found.isNotEmpty() || nextCursor == null) {
                    finishCatalog(id, query, accumulated)
                    return@launch
                }
            }
            finishCatalog(id, query, accumulated)
        }
    }

    private suspend fun finishCatalog(id: String, query: String, videos: List<LibraryVideo>) {
        viewState = viewState.copy(catalogLoading = false)
        if (query.isEmpty()) history.cacheCatalog(id, videos)
    }

    fun toggleFavorite(video: LibraryVideo) {
        if (video.key.accountId != accountId) return
        scope.launch { history.toggleFavorite(video, Clock.System.now().toEpochMilliseconds()) }
    }

    fun removeEntry(key: PlaybackKey) {
        if (key.accountId != accountId) return
        scope.launch { history.removeEntry(key) }
    }

    fun setContinueWatchingHidden(key: PlaybackKey, hidden: Boolean) {
        if (key.accountId != accountId) return
        scope.launch { history.setContinueWatchingHidden(key, hidden) }
    }

    fun clearHistory() {
        val id = accountId ?: return
        scope.launch { history.clearHistory(id) }
    }

    fun open(entry: LibraryVideo) {
        if (entry.key.accountId != accountId || openJob?.isActive == true) return
        selectedKey = entry.key
        openJob = scope.launch {
            viewState = viewState.copy(opening = true, message = null)
            try {
                val key = entry.key
                if (profiles.playbackAccountId() != key.accountId) {
                    reload()
                    return@launch
                }
                val post = posts.getPost(key.creatorId, key.postId).getOrNull()
                val video = post?.takeIf { it.hasAccess }?.data?.filterIsInstance<Content.OkVideo>()
                    ?.firstOrNull { it.id == key.videoId }
                val url = video?.playerUrls?.pickPlayerUrl(settings.getSettings().preferredQuality)
                if (post != null && video != null && url != null) {
                    onPlay(key, post, video, url)
                } else {
                    viewState = viewState.copy(
                        message = "Не удалось открыть видео. Проверьте подключение и доступ к публикации.",
                    )
                }
            } finally {
                viewState = viewState.copy(opening = false)
            }
        }
    }
}

private fun Post.libraryVideos(accountId: String): List<LibraryVideo> {
    if (!hasAccess) return emptyList()
    val videos = data.filterIsInstance<Content.OkVideo>()
    return videos.mapIndexed { index, video ->
        LibraryVideo(
            PlaybackKey(accountId, user.blogUrl, id, video.id),
            videoDisplayTitle(title, video.title, index, videos.size),
            createdAt,
            video.previewUrl.takeIf { it.startsWith("https://") },
        )
    }
}
