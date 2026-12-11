package ru.slartus.boostbuddy.ui.tv

import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.essenty.lifecycle.Lifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import ru.slartus.boostbuddy.components.blog.BlogComponent
import ru.slartus.boostbuddy.components.common.ProgressState
import ru.slartus.boostbuddy.components.feed.FeedPostItem
import ru.slartus.boostbuddy.components.main.MainComponent
import ru.slartus.boostbuddy.components.post.PostComponent
import ru.slartus.boostbuddy.components.post.PostViewState
import ru.slartus.boostbuddy.components.subscribes.SubscribesComponent
import ru.slartus.boostbuddy.components.subscribes.SubscribesViewState
import ru.slartus.boostbuddy.data.Inject
import ru.slartus.boostbuddy.data.repositories.models.Content
import ru.slartus.boostbuddy.data.repositories.models.LiveStream
import ru.slartus.boostbuddy.data.repositories.models.Post
import ru.slartus.boostbuddy.data.repositories.models.videoDescription
import ru.slartus.boostbuddy.data.repositories.models.videoDisplayTitle
import ru.slartus.boostbuddy.navigation.NavigationRouter
import ru.slartus.boostbuddy.navigation.NavigationTree
import ru.slartus.boostbuddy.navigation.navigateTo
import ru.slartus.boostbuddy.ui.common.BackHandlerEffect
import ru.slartus.boostbuddy.ui.common.rememberTvInitialFocus
import ru.slartus.boostbuddy.ui.screens.FeedScreen
import ru.slartus.boostbuddy.ui.screens.post.PostScreen
import ru.slartus.boostbuddy.ui.screens.main.MainTopAppBar
import ru.slartus.boostbuddy.ui.theme.AppTheme

internal data class TvLink(
    val title: String,
    val action: () -> Unit,
    val selected: Boolean = false,
    val icon: ImageVector? = null,
)

private data class PostVideo(val post: Post, val video: Content.OkVideo, val index: Int, val count: Int) {
    val tile: VideoTile
        get() = VideoTile(
            key = "${post.id}/${video.id}",
            title = videoDisplayTitle(post.title, video.title, index, count),
            subtitle = listOf(post.user.name, post.createdAtString).filter { it.isNotBlank() }.joinToString(" · "),
            imageUrl = video.previewUrl,
        )
}

private fun List<FeedPostItem>.videoTiles() = filterIsInstance<FeedPostItem.PostItem>()
    .flatMap { item ->
        if (!item.post.hasAccess) emptyList()
        else {
            val videos = item.post.data.filterIsInstance<Content.OkVideo>()
            videos.mapIndexed { index, video -> PostVideo(item.post, video, index, videos.size) }
        }
    }.distinctBy { it.tile.key }

