package ru.slartus.boostbuddy.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import ru.slartus.boostbuddy.data.repositories.models.LiveChatMessage
import ru.slartus.boostbuddy.ui.common.rememberTvInitialFocus
import ru.slartus.boostbuddy.ui.common.tvFocusHighlight
import kotlin.coroutines.coroutineContext

@Composable
internal fun TvLiveChat(
    load: suspend () -> Result<List<LiveChatMessage>>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var messages by remember { mutableStateOf<List<LiveChatMessage>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val fetch by rememberUpdatedState(load)
    LaunchedEffect(retry) {
        failed = false
        while (true) {
            val result = fetch()
            coroutineContext.ensureActive()
            failed = result.isFailure
            result.getOrNull()?.let { messages = it }
            delay(if (failed) 30_000L else 8_000L)
        }
    }
    val closeFocus = rememberTvInitialFocus()
    Column(
        modifier.background(TvDesign.surface).padding(horizontal = 24.dp, vertical = 27.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TvSection("Чат эфира")
        TvAction("Закрыть чат", onClose, Modifier.focusRequester(closeFocus))
        val current = messages
        when {
            failed -> {
                TvMeta("Не удалось обновить чат")
                TvAction("Повторить загрузку чата", { retry++ })
            }
            current == null -> TvMessage("Загружаем сообщения…", loading = true)
            current.isEmpty() -> TvMeta("Сообщений пока нет")
        }
        if (!current.isNullOrEmpty()) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                reverseLayout = true,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(current.asReversed()) { message ->
                    Column(
                        Modifier.fillMaxWidth().tvFocusHighlight(TvDesign.shape)
                            .semantics(mergeDescendants = true) { }
                            .focusable().padding(8.dp),
                    ) {
                        message.author?.takeIf { it.isNotBlank() }?.let { TvMeta(it) }
                        Text(message.text, color = TvDesign.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
