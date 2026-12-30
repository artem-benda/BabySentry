package com.bendaai.babysentry.ui.eventeditor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import kotlinx.datetime.*
import com.bendaai.babysentry.ui.family.JournalPhoto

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
    var title by remember { mutableStateOf(old?.title ?: sheet.title) }
    var note by remember { mutableStateOf(old?.note ?: sheet.note) }
    var food by remember { mutableStateOf(old?.food ?: sheet.food) }
    val id = remember(sheet) { old?.id ?: uid() }
    var diaper by remember { mutableStateOf(old?.diaper) }
    val measurements = remember {
        (old?.measurements?.values ?: listOf(null, null, null)).map { it?.numberText().orEmpty() }.toMutableStateList()
    }
    val originalPhoto = remember(old) { old?.let { m.photo(it) } }
    var photo by remember { mutableStateOf(originalPhoto) }
    val photoAllowed = kind == Kind.GROWTH || kind == Kind.MILESTONE ||
        kind == Kind.FEED && food in listOf(Food.PUREE, Food.MEAL)
    var all by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf(old?.amount?.toString().orEmpty()) }
    var unit by remember { mutableStateOf(old?.unit ?: sheet.unit) }
    var side by remember { mutableStateOf(old?.side.orEmpty()) }
    var replaceTimer by remember { mutableStateOf(false) }
    val timing = old?.nursing?.takeIf { !replaceTimer && kind == Kind.FEED && food == Food.BREAST }
    var minutes by remember { mutableStateOf(if (old?.food == Food.BREAST) (old.length(m.now)/60).coerceAtLeast(1).toString() else "") }
    val pauses = remember {
        old?.pauses.orEmpty().map { it.start.stamp(z) to it.end?.stamp(z).orEmpty() }.toMutableStateList()
    }
    var favorite by remember(child, kind) { mutableStateOf<Boolean?>(null) }
    fun clearDetails() {
        title = ""
        amount = ""
        food = null
        side = ""
        minutes = ""
        unit = "мл"
        all = false
    }
    Heading(if (old == null) "Добавить запись" else "Изменить запись")
    Choices(f.children.map { it.name }, f.children.indexOfFirst { it.id == child }) {
        child = f.children[it].id
        all = false
    }
    val c = f.children.find { it.id == child } ?: return
    Choices(Kind.entries.map { it.label }, kind.ordinal) {
        if (kind.ordinal != it && old == null) clearDetails()
        kind = Kind.entries[it]
    }
    if (kind == Kind.FEED || kind == Kind.ACTIVITY) {
        val pinned = c.favorites.filter { it.kind == kind }
        val recent = remember(c, kind, m.historyRevision) { m.suggestions(c.id, kind).filterNot { it in pinned }.take(5) }
        fun apply(item: Favorite) {
            replaceTimer = true
            food = item.food
            title = item.title
            amount = item.amount?.toString().orEmpty()
            unit = item.unit
            minutes = item.minutes?.toString().orEmpty()
            side = item.side
            favorite = item in pinned
        }
        if (pinned.isNotEmpty()) {
            Hint("Избранное · ${c.name}")
            Choices(pinned.map { it.caption() }, -1) { apply(pinned[it]) }
        }
        if (recent.isNotEmpty()) {
            Hint("Недавние · ${c.name}")
            Choices(recent.map { it.caption() }, -1) { apply(recent[it]) }
        }
    }
    val from = runCatching { start.parse(z, "", old?.start) }.getOrNull()
    val until = runCatching { end.parse(z, "", old?.end) }.getOrNull()
    EventTimeField(
        "Начало", opened, f, start, when {
            start.isBlank() -> "Укажите начало"
            from != null && from > m.now -> "Начало в будущем"
            from != null && f.today(from).toString() < c.birth -> "Дата до рождения"
            else -> null
        }
    ) { start = it }
    val startDate = from?.let(f::today) ?: sheet.date
    Reveal(kind in listOf(Kind.DAY, Kind.NIGHT, Kind.ACTIVITY)) {
        EventTimeField(
            "Конец", opened, f, end, when {
                until != null && until > m.now -> "Конец в будущем"
                until != null && from != null && until <= from -> "Конец должен быть позже начала"
                else -> null
            }, defaultDate = startDate, optional = true
        ) { end = it }
        if (end.isBlank() && kind != Kind.ACTIVITY && old == null) Hint("Без времени окончания запустится таймер сна.")
    }
    Column(Modifier.fillMaxWidth().resizeSmoothly(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (kind) {
            Kind.NIGHT -> {
                pauses.forEachIndexed { index, p ->
                    EventTimeField(
                        "Пауза ${index + 1} • начало",
                        opened,
                        f,
                        p.first,
                        defaultDate = startDate
                    ) { pauses[index] = p.copy(first = it) }
                    EventTimeField(
                        "Снова спит • время",
                        opened,
                        f,
                        p.second,
                        defaultDate = LocalDate.Formats.ISO.parseOrNull(p.first.substringBefore(' '))
                            ?: startDate,
                        optional = true
                    ) { pauses[index] = p.copy(second = it) }
                    TextButton({ pauses.removeAt(index) }) { Text("Убрать паузу") }
                }
                Action("＋ Пробуждение") { pauses.add("$startDate ${opened.hm(z)}" to "") }
            }
            Kind.DAY -> Unit
            Kind.DIAPER -> Choices(Diaper.entries.map { it.label }, diaper?.ordinal ?: -1) { diaper = Diaper.entries[it] }
            Kind.GROWTH -> {
                Hint("Заполните одно или несколько измерений")
                Measurements.labels.forEachIndexed { index, label ->
                    val value = measurements[index]
                    val invalid = value.isNotBlank() && value.trim().replace(',', '.').toDoubleOrNull()
                        ?.let { it.isFinite() && it > 0 } != true
                    Field(label, value, keyboard = KeyboardType.Decimal,
                        error = if (invalid) "Введите число больше нуля" else null) { measurements[index] = it }
                }
            }
            Kind.MILESTONE -> {
                val options = listOf("Первая улыбка", "Первый зуб", "Первые шаги", "Первое слово", "Фото месяца")
                Choices(options, options.indexOf(title)) { title = options[it] }
                Field("Достижение", title) { title = it }
            }
            Kind.ACTIVITY -> {
                Field("Название", title, error = if (title.isBlank()) "Введите название" else null) { title = it }
            }
            Kind.FEED -> {
                val options = if (all) Food.entries else (c.foods() + listOfNotNull(food)).distinct()
                Hint(c.diet.label)
                Choices(options.map { it.label }, options.indexOfFirst { it == food }) { food = options[it] }
                if (!all) TextButton({ all = true }) { Text("Все варианты") }
                if (timing != null) {
                    Text("Таймер · ${timing.total.timerText()}")
                    Hint("Левая ${timing.left.timerText()} · Правая ${timing.right.timerText()} · последняя ${timing.last.label.lowercase()}")
                    TextButton({ replaceTimer = true }) { Text("Заменить показания ручным вводом") }
                } else if (food == Food.BREAST) {
                    if (old?.nursing != null) {
                        Hint("Ручная запись заменит показания таймера и разбивку по сторонам.")
                        TextButton({ replaceTimer = false }) { Text("Вернуть показания таймера") }
                    }
                    Field("Длительность, мин", minutes, keyboard = KeyboardType.Number,
                        error = when {
                            (minutes.toIntOrNull() ?: 0) <= 0 -> "Введите число больше 0"
                            from != null && from + minutes.toInt() * 60L > m.now -> "Кормление закончится в будущем. Измените начало."
                            else -> null
                        }) { minutes = it }
                    val sides = listOf("", "Левая","Правая","Обе")
                    Choices(listOf("Не указано") + sides.drop(1),sides.indexOf(side)) { side = sides[it] }
                } else if (food != null) {
                    if (food !in listOf(Food.MILK,Food.FORMULA)) {
                        Field("Название", title, error = if (title.isBlank()) "Введите название" else null) { title = it }
                        Choices(listOf("мл","г"),if (unit == "г") 1 else 0) { unit = if (it == 1) "г" else "мл" }
                    }
                    Field("Количество • необязательно", amount, keyboard = KeyboardType.Decimal,
                        error = if (amount.isNotBlank() && amount.replace(',', '.').toDoubleOrNull()?.let { it.isFinite() && it >= 0 } != true)
                            "Введите число от 0" else null) { amount = it }
                }
            }
        }
        if (kind == Kind.FEED || kind == Kind.ACTIVITY) {
            Toggle("Сохранить в избранном · ${c.name}", favorite ?: (old?.favorite() in c.favorites)) { favorite = it }
        }
    }
    if (photoAllowed) {
        photo?.let { JournalPhoto(it) }
        FlowRow {
            Action(if (photo == null) "Добавить фото" else "Заменить фото") {
                m.pickPhoto { value ->
                    if (value != null && value.isNotBlank()) photo = value
                    if (value == "") m.error = "Не удалось открыть фото"
                }
            }
            if (photo != null) TextButton({ photo = null }) { Text("Убрать фото") }
        }
    } else if (photo != null) {
        Hint("При сохранении этого типа записи фото будет удалено.")
    }
    Field(if (photoAllowed) "Наблюдения" else "Заметка", note) { note = it }
    Action("Сохранить",Modifier.fillMaxWidth(),true) {
        val attached = photo.takeIf { photoAllowed }
        m.save(attached?.takeIf { it != originalPhoto }?.let { id to it }) {
            val a = start.parse(z, "Начало", old?.start)
            val item = food.takeIf { kind == Kind.FEED }
            val finish = when {
                timing != null -> a + (old.end!! - old.start)
                item == Food.BREAST -> a + parseMinutes(minutes, "Длительность кормления") * 60L
                kind !in listOf(Kind.DAY, Kind.NIGHT, Kind.ACTIVITY) || end.isBlank() -> null
                else -> end.parse(z, "Конец", old?.end)
            }
            fun measurement(index: Int): Double? {
                val value = measurements[index].trim()
                if (value.isBlank()) return null
                return requireNotNull(value.replace(',', '.').toDoubleOrNull()) {
                    "${Measurements.labels[index]} — введите число"
                }
            }
            val e = Event(id = id, child = c.id, kind = kind, start = a, end = finish,
                diaper = diaper.takeIf { kind == Kind.DIAPER }, hasPhoto = attached != null,
                measurements = if (kind == Kind.GROWTH) Measurements(measurement(0), measurement(1), measurement(2)) else null,
                title = if (kind == Kind.MILESTONE || kind == Kind.ACTIVITY || item in listOf(Food.MEAL,Food.DRINK,Food.PUREE)) title else "",
                note = note, food = item,
                nursing = timing,
                side = timing?.sides ?: if (item == Food.BREAST) side else "",
                amount = if (item != null && item != Food.BREAST && amount.isNotBlank())
                    requireNotNull(amount.trim().replace(',', '.').toDoubleOrNull()) {
                        "Количество — введите число"
                    } else null,
                unit = if (item in listOf(Food.MILK, Food.FORMULA)) "мл" else unit,
                pauses = if (kind != Kind.NIGHT) emptyList() else pauses.mapIndexed { i,p ->
                    val prior = old?.pauses?.getOrNull(i)
                    Pause(p.first.parse(z, "Пауза ${i + 1} • Начало", prior?.start),p.second.takeIf(String::isNotBlank)?.parse(z, "Пауза ${i + 1} • Конец", prior?.end))
                })
            val changed = it.change(listOf(e), m.now)
            val updated = if (e.kind !in listOf(Kind.FEED, Kind.ACTIVITY) || favorite == null) changed else {
                val choices = if (favorite == true) (listOf(e.favorite()) + c.favorites).distinct() else c.favorites - e.favorite()
                changed.copy(children = changed.children.map { child ->
                    if (child.id == c.id) child.copy(favorites = choices) else child
                })
            }
            // Preserve form indices for validation, then keep the active pause last.
            if (e.pauses.size < 2) updated else updated.copy(
                events = updated.events.dropLast(1) + e.copy(pauses = e.pauses.sortedBy { pause -> pause.start })
            )
        }
    }
    if (old != null) TextButton({ m.remove(old) }) { Text("Удалить запись",color = colors.error) }
}

private fun Favorite.caption() = listOfNotNull(
    food?.label, title.takeIf { it.isNotBlank() }, amount?.let { "${it.toString().removeSuffix(".0")} $unit" },
    minutes?.let { "$it мин" }, side.takeIf { it.isNotBlank() },
).joinToString(" · ")
