package ru.slartus.boostbuddy.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import ru.slartus.boostbuddy.components.settings.SettingsComponent
import ru.slartus.boostbuddy.ui.common.LocalPlatformConfiguration
import ru.slartus.boostbuddy.ui.common.rememberTvInitialFocus
import ru.slartus.boostbuddy.ui.theme.LocalThemeIsDark

@Composable
internal fun TvPanel(
    title: String,
    onDismiss: () -> Unit,
    focusClose: Boolean = true,
    closeLabel: String = "Закрыть",
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier.widthIn(max = 660.dp).fillMaxWidth(.86f).heightIn(max = 472.dp)
                .background(Brush.verticalGradient(listOf(TvDesign.raised, TvDesign.surface)), TvDesign.panel)
                .border(1.dp, TvDesign.hairline, TvDesign.panel).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                key(closeLabel) {
                    val closeFocus = if (focusClose) rememberTvInitialFocus() else null
                    TvAction(closeLabel, onDismiss, if (closeFocus != null) Modifier.focusRequester(closeFocus) else Modifier)
                }
                TvSection(title)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

@Composable
internal fun TvSettingsPanel(component: SettingsComponent, onDismiss: () -> Unit) {
    val state by component.viewStates.subscribeAsState()
    val platform = LocalPlatformConfiguration.current
    val dark by LocalThemeIsDark.current
    TvPanel("Настройки", onDismiss) {
        TvAction(if (dark) "Включить светлую тему" else "Включить тёмную тему",
            { component.onSetDarkModeClicked(!dark) }, Modifier.fillMaxWidth())
        TvAction(if (state.appSettings.debugLog) "Отключить сбор логов" else "Включить сбор логов",
            { component.onDebugLogClicked(!state.appSettings.debugLog) }, Modifier.fillMaxWidth())
        if (state.appSettings.debugLog) TvAction("Отправить лог", component::onSendLogClicked, Modifier.fillMaxWidth())
        TvMeta("Boosty TV · ${platform.appVersion}")
    }
}
