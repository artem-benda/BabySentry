package com.bendaai.babysentry.ui.feeding

import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.Languages
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import kotlin.math.round

internal fun Double.shortNumber() = (round(this * 100) / 100).numberText()

@Composable
internal fun FeedingHistory(m: Model, child: Child) {
    val f = m.family
    val date = m.feedDate
    val days = m.feedDays
    val report =
        remember(Languages.current, m.historyRevision, child.id, date, days) { m.feedReport(child) }
    val total = report.total
    val periods = listOf(1, 7, 30)
    Heading(Strings.feedingHistory)
    Choices(
        listOf(Strings.day, Strings.period7Days, Strings.period30Days),
        periods.indexOf(days)
    ) { m.feedDays = periods[it] }
    DateLine(m, date, f.today(m.now), feeding = child.id) { m.feedDate = it }
    if (days > 1) Hint(Strings.familyLocalPeriod(date.shift(1 - days), date))
    Panel {
        if (total.rows.isEmpty()) {
            Hint(Strings.noBreastfeedingFormulaOrExpressedMilk)
        } else {
            val formulaColor = colors.primary
            val milkColor = if (f.light) Color(0xff6042a2) else Color(0xffbdb0ff)
            Text(
                Strings.bottles0Ml((total.formula + total.milk).shortNumber()),
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(Strings.formula0Ml(total.formula.shortNumber()), color = formulaColor)
                Text(Strings.milk0Ml(total.milk.shortNumber()), color = milkColor)
            }
            if (total.missing > 0) Hint(Strings.missingVolume0OnlyRecordedMl(total.missing))
            Text(
                Strings.feeds0Breast(total.rows.size) +
                        if (total.nursing in 1..59) Strings.durationSeconds(total.nursing) else duration(
                            total.nursing
                        )
            )
            Hint(Strings.averageStartToStartInterval + (total.averageGap?.let { duration(it) }
                ?: "—"))
            HorizontalDivider()
            FeedingChart(m, report, formulaColor, milkColor)
        }
    }
    if (total.rows.isNotEmpty()) {
        Panel {
            var count by remember(report) { mutableIntStateOf(15) }
            val rows = total.rows.asReversed()
            rows.take(count).forEachIndexed { index, entry ->
                val event = entry.event
                if (days > 1 && (index == 0 || f.today(rows[index - 1].event.start) != f.today(event.start))) {
                    Text(f.today(event.start).toString(), fontWeight = FontWeight.SemiBold)
                }
                EventLine(child, event, f.zone, m.now) { m.edit(event) }
                entry.gap?.let { Hint(Strings.sincePreviousFeeding0(duration(it))) }
                HorizontalDivider()
            }
            if (rows.size > count) Action(Strings.showMore0(rows.size - count)) { count += 15 }
        }
    }
}

private class FeedPoint(val label: String, val values: FeedSummary, val open: () -> Unit)

@Composable
private fun FeedingChart(m: Model, report: FeedReport, formulaColor: Color, milkColor: Color) {
    val daily = report.days.size == 1
    val labels = listOf(
        Strings.volume,
        Strings.breast,
        Strings.interval
    ) + if (daily) emptyList() else listOf(Strings.count)
    var metric by remember(daily) { mutableIntStateOf(if (report.total.rows.all { it.event.food == Food.BREAST }) 1 else 0) }
    Choices(labels, metric) { metric = it }
    val points = remember(report) {
        if (daily) report.total.rows.map { row ->
            FeedPoint(
                row.event.start.hm(m.family.zone),
                FeedSummary(listOf(row))
            ) { m.edit(row.event) }
        } else report.days.map { (day, values) ->
            FeedPoint(day.toString().takeLast(5).split("-").reversed().joinToString("."), values) {
                m.feedDate = day
                m.feedDays = 1
            }
        }
    }

    fun FeedSummary.value(): Double? = when (metric) {
        0 -> if (rows.any { it.event.amount != null && it.event.unit == VolumeUnit.ML }) formula + milk else null
        1 -> nursing.takeIf { it > 0 }?.toDouble()
        2 -> averageGap?.toDouble()
        else -> rows.size.takeIf { it > 0 }?.toDouble()
    }

    val maximum = points.mapNotNull { it.values.value() }.maxOrNull()?.coerceAtLeast(1.0)
    if (maximum == null) {
        Hint(Strings.noDataForThisChart)
        return
    }
    val unit = when (metric) {
        0 -> Strings.volumeMl
        1 -> Strings.timeAtBreastMin
        2 -> if (daily) Strings.intervalMin else Strings.averageIntervalMin
        else -> Strings.feedCount
    }
    Hint(unit + if (daily) Strings.tapTimeToEdit else Strings.tapDateToViewDay)
    val scroll = rememberScrollState()
    LaunchedEffect(report, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    val progress = revealProgress(report to metric, duration = 420)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxOf(48.dp, (maxWidth - 4.dp * (points.size - 1)) / points.size)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            points.forEach { point ->
                val summary = point.values
                val value = summary.value()
                val label = when {
                    value == null -> "—"
                    metric == 1 || metric == 2 -> (value / 60).shortNumber()
                    else -> value.shortNumber()
                }
                val detail = if (metric == 0 && value != null)
                    Strings.formula0MlExpressedMilk1(
                        summary.formula.shortNumber(),
                        summary.milk.shortNumber()
                    ) else "$unit · $label"
                Column(
                    Modifier.widthIn(min = width)
                        .clickable(
                            onClickLabel = if (daily) Strings.editEntry else Strings.openDay,
                            onClick = point.open
                        )
                        .semantics { contentDescription = "${point.label}, $detail" },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(label, fontSize = 12.sp)
                    Box(
                        Modifier.width(minOf(48.dp, width * 0.65f)).height(108.dp)
                            .clip(RoundedCornerShape(6.dp)).background(colors.surfaceVariant),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        if (value != null && value > 0) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .fillMaxHeight((value / maximum).toFloat() * progress.value)
                            ) {
                                fun part(amount: Double) = Modifier.fillMaxWidth()
                                    .weight((amount / value).toFloat().coerceAtLeast(0.0001f))
                                if (metric == 0 && summary.milk > 0) Box(
                                    part(summary.milk).background(
                                        milkColor
                                    )
                                )
                                val base = if (metric == 0) summary.formula else value
                                if (base > 0) Box(part(base).background(formulaColor))
                            }
                        }
                    }
                    Text(point.label, fontSize = 12.sp)
                }
            }
        }
    }
}
