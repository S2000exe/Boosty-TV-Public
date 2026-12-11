package ru.slartus.boostbuddy.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip

@Composable
internal actual fun TvSurface(onClick: () -> Unit, modifier: Modifier, selected: Boolean, scaleOnFocus: Float, pill: Boolean, content: @Composable () -> Unit) {
    Box(modifier.clip(if (pill) TvDesign.pill else TvDesign.shape)
        .background(if (selected) TvDesign.accent else TvDesign.surface)
        .clickable(onClick = onClick)) { content() }
}
