package com.bendaai.babysentry.ui.sleepentry

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import kotlinx.datetime.*

private data class Entry(val date: String, val time: String = "", val kind: Kind? = null, val checked: Boolean = true)

@Composable
fun SleepEntryScreen(m: Model, sheet: Sheet.Sleep) {
    val f = m.family
    val day = f.today(sheet.opened)
    val children = f.children.filter { it.id in sheet.ids }
    val rows = remember { children.map { Entry(day.toString(), if (sheet.startNow) sheet.opened.hm(f.zone) else "", checked = f.active(it) == null) }.toMutableStateList() }
    val chosen = rows.indices.filter { rows[it].checked }
    fun setTime(i: Int, t: Long) {
        val hm = t.hm(f.zone)
        rows[i] = Entry(f.today(t).toString(), hm, children[i].suggested(hm) ?: rows[i].kind)
    }
    Heading(if (children.size == 1) "Когда начался сон?" else "Когда уснули?")
    Hint("Отсчёт от ${sheet.opened.hm(f.zone)} · Отметьте только уснувших")
    children.forEachIndexed { i, c ->
        val r = rows[i]
        if (f.active(c) != null) {
            Hint("${c.name} уже спит")
            return@forEachIndexed
        }
        Toggle("${c.symbol} ${c.name}", r.checked) { rows[i] = r.copy(checked = it) }
        if (r.checked) {
            TimeChoices(sheet.opened, f, "${r.date} ${r.time}") { setTime(i, it) }
            Hint("Или укажите своё время")
            if (r.date == day.shift(-1).toString()) Text("Вчера · ${r.date}", color = c.tint())
            TemporalField("Дата • ГГГГ-ММ-ДД", r.date, TemporalFormat.DATE, zone = f.zone,
                error = if (r.date > day.toString()) "Дата в будущем" else null) { rows[i] = r.copy(date = it) }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                fun shift(min: Int) {
                    val base = runCatching { LocalDate.parse(r.date).at(r.time, f.zone) }.getOrNull()
                    setTime(i, (base ?: sheet.opened) + min * 60)
                }
                Action("−1", Modifier.semantics { contentDescription = "На минуту раньше" }) { shift(-1) }
                TemporalField("ЧЧ:ММ", r.time, TemporalFormat.TIME, Modifier.weight(1f), zone = f.zone,
                    error = if (r.date == day.toString() && r.time > m.now.hm(f.zone)) "Время в будущем" else null) {
                    rows[i] = r.copy(time = it, kind = c.suggested(it) ?: r.kind)
                }
                Action("+1", Modifier.semantics { contentDescription = "На минуту позже" }) { shift(1) }
            }
            if (r.kind == null) Hint("Выберите тип сна")
            Choices(listOf("Дневной","Ночной"), r.kind?.ordinal ?: -1) { rows[i] = r.copy(kind = Kind.entries[it]) }
        }
    }
    if (chosen.size > 1) Action("Одно время для всех") {
        val first = rows[chosen.first()]
        chosen.drop(1).forEach { i ->
            rows[i] = first.copy(kind = children[i].suggested(first.time) ?: rows[i].kind)
        }
    }
    val ready = chosen.isNotEmpty() && chosen.all { i ->
        val entry = rows[i]
        entry.kind != null && runCatching { parseDate(entry.date, "").at(entry.time, f.zone) <= m.now }.getOrDefault(false)
    }
    Action("Сохранить сон", Modifier.fillMaxWidth(), true, ready) {
        m.save { family ->
            family.change(chosen.map { i ->
                val r = rows[i]
                val child = children[i]
                val date = parseDate(r.date, "${child.name} • Дата сна")
                val start = family.quickTimes(sheet.opened).firstOrNull { it.stamp(f.zone) == "$date ${r.time}" }
                    ?: date.at(r.time, family.zone, "${child.name} • Начало сна")
                val kind = requireNotNull(r.kind) { "${child.name} • Выберите дневной или ночной сон" }
                Event(child = child.id, kind = kind, start = start)
            }, m.now)
        }
    }
}

@Composable
fun SleepActionScreen(m: Model, sheet: Sheet.SleepChange) {
    val zone = m.family.zone
    val event = sheet.event
    val finishing = sheet.action == SleepAction.FINISH
    val initial = if (finishing) event.pauses.first { it.end == null }.start else sheet.opened
    var value by remember(sheet) { mutableStateOf(initial.stamp(zone)) }
    Heading("${m.family.children.first { it.id == event.child }.name} • ${sheet.action.label}")
    if (finishing) Hint("Текущая пауза будет заменена окончанием сна. По умолчанию выбрано начало паузы.")
    EventTimeField("Время события", sheet.opened, m.family, value) { value = it }
    Action("Сохранить", Modifier.fillMaxWidth(), true) {
        m.save { family ->
            val preset = m.family.quickTimes(sheet.opened).firstOrNull { it.stamp(zone) == value }
            val time = value.parse(zone, "Время события", if (finishing && value == initial.stamp(zone)) initial else preset)
            family.change(listOf(sheet.action.applyTo(event, time)), m.now)
        }
    }
}
