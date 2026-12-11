package ru.slartus.boostbuddy.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Alignment.Companion.CenterVertically
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock
import ru.slartus.boostbuddy.components.auth.AuthComponent
import ru.slartus.boostbuddy.components.auth.AuthViewState
import ru.slartus.boostbuddy.ui.common.BackHandlerEffect
import ru.slartus.boostbuddy.ui.common.CenteredScrollableColumn
import ru.slartus.boostbuddy.ui.common.isTvPlatform
import ru.slartus.boostbuddy.ui.widgets.WebView

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuthScreen(component: AuthComponent) {
    val state by component.viewStates.subscribeAsState()
    if (isTvPlatform()) {
        TvAuthScreen(state, component)
        return
    }
    if (state.mode == AuthViewState.Mode.Start) {
        AuthStartContent(component = component, showQrLogin = state.isQrLoginAvailable)
        return
    }
    val onBack: () -> Unit = if (state.mode == AuthViewState.Mode.EnterSmsCode) {
        component::onBackToPhoneClick
    } else {
        component::onBackToStartClick
    }
    BackHandlerEffect(enabled = true, block = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Авторизация", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    if (state.isQrLoginAvailable) {
                        QrLoginIconButton(onClick = component::onQrLoginClick)
                    }
                    if (state.mode == AuthViewState.Mode.WebView) {
                        IconButton(onClick = component::onSwitchToPhoneLoginClick) {
                            Icon(
                                imageVector = Icons.Filled.Phone,
                                contentDescription = "Вход по телефону"
                            )
                        }
                        IconButton(onClick = component::onReloadClick) {
                            Icon(
                                imageVector = Icons.Filled.Repeat,
                                contentDescription = "Повторить"
                            )
                        }
                    } else {
                        IconButton(onClick = component::onSwitchToWebViewClick) {
                            Icon(
                                imageVector = Icons.Filled.Public,
                                contentDescription = "Вход через сайт"
                            )
                        }
                    }
                }

            )
        },
    ) { innerPadding ->
        if (state.mode != AuthViewState.Mode.WebView) {
            PhoneAuthContent(
                state = state,
                component = component,
                modifier = Modifier.padding(innerPadding).fillMaxSize()
            )
            return@Scaffold
        }
        Column(Modifier.padding(innerPadding).fillMaxSize()) {
            Text(
                "После входа на сайте приложение откроется автоматически. Разрешите cookies, если сайт попросит.",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            WebView(
                url = state.url,
                modifier = Modifier.fillMaxWidth().weight(1f),
                onCookieChange = component::onCookiesChanged,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhoneAuthContent(
    state: AuthViewState,
    component: AuthComponent,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        when (state.mode) {
            AuthViewState.Mode.EnterPhone -> {
                Text("Введите номер телефона")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.phone,
                    onValueChange = component::onPhoneChanged,
                    label = { Text("Номер телефона") },
                    singleLine = true,
                    enabled = !state.isLoading,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = component::onSendSmsCodeClick,
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    } else {
                        Text("Получить код")
                    }
                }
            }

            AuthViewState.Mode.EnterSmsCode -> {
                Text("Код отправлен. Проверьте сообщения в приложении Boosty, свои мессенджеры или смс")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.smsCode,
                    onValueChange = component::onSmsCodeChanged,
                    label = { Text("Код") },
                    singleLine = true,
                    enabled = !state.isLoading,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = component::onConfirmSmsCodeClick,
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    } else {
                        Text("Войти")
                    }
                }
                Spacer(Modifier.height(8.dp))
                val secondsLeft = rememberResendSeconds(state.resendAvailableAtEpochMs)
                if (secondsLeft > 0) {
                    Text("Повторная отправка через $secondsLeft сек")
                } else {
                    OutlinedButton(
                        onClick = component::onResendSmsCodeClick,
                        enabled = !state.isLoading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Выслать повторно")
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = component::onBackToPhoneClick,
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Изменить номер")
                }
            }

            AuthViewState.Mode.Start,
            AuthViewState.Mode.WebView -> Unit
        }
        val errorMessage = state.errorMessage
        if (errorMessage != null) {
            AlertDialog(
                onDismissRequest = component::onDismissError,
                confirmButton = {
                    Button(onClick = component::onDismissError) { Text("ОК") }
                },
                title = { Text("Ошибка") },
                text = { Text(errorMessage) }
            )
        }
    }
}

@Composable
private fun QrLoginIconButton(onClick: () -> Unit) {
    IconButton(
        modifier = Modifier.testTag(AuthScreenTestTags.BUTTON_QR_LOGIN),
        onClick = onClick,
    ) {
        Icon(
            imageVector = Icons.Filled.QrCode2,
            contentDescription = "Войти по QR-коду",
        )
    }
}

@Composable
private fun AuthStartContent(component: AuthComponent, showQrLogin: Boolean) {
    CenteredScrollableColumn(
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
    ) {
        Text("Войти в Boosty", style = MaterialTheme.typography.headlineMedium)
        AuthStartCard(
            modifier = Modifier.testTag(AuthScreenTestTags.START_CARD_PHONE),
            icon = Icons.Filled.Phone,
            title = "По номеру телефона",
            description = "Получите код и введите его в приложении",
            isPrimary = true,
            onClick = component::onSwitchToPhoneLoginClick,
        )
        AuthStartCard(
            modifier = Modifier.testTag(AuthScreenTestTags.START_CARD_WEB),
            icon = Icons.Filled.Public,
            title = "Через сайт",
            description = "Вход на сайте Boosty",
            isPrimary = false,
            onClick = component::onSwitchToWebViewClick,
        )
        if (showQrLogin) {
            OutlinedButton(onClick = component::onQrLoginClick) {
                Text("Войти по QR-коду")
            }
        }
    }
}

@Composable
private fun AuthStartCard(
    icon: ImageVector,
    title: String,
    description: String,
    isPrimary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(min = 96.dp),
        colors = if (isPrimary) {
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        } else {
            CardDefaults.cardColors()
        },
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(32.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(text = description, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun computeSecondsLeft(resendAtEpochMs: Long?): Int {
    if (resendAtEpochMs == null) return 0
    val diff = resendAtEpochMs - Clock.System.now().toEpochMilliseconds()
    return if (diff <= 0) 0 else ((diff + 999) / 1000).toInt()
}

@Composable
internal fun rememberResendSeconds(resendAtEpochMs: Long?): Int {
    val secondsLeft by produceState(computeSecondsLeft(resendAtEpochMs), resendAtEpochMs) {
        while (true) {
            value = computeSecondsLeft(resendAtEpochMs)
            if (value <= 0) break
            delay(1_000)
        }
    }
    return secondsLeft
}

internal object AuthScreenTestTags {
    private const val NAME = "auth"
    const val START_CARD_PHONE = "${NAME}_start_card_phone"
    const val START_CARD_WEB = "${NAME}_start_card_web"
    const val START_LINK_PHONE_NUMBER = "${NAME}_start_link_phone_number"
    const val BUTTON_QR_LOGIN = "${NAME}_button_qr_login"
}
