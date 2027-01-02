package com.bendaai.babysentry.navigation

import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.BackupFiles
import com.bendaai.babysentry.Languages
import com.bendaai.babysentry.AppLanguage
import androidx.compose.runtime.*
import com.bendaai.babysentry.QuickChild
import com.bendaai.babysentry.quickChildren
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import kotlinx.datetime.LocalDate
import kotlin.time.TimeSource

enum class Page(private val text: () -> String) {
    TODAY({ Strings.today }), FEED({ Strings.feeds }), DIARY({ Strings.diary }), STATS({ Strings.statsLabel }), MORE({ Strings.more }), SETTINGS({ Strings.settings }),
    PLAN({ Strings.dayPlan }), SOLIDS({ Strings.solids }), DIAPERS({ Strings.diapers }), GROWTH({ Strings.growthAndDevelopment }),
    EXPORT({ Strings.reports }), REPORT({ Strings.dailyEntries });

    val title: String get() = text()
}

sealed interface Sheet {
    data class Quick(val child: String, val shortcut: Shortcut?) : Sheet
    data class Profile(val child: Child?) : Sheet
    data class Sleep(val ids: List<String>, val opened: Long = timestamp(), val startNow: Boolean = false) : Sheet
    data class SleepChange(val event: Event, val action: SleepAction, val opened: Long = timestamp()) : Sheet
    data class PickKind(val sleepChild: String? = null) : Sheet
    data class Editor(
        val event: Event?, val child: String?, val kind: Kind, val date: LocalDate,
        val food: Food? = null, val title: String = "", val unit: String = VolumeUnit.ML, val note: String = "",
    ) : Sheet
}

enum class AlertAction { SLEEP, SNOOZE, FEED }

interface Alerts {
    val backups: BackupFiles? get() = null
    val systemTag: String get() = "en-US"
    val languageTag: String? get() = null
    fun saveLanguage(tag: String?) {}
    fun listen(handler: ((List<String>, AlertAction) -> Unit)?) {}
    fun status(result: (String) -> Unit) = result(Strings.desktopNotifications)
    fun test() {}
    fun enable() {}
    fun requestPermission() {}
    fun pickPhoto(result: (String?) -> Unit) { result(null) }
    fun export(name: String, data: ByteArray, result: (String) -> Unit) { result(Strings.exportUnavailable) }
    val widgetsSupported get() = false
    fun publish(family: Family) {}
    fun replace(reminders: List<Reminder>) {}
}

