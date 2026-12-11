package ru.slartus.boostbuddy.ui.tv

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun TvBrand() {
    Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
        TvBrandMark(Modifier.size(35.dp))
        Text("Boosty TV", color = TvDesign.text, fontSize = 26.sp, lineHeight = 32.sp,
            letterSpacing = (-.65).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun TvBrandMark(modifier: Modifier) {
    val play = remember {
        Path().apply {
            moveTo(44f, 29f)
            cubicTo(44f, 26f, 46f, 24f, 49f, 26f)
            lineTo(79f, 47f)
            cubicTo(82f, 49f, 82f, 51f, 79f, 53f)
            lineTo(49f, 74f)
            cubicTo(46f, 76f, 44f, 74f, 44f, 71f)
            close()
        }
    }
    Canvas(modifier) {
        val scaleX = size.width / 100f
        val scaleY = size.height / 100f
        withTransform({ scale(scaleX, scaleY, Offset.Zero) }) {
            val inset = Offset(3f, 3f)
            val square = Size(94f, 94f)
            val corner = CornerRadius(23f)
            drawRoundRect(
                Brush.linearGradient(
                    0f to Color(0xFFFF5665), .53f to Color(0xFFD61D3D), 1f to Color(0xFF930C26),
                    end = Offset(98f, 100f),
                ),
                topLeft = inset, size = square, cornerRadius = corner,
            )
            drawRoundRect(Color.White.copy(alpha = .24f), topLeft = inset, size = square,
                cornerRadius = corner, style = Stroke(width = 1.25f))
            drawPath(play, Color.White)
            drawRoundRect(Color.White, Offset(26f, 41f), Size(12f, 6.3f), CornerRadius(3.15f))
            drawRoundRect(Color.White, Offset(20f, 52.5f), Size(18f, 6.3f), CornerRadius(3.15f))
        }
    }
}
