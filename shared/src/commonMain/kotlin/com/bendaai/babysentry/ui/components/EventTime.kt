package com.bendaai.babysentry.ui.components

import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.AppLanguage
import com.bendaai.babysentry.Languages
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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

internal fun Family.quickTime(opened: Long, minutes: Int): Long {
    val time = opened.local(zone).time
    val base = opened - time.second
    // Only round five-minute multiples. A shorter custom interval could otherwise be in the future.
    val remainder = time.minute % QUICK_TIME_STEP
    val anchor = if (roundTimes && minutes % QUICK_TIME_STEP == 0 && remainder != 0) {
        base + (QUICK_TIME_STEP - remainder) * 60L
    } else base
    return anchor - minutes * 60L
}

internal fun Family.quickTimes(opened: Long): List<Long> =
    listOf(opened) + intervals.map { quickTime(opened, it) }.distinct().sortedDescending()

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
    Column {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            TextButton({ calendar = true }) { Text("$day ▾") }
            if (optional) TextButton({ change(""); expanded = false }) { Text(Strings.remove) }
            IconButton(
                { manual = !manual },
                Modifier.semantics {
                    contentDescription = Strings.enterDateAndTimeManually
                    selected = manual
                }
            ) { Text("✎") }
        }
        fun step(seconds: Long) {
            val base = current ?: family.edge(date, opened.hm(zone))
            change((base + seconds).stamp(zone))
        }
        Surface(color = colors.background, shape = RoundedCornerShape(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    { step(-60) },
                    Modifier.semantics { contentDescription = Strings.oneMinuteEarlier }
                ) { Text("−1", fontSize = 16.sp) }
                Box(
                    Modifier.weight(1f).heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { clock = true }
                        .semantics { contentDescription = Strings.selectTime01(label, hm) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(hm.ifBlank { Strings.time }, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                }
                TextButton(
                    { step(60) },
                    Modifier.semantics { contentDescription = Strings.oneMinuteLater }
                ) { Text("+1", fontSize = 16.sp) }
            }
        }
        val times = remember(opened, date, family.intervals, family.roundTimes, zone) {
            family.timeOptions(opened, date)
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            maxItemsInEachRow = 4,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            times.forEach { time ->
                val caption = when {
                    time == opened -> Strings.now.replaceFirstChar { it.uppercase() }
                    family.today(time) == date.shift(-1) -> Strings.yesterday0Formatted(time.hm(zone))
                    family.today(time) != date -> "${family.today(time).shortDate()} ${time.hm(zone)}"
                    else -> time.hm(zone)
                }
                PresetChip(
                    caption, time.stamp(zone) == value, Modifier.weight(1f),
                    stretch = true,
                    description = if (time == opened) Strings.now0(time.hm(zone)) else null
                ) { change(time.stamp(zone)) }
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
