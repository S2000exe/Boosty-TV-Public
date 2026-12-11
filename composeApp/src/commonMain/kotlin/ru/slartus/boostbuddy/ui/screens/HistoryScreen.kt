package ru.slartus.boostbuddy.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.seiko.imageloader.rememberImagePainter
import ru.slartus.boostbuddy.components.history.CatalogSort
import ru.slartus.boostbuddy.components.history.HistoryComponent
import ru.slartus.boostbuddy.components.history.HistoryState
import ru.slartus.boostbuddy.components.history.LibraryTab
import ru.slartus.boostbuddy.components.history.WatchFilter
import ru.slartus.boostbuddy.data.history.LibraryVideo
import ru.slartus.boostbuddy.data.history.PlaybackEntry
import ru.slartus.boostbuddy.ui.common.isTvPlatform
import ru.slartus.boostbuddy.ui.common.rememberTvInitialFocus
import ru.slartus.boostbuddy.ui.common.tvFocusHighlight
import ru.slartus.boostbuddy.utils.dateTimeFromUnix
import ru.slartus.boostbuddy.utils.toHumanString
import ru.slartus.boostbuddy.ui.tv.TvLibraryContent
import ru.slartus.boostbuddy.ui.tv.TvLibraryActions

@Composable
internal fun HistoryScreen(component: HistoryComponent) {
    val state by component.viewStates.subscribeAsState()
    if (isTvPlatform()) {
        TvLibraryContent(state, TvLibraryActions(
            onBack = component.onBack,
            onTab = component::showTab,
            onSearch = component::search,
            onAuthor = component::filterByAuthor,
            onWatched = component::filterByWatchState,
            onSort = component::sortBy,
            onRetry = component::retry,
            onMore = component::loadMore,
            onRefreshCatalog = component::refreshCatalog,
            onOpen = component::open,
            onFavorite = component::toggleFavorite,
            onRemove = { component.removeEntry(it.key) },
            onSetHidden = { entry, hidden -> component.setContinueWatchingHidden(entry.key, hidden) },
            onClear = component::clearHistory,
        ))
        return
    }
    val entries = remember(state) { state.videos }
    val watched = remember(state.entries) { state.entries.associateBy { it.key } }
    val saved = remember(state.favorites) { state.favorites.map { it.video.key }.toSet() }
    val focusKey = component.selectedKey?.takeIf { key -> entries.any { it.key == key } }
    val listState = rememberLazyListState()
    val backFocus = rememberTvInitialFocus()
    val cardFocus = remember { FocusRequester() }
    val isTv = isTvPlatform()
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(focusKey) {
        if (isTv && focusKey != null) {
            val index = entries.indexOfFirst { it.key == focusKey }
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) listState.scrollToItem(index)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 40.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            LibraryButton("Назад", component.onBack, Modifier.focusRequester(backFocus))
            LibraryTab.entries.filterNot { it == LibraryTab.ContinueWatching }.forEach { tab ->
                val label = when (tab) {
                    LibraryTab.Catalog -> "Видео"
                    LibraryTab.History, LibraryTab.ContinueWatching -> "Продолжить просмотр"
                    LibraryTab.Favorites -> "Избранное"
                }
                if (state.tab == tab) {
                    Button(
                        onClick = { component.showTab(tab) },
                        modifier = Modifier.tvFocusHighlight(ButtonDefaults.shape),
                    ) { Text(label) }
                } else {
                    LibraryButton(label, { component.showTab(tab) })
                }
            }
            if (state.tab == LibraryTab.History && state.entries.isNotEmpty()) {
                LibraryButton("Очистить историю", { confirmClear = true })
            }
        }
        if (state.tab == LibraryTab.Catalog) CatalogControls(state, component)
        state.message?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error)
            if (entries.isEmpty() && state.catalogMessage == null) {
                LibraryButton("Повторить", component::reload)
            }
        }
        if (state.loading || state.opening || (state.tab == LibraryTab.Catalog && state.catalogLoading)) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else if (entries.isEmpty() && state.message == null) {
            Text(
                when (state.tab) {
                    LibraryTab.Catalog -> "Видео не найдены"
                    LibraryTab.History, LibraryTab.ContinueWatching -> "История просмотров пока пуста"
                    LibraryTab.Favorites -> "Добавь видео в избранное из видеотеки или истории"
                }
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(entries, key = { it.key.storageKey }) { entry ->
                val restoreFocus = isTv && entry.key == focusKey
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LibraryCard(
                        entry = entry,
                        watched = watched[entry.key],
                        showPosition = state.tab != LibraryTab.ContinueWatching,
                        modifier = Modifier.weight(1f)
                            .then(if (restoreFocus) Modifier.focusRequester(cardFocus) else Modifier),
                        onClick = { component.open(entry) },
                    )
                    Column {
                        LibraryButton(
                            if (entry.key in saved) "Из избранного" else "В избранное",
                            { component.toggleFavorite(entry) },
                        )
                        if (state.tab == LibraryTab.History) {
                            LibraryButton("Удалить запись", { component.removeEntry(entry.key) })
                        }
                    }
                }
                if (restoreFocus) LaunchedEffect(entry.key) { cardFocus.requestFocus() }
            }
            if (state.tab == LibraryTab.Catalog && state.hasMore && !state.catalogLoading) {
                item("more") { LibraryButton("Загрузить ещё", component::loadMore) }
            }
        }
    }

    if (confirmClear) {
        val cancelFocus = rememberTvInitialFocus()
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Очистить историю просмотров?") },
            text = { Text("Позиции просмотра этого аккаунта будут удалены. Избранное сохранится.") },
            dismissButton = { LibraryButton("Отмена", { confirmClear = false }, Modifier.focusRequester(cancelFocus)) },
            confirmButton = {
                LibraryButton("Очистить", {
                    confirmClear = false
                    component.clearHistory()
                })
            },
        )
    }
}

