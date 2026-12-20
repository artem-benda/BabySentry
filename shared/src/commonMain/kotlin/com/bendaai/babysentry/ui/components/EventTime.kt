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

internal fun eventTimes(opened: Long) = listOf(0, 10, 20, 30).map { opened - it * 60L }

@Composable
internal fun TimeChoices(opened: Long, zone: TimeZone, value: String, select: (Long) -> Unit) {
    val times = eventTimes(opened)
    Choices(
        listOf("Сейчас", "−10 мин", "−20 мин", "−30 мин"),
        times.indexOfFirst { it.stamp(zone) == value },
    ) { select(times[it]) }
}

@Composable
internal fun EventTimeField(label: String, opened: Long, zone: TimeZone, value: String, change: (String) -> Unit) {
    Hint(label)
    TimeChoices(opened, zone, value) { change(it.stamp(zone)) }
    TemporalField("Своё время • ГГГГ-ММ-ДД ЧЧ:ММ", value, TemporalFormat.DATE_TIME, change = change)
}
