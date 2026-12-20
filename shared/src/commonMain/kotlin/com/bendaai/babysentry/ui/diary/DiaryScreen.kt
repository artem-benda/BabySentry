package com.bendaai.babysentry.ui.diary

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*

@Composable
fun DiaryScreen(m: Model, report: Boolean) {
    val f = m.family
    val date = if (report) m.selected else m.diaryDate
    val (a,b) = if (report) f.bounds(date) else
        date.at("00:00",f.zone) to date.shift(1).at("00:00",f.zone)
    if (report) {
        TextButton({ m.tab(Page.STATS) }) { Text("‹ Статистика") }
        Heading("Записи за $date")
        Hint("${date.shift(-1)} 18:00 — $date 18:00")
    } else {
        Heading("Дневник")
        DateLine(date, f.today(m.now)) { m.diaryDate = it }
        Choices(listOf("Все") + f.children.map { it.name },
            f.children.indexOfFirst { it.id == m.filter } + 1) { m.filter = f.children.getOrNull(it-1)?.id }
    }
    if (report && b <= m.now) f.children.filter { it.birth <= date.toString() }.forEach { c ->
        val key = f.key(c,date)
        val confirmed = key in f.confirmed
        Action(c.name + if (confirmed) " • Снять отметку" else " • Подтвердить записи") {
            m.save { it.copy(confirmed = if (confirmed) it.confirmed - key else it.confirmed + key) }
        }
    }
    val rows = f.events.filter { e ->
        val overlaps = e.start >= a || (e.end ?: if (e.sleep) m.now else e.start) > a
        (report || m.filter == null || m.filter == e.child) && e.start < b &&
            (overlaps || !report && e.kind == Kind.NIGHT && e.start >= date.shift(-1).at("18:00", f.zone))
    }.sortedByDescending { it.start }
    Panel {
        if (rows.isEmpty()) Hint("Пока нет записей")
        rows.forEach { e ->
            if (e.start < a) Hint("Накануне · ${f.today(e.start)}")
            EventLine(f.children.first { it.id == e.child }, e, f.zone, m.now) { m.edit(e) }
            HorizontalDivider()
        }
        Action("＋ Добавить запись", primary = true) { m.edit() }
    }
}
