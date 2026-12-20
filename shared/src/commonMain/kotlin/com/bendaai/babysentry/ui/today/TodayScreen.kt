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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*

@Composable
fun TodayScreen(m: Model, wide: Boolean) {
    val f = m.family
    val date = f.today(m.now)
    val next = runCatching { f.schedule(m.now).firstOrNull() }.getOrNull()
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
                quiet -> "Тихий час"
                next != null -> "Ближайшее укладывание"
                else -> "Режим семьи"
            }, fontSize = 21.sp, color = Color.White)
            Text(when {
                quiet -> "Все малыши спят"
                next != null -> "${next.names} · ${next.at.hm(f.zone)}"
                else -> "Настроить напоминания ›"
            }, color = Color(0xffdce1ff))
        }
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        f.children.forEach { child ->
            KidCard(m, child, Modifier.weight(1f).fillMaxHeight(), !wide)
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

@Composable
private fun KidCard(m: Model, child: Child, modifier: Modifier, compact: Boolean) {
    val f = m.family
    val e = f.active(child)
    val last = f.last(child)
    val r = f.report(child, f.today(m.now), m.now)
    val next = runCatching { f.schedule(m.now).find { child.id in it.ids } }.getOrNull()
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
        if (next != null) Hint("Укладывать в ${next.at.hm(f.zone)}")
        Spacer(Modifier.weight(1f))
        fun label(action: String) = Modifier.fillMaxWidth().semantics { contentDescription = "$action • ${child.name}" }
        val main = when { e == null -> "Уснул"; e.paused -> "Снова спит"; else -> "Проснулся" }
        Action(main, label(main), true) {
            val t = timestamp()
            when {
                e == null -> m.write(Event(child = child.id, kind = child.suggested(t.hm(f.zone)) ?: Kind.DAY, start = t))
                e.paused -> m.write(e.copy(pauses = e.pauses.map { if (it.end == null) it.copy(end=t) else it }))
                e.start == t -> m.edit(e)
                else -> m.write(e.copy(end = t))
            }
        }
        if (e == null) Action("Ранее", label("Ранее")) { m.sheet = Sheet.Sleep(listOf(child.id)) }
        else if (e.kind == Kind.NIGHT) {
            val action = if (e.paused) "Завершить сон" else "Пауза"
            Action(action, label(action)) {
                if (e.paused) m.write(e.copy(end = e.pauses.last().start, pauses = e.pauses.dropLast(1)))
                else m.write(e.copy(pauses = e.pauses + Pause(timestamp())))
            }
        } else Action("Изменить", label("Изменить")) { m.edit(e) }
        Action("Еда", label("Еда")) { m.edit(child = child.id, kind = Kind.FEED) }
        HorizontalDivider()
        val values = listOf("Ночь" to duration(r.night), "День" to duration(r.day), "Всего" to duration(r.total),
            "Снов" to r.count.toString())
        if (compact) {
            values.forEach { (name,value) ->
                Column { Hint(name); Text(value, fontSize = 14.sp) }
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                values.forEach { (name,value) -> Column { Hint(name); Text(value, fontSize = 14.sp) } }
            }
        }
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
