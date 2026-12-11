package ru.slartus.boostbuddy.components.feed

import androidx.compose.runtime.Immutable
import com.arkivanov.decompose.ComponentContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import ru.slartus.boostbuddy.components.BaseComponent
import ru.slartus.boostbuddy.components.common.ProgressState
import ru.slartus.boostbuddy.data.Inject
import ru.slartus.boostbuddy.data.repositories.Blog
import ru.slartus.boostbuddy.data.repositories.Owner
import ru.slartus.boostbuddy.data.repositories.PostRepository
import ru.slartus.boostbuddy.data.repositories.SettingsRepository
import ru.slartus.boostbuddy.data.repositories.models.Content
import ru.slartus.boostbuddy.data.repositories.models.Extra
import ru.slartus.boostbuddy.data.repositories.models.Poll
import ru.slartus.boostbuddy.data.repositories.models.PollOption
import ru.slartus.boostbuddy.data.repositories.models.Post
import ru.slartus.boostbuddy.data.repositories.models.Posts
import ru.slartus.boostbuddy.navigation.NavigationRouter
import ru.slartus.boostbuddy.navigation.NavigationTree
import ru.slartus.boostbuddy.navigation.navigateTo
import ru.slartus.boostbuddy.utils.messageOrThrow
import ru.slartus.boostbuddy.utils.unauthorizedError

@Immutable
sealed class FeedPostItem(val key: String, val contentType: String) {
    data class PostItem(val post: Post) : FeedPostItem(post.id, "post")
    data object LoadingItem : FeedPostItem("loading", "loading")
    data class ErrorItem(val description: String) : FeedPostItem("error", "error")
}

