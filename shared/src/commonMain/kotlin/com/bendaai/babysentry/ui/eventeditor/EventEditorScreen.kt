package com.bendaai.babysentry.ui.eventeditor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import kotlinx.datetime.*

@Composable
fun EventEditorScreen(m: Model, sheet: Sheet.Editor) {
    val f = m.family
    val z = f.zone
    val old = sheet.event
    val opened = remember(sheet) { timestamp() }
    var child by remember { mutableStateOf(old?.child ?: sheet.child ?: f.children.singleOrNull()?.id) }
    var kind by remember { mutableStateOf(old?.kind ?: sheet.kind) }
    var start by remember { mutableStateOf(old?.start?.stamp(z) ?: "${sheet.date} ${opened.hm(z)}") }
    var end by remember { mutableStateOf(old?.end?.stamp(z).orEmpty()) }
    var title by remember { mutableStateOf(old?.title.orEmpty()) }
    var note by remember { mutableStateOf(old?.note.orEmpty()) }
    var food by remember { mutableStateOf(old?.food) }
    var all by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf(old?.amount?.toString().orEmpty()) }
    var unit by remember { mutableStateOf(old?.unit ?: "мл") }
    var side by remember { mutableStateOf(old?.side.orEmpty()) }
    var minutes by remember { mutableStateOf(if (old?.food == Food.BREAST) (old.length(m.now)/60).toString() else "") }
    val pauses = remember {
        old?.pauses.orEmpty().map { it.start.stamp(z) to it.end?.stamp(z).orEmpty() }.toMutableStateList()
    }
    Heading(if (old == null) "Добавить запись" else "Изменить запись")
    Choices(f.children.map { it.name }, f.children.indexOfFirst { it.id == child }) {
        child = f.children[it].id
        all = false
    }
    val c = f.children.find { it.id == child } ?: return
    Choices(Kind.entries.map { it.label },kind.ordinal) { kind = Kind.entries[it] }
    Hint("Формат • ГГГГ-ММ-ДД ЧЧ:ММ")
    EventTimeField("Начало", opened, z, start) { start = it }
    if (kind != Kind.FEED) EventTimeField("Конец • необязательно", opened, z, end) { end = it }
    when (kind) {
        Kind.NIGHT -> {
            pauses.forEachIndexed { index, p ->
                EventTimeField("Пауза ${index+1} • начало", opened, z, p.first) { pauses[index] = p.copy(first = it) }
                EventTimeField("Снова спит • время", opened, z, p.second) { pauses[index] = p.copy(second = it) }
                TextButton({ pauses.removeAt(index) }) { Text("Убрать паузу") }
            }
            Action("＋ Пробуждение") { pauses.add(opened.stamp(z) to "") }
        }
        Kind.DAY -> Unit
        Kind.ACTIVITY -> {
            Field("Название",title) { title = it }
            val recent = f.events.filter { it.kind == Kind.ACTIVITY }.map { it.title }.distinct().takeLast(6)
            Choices(recent,recent.indexOf(title)) { title = recent[it] }
        }
        Kind.FEED -> {
            val options = if (all) Food.entries else (c.foods() + listOfNotNull(food)).distinct()
            Hint(c.diet.label)
            Choices(options.map { it.label }, options.indexOfFirst { it == food }) { food = options[it] }
            if (!all) TextButton({ all = true }) { Text("Все варианты") }
            if (food == Food.BREAST) {
                Field("Длительность, мин",minutes) { minutes = it }
                val sides = listOf("", "Левая","Правая","Обе")
                Choices(listOf("Не указано") + sides.drop(1),sides.indexOf(side)) { side = sides[it] }
            } else if (food != null) {
                if (food !in listOf(Food.MILK,Food.FORMULA)) {
                    Field("Название",title) { title = it }
                    Choices(listOf("мл","г"),if (unit == "г") 1 else 0) { unit = if (it == 1) "г" else "мл" }
                }
                Field("Количество • необязательно",amount) { amount = it }
            }
        }
    }
    Field("Заметка",note) { note = it }
    Action("Сохранить",Modifier.fillMaxWidth(),true) {
        m.save {
            val a = start.parse(z, "Начало", old?.start)
            val item = food.takeIf { kind == Kind.FEED }
            val finish = when {
                item == Food.BREAST -> a + parseMinutes(minutes, "Длительность кормления") * 60L
                kind == Kind.FEED || end.isBlank() -> null
                else -> end.parse(z, "Конец", old?.end)
            }
            val e = Event(id = old?.id ?: uid(), child = c.id, kind = kind, start = a, end = finish,
                title = if (kind == Kind.ACTIVITY || item in listOf(Food.MEAL,Food.DRINK,Food.PUREE)) title else "",
                note = note, food = item,
                side = if (item == Food.BREAST) side else "",
                amount = if (item != null && item != Food.BREAST && amount.isNotBlank())
                    requireNotNull(amount.trim().replace(',', '.').toDoubleOrNull()) {
                        "Количество — введите число"
                    } else null,
                unit = if (item in listOf(Food.MILK, Food.FORMULA)) "мл" else unit,
                pauses = if (kind != Kind.NIGHT) emptyList() else pauses.mapIndexed { i,p ->
                    val prior = old?.pauses?.getOrNull(i)
                    Pause(p.first.parse(z, "Пауза ${i + 1} • Начало", prior?.start),p.second.takeIf(String::isNotBlank)?.parse(z, "Пауза ${i + 1} • Конец", prior?.end))
                })
            val updated = it.change(listOf(e), m.now)
            // Preserve form indices for validation, then keep the active pause last.
            if (e.pauses.size < 2) updated else updated.copy(
                events = updated.events.dropLast(1) + e.copy(pauses = e.pauses.sortedBy { pause -> pause.start })
            )
        }
    }
    if (old != null) TextButton({ m.remove(old) }) { Text("Удалить запись",color = colors.error) }
}
