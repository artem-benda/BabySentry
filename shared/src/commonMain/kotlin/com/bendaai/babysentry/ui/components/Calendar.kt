package com.bendaai.babysentry.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.Model
import kotlinx.datetime.*

private val months = listOf("Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
    "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь")

@Composable
internal fun CalendarDialog(
    date: LocalDate,
    limit: LocalDate,
    close: () -> Unit,
    marked: ((LocalDate, LocalDate) -> Set<LocalDate>)? = null,
    select: (LocalDate) -> Unit,
) {
    var month by remember { mutableStateOf(date.shift(1 - date.day)) }
    val next = month.plus(1, DateTimeUnit.MONTH)
    val marks = remember(month, marked) { marked?.invoke(month, next).orEmpty() }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Panel(Modifier.widthIn(max = 440.dp).appear().verticalScroll(rememberScrollState()), compact = true) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Action("− год", enabled = month.year > 1) { month = month.minus(1, DateTimeUnit.YEAR) }
                Action("‹", Modifier.semantics { contentDescription = "Предыдущий месяц" },
                    enabled = month.year > 1 || month.month.ordinal > 0) { month = month.minus(1, DateTimeUnit.MONTH) }
                Action("›", Modifier.semantics { contentDescription = "Следующий месяц" }, enabled = next <= limit) { month = next }
                Action("+ год", enabled = month.year < limit.year) {
                    month = minOf(month.plus(1, DateTimeUnit.YEAR), limit.shift(1 - limit.day))
                }
            }
            ChangingText(month) { Heading("${months[it.month.ordinal]} ${it.year}") }
            Row {
                for (day in listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс")) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Hint(day) }
                }
            }
            val offset = month.dayOfWeek.ordinal
            repeat((offset + month.daysUntil(next) + 6) / 7) { week ->
                Row(Modifier.appear(month, delay = week * 18, distance = 6.dp)) {
                    repeat(7) { index ->
                        val d = month.shift(7 * week + index - offset)
                        if (d !in month..<next) Spacer(Modifier.weight(1f))
                        else TextButton({ select(d) }, Modifier.weight(1f).semantics {
                            contentDescription = "$d" + if (d in marks) ", есть записи" else ""
                            selected = date == d
                        }, enabled = d <= limit, contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = if (d == date) colors.primary else colors.surface,
                                contentColor = if (d == date) colors.onPrimary else colors.onSurface
                            )) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(d.day.toString())
                                if (d in marks) HorizontalDivider(Modifier.width(14.dp), 3.dp, LocalContentColor.current)
                            }
                        }
                    }
                }
            }
            if (marked != null) Hint("Подчёркнуты дни с записями")
            FlowRow {
                TextButton({ select(limit) }) { Text("Сегодня") }
                TextButton(close) { Text("Отмена") }
            }
        }
    }
}

@Composable
fun DateLine(m: Model, date: LocalDate, limit: LocalDate, report: Boolean = false, feeding: String? = null, change: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Action("‹", Modifier.semantics { contentDescription = "Предыдущий день" }) { change(date.shift(-1)) }
        Action("$date ▾", Modifier.semantics { contentDescription = "Открыть календарь, $date" }) { open = true }
        TextButton({ change(limit) }) { Text("Сегодня") }
        Action("›", Modifier.semantics { contentDescription = "Следующий день" }, enabled = date < limit) { change(date.shift(1)) }
    }
    if (open) {
        val f = m.family
        val marks = remember(f, m.historyRevision, report, m.filter, feeding, limit) {
            { first: LocalDate, next: LocalDate ->
                fun start(d: LocalDate) = if (report) f.edge(d.shift(-1)) else f.edge(d, "00:00")
                val rows = m.period(start(first), start(next)).events.filter {
                    if (feeding != null) it.child == feeding && it.isMilkFeed
                    else report || m.filter == null || it.child == m.filter
                }
                (0 until first.daysUntil(next)).map { first.shift(it) }.filter { day ->
                    val a = start(day)
                    val b = start(day.shift(1))
                    day <= limit && rows.any { it.start < b && (it.start >= a || feeding == null && (it.end ?: if (it.sleep) m.now else it.start) > a) }
                }.toSet()
            }
        }
        CalendarDialog(date, limit, { open = false }, marks) {
            open = false
            change(it)
        }
    }
}
