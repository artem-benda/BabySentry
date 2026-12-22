package com.bendaai.babysentry.ui.today

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*

@Composable
fun TodayScreen(m: Model, wide: Boolean) {
    val f = m.family
    val date = f.today(m.now)
    val forecasts = remember(f) { f.children.associateWith { f.forecast(it) } }
    val next = forecasts.mapNotNull { (child, window) ->
        window?.takeIf { it.pending(m.now) }?.let { child to it }
    }.minByOrNull { it.second.start }
    val quiet = f.children.all { f.active(it) != null }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Column {
            Heading("Режим сна")
            Hint("$date · ${m.now.hm(f.zone)}")
        }
        Action(if (f.children.size > 1) "☾ Вместе" else "Ранее", primary = true, enabled = !quiet) {
            m.sheet = Sheet.Sleep(f.children.map { it.id })
        }
    }
    Box(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xff263463),Color(0xff6863a6))),
        RoundedCornerShape(18.dp)).clickable { m.tab(Page.SETTINGS) }) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            repeat(38) { i ->
                drawCircle(Color.White.copy(alpha = 0.6f), 1.2.dp.toPx(),
                    Offset(w * (0.45f + (i*37%52)/100f), h * (i*67%89)/100))
            }
            val moon = Offset(w - 52.dp.toPx(), h * 0.42f)
            drawCircle(Color(0xffffefb8), 25.dp.toPx(), moon)
            drawCircle(Color(0xff6561a2), 24.dp.toPx(), moon + Offset(9.dp.toPx(), -7.dp.toPx()))
            drawPath(Path().apply {
                moveTo(w*0.4f,h)
                cubicTo(w*.65f,h*.48f,w*.7f,h*1.1f,w,h*.64f)
                lineTo(w,h-14.dp.toPx())
                quadraticTo(w,h,w-16.dp.toPx(),h)
                close()
            }, Color(0xff343e70))
        }
        Column(Modifier.padding(start=16.dp, end=92.dp, top=24.dp, bottom=24.dp)) {
            Text(when {
                next != null -> next.second.title
                quiet -> "Тихий час"
                else -> "Режим семьи"
            }, fontSize = 21.sp, color = Color.White)
            Text(when {
                next != null -> "${next.first.name} · ${next.second.range(f)}"
                quiet -> "Все малыши спят"
                else -> "Настроить напоминания ›"
            }, color = Color(0xffdce1ff))
        }
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        f.children.forEach { child ->
            KidCard(m, child, forecasts[child], Modifier.weight(1f).fillMaxHeight(), !wide)
        }
    }
    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) { Rhythm(m) }
        Column(Modifier.weight(1f)) { Recent(m) }
    } else {
        Rhythm(m)
        Recent(m)
    }
}

private val SleepWindow.title get() = if (waking) "Пробуждение" else "Укладывать"

private fun SleepWindow.range(family: Family): String {
    val from = start.hm(family.zone)
    val to = end.hm(family.zone)
    return if (from == to) from else "$from–\u200B$to"
}

private fun SleepWindow.countdown(now: Long): String = when {
    !pending(now) -> "Позже прогноза"
    now / 60 >= start / 60 -> "Сейчас"
    else -> "Через ${duration((start / 60 - now / 60) * 60)}"
}

