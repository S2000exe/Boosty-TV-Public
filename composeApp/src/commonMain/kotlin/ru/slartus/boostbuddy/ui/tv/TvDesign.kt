package ru.slartus.boostbuddy.ui.tv

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import ru.slartus.boostbuddy.ui.theme.LocalThemeIsDark
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.seiko.imageloader.rememberImagePainter

internal object TvDesign {
    val wideSearchBreakpoint = 740.dp
    val background: Color
        @Composable get() = if (LocalThemeIsDark.current.value) Color(0xFF09090B) else Color(0xFFFFFAFB)
    val surface: Color
        @Composable get() = if (LocalThemeIsDark.current.value) Color(0xFF18181C) else Color(0xFFFFF3F6)
    val raised: Color
        @Composable get() = if (LocalThemeIsDark.current.value) Color(0xFF303035) else Color(0xFFF1DDE3)
    val text: Color
        @Composable get() = if (LocalThemeIsDark.current.value) Color(0xFFFFFAFB) else Color(0xFF291720)
    val muted: Color
        @Composable get() = if (LocalThemeIsDark.current.value) Color(0xFFC8C5CB) else Color(0xFF62505A)
    val accent = Color(0xFFCE203D)
    val onAccent = Color(0xFFFFFFFF)
    val error: Color
        @Composable get() = if (LocalThemeIsDark.current.value) Color(0xFFFFADB6) else Color(0xFF990E28)
    val hairline: Color
        @Composable get() = if (LocalThemeIsDark.current.value) Color(0x2BFFFFFF) else Color(0x33291720)
    val shape = RoundedCornerShape(20.dp)
    val panel = RoundedCornerShape(26.dp)
    val pill = CircleShape

}

internal data class VideoTile(
    val key: String,
    val title: String,
    val subtitle: String,
    val imageUrl: String? = null,
    val progress: Float? = null,
    val author: Boolean = false,
)

@Composable
internal expect fun TvSurface(
    onClick: () -> Unit,
    modifier: Modifier,
    selected: Boolean,
    scaleOnFocus: Float,
    pill: Boolean = false,
    content: @Composable () -> Unit,
)

