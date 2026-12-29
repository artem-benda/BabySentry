package com.bendaai.babysentry.ui.sleepstats

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onVisibilityChanged
import kotlin.math.abs
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*

private val metrics = listOf("Всего за сутки","Дневной сон","Ночной сон","Дневные сны")
private fun format(value: Int, metric: Int) = if (metric == 3) "$value" else duration(value * 60L)

@Composable
fun SleepStatsScreen(m: Model) {
    val f = m.family
    val current = f.reportDate(m.now)
    val dates = (1-m.days..0).map { m.reportDate.shift(it) }
    val selected = if (m.selected in dates) m.selected else dates.last()
    val previous = dates.map { it.shift(-m.days) }
    val history = remember(m.historyRevision, dates) {
        m.period(f.bounds(minOf(previous.first(), dates.first().shift(-3))).first, f.bounds(dates.last()).second)
    }
    val reports = remember(history, dates, m.now / 60) {
        f.children.associateWith { c -> dates.map { history.report(c, it, m.now) } }
    }
    val scroll = rememberScrollState()
    val selection = animateFloatAsState(dates.indexOf(selected).toFloat(),
        if (LocalMotion.current) tween(225) else snap(), label = "Дата на графике")
    LaunchedEffect(m.days) { scroll.scrollTo(scroll.maxValue) }
    Heading("Статистика сна")
    val periods = listOf(1,7,30)
    Choices(listOf("День","7 дней","30 дней"),periods.indexOf(m.days)) {
        m.days = periods[it]
        m.selected = m.reportDate
    }
    DateLine(m, m.reportDate,current, report = true) { m.reportDate = it; m.selected = it }
    ChangingText(f.periodLabel(selected)) { Hint("Выбрано • $it") }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 600.dp
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            reports.forEach { (c,rows) ->
                val r = rows.first { it.date == selected }
                Panel(Modifier.widthIn(min = 156.dp * LocalDensity.current.fontScale).weight(1f),compact) {
                    Text("${c.symbol} ${c.name}", color = c.tint())
                    SleepMetric(r, 0, c.tint())
                    Hint(r.status)
                    if (c.compare) {
                        val evaluated = rows.count { it.evaluated }
                        if (evaluated > 0) Hint("В диапазоне ${rows.count { it.within }} из $evaluated")
                        val debt = remember(history, selected, current, c) { history.debt(c, selected, m.now) }
                        if (debt.isNotEmpty()) Hint("Недобор ${duration(debt.sum())} за ${debt.size} из 3 суток")
                    }
                    if (r.finished && selected.toString() >= c.birth) {
                        Action(if (r.confirmed && r.hasSleep) "Проверено" else "Проверить") {
                            m.selected = selected
                            m.stack.add(Page.REPORT)
                        }
                    }
                }
            }
        }
    }
    val shared = remember(history, selected, m.now / 60) { history.sharedSleep(selected, m.now) }
    if (shared != null) {
        Panel {
            Text("Одновременный сон · " + if (shared.missing.isEmpty()) duration(shared.total) else "—",
                color = colors.primary)
            when {
                shared.missing.isNotEmpty() -> Hint("Нет записей сна · " + shared.missing.joinToString { it.name })
                shared.spans.isEmpty() -> Hint("За выбранные сутки сны не пересекались")
                else -> Hint(shared.spans.joinToString("  ·  ") { "${it.start.hm(f.zone)}–${it.end.hm(f.zone)}" })
            }
        }
    }
    Action("Открыть записи за $selected") {
        m.selected = selected
        m.stack.add(Page.REPORT)
    }
    Panel {
        Heading("Сравнение периодов")
        Hint("${dates.first()} — ${dates.last()} · предыдущие ${previous.first()} — ${previous.last()}")
        Hint("Средние за завершённые сутки с записями сна, включая неподтверждённые. Пробуждения — ночные паузы.")
        reports.forEach { (c, rows) ->
            val (recent, before) = remember(history, c, dates, current) {
                history.trends(c, rows) to history.trends(c, previous.map { history.report(c, it, m.now) })
            }
            Text("${c.symbol} ${c.name} · суток с записями ${recent.days}", color = c.tint())
            if (recent.missing > 0) Hint("Нет сна в дневнике за ${recent.missing} сут. Проверьте пропуски.")
            if (recent.days > 0) {
                val delta = before.average?.let { recent.average!! - it }
                val change = when {
                    delta == null -> "нет данных для сравнения"
                    delta == 0L -> "без изменений"
                    else -> (if (delta > 0) "+" else "−") + duration(kotlin.math.abs(delta))
                }
                Text("Сон за сутки · ${duration(recent.average!!)} ($change)")
                Hint("Отбой · ${recent.bedtime ?: "—"}   /   ранее ${before.bedtime ?: "—"}")
                Hint("Подъём · ${recent.rise ?: "—"}   /   ранее ${before.rise ?: "—"}")
                Hint("Пробуждения · ${recent.awakenings}   /   ранее ${if (before.days > 0) before.awakenings else "—"}")
            } else Hint("Нет завершённых суток с записями сна")
        }
    }
    Hint("Штриховка • неполные данные. Полоса или пунктир • ориентир. Нажмите на дату для подробностей.")
    metrics.forEachIndexed { metric, title ->
        // Charts below the fold start when first scrolled into view, once per period.
        var seen by remember(dates) { mutableStateOf(false) }
        val progress = if (seen) revealProgress(dates, duration = 580, easing = LinearEasing)
            else rememberUpdatedState(1f)
        Panel(Modifier.onVisibilityChanged(minFractionVisible = 0.35f) { if (it) seen = true }) {
            Heading(title)
            val limit = maxOf(listOf(1440f,600f,840f,5f)[metric],
                reports.values.flatten().maxOfOrNull { it.value(metric) } ?: 0f)
            val line = colors.onSurface
            if (metric == 0) Hint("Тёмная часть столбца — ночь, светлая — день")
            if (m.days > 1) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cell = maxOf(maxWidth/m.days, if (f.children.size == 3) 56.dp else 42.dp)
                    Row(Modifier.horizontalScroll(scroll)) {
                        dates.forEachIndexed { index,date ->
                            val highlight = colors.surfaceVariant
                            Column(Modifier.width(cell).drawBehind {
                                drawRect(highlight, alpha = (1f - abs(index - selection.value)).coerceAtLeast(0f))
                            }
                                .clickable { m.selected = date }.padding(3.dp)) {
                                Row(Modifier.height(128.dp),horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    reports.forEach { (c,rows) ->
                                        val r = rows[index]
                                        val tint = c.tint()
                                        val ref = reference(r.age,metric)
                                        val text = "${c.name} $date " + if (r.hasSleep)
                                            format(r.value(metric).toInt(),metric) else "нет записей"
                                        Canvas(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = text }) {
                                            val unit = size.height / limit
                                            val growth = barGrowth(progress.value, index, dates.size)
                                            val height = r.value(metric) * unit * growth
                                            val top = size.height-height
                                            if (r.hasSleep) {
                                                drawRect(tint, Offset(0f,top), Size(size.width,height))
                                                if (metric == 0) drawRect(tint.copy(alpha=.6f).compositeOver(Color.Black),
                                                    Offset(0f,size.height - r.night / 60f * unit * growth), Size(size.width, r.night / 60f * unit * growth))
                                                if (!r.finished || !r.confirmed) {
                                                    var y = top
                                                    while (y < size.height-4.dp.toPx()) {
                                                        drawLine(Color.Black.copy(alpha=.34f),Offset(0f,y+4.dp.toPx()),Offset(size.width,y),2f)
                                                        y += 6.dp.toPx()
                                                    }
                                                }
                                            }
                                            if (ref != null) {
                                                val low = size.height - ref.low*unit
                                                drawRect(tint.copy(alpha=.32f), Offset(0f,size.height-ref.high*unit),
                                                    Size(size.width,(ref.high-ref.low)*unit))
                                                drawLine(line, Offset(0f,low),Offset(size.width,low),3f,
                                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f,3f)))
                                            }
                                        }
                                    }
                                }
                                Text(date.toString().takeLast(2), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            reports.forEach { (c,rows) ->
                val r = rows.first { it.date == selected }
                val ref = reference(r.age,metric)
                val value = r.value(metric)
                Text("${c.symbol} ${c.name} · " + if (r.hasSleep) format(value.toInt(),metric) else "Нет записей", color = c.tint())
                if (m.days == 1) {
                    val tint = c.tint()
                    val marker = colors.onSurface
                    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                        drawRect(tint.copy(alpha=.15f))
                        if (r.hasSleep) {
                            val growth = barGrowth(progress.value, metric, metrics.size)
                            val right = size.width * value / limit * growth
                            drawRect(tint,size = Size(right,size.height))
                            if (metric == 0) drawRect(tint.copy(alpha=.6f).compositeOver(Color.Black),
                                size = Size(size.width * r.night / 60f / limit * growth, size.height))
                            if (!r.finished || !r.confirmed) {
                                var x = 0f
                                while (x < right) {
                                    drawLine(Color.Black.copy(alpha=.34f),Offset(x,size.height),Offset(minOf(x+8f,right),0f),2f)
                                    x += 8.dp.toPx()
                                }
                            }
                        }
                        if (ref != null) {
                            val x = size.width*ref.low/limit
                            drawRect(marker.copy(alpha=.28f), Offset(x,0f), Size(size.width*(ref.high-ref.low)/limit,size.height))
                            drawLine(marker,Offset(x,0f),Offset(x,size.height),3f)
                        }
                    }
                }
                if (ref != null) {
                    val range = ref.caption(metric)
                    val compare = when {
                        metric == 0 || !r.hasSleep -> ""
                        value < ref.low -> " · меньше"
                        value > ref.high -> " · больше"
                        else -> " · совпадает"
                    }
                    Hint("Ориентир от ${ref.month} мес. · $range$compare")
                }
            }
        }
    }
    val uri = LocalUriHandler.current
    Hint("Источники • распределение сна и число эпизодов приблизительны. Приложение не ставит диагнозов.")
    listOf(
        "ВОЗ • длительность сна" to "https://iris.who.int/bitstream/handle/10665/382855/WHO-EURO-2025-12067-51839-79447-eng.pdf?sequence=1#page=137",
        "CHOP • день и ночь" to "https://www.chop.edu/primary-care/infant-sleep",
        "HSE • дневные сны" to "https://www.hse.ie/babies-children/sleep/naps-babies-and-toddlers/",
        "HSE • от 6 месяцев" to "https://www2.hse.ie/babies-children/sleep/childs-sleep-needs-6-months-2-years/"
    ).forEach { (label,url) -> TextButton({ uri.openUri(url) }) { Text(label) } }
}

// One clock for all children in a chart. Keep the total delay bounded even over 30 days.
internal fun barGrowth(progress: Float, index: Int, count: Int): Float {
    val delay = 0.3f * index / (count - 1).coerceAtLeast(1)
    return LinearOutSlowInEasing.transform(((progress - delay) / 0.7f).coerceIn(0f, 1f))
}
