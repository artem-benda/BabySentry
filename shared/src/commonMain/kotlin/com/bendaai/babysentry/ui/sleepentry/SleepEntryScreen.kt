package com.bendaai.babysentry.ui.sleepentry

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
    val rows = remember { children.map { Entry(day.toString(), checked = f.active(it) == null) }.toMutableStateList() }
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
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(0, 5, 10, 15).forEach { offset ->
                    val t = sheet.opened - offset * 60L
                    Action(if (offset == 0) "Сейчас" else "−$offset мин", Modifier.weight(1f),
                        primary = r.time == t.hm(f.zone) && r.date == f.today(t).toString()) { setTime(i,t) }
                }
            }
            if (r.time.isBlank()) Hint("Частый выбор • −10 мин")
            if (r.date == day.shift(-1).toString()) Text("Вчера · ${r.date}", color = c.tint())
            TemporalField("Дата • ГГГГ-ММ-ДД", r.date, TemporalFormat.DATE) { rows[i] = r.copy(date = it) }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                fun shift(min: Int) {
                    val base = runCatching { LocalDate.parse(r.date).at(r.time, f.zone) }.getOrNull()
                    setTime(i, (base ?: sheet.opened) + min * 60)
                }
                Action("−1") { shift(-1) }
                TemporalField("ЧЧ:ММ", r.time, TemporalFormat.TIME, Modifier.weight(1f)) {
                    rows[i] = r.copy(time = it, kind = c.suggested(it) ?: r.kind)
                }
                Action("+1") { shift(1) }
            }
            Choices(listOf("Дневной","Ночной"), r.kind?.ordinal ?: -1) { rows[i] = r.copy(kind = Kind.entries[it]) }
        }
    }
    if (chosen.size > 1) Action("Одно время для всех") {
        val first = rows[chosen.first()]
        chosen.drop(1).forEach { i ->
            rows[i] = first.copy(kind = children[i].suggested(first.time) ?: rows[i].kind)
        }
    }
    Action("Сохранить сон", Modifier.fillMaxWidth(), true, chosen.isNotEmpty()) {
        m.save { family ->
            family.change(chosen.map { i ->
                val r = rows[i]
                val child = children[i]
                val date = parseDate(r.date, "${child.name} • Дата сна")
                val start = date.at(r.time, family.zone, "${child.name} • Начало сна")
                val kind = requireNotNull(r.kind) { "${child.name} • Выберите дневной или ночной сон" }
                Event(child = child.id, kind = kind, start = start)
            }, m.now)
        }
    }
}
