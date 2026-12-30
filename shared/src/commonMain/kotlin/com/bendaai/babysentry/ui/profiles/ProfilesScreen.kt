package com.bendaai.babysentry.ui.profiles

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*

@Composable
fun ProfilesScreen(m: Model, existing: Child?) {
    val family = m.family
    val first = family.children.isEmpty()
    val drafts = remember {
        (0..2).map { slot -> existing ?: Child(name = "", birth = "", slot = slot) }
            .toMutableStateList()
    }
    val awake = remember { drafts.map { it.awakeMinutes.toString() }.toMutableStateList() }
    val prepare = remember { drafts.map { it.prepare.toString() }.toMutableStateList() }
    var shareSchedule by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(1) }
    val start = existing?.slot ?: (0..2).first { slot -> family.children.none { it.slot == slot } }
    Column(Modifier.resizeSmoothly(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading(if (first) "☾ Добро пожаловать" else "Профиль ребёнка")
        if (first) {
            Hint("Добавьте детей, чтобы вести общий дневник. Записи останутся на этом устройстве.")
            Choices(listOf("Один малыш", "Двойня", "Тройня"), count - 1) { count = it + 1 }
        }
        repeat(count) { index ->
            val slot = start + index
            val c = drafts[slot]
            Text("${c.symbol} Ребёнок ${slot + 1}", color = c.tint())
            Field("Имя", c.name) { drafts[slot] = c.copy(name = it) }
            TemporalField(
                "Дата рождения • ГГГГ-ММ-ДД", c.birth, TemporalFormat.DATE, zone = family.zone,
                error = if (c.birth > family.today(m.now).toString()) "Дата в будущем" else null
            ) { drafts[slot] = c.copy(birth = it) }
            val other = if (index > 0) drafts[0] else family.children.firstOrNull { it.id != c.id }
            if (other != null) TextButton({ drafts[slot] = c.copy(birth = other.birth) }) {
                Text("Скопировать дату • ${other.name}")
            }
            if (!first) {
                Hint("Вскармливание")
                Choices(Diet.entries.map { it.label }, c.diet.ordinal) {
                    drafts[slot] = c.copy(diet = Diet.entries[it])
                }
                Reveal(c.diet !in listOf(Diet.UNSPECIFIED, Diet.TABLE)) {
                    Toggle("Введён прикорм", c.solid) { drafts[slot] = c.copy(solid = it) }
                }
                Toggle("Сравнивать сон с ориентирами", c.compare) {
                    drafts[slot] = c.copy(compare = it)
                }
                Toggle("Напоминать об укладывании", c.reminders) {
                    drafts[slot] = c.copy(reminders = it)
                }
                Hint("Режим для определения типа сна • ЧЧ:ММ")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TemporalField(
                        "Отбой",
                        c.bedtime,
                        TemporalFormat.TIME,
                        Modifier.widthIn(min = 138.dp).weight(1f),
                        zone = family.zone
                    ) { drafts[slot] = c.copy(bedtime = it) }
                    TemporalField(
                        "Подъём",
                        c.rise,
                        TemporalFormat.TIME,
                        Modifier.widthIn(min = 138.dp).weight(1f),
                        zone = family.zone,
                        error = if (c.rise.isNotBlank() && c.bedtime == c.rise) "Подъём совпадает с отбоем" else null
                    ) { drafts[slot] = c.copy(rise = it) }
                }
                Toggle("Учитывать историю бодрствования", c.adaptive) {
                    drafts[slot] = c.copy(adaptive = it)
                }
                Field(
                    if (c.adaptive) "Запасной интервал, мин" else "Бодрствование, мин",
                    awake[slot],
                    keyboard = KeyboardType.Number,
                    error = if ((awake[slot].toIntOrNull() ?: 0) <= 0) "Введите число больше 0" else null
                ) {
                    awake[slot] = it
                }
                Hint("Окно сна ±15 мин. Для адаптации нужны 3 интервала за 14 дней, для пробуждения — 3 сна того же типа.")
                Field(
                    "Подготовка, мин", prepare[slot], keyboard = KeyboardType.Number,
                    error = if ((prepare[slot].ifBlank { "0" }.toIntOrNull() ?: -1) < 0) "Введите число от 0" else null
                ) {
                    prepare[slot] = it
                }
                if (family.children.any { it.id != existing?.id }) {
                    Toggle("Применить режим сна ко всем детям", shareSchedule) {
                        shareSchedule = it
                    }
                    if (shareSchedule) Hint("Скопируем отбой, подъём, интервалы и адаптацию. Питание и напоминания останутся индивидуальными.")
                }
            }
            HorizontalDivider()
        }
        if (first) Hint("Питание, режим сна и напоминания можно настроить позже в профиле ребёнка.")
        Action(
            if (first) "Начать дневник" else "Сохранить профиль",
            Modifier.fillMaxWidth(),
            true
        ) {
            m.save { f ->
                val updated = drafts.subList(start, start + count).map { child ->
                    val c = child.copy(name = child.name.trim())
                    val label = c.name.ifBlank { "Ребёнок ${c.slot + 1}" }
                    c.copy(
                        awake = parseMinutes(awake[c.slot], "$label • Бодрствование"),
                        prepare = parseMinutes(
                            prepare[c.slot].ifBlank { "0" },
                            "$label • Подготовка",
                            allowZero = true
                        ),
                    )
                }
                val others = f.children.filterNot { it.id == existing?.id }
                val siblings = if (shareSchedule) {
                    val source = updated.single()
                    others.map {
                        it.copy(
                            bedtime = source.bedtime, rise = source.rise, awake = source.awake,
                            prepare = source.prepare, adaptive = source.adaptive
                        )
                    }
                } else others
                f.copy(children = (siblings + updated).sortedBy { it.slot })
            }
        }
    }
}
