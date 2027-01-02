package com.bendaai.babysentry.ui.today

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.ui.components.revealProgress
import kotlin.math.PI
import kotlin.math.sin

@Composable
internal fun NightSky(sky: ColorScheme, modifier: Modifier) {
    val progress = revealProgress(Unit, duration = 3200, easing = LinearEasing)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val t = progress.value
        val rise = LinearOutSlowInEasing.transform((t * 3.2f).coerceAtMost(1f))
        val moon = Offset(w - 30.dp.toPx(), h * 0.42f + (1f - rise) * 32.dp.toPx())
        val radius = 17.dp.toPx()
        val gold = Color(0xffffedb8)
        drawCircle(
            Brush.radialGradient(listOf(gold.copy(alpha = 0.25f), gold.copy(alpha = 0f)), moon, radius * 2.4f),
            radius * 2.4f, moon,
        )
        repeat(28) { i ->
            val position = Offset(w * (0.64f + (i * 23 % 35) / 100f), h * (0.06f + ((i * i * 19 + 7 * i) % 79) / 100f))
            if ((position - moon).getDistance() > radius * 1.15f) {
                val flicker = sin(PI * t).toFloat() * sin(PI * (4 * t + i * 0.28)).toFloat()
                val color = Color.White.copy(alpha = 0.57f + flicker * 0.38f)
                val r = (0.75f + i % 3 * 0.23f + 0.32f * flicker).dp.toPx()
                drawCircle(color, r, position)
                if (i % 6 == 0) {
                    val ray = Offset(0f, r * 3.5f)
                    drawLine(color, position - ray, position + ray, r)
                    drawLine(color, position - Offset(ray.y, 0f), position + Offset(ray.y, 0f), r)
                }
            }
        }
        // A single short trail passes above the horizon and fades out.
        if (t in 0.25f..0.55f) {
            val p = (t - 0.25f) / 0.3f
            val head = Offset(w - (68f + 66f * p).dp.toPx(), h * (0.04f + 0.54f * p))
            val tail = head + Offset(42.dp.toPx(), -h * 0.25f)
            val color = Color.White.copy(alpha = sin(PI * p).toFloat().coerceIn(0f, 1f))
            drawLine(Brush.linearGradient(listOf(color, Color.Transparent), head, tail), head, tail, 1.4.dp.toPx())
            drawCircle(color, 1.8.dp.toPx(), head)
        }
        val disk = Path().apply { addOval(Rect(moon, radius)) }
        val shade = Path().apply { addOval(Rect(moon + Offset(radius * 0.43f, -radius * 0.32f), radius * 0.95f)) }
        drawPath(Path.combine(PathOperation.Difference, disk, shade), gold)
        val drift = 26.dp.toPx() * (1f - rise)
        drawPath(Path().apply {
            moveTo(w * 0.34f, h)
            cubicTo(w * 0.58f + drift, h * 0.33f, w * 0.7f, h * 1.12f, w, h * 0.62f)
            lineTo(w, h)
            close()
        }, sky.surface.copy(alpha = 0.52f))
        drawPath(Path().apply {
            moveTo(w * 0.25f, h)
            cubicTo(w * 0.61f - drift, h * 0.61f, w * 0.62f, h * 1.22f, w, h * 0.76f)
            lineTo(w, h)
            close()
        }, sky.background.copy(alpha = 0.65f))
    }
}
