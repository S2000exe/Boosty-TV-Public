package ru.slartus.boostbuddy.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface

@Composable
internal actual fun TvSurface(onClick: () -> Unit, modifier: Modifier, selected: Boolean, scaleOnFocus: Float, pill: Boolean, content: @Composable () -> Unit) {
    val shape = if (pill) TvDesign.pill else TvDesign.shape
    val normal = if (selected) TvDesign.accent else TvDesign.surface
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { role = Role.Button },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = normal,
            focusedContainerColor = if (selected) normal else TvDesign.raised,
            pressedContainerColor = if (selected) normal else TvDesign.raised,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = scaleOnFocus),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, TvDesign.hairline), shape = shape),
            focusedBorder = Border(BorderStroke(3.dp, TvDesign.text), shape = shape),
            pressedBorder = Border(BorderStroke(3.dp, TvDesign.accent), shape = shape),
        ),
    ) { content() }
}
