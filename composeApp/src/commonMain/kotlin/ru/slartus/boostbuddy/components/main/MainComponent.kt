package ru.slartus.boostbuddy.components.main

import androidx.compose.runtime.Stable
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.bringToFront
import com.arkivanov.essenty.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource
import ru.slartus.boostbuddy.components.common.ProgressState
import ru.slartus.boostbuddy.components.BaseComponent
import ru.slartus.boostbuddy.components.feed.FeedComponent
import ru.slartus.boostbuddy.components.feed.FeedComponentImpl
import ru.slartus.boostbuddy.components.feed.FeedPostItem
import ru.slartus.boostbuddy.components.filter.Filter
import ru.slartus.boostbuddy.components.history.HistoryComponent
import ru.slartus.boostbuddy.components.history.LibraryTab
import ru.slartus.boostbuddy.components.subscribes.SubscribesComponent
import ru.slartus.boostbuddy.components.subscribes.SubscribesComponentImpl
import ru.slartus.boostbuddy.components.top_bar.TopBarComponent
import ru.slartus.boostbuddy.components.top_bar.TopBarComponentImpl
import ru.slartus.boostbuddy.data.Inject
import ru.slartus.boostbuddy.data.history.PlaybackKey
import ru.slartus.boostbuddy.data.repositories.SettingsRepository
import ru.slartus.boostbuddy.data.repositories.models.Content
import ru.slartus.boostbuddy.data.repositories.models.PlayerUrl
import ru.slartus.boostbuddy.data.repositories.models.Post
import ru.slartus.boostbuddy.navigation.NavigationRouter
import ru.slartus.boostbuddy.navigation.NavigationTree
import ru.slartus.boostbuddy.navigation.navigateTo

@Stable
interface MainComponent : LifecycleOwner {
    val feedComponent: FeedComponent
    val subscribesComponent: SubscribesComponent
    val continueWatchingComponent: HistoryComponent

    val recentHomeSearches: Flow<List<String>>
    fun onHomeSearch(query: String)
    fun refreshHome()
    fun refreshHomeIfStale()

    val topBarComponent: TopBarComponent
    fun onNavigationItemClick(item: MainViewNavigationItem)
    fun onPlaybackHistoryClick()
    fun onVideoCatalogClick()

}

internal class MainComponentImpl(
    componentContext: ComponentContext,
    onPlay: (PlaybackKey, Post, Content.OkVideo, PlayerUrl) -> Unit,
) : BaseComponent<Unit, Unit>(
    componentContext,
    Unit
), MainComponent {
    private val navigation = StackNavigation<Config>()
    private val router by Inject.lazy<NavigationRouter>()
    private val settings by Inject.lazy<SettingsRepository>()
    private var lastHomeRefresh = TimeSource.Monotonic.markNow()
    override val recentHomeSearches: Flow<List<String>> get() = settings.recentHomeSearches
    override val feedComponent: FeedComponent = feedComponent(componentContext)
    override val subscribesComponent: SubscribesComponent = subscribesComponent(componentContext)
    override val continueWatchingComponent: HistoryComponent by lazy {
        HistoryComponent(componentContext, LibraryTab.ContinueWatching, onPlay, onBack = {})
    }

    override val topBarComponent: TopBarComponent = TopBarComponentImpl(
        componentContext,
        filter = feedComponent.filter,
        onRefresh = ::refresh,
        onFilter = ::onFilter,
        onSearchQuery = ::onSearchQuery,
    )

    private fun feedComponent(componentContext: ComponentContext): FeedComponent =
        FeedComponentImpl(componentContext)

    private fun subscribesComponent(componentContext: ComponentContext): SubscribesComponent =
        SubscribesComponentImpl(componentContext)

    override fun onNavigationItemClick(item: MainViewNavigationItem) {
        val config = when (item) {
            MainViewNavigationItem.Feed -> Config.Feed
            MainViewNavigationItem.Subscribes -> Config.Subscribes
        }
        navigation.bringToFront(config)
    }

    override fun onPlaybackHistoryClick() {
        router.navigateTo(NavigationTree.PlaybackHistory)
    }

    override fun onVideoCatalogClick() {
        router.navigateTo(NavigationTree.VideoCatalog)
    }

    override fun onHomeSearch(query: String) {
        val normalized = query.trim().replace(Regex("\\s+"), " ")
        if (normalized.isNotEmpty()) scope.launch { settings.rememberHomeSearch(normalized) }
        feedComponent.search(normalized)
        if (normalized.isEmpty()) lastHomeRefresh = TimeSource.Monotonic.markNow()
    }

    override fun refreshHome() {
        lastHomeRefresh = TimeSource.Monotonic.markNow()
        feedComponent.refresh()
    }

    override fun refreshHomeIfStale() {
        val state = feedComponent.viewStates.value
        if (lastHomeRefresh.elapsedNow() < HOME_REFRESH_INTERVAL || !settings.hasLocalSession ||
            state.searchQuery.isNotEmpty() || state.isRefreshing || state.progressState == ProgressState.Loading ||
            state.items.any { it == FeedPostItem.LoadingItem }
        ) return

        lastHomeRefresh = TimeSource.Monotonic.markNow()
        // Preserve loaded tiles when a background request fails.
        if (state.progressState == ProgressState.Loaded) feedComponent.onPullToRefresh()
        else feedComponent.refresh()
    }

    private fun refresh() {
        feedComponent.refresh()
        subscribesComponent.refresh()
    }

    private fun onFilter(filter: Filter) {
        feedComponent.filter(filter)
    }

    private fun onSearchQuery(query: String) {
        feedComponent.search(query)
    }

    @Serializable
    private sealed interface Config {
        @Serializable
        data object Subscribes : Config

        @Serializable
        data object Feed : Config
    }
}

private val HOME_REFRESH_INTERVAL = 10.minutes
