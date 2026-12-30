package com.bendaai.babysentry.navigation

import androidx.compose.runtime.*
import com.bendaai.babysentry.QuickChild
import com.bendaai.babysentry.quickChildren
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import kotlinx.datetime.LocalDate

enum class Page(val title: String) {
    TODAY("Сегодня"), FEED("Питание"), DIARY("Дневник"), STATS("Статистика"), MORE("Ещё"), SETTINGS("Настройки"),
    PLAN("План дня"), SOLIDS("Прикорм"), DIAPERS("Подгузники"), GROWTH("Рост и развитие"),
    EXPORT("Отчёты"), REPORT("Записи за сутки")
}

sealed interface Sheet {
    data class Profile(val child: Child?) : Sheet
    data class Sleep(val ids: List<String>, val opened: Long = timestamp(), val startNow: Boolean = false) : Sheet
    data class SleepChange(val event: Event, val action: SleepAction, val opened: Long = timestamp()) : Sheet
    data class Editor(
        val event: Event?, val child: String?, val kind: Kind, val date: LocalDate,
        val food: Food? = null, val title: String = "", val unit: String = "мл", val note: String = "",
    ) : Sheet
}

enum class AlertAction { SLEEP, SNOOZE, FEED }

interface Alerts {
    fun listen(handler: ((List<String>, AlertAction) -> Unit)?) {}
    fun status(result: (String) -> Unit) = result("Доступны, пока открыто приложение")
    fun test() {}
    fun enable() {}
    fun requestPermission() {}
    fun pickPhoto(result: (String?) -> Unit) { result(null) }
    fun export(name: String, data: ByteArray, result: (String) -> Unit) { result("Экспорт недоступен") }
    val widgetsSupported get() = false
    fun publish(family: Family) {}
    fun replace(reminders: List<Reminder>) {}
}

class Model(private val db: Database, private val alerts: Alerts) {
    var family by mutableStateOf(db.load())
        private set
    // Edits outside the recent window can leave the family snapshot structurally equal.
    var historyRevision by mutableLongStateOf(0)
        private set
    var now by mutableLongStateOf(timestamp())
    val stack = mutableStateListOf(Page.TODAY)
    var sheet by mutableStateOf<Sheet?>(null)
    var error by mutableStateOf<String?>(null)
    var warning by mutableStateOf<String?>(null)
    var quickStart by mutableStateOf<Event?>(null)
    private var previousSnooze: Long? = null
    var alertStatus by mutableStateOf("Проверяем разрешение…")
    var journalChild by mutableStateOf<String?>(null)
    private var undoPhoto: Pair<String, String>? = null
    var undo by mutableStateOf<Event?>(null)
    var diaryDate by mutableStateOf(family.today(now))
    var feedChild by mutableStateOf<String?>(null)
    var feedDate by mutableStateOf(family.today(now))
    var feedDays by mutableIntStateOf(1)
    var filter by mutableStateOf<String?>(null)
    var reportDate by mutableStateOf(family.reportDate(now))
    var days by mutableIntStateOf(7)
    var selected by mutableStateOf(reportDate)

    fun journal(c: Child, vararg kinds: Kind) = db.journal(c.id, kinds.toList())
    fun diapers(c: Child, limit: Int) = db.journal(c.id, listOf(Kind.DIAPER), limit)
    fun products(c: Child) = db.solids(c.id).products()
    fun photo(e: Event) = if (e.hasPhoto) db.photo(e.id) else null
    fun pickPhoto(result: (String?) -> Unit) = alerts.pickPhoto(result)
    fun export(name: String, data: ByteArray, result: (String) -> Unit) = alerts.export(name, data, result)

    val widgetsSupported get() = alerts.widgetsSupported

    fun refreshExternal() {
        if (!family.widgets) return
        try {
            if (!db.changed()) return
            family = db.load()
            historyRevision++
            quickStart = null
            refreshAlerts()
        } catch (_: Exception) {
            warning = "Не удалось обновить дневник. Повторим автоматически."
        }
    }

    fun period(from: Long, until: Long) = family.copy(events = db.period(from, until))
    internal fun feedReport(child: Child): FeedReport {
        val from = family.edge(feedDate.shift(1 - feedDays), "00:00")
        val until = family.edge(feedDate.shift(1), "00:00")
        return period(from, until).feedReport(child, feedDate, feedDays, db.lastFeed(child.id, from))
    }

    fun suggestions(child: String, kind: Kind) = db.suggestions(child, kind)
    fun firstDate() = family.children.mapNotNull { db.firstStart(it.id) }.minOrNull()?.let { family.today(it) }

    fun checkAlerts() = alerts.status { alertStatus = it }
    fun enableAlerts() {
        warning = runCatching { alerts.enable() }.exceptionOrNull()?.let { "Откройте настройки уведомлений устройства" }
    }
    fun testAlerts() {
        warning = runCatching { alerts.test() }.exceptionOrNull()?.message
    }

    fun start(child: Child) {
        val time = timestamp()
        val kind = child.suggested(time.hm(family.zone))
        if (kind == null) {
            sheet = Sheet.Sleep(listOf(child.id), time, startNow = true)
        } else {
            val event = Event(child = child.id, kind = kind, start = time)
            previousSnooze = family.snoozed[child.id]
            if (write(event)) quickStart = event
        }
    }

    fun undoStart() {
        val event = quickStart ?: return
        save {
            val changed = it.change(listOf(event), now, delete = true)
            val snooze = previousSnooze
            if (snooze != null && snooze > now) changed.copy(snoozed = changed.snoozed + (event.child to snooze))
            else changed
        }
    }

