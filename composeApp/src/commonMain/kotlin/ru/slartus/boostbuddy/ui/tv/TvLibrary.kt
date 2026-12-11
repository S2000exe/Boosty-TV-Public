package ru.slartus.boostbuddy.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import ru.slartus.boostbuddy.components.history.CatalogSort
import ru.slartus.boostbuddy.components.history.HistoryState
import ru.slartus.boostbuddy.components.history.LibraryTab
import ru.slartus.boostbuddy.components.history.WatchFilter
import ru.slartus.boostbuddy.data.history.LibraryVideo
import ru.slartus.boostbuddy.data.history.PlaybackEntry
import ru.slartus.boostbuddy.data.repositories.models.videoDisplayTitle
import ru.slartus.boostbuddy.utils.dateTimeFromUnix
import ru.slartus.boostbuddy.utils.toHumanString

internal data class TvLibraryActions(
    val onBack: () -> Unit,
    val onTab: (LibraryTab) -> Unit = {},
    val onSearch: (String) -> Unit = {},
    val onAuthor: (String?) -> Unit = {},
    val onWatched: (WatchFilter) -> Unit = {},
    val onSort: (CatalogSort) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onMore: () -> Unit = {},
    val onRefreshCatalog: () -> Unit = {},
    val onOpen: (LibraryVideo) -> Unit = {},
    val onFavorite: (LibraryVideo) -> Unit = {},
    val onRemove: (LibraryVideo) -> Unit = {},
    val onSetHidden: (LibraryVideo, Boolean) -> Unit = { _, _ -> },
    val onClear: () -> Unit = {},
)

@Composable
internal fun TvLibraryContent(state: HistoryState, actions: TvLibraryActions) {
    val entries = remember(state) { state.videos }
    val watched = remember(state.entries) { state.entries.associateBy { it.key } }
    val saved = remember(state.favorites) { state.favorites.associateBy { it.video.key } }
    val catalog = remember(state.catalog) { state.catalog.associateBy { it.key } }
    val byKey = remember(entries) { entries.associateBy { it.key.storageKey } }
    var activeKey by rememberSaveable(state.tab) { mutableStateOf<String?>(null) }
    var clear by remember { mutableStateOf(false) }
    val current = activeKey?.let(byKey::get) ?: entries.firstOrNull()
    val currentPlayback = current?.let { watched[it.key] }
    val selectedTabFocus = remember { FocusRequester() }
    val tiles = remember(entries, watched, catalog, saved) {
        entries.map { entry ->
            val history = watched[entry.key]
            val metadata = catalog[entry.key] ?: saved[entry.key]?.video ?: entry
            VideoTile(
                key = entry.key.storageKey,
                title = videoDisplayTitle(metadata.title, entry.title),
                subtitle = libraryVideoStatus(entry, history, showPosition = state.tab != LibraryTab.ContinueWatching),
                imageUrl = metadata.thumbnail,
                progress = history?.tileProgress,
            )
        }
    }
    TvPage {
        TvPageHeader(if (state.tab == LibraryTab.ContinueWatching) "Продолжить просмотр" else "Мои видео", actions.onBack) {
            if (state.tab == LibraryTab.Catalog) TvAction("Обновить", actions.onRefreshCatalog)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            LibraryTab.entries.forEach { tab ->
                val title = when (tab) {
                    LibraryTab.Catalog -> "Видео"
                    LibraryTab.ContinueWatching -> "Продолжить"
                    LibraryTab.History -> "История"
                    LibraryTab.Favorites -> "Избранное"
                }
                val selected = state.tab == tab
                TvAction(title, { actions.onTab(tab) },
                    if (selected) Modifier.focusRequester(selectedTabFocus) else Modifier, selected = selected)
            }
            Box(Modifier.weight(1f))
            if (state.tab == LibraryTab.History && state.entries.isNotEmpty()) {
                TvAction("Очистить историю", { clear = true })
            }
        }
        if (state.tab == LibraryTab.Catalog) {
            TvCatalogFilters(state, actions)
        }
        if (current != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TvMeta(videoDisplayTitle(catalog[current.key]?.title, current.title), Modifier.weight(1f))
                TvAction(if (current.key in saved) "Из избранного" else "В избранное", { actions.onFavorite(current) })
                if (state.tab == LibraryTab.ContinueWatching) {
                    TvAction("Убрать из списка", {
                        selectedTabFocus.requestFocus()
                        actions.onSetHidden(current, true)
                    })
                }
                if (state.tab == LibraryTab.History && currentPlayback?.hiddenFromContinueWatching == true &&
                    currentPlayback.resumePositionMs > 0L
                ) {
                    TvAction("Вернуть в список", {
                        selectedTabFocus.requestFocus()
                        actions.onSetHidden(current, false)
                    })
                }
                if (state.tab == LibraryTab.History) TvAction("Удалить запись", { actions.onRemove(current) })
            }
        }
        state.message?.let { TvMessage(it, onRetry = actions.onRetry) }
        if (state.tab == LibraryTab.Catalog && state.catalogMessage != null) {
            TvMessage(state.catalogMessage, onRetry = actions.onMore)
        }
        when {
            state.loading || state.opening || state.tab == LibraryTab.Catalog && state.catalogLoading && entries.isEmpty() ->
                TvMeta("Загружаем видео")
            entries.isEmpty() && state.message == null && state.catalogMessage == null ->
                TvMeta(when (state.tab) {
                    LibraryTab.Catalog -> "На загруженных страницах видео не найдено"
                    LibraryTab.ContinueWatching -> "Недосмотренных видео пока нет"
                    LibraryTab.History -> "История пока пуста"
                    LibraryTab.Favorites -> "Сохрани ролик из видеотеки или истории"
                })
        }
        TvGrid(
            tiles, { tile -> byKey[tile.key]?.let(actions.onOpen) },
            modifier = Modifier.weight(1f),
            onFocused = { activeKey = it.key },
            footer = {
                if (state.tab == LibraryTab.Catalog && state.catalogLoading) TvMessage("Загружаем ещё", loading = true)
                else if (state.tab == LibraryTab.Catalog && state.hasMore) TvAction("Загрузить ещё", actions.onMore)
            },
        )
    }

    if (clear) {
        TvPanel("Очистить историю?", { clear = false }) {
            TvMeta("Позиции просмотра будут удалены. Избранное сохранится.")
            TvAction("Очистить", { clear = false; actions.onClear() })
        }
    }
}

