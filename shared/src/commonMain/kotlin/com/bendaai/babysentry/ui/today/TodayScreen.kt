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
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        Color(0xff212e59),
                        Color(0xff595495),
                        Color(0xff7470bc)
                    )
                )
            )
    ) {
        NightSky(Modifier.matchParentSize())
        FlowRow(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 60.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).widthIn(min = 108.dp)) {
                Text(
                    "Сегодня",
                    fontSize = 19.sp,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "${date.day} ${monthShort(date.month.ordinal)} · ${m.now.hm(f.zone)}",
                    fontSize = 13.sp, lineHeight = 17.sp, color = Color.White
                )
            }
            Action("План дня") { m.tab(Page.PLAN) }
            if (f.children.size > 1) Action(
                "Вместе",
                enabled = f.children.any { f.active(it) == null }) {
                m.sheet = Sheet.Sleep(f.children.map { it.id })
            }
        }
    }
    FlowRow(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        f.children.forEach { child ->
            KidCard(
                m, child, forecasts[child],
                Modifier.widthIn(min = 158.dp * maxOf(1f, LocalDensity.current.fontScale / 1.5f))
                    .weight(1f)
                    .appear(
                        child.id,
                        delay = child.slot * 45,
                        distance = 18.dp,
                        initialAlpha = 0.35f
                    ), !wide
            )
        }
    }
    if (plan != null && shared != null) FamilySleepCard(f, plan, shared, m.now)
    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) { Rhythm(m, shared) }
        Column(Modifier.weight(1f)) { Recent(m) }
    } else {
        Rhythm(m, shared)
        Recent(m)
    }
}

private fun SleepWindow.range(family: Family): String {
    val from = start.hm(family.zone)
    val to = end.hm(family.zone)
    return if (from == to) from else "$from–\u200B$to"
}

internal fun Prediction.recommendation(now: Long): String {
    val minute = now / 60
    fun until(at: Long) = duration((at / 60 - minute) * 60)
    return when {
        !window.pending(now) -> "Позже прогноза"
        window.waking && minute >= window.start / 60 -> "Скоро пробуждение"
        window.waking -> "До пробуждения ≈ ${until(expectedWake ?: window.start)}"
        minute >= window.start / 60 -> "Можно укладывать"
        prepareAt != null && minute >= prepareAt / 60 -> "Пора готовиться ко сну"
        prepareAt != null && prepareAt < window.start -> "До подготовки ${until(prepareAt)}"
        else -> "До окна сна ${until(window.start)}"
    }
}

@Composable
private fun KidCard(
    m: Model,
    child: Child,
    prediction: Prediction?,
    modifier: Modifier,
    compact: Boolean
) {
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = action) {
                        m.toggleSleepSummary(child.id)
                    }
                    .semantics {
                        stateDescription =
                            if (child.compact) "Карточка свёрнута" else "Карточка раскрыта"
                    },
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${child.symbol} ", color = tint, fontSize = 13.sp)
                    Text(child.name, color = tint, fontSize = 18.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Hint("Сводка")
                    val angle = animateFloatAsState(
                        if (child.compact) 180f else 0f,
                        if (LocalMotion.current) tween(230) else snap(), label = "Показатели"
                    )
                    Text(
                        "▴",
                        Modifier.padding(start = 4.dp).graphicsLayer { rotationZ = angle.value }
                            .clearAndSetSemantics {},
                        color = colors.primary,
                        fontSize = 15.sp
                    )
                }
            }
            IconButton(
                { m.shortcut(child.id, null) },
                Modifier.semantics { contentDescription = "Ещё · ${child.name}" }) {
                SymbolIcon(Symbol.MORE, Modifier.size(22.dp))
            }
        }
        val timer = when {
            e?.paused == true -> duration(m.now - e.pauses.last { it.end == null }.start)
            e != null -> duration(e.length(m.now))
            last != null -> duration(m.now - last)
            else -> "—"
        }
        ChangingText(timer to state) { (time, status) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    time.removeSuffix(" 0 мин"),
                    fontSize = if (compact) 24.sp else 32.sp,
                    lineHeight = 32.sp
                )
                Hint(status)
            }
        }
        fun label(action: String) =
            Modifier.fillMaxWidth().semantics { contentDescription = "$action • ${child.name}" }
        if (e == null) {
            Action("Уснул сейчас", label("Уснул сейчас"), true) { m.start(child) }
            Action("Уснул ранее", label("Уснул ранее")) { m.sheet = Sheet.Sleep(listOf(child.id)) }
        } else {
            if (e.paused) {
                Action("Снова спит", label("Снова спит"), true) {
                    m.sheet = Sheet.SleepChange(e, SleepAction.RESUME)
                }
            } else {
                Action("Проснулся сейчас", label("Проснулся сейчас"), true) { m.wake(e) }
                Action("Проснулся ранее", label("Проснулся ранее")) {
                    m.sheet = Sheet.SleepChange(e, SleepAction.WAKE)
                }
            }
            if (e.kind == Kind.NIGHT) {
                val secondary = if (e.paused) SleepAction.FINISH else SleepAction.PAUSE
                Action(secondary.label, label(secondary.label)) {
                    m.sheet = Sheet.SleepChange(e, secondary)
                }
            }
        }
        ShortcutRow(m, child)
        child.nursing?.let { timer ->
            val status = if (timer.since == null) "Пауза" else timer.side.label
            Action(
                "$status · ${timer.reading(m.now).total.timerText()} ›",
                label("Таймер кормления")
            ) {
                m.openFeeding(child.id)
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
                Modifier.fillMaxWidth()
                    .background(tint.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                    .padding(if (compact) 6.dp else 12.dp)
            ) {
                Text(
                    prediction.recommendation(m.now),
                    color = tint,
                    fontSize = 14.sp,
                    lineHeight = 18.sp
                )
                Text(
                    (if (window.waking) "Подъём ≈ " else "Сон ≈ ") +
                            (prediction.expectedWake ?: prediction.target
                            ?: window.start).hm(f.zone),
                    color = tint, fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 16.sp else 22.sp
                )
                if (window.start != window.end) Hint("Окно · ${window.range(f)}")
                var explain by remember(child.id, window.waking) { mutableStateOf(false) }
                TextButton({ explain = !explain }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (explain) "Скрыть" else "Почему так?")
                }
                Reveal(explain, spacing = 4.dp) {
                    prediction.prepareAt?.let { Hint("Подготовка по плану · ${it.hm(f.zone)}") }
                    Hint(prediction.source)
                    Hint("Записей за 14 дней · ${prediction.samples}")
                    Hint("Уверенность · ${prediction.confidence}")
                    if (prediction.samples > 0) Hint("Учитываем давность и разброс времени.")
                }
            }
        } else if (e != null && !e.paused) {
            Hint("Для прогноза нужны 3 сна того же типа")
        } else if (e == null) {
            Hint("Прогноз появится после первого сна")
        }
        if (e != null) TextButton({ m.edit(e) }) { Text("Изменить сон") }
        if (child.bedtime.isBlank()) TextButton({ m.sheet = Sheet.Profile(child) }) {
            Text("Настроить режим")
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