@Composable
internal fun TvMainScreen(component: MainComponent) {
    val router = remember { Inject.instance<NavigationRouter>() }
    val state by component.feedComponent.viewStates.subscribeAsState()
    val videos = remember(state.items) { state.items.videoTiles() }
    val byKey = remember(videos) { videos.associateBy { it.tile.key } }
    val continueWatching = component.continueWatchingComponent
    val history by continueWatching.viewStates.subscribeAsState()
    val recent = remember(history.entries, history.catalog, videos) {
        val feedVideos = videos.associateBy { Triple(it.post.user.blogUrl, it.post.id, it.video.id) }
        val records = history.entries.associateBy { it.key }
        history.videos.take(8).associate { entry ->
            val key = entry.key
            val record = records[key]
            val feedVideo = feedVideos[Triple(key.creatorId, key.postId, key.videoId)]
            val tile = VideoTile(
                key = key.storageKey,
                title = entry.title,
                subtitle = libraryVideoStatus(
                    entry.copy(createdAt = entry.createdAt.takeIf { it > 0 } ?: feedVideo?.post?.createdAt ?: 0L),
                    record,
                    showPosition = false,
                ),
                imageUrl = feedVideo?.video?.previewUrl ?: entry.thumbnail,
                progress = record?.tileProgress,
            )
            tile.key to (tile to entry)
        }
    }
    var publications by rememberSaveable { mutableStateOf(false) }
    BackHandlerEffect(enabled = publications) { publications = false }
    val links = listOf(
        TvLink("Главная", { publications = false }, !publications),
        TvLink("Подписки", { router.navigateTo(NavigationTree.Subscriptions) }),
        TvLink("Видео", component::onVideoCatalogClick),
        TvLink("История", component::onPlaybackHistoryClick),
        TvLink("Избранное", { router.navigateTo(NavigationTree.Favorites) }),
        TvLink("Настройки", component.topBarComponent::onSettingsClicked, icon = Icons.Filled.Settings),
        TvLink("Сказать спасибо", component.topBarComponent::onSupportAuthorClicked),
    )
    if (publications) {
        TvPage {
            TvLinks(links)
            TvAction("К видео", { publications = false })
            MainTopAppBar(
                component = component.topBarComponent,
                onMenuClick = { router.navigateTo(NavigationTree.Subscriptions) },
            )
            Box(Modifier.weight(1f)) { FeedScreen(component.feedComponent) }
        }
        return
    }

    val searchHistory by component.recentHomeSearches.collectAsState(initial = emptyList())
    val refreshScope = rememberCoroutineScope()
    DisposableEffect(component) {
        var job: Job? = null
        val callbacks = object : Lifecycle.Callbacks {
            override fun onResume() {
                job?.cancel()
                job = refreshScope.launch {
                    while (isActive) {
                        component.refreshHomeIfStale()
                        delay(60_000)
                    }
                }
            }

            override fun onPause() {
                job?.cancel()
            }
        }
        component.lifecycle.subscribe(callbacks)
        onDispose {
            component.lifecycle.unsubscribe(callbacks)
            job?.cancel()
        }
    }
    val pageLoading = state.items.any { it == FeedPostItem.LoadingItem }
    val pageError = state.items.filterIsInstance<FeedPostItem.ErrorItem>().lastOrNull()?.description

    TvHomeContent(
        links = links,
        query = state.searchQuery,
        recentQueries = searchHistory,
        onSearch = component::onHomeSearch,
        refreshing = state.isRefreshing || state.progressState == ProgressState.Loading,
        pageLoading = pageLoading,
        pageError = pageError,
        hasMore = state.extra?.let { !it.isLast && it.offset.isNotBlank() } == true,
        onLoadMore = component.feedComponent::onScrolledToEnd,
        onRetryPage = component.feedComponent::onErrorItemClicked,
        tiles = videos.map { it.tile },
        progress = state.progressState,
        onRetry = component::refreshHome,
        onContinue = { router.navigateTo(NavigationTree.ContinueWatching) },
        onPublications = { publications = true },
        onLogout = component.topBarComponent::onLogoutClicked,
        onOpen = { tile -> byKey[tile.key]?.let { router.navigateTo(NavigationTree.BlogPost(it.post, it.video.id)) } },
        recentTiles = if (state.searchQuery.isBlank()) recent.values.map { it.first } else emptyList(),
        onResume = { tile -> recent[tile.key]?.second?.let(continueWatching::open) },
        openingVideo = history.opening,
        resumeError = history.message.takeIf { recent.isNotEmpty() },
        onRetryResume = continueWatching::retry,
    )
}