@Composable
private fun TvCatalogFilters(state: HistoryState, actions: TvLibraryActions) {
    val authors = remember(state.catalog) { state.catalog.map { it.key.creatorId }.distinct().sorted() }
    val watched = listOf(WatchFilter.All to "Все видео", WatchFilter.Watched to "Просмотрены",
        WatchFilter.Unwatched to "Не просмотрены")
    val sort = listOf(CatalogSort.Newest to "Сначала новые", CatalogSort.Oldest to "Сначала старые",
        CatalogSort.RecentlyWatched to "Недавно смотрели")
    val menus: @Composable () -> Unit = {
        TvMenu(state.author ?: "Все авторы", listOf(null to "Все авторы") + authors.map { it to it }, actions.onAuthor)
        TvMenu(watched.first { it.first == state.watchFilter }.second, watched, actions.onWatched)
        TvMenu(sort.first { it.first == state.sort }.second, sort, actions.onSort)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < TvDesign.wideSearchBreakpoint) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TvSearch(state.query, actions.onSearch, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = { menus() })
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TvSearch(state.query, actions.onSearch, Modifier.weight(1f))
                menus()
            }
        }
    }
}

@Composable
private fun <T> TvMenu(label: String, options: List<Pair<T, String>>, select: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    TvAction(label, { expanded = true }, Modifier.widthIn(max = 168.dp))
    if (expanded) {
        TvPanel(label, { expanded = false }) {
            options.forEach { (value, title) ->
                TvAction(title, { expanded = false; select(value) }, Modifier.fillMaxWidth(), selected = title == label)
            }
        }
    }
}

internal val PlaybackEntry.tileProgress: Float?
    get() = if (durationMs > 0) (positionMs.toDouble() / durationMs).toFloat() else null

internal fun libraryVideoStatus(entry: LibraryVideo, playback: PlaybackEntry?, showPosition: Boolean = true): String {
    val metadata = when {
        playback?.completed == true -> "Просмотрено"
        showPosition && playback != null && playback.positionMs > 0L -> "С ${playback.positionMs / 60_000}:${(playback.positionMs / 1000 % 60).toString().padStart(2, '0')}"
        entry.createdAt > 0 -> dateTimeFromUnix(entry.createdAt).date.toHumanString()
        else -> null
    }
    return listOfNotNull(entry.key.creatorId, metadata).joinToString(" · ")
}