@Composable
private fun KidCard(m: Model, child: Child, window: SleepWindow?, modifier: Modifier, compact: Boolean) {
    val f = m.family
    val e = f.active(child)
    val last = f.last(child)
    val r = f.currentReport(child, m.now)
    val tint = child.tint()
    val state = when {
        e?.paused == true -> "Пауза с " + e.pauses.last().start.hm(f.zone)
        e != null -> "Спит с " + e.start.hm(f.zone)
        last != null -> "Бодрствует с " + last.hm(f.zone)
        else -> "Пока нет записей"
    }
    Panel(modifier, compact) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(tint))
        Text("${child.symbol} ${child.name}", color = tint, fontSize = 18.sp)
        Hint("${child.age(f.today(m.now))} мес.")
        Text(when {
            e != null -> duration(e.length(m.now))
            last != null -> duration(m.now-last)
            else -> "—"
        }, fontSize = if (compact) 24.sp else 32.sp, lineHeight = 32.sp)
        Hint(state)
        if (window != null) {
            Column(
                Modifier.fillMaxWidth().background(tint.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                    .padding(if (compact) 6.dp else 12.dp)
            ) {
                Text(window.title, color = tint, fontSize = 12.sp, lineHeight = 16.sp)
                Text(
                    window.range(f), color = tint, fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 16.sp else 22.sp
                )
                Hint(window.countdown(m.now))
            }
        } else if (e != null && !e.paused) {
            Hint("Для прогноза нужны 3 сна того же типа")
        }
        HorizontalDivider()
        for (metric in listOf(0, 2, 1, 3)) {
            SleepMetric(r, metric, tint)
        }
        Spacer(Modifier.weight(1f))
        fun label(action: String) = Modifier.fillMaxWidth().semantics { contentDescription = "$action • ${child.name}" }
        if (e == null) {
            Action("Уснул", label("Уснул"), true) { m.sheet = Sheet.Sleep(listOf(child.id)) }
        } else {
            val main = if (e.paused) SleepAction.RESUME else SleepAction.WAKE
            Action(main.label, label(main.label), true) { m.sheet = Sheet.SleepChange(e, main) }
            if (e.kind == Kind.NIGHT) {
                val secondary = if (e.paused) SleepAction.FINISH else SleepAction.PAUSE
                Action(secondary.label, label(secondary.label)) { m.sheet = Sheet.SleepChange(e, secondary) }
            } else Action("Изменить", label("Изменить")) { m.edit(e) }
        }
        Action("Еда", label("Еда")) { m.edit(child = child.id, kind = Kind.FEED) }
    }
}

@Composable
private fun Rhythm(m: Model) {
    val f = m.family
    val date = f.reportDate(m.now)
    val (start,end) = f.bounds(date)
    Panel {
        TextButton({ m.tab(Page.DIARY) }) { Heading("Ритм сна ›") }
        Hint("${date.shift(-1)} 18:00 — $date 18:00")
        f.children.forEach { c ->
            val tint = c.tint()
            Text("${c.symbol} ${c.name} · ${duration(f.report(c,date,m.now).total)}", color = tint)
            BoxWithConstraints(Modifier.fillMaxWidth().height(32.dp).background(colors.surfaceVariant, RoundedCornerShape(8.dp))) {
                val width = maxWidth
                f.events.filter { it.sleep && it.child == c.id && it.start < end && (it.end ?: m.now) > start }.forEach { e ->
                    e.segments(m.now).forEach { (a,b) ->
                        val left = maxOf(start,a)
                        val right = minOf(end,b)
                        if (right > left) Box(Modifier.offset(x = width * ((left-start).toFloat()/(end-start)))
                            .width(width * ((right-left).toFloat()/(end-start))).fillMaxHeight()
                            .background(tint, RoundedCornerShape(4.dp))
                            .semantics { contentDescription = "${c.name} ${a.hm(f.zone)} — ${b.hm(f.zone)}" }
                            .clickable { m.edit(e) })
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("18","22","02","06","10","14","18").forEach { Hint(it) }
        }
        Action("Статистика сна ›") { m.tab(Page.STATS) }
    }
}

@Composable
private fun Recent(m: Model) {
    val f = m.family
    Panel {
        Heading("Последние события")
        if (f.events.isEmpty()) Hint("Здесь появятся сон, питание и занятия.")
        f.events.sortedByDescending { it.start }.take(5).forEach { e ->
            EventLine(f.children.first { it.id == e.child }, e, f.zone, m.now) { m.edit(e) }
        }
        Action("Дневник ›") { m.tab(Page.DIARY) }
    }
}