@Composable
internal fun TvHomeContent(
    links: List<TvLink>,
    tiles: List<VideoTile>,
    progress: ProgressState,
    onRetry: () -> Unit,
    onContinue: () -> Unit,
    onPublications: () -> Unit,
    onLogout: () -> Unit,
    onOpen: (VideoTile) -> Unit,
    recentTiles: List<VideoTile> = emptyList(),
    onResume: (VideoTile) -> Unit = {},
    openingVideo: Boolean = false,
    resumeError: String? = null,
    onRetryResume: () -> Unit = {},
    query: String = "",
    recentQueries: List<String> = emptyList(),
    onSearch: ((String) -> Unit)? = null,
    refreshing: Boolean = false,
    pageLoading: Boolean = false,
    pageError: String? = null,
    hasMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    onRetryPage: () -> Unit = {},
) {
    val searching = query.isNotBlank()
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var restoreSearchFocus by remember { mutableStateOf(false) }
    val homeSearchFocus = remember { FocusRequester() }
    fun closeSearch() {
        searchExpanded = false
        restoreSearchFocus = true
    }
    BackHandlerEffect(enabled = searchExpanded) { closeSearch() }
    LaunchedEffect(restoreSearchFocus) {
        if (restoreSearchFocus && onSearch != null) {
            withFrameNanos { }
            homeSearchFocus.requestFocus()
            restoreSearchFocus = false
        }
    }

    var lastOpenedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val restoreKey = remember { lastOpenedKey }
    val restoreRecent = restoreKey?.takeIf { key -> recentTiles.any { it.key == key } }
    val restoreNew = restoreKey?.takeIf { key -> tiles.any { it.key == key } }
    val openNewVideo: (VideoTile) -> Unit = { tile ->
        lastOpenedKey = tile.key
        onOpen(tile)
    }
    val openContinueList = {
        lastOpenedKey = null
        onContinue()
    }
    TvPage {
        TvBrand()
        TvLinks(
            links.map { link ->
                link.copy(action = {
                    lastOpenedKey = null
                    link.action()
                })
            },
            focusFirst = restoreRecent == null && restoreNew == null,
        )
        Column(
            Modifier.weight(1f).padding(bottom = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (onSearch != null) {
                val searchButton: @Composable (Modifier) -> Unit = { modifier ->
                    TvAction(
                        if (query.isBlank()) "Поиск по названию" else "Поиск · $query",
                        { if (searchExpanded) closeSearch() else searchExpanded = true },
                        modifier.focusRequester(homeSearchFocus),
                    )
                }
                val searchActions: @Composable () -> Unit = {
                    if (searching && !searchExpanded) TvAction("Сбросить", { onSearch("") })
                    TvAction("Обновить", { if (!refreshing) onRetry() })
                    if (refreshing) TvMeta("Обновляем…")
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth < TvDesign.wideSearchBreakpoint) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            searchButton(Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically) { searchActions() }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            searchButton(Modifier.weight(1f))
                            searchActions()
                        }
                    }
                }
            }
            if (onSearch != null && searchExpanded) {
                TvSearchFields(query, recentQueries) {
                    closeSearch()
                    onSearch(it)
                }
                return@Column
            }
            if (recentTiles.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    TvSection("Продолжить просмотр", Modifier.weight(1f))
                    TvAction("Весь список", openContinueList)
                }
                if (openingVideo) TvMeta("Открываем видео…")
                resumeError?.let { TvMessage(it, onRetry = onRetryResume) }
                TvShelf(recentTiles, onOpen = { tile ->
                    lastOpenedKey = tile.key
                    onResume(tile)
                }, restoreKey = restoreRecent)
            }
            TvSection(if (searching) "Результаты поиска" else "Новые видео")
            when {
                progress is ProgressState.Error -> {
                    TvMessage(progress.description, onRetry = onRetry)
                    if (tiles.isNotEmpty()) TvShelf(tiles, openNewVideo, restoreKey = restoreNew)
                }
                tiles.isNotEmpty() -> TvShelf(tiles, openNewVideo, restoreKey = restoreNew)
                progress == ProgressState.Init || progress == ProgressState.Loading -> TvMessage("Загружаем видео", loading = true)
                searching && !hasMore -> TvMessage("По этому запросу видео не найдено")
                searching -> TvMeta("На этой странице нет видео")
                else -> TvMessage("В последних публикациях пока нет видео")
            }
            if (searching && progress == ProgressState.Loaded) {
                when {
                    pageLoading -> TvMeta("Загружаем ещё…")
                    pageError != null -> TvMessage(pageError, onRetry = onRetryPage)
                    hasMore -> TvAction("Загрузить ещё", onLoadMore)
                }
            }
            if (!searching) Row(Modifier.horizontalScroll(rememberScrollState()).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (recentTiles.isEmpty()) TvAction("Продолжить просмотр", openContinueList)
                TvAction("Все публикации", onPublications)
                if (onSearch == null) TvAction("Обновить", onRetry)
                TvAction("Выйти из аккаунта", onLogout)
            }
        }
    }
}