abstract class PostsFeedComponent<State : Any, Action>(
    componentContext: ComponentContext,
    initState: State,
) : BaseComponent<State, Action>(
    componentContext,
    initState
) {
    private val navigationRouter by Inject.lazy<NavigationRouter>()
    private val settingsRepository by Inject.lazy<SettingsRepository>()
    private val postRepository by Inject.lazy<PostRepository>()
    private var pageJob: Job? = null

    protected abstract val extra: Extra?
    protected abstract val viewStateItems: List<FeedPostItem>

    protected fun subscribeToken() {
        scope.launch {
            settingsRepository.tokenFlow.collect { token ->
                tokenChanged(token)
            }
        }
    }

    protected open fun tokenChanged(token: String?) {
        if (token != null) refreshPage()
        else pageJob?.cancel()
    }

    protected abstract suspend fun fetch(offset: String?): Result<Posts>

    protected abstract fun onProgressStateChanged(progressState: ProgressState)

    protected abstract fun onNewItems(
        items: ImmutableList<FeedPostItem>,
        extra: Extra?
    )

    protected open fun onIsRefreshingChanged(isRefreshing: Boolean) = Unit

    private fun refreshPage(quiet: Boolean = false, requireSession: Boolean = false) {
        val previous = pageJob
        pageJob = scope.launch {
            previous?.cancelAndJoin()
            if (requireSession) settingsRepository.getAccessToken() ?: unauthorizedError()
            onIsRefreshingChanged(quiet)
            if (!quiet) onProgressStateChanged(ProgressState.Loading)
            try {
                val response = fetch(null)
                ensureActive()
                val data = response.getOrNull()
                if (data != null) {
                    onNewItems(data.items.map { FeedPostItem.PostItem(it) }.toImmutableList(), data.extra)
                    onProgressStateChanged(ProgressState.Loaded)
                } else {
                    onNewItems(viewStateItems.filterIsInstance<FeedPostItem.PostItem>().toImmutableList(), extra)
                    if (!quiet) {
                        val error = response.exceptionOrNull()?.messageOrThrow() ?: "Ошибка загрузки"
                        onProgressStateChanged(ProgressState.Error(error))
                    }
                }
            } finally {
                if (quiet) onIsRefreshingChanged(false)
            }
        }
    }

    protected fun fetchNext() {
        if (pageJob?.isActive == true) return
        val cursor = extra?.takeUnless { it.isLast || it.offset.isBlank() } ?: return
        pageJob = scope.launch {
            settingsRepository.getAccessToken() ?: unauthorizedError()
            onNewItems(viewStateItems.plusItem(FeedPostItem.LoadingItem), cursor)
            val response = fetch(cursor.offset)
            ensureActive()
            val data = response.getOrNull()
            if (data != null) {
                val items = viewStateItems.plusItems(data.items.map { FeedPostItem.PostItem(it) })
                onNewItems(items, data.extra?.takeUnless { !it.isLast && it.offset == cursor.offset })
                onProgressStateChanged(ProgressState.Loaded)
            } else {
                val error = response.exceptionOrNull()?.messageOrThrow() ?: "Ошибка загрузки"
                onNewItems(viewStateItems.plusItem(FeedPostItem.ErrorItem(error)), cursor)
            }
        }
    }

    fun onVideoItemClicked(post: Post, postData: Content.OkVideo) {
        navigationRouter.navigateTo(
            NavigationTree.VideoType(
                blogUrl = post.user.blogUrl,
                postId = post.id,
                postData = postData
            )
        )
    }

    fun refresh() {
        refreshPage(requireSession = true)
    }

    open fun onPullToRefresh() {
        refreshPage(quiet = true, requireSession = true)
    }

    fun onErrorItemClicked() {
        fetchNext()
    }

    fun onCommentsClicked(post: Post) {
        navigationRouter.navigateTo(NavigationTree.BlogPost(post))
    }

    private suspend fun refreshPoll(post: Post, pollId: Int) {
        val pollResponse = postRepository.getPoll(post.user.blogUrl, pollId)
        if (pollResponse.isSuccess) {
            val updatedPoll = pollResponse.getOrThrow()
            replacePoll(updatedPoll)
        }
    }

    fun onPollOptionClicked(post: Post, poll: Poll, pollOption: PollOption) {
        scope.launch {
            if (poll.isMultiple) {
                val newPoll = if (pollOption.id in poll.checked)
                    poll.copy(checked = poll.checked - pollOption.id)
                else
                    poll.copy(checked = poll.checked + pollOption.id)
                replacePoll(newPoll)
            } else {
                if (pollOption.id in poll.answer)
                    postRepository.deletePollVote(poll.id)
                else
                    postRepository.pollVote(poll.id, listOf(pollOption.id))

                refreshPoll(post, poll.id)
            }
        }
    }

    fun onVoteClicked(post: Post, poll: Poll) {
        scope.launch {
            postRepository.pollVote(poll.id, poll.checked.toList())

            refreshPoll(post, poll.id)
        }
    }

    fun onDeleteVoteClicked(post: Post, poll: Poll) {
        scope.launch {
            postRepository.deletePollVote(poll.id)

            refreshPoll(post, poll.id)
        }
    }

    fun onBlogClicked(post: Post) {
        navigationRouter.navigateTo(
            NavigationTree.Blog(
                Blog(
                    title = "",
                    blogUrl = post.user.blogUrl,
                    owner = Owner(
                        name = post.user.name,
                        avatarUrl = post.user.avatarUrl
                    )
                )
            )
        )
    }

    private fun replacePoll(newPoll: Poll) {
        onNewItems(viewStateItems.map { item ->
            if (item is FeedPostItem.PostItem && item.post.poll?.id == newPoll.id)
                item.copy(post = item.post.copy(poll = newPoll))
            else item
        }.toImmutableList(), extra)
    }

    companion object {
        private fun List<FeedPostItem>.plusItems(items: List<FeedPostItem>): ImmutableList<FeedPostItem> =
            dropLastWhile { it !is FeedPostItem.PostItem }
                .plus(items)
                .distinctBy { it.key }
                .toImmutableList()

        private fun List<FeedPostItem>.plusItem(item: FeedPostItem): ImmutableList<FeedPostItem> =
            dropLastWhile { it !is FeedPostItem.PostItem }
                .plus(item)
                .distinctBy { it.key }
                .toImmutableList()
    }
}