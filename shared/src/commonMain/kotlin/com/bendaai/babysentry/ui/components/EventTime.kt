package com.bendaai.babysentry.ui.components

import androidx.compose.runtime.Composable
import com.bendaai.babysentry.domain.sleep.*
import kotlinx.datetime.TimeZone

internal fun Long.stamp(zone: TimeZone) = "${local(zone).date} ${hm(zone)}"

internal fun String.parse(zone: TimeZone, field: String, old: Long? = null): Long {
    if (old != null && old.stamp(zone) == this) return old
    val date = parseDate(substringBefore(' '), field)
    return date.at(substringAfter(' ', ""), zone, field)
}

internal fun Family.quickTimes(opened: Long): List<Long> {
    val time = opened.local(zone).time
    val base = opened - time.second
    // Round the anchor up, then step back. The first ten-minute slot is always in the past.
    val rounded = base + (10 - time.minute % 10) % 10 * 60L
    return listOf(opened) + intervals.sorted().map {
        (if (roundTimes && it % 10 == 0) rounded else base) - it * 60L
    }.filter { it < base }.distinct().sortedDescending()
}

@Composable
internal fun TimeChoices(opened: Long, family: Family, value: String, select: (Long) -> Unit) {
    val times = family.quickTimes(opened)
    val zone = family.zone
    Choices(
        times.mapIndexed { i, t ->
            when {
                i == 0 -> "Сейчас · ${t.hm(zone)}"
                family.today(t) != family.today(opened) -> "Вчера · ${t.hm(zone)}"
                else -> t.hm(zone)
            }
        },
        times.indexOfFirst { it.stamp(zone) == value },
    ) { select(times[it]) }
}

@Composable
internal fun EventTimeField(label: String, opened: Long, family: Family, value: String,
                            error: String? = null, change: (String) -> Unit) {
    Hint(label)
    TimeChoices(opened, family, value) { change(it.stamp(family.zone)) }
    TemporalField("Своё время • ГГГГ-ММ-ДД ЧЧ:ММ", value, TemporalFormat.DATE_TIME,
        zone = family.zone, error = error, change = change)
}