class Model(
    private val db: Database,
    private val alerts: Alerts,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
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
    internal var undoNotices by mutableStateOf<List<UndoNotice>>(emptyList())
        private set
    internal val lastChange get() = undoNotices.lastOrNull { !it.expired }?.change
    private var lastTap: Pair<String, TimeSource.Monotonic.ValueTimeMark>? = null
    var alertStatus by mutableStateOf(Strings.checkingPermission)
    var journalChild by mutableStateOf<String?>(null)
    var diaryKind by mutableStateOf<Kind?>(null)
    var diaryFood by mutableStateOf<Food?>(null)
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
    val backups get() = alerts.backups

    fun refreshExternal() {
        if (!family.widgets) return
        try {
            if (!db.changed()) return
            family = db.load()
            historyRevision++
            undoNotices = emptyList()
            refreshAlerts()
        } catch (_: Exception) {
            warning = Strings.couldNotRefreshDiaryRetryingAutomatically
        }
    }

    fun period(from: Long, until: Long) = family.copy(events = db.period(from, until))
    internal fun feedReport(child: Child): FeedReport {
        val from = family.edge(feedDate.shift(1 - feedDays), "00:00")
        val until = family.edge(feedDate.shift(1), "00:00")
        return period(from, until).feedReport(child, feedDate, feedDays, db.lastFeed(child.id, from))
    }

    fun suggestions(children: List<String>, kind: Kind) = db.suggestions(children, kind)
    fun firstDate() = family.children.mapNotNull { db.firstStart(it.id) }.minOrNull()?.let { family.today(it) }

    fun selectLanguage(language: AppLanguage?) {
        alerts.saveLanguage(language?.tag)
        Languages.configure(alerts.systemTag, language?.tag)
        refreshAlerts()
        checkAlerts()
    }

    fun checkAlerts() = alerts.status { alertStatus = it }
    fun enableAlerts() {
        warning = runCatching { alerts.enable() }.exceptionOrNull()?.let { Strings.openDeviceNotificationSettings }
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
            quickSave("sleep/${child.id}") {
                it.change(listOf(Event(child = child.id, kind = kind, start = time)), now)
            }
        }
    }

    fun wake(event: Event) = quickSave("sleep/${event.child}") {
        check(it.events.contains(event) && event.end == null && !event.paused) { Strings.sleepAlreadyChanged }
        it.change(listOf(SleepAction.WAKE.applyTo(event, now)), now)
    }

    internal fun quickSave(key: String, transform: (Family) -> Family): Boolean {
        val previous = lastTap
        if (previous != null && previous.first == key && previous.second.elapsedNow().inWholeMilliseconds < 600) {
            return false
        }
        val saved = save(transform = transform)
        if (saved) lastTap = key to TimeSource.Monotonic.markNow()
        return saved
    }

    fun recordDiaper(child: String, type: Diaper, note: String = "") = quickSave("diaper/$child") {
        val event =
            Event(child = child, kind = Kind.DIAPER, start = now, diaper = type, note = note.trim())
        it.change(listOf(event), now)
    }

    fun shortcut(child: String, action: Shortcut?) {
        when (action) {
            Shortcut.ACTIVITY -> edit(child = child, kind = Kind.ACTIVITY)
            Shortcut.GROWTH -> edit(child = child, kind = Kind.GROWTH)
            Shortcut.MILESTONE -> edit(child = child, kind = Kind.MILESTONE)
            else -> sheet = Sheet.Quick(child, action)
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

    val addLabel: String?
        get() = when (stack.last()) {
            Page.FEED -> Strings.addFeeding
            Page.GROWTH -> Strings.addMeasurement
            Page.DIAPERS -> Strings.logDiaperChange
            Page.SOLIDS -> Strings.newFood
            Page.DIARY -> when (diaryKind) {
                Kind.FEED -> Strings.addFeeding
                Kind.DIAPER -> Strings.logDiaperChange
                Kind.GROWTH -> Strings.addMeasurement
                Kind.MILESTONE -> Strings.addMilestone
                Kind.ACTIVITY -> Strings.addActivity
                Kind.DAY, Kind.NIGHT -> Strings.addSleep
                null -> Strings.addEntry
            }

            Page.TODAY, Page.REPORT -> Strings.addEntry
            else -> null
        }

    fun addEntry() {
        when (stack.last()) {
            Page.SOLIDS -> solidEntry()
            Page.GROWTH -> edit(
                child = journalChild ?: family.children.firstOrNull()?.id,
                kind = Kind.GROWTH
            )

            Page.DIAPERS -> edit(
                child = journalChild ?: family.children.firstOrNull()?.id,
                kind = Kind.DIAPER
            )

            Page.FEED -> edit(kind = Kind.FEED)
            Page.DIARY -> {
                val kind = diaryKind
                if (kind == null) sheet = Sheet.PickKind()
                else edit(kind = kind, food = diaryFood)
            }
            else -> sheet = Sheet.PickKind()
        }
    }

    fun solidEntry(previous: Event? = null) {
        sheet = Sheet.Editor(null, journalChild ?: family.children.firstOrNull()?.id, Kind.FEED,
            family.today(now), previous?.food ?: Food.PUREE, previous?.title.orEmpty().trim(), previous?.unit ?: VolumeUnit.GRAM)
    }

    fun edit(
        e: Event? = null,
        child: String? = null,
        kind: Kind = if (stack.last() == Page.FEED) Kind.FEED else Kind.DAY,
        food: Food? = null,
    ) {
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
        sheet = Sheet.Editor(e, e?.child ?: child ?: selectedChild, e?.kind ?: kind, date, food)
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
            reminderFailure -> Strings.couldNotUpdateNotificationsCheckPermissions
            widgetFailure -> Strings.couldNotUpdateWidgets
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
                e.message ?: Strings.checkTheFields else Strings.saveFailedCheckTheValuesAnd
            false
        }
    }

    fun save(image: Pair<String, String>? = null, transform: (Family) -> Family): Boolean =
        saveWithPhotos(image?.let { mapOf(it) }.orEmpty(), transform)

    internal fun saveWithPhotos(photos: Map<String, String>, transform: (Family) -> Family): Boolean = trySave {
        now = timestamp()
        val original = when (val form = sheet) {
            is Sheet.Editor -> form.event
            is Sheet.SleepChange -> form.event
            else -> null
        }
        if (original != null) {
            check(db.event(original.id) == original) {
                Strings.entryChangedWhileEditingCloseAnd
            }
        }
        val old = if (original != null && family.events.none { it.id == original.id }) {
            family.copy(events = family.events + original)
        } else family
        val next = transform(old)
        val changes = entryChanges(old, next, photos.keys, db)
        db.saveWithPhotos(old, next, now, photos)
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
        if (next.children.isEmpty()) {
            diaryKind = null
            diaryFood = null
            tab(Page.TODAY)
        }
        sheet = null
        updateNotices(old, next, changes)
        refreshAlerts()
        if ((next.widgets && !old.widgets) || next.children.any { c ->
                val prior = old.children.find { it.id == c.id }
                (c.reminders && prior?.reminders != true) || (c.feedInterval != null && prior?.feedInterval == null)
            }) {
            try {
                alerts.requestPermission()
            } catch (_: Exception) {
                warning = Strings.checkNotificationPermission
            }
        }
    }

    fun write(vararg rows: Event) = save { it.change(rows.toList(), now) }

    private fun updateNotices(old: Family, next: Family, changes: List<EntryChange>) {
        val affected = changes.flatMapTo(mutableSetOf()) { it.childIds }
        if (old.confirmed != next.confirmed) {
            val changedDays = (old.confirmed - next.confirmed) + (next.confirmed - old.confirmed)
            changedDays.mapTo(affected) { it.substringBefore('/') }
        }
        // A subsequent timer, reminder or confirmation must not be overwritten by undo.
        val retained = undoNotices.filter { notice ->
            !notice.expired && old.zoneId == next.zoneId && old.boundary == next.boundary &&
                notice.change.childIds.all { id ->
                    val prior = old.children.find { it.id == id }
                    val child = next.children.find { it.id == id }
                    id !in affected && prior != null && child != null &&
                        prior.nursing == child.nursing && prior.favorites == child.favorites &&
                        old.snoozed[id] == next.snoozed[id]
                }
        }
        val started = timeSource.markNow()
        undoNotices = retained + changes.map { UndoNotice(it, started) }
    }

    internal fun dismissChange(notice: UndoNotice) {
        undoNotices = undoNotices - notice
    }

    fun undoLast() {
        undoNotices.lastOrNull { !it.expired }?.let(::undo)
    }

    internal fun undo(notice: UndoNotice) {
        if (notice !in undoNotices || notice.expired) return
        val change = notice.change
        trySave {
            now = timestamp()
            // Historical edits may fall outside the live snapshot on either side of the edit.
            val remaining = family.events.filterNot { it.id in change.ids }
            val current = family.copy(events = remaining + change.after)
            db.save(current, change.restore(current), now, change.photo)
            family = db.load(now)
            historyRevision++
            dismissChange(notice)
            if (lastTap?.first?.substringAfter('/') in change.childIds) lastTap = null
            refreshAlerts()
        }
    }

    fun remove(e: Event) = save { it.change(listOf(e), now, delete = true) }
}
