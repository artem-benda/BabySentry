package com.bendaai.babysentry.ui.sleepentry

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import kotlinx.datetime.*

private data class Entry(
    val date: String,
    val time: String = "",
    val kind: Kind? = null,
    val checked: Boolean = true
)

@Composable
fun SleepEntryScreen(m: Model, sheet: Sheet.Sleep) {
    val f = m.family
    val day = f.today(sheet.opened)
    val children = f.children.filter { it.id in sheet.ids }
    val rows = remember {
        children.map {
            Entry(
                day.toString(),
                if (sheet.startNow) sheet.opened.hm(f.zone) else "",
                checked = f.active(it) == null
            )
        }.toMutableStateList()
    }
    val chosen = rows.indices.filter { rows[it].checked && f.active(children[it]) == null }
    Heading(if (children.size == 1) "Когда начался сон?" else "Когда уснули?")
    if (children.size > 1) Hint("Отметьте только уснувших")
    children.forEachIndexed { i, c ->
        val r = rows[i]
        if (f.active(c) != null) {
            Hint("${c.name} уже спит")
            return@forEachIndexed
        }
        if (children.size > 1) {
            Toggle("${c.symbol} ${c.name}", r.checked) { rows[i] = r.copy(checked = it) }
        } else Text("${c.symbol} ${c.name}", color = c.tint())
        Reveal(r.checked) {
            val value =
                if (r.time.isBlank() && r.date == day.toString()) "" else "${r.date} ${r.time}"
            val issue = when {
                r.date > day.toString() -> "Дата в будущем"
                r.date == day.toString() && r.time > m.now.hm(f.zone) -> "Время в будущем"
                else -> null
            }
            EventTimeField("Начало", sheet.opened, f, value, issue) {
                val hm = it.substringAfter(' ', "")
                rows[i] = r.copy(
                    date = it.substringBefore(' '),
                    time = hm,
                    kind = c.suggested(hm) ?: r.kind
                )
            }
            if (r.kind == null) Hint("Выберите тип сна")
            Choices(listOf("Дневной", "Ночной"), r.kind?.ordinal ?: -1) {
                rows[i] = r.copy(kind = Kind.entries[it])
            }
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
        entry.kind != null && runCatching {
            parseDate(entry.date, "").at(
                entry.time,
                f.zone
            ) <= m.now
        }.getOrDefault(false)
    }
    Action("Сохранить сон", Modifier.fillMaxWidth(), true, ready) {
        m.save { family ->
            family.change(chosen.map { i ->
                val r = rows[i]
                val child = children[i]
                val date = parseDate(r.date, "${child.name} • Дата сна")
                val start = family.quickTimes(sheet.opened)
                    .firstOrNull { it.stamp(f.zone) == "$date ${r.time}" }
                    ?: date.at(r.time, family.zone, "${child.name} • Начало сна")
                val kind =
                    requireNotNull(r.kind) { "${child.name} • Выберите дневной или ночной сон" }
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
            val time = value.parse(
                zone,
                "Время события",
                if (finishing && value == initial.stamp(zone)) initial else preset
            )
            family.change(listOf(sheet.action.applyTo(event, time)), m.now)
        }
    }
}
