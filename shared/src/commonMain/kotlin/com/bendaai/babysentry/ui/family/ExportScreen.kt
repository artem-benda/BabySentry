package com.bendaai.babysentry.ui.family

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import kotlinx.coroutines.*
import kotlinx.datetime.daysUntil

@Composable
internal fun ExportScreen(m: Model) {
    val family = m.family
    val today = family.today(m.now)
    var start by remember { mutableStateOf(today.shift(-6)) }
    var end by remember { mutableStateOf(today) }
    var picker by remember { mutableIntStateOf(0) }
    var child by remember { mutableStateOf<String?>(null) }
    var scope by remember { mutableStateOf(Scope.ALL) }
    val job = rememberCoroutineScope()
    Heading("Семейный отчёт")
    Choices(listOf("Все") + family.children.map { it.name }, family.children.indexOfFirst { it.id == child } + 1) {
        child = family.children.getOrNull(it - 1)?.id
    }
    Choices(Scope.entries.map { it.title }, scope.ordinal) { scope = Scope.entries[it] }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Action("С $start ▾") { picker = 1 }
        Action("По $end ▾") { picker = 2 }
    }
    if (picker > 0) CalendarDialog(if (picker == 1) start else end, today, { picker = 0 }) {
        if (picker == 1) { start = it; end = maxOf(end, it) } else { end = it; start = minOf(start, it) }
        picker = 0
    }
    val period = remember(start, end, m.historyRevision) {
        val from = start.shift(-start.daysUntil(end) - 1)
        m.period(family.edge(from, "00:00"), family.edge(end.shift(1), "00:00"))
    }
    val report = remember(period, start, end, scope, child, m.now / 60) {
        period.familyReport(start, end, child, scope, m.now)
    }
    Panel {
        Hint(report.title)
        if (end == today) Hint("Текущий день ещё идёт. Предыдущий период взят целиком.")
        report.comparison.chunked(3).forEach { (name, current, previous) ->
            Text(name, fontWeight = FontWeight.Bold, color = colors.primary)
            Text(current)
            Hint(previous)
        }
    }
    var status by remember(start, end, child, scope) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Panel {
        Text("Экспорт · записей ${report.lines.size}")
        Hint("Файл содержит имена и заметки, без фотографий. Выберите место сохранения.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (type in listOf("PDF", "CSV")) Action("Сохранить $type", primary = type == "PDF", enabled = !busy) {
                busy = true
                val name = "BabySentry-$start-$end.${type.lowercase()}"
                status = "Подготовка файла…"
                job.launch {
                    try {
                        val bytes = withContext(Dispatchers.Default) {
                            if (type == "PDF") report.pdf() else report.csv().encodeToByteArray()
                        }
                        m.export(name, bytes) {
                            busy = false
                            status = it
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        busy = false
                        status = "Не удалось создать файл"
                    }
                }
            }
        }
        if (status.isNotBlank()) Hint(status)
    }
    var limit by remember(start, end, child, scope) { mutableIntStateOf(20) }
    report.lines.take(limit).forEach {
        Column {
            Hint("${it.start} · ${it.name}")
            Text(it.detail + (it.seconds?.let { n -> " · ${duration(n)}" } ?: ""))
        }
    }
    if (report.lines.size > limit) Action("Показать ещё") { limit += 20 }
}
