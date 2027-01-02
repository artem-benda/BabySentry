package com.bendaai.babysentry.ui.eventeditor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import com.bendaai.babysentry.ui.family.JournalPhoto
import kotlinx.datetime.*

@Composable
fun EventEditorScreen(m: Model, sheet: Sheet.Editor, close: () -> Unit) {
    val f = m.family
    val z = f.zone
    val old = sheet.event
    val opened = remember(sheet) { m.now }
    var selectedIds by remember(sheet) {
        mutableStateOf(setOfNotNull(old?.child ?: sheet.child ?: f.children.singleOrNull()?.id))
    }
    val selectedChildren = f.children.filter { it.id in selectedIds }
    val draftIds = remember(sheet, f.children.map { it.id }) {
        f.children.associate { it.id to (old?.id ?: uid()) }
    }
    val kind = old?.kind ?: sheet.kind
    val supportsFavorites = kind == Kind.FEED || kind == Kind.ACTIVITY
    var start by remember { mutableStateOf(old?.start?.stamp(z) ?: "${sheet.date} ${opened.hm(z)}") }
    var end by remember { mutableStateOf(old?.end?.stamp(z).orEmpty()) }
    var title by remember { mutableStateOf(old?.title ?: sheet.title) }
    var note by remember { mutableStateOf(old?.note ?: sheet.note) }
    var selectedFood by remember { mutableStateOf(old?.food ?: sheet.food) }
    val preferredFoods = if (kind == Kind.FEED) selectedChildren.flatMap { it.foods() }.distinct() else emptyList()
    val food = if (kind == Kind.FEED) selectedFood ?: preferredFoods.singleOrNull() else null
    var diaper by remember { mutableStateOf(old?.diaper) }
    val measurements = remember {
        (old?.measurements?.values ?: listOf(null, null, null)).map { it?.numberText().orEmpty() }.toMutableStateList()
    }
    val originalPhoto = remember(old) { old?.let { m.photo(it) } }
    var photo by remember { mutableStateOf(originalPhoto) }
    val photoAllowed = kind == Kind.GROWTH || kind == Kind.MILESTONE ||
        kind == Kind.FEED && food in listOf(Food.PUREE, Food.MEAL)
    var amount by remember { mutableStateOf(old?.amount?.numberText().orEmpty()) }
    var unit by remember { mutableStateOf(old?.unit ?: sheet.unit) }
    var side by remember { mutableStateOf(old?.side.orEmpty()) }
    var replaceTimer by remember { mutableStateOf(false) }
    val timing = old?.nursing?.takeIf { !replaceTimer && kind == Kind.FEED && food == Food.BREAST }
    var minutes by remember {
        val initial = if (old?.food == Food.BREAST) (old.length(m.now) / 60).coerceAtLeast(1).toString() else ""
        mutableStateOf(initial)
    }
    val pauses = remember {
        old?.pauses.orEmpty().map { it.start.stamp(z) to it.end?.stamp(z).orEmpty() }.toMutableStateList()
    }
    var favorite by remember { mutableStateOf<Boolean?>(null) }
    val active = Favorite(
        kind, title, food, amount.replace(',', '.').toDoubleOrNull(),
        unit, side, minutes.toIntOrNull()
    )
    val from = runCatching { start.parse(z, "", old?.start) }.getOrNull()
    val until = runCatching { end.parse(z, "", old?.end) }.getOrNull()

    fun save() {
        if (selectedChildren.isEmpty()) return
        val eventIds = draftIds.filterKeys { it in selectedIds }
        val attached = photo.takeIf { photoAllowed }
        val photos = if (attached != null && attached != originalPhoto) {
            eventIds.values.associateWith { attached }
        } else emptyMap()
        m.saveWithPhotos(photos) { family ->
            val a = start.parse(z, Strings.start, old?.start)
            val finish = when {
                timing != null -> a + (old.end!! - old.start)
                food == Food.BREAST -> a + parseMinutes(minutes, Strings.feedingDuration) * 60L
                kind !in listOf(Kind.DAY, Kind.NIGHT, Kind.ACTIVITY) || end.isBlank() -> null
                else -> end.parse(z, Strings.end, old?.end)
            }
            fun measurement(index: Int): Double? {
                val value = measurements[index].trim()
                if (value.isBlank()) return null
                return requireNotNull(value.replace(',', '.').toDoubleOrNull()) {
                    Strings.numberRequired(Measurements.labels[index])
                }
            }
            val events = eventIds.map { (childId, id) ->
                Event(
                    id = id, child = childId, kind = kind, start = a, end = finish,
                    diaper = diaper.takeIf { kind == Kind.DIAPER }, hasPhoto = attached != null,
                    measurements = if (kind == Kind.GROWTH) {
                        Measurements(measurement(0), measurement(1), measurement(2))
                    } else null,
                    title = if (kind == Kind.MILESTONE || kind == Kind.ACTIVITY ||
                        food in listOf(Food.MEAL, Food.DRINK, Food.PUREE)
                    ) title else "",
                    note = note, food = food,
                    nursing = timing,
                    side = timing?.sides ?: if (food == Food.BREAST) side else "",
                    amount = if (food != null && food != Food.BREAST && amount.isNotBlank())
                        requireNotNull(amount.trim().replace(',', '.').toDoubleOrNull()) {
                            Strings.amountEnterANumber
                        } else null,
                    unit = if (food in listOf(Food.MILK, Food.FORMULA)) VolumeUnit.ML else unit,
                    pauses = if (kind != Kind.NIGHT) emptyList() else pauses.mapIndexed { i, p ->
                        val prior = old?.pauses?.getOrNull(i)
                        Pause(
                            p.first.parse(z, Strings.pause0StartFormatted(i + 1), prior?.start),
                            p.second.takeIf(String::isNotBlank)?.parse(z, Strings.pause0End(i + 1), prior?.end)
                        )
                    }
                )
            }
            val changed = family.change(events, m.now)
            val updated = if (!supportsFavorites || favorite == null) changed else {
                val item = events.first().favorite()
                changed.copy(children = changed.children.map { child ->
                    if (child.id !in eventIds) child
                    else if (favorite == true) child.copy(favorites = (listOf(item) + child.favorites).distinct())
                    else child.copy(favorites = child.favorites - item)
                })
            }
            // Validate pauses in form order before moving the active pause to the end.
            if (pauses.size < 2) updated else updated.copy(
                events = updated.events.dropLast(events.size) + events.map { event ->
                    event.copy(pauses = event.pauses.sortedBy { it.start })
                }
            )
        }
    }

    val count = selectedChildren.size
    EventForm(
        kind.formTitle(old != null), close, ::save,
        saveLabel = if (count > 1) Strings.saveForChildren(count) else Strings.save,
        enabled = count > 0
    ) {
        ChildSelector(f.children, selectedIds, multiple = old == null) { ids ->
            // Keep the displayed food and portion together when adding a sibling with another diet.
            if (ids.size > 1 && amount.isNotBlank()) selectedFood = food
            selectedIds = ids
        }
        if (count == 0) return@EventForm
        if (supportsFavorites) {
            Suggestions(m, selectedChildren, kind, active) { item ->
                replaceTimer = true
                selectedFood = item.food
                title = item.title
                amount = item.amount?.numberText().orEmpty()
                unit = item.unit
                minutes = item.minutes?.toString().orEmpty()
                side = item.side
                favorite = null
            }
        }
        when (kind) {
            Kind.DAY, Kind.NIGHT -> Unit
            Kind.DIAPER -> {
                Diaper.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { option ->
                            Action(
                                option.label, Modifier.weight(1f).semantics { selected = diaper == option },
                                primary = diaper == option
                            ) {
                                diaper = option
                            }
                        }
                    }
                }
            }
            Kind.GROWTH -> {
                Hint(Strings.enterOneOrMoreMeasurements)
                val labels = Measurements.labels
                RelatedFields(labels.size) { index, modifier ->
                    val value = measurements[index]
                    val invalid = value.isNotBlank() && value.trim().replace(',', '.').toDoubleOrNull()
                        ?.let { it.isFinite() && it > 0 } != true
                    EditorField(
                        labels[index], value, modifier, keyboard = KeyboardType.Decimal,
                        error = if (invalid) Strings.enterANumberAboveZero else null
                    ) { measurements[index] = it }
                }
            }
            Kind.MILESTONE -> {
                val options = listOf(
                    Strings.firstSmile, Strings.firstTooth, Strings.firstSteps,
                    Strings.firstWord, Strings.monthlyPhoto
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    options.forEach { option ->
                        PresetChip(option, title == option) { title = option }
                    }
                }
                EditorField(Strings.milestone, title) { title = it }
            }
            Kind.ACTIVITY -> {
                EditorField(Strings.name, title, error = if (title.isBlank()) Strings.enterAName else null) {
                    title = it
                }
            }
            Kind.FEED -> {
                val bottle = food == Food.MILK || food == Food.FORMULA
                val invalid = amount.isNotBlank() && amount.replace(',', '.').toDoubleOrNull()
                    ?.let { it.isFinite() && it >= 0 } != true
                val amountError = if (invalid) Strings.enter0OrMore else null
                RelatedFields(if (bottle) 2 else 1) { index, modifier ->
                    if (index == 0) {
                        FeedingType(preferredFoods, food, modifier) { selectedFood = it }
                    } else {
                        EditorField(
                            Strings.volumeMl, amount, modifier, KeyboardType.Decimal, amountError
                        ) { amount = it }
                    }
                }
                if (timing != null) {
                    Text(Strings.timer0(timing.total.timerText()))
                    Hint(Strings.left0Right1Last2(timing.left.timerText(), timing.right.timerText(), timing.last.label.lowercase()))
                    TextButton({ replaceTimer = true }) { Text(Strings.enterTimeManuallyInstead) }
                } else if (food == Food.BREAST) {
                    if (old?.nursing != null) {
                        Hint(Strings.manualInputReplacesTheTimerAnd)
                        TextButton({ replaceTimer = false }) { Text(Strings.restoreTimerData) }
                    }
                    EditorField(Strings.durationMin, minutes, keyboard = KeyboardType.Number,
                        error = when {
                            (minutes.toIntOrNull() ?: 0) <= 0 -> Strings.enterANumberAboveZeroLabel
                            from != null && from + minutes.toInt() * 60L > m.now -> Strings.feedingWouldEndInTheFuture
                            else -> null
                        }) { minutes = it }
                    val sides = listOf("", FeedSide.LEFT, FeedSide.RIGHT, FeedSide.BOTH)
                    Choices(
                        listOf(Strings.notSpecified) + sides.drop(1).map { FeedSide.label(it) },
                        sides.indexOf(side)
                    ) { side = sides[it] }
                }
                if (food != null && !bottle && food != Food.BREAST) {
                    EditorField(Strings.name, title, error = if (title.isBlank()) Strings.enterAName else null) {
                        title = it
                    }
                    Choices(
                        listOf(Strings.milliliters, Strings.grams),
                        if (unit == VolumeUnit.GRAM) 1 else 0
                    ) { unit = if (it == 1) VolumeUnit.GRAM else VolumeUnit.ML }
                    EditorField(
                        Strings.amountOptional, amount, keyboard = KeyboardType.Decimal, error = amountError
                    ) { amount = it }
                }
            }
        }
        val startDate = from?.let(f::today) ?: sheet.date
        val beforeBirth = selectedChildren.firstOrNull { startDate.toString() < it.birth }
        EventTimeField(
            Strings.start, opened, f, start, when {
                start.isBlank() -> Strings.enterStartTime
                from != null && from > m.now -> Strings.startIsInTheFuture
                from != null && beforeBirth != null -> {
                    if (count > 1) Strings.entryBeforeBirth(beforeBirth.name) else Strings.beforeBirth
                }
                else -> null
            }
        ) { start = it }
        if (kind == Kind.DAY || kind == Kind.NIGHT || kind == Kind.ACTIVITY) {
            EventTimeField(
                Strings.end, opened, f, end, when {
                    until != null && until > m.now -> Strings.endIsInTheFuture
                    until != null && from != null && until <= from -> Strings.endMustBeAfterStart
                    else -> null
                }, defaultDate = startDate, optional = true
            ) { end = it }
            if (end.isBlank() && kind != Kind.ACTIVITY && old == null) Hint(Strings.withoutAnEndTimeTheSleep)
        }
        if (kind == Kind.NIGHT) {
            pauses.forEachIndexed { index, p ->
                EventTimeField(
                    Strings.pause0Start(index + 1),
                    opened,
                    f,
                    p.first,
                    defaultDate = startDate
                ) { pauses[index] = p.copy(first = it) }
                EventTimeField(
                    Strings.resumeTime,
                    opened,
                    f,
                    p.second,
                    defaultDate = LocalDate.Formats.ISO.parseOrNull(p.first.substringBefore(' '))
                        ?: startDate,
                    optional = true
                ) { pauses[index] = p.copy(second = it) }
                TextButton({ pauses.removeAt(index) }) { Text(Strings.removePause) }
            }
            Action(Strings.wakeUpLabel) { pauses.add("$startDate ${opened.hm(z)}" to "") }
        }
        if (photoAllowed) {
            photo?.let { JournalPhoto(it) }
            FlowRow {
                Action(if (photo == null) Strings.addPhoto else Strings.replacePhoto) {
                    m.pickPhoto { value ->
                        if (value != null && value.isNotBlank()) photo = value
                        if (value == "") m.error = Strings.couldNotOpenPhoto
                    }
                }
                if (photo != null) TextButton({ photo = null }) { Text(Strings.removePhoto) }
            }
        } else if (photo != null) {
            Hint(Strings.savingThisEntryTypeWillRemove)
        }
        Field(if (photoAllowed) Strings.observations else Strings.note, note) { note = it }
        if (supportsFavorites) {
            val checked = favorite ?: selectedChildren.all { active in it.favorites }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(checked, role = Role.Checkbox) { favorite = it },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Checkbox(checked, onCheckedChange = null)
                Text(Strings.saveFavorite)
            }
        }
        if (old != null) {
            TextButton({ m.remove(old) }) { Text(Strings.deleteEntry, color = colors.error) }
        }
    }
}
