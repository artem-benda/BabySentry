package com.bendaai.babysentry.ui.profiles

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*

@Composable
fun ProfilesScreen(m: Model, existing: Child?) {
    val family = m.family
    val first = family.children.isEmpty()
    val drafts = remember {
        (0..2).map { slot -> existing ?: Child(name = "", birth = "", slot = slot) }.toMutableStateList()
    }
    val awake = remember { drafts.map { it.awakeMinutes.toString() }.toMutableStateList() }
    val prepare = remember { drafts.map { it.prepare.toString() }.toMutableStateList() }
    var count by remember { mutableIntStateOf(1) }
    val start = existing?.slot ?: (0..2).first { slot -> family.children.none { it.slot == slot } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading(if (first) "☾ Добро пожаловать" else "Профиль ребёнка")
        if (first) {
            Hint("Добавьте детей, чтобы вести общий дневник. Записи останутся на этом устройстве.")
            Choices(listOf("Один малыш","Двойня","Тройня"), count - 1) { count = it + 1 }
        }
        repeat(count) { index ->
            val slot = start + index
            val c = drafts[slot]
            Text("${c.symbol} Ребёнок ${slot+1}", color = c.tint())
            Field("Имя", c.name) { drafts[slot] = c.copy(name = it) }
            TemporalField("Дата рождения • ГГГГ-ММ-ДД", c.birth, TemporalFormat.DATE) { drafts[slot] = c.copy(birth = it) }
            val other = if (index > 0) drafts[0] else family.children.firstOrNull { it.id != c.id }
            if (other != null) TextButton({ drafts[slot] = c.copy(birth = other.birth) }) {
                Text("Скопировать дату • ${other.name}")
            }
            Hint("Вскармливание")
            Choices(Diet.entries.map { it.label }, c.diet.ordinal) { drafts[slot] = c.copy(diet = Diet.entries[it]) }
            if (c.diet !in listOf(Diet.UNSPECIFIED, Diet.TABLE)) {
                Toggle("Введён прикорм", c.solid) { drafts[slot] = c.copy(solid = it) }
            }
            Toggle("Сравнивать сон с ориентирами", c.compare) { drafts[slot] = c.copy(compare = it) }
            Toggle("Напоминать об укладывании", c.reminders) { drafts[slot] = c.copy(reminders = it) }
            Hint("Режим для определения типа сна • ЧЧ:ММ")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TemporalField("Отбой", c.bedtime, TemporalFormat.TIME, Modifier.weight(1f)) { drafts[slot] = c.copy(bedtime = it) }
                TemporalField("Подъём", c.rise, TemporalFormat.TIME, Modifier.weight(1f)) { drafts[slot] = c.copy(rise = it) }
            }
            Field("Рекомендуемое бодрствование, мин", awake[slot]) { awake[slot] = it }
            Hint("Укладывание ±15 минут от ориентира. Пробуждение — по истории минимум трёх снов того же типа.")
            if (c.reminders) {
                Field("Подготовка, мин", prepare[slot]) { prepare[slot] = it }
            }
            HorizontalDivider()
        }
        Action(if (first) "Начать дневник" else "Сохранить профиль", Modifier.fillMaxWidth(), true) {
            m.save { f ->
                val updated = drafts.subList(start, start + count).map { child ->
                    val c = child.copy(name = child.name.trim())
                    val label = c.name.ifBlank { "Ребёнок ${c.slot + 1}" }
                    c.copy(
                        awake = parseMinutes(awake[c.slot], "$label • Бодрствование"),
                        prepare = if (!c.reminders) c.prepare else parseMinutes(prepare[c.slot].ifBlank { "0" }, "$label • Подготовка", allowZero = true),
                    )
                }
                f.copy(children = (f.children.filterNot { it.id == existing?.id } + updated).sortedBy { it.slot })
            }
        }
    }
}
