package com.bendaai.babysentry.navigation

import androidx.compose.runtime.*
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import kotlinx.datetime.LocalDate

enum class Page(val title: String) {
    TODAY("Сегодня"), DIARY("Дневник"), STATS("Статистика"), SETTINGS("Настройки"), REPORT("Записи за сутки")
}

sealed interface Sheet {
    data class Profile(val child: Child?) : Sheet
    data class Sleep(val ids: List<String>, val opened: Long = timestamp()) : Sheet
    data class SleepChange(val event: Event, val action: SleepAction, val opened: Long = timestamp()) : Sheet
    data class Editor(val event: Event?, val child: String?, val kind: Kind, val date: LocalDate) : Sheet
}

interface Alerts {
    fun listen(handler: ((List<String>, Boolean) -> Unit)?) {}
    fun enable() {}
    fun replace(reminders: List<Reminder>) {}
}

class Model(private val db: Database, private val alerts: Alerts) {
    var family by mutableStateOf(db.load())
        private set
    var now by mutableLongStateOf(timestamp())
    val stack = mutableStateListOf(Page.TODAY)
    var sheet by mutableStateOf<Sheet?>(null)
    var error by mutableStateOf<String?>(null)
    var warning by mutableStateOf<String?>(null)
    var undo by mutableStateOf<Event?>(null)
    var diaryDate by mutableStateOf(family.today(now))
    var filter by mutableStateOf<String?>(null)
    var reportDate by mutableStateOf(family.reportDate(now))
    var days by mutableIntStateOf(7)
    var selected by mutableStateOf(reportDate)

    fun tab(page: Page) {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        if (page != Page.TODAY) stack.add(page)
    }

    fun edit(e: Event? = null, child: String? = null, kind: Kind = Kind.DAY) {
        val date = when (stack.last()) {
            Page.DIARY -> diaryDate
            Page.REPORT -> minOf(selected, family.today(now))
            else -> family.today(now)
        }
        sheet = Sheet.Editor(e, child ?: if (stack.last() == Page.DIARY) filter else null, kind, date)
    }

    fun refreshAlerts() {
        warning = runCatching { alerts.replace(family.schedule(now)) }
            .exceptionOrNull()?.let { "Не удалось обновить уведомления. Проверьте разрешения." }
    }

    fun save(transform: (Family) -> Family): Boolean {
        now = timestamp()
        return try {
            val old = family
            val next = transform(old)
            db.save(old, next, now)
            family = next
            if (next.children.none { it.id == filter }) filter = null
            if (next.children.isEmpty()) tab(Page.TODAY)
            sheet = null
            undo = null
            refreshAlerts()
            if (next.children.any { c -> c.reminders && old.children.none { it.id == c.id && it.reminders } }) {
                try {
                    alerts.enable()
                } catch (_: Exception) {
                    warning = "Проверьте разрешение на уведомления"
                }
            }
            true
        } catch (e: Exception) {
            error = if (e is IllegalArgumentException || e is IllegalStateException)
                e.message ?: "Проверьте поля" else "Ошибка сохранения. Проверьте значения и повторите."
            false
        }
    }

    fun write(vararg rows: Event) = save { it.change(rows.toList(), now) }

    fun remove(e: Event) {
        if (save { it.change(listOf(e), now, delete = true) }) undo = e
    }
}
