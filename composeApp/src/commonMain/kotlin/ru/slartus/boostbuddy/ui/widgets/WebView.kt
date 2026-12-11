package ru.slartus.boostbuddy.ui.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal enum class WebPageStatus { Loading, Ready, Failed }

@Composable
internal expect fun WebView(
    url: String,
    onCookieChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onPageStatusChange: (WebPageStatus) -> Unit = {},
    onExitWebFocus: () -> Unit = {},
)