@Composable
private fun TvLinks(links: List<TvLink>, focusFirst: Boolean = true) {
    val initial = if (focusFirst) rememberTvInitialFocus() else null
    Row(
        modifier = Modifier
            .background(Brush.verticalGradient(listOf(TvDesign.raised, TvDesign.surface)), TvDesign.pill)
            .border(1.dp, TvDesign.hairline, TvDesign.pill)
            .horizontalScroll(rememberScrollState())
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        links.forEachIndexed { index, link ->
            TvAction(link.title, link.action, modifier = (if (index == 0 && initial != null) Modifier.focusRequester(initial) else Modifier)
                .testTag("tv-tab-${link.title}"), selected = link.selected, icon = link.icon)
        }
    }
}

@Composable
internal fun TvSubscriptionsScreen(component: SubscribesComponent, onBack: () -> Unit) {
    val state by component.viewStates.subscribeAsState()
    val progress = state.progressProgressState
    val authors = (progress as? SubscribesViewState.ProgressState.Loaded)?.items.orEmpty()
    val myBlog = (progress as? SubscribesViewState.ProgressState.Loaded)?.myBlog
    val tiles = authors.map { item ->
        VideoTile(item.blog.blogUrl, item.blog.title, item.blog.owner.name, item.blog.owner.avatarUrl, author = true)
    } + listOfNotNull(myBlog?.let {
        VideoTile(it.blogUrl, it.title, "Мой блог", it.owner.avatarUrl, author = true)
    })
    TvSubscriptionsContent(
        tiles = tiles.distinctBy { it.key },
        loading = progress == SubscribesViewState.ProgressState.Init || progress == SubscribesViewState.ProgressState.Loading,
        error = (progress as? SubscribesViewState.ProgressState.Error)?.description,
        onBack = onBack,
        onRetry = component::onRepeatClicked,
        onOpen = { tile ->
            val subscription = authors.firstOrNull { it.blog.blogUrl == tile.key }
            if (subscription != null) component.onItemClicked(subscription)
            else if (myBlog?.blogUrl == tile.key) component.onMyBlogClicked(myBlog)
        },
    )
}

@Composable
internal fun TvSubscriptionsContent(
    tiles: List<VideoTile>,
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (VideoTile) -> Unit,
) {
    TvPage {
        TvPageHeader("Подписки", onBack) {
            TvAction("Обновить", { if (!loading) onRetry() })
        }
        when {
            loading -> TvMessage("Загружаем подписки", loading = true)
            error != null -> TvMessage(error, onRetry = onRetry)
            tiles.isEmpty() -> TvMessage("У аккаунта пока нет подписок")
            else -> TvGrid(tiles, onOpen, Modifier.weight(1f))
        }
    }
}

@Composable
internal fun TvBlogArchive(component: BlogComponent, onPublications: () -> Unit) {
    val state by component.viewStates.subscribeAsState()
    val router = remember { Inject.instance<NavigationRouter>() }
    val videos = remember(state.items) { state.items.videoTiles() }
    val byKey = remember(videos) { videos.associateBy { it.tile.key } }
    TvArchiveContent(
        title = state.blog.title,
        tiles = videos.map { it.tile },
        progress = state.progressState,
        loadingPage = state.items.any { it == FeedPostItem.LoadingItem },
        pageError = state.items.filterIsInstance<FeedPostItem.ErrorItem>().lastOrNull()?.description,
        hasMore = state.hasMore,
        onSearch = component::onSearchQueryChange,
        onFilter = component::onFilterClick,
        onBack = component::onBackClicked,
        onPublications = onPublications,
        onRetry = component::onRepeatClicked,
        onLoadMore = component::onScrolledToEnd,
        onRetryPage = component::onErrorItemClicked,
        onLive = state.liveStream?.let { component::onLiveStreamClicked },
        liveLabel = when (state.liveStream?.status) {
            is LiveStream.Status.Live -> "Смотреть эфир"
            else -> "Предстоящий эфир"
        },
        onOpen = { tile -> byKey[tile.key]?.let { router.navigateTo(NavigationTree.BlogPost(it.post, it.video.id)) } },
    )
}

