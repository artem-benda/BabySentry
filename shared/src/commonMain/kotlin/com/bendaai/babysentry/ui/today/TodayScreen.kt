package com.bendaai.babysentry.ui.today

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.clip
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
    val plan = remember(f, m.now / 60) { f.familyPlan(m.now, forecasts) }
    val shared = remember(f, m.now / 60) { f.sharedSleep(f.reportDate(m.now), m.now) }
    val banner = f.banner(m.now, forecasts)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column {
            Heading("Режим сна")
            Hint("$date · ${m.now.hm(f.zone)}")
        }
        Action("План дня") { m.tab(Page.PLAN) }
        if (f.children.size > 1) Action("☾ Вместе", enabled = f.children.any { f.active(it) == null }) {
            m.sheet = Sheet.Sleep(f.children.map { it.id })
        }
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
        .background(Brush.horizontalGradient(listOf(Color(0xff212e59), Color(0xff595495), Color(0xff7470bc))))
        .clickable(onClickLabel = "Настройки режима") { m.tab(Page.SETTINGS) }) {
        NightSky(Modifier.matchParentSize())
        Box(Modifier.padding(start = 16.dp, end = 92.dp, top = 24.dp, bottom = 24.dp)) {
            ChangingText(banner) { message ->
                Column {
                    Text(message.title, fontSize = 21.sp, lineHeight = 26.sp, color = Color.White)
                    Text(message.detail, color = Color(0xffe6ebff))
                }
            }
        }
    }
    if (plan != null && shared != null) {
        FamilySleepCard(f, plan, shared, m.now)
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        f.children.forEach { child ->
            KidCard(m, child, forecasts[child],
                Modifier.widthIn(min = 158.dp * LocalDensity.current.fontScale).weight(1f)
                    .appear(child.id, delay = child.slot * 45, distance = 18.dp, initialAlpha = 0.35f), !wide)
        }
    }
    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) { Rhythm(m, shared) }
        Column(Modifier.weight(1f)) { Recent(m) }
    } else {
        Rhythm(m, shared)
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
        val action = if (child.compact) "Показать сводку" else "Скрыть сводку"
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = action) { m.toggleSleepSummary(child.id) }
                .semantics {
                    stateDescription = if (child.compact) "Карточка свёрнута" else "Карточка раскрыта"
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("${child.symbol} ${child.name}", color = tint, fontSize = 18.sp)
                Hint(action)
            }
            val angle = animateFloatAsState(if (child.compact) 180f else 0f,
                if (LocalMotion.current) tween(230) else snap(), label = "Показатели")
            Text("▴", Modifier.padding(horizontal = 8.dp).graphicsLayer { rotationZ = angle.value }
                .clearAndSetSemantics {}, color = colors.primary, fontSize = 20.sp)
        }
        val timer = when {
            e?.paused == true -> duration(m.now - e.pauses.last { it.end == null }.start)
            e != null -> duration(e.length(m.now))
            last != null -> duration(m.now-last)
            else -> "—"
        }
        ChangingText(timer to state) { (time, status) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(time, fontSize = if (compact) 24.sp else 32.sp, lineHeight = 32.sp)
                Hint(status)
            }
        }
        Reveal(!child.compact) {
            SleepMetric(r, 0, tint)
        }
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
                var explain by remember(child.id, window.waking) { mutableStateOf(false) }
                TextButton({ explain = !explain }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (explain) "Скрыть" else "Почему так?")
                }
                Reveal(explain, spacing = 4.dp) {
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
        child.nursing?.let { timer ->
            val status = if (timer.since == null) "Пауза" else timer.side.label
            Action("$status · ${timer.reading(m.now).total.timerText()} ›", label("Таймер кормления")) {
                m.openFeeding(child.id)
            }
        }
        Reveal(!child.compact, spacing = if (compact) 6.dp else 10.dp) {
            HorizontalDivider()
            Hint("${child.age(f.today(m.now))} мес.")
            for (metric in listOf(2, 1, 3)) SleepMetric(r, metric, tint)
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
