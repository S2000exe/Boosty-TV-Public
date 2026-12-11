package ru.slartus.boostbuddy

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.TextureView
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arkivanov.decompose.value.MutableValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.slartus.boostbuddy.components.common.ProgressState
import ru.slartus.boostbuddy.components.auth.AuthComponent
import ru.slartus.boostbuddy.components.auth.AuthViewState
import ru.slartus.boostbuddy.components.history.HistoryState
import ru.slartus.boostbuddy.components.history.LibraryTab
import ru.slartus.boostbuddy.components.post.PostViewState
import ru.slartus.boostbuddy.components.settings.SettingsComponent
import ru.slartus.boostbuddy.components.settings.SettingsViewState
import ru.slartus.boostbuddy.components.video.PlaybackProblem
import ru.slartus.boostbuddy.components.video.VideoComponent
import ru.slartus.boostbuddy.components.video.VideoState
import ru.slartus.boostbuddy.components.video.VideoViewState
import ru.slartus.boostbuddy.data.history.LibraryVideo
import ru.slartus.boostbuddy.data.repositories.AppSettings
import ru.slartus.boostbuddy.data.history.PlaybackEntry
import ru.slartus.boostbuddy.data.history.PlaybackKey
import ru.slartus.boostbuddy.data.history.PlaybackSample
import ru.slartus.boostbuddy.data.repositories.models.LiveChatMessage
import ru.slartus.boostbuddy.data.repositories.models.Content
import ru.slartus.boostbuddy.data.repositories.models.PlayerUrl
import ru.slartus.boostbuddy.data.repositories.models.VideoQuality
import ru.slartus.boostbuddy.data.repositories.models.VideoScaleMode
import ru.slartus.boostbuddy.ui.common.LocalPlatformConfiguration
import ru.slartus.boostbuddy.ui.screens.VideoScreen
import ru.slartus.boostbuddy.ui.screens.AuthScreen
import ru.slartus.boostbuddy.ui.screens.SupportAuthorDialog
import ru.slartus.boostbuddy.ui.theme.AppTheme
import ru.slartus.boostbuddy.ui.tv.TvArchiveContent
import ru.slartus.boostbuddy.ui.tv.TvDetailsContent
import ru.slartus.boostbuddy.ui.tv.TvDesign
import ru.slartus.boostbuddy.ui.tv.TvSettingsPanel
import ru.slartus.boostbuddy.ui.tv.TvHomeContent
import ru.slartus.boostbuddy.ui.tv.TvLibraryActions
import ru.slartus.boostbuddy.ui.tv.TvLibraryContent
import ru.slartus.boostbuddy.ui.tv.TvLink
import ru.slartus.boostbuddy.ui.tv.TvSubscriptionsContent
import ru.slartus.boostbuddy.ui.tv.VideoTile
import ru.slartus.boostbuddy.utils.Platform
import ru.slartus.boostbuddy.utils.PlatformConfiguration
import ru.slartus.boostbuddy.components.blog.text