@Composable
internal fun TvArchiveContent(
    title: String,
    tiles: List<VideoTile>,
    progress: ProgressState,
    loadingPage: Boolean,
    pageError: String?,
    hasMore: Boolean,
    onSearch: (String) -> Unit,
    onFilter: () -> Unit,
    onBack: () -> Unit,
    onPublications: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryPage: () -> Unit,
    onLive: (() -> Unit)?,
    onOpen: (VideoTile) -> Unit,
    liveLabel: String = "Эфир",
) {
    var query by rememberSaveable { mutableStateOf("") }
    var openedLive by rememberSaveable { mutableStateOf(false) }
    val restoreLive = remember { openedLive }
    TvPage {
        TvPageHeader(title, onBack, focusBack = !restoreLive || onLive == null) {
            TvAction("Фильтры", onFilter)
            TvAction("Публикации", onPublications)
            if (onLive != null) {
                val focus = if (restoreLive) rememberTvInitialFocus() else null
                TvAction(liveLabel, {
                    openedLive = true
                    onLive()
                }, if (focus != null) Modifier.focusRequester(focus) else Modifier)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvSearch(query = query, onChange = { query = it; onSearch(it) }, modifier = Modifier.widthIn(max = 280.dp))
            if (query.isNotEmpty()) TvAction("Сбросить", { query = ""; onSearch("") })
            TvAction("Обновить", { if (progress != ProgressState.Loading) onRetry() })
        }
        when {
            progress is ProgressState.Error && tiles.isEmpty() -> TvMessage(progress.description, onRetry = onRetry)
            (progress == ProgressState.Init || progress == ProgressState.Loading) && tiles.isEmpty() ->
                TvMessage("Загружаем архив автора", loading = true)
            else -> {
                if (progress is ProgressState.Error) TvMessage(progress.description, onRetry = onRetry)
                if (tiles.isEmpty()) TvMeta("На загруженных страницах видео пока нет")
                TvGrid(tiles, {
                    openedLive = false
                    onOpen(it)
                }, Modifier.weight(1f), footer = {
                    if (hasMore || loadingPage || pageError != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            pageError?.let { TvMeta(it) }
                            val label = when {
                                loadingPage -> "Загружаем старые публикации…"
                                pageError != null -> "Повторить загрузку"
                                else -> "Загрузить более старые"
                            }
                            TvAction(label, {
                                if (!loadingPage) {
                                    if (pageError != null) onRetryPage() else onLoadMore()
                                }
                            })
                        }
                    }
                })
            }
        }
    }
}

@Composable
internal fun TvPageHeader(title: String, onBack: () -> Unit, focusBack: Boolean = true, actions: @Composable () -> Unit = {}) {
    val initialFocus = if (focusBack) rememberTvInitialFocus() else null
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TvAction("Назад", onBack, if (initialFocus != null) Modifier.focusRequester(initialFocus) else Modifier)
        Box(Modifier.weight(1f)) { TvHeading(title) }
        actions()
    }
}

@Composable
internal fun TvSearch(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val name = "Поиск по названию"
    var open by rememberSaveable { mutableStateOf(false) }
    TvAction(query.ifBlank { name }, { open = true }, modifier)
    if (open) {
        TvPanel(name, { open = false }, focusClose = false) {
            TvSearchFields(query, emptyList()) {
                open = false
                onChange(it)
            }
        }
    }
}

