package com.bendaai.babysentry.ui.components

import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.AppLanguage
import com.bendaai.babysentry.Languages
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.domain.sleep.*
import kotlinx.datetime.LocalDate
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
    // Round up before subtracting so the first preset precedes the current minute.
    val remainder = time.minute % QUICK_TIME_STEP
    val anchor = if (roundTimes && remainder != 0) {
        base + (QUICK_TIME_STEP - remainder) * 60L
    } else base
    return listOf(opened) + quickTimeIntervals.filter { it in intervals }.map { anchor - it * 60L }
}

private val shortMonths
    get() =
        listOf(
            Strings.jan,
            Strings.feb,
            Strings.mar,
            Strings.apr,
            Strings.mayLabel,
            Strings.jun,
            Strings.jul,
            Strings.aug,
            Strings.sep,
            Strings.oct,
            Strings.nov,
            Strings.dec
        )

internal fun monthShort(index: Int) = shortMonths[index]

internal fun LocalDate.shortDate(includeYear: Boolean = false): String {
    val name = monthShort(month.ordinal)
    return when (Languages.current) {
        AppLanguage.ZH -> (if (includeYear) "${year}年" else "") + "$name${day}日"
        AppLanguage.EN -> "$name $day" + if (includeYear) ", $year" else ""
        else -> "$day $name" + if (includeYear) " $year" else ""
    }
}

internal fun Family.timeOptions(opened: Long, date: LocalDate): List<Long> {
    if (date == today(opened)) return quickTimes(opened)
    // Historical buttons set only the clock. Skip nonexistent times during a DST transition.
    return quickTimes(opened).mapNotNull { preset ->
        runCatching { date.at(preset.hm(zone), zone) }.getOrNull()
    }.distinct()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EventTimeField(
    label: String,
    opened: Long,
    family: Family,
    value: String,
    error: String? = null,
    defaultDate: LocalDate = family.today(opened),
    optional: Boolean = false,
    change: (String) -> Unit,
) {
    val zone = family.zone
    val today = family.today(opened)
    val date = LocalDate.Formats.ISO.parseOrNull(value.substringBefore(' ')) ?: defaultDate
    val hm = value.substringAfter(' ', "")
    val current = runCatching { value.parse(zone, label) }.getOrNull()
    var calendar by remember { mutableStateOf(false) }
    var clock by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(value.isNotEmpty() || !optional) }
    if (!expanded) {
        TextButton({ expanded = true }) { Text("＋ $label") }
        return
    }
    val stamp =
        date.shortDate(today.year != date.year)
    val day = when (date) {
        today -> Strings.todayDate(stamp)
        today.shift(-1) -> Strings.yesterday0(stamp)
        else -> stamp
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Text(label)
            TextButton({ calendar = true }) { Text("$day ▾") }
            if (optional) TextButton({ change(""); expanded = false }) { Text(Strings.remove) }
        }
        val times = remember(opened, date, family.intervals, family.roundTimes, zone) {
            family.timeOptions(opened, date)
        }
        Choices(times.map { t ->
            when {
                t == opened -> Strings.now0(t.hm(zone))
                family.today(t) != date -> Strings.yesterday0Formatted(t.hm(zone))
                else -> t.hm(zone)
            }
        }, times.indexOfFirst { it.stamp(zone) == value }) { change(times[it].stamp(zone)) }
        fun step(seconds: Long) {
            val base = current ?: family.edge(date, opened.hm(zone))
            change((base + seconds).stamp(zone))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Action(
                "−1",
                Modifier.semantics { contentDescription = Strings.oneMinuteEarlier }) { step(-60) }
            Action(hm.ifBlank { Strings.time }, Modifier.weight(1f).semantics {
                contentDescription = Strings.selectTime01(label, hm)
            }) { clock = true }
            Action("+1", Modifier.semantics { contentDescription = Strings.oneMinuteLater }) {
                step(
                    60
                )
            }
            IconButton(
                { manual = !manual },
                Modifier.semantics { contentDescription = Strings.enterDateAndTimeManually }) {
                Text("✎")
            }
        }
        if (manual) {
            TemporalField(
                Strings.dateAndTime,
                value,
                TemporalFormat.DATE_TIME,
                zone = zone,
                error = error,
                change = change
            )
        } else if (error != null || value.isNotBlank() && current == null) {
            Text(error ?: Strings.checkDateAndTime, color = colors.error)
        }
    }
    if (calendar) CalendarDialog(minOf(today, date), today, { calendar = false }) {
        calendar = false
        change("$it ${hm.ifBlank { opened.hm(zone) }}")
    }
    if (clock) {
        val time = (current ?: opened).local(zone).time
        val state = rememberTimePickerState(time.hour, time.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { clock = false },
            text = { Box(Modifier.horizontalScroll(rememberScrollState())) { TimeInput(state) } },
            confirmButton = {
                TextButton({
                    val timeText =
                        kotlinx.datetime.LocalTime(state.hour, state.minute).toString().take(5)
                    change("$date $timeText")
                    clock = false
                }) { Text(Strings.select) }
            },
            dismissButton = { TextButton({ clock = false }) { Text(Strings.cancel) } })
    }
}