@Composable
private fun CatalogControls(state: HistoryState, component: HistoryComponent) {
    val authors = remember(state.catalog) { state.catalog.map { it.key.creatorId }.distinct().sorted() }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = state.query,
            onValueChange = component::search,
            label = { Text("Поиск по названию") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        LibraryMenu(
            label = state.author ?: "Все авторы",
            options = listOf(null to "Все авторы") + authors.map { it to it },
            select = component::filterByAuthor,
        )
        val watchOptions = listOf(WatchFilter.All to "Все видео", WatchFilter.Watched to "Просмотренные", WatchFilter.Unwatched to "Непросмотренные")
        LibraryMenu(watchOptions.first { it.first == state.watchFilter }.second, watchOptions, component::filterByWatchState)
        val sortOptions = listOf(CatalogSort.Newest to "Сначала новые", CatalogSort.Oldest to "Сначала старые", CatalogSort.RecentlyWatched to "Недавно просмотренные")
        LibraryMenu(sortOptions.first { it.first == state.sort }.second, sortOptions, component::sortBy)
    }
    state.catalogMessage?.let { message ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(message, color = MaterialTheme.colorScheme.error)
            LibraryButton("Повторить", component::loadMore)
        }
    }
}

@Composable
private fun <T> LibraryMenu(label: String, options: List<Pair<T, String>>, select: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        LibraryButton(label, { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, title) ->
                DropdownMenuItem(text = { Text(title) }, onClick = {
                    expanded = false
                    select(value)
                })
            }
        }
    }
}

@Composable
private fun LibraryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, modifier = modifier.tvFocusHighlight(ButtonDefaults.textShape)) { Text(text) }
}

@Composable
private fun LibraryCard(
    entry: LibraryVideo,
    watched: PlaybackEntry?,
    showPosition: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Card(onClick = onClick, modifier = modifier.tvFocusHighlight(CardDefaults.shape)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            entry.thumbnail?.let {
                Image(
                    painter = rememberImagePainter(it),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(144.dp, 81.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val status = when {
                    watched?.completed == true -> "Просмотрено"
                    showPosition && watched != null && watched.positionMs > 0 -> "С ${formatPosition(watched.positionMs)}"
                    else -> null
                }
                val date = when {
                    entry.createdAt > 0 -> dateTimeFromUnix(entry.createdAt).date.toHumanString()
                    showPosition && watched != null -> dateTimeFromUnix(watched.lastWatchedAt / 1000).toHumanString()
                    else -> null
                }
                Text(
                    listOfNotNull(entry.key.creatorId, date, status).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (watched != null && watched.durationMs > 0 && !watched.completed) {
                    LinearProgressIndicator(
                        progress = { (watched.positionMs.toDouble() / watched.durationMs).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

private fun formatPosition(positionMs: Long): String {
    val totalSeconds = positionMs / 1000
    val minutes = totalSeconds / 60
    val seconds = (totalSeconds % 60).toString().padStart(2, '0')
    return "$minutes:$seconds"
}