    internal fun respond(ids: List<String>, action: AlertAction) {
        if (action == AlertAction.FEED) {
            ids.firstOrNull()?.let { openFeeding(it) }
            return
        }
        val awake = family.children.filter { it.id in ids && it.reminders && family.active(it) == null }.map { it.id }
        if (awake.isEmpty()) return
        if (action == AlertAction.SNOOZE) {
            save { it.copy(snoozed = it.snoozed + awake.associateWith { timestamp() + 600 }) }
        } else sheet = Sheet.Sleep(awake)
    }

    fun openFeeding(id: String) {
        if (family.children.none { it.id == id }) return
        feedChild = id
        feedDate = family.today(now)
        tab(Page.FEED)
    }

    fun tab(page: Page) {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        if (page != Page.TODAY) stack.add(page)
    }

    fun addEntry() {
        when (stack.last()) {
            Page.SOLIDS -> solidEntry()
            Page.GROWTH -> edit(child = journalChild ?: family.children.firstOrNull()?.id, kind = Kind.GROWTH)
            Page.DIAPERS -> edit(child = journalChild ?: family.children.firstOrNull()?.id, kind = Kind.DIAPER)
            else -> edit()
        }
    }

    fun solidEntry(previous: Event? = null) {
        sheet = Sheet.Editor(null, journalChild ?: family.children.firstOrNull()?.id, Kind.FEED,
            family.today(now), previous?.food ?: Food.PUREE, previous?.title.orEmpty().trim(), previous?.unit ?: "г")
    }

    fun edit(e: Event? = null, child: String? = null, kind: Kind = if (stack.last() == Page.FEED) Kind.FEED else Kind.DAY) {
        val date = when (stack.last()) {
            Page.FEED -> feedDate
            Page.DIARY -> diaryDate
            Page.REPORT -> minOf(selected, family.today(now))
            else -> family.today(now)
        }
        val selectedChild = when (stack.last()) {
            Page.DIARY -> filter
            Page.FEED -> feedChild ?: family.children.firstOrNull()?.id
            else -> null
        }
        sheet = Sheet.Editor(e, child ?: selectedChild, kind, date)
    }

    private var scheduled: List<Reminder>? = null
    private var published: List<QuickChild>? = null

    fun refreshAlerts(timer: Boolean = false) {
        val planned = family.schedule(now)
        val widgetFailure = runCatching {
            if (alerts.widgetsSupported) {
                val rows = family.quickChildren(now)
                if (!timer || rows != published) {
                    alerts.publish(family)
                    published = rows
                }
            }
        }.isFailure
        // Do not cancel a delivered notification simply because its trigger just passed.
        val reminderFailure = runCatching {
            if (!timer || scheduled?.filter { it.at > now } != planned) {
                alerts.replace(planned)
                scheduled = planned
            }
        }.isFailure
        warning = when {
            reminderFailure -> "Не удалось обновить уведомления. Проверьте разрешения."
            widgetFailure -> "Не удалось обновить виджеты."
            else -> null
        }
    }

    // A display preference must not consume undo or reschedule notifications.
    fun toggleSleepSummary(childId: String) {
        trySave {
            val next = family.copy(children = family.children.map {
                if (it.id == childId) it.copy(compact = !it.compact) else it
            })
            db.save(family, next, timestamp())
            family = next
        }
    }

    private fun trySave(block: () -> Unit): Boolean {
        return try {
            block()
            true
        } catch (e: Exception) {
            error = if (e is IllegalArgumentException || e is IllegalStateException)
                e.message ?: "Проверьте поля" else "Ошибка сохранения. Проверьте значения и повторите."
            false
        }
    }

    fun save(image: Pair<String, String>? = null, transform: (Family) -> Family): Boolean = trySave {
        now = timestamp()
        val original = when (val form = sheet) {
            is Sheet.Editor -> form.event
            is Sheet.SleepChange -> form.event
            else -> null
        }
        if (original != null) {
            check(db.event(original.id) == original) {
                "Запись изменилась, пока форма была открыта. Закройте форму и откройте запись заново."
            }
        }
        val old = if (original != null && family.events.none { it.id == original.id }) {
            family.copy(events = family.events + original)
        } else family
        val next = transform(old)
        db.save(old, next, now, image)
        family = db.load(now)
        historyRevision++
        if (old.zoneId != next.zoneId || old.boundary != next.boundary) {
            reportDate = family.reportDate(now)
            selected = reportDate
            diaryDate = family.today(now)
            feedDate = family.today(now)
        }
        if (next.children.none { it.id == feedChild }) feedChild = null
        if (next.children.none { it.id == journalChild }) journalChild = null
        if (next.children.none { it.id == filter }) filter = null
        if (next.children.isEmpty()) tab(Page.TODAY)
        sheet = null
        undo = null
        undoPhoto = null
        quickStart = null
        refreshAlerts()
        if ((next.widgets && !old.widgets) || next.children.any { c ->
                val prior = old.children.find { it.id == c.id }
                (c.reminders && prior?.reminders != true) || (c.feedInterval != null && prior?.feedInterval == null)
            }) {
            try {
                alerts.requestPermission()
            } catch (_: Exception) {
                warning = "Проверьте разрешение на уведомления"
            }
        }
    }

    fun write(vararg rows: Event) = save { it.change(rows.toList(), now) }

    fun undoRemove() {
        val event = undo ?: return
        save(undoPhoto) { it.change(listOf(event), now) }
    }

    fun remove(e: Event) {
        val image = photo(e)?.let { e.id to it }
        if (save { it.change(listOf(e), now, delete = true) }) {
            undo = e
            undoPhoto = image
        }
    }
}
