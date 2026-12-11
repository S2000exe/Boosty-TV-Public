package ru.slartus.boostbuddy.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import ru.slartus.boostbuddy.resources.Res
import ru.slartus.boostbuddy.resources.support_author_qr
import ru.slartus.boostbuddy.ui.common.isTvPlatform
import ru.slartus.boostbuddy.ui.tv.TvAction
import ru.slartus.boostbuddy.ui.tv.TvMeta
import ru.slartus.boostbuddy.ui.tv.TvPanel

private const val supportUrl = "https://pay.cloudtips.ru/p/ac77ec33"
private const val title = "Сказать спасибо"
private const val message = "Если приложение пригодилось, ты можешь поддержать автора."
private const val linkError = "Ссылка не открылась. Отсканируй QR-код камерой телефона."

@Composable
internal fun SupportAuthorDialog(onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    var showLinkError by remember { mutableStateOf(false) }
    val openLink = {
        showLinkError = try {
            uriHandler.openUri(supportUrl)
            false
        } catch (_: IllegalArgumentException) {
            true
        }
    }

    if (isTvPlatform()) {
        TvPanel(title, onDismiss) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TvMeta(message)
                SupportQrCode()
                TvAction(supportUrl, openLink)
                if (showLinkError) TvMeta(linkError)
            }
        }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(message)
                    SupportQrCode()
                    TextButton(onClick = openLink) { Text(supportUrl) }
                    if (showLinkError) Text(linkError)
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
        )
    }
}

@Composable
private fun SupportQrCode() {
    Image(
        painter = painterResource(Res.drawable.support_author_qr),
        contentDescription = "QR-код для поддержки автора",
        modifier = Modifier.size(192.dp),
    )
}
