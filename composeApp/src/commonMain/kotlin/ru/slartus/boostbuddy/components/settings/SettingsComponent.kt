package ru.slartus.boostbuddy.components.settings

import androidx.compose.runtime.Stable
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import kotlinx.coroutines.launch
import ru.slartus.boostbuddy.components.BaseComponent
import ru.slartus.boostbuddy.data.Inject
import ru.slartus.boostbuddy.data.analytic.analytics
import ru.slartus.boostbuddy.data.log.logger
import ru.slartus.boostbuddy.data.repositories.AppSettings
import ru.slartus.boostbuddy.data.repositories.SettingsRepository
import ru.slartus.boostbuddy.utils.BufferLoggingTracker
import ru.slartus.boostbuddy.utils.PlatformConfiguration

@Stable
interface SettingsComponent {
    val viewStates: Value<SettingsViewState>
    fun onUseSystemPlayerClicked(value: Boolean)
    fun onDebugLogClicked(value: Boolean)
    fun onSendLogClicked()
    fun onSetDarkModeClicked(value: Boolean)
}

data class SettingsViewState(
    val appSettings: AppSettings
)

internal class SettingsComponentImpl(
    componentContext: ComponentContext,
) : BaseComponent<SettingsViewState, Any>(componentContext, SettingsViewState(AppSettings.Default)),
    SettingsComponent {
    private val settingsRepository by Inject.lazy<SettingsRepository>()
    private val platformConfiguration by Inject.lazy<PlatformConfiguration>()
    private val bufferLoggingTracker by Inject.lazy<BufferLoggingTracker>()

    init {
        subscribeSettings()
    }

    private fun subscribeSettings() {
        scope.launch {
            settingsRepository.appSettingsFlow.collect {
                viewState = viewState.copy(appSettings = it)
            }
        }
    }

    override fun onUseSystemPlayerClicked(value: Boolean) {
        scope.launch {
            settingsRepository.setUseSystemVideoPlayer(value)
        }
    }

    override fun onDebugLogClicked(value: Boolean) {
        scope.launch {
            settingsRepository.setDebugLog(value)
        }
    }

    override fun onSendLogClicked() {
        analytics.trackEvent("settings_menu", mapOf("action" to "send_log"))
        scope.launch {
            runCatching {
                platformConfiguration.shareFile(bufferLoggingTracker.getLogPath())
            }.onFailure {
                logger.e("onSendLogClicked", it)
            }
        }
    }

    override fun onSetDarkModeClicked(value: Boolean) {
        scope.launch {
            settingsRepository.setDarkMode(value)
        }
    }
}