@Composable
private fun TvSearchFields(query: String, recentQueries: List<String>, onSubmit: (String) -> Unit) {
    var draft by rememberSaveable { mutableStateOf(query) }
    val initialFocus = rememberTvInitialFocus()
    val textFocus = remember { FocusRequester() }
    val fieldFocus = if (recentQueries.isEmpty()) initialFocus else textFocus
    val submitFocus = remember { FocusRequester() }
    val recentFocus = remember(recentQueries, initialFocus) {
        List(recentQueries.size) { index -> if (index == 0) initialFocus else FocusRequester() }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val submit: (String) -> Unit = { value ->
        keyboard?.hide()
        onSubmit(value.trim())
    }
    OutlinedTextField(
        value = draft, onValueChange = { draft = it },
        modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus).focusProperties {
            down = submitFocus
        }.onPreviewKeyEvent {
            if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (it.key) {
                Key.DirectionDown -> {
                    submitFocus.requestFocus()
                    true
                }
                Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                else -> false
            }
        },
        singleLine = true, placeholder = { TvMeta("Название ролика") }, shape = TvDesign.shape,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit(draft) }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = TvDesign.text, unfocusedBorderColor = TvDesign.raised,
            focusedTextColor = TvDesign.text, unfocusedTextColor = TvDesign.text,
            focusedContainerColor = TvDesign.surface, unfocusedContainerColor = TvDesign.surface,
            cursorColor = TvDesign.accent,
        ),
    )
    TvAction(
        "Найти", { submit(draft) },
        Modifier.focusRequester(submitFocus).focusProperties {
            up = fieldFocus
            down = recentFocus.firstOrNull() ?: FocusRequester.Default
        },
        selected = true,
    )
    if (recentQueries.isNotEmpty()) {
        TvSection("Недавние запросы")
        recentQueries.forEachIndexed { index, recent ->
            TvAction(
                recent, { submit(recent) },
                Modifier.fillMaxWidth().focusRequester(recentFocus[index]).focusProperties {
                    up = recentFocus.getOrNull(index - 1) ?: submitFocus
                    down = recentFocus.getOrNull(index + 1) ?: FocusRequester.Cancel
                },
            )
        }
    }
}

@Composable
internal fun TvPostScreen(component: PostComponent, selectedVideoId: String, onBack: () -> Unit) {
    val state by component.viewStates.subscribeAsState()
    val videos = state.post.data.filterIsInstance<Content.OkVideo>()
    val video = videos.firstOrNull { it.id == selectedVideoId }
    var publication by rememberSaveable { mutableStateOf(false) }
    BackHandlerEffect(enabled = publication) { publication = false }
    if (publication) {
        AppTheme(true) { PostScreen(component) }
        return
    }
    TvDetailsContent(
        tile = video?.let { PostVideo(state.post, it, videos.indexOf(it), videos.size).tile },
        description = state.post.videoDescription().orEmpty(),
        progress = state.progressProgressState,
        onBack = onBack,
        onPlay = { video?.let { component.onVideoItemClicked(state.post.id, it) } },
        onPublication = { publication = true },
        onRetry = component::onRepeatClicked,
    )
}

@Composable
internal fun TvDetailsContent(
    tile: VideoTile?,
    description: String,
    progress: PostViewState.ProgressState,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onPublication: () -> Unit,
    onRetry: () -> Unit,
) {
    TvPage {
        TvPageHeader("Видео", onBack, focusBack = tile == null)
        if (tile == null) {
            when (progress) {
                PostViewState.ProgressState.Init, PostViewState.ProgressState.Loading -> TvMessage("Загружаем публикацию", loading = true)
                is PostViewState.ProgressState.Error -> TvMessage(progress.description, onRetry = onRetry)
                PostViewState.ProgressState.Loaded -> TvMessage("Это видео недоступно в публикации")
            }
            TvAction("Открыть публикацию", onPublication)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                Box(Modifier.weight(1.12f)) { TvCover(tile, Modifier.fillMaxWidth()) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    androidx.compose.material3.Text(tile.title, color = TvDesign.text,
                        style = MaterialTheme.typography.headlineLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TvMeta(tile.subtitle)
                    if (description.isNotBlank()) {
                        androidx.compose.material3.Text(description, color = TvDesign.muted, fontSize = 16.sp,
                            lineHeight = 22.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    val playFocus = rememberTvInitialFocus()
                    TvAction("Смотреть", onPlay, Modifier.focusRequester(playFocus), selected = true)
                    TvAction("Публикация и комментарии", onPublication)
                    if (progress is PostViewState.ProgressState.Error) {
                        TvMessage(progress.description, onRetry = onRetry)
                    }
                }
            }
        }
    }
}
