package com.bendaai.babysentry.ui.today

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.ui.components.*

@Composable
internal fun FamilySleepCard(f: Family, plan: FamilyPlan, shared: SharedSleep, now: Long) {
    var expanded by remember { mutableStateOf(false) }
    val today = f.today(now)
    fun time(t: Long) = when (f.today(t)) {
        today -> t.hm(f.zone)
        today.shift(1) -> "завтра " + t.hm(f.zone)
        else -> "${f.today(t)} ${t.hm(f.zone)}"
    }
    fun range(start: Long, end: Long): String {
        val finish = if (f.today(start) == f.today(end)) end.hm(f.zone) else time(end)
        return "${time(start)}–$finish"
    }
    val allAsleep = plan.sleeping == plan.plans.size
    val paused = plan.plans.filter { it.limit == SleepLimit.PAUSED }
    val bedtime = plan.bedtime
    val sleep = plan.simultaneous
    val title = when {
        allAsleep -> "Все уже спят"
        paused.isNotEmpty() -> "Ночная пауза · " + paused.joinToString { it.child.name }
        plan.blocked.isNotEmpty() -> "Общее окно пока неизвестно"
        bedtime == null -> "Общего окна укладывания нет"
        plan.sleeping == 0 -> "Уложить вместе · " + range(bedtime.start, bedtime.end)
        else -> "Уложить остальных · " + range(bedtime.start, bedtime.end)
    }
    val forecast = when {
        paused.isNotEmpty() -> "Пересчитаем, когда пауза закончится"
        allAsleep && sleep != null -> "Первое пробуждение ≈ " + time(sleep.end)
        sleep != null -> "Общий сон ≈ " + range(sleep.start, sleep.end)
        plan.plans.all { it.limit == null } -> "По прогнозу сны не пересекутся"
        plan.blocked.isNotEmpty() -> plan.blocked.first().let { "${it.child.name} · ${it.limit?.reason}" }
        else -> "Для прогноза длительности мало данных"
    }
    val total = if (shared.missing.isEmpty()) duration(shared.total) else "—"
    Panel(compact = true) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = if (expanded) "Скрыть расчёт" else "Показать расчёт") {
                    expanded = !expanded
                }
                .semantics { stateDescription = if (expanded) "Расчёт раскрыт" else "Расчёт свёрнут" }
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = colors.primary, fontWeight = FontWeight.SemiBold)
                Text(forecast, fontSize = 14.sp, lineHeight = 18.sp)
                Hint("Спали вместе за сутки · $total")
            }
            Text(if (expanded) "Скрыть ▴" else "Расчёт ▾", Modifier.padding(start = 4.dp),
                fontSize = 13.sp, color = colors.primary)
        }
        Reveal(expanded, spacing = 10.dp) {
            HorizontalDivider()
            plan.onsetSpread?.let { Text("Разница во времени засыпания · ${duration(it)}") }
            for (p in plan.plans) {
                val description = when {
                    p.sleeping && p.onset != null -> "спит с " + time(p.onset)
                    p.window != null -> "окно " + range(p.window.start, p.window.end)
                    else -> ""
                }
                Column(Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${p.child.symbol} ${p.child.name}  $description", color = p.child.tint())
                    when {
                        p.limit != null -> Hint(p.limit.reason.replaceFirstChar { it.uppercase() })
                        p.sleeping && p.wake != null -> Hint("Пробуждение ≈ " + time(p.wake))
                        p.onset != null && p.wake != null -> Hint("Сон ≈ " + range(p.onset, p.wake))
                    }
                    if (p.onset != null && p.wake != null && plan.plans.all { it.limit == null }) {
                        SleepBar(p.child, SleepSpan(p.onset, p.wake), plan)
                    }
                }
            }
            if (sleep != null) {
                val label = if (allAsleep) "Осталось спать вместе" else "Ожидаемый общий сон"
                Text("$label ≈ ${duration(sleep.seconds)}", color = colors.primary)
                Hint("Яркая часть полос — общий сон до первого пробуждения. Длительность оценена по дневнику за 14 дней.")
            }
            if (plan.plans.any { it.limit == SleepLimit.NO_DURATION }) {
                Hint("Для оценки нужны хотя бы три похожих сна за 14 дней. Отбой и подъём в профиле помогают отличить ночь от дня.")
            }
            if (shared.missing.isNotEmpty()) Hint("За сутки нет сна в дневнике · " + shared.missing.joinToString { it.name })
        }
    }
}

private val SleepLimit.reason get() = when (this) {
    SleepLimit.PAUSED -> "ночная пауза"
    SleepLimit.NO_ONSET -> "нужна запись сна или время отбоя"
    SleepLimit.ONSET_PASSED -> "окно укладывания прошло"
    SleepLimit.NO_DURATION -> "мало похожих снов для прогноза пробуждения"
    SleepLimit.WAKE_PASSED -> "спит дольше ожидаемого"
}

@Composable
private fun SleepBar(child: Child, span: SleepSpan, plan: FamilyPlan) {
    val tint = child.tint()
    val from = plan.plans.minOf { it.onset ?: span.start }
    val until = plan.plans.maxOf { it.wake ?: span.end }
    val shape = RoundedCornerShape(4.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().height(8.dp).background(colors.surfaceVariant, shape)) {
        fun position(t: Long) = maxWidth * ((t - from).toFloat() / (until - from))
        fun bar(part: SleepSpan) = Modifier.offset(x = position(part.start))
            .width(position(part.end) - position(part.start)).fillMaxHeight()
        Box(bar(span).background(if (plan.simultaneous == null) tint else tint.copy(alpha = 0.45f), shape))
        plan.simultaneous?.let { Box(bar(it).background(tint, shape)) }
    }
}
