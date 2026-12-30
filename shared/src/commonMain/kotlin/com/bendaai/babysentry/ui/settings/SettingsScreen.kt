package com.bendaai.babysentry.ui.settings

import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*

@Composable
fun SettingsScreen(m: Model) {
    val f = m.family
    var zone by remember(f.zoneId) { mutableStateOf(f.zoneId) }
    var deleting by remember { mutableStateOf("") }
    Heading("Настройки")
    Panel {
        Toggle("Светлая тема", f.light) { light -> m.save { it.copy(light = light) } }
        Toggle("Анимации интерфейса", f.animations) { enabled -> m.save { it.copy(animations = enabled) } }
        if (f.animations && !LocalMotion.current) Hint("Анимации отключены в системе")
        Field("Часовой пояс семьи", zone) { zone = it }
        Reveal(zone != f.zoneId) {
            Hint("Границы отчётов изменятся. Подтверждения будут сброшены.")
            Action("Применить пояс") {
                m.save { it.copy(zoneId = parseZone(zone), confirmed = emptySet()) }
            }
        }
    }
    Panel {
        Heading("Действия в карточке")
        Hint("Выберите три кнопки. Чтобы заменить кнопку, снимите одну отметку.")
        var shortcuts by remember(f.shortcuts) { mutableStateOf(f.shortcuts) }
        Shortcut.entries.forEach { action ->
            val selected = action in shortcuts
            val enabled = selected || shortcuts.size < 3
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(selected, enabled, role = Role.Checkbox) { checked ->
                        shortcuts = if (checked) shortcuts + action else shortcuts - action
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SymbolIcon(action.symbol, Modifier.size(24.dp))
                Text(action.label, Modifier.weight(1f))
                Checkbox(selected, onCheckedChange = null, enabled = enabled)
            }
        }
        Action(
            "Сохранить кнопки · ${shortcuts.size}/3", primary = true,
            enabled = shortcuts.size == 3 && shortcuts != f.shortcuts
        ) {
            m.save { it.copy(shortcuts = shortcuts) }
        }
    }
    Panel {
        Heading("Быстрый выбор времени")
        Hint("Интервалы в минутах. На кнопках записи будет время по часам.")
        val options = listOf(5, 10, 15, 20, 30)
        options.forEach { minutes ->
            val example = f.copy(intervals = listOf(minutes)).quickTimes(m.now).last().hm(f.zone)
            Toggle("$example · $minutes мин", minutes in f.intervals) { enabled ->
                m.save {
                    val chosen = if (enabled) it.intervals + minutes else it.intervals - minutes
                    it.copy(intervals = chosen.sorted(), roundTimes = it.roundTimes && chosen.all { n -> n % 10 == 0 })
                }
            }
        }
        if (f.intervals.all { it % 10 == 0 }) {
            Toggle("Круглое время с шагом 10 минут", f.roundTimes) { round -> m.save { it.copy(roundTimes = round) } }
        } else Hint("Для шага 5 или 15 минут используется точное время.")
        Hint("Сейчас варианты · " + f.quickTimes(m.now).joinToString("   ") { it.hm(f.zone) })
    }
    Panel {
        Heading("Граница отчётных суток")
        var boundary by remember(f.boundary) { mutableStateOf(f.boundary) }
        TemporalField("Конец суток", boundary, TemporalFormat.TIME, zone = f.zone) { boundary = it }
        Hint("Сейчас · ${f.periodLabel(f.reportDate(m.now))}")
        if (boundary != f.boundary && runCatching { parseTime(boundary, "") }.isSuccess) {
            val proposed = f.copy(boundary = boundary, confirmed = emptySet())
            val first = remember(m.historyRevision) { m.firstDate() }
            val end = proposed.reportDate(m.now)
            Hint("Новые сутки · ${proposed.periodLabel(end)}")
            if (first != null) Hint("Будут пересчитаны все периоды с $first по $end. Время событий сохранится.")
            if (f.confirmed.isNotEmpty()) Hint("Подтверждений будет снято · ${f.confirmed.size}")
            Action("Применить границу") { m.save { proposed } }
        }
    }
    Panel {
        Heading("Уведомления")
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { m.checkAlerts() }
        ChangingText(m.alertStatus) { Text(it) }
        Action("Разрешения уведомлений") { m.enableAlerts() }
        Action("Тестовое уведомление") { m.testAlerts() }
    }
    if (m.widgetsSupported) Panel {
        Heading("Виджеты и экран блокировки")
        Toggle("Показывать режим и быстрые действия", f.widgets) { active ->
            m.save { it.copy(widgets = active) }
        }
        Hint("На телефоне будут видны имена, таймеры и прогноз сна. Кнопки позволяют изменить дневник без открытия приложения.")
        if (f.widgets) Hint("Добавьте виджет BabySentry на домашний экран. Для экрана блокировки разрешите уведомления Android или Live Activities на iPhone.")
    }
    f.children.forEach { child ->
        Panel {
            Text("${child.symbol} ${child.name}", color = child.tint())
            Hint("${child.birth} · ${child.diet.label}" + if (child.solid) " · Прикорм" else "")
            Hint(if (child.reminders) "Напоминания о сне включены" else "Напоминания о сне выключены")
            child.feedInterval?.let { Hint("Напоминание о кормлении · через ${duration(it * 60L)}") }
            Action("Профиль, питание и режим") { m.sheet = Sheet.Profile(child) }
            TextButton({ deleting = child.id }) { Text("Удалить профиль", color = colors.error) }
        }
    }
    if (f.children.size < 3) Action("＋ Добавить ребёнка", primary = true) { m.sheet = Sheet.Profile(null) }
    TextButton({ deleting = "*" }) { Text("Удалить все данные", color = colors.error) }
    if (deleting.isNotEmpty()) {
        val c = f.children.find { it.id == deleting }
        AlertDialog({ deleting = "" }, title = { Text(c?.name ?: "Вся семья") },
            text = { Text("Удалить профиль и все связанные записи без возможности восстановления?") },
            confirmButton = { TextButton({
                m.save { old ->
                    if (c == null || old.children.size == 1) Family()
                    else old.copy(children = old.children - c,
                        events = old.events.filterNot { it.child == c.id },
                        snoozed = old.snoozed - c.id,
                        confirmed = old.confirmed.filterNot { it.startsWith(c.id) }.toSet())
                }
                deleting = ""
            }) { Text("Удалить") } },
            dismissButton = { TextButton({ deleting = "" }) { Text("Отмена") } })
    }
}