@Composable
internal fun TvPage(content: @Composable ColumnScope.() -> Unit) {
    val dark = LocalThemeIsDark.current.value
    val background = TvDesign.background
    Column(
        modifier = Modifier.fillMaxSize()
            .drawWithCache {
                val backdrop = Brush.radialGradient(
                    0f to if (dark) Color(0xFF3D111E) else Color(0xFFF7D6E1),
                    .56f to if (dark) Color(0xFF160D14) else Color(0xFFFFF0F4),
                    1f to background,
                    center = Offset.Zero, radius = (size.width * .82f).coerceAtLeast(1f),
                )
                onDrawBehind { drawRect(backdrop) }
            }
            .padding(start = 48.dp, top = 27.dp, end = 48.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

@Composable
internal fun TvHeading(text: String) {
    Text(text, color = TvDesign.text, fontFamily = FontFamily.SansSerif,
        fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.7).sp, maxLines = 1,
        overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun TvSection(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = TvDesign.text, fontFamily = FontFamily.SansSerif,
        fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun TvMeta(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = TvDesign.muted, fontSize = 13.sp, lineHeight = 18.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun TvAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    icon: ImageVector? = null,
) {
    val color = if (selected) TvDesign.onAccent else TvDesign.text
    TvSurface(onClick, modifier.heightIn(min = 48.dp), selected, 1.025f, pill = true) {
        Row(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let { Icon(it, contentDescription = null, tint = color, modifier = Modifier.size(18.dp)) }
            Text(text, color = color, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun TvMessage(text: String, loading: Boolean = false, onRetry: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 12.dp)) {
        if (loading) CircularProgressIndicator(Modifier.size(26.dp), color = TvDesign.accent, strokeWidth = 3.dp)
        Text(text, color = if (onRetry != null) TvDesign.error else TvDesign.muted,
            fontSize = 17.sp, lineHeight = 24.sp)
        onRetry?.let { TvAction("Повторить", it) }
    }
}

private val coverColors = listOf(
    0xFF652133L to 0xFF241019L,
    0xFF3E3539L to 0xFF17151A,
    0xFF4D252EL to 0xFF201218L,
    0xFF56464AL to 0xFF211C21L,
)

@Composable
internal fun TvCover(tile: VideoTile, modifier: Modifier = Modifier) {
    val palette = coverColors[(tile.key.hashCode() and Int.MAX_VALUE) % coverColors.size]
    Box(modifier.aspectRatio(16f / 9f).background(
        Brush.linearGradient(listOf(Color(palette.first), Color(palette.second))),
    ), contentAlignment = Alignment.Center) {
        if (!tile.imageUrl.isNullOrBlank()) {
            Image(painter = rememberImagePainter(tile.imageUrl), contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else if (tile.author) {
            Text(tile.title.take(1).uppercase(), color = TvDesign.text, fontSize = 36.sp,
                fontWeight = FontWeight.SemiBold)
        } else {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(42.dp), tint = TvDesign.text.copy(alpha = .76f))
        }
        tile.progress?.let {
            LinearProgressIndicator(progress = { it.coerceIn(0f, 1f) },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                color = TvDesign.accent, trackColor = TvDesign.surface.copy(alpha = .72f))
        }
    }
}

@Composable
private fun TileCard(tile: VideoTile, onClick: () -> Unit, modifier: Modifier) {
    TvSurface(onClick, modifier.testTag("tv-tile-${tile.key}"), selected = false, scaleOnFocus = 1.04f) {
        Column {
            TvCover(tile, Modifier.fillMaxWidth())
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(tile.title, color = TvDesign.text, fontSize = 16.sp, lineHeight = 22.sp,
                    minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                TvMeta(tile.subtitle)
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvShelf(tiles: List<VideoTile>, onOpen: (VideoTile) -> Unit, restoreKey: String? = null) {
    val listState = rememberLazyListState()
    var restored by remember(restoreKey) { mutableStateOf(false) }
    val restoreIndex = tiles.indexOfFirst { it.key == restoreKey }
    LaunchedEffect(restoreIndex) {
        if (!restored && restoreIndex >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == restoreIndex }) {
            listState.scrollToItem(restoreIndex)
        }
    }
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth().focusRestorer(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(start = 5.dp, end = 5.dp, top = 5.dp, bottom = 7.dp),
    ) {
        items(tiles, key = { it.key }) { tile ->
            val requester = remember { FocusRequester() }
            TileCard(tile, { onOpen(tile) }, Modifier.width(208.dp).focusRequester(requester))
            if (!restored && restoreKey == tile.key) {
                LaunchedEffect(tile.key) { restored = requester.requestFocus() }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvGrid(
    tiles: List<VideoTile>,
    onOpen: (VideoTile) -> Unit,
    modifier: Modifier = Modifier,
    onFocused: (VideoTile) -> Unit = {},
    footer: (@Composable () -> Unit)? = null,
) {
    var returningKey by rememberSaveable { mutableStateOf<String?>(null) }
    val restoreKey = remember { returningKey }
    var restored by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 840.dp) 4 else 3
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize().focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            contentPadding = PaddingValues(start = 5.dp, end = 5.dp, top = 5.dp, bottom = 28.dp),
        ) {
            items(tiles, key = { it.key }) { tile ->
                val requester = remember { FocusRequester() }
                TileCard(tile, { returningKey = tile.key; onOpen(tile) },
                    Modifier.fillMaxWidth().focusRequester(requester)
                        .onFocusChanged { if (it.isFocused) onFocused(tile) })
                if (!restored && restoreKey == tile.key) {
                    LaunchedEffect(tile.key) { restored = requester.requestFocus() }
                }
            }
            if (footer != null) item(key = "tv-grid-footer", span = { GridItemSpan(maxLineSpan) }) { footer() }
        }
    }
}