@RunWith(AndroidJUnit4::class)
class TvDesignDeviceTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val device = InstrumentationRegistry.getInstrumentation()
    private val noop: () -> Unit = {}
    private val page = mutableStateOf("home")
    private val selected = mutableStateOf<VideoTile?>(null)

    @Test
    fun navigateWithTheRemoteAndCaptureFullHdScreens() {
        val intent = Intent(device.targetContext, TvAppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = device.startActivitySync(intent) as TvAppActivity
        val output = activity.filesDir.resolve("tv-screenshots").apply { mkdirs() }
        val images = createCovers(activity.cacheDir)
        val titles = listOf("Тихий океан", "Монтаж большого выпуска", "Северный маршрут", "Камера и свет",
            "Цвет в ночной сцене", "Записки из экспедиции", "Разбор первого сезона", "Маленькое кино")
        val tiles = titles.mapIndexed { index, title ->
            VideoTile("fixture-$index", title, "Мастерская · ${18 - index}.10.2026", images[index])
        }
        val authors = listOf("Мастерская", "Северный свет", "Точка зрения", "В дороге").mapIndexed { index, title ->
            VideoTile("author-$index", title, "Видео автора", images[index + 4], author = true)
        }
        val file = File(activity.cacheDir, "tv-design-playback.mp4")
        device.context.assets.open("ci-playback.mp4").use { input -> file.outputStream().use { input.copyTo(it) } }
        val url = PlayerUrl(VideoQuality.Q480P, Uri.fromFile(file).toString())
        val higherQuality = url.copy(quality = VideoQuality.Q720P)
        val chosen = tiles[1]
        val video = Content.OkVideo(chosen.key, "fixture", chosen.title, listOf(url, higherQuality), chosen.imageUrl.orEmpty(), 0L)
        val player = FixturePlayer(video, url) { page.value = "details" }
        val records = tiles.take(5).mapIndexed { index, entry ->
            PlaybackEntry(PlaybackKey("fixture", "Мастерская", "post-$index", entry.key),
                entry.title, (index + 1) * 60_000L, 480_000L, 1_790_000_000_000L, index == 4)
        }
        val catalog = records.mapIndexed { index, record -> LibraryVideo(record.key, record.title, 0, images[index]) }
        val openTile: (VideoTile) -> Unit = { selected.value = it; page.value = "details" }

        device.runOnMainSync {
            activity.setContent {
                CompositionLocalProvider(LocalPlatformConfiguration provides PlatformConfiguration(activity, Platform.AndroidTV)) {
                    AppTheme(true) {
                        val holder = rememberSaveableStateHolder()
                        val route = page.value
                        BackHandler(enabled = route != "home") {
                            page.value = when (route) {
                                "player" -> "details"
                                "details" -> "archive"
                                "archive" -> "subscriptions"
                                else -> "home"
                            }
                        }
                        holder.SaveableStateProvider(route) {
                            when (route) {
                                "home" -> TvHomeContent(
                                    listOf(TvLink("Главная", noop, true), TvLink("Подписки", { page.value = "subscriptions" }),
                                        TvLink("Видео", { page.value = "history" }), TvLink("История", { page.value = "history" }),
                                        TvLink("Избранное", noop), TvLink("Настройки", noop)),
                                    tiles, ProgressState.Loaded, noop, { page.value = "history" }, noop, noop, openTile,
                                )
                                "subscriptions" -> TvSubscriptionsContent(authors, false, null,
                                    { page.value = "home" }, noop, { page.value = "archive" })
                                "archive" -> TvArchiveContent("Северный свет", tiles, ProgressState.Loaded,
                                    false, null, true, {}, noop, { page.value = "subscriptions" }, noop,
                                    noop, noop, noop, null, openTile)
                                "details" -> TvDetailsContent(selected.value, "В этом выпуске разбираем монтаж, свет и звук.", PostViewState.ProgressState.Loaded,
                                    { page.value = "archive" }, { page.value = "player" }, noop, noop)
                                "player" -> VideoScreen(player)
                                "history" -> {
                                    var tab by remember { mutableStateOf(LibraryTab.History) }
                                    TvLibraryContent(
                                        HistoryState(tab, entries = records, catalog = catalog, loading = false),
                                        TvLibraryActions(onBack = { page.value = "home" }, onTab = { tab = it }),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        try {
            waitFor("Главная Boosty TV открылась") { focused("Главная") && visible("Boosty TV") }
            repeat(3) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
            waitFor("История доступна с пульта") { focused("История") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("История открылась") { page.value == "history" && focused("Назад") }
            capture(output, "03-history")
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Назад возвращает на главную") { page.value == "home" && focused("Главная") }
            waitFor("Начальный фокус на главной") { focused("Главная") }
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            waitFor("Фокус переместился на подписки") { focused("Подписки") }
            capture(output, "01-home")
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Открылись подписки") { page.value == "subscriptions" && focused("Назад") }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Первая карточка подписки") { focused("Мастерская") }
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            waitFor("Фокус перешёл на второго автора") { focused("Северный свет") }
            capture(output, "02-subscriptions")
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Открылся архив автора") { page.value == "archive" && focused("Назад") }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Поиск доступен с пульта") { focused("Поиск по названию") }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Первая карточка архива") { focused(tiles[0].title) }
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            waitFor("Вторая карточка архива") { focused(chosen.title) }
            capture(output, "06-author-archive")
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Открылась страница видео") { page.value == "details" && selected.value == chosen }
            capture(output, "04-video-details")
            key(KeyEvent.KEYCODE_BACK)
            waitFor("На архиве восстановился фокус выбранной карточки") {
                page.value == "archive" && focused(chosen.title)
            }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Повторное открытие вернуло страницу того же видео") { page.value == "details" && selected.value == chosen && focused("Смотреть") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Media3 открыл локальный ролик") { player.ready }
            waitFor("После запуска виден кадр видео") { displaysVideoFrame() }
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            waitFor("Перемотка вправо переместила Media3 на 15 секунд") { player.positionMs in 14_500L..16_500L }
            key(KeyEvent.KEYCODE_DPAD_LEFT)
            waitFor("Перемотка влево вернула Media3 к началу") { player.positionMs in 0L..2_000L }
            key(KeyEvent.KEYCODE_DPAD_UP)
            waitFor("Показалась панель плеера") { focused("Пауза") || focused("Воспроизвести") }
            if (focused("Воспроизвести")) {
                key(KeyEvent.KEYCODE_DPAD_CENTER)
                waitFor("OK запустил Media3") { focused("Пауза") }
            }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            capture(output, "05-player")
            waitFor("OK поставил Media3 на паузу и сохранил фокус") { focused("Воспроизвести") }
            key(KeyEvent.KEYCODE_DPAD_UP)
            waitFor("Шкала перемотки получила фокус") { focused("Шкала перемотки") }
            capture(output, "11-timeline")
            val beforeSeek = player.positionMs
            for (repeatCount in 0..21) {
                key(KeyEvent.KEYCODE_DPAD_RIGHT, repeatCount)
            }
            val expected = beforeSeek + 600_000L
            waitFor("Шкала показывает отметку около 10 минут") {
                (-1..1).any { visible(clockLabel(expected + it * 1_000L)) }
            }
            // Media3 can publish a final playback position after the pause button has updated.
            assertTrue(
                "До OK Media3 остаётся рядом с точкой паузы",
                player.positionMs in (beforeSeek - 2_000L)..(beforeSeek + 2_000L),
            )
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Media3 перешёл к отметке около 10 минут") { player.positionMs in 599_000L..603_000L }
            waitFor("После подтверждения фокус вернулся на воспроизведение") { focused("Воспроизвести") }
            SystemClock.sleep(2_400)
            assertTrue("Media3 сохранил позицию после буферизации", player.positionMs in 599_000L..603_000L)
            key(KeyEvent.KEYCODE_DPAD_UP)
            waitFor("Шкала снова получила фокус") { focused("Шкала перемотки") }
            key(KeyEvent.KEYCODE_DPAD_LEFT)
            val afterSeek = player.positionMs
            waitFor("Отметка сдвинулась на пятнадцать секунд назад") { visible(clockLabel(afterSeek - 15_000L)) }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Стрелка вниз отменила выбор и вернула фокус") { focused("Воспроизвести") }
            assertTrue("При отмене Media3 остался на прежней позиции", player.positionMs in 599_000L..603_000L)

            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            waitFor("Фокус на перемотке вперёд") { focused("Вперёд на 15 секунд") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Кнопка перемотала на 15 секунд вперёд") { player.positionMs == afterSeek + 15_000L }
            repeat(2) { key(KeyEvent.KEYCODE_DPAD_LEFT) }
            waitFor("Фокус на перемотке назад") { focused("Назад на 15 секунд") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Кнопка вернула позицию на 15 секунд назад") { player.positionMs == afterSeek }
            repeat(3) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
            waitFor("Фокус на настройках плеера") { focused("Настройки") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Меню плеера открыто") { focused("Закрыть") && visible("Настройки плеера") }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Качество доступно с пульта") { focused("Качество") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Список качества получил фокус") { focused("Назад") && visible(higherQuality.quality.text) }
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Back вернул меню плеера") { focused("Закрыть") && visible("Настройки плеера") }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Качество снова открыто") { focused("Назад") && visible(higherQuality.quality.text) }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Фокус на варианте качества") { focused(url.quality.text) || focused(higherQuality.quality.text) }
            if (!focused(higherQuality.quality.text)) key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Фокус на 720p") { focused(higherQuality.quality.text) }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Качество сменилось без сброса позиции") {
                !visible("Настройки плеера") && player.viewStates.value.playerUrl == higherQuality &&
                    player.positionMs in 599_000L..603_000L && player.ready
            }
            waitFor("После смены качества кадр на экране") { displaysVideoFrame() }
            if (focused("Настройки")) key(KeyEvent.KEYCODE_DPAD_LEFT)
            if (focused("Вперёд на 15 секунд")) key(KeyEvent.KEYCODE_DPAD_LEFT)
            waitFor("Пульт снова управляет кнопкой воспроизведения") { focused("Воспроизвести") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("OK возобновил Media3 и сохранил фокус") { focused("Пауза") }
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Back скрыл панель и оставил плеер") {
                page.value == "player" && !focused("Пауза") && !focused("Воспроизвести")
            }
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Второй Back вернул страницу видео") { page.value == "details" && focused("Смотреть") }
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Back вернул фокус на выбранную плитку архива") {
                page.value == "archive" && focused(chosen.title)
            }
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Back вернул подписки") { page.value == "subscriptions" }
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Back вернул главную") { page.value == "home" && focused("Главная") }
            repeat(3) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
            waitFor("История доступна с пульта") { focused("История") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("История показалась") { page.value == "history" && focused("Назад") }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            capture(output, "03-history")
            waitFor("Раздел «Видео» получил фокус") { focused("Видео") }
            repeat(3) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
            waitFor("Продолжить доступно с пульта") { focused("Продолжить") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Открылись недосмотренные видео") {
                visible("Продолжить просмотр") && visible("Убрать из списка")
            }
        } finally {
            device.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun homeSearchReusesRecentQueriesAndRefreshesWithTheRemote() {
        val intent = Intent(device.targetContext, TvAppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = device.startActivitySync(intent) as TvAppActivity
        val query = mutableStateOf("")
        var refreshes = 0
        device.runOnMainSync {
            activity.setContent {
                CompositionLocalProvider(LocalPlatformConfiguration provides PlatformConfiguration(activity, Platform.AndroidTV)) {
                    AppTheme(true) {
                        TvHomeContent(
                            links = listOf(TvLink("Главная", noop, true)),
                            tiles = emptyList(),
                            progress = ProgressState.Loaded,
                            onRetry = { refreshes++ },
                            onContinue = noop,
                            onPublications = noop,
                            onLogout = noop,
                            onOpen = {},
                            query = query.value,
                            recentQueries = listOf("Кино", "Монтаж"),
                            onSearch = { query.value = it },
                        )
                    }
                }
            }
        }

        try {
            waitFor("Поиск виден на главной при запуске") { focused("Главная") && visible("Поиск по названию") }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Пульт переводит фокус на поиск") { focused("Поиск по названию") }
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            val refreshBelow = focused("Поиск по названию")
            if (refreshBelow) key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Обновление доступно рядом с поиском") { focused("Обновить") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals(1, refreshes)
            key(if (refreshBelow) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_LEFT)
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Поиск показал историю и выделил последний запрос") {
                visible("Недавние запросы") && focused("Кино")
            }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Пульт выбирает следующий недавний запрос") { focused("Монтаж") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Запрос запущен из истории") {
                query.value == "Монтаж" && visible("Результаты поиска") && focused("Поиск · Монтаж")
            }
        } finally {
            device.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun resumeFromTheHomeShelfAndReturnToTheSameCard() {
        val intent = Intent(device.targetContext, TvAppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = device.startActivitySync(intent) as TvAppActivity
        val recent = listOf(
            VideoTile("first-resume", "Северное побережье", "12.12.2025", progress = .25f),
            VideoTile("second-resume", "Высокие горы", "11.12.2025", progress = .5f),
        )

        device.runOnMainSync {
            activity.setContent {
                CompositionLocalProvider(LocalPlatformConfiguration provides PlatformConfiguration(activity, Platform.AndroidTV)) {
                    AppTheme(true) {
                        val holder = rememberSaveableStateHolder()
                        BackHandler(page.value == "resume") { page.value = "home" }
                        holder.SaveableStateProvider(page.value) {
                            if (page.value == "home") {
                                TvHomeContent(
                                    links = listOf(TvLink("Главная", noop, true)),
                                    tiles = listOf(VideoTile("new-video", "Новый выпуск", "Мастерская")),
                                    progress = ProgressState.Loaded,
                                    onRetry = noop,
                                    onContinue = noop,
                                    onPublications = noop,
                                    onLogout = noop,
                                    onOpen = {},
                                    recentTiles = recent,
                                    onResume = { tile ->
                                        selected.value = tile
                                        page.value = "resume"
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        try {
            waitFor("Главная получила фокус") { focused("Главная") && visible("Продолжить просмотр") }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Первая карточка продолжения получила фокус") { focused(recent.first().title) }
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            waitFor("Вторая карточка продолжения получила фокус") { focused(recent.last().title) }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("OK открыл выбранное видео напрямую") { page.value == "resume" && selected.value == recent.last() }
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Back вернул фокус на ту же карточку") { page.value == "home" && focused(recent.last().title) }
        } finally {
            device.runOnMainSync { activity.finish() }
        }
    }

    @Test
    @OptIn(UnstableApi::class)
    fun retryKeepsThePositionAndRestartWorksWithTheRemote() {
        val intent = Intent(device.targetContext, TvAppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = device.startActivitySync(intent) as TvAppActivity
        val output = activity.filesDir.resolve("tv-screenshots").apply { mkdirs() }
        val file = File(activity.cacheDir, "tv-retry-playback.mp4")
        device.context.assets.open("ci-playback.mp4").use { input -> file.outputStream().use { input.copyTo(it) } }
        val url = PlayerUrl(VideoQuality.Q480P, Uri.fromFile(file).toString())
        val missing = url.copy(url = Uri.fromFile(File(activity.cacheDir, "absent-tv-retry-source.mp4")).toString())
        val video = Content.OkVideo("retry", "fixture", "Ролик для проверки", listOf(url), "", 0L)
        val player = FixturePlayer(video, url, startPosition = 610_000L) { page.value = "details" }
        val live = FixturePlayer(video, url, live = true) { page.value = "details" }
        val loaded = player.viewStates.value
        device.runOnMainSync {
            player.viewStates.value = loaded.copy(postData = null, loading = true)
            page.value = "player"
            activity.setContent {
                CompositionLocalProvider(LocalPlatformConfiguration provides PlatformConfiguration(activity, Platform.AndroidTV)) {
                    AppTheme(true) {
                        when (page.value) {
                            "player" -> VideoScreen(player)
                            "live" -> VideoScreen(live)
                        }
                    }
                }
            }
        }

        try {
            waitFor("Пока видео открывается, виден экран загрузки и фокус на выходе") {
                visible("Загружаем видео…") && focused("Назад")
            }
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Back выходит с экрана загрузки") { page.value == "details" }
            device.runOnMainSync {
                player.viewStates.value = loaded
                page.value = "player"
            }
            compose.waitUntil(timeoutMillis = 30_000) { player.ready }
            waitFor("Видео подготовлено на десятой минуте") { player.positionMs in 609_000L..635_000L }
            key(KeyEvent.KEYCODE_DPAD_UP)
            waitFor("Открылась панель плеера") { focused("Пауза") || focused("Воспроизвести") }
            if (focused("Воспроизвести")) {
                key(KeyEvent.KEYCODE_DPAD_CENTER)
                waitFor("Пульт запускает воспроизведение") { focused("Пауза") }
            }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Плеер на паузе") { focused("Воспроизвести") }
            val pausedAt = player.positionMs

            repeat(2) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
            waitFor("В плеере можно открыть настройки") { focused("Настройки") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Фокус на выходе из настроек") { focused("Закрыть") }
            repeat(4) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
            waitFor("Перезапуск плеера доступен с пульта") { focused("Перезапустить плеер") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Плеер перезапустился с сохранённой паузой и позицией") {
                player.ready && player.viewStates.value.retryToken == 1 &&
                    player.positionMs in (pausedAt - 1_000)..(pausedAt + 1_000) &&
                    visible("Воспроизвести") && visible("Вперёд на 15 секунд") &&
                    (focused("Настройки") || focused("Воспроизвести"))
            }
            if (focused("Настройки")) key(KeyEvent.KEYCODE_DPAD_LEFT)
            if (focused("Вперёд на 15 секунд")) key(KeyEvent.KEYCODE_DPAD_LEFT)
            waitFor("После перезапуска пульт возвращается к воспроизведению") { focused("Воспроизвести") }
            assertTrue("По умолчанию ТВ использует TextureView", compose.runOnIdle {
                activity.findViewById<PlayerView>(R.id.boosty_player_view)?.videoSurfaceView is TextureView
            })
            waitFor("В совместимом режиме виден кадр") { displaysVideoFrame() }

            repeat(2) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
            waitFor("Настройки открываются повторно") { focused("Настройки") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Меню плеера получило фокус") { focused("Закрыть") }
            repeat(5) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
            waitFor("Вывод видео доступен с пульта") { focused("Вывод видео") && visible("Совместимый") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            compose.waitUntil(timeoutMillis = 30_000) { player.ready && displaysVideoFrame() }
            assertTrue("Системный вывод переключил поверхность", compose.runOnIdle {
                activity.findViewById<PlayerView>(R.id.boosty_player_view)?.videoSurfaceView is SurfaceView
            })
            assertTrue("При смене вывода сохраняются позиция и пауза",
                player.positionMs in (pausedAt - 2_000L)..(pausedAt + 2_000L) && visible("Воспроизвести"))

            device.runOnMainSync { player.onQualityItemClicked(missing) }
            waitFor("Ошибка источника и видимый фокус повтора") {
                focused("Повторить") && visible("Источник видео недоступен")
            }
            capture(output, "12-playback-error")
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Повтор показал состояние восстановления с выходом") {
                visible("Восстанавливаем воспроизведение") && focused("Закрыть")
            }
            device.runOnMainSync { player.restoreSource(url) }
            compose.waitUntil(timeoutMillis = 30_000) { player.ready }
            waitFor("Повтор восстановил прежнюю позицию и паузу") {
                player.positionMs in (pausedAt - 1_000)..(pausedAt + 1_000) && focused("Воспроизвести")
            }
            repeat(3) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
            waitFor("Действие «Смотреть с начала» доступно с пульта") { focused("Смотреть с начала") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Просмотр начался заново, а фокус вернулся на паузу") {
                player.positionMs in 0L..2_500L && focused("Пауза")
            }

            device.runOnMainSync { player.onQualityItemClicked(missing) }
            waitFor("Снова показана ошибка источника") { focused("Повторить") }
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Back вышел из плеера прямо с экрана ошибки") { page.value == "details" }

            device.runOnMainSync { page.value = "live" }
            compose.waitUntil(timeoutMillis = 30_000) { live.ready }
            key(KeyEvent.KEYCODE_DPAD_UP)
            waitFor("Открылась панель прямого эфира") { focused("Пауза") || focused("Воспроизвести") }
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            waitFor("Фокус в настройках эфира") { focused("Настройки") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Открылись настройки эфира") { focused("Закрыть") }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Чат доступен с пульта") { focused("Чат эфира") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Чат показывает сообщение и кнопку выхода") {
                visible("Привет из эфира") && focused("Закрыть чат")
            }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Стрелка вниз переходит к сообщению") { focused("Привет из эфира") }
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Back закрывает чат, оставляя эфир") {
                !visible("Привет из эфира") && page.value == "live"
            }
        } finally {
            device.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun pauseAllowsSleepAndForegroundRestoreShowsAFrame() {
        val videoFile = File(device.targetContext.cacheDir, "tv-foreground-playback.mp4")
        device.context.assets.open("ci-playback.mp4").use { input ->
            videoFile.outputStream().use { output -> input.copyTo(output) }
        }
        val url = PlayerUrl(VideoQuality.Q480P, Uri.fromFile(videoFile).toString())
        val video = Content.OkVideo("foreground", "fixture", "Возврат к просмотру", listOf(url), "", 0L)
        val player = FixturePlayer(video, url, startPosition = 610_000L) {}

        ActivityScenario.launch(TvAppActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    CompositionLocalProvider(LocalPlatformConfiguration provides PlatformConfiguration(activity, Platform.AndroidTV)) {
                        AppTheme(true) { VideoScreen(player) }
                    }
                }
            }

            fun keepsScreenOn(): Boolean {
                var keepOn = false
                scenario.onActivity {
                    keepOn = it.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
                }
                return keepOn
            }

            compose.waitUntil(timeoutMillis = 30_000) { player.ready && displaysVideoFrame() && keepsScreenOn() }
            key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            waitFor("Пауза отпускает флаг удержания экрана") { !keepsScreenOn() }
            val pausedAt = player.positionMs
            scenario.moveToState(Lifecycle.State.CREATED)
            player.ready = false
            scenario.moveToState(Lifecycle.State.RESUMED)

            compose.waitUntil(timeoutMillis = 30_000) { player.ready && displaysVideoFrame() }
            assertTrue("После возврата пауза сохранилась", !keepsScreenOn())
            assertTrue("После возврата позиция сохранилась",
                player.positionMs in (pausedAt - 2_000L)..(pausedAt + 2_000L))
            key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            waitFor("Клавиша Play/Pause возобновляет видео и удержание экрана") {
                keepsScreenOn() && displaysVideoFrame()
            }
        }
    }

    @Test
    fun settingsShowBoostyTvBrandAndSwitchTheme() {
        val intent = Intent(device.targetContext, TvAppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = device.startActivitySync(intent) as TvAppActivity
        val output = activity.filesDir.resolve("tv-screenshots").apply { mkdirs() }
        val dark = mutableStateOf(true)
        val settings = object : SettingsComponent {
            override val viewStates = MutableValue(SettingsViewState(AppSettings.Default))
            override fun onUseSystemPlayerClicked(value: Boolean) = Unit
            override fun onDebugLogClicked(value: Boolean) = Unit
            override fun onSendLogClicked() = Unit
            override fun onSetDarkModeClicked(value: Boolean) { dark.value = value }
        }
        device.runOnMainSync {
            activity.setContent {
                CompositionLocalProvider(LocalPlatformConfiguration provides PlatformConfiguration(activity, Platform.AndroidTV)) {
                    AppTheme(dark.value) { TvSettingsPanel(settings, onDismiss = {}) }
                }
            }
        }
        try {
            waitFor("Открылись настройки Boosty TV") { visible("Boosty TV") && focused("Закрыть") }
            assertTrue("Поддержка открывается отдельно от настроек", !visible("Сказать спасибо"))
            capture(output, "10-settings")
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Выбрана светлая тема") { focused("Включить светлую тему") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Светлая тема применяется к панели") {
                val pixel = screenshotPixel(.7f, .5f)
                visible("Включить тёмную тему") && Color.red(pixel) > 180 && Color.green(pixel) > 160
            }
        } finally {
            device.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun supportDialogOpensWithTheRemoteAndReturnsFocus() {
        val intent = Intent(device.targetContext, TvAppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = device.startActivitySync(intent) as TvAppActivity
        val showSupport = mutableStateOf(false)
        val openedLink = mutableStateOf<String?>(null)
        val handler = object : UriHandler {
            override fun openUri(uri: String) {
                openedLink.value = uri
            }
        }
        device.runOnMainSync {
            activity.setContent {
                CompositionLocalProvider(
                    LocalPlatformConfiguration provides PlatformConfiguration(activity, Platform.AndroidTV),
                    LocalUriHandler provides handler,
                ) {
                    AppTheme(true) {
                        TvHomeContent(
                            links = listOf(
                                TvLink("Настройки", noop, true),
                                TvLink("Сказать спасибо", { showSupport.value = true }),
                            ),
                            tiles = emptyList(),
                            progress = ProgressState.Loaded,
                            onRetry = noop,
                            onContinue = noop,
                            onPublications = noop,
                            onLogout = noop,
                            onOpen = {},
                        )
                        if (showSupport.value) SupportAuthorDialog { showSupport.value = false }
                    }
                }
            }
        }
        try {
            waitFor("Фокус на настройках") { focused("Настройки") }
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            waitFor("Поддержка доступна справа от настроек") { focused("Сказать спасибо") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Код поддержки виден, фокус на закрытии") {
                visible("QR-код для поддержки автора") && focused("Закрыть")
            }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            waitFor("Ссылка доступна с пульта") { focused("pay.cloudtips.ru") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Ссылка передана браузеру") {
                openedLink.value == "https://pay.cloudtips.ru/p/ac77ec33"
            }
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Фокус вернулся в навигацию") {
                !visible("QR-код для поддержки автора") && focused("Сказать спасибо")
            }
        } finally {
            device.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun signInChoicesAndVisibleBrowserPointerWorkWithTheRemote() {
        val intent = Intent(device.targetContext, TvAppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = device.startActivitySync(intent) as TvAppActivity
        val output = activity.filesDir.resolve("tv-screenshots").apply { mkdirs() }
        val component = FixtureAuth()
        device.runOnMainSync {
            activity.setContent {
                CompositionLocalProvider(LocalPlatformConfiguration provides PlatformConfiguration(activity, Platform.AndroidTV)) {
                    AppTheme(true) { AuthScreen(component) }
                }
            }
        }
        try {
            waitFor("Способ входа через сайт выбран") { focused("Через сайт Boosty") }
            capture(output, "07-sign-in")
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            waitFor("Способ входа по телефону выбран") { focused("По номеру телефона") }
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("Открылась форма телефона") { visible("Введите номер телефона") }
            capture(output, "08-phone-sign-in")
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Back вернул фокус на вход по телефону") { focused("По номеру телефона") }
            key(KeyEvent.KEYCODE_DPAD_LEFT)
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("WebView загрузил тестовую страницу") { visible("Стрелки двигают курсор") }
            val before = pointerPosition()
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            val after = pointerPosition(minimumX = before.first + 10)
            assertTrue("Курсор остался на той же строке", kotlin.math.abs(before.second - after.second) <= 6)
            assertTrue(visible("После входа на сайте приложение откроется автоматически."))
            capture(output, "09-browser-sign-in")
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            waitFor("OK нажал кнопку под курсором") { visible("Нажатие получено") }
            key(KeyEvent.KEYCODE_BACK)
            waitFor("Back вернул фокус на вход через сайт") { focused("Через сайт Boosty") }
        } finally {
            device.runOnMainSync { activity.finish() }
        }
    }

    private fun visible(text: String): Boolean {
        if (text == "Нажатие получено") {
            return device.uiAutomation.rootInActiveWindow?.let { contains(it, text) } == true
        }
        val label = hasText(text, substring = true) or hasContentDescription(text, substring = true)
        return compose.onAllNodes(label)
            .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }

    private fun pointerPosition(minimumX: Int = 0): Pair<Int, Int> {
        var result: Pair<Int, Int>? = null
        waitFor("На странице виден оранжевый курсор") {
            val image = device.uiAutomation.takeScreenshot() ?: return@waitFor false
            try {
                search@ for (y in image.height / 4 until image.height - 80 step 3) {
                    for (x in image.width / 4 until image.width * 3 / 4 step 3) {
                        if (x >= minimumX && image.getPixel(x, y) == TvDesign.accent.toArgb()) {
                            result = x to y
                            break@search
                        }
                    }
                }
            } finally {
                image.recycle()
            }
            result != null
        }
        return requireNotNull(result)
    }

    private fun clockLabel(ms: Long): String {
        val seconds = ms / 1_000
        return "%02d:%02d:%02d".format(seconds / 3_600, seconds / 60 % 60, seconds % 60)
    }

    private fun key(code: Int, repeatCount: Int = 0) {
        if (code in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER) {
            val now = SystemClock.uptimeMillis()
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                val event = KeyEvent(now, SystemClock.uptimeMillis(), action, code,
                    if (action == KeyEvent.ACTION_DOWN) repeatCount else 0, 0,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_DPAD)
                assertTrue("Событие пульта доставлено", device.uiAutomation.injectInputEvent(event, true))
            }
        } else {
            device.sendKeyDownUpSync(code)
        }
        device.waitForIdleSync()
        compose.waitForIdle()
    }

    private fun focused(title: String): Boolean {
        val label = hasText(title, substring = true) or hasContentDescription(title, substring = true)
        return compose.onAllNodes(isFocused() and label)
            .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }

    private fun focusNode(): AccessibilityNodeInfo? =
        device.uiAutomation.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?.takeIf { it.refresh() }

    private fun contains(node: AccessibilityNodeInfo, title: String): Boolean {
        if (!node.refresh()) return false
        return node.text?.contains(title) == true || node.contentDescription?.contains(title) == true ||
            (0 until node.childCount).any { index -> node.getChild(index)?.let { contains(it, title) } == true }
    }

    private fun labels(node: AccessibilityNodeInfo): List<String> =
        listOfNotNull(node.text?.toString(), node.contentDescription?.toString()) +
            (0 until node.childCount).flatMap { index -> node.getChild(index)?.let(::labels).orEmpty() }

    private fun waitFor(message: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 8_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(120)
        }
        val active = compose.onAllNodes(isFocused()).fetchSemanticsNodes(atLeastOneRootRequired = false)
            .map { it.config.toString() }
        val nativeFocus = focusNode()?.let(::labels).orEmpty()
        val screen = device.uiAutomation.rootInActiveWindow?.let(::labels).orEmpty()
        assertTrue("$message (фокус $active, фокус Android $nativeFocus, экран ${page.value}, элементы $screen)", condition())
    }

    private fun displaysVideoFrame(): Boolean {
        val pixel = screenshotPixel(.25f, .30f)
        return Color.green(pixel) > 28 && Color.blue(pixel) - Color.red(pixel) > 18
    }

    private fun screenshotPixel(x: Float, y: Float): Int {
        val shot = requireNotNull(device.uiAutomation.takeScreenshot())
        return try {
            shot.getPixel((shot.width * x).toInt(), (shot.height * y).toInt())
        } finally {
            shot.recycle()
        }
    }

    private fun capture(directory: File, name: String) {
        device.waitForIdleSync()
        SystemClock.sleep(280)
        val shot = requireNotNull(device.uiAutomation.takeScreenshot())
        val args = InstrumentationRegistry.getArguments()
        assertEquals(args.getString("width")?.toInt() ?: 1920, shot.width)
        assertEquals(args.getString("height")?.toInt() ?: 1080, shot.height)
        File(directory, "$name.png").outputStream().use {
            assertTrue(shot.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        shot.recycle()
    }

    private fun createCovers(folder: File): List<String> {
        val colors = intArrayOf(0xFF406D89.toInt(), 0xFF875D45.toInt(), 0xFF376C65.toInt(), 0xFF574987.toInt())
        return List(8) { index ->
            val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, 640f, 360f, colors[index % colors.size],
                0xFF141A2C.toInt(), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, 640f, 360f, paint)
            paint.shader = null
            paint.color = 0x48FFD4A3
            canvas.drawCircle(100f + index * 59f, 130f, 62f, paint)
            paint.color = 0x7F142A3A
            canvas.drawOval(-60f, 188f + index * 5, 720f, 470f, paint)
            paint.color = 0xA7121628.toInt()
            canvas.drawOval(70f, 257f, 770f, 477f, paint)
            val file = File(folder, "tv-cover-$index.png")
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            Uri.fromFile(file).toString()
        }
    }

    internal class FixtureAuth : AuthComponent {
        override val viewStates = MutableValue(AuthViewState(mode = AuthViewState.Mode.Start))

        override fun onCookiesChanged(cookies: String) = Unit
        override fun onReloadClick() = Unit
        override fun onSwitchToPhoneLoginClick() {
            viewStates.value = viewStates.value.copy(mode = AuthViewState.Mode.EnterPhone)
        }
        override fun onSwitchToWebViewClick() {
            val page = """
                <!doctype html><html lang="ru"><head><meta name="viewport" content="width=device-width,initial-scale=1">
                <style>body{background:#fff;font:18px sans-serif;text-align:center}button{position:fixed;top:50%;
                left:50%;transform:translate(-50%,-50%);width:260px;height:54px}</style></head>
                <body><h2>Тестовая страница входа</h2><button onclick="this.textContent='Нажатие получено'">
                Продолжить на сайте</button></body></html>
            """.trimIndent()
            val uri = "data:text/html;charset=utf-8;base64," + android.util.Base64.encodeToString(
                page.encodeToByteArray(), android.util.Base64.NO_WRAP,
            )
            viewStates.value = viewStates.value.copy(mode = AuthViewState.Mode.WebView, url = uri)
        }
        override fun onPhoneChanged(value: String) = Unit
        override fun onSmsCodeChanged(value: String) = Unit
        override fun onSendSmsCodeClick() = Unit
        override fun onResendSmsCodeClick() = Unit
        override fun onConfirmSmsCodeClick() = Unit
        override fun onBackToStartClick() {
            viewStates.value = viewStates.value.copy(mode = AuthViewState.Mode.Start)
        }
        override fun onBackToPhoneClick() = Unit
        override fun onDismissError() = Unit
        override fun onQrLoginClick() = Unit
    }

    internal class FixturePlayer(
        video: Content.OkVideo,
        url: PlayerUrl,
        startPosition: Long? = null,
        live: Boolean = false,
        val stop: () -> Unit,
    ) : VideoComponent {
        override val viewStates = MutableValue(VideoViewState(
            video, displayTitle = "Монтаж большого выпуска", postDescription = "Как мы снимали этот выпуск.",
            initialPositionMs = startPosition, playerUrl = url, loading = false, isLive = live,
        ))
        @Volatile var ready = false
        @Volatile var positionMs = -1L
        override fun onVideoStateChanged(videoState: VideoState) {
            if (videoState == VideoState.Ready) {
                ready = true
                viewStates.value = viewStates.value.copy(recovering = false)
            }
            if (videoState is VideoState.Error) {
                viewStates.value = viewStates.value.copy(playbackProblem = videoState.problem, recovering = false)
            }
        }
        override fun onContentPositionChange(position: Long) { positionMs = position }
        override fun onPlaybackSample(sample: PlaybackSample) = Unit
        override fun onStopClicked() = stop()
        override fun onSettingsClicked() {
            viewStates.value = viewStates.value.copy(settingsSheetVisible = true)
        }
        override fun onSettingsSheetDismissed() {
            viewStates.value = viewStates.value.copy(settingsSheetVisible = false)
        }
        override fun onQualityItemClicked(playerUrl: PlayerUrl) {
            ready = false
            viewStates.value = viewStates.value.copy(playerUrl = playerUrl, settingsSheetVisible = false)
        }
        override fun onPlaybackSpeedSelected(speed: Float) = Unit
        override fun onScaleModeSelected(scaleMode: VideoScaleMode) = Unit
        override fun onDownloadQualitySelected(playerUrl: PlayerUrl) = Unit
        override fun onRetryClicked() {
            viewStates.value = viewStates.value.copy(playbackProblem = null, recovering = true)
        }
        override fun onToggleVideoOutput() {
            ready = false
            viewStates.value = viewStates.value.copy(
                compatibleTvVideoOutput = !viewStates.value.compatibleTvVideoOutput,
                settingsSheetVisible = false,
                retryToken = viewStates.value.retryToken + 1,
            )
        }

        override fun onRestartPlayerClicked() {
            ready = false
            viewStates.value = viewStates.value.copy(
                settingsSheetVisible = false,
                retryToken = viewStates.value.retryToken + 1,
            )
        }

        override suspend fun loadLiveChat() = Result.success(listOf(LiveChatMessage("Зритель", "Привет из эфира")))

        fun restoreSource(url: PlayerUrl) {
            viewStates.value = viewStates.value.copy(playerUrl = url, retryToken = viewStates.value.retryToken + 1)
        }
    }
}
