package ru.slartus.boostbuddy.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.slartus.boostbuddy.components.auth.AuthComponent
import ru.slartus.boostbuddy.components.auth.AuthViewState
import ru.slartus.boostbuddy.ui.common.BackHandlerEffect
import ru.slartus.boostbuddy.ui.common.keyboardAsState
import ru.slartus.boostbuddy.ui.common.rememberTvInitialFocus
import ru.slartus.boostbuddy.ui.tv.TvAction
import ru.slartus.boostbuddy.ui.tv.TvBrandMark
import ru.slartus.boostbuddy.ui.tv.TvDesign
import ru.slartus.boostbuddy.ui.tv.TvHeading
import ru.slartus.boostbuddy.ui.tv.TvMeta
import ru.slartus.boostbuddy.ui.tv.TvPage
import ru.slartus.boostbuddy.ui.tv.TvSection
import ru.slartus.boostbuddy.ui.tv.TvSurface
import ru.slartus.boostbuddy.ui.widgets.WebPageStatus
import ru.slartus.boostbuddy.ui.widgets.WebView

@Composable
internal fun TvAuthScreen(state: AuthViewState, component: AuthComponent) {
    val keyboardOpen by keyboardAsState()
    var lastChoice by rememberSaveable { mutableStateOf(AuthViewState.Mode.WebView) }
    val back = if (state.mode == AuthViewState.Mode.EnterSmsCode) {
        component::onBackToPhoneClick
    } else component::onBackToStartClick

    BackHandlerEffect(enabled = state.mode != AuthViewState.Mode.Start && !keyboardOpen) {
        if (!state.isLoading) back()
    }

    when (state.mode) {
        AuthViewState.Mode.Start -> TvPage {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                TvBrandMark(Modifier.size(58.dp))
                TvHeading("Войти в Boosty")
            }
            TvMeta("Выберите способ входа")
            val focus = rememberTvInitialFocus()
            Row(
                modifier = Modifier.widthIn(max = 820.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AuthMethod(
                    title = "Через сайт Boosty",
                    details = "Вход через Google и другие способы на сайте.",
                    modifier = Modifier.weight(1f)
                        .then(if (lastChoice == AuthViewState.Mode.WebView) Modifier.focusRequester(focus) else Modifier)
                        .testTag(AuthScreenTestTags.START_CARD_WEB),
                    onClick = {
                        lastChoice = AuthViewState.Mode.WebView
                        component.onSwitchToWebViewClick()
                    },
                )
                AuthMethod(
                    title = "По номеру телефона",
                    details = "Введите номер и получите код подтверждения.",
                    modifier = Modifier.weight(1f)
                        .then(if (lastChoice == AuthViewState.Mode.EnterPhone) Modifier.focusRequester(focus) else Modifier)
                        .testTag(AuthScreenTestTags.START_CARD_PHONE),
                    onClick = {
                        lastChoice = AuthViewState.Mode.EnterPhone
                        component.onSwitchToPhoneLoginClick()
                    },
                )
            }
        }

        AuthViewState.Mode.WebView -> TvWebAuth(state, component)
        AuthViewState.Mode.EnterPhone, AuthViewState.Mode.EnterSmsCode -> TvPhoneAuth(state, component, back)
    }
}

@Composable
private fun AuthMethod(title: String, details: String, modifier: Modifier, onClick: () -> Unit) {
    TvSurface(onClick, modifier.heightIn(min = 128.dp), selected = false, scaleOnFocus = 1.04f) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TvSection(title)
            Text(details, color = TvDesign.muted, fontSize = 16.sp, lineHeight = 22.sp)
        }
    }
}

@Composable
private fun TvWebAuth(state: AuthViewState, component: AuthComponent) {
    val toolbar = remember { FocusRequester() }
    var status by remember { mutableStateOf(WebPageStatus.Loading) }
    TvPage {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TvAction("Способы входа", component::onBackToStartClick, Modifier.focusRequester(toolbar))
            TvAction("Обновить сайт", component::onReloadClick)
        }
        val hint = when (status) {
            WebPageStatus.Loading -> "Загружаем сайт Boosty…"
            WebPageStatus.Ready -> "Стрелки двигают курсор · OK нажимает · ↑ у верхнего края возвращает к кнопкам"
            WebPageStatus.Failed -> "Сайт не загрузился. Нажмите «Обновить сайт» или выберите вход по телефону."
        }
        Text(hint, color = if (status == WebPageStatus.Failed) TvDesign.error else TvDesign.muted,
            fontSize = 15.sp, lineHeight = 20.sp)
        Text("После входа на сайте приложение откроется автоматически.",
            color = TvDesign.text, fontSize = 15.sp, lineHeight = 20.sp)
        WebView(
            url = state.url,
            onCookieChange = component::onCookiesChanged,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(bottom = 24.dp),
            onPageStatusChange = {
                status = it
                if (it == WebPageStatus.Failed) toolbar.requestFocus()
            },
            onExitWebFocus = { toolbar.requestFocus() },
        )
    }
}

@Composable
private fun TvPhoneAuth(state: AuthViewState, component: AuthComponent, back: () -> Unit) {
    val enteringCode = state.mode == AuthViewState.Mode.EnterSmsCode
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val backFocus = rememberTvInitialFocus()
    val value = if (enteringCode) state.smsCode else state.phone
    val submit = {
        if (!state.isLoading && value.isNotBlank()) {
            keyboard?.hide()
            if (enteringCode) component.onConfirmSmsCodeClick() else component.onSendSmsCodeClick()
        }
    }
    TvPage {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            TvAction(if (enteringCode) "Изменить номер" else "Способы входа", { if (!state.isLoading) back() },
                Modifier.focusRequester(backFocus))
            TvHeading(if (enteringCode) "Введите код" else "Введите номер телефона")
        }
        Column(
            modifier = Modifier.weight(1f).widthIn(max = 510.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (enteringCode) {
                Text("Код придёт в Boosty, мессенджер или СМС.", color = TvDesign.muted, fontSize = 16.sp)
            }
            OutlinedTextField(
                value = value,
                onValueChange = if (enteringCode) component::onSmsCodeChanged else component::onPhoneChanged,
                label = { Text(if (enteringCode) "Код подтверждения" else "Номер телефона") },
                enabled = !state.isLoading,
                singleLine = true,
                shape = TvDesign.shape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TvDesign.text,
                    focusedTextColor = TvDesign.text,
                    unfocusedTextColor = TvDesign.text,
                    focusedLabelColor = TvDesign.text,
                    unfocusedLabelColor = TvDesign.muted,
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (enteringCode) KeyboardType.NumberPassword else KeyboardType.Phone,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                        Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
                        else -> false
                    }
                },
            )
            state.errorMessage?.let { Text(it, color = TvDesign.error, fontSize = 16.sp) }
            if (state.isLoading) {
                CircularProgressIndicator(color = TvDesign.accent)
                TvMeta(if (enteringCode) "Проверяем код…" else "Запрашиваем код…")
            } else {
                TvAction(if (enteringCode) "Войти" else "Получить код", submit, selected = true)
                if (enteringCode) {
                    val seconds = rememberResendSeconds(state.resendAvailableAtEpochMs)
                    if (seconds > 0) TvMeta("Новый код можно запросить через $seconds сек")
                    else TvAction("Отправить код снова", component::onResendSmsCodeClick)
                }
            }
        }
    }
}
