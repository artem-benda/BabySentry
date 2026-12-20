package com.bendaai.babysentry.ui.settings

import androidx.compose.material3.*
import androidx.compose.runtime.*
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
        Field("Часовой пояс семьи", zone) { zone = it }
        if (zone != f.zoneId) {
            Hint("Границы отчётов изменятся. Подтверждения будут сброшены.")
            Action("Применить пояс") {
                m.save { it.copy(zoneId = parseZone(zone), confirmed = emptySet()) }
            }
        }
    }
    f.children.forEach { child ->
        Panel {
            Text("${child.symbol} ${child.name}", color = child.tint())
            Hint("${child.birth} · ${child.diet.label}" + if (child.solid) " · Прикорм" else "")
            Hint(if (child.reminders) "Напоминания включены" else "Без напоминаний")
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
