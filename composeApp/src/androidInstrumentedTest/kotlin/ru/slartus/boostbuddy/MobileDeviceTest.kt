package ru.slartus.boostbuddy

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.slartus.boostbuddy.components.top_bar.TopBarComponent
import ru.slartus.boostbuddy.data.repositories.models.Content
import ru.slartus.boostbuddy.data.repositories.models.PlayerUrl
import ru.slartus.boostbuddy.data.repositories.models.VideoQuality
import ru.slartus.boostbuddy.ui.common.LocalPlatformConfiguration
import ru.slartus.boostbuddy.ui.screens.AuthScreen
import ru.slartus.boostbuddy.ui.screens.SupportAuthorDialog
import ru.slartus.boostbuddy.ui.screens.main.MainTopAppBar
import ru.slartus.boostbuddy.ui.screens.VideoScreen
import ru.slartus.boostbuddy.ui.theme.AppTheme
import ru.slartus.boostbuddy.utils.Platform
import ru.slartus.boostbuddy.utils.PlatformConfiguration

@RunWith(AndroidJUnit4::class)
class MobileDeviceTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val device = InstrumentationRegistry.getInstrumentation()

    @Volatile
    private var stopped = false

    @Test
    fun touchPlaybackKeepsPositionThroughQualityChangeAndSourceRecovery() {
        val intent = Intent(device.targetContext, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = device.startActivitySync(intent) as AppActivity
        val original = File(activity.cacheDir, "mobile-playback.mp4")
        device.context.assets.open("ci-playback.mp4").use { input -> original.outputStream().use { input.copyTo(it) } }
        val copy = original.copyTo(File(activity.cacheDir, "mobile-playback-higher.mp4"), overwrite = true)
        val sd = PlayerUrl(VideoQuality.Q480P, Uri.fromFile(original).toString())
        val hd = PlayerUrl(VideoQuality.Q720P, Uri.fromFile(copy).toString())
        val missing = sd.copy(url = Uri.fromFile(File(activity.cacheDir, "missing-mobile-source.mp4")).toString())
        val video = Content.OkVideo("mobile", "fixture", "Ролик для телефона", listOf(sd, hd), "", 0L)
        val player = TvDesignDeviceTest.FixturePlayer(video, sd, startPosition = 610_000L) { stopped = true }

        device.runOnMainSync {
            activity.setContent {
                CompositionLocalProvider(LocalPlatformConfiguration provides PlatformConfiguration(activity, Platform.Android)) {
                    AppTheme(true) { VideoScreen(player) }
                }
            }
        }
        try {
            compose.waitUntil(timeoutMillis = 30_000) { player.ready && displaysVideo() }
            showControls("Пауза")
            tap("Пауза")
            waitForLabel("Воспроизвести")
            val pausedAt = player.positionMs
            tap("Вперёд на 15 секунд")
            compose.waitUntil(timeoutMillis = 8_000) {
                player.positionMs in (pausedAt + 13_000L)..(pausedAt + 17_000L)
            }
            tap("Назад на 15 секунд")
            compose.waitUntil(timeoutMillis = 8_000) {
                player.positionMs in (pausedAt - 2_000L)..(pausedAt + 2_000L)
            }
            val beforeQuality = player.positionMs
            val expectedPosition = (beforeQuality - 2_000L)..(beforeQuality + 2_000L)
            tap("Качество видео")
            tap("Качество")
            tap("720p")
            compose.waitUntil(timeoutMillis = 20_000) {
                player.ready && player.viewStates.value.playerUrl == hd
            }
            org.junit.Assert.assertTrue("Позиция при смене качества: ${player.positionMs}; до смены: $beforeQuality",
                player.positionMs in expectedPosition)
            compose.waitUntil(timeoutMillis = 20_000) { displaysVideo() }
            rotate(activity, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            compose.waitUntil(timeoutMillis = 10_000) { displaysVideo() }
            rotate(activity, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
            compose.waitUntil(timeoutMillis = 10_000) {
                player.positionMs in expectedPosition && displaysVideo()
            }
            showControls("Воспроизвести")

            device.runOnMainSync { player.onQualityItemClicked(missing) }
            waitForLabel("Источник видео недоступен")
            tap("Повторить")
            waitForLabel("Восстанавливаем воспроизведение")
            device.runOnMainSync { player.restoreSource(hd) }
            compose.waitUntil(timeoutMillis = 20_000) {
                player.ready && player.positionMs in expectedPosition && displaysVideo()
            }
            showControls("Воспроизвести")
            tap("Воспроизвести")
            waitForLabel("Пауза")

            device.runOnMainSync { player.onQualityItemClicked(missing) }
            waitForLabel("Источник видео недоступен")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(
                device.uiAutomation.executeShellCommand("input keyevent KEYCODE_BACK"),
            ).use { it.readBytes() }
            compose.waitUntil(timeoutMillis = 10_000) { stopped }
        } finally {
            device.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun canSwitchSignInMethodsAndReturnToTheChoiceByTouchAndBack() {
        val intent = Intent(device.targetContext, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = device.startActivitySync(intent) as AppActivity
        val auth = TvDesignDeviceTest.FixtureAuth()
        device.runOnMainSync {
            activity.setContent {
                CompositionLocalProvider(LocalPlatformConfiguration provides PlatformConfiguration(activity, Platform.Android)) {
                    AppTheme(false) { AuthScreen(auth) }
                }
            }
        }
        try {
            waitForLabel("Войти в Boosty")
            tap("По номеру телефона")
            waitForLabel("Введите номер телефона")
            tap("Вход через сайт")
            waitForLabel("После входа на сайте приложение откроется автоматически. Разрешите cookies, если сайт попросит.")
            device.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            waitForLabel("Войти в Boosty")
            tap("Через сайт")
            waitForLabel("После входа на сайте приложение откроется автоматически. Разрешите cookies, если сайт попросит.")
            tap("Вход по телефону")
            waitForLabel("Введите номер телефона")
            tap("Назад")
            waitForLabel("Войти в Boosty")
        } finally {
            device.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun opensSupportFromTheMenuAndHandlesUnavailableBrowser() {
        val intent = Intent(device.targetContext, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = device.startActivitySync(intent) as AppActivity
        val showSupport = mutableStateOf(false)
        val openedLink = mutableStateOf<String?>(null)
        val handler = object : UriHandler {
            override fun openUri(uri: String) {
                openedLink.value = uri
                throw IllegalArgumentException("No browser in the test fixture")
            }
        }
        val toolbar = object : TopBarComponent {
            override fun onLogoutClicked() = Unit
            override fun onRefreshClicked() = Unit
            override fun onSettingsClicked() = Unit
            override fun onSupportAuthorClicked() { showSupport.value = true }
            override fun onFilterClicked() = Unit
            override fun onSearchQueryChange(query: String) = Unit
        }
        device.runOnMainSync {
            activity.setContent {
                CompositionLocalProvider(
                    LocalPlatformConfiguration provides PlatformConfiguration(activity, Platform.Android),
                    LocalUriHandler provides handler,
                ) {
                    AppTheme(false) {
                        MainTopAppBar(toolbar, onMenuClick = {})
                        if (showSupport.value) SupportAuthorDialog { showSupport.value = false }
                    }
                }
            }
        }
        val url = "https://pay.cloudtips.ru/p/ac77ec33"
        try {
            tap("Дополнительные действия")
            waitForLabel("Настройки")
            tap("Сказать спасибо")
            waitForLabel("QR-код для поддержки автора")
            tap(url)
            waitForLabel("Ссылка не открылась. Отсканируй QR-код камерой телефона.")
            org.junit.Assert.assertEquals(url, openedLink.value)
            tap("Закрыть")
            compose.waitUntil(timeoutMillis = 10_000) { !visible("QR-код для поддержки автора") }
        } finally {
            device.runOnMainSync { activity.finish() }
        }
    }

    private fun rotate(activity: AppActivity, requestedOrientation: Int, expectedOrientation: Int) {
        device.runOnMainSync { activity.requestedOrientation = requestedOrientation }
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.runOnIdle { activity.resources.configuration.orientation == expectedOrientation }
        }
    }

    private fun byLabel(label: String) = hasText(label) or hasContentDescription(label)

    private fun visible(label: String): Boolean =
        compose.onAllNodes(byLabel(label)).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

    private fun waitForLabel(label: String) =
        compose.waitUntil(timeoutMillis = 10_000) { visible(label) }

    private fun showControls(label: String) {
        if (!visible(label)) {
            compose.onRoot().performTouchInput { click(Offset(width * .2f, height * .55f)) }
        }
        waitForLabel(label)
    }

    private fun tap(label: String) {
        waitForLabel(label)
        compose.onNode(byLabel(label)).performTouchInput { click() }
    }

    private fun displaysVideo(): Boolean {
        val screenshot = device.uiAutomation.takeScreenshot() ?: return false
        return try {
            // The upper-left patch of the fixture is blue. Sample inside the letterboxed video.
            val x = screenshot.width * 16 / 100
            listOf(.43f, .46f, .49f).any { y ->
                val color = screenshot.getPixel(x, (screenshot.height * y).toInt())
                Color.green(color) > 28 && Color.blue(color) - Color.red(color) > 18
            }
        } finally {
            screenshot.recycle()
        }
    }
}
