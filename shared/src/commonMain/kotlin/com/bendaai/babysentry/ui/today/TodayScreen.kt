package com.bendaai.babysentry.ui.today

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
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
    val forecasts = remember(f, m.now / 60) { f.children.associateWith { f.predict(it, m.now) } }
    val banner = f.banner(m.now, forecasts)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column {
            Heading("Режим сна")
            Hint("$date · ${m.now.hm(f.zone)}")
        }
        if (f.children.size > 1) Action("☾ Вместе", enabled = f.children.any { f.active(it) == null }) {
            m.sheet = Sheet.Sleep(f.children.map { it.id })
        }
    }
    Box(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xff263463),Color(0xff6863a6))),
        RoundedCornerShape(18.dp)).clickable(onClickLabel = "Настройки режима") { m.tab(Page.SETTINGS) }) {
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
            Text(banner.title, fontSize = 21.sp, lineHeight = 26.sp, color = Color.White)
            Text(banner.detail, color = Color(0xffdce1ff))
        }
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        f.children.forEach { child ->
            KidCard(m, child, forecasts[child],
                Modifier.widthIn(min = 158.dp * LocalDensity.current.fontScale).weight(1f), !wide)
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
private fun KidCard(m: Model, child: Child, prediction: Prediction?, modifier: Modifier, compact: Boolean) {
    val f = m.family
    val window = prediction?.window
    val e = f.active(child)
    val last = f.last(child)
    val r = remember(f, child, m.now / 60) { f.currentReport(child, m.now) }
    val tint = child.tint()
    val state = when {
        e?.paused == true -> "Пауза с " + e.pauses.last().start.hm(f.zone)
        e != null -> "Спит с " + e.start.hm(f.zone)
        last != null -> "Бодрствует с " + last.hm(f.zone)
        else -> "Пока нет записей"
    }
    Panel(modifier, compact) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(tint))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${child.symbol} ${child.name}", Modifier.weight(1f), color = tint, fontSize = 18.sp)
            TextButton({
                m.save { it.copy(children = it.children.map { c -> if (c == child) c.copy(compact = !c.compact) else c }) }
            }, Modifier.size(48.dp).semantics {
                contentDescription = if (child.compact) "Показать показатели · ${child.name}" else "Скрыть показатели · ${child.name}"
                stateDescription = if (child.compact) "Карточка свёрнута" else "Карточка раскрыта"
            }, contentPadding = PaddingValues(0.dp)) {
                Text(if (child.compact) "▾" else "▴", fontSize = 20.sp)
            }
        }
        Text(when {
            e?.paused == true -> duration(m.now - e.pauses.last { it.end == null }.start)
            e != null -> duration(e.length(m.now))
            last != null -> duration(m.now-last)
            else -> "—"
        }, fontSize = if (compact) 24.sp else 32.sp, lineHeight = 32.sp)
        Hint(state)
        if (e?.kind == Kind.NIGHT && e.pauses.isNotEmpty()) {
            val awake = e.pauses.sumOf { (it.end ?: m.now) - it.start }
            Hint("Пробуждений · ${e.pauses.size} · всего ${duration(awake)}")
            if (e.paused) Hint("Сон · ${duration(e.length(m.now))}")
        }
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
                prediction.prepareAt?.let { Hint("Подготовка · ${it.hm(f.zone)}") }
                var explain by remember { mutableStateOf(false) }
                TextButton({ explain = !explain }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (explain) "Скрыть" else "Почему так?")
                }
                if (explain) {
                    Hint(prediction.source)
                    Hint("Записей за 14 дней · ${prediction.samples}")
                    Hint("Уверенность · ${prediction.confidence}")
                    if (prediction.samples > 0) Hint("Учитываем давность и разброс времени.")
                }
            }
        } else if (e != null && !e.paused) {
            Hint("Для прогноза нужны 3 сна того же типа")
        }
        fun label(action: String) = Modifier.fillMaxWidth().semantics { contentDescription = "$action • ${child.name}" }
        if (e == null) {
            Action("Уснул сейчас", label("Уснул сейчас"), true) { m.start(child) }
            Action("Уснул ранее", label("Уснул ранее")) { m.sheet = Sheet.Sleep(listOf(child.id)) }
        } else {
            val main = if (e.paused) SleepAction.RESUME else SleepAction.WAKE
            Action(main.label, label(main.label), true) { m.sheet = Sheet.SleepChange(e, main) }
            if (e.kind == Kind.NIGHT) {
                val secondary = if (e.paused) SleepAction.FINISH else SleepAction.PAUSE
                Action(secondary.label, label(secondary.label)) { m.sheet = Sheet.SleepChange(e, secondary) }
            } else Action("Изменить", label("Изменить")) { m.edit(e) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Action("Еда", label("Питание").weight(1f)) { m.edit(child = child.id, kind = Kind.FEED) }
            Action("Занятие", label("Занятие").weight(1f)) { m.edit(child = child.id, kind = Kind.ACTIVITY) }
        }
        if (!child.compact) {
            HorizontalDivider()
            Hint("${child.age(f.today(m.now))} мес.")
            for (metric in listOf(0, 2, 1, 3)) SleepMetric(r, metric, tint)
        }
    }
}

@Composable
private fun Recent(m: Model) {
    val f = m.family
    Panel {
        Heading("Последние события")
        if (f.events.isEmpty()) Hint("Здесь появятся сон, питание и занятия.")
        remember(f) { f.events.takeLast(5).asReversed() }.forEach { e ->
            EventLine(f.children.first { it.id == e.child }, e, f.zone, m.now) { m.edit(e) }
        }
        Action("Дневник ›") { m.tab(Page.DIARY) }
    }
}
