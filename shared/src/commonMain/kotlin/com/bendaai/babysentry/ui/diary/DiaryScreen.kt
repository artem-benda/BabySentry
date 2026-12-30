package com.bendaai.babysentry.ui.diary

import com.bendaai.babysentry.Strings
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.runtime.*
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*

@Composable
fun DiaryScreen(m: Model, report: Boolean) {
    val f = m.family
    val date = if (report) m.selected else m.diaryDate
    var days by remember { mutableIntStateOf(1) }
    val kind = m.diaryKind
    val food = m.diaryFood
    var search by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    val first = date.shift(1 - days)
    val (a, b) = if (report) f.bounds(date) else f.edge(first, "00:00") to f.edge(
        date.shift(1),
        "00:00"
    )
    val period = remember(m.historyRevision, a, b) { m.period(a, b) }
    if (report) {
        TextButton({ m.tab(Page.STATS) }) { Text(Strings.backToStats) }
        Heading(Strings.entriesFor0(date))
        Hint(f.periodLabel(date))
    } else {
        Heading(Strings.diary)
        DateLine(m, date, f.today(m.now)) { m.diaryDate = it }
        val periods = listOf(1, 7, 30)
        Choices(
            listOf(Strings.day, Strings.period7Days, Strings.period30Days),
            periods.indexOf(days)
        ) { days = periods[it] }
        if (days > 1) Hint("$first — $date")
        Choices(
            listOf(Strings.labelAll) + f.children.map { it.name },
            f.children.indexOfFirst { it.id == m.filter } + 1) {
            m.filter = f.children.getOrNull(it - 1)?.id
        }
        Action(
            if (expanded) Strings.hideFilters else Strings.filters0(
                kind?.label ?: Strings.allEvents
            )
        ) { expanded = !expanded }
        Reveal(expanded) {
            Choices(
                listOf(Strings.allEvents) + Kind.entries.map { it.label },
                (kind?.ordinal ?: -1) + 1
            ) {
                m.diaryKind = Kind.entries.getOrNull(it - 1)
                m.diaryFood = null
            }
            Reveal(kind == Kind.FEED) {
                Choices(
                    listOf(Strings.allTypes) + Food.entries.map { it.label },
                    (food?.ordinal ?: -1) + 1
                ) {
                    m.diaryFood = Food.entries.getOrNull(it - 1)
                }
            }
            Field(Strings.searchNotesAndNames, search) { search = it }
            TextButton({
                m.diaryKind = null; m.diaryFood = null; search = ""; m.filter = null; days = 1
            }) { Text(Strings.resetFilters) }
        }
        if (!expanded && (search.isNotBlank() || food != null)) Hint(
            listOfNotNull(
                food?.label,
                search
            ).joinToString(" · ")
        )
    }
    if (report && b <= m.now) f.children.filter { it.birth <= date.toString() }.forEach { c ->
        val key = f.key(c, date)
        val r = period.report(c, date, m.now)
        if (!r.hasSleep) {
            Hint(Strings.childNoSleepLoggedThisDay(c.name))
        } else {
            if (r.night == 0L) Hint(Strings.childCheckForMissingNightSleep(c.name))
            Action(c.name + if (r.confirmed) Strings.unconfirm else Strings.confirmEntries) {
                m.save { it.copy(confirmed = if (r.confirmed) it.confirmed - key else it.confirmed + key) }
            }
        }
    }
    val rows = remember(period, m.filter, kind, food, search, report) {
        period.events.asReversed().filter { e ->
            report || ((m.filter == null || m.filter == e.child) && (kind == null || e.kind == kind) &&
                    (food == null || e.food == food) && (e.note.contains(
                search.trim(),
                true
            ) || e.title.contains(search.trim(), true)))
        }
    }
    var count by remember(rows) { mutableIntStateOf(30) }
    Panel(Modifier.appear(listOf(date, days, kind, food, m.filter))) {
        if (rows.isEmpty()) Hint(if (period.events.isEmpty()) Strings.noEntriesYet else Strings.noResults)
        rows.take(count).forEachIndexed { index, e ->
            if ((days > 1 || report || e.start < a) && (index == 0 || f.today(rows[index - 1].start) != f.today(
                    e.start
                ))
            ) {
                Hint(f.today(e.start).toString())
            }
            EventLine(f.children.first { it.id == e.child }, e, f.zone, m.now) { m.edit(e) }
            HorizontalDivider()
        }
        if (rows.size > count) Action(Strings.showMore0Left(rows.size - count)) { count += 30 }
    }
}
