package com.bendaai.babysentry.ui.sleepentry

import com.bendaai.babysentry.Strings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
fun SleepEntryScreen(m: Model, sheet: Sheet.Sleep, close: () -> Unit) {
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
    val ready = chosen.isNotEmpty() && chosen.all { i ->
        val entry = rows[i]
        entry.kind != null && runCatching {
            parseDate(entry.date, "").at(
                entry.time,
                f.zone
            ) <= m.now
        }.getOrDefault(false)
    }
    fun save() {
        m.save { family ->
            family.change(chosen.map { i ->
                val r = rows[i]
                val child = children[i]
                val date = parseDate(r.date, Strings.childSleepDate(child.name))
                val start = family.quickTimes(sheet.opened)
                    .firstOrNull { it.stamp(f.zone) == "$date ${r.time}" }
                    ?: date.at(r.time, family.zone, Strings.childSleepStart(child.name))
                val kind =
                    requireNotNull(r.kind) { Strings.childSelectNapOrNightSleep(child.name) }
                Event(child = child.id, kind = kind, start = start)
            }, m.now)
        }
    }
    val title = if (children.size == 1) Strings.whenDidSleepStart else Strings.whenDidTheyFallAsleep
    EventForm(title, close, ::save, Strings.saveSleep, ready) {
        if (children.size > 1) Hint(Strings.selectOnlySleepingChildren)
        children.forEachIndexed { i, c ->
            val r = rows[i]
            if (f.active(c) != null) {
                Hint(Strings.childIsAlreadyAsleep(c.name))
                return@forEachIndexed
            }
            if (children.size > 1) {
                Toggle("${c.symbol} ${c.name}", r.checked) { rows[i] = r.copy(checked = it) }
            } else Text("${c.symbol} ${c.name}", color = c.tint())
            Reveal(r.checked) {
                val value =
                    if (r.time.isBlank() && r.date == day.toString()) "" else "${r.date} ${r.time}"
                val issue = when {
                    r.date > day.toString() -> Strings.futureDate
                    r.date == day.toString() && r.time > m.now.hm(f.zone) -> Strings.futureTime
                    else -> null
                }
                EventTimeField(Strings.start, sheet.opened, f, value, issue) {
                    val hm = it.substringAfter(' ', "")
                    rows[i] = r.copy(
                        date = it.substringBefore(' '),
                        time = hm,
                        kind = c.suggested(hm) ?: r.kind
                    )
                }
                if (r.kind == null) Hint(Strings.selectSleepType)
                Choices(listOf(Strings.napLabel, Strings.nightLabel), r.kind?.ordinal ?: -1) {
                    rows[i] = r.copy(kind = Kind.entries[it])
                }
            }
        }
        if (chosen.size > 1) Action(Strings.sameTimeForEveryone) {
            val first = rows[chosen.first()]
            chosen.drop(1).forEach { i ->
                rows[i] = first.copy(kind = children[i].suggested(first.time) ?: rows[i].kind)
            }
        }
    }
}

@Composable
fun SleepActionScreen(m: Model, sheet: Sheet.SleepChange, close: () -> Unit) {
    val zone = m.family.zone
    val event = sheet.event
    val finishing = sheet.action == SleepAction.FINISH
    val initial = if (finishing) event.pauses.first { it.end == null }.start else sheet.opened
    var value by remember(sheet) { mutableStateOf(initial.stamp(zone)) }
    fun save() {
        m.save { family ->
            val preset = m.family.quickTimes(sheet.opened).firstOrNull { it.stamp(zone) == value }
            val time = value.parse(
                zone,
                Strings.eventTime,
                if (finishing && value == initial.stamp(zone)) initial else preset
            )
            family.change(listOf(sheet.action.applyTo(event, time)), m.now)
        }
    }
    val title = "${m.family.children.first { it.id == event.child }.name} • ${sheet.action.label}"
    EventForm(title, close, ::save) {
        if (finishing) Hint(Strings.thisPauseWillBeReplacedBy)
        EventTimeField(Strings.eventTime, sheet.opened, m.family, value) { value = it }
    }
}
