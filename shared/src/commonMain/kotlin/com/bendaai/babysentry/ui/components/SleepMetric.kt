package com.bendaai.babysentry.ui.components

import com.bendaai.babysentry.Strings
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bendaai.babysentry.domain.sleep.*

internal val sleepBreakdownSources
    get() = listOf(
        Strings.chopDayAndNight to "https://www.chop.edu/primary-care/infant-sleep",
        Strings.hseNaps to "https://www.hse.ie/babies-children/sleep/naps-babies-and-toddlers/",
        Strings.hseFrom6Months to "https://www2.hse.ie/babies-children/sleep/childs-sleep-needs-6-months-2-years/",
        Strings.hseFromTwoYears to "https://www2.hse.ie/babies-children/sleep/2-to-5-years/"
    )

internal fun Reference.caption(metric: Int): String {
    val unit = when {
        metric == 3 -> ""
        low % 60 == 0 && high % 60 == 0 -> Strings.hr
        else -> Strings.min
    }
    val divisor = if (unit == Strings.hr) 60 else 1
    val amount = if (low == high) "≈ ${low / divisor}" else "${low / divisor}–${high / divisor}"
    return amount + unit
}

@Composable
internal fun SleepMetric(report: Report, metric: Int, tint: Color) {
    val label = when (metric) {
        0 -> Strings.dailyTotal
        1 -> Strings.day
        2 -> Strings.night
        else -> Strings.naps
    }
    val value = report.value(metric)
    val fact = when {
        !report.hasSleep -> "—"
        metric == 3 -> report.count.toString()
        else -> duration(value.toLong() * 60).removeSuffix(Strings.zeroMinutesSuffix)
    }
    val ref = report.reference(metric)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Hint(label)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                fact, Modifier.padding(end = 4.dp), fontSize = 14.sp, lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (ref != null) {
                val caption = ref.caption(metric)
                Text(
                    caption,
                    Modifier.clearAndSetSemantics {
                        contentDescription = Strings.referenceValue(caption)
                    },
                    color = colors.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }
        if (ref != null) {
            val track = colors.outlineVariant
            val marker = colors.onSurface
            val limit = maxOf(value, ref.high * 1.15f)
            val entrance = revealProgress(Unit, duration = 460, delay = 70 + metric * 35)
            val fraction = animateFloatAsState(
                value / limit,
                if (LocalMotion.current) tween(320) else snap(), label = label
            )
            Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                val unit = size.width / limit
                val radius = CornerRadius(2.5.dp.toPx())
                val top = Offset(0f, center.y - radius.y)
                drawRoundRect(track, top, Size(size.width, radius.y * 2), radius)
                val filled = size.width * fraction.value * entrance.value
                if (filled > 0) drawRoundRect(tint, top, Size(filled, radius.y * 2), radius)
                val left = ref.low * unit
                val inset = 1.dp.toPx()
                if (ref.low == ref.high) {
                    drawLine(
                        marker,
                        Offset(left, inset),
                        Offset(left, size.height - inset),
                        2.dp.toPx()
                    )
                } else {
                    drawRoundRect(
                        marker, Offset(left, inset),
                        Size((ref.high - ref.low) * unit, size.height - 2 * inset), radius,
                        style = Stroke(inset)
                    )
                }
            }
        }
    }
}
