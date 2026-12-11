package ru.slartus.boostbuddy.navigation

import ru.slartus.boostbuddy.data.repositories.models.Content
import ru.slartus.boostbuddy.data.repositories.models.PlayerUrl
import ru.slartus.boostbuddy.data.repositories.models.Post

sealed interface Screen

object NavigationTree {
    data object Main : Screen
    data object Subscriptions : Screen
    data object Favorites : Screen
    data object PlaybackHistory : Screen
    data object ContinueWatching : Screen
    data object VideoCatalog : Screen
    class Blog(val blog: ru.slartus.boostbuddy.data.repositories.Blog) : Screen
    class BlogPost(val post: Post, val selectedVideoId: String? = null) :
        Screen

    class Video(
        val blogUrl: String,
        val postId: String,
        val postData: Content.OkVideo,
        val playerUrl: PlayerUrl
    ) : Screen

    data object AppSettings : Screen
    data object SupportAuthor : Screen

    data object Logout : Screen
    class Qr(val title: String, val url: String) : Screen
    class VideoType(
        val blogUrl: String,
        val postId: String,
        val postData: Content.OkVideo,
    ) : Screen

    class LiveStream(
        val blogUrl: String,
        val streamId: String,
        val postData: Content.OkVideo,
        val startedAtSeconds: Long?,
    ) : Screen


    class Filter(
        val filter: ru.slartus.boostbuddy.components.filter.Filter,
        val onFilter: (filter: ru.slartus.boostbuddy.components.filter.Filter) -> Unit,
    ) : Screen
}
