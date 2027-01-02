package com.bendaai.babysentry.domain.sleep

import com.bendaai.babysentry.Strings
import kotlinx.datetime.*
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(kotlin.uuid.ExperimentalUuidApi::class)
fun uid() = Uuid.random().toString()
fun timestamp() = Clock.System.now().epochSeconds
fun Long.local(zone: TimeZone) = Instant.fromEpochSeconds(this).toLocalDateTime(zone)
fun Long.hm(zone: TimeZone) = local(zone).time.toString().take(5)
fun LocalDate.at(time: String, zone: TimeZone, field: String = Strings.time): Long {
    val value = LocalDateTime(this, parseTime(time, field))
    return value.toInstant(zone).epochSeconds.also {
        require(it.local(zone) == value) {
            Strings.nonexistentLocalTime(
                field
            )
        }
    }
}

fun LocalDate.shift(days: Int) = plus(days, DateTimeUnit.DAY)
fun duration(seconds: Long): String {
    val m = seconds.coerceAtLeast(0) / 60
    return if (m < 60) Strings.durationMinutes(m) else Strings.durationHoursMinutes(m / 60, m % 60)
}

enum class Food(private val text: () -> String) {
    BREAST({ Strings.breast }), MILK({ Strings.expressedMilk }), FORMULA({ Strings.formula }),
    PUREE({ Strings.solids }), DRINK({ Strings.drink }), MEAL({ Strings.food });

    val label: String get() = text()
}

enum class Diet(private val text: () -> String) {
    UNSPECIFIED({ Strings.notSpecified }), BREAST({ Strings.breastfeeding }), FORMULA({ Strings.formulaFeeding }),
    MIXED({ Strings.mixed }), TABLE({ Strings.familyMeals });

    val label: String get() = text()
}

@Serializable
data class Child(
    val id: String = uid(), val name: String, val birth: String, val slot: Int,
    val diet: Diet = Diet.UNSPECIFIED, val solid: Boolean = false,
    val compare: Boolean = true, val reminders: Boolean = false,
    val bedtime: String = "", val rise: String = "",
    val awake: Int = 0, val prepare: Int = 0,
    val adaptive: Boolean = true, val compact: Boolean = true,
    val favorites: List<Favorite> = emptyList(),
    val nursing: NursingTimer? = null,
    val feedInterval: Int? = null,
) {
    fun foods(): List<Food> {
        val base = when (diet) {
            Diet.UNSPECIFIED -> return Food.entries
            Diet.TABLE -> return listOf(Food.MEAL, Food.DRINK)
            Diet.BREAST -> listOf(Food.BREAST, Food.MILK)
            Diet.FORMULA -> listOf(Food.FORMULA)
            Diet.MIXED -> listOf(Food.BREAST, Food.MILK, Food.FORMULA)
        }
        return if (solid) base + listOf(Food.PUREE, Food.DRINK) else base
    }

    fun suggested(time: String): Kind? {
        if (bedtime.isBlank() || rise.isBlank()) return null
        val night = if (bedtime > rise) time >= bedtime || time < rise
        else time >= bedtime && time < rise
        return if (night) Kind.NIGHT else Kind.DAY
    }
}

enum class Kind(private val text: () -> String) {
    DAY({ Strings.nap }), NIGHT({ Strings.nightSleep }), FEED({ Strings.feeds }), ACTIVITY({ Strings.activity }),
    DIAPER({ Strings.diaper }), GROWTH({ Strings.measurements }), MILESTONE({ Strings.milestone });

    val label: String get() = text()
}

@Serializable
data class Favorite(
    val kind: Kind, val title: String, val food: Food?, val amount: Double?, val unit: String,
    val side: String, val minutes: Int?,
)

fun Event.favorite() = Favorite(
    kind, title, food, amount, unit, side,
    if (food == Food.BREAST && end != null) (length(end) / 60).toInt().coerceAtLeast(1) else null
)

@Serializable
data class Pause(val start: Long, val end: Long? = null)

@Serializable
data class Event(
    val id: String = uid(), val child: String, val kind: Kind, val start: Long,
    val end: Long? = null, val pauses: List<Pause> = emptyList(),
    val note: String = "", val title: String = "", val food: Food? = null,
    val amount: Double? = null, val unit: String = VolumeUnit.ML, val side: String = "",
    val nursing: NursingTime? = null,
    val diaper: Diaper? = null,
    val measurements: Measurements? = null,
    val hasPhoto: Boolean = false,
) {
    val sleep get() = kind == Kind.DAY || kind == Kind.NIGHT
    val label
        get() = when (kind) {
            Kind.DIAPER -> Strings.diaper0(diaper?.label)
            Kind.GROWTH -> measurements?.label ?: kind.label
            Kind.MILESTONE -> Strings.milestone0(title)
            else -> food?.label ?: title.ifBlank { kind.label }
        }
    val paused get() = pauses.any { it.end == null }
    fun segments(now: Long): List<Pair<Long, Long>> = buildList {
        var cursor = start
        for (p in pauses.sortedBy { it.start }) {
            add(cursor to p.start)
            cursor = p.end ?: now
        }
        add(cursor to (end ?: now))
    }

    fun length(now: Long) = nursing?.total ?: segments(now).sumOf { it.second - it.first }
}

@Serializable
enum class Shortcut(private val text: () -> String) {
    FEED({ Strings.feeds }), DIAPER({ Strings.diaper }), TIMER({ Strings.feedingTimer }),
    ACTIVITY({ Strings.activityLabel }), GROWTH({ Strings.measurements }), MILESTONE({ Strings.milestone });

    val label: String get() = text()
}

internal const val QUICK_TIME_STEP = 5
internal val quickTimeIntervals = (QUICK_TIME_STEP..30 step QUICK_TIME_STEP).toList()
internal val quickTimeRange = 1..1440

@Serializable
data class Family(
    val zoneId: String = TimeZone.currentSystemDefault().id,
    val light: Boolean = false, val id: String = uid(),
    val children: List<Child> = emptyList(), val events: List<Event> = emptyList(),
    val snoozed: Map<String, Long> = emptyMap(),
    val confirmed: Set<String> = emptySet(),
    val boundary: String = "18:00",
    val intervals: List<Int> = quickTimeIntervals,
    val roundTimes: Boolean = true,
    val animations: Boolean = true,
    val widgets: Boolean = false,
    val shortcuts: List<Shortcut> = listOf(Shortcut.FEED, Shortcut.DIAPER, Shortcut.TIMER),
    // Older journals stored only the enabled subset of the six default intervals.
    val disabledIntervals: List<Int> = quickTimeIntervals - intervals.toSet(),
    val sleepGuide: SleepGuide = SleepGuide.WHO,
    val paletteId: String = "babysentry",
) {
    internal val allIntervals get() = (intervals + disabledIntervals).sorted()

    internal fun changeInterval(
        previous: Int?,
        minutes: Int?,
        enabled: Boolean = previous == null || previous in intervals,
    ): Family {
        fun update(values: List<Int>, include: Boolean): List<Int> {
            val remaining = values.filterNot { it == previous }
            return if (include && minutes != null) (remaining + minutes).sorted() else remaining
        }
        return copy(intervals = update(intervals, enabled), disabledIntervals = update(disabledIntervals, !enabled))
    }

    val zone get() = TimeZone.of(zoneId)
    fun active(c: Child) = events.find { it.child == c.id && it.sleep && it.end == null }
    fun last(c: Child) =
        events.asSequence().filter { it.child == c.id && it.sleep }.mapNotNull { it.end }
            .maxOrNull()

    fun today(now: Long) = now.local(zone).date

    // Resolve gaps and repeated hours consistently at both ends of a reporting day.
    fun edge(date: LocalDate, time: String = boundary) =
        LocalDateTime(date, LocalTime.parse(time)).toInstant(zone).epochSeconds

    fun reportDate(now: Long): LocalDate {
        val date = today(now)
        return if (now >= edge(date)) date.shift(1) else date
    }

    fun bounds(date: LocalDate) = edge(date.shift(-1)) to edge(date)
    fun periodLabel(date: LocalDate) = "${date.shift(-1)} $boundary — $date $boundary"
    fun key(c: Child, date: LocalDate) = "${c.id}/$date"

    fun validate(now: Long) {
        parseTime(boundary, Strings.dayBoundary)
        val options = allIntervals
        require(options.all { it in quickTimeRange }) { Strings.quickIntervalRange(quickTimeRange.last) }
        require(options.distinct().size == options.size) { Strings.duplicateInterval }
        require(children.size <= 3 && children.distinctBy { it.slot }.size == children.size)
        children.forEach { c ->
            require(c.name.isNotBlank()) { Strings.child0EnterAName(c.slot + 1) }
            require(parseDate(c.birth, Strings.childDateOfBirth(c.name)) <= today(now)) {
                Strings.childBirthDateCannotBeIn(c.name)
            }
            require(c.feedInterval == null || c.feedInterval > 0) { Strings.feedingIntervalMustBePositive }
            c.nursing?.let { timer ->
                require(
                    today(timer.start).toString() >= c.birth && timer.start <= now &&
                            (timer.since == null || timer.since in timer.start..now)
                ) { Strings.checkFeedingStartTime }
            }
            if (c.reminders || c.bedtime.isNotBlank() || c.rise.isNotBlank()) {
                val bedtime = parseTime(c.bedtime, Strings.childBedtime(c.name))
                val rise = parseTime(c.rise, Strings.childWake(c.name))
                require(bedtime != rise) { Strings.childBedtimeMatchesWakeTime(c.name) }
            }
            if (c.reminders) {
                require(c.awake > 0) { Strings.childAwakeTimeMustBePositive(c.name) }
                require(c.prepare >= 0) { Strings.childPreparationTimeCannotBeNegative(c.name) }
            }
        }
        events.groupBy { it.child }.forEach { (id, rows) ->
            val c = children.single { it.id == id }
            var prev = Long.MIN_VALUE
            for (e in rows.sortedBy { it.start }) {
                val end = e.end ?: now
                require(!e.hasPhoto || e.photoAllowed) { Strings.photosAreForSolidsMealsMeasurements }
                require(e.start <= now) { Strings.childStartCannotBeInThe(c.name) }
                require(end <= now) { Strings.childEndCannotBeInThe(c.name) }
                require(e.start.local(zone).date >= LocalDate.parse(c.birth)) {
                    Strings.childEntryBeforeBirth(c.name, e.start.local(zone).date)
                }
                require(e.end == null || end > e.start) { Strings.endMustBeAfterStart }
                if (e.sleep) {
                    require(e.start >= prev) { Strings.childOverlapsAnotherSleep(c.name) }
                    prev = e.end ?: Long.MAX_VALUE
                    var cursor = e.start
                    for ((index, p) in e.pauses.withIndex().sortedBy { it.value.start }) {
                        val label = Strings.childPauseNumber(c.name, index + 1)
                        require(e.kind == Kind.NIGHT) { Strings.fieldPausesOnlyApplyToNight(label) }
                        require(p.start >= e.start) { Strings.fieldStartsBeforeSleep(label) }
                        require(p.start >= cursor) { Strings.fieldOverlapsPreviousPause(label) }
                        require(p.start <= end) {
                            if (e.end == null) Strings.fieldFutureStart(label) else Strings.fieldStartsAfterSleepEnds(
                                label
                            )
                        }
                        if (p.end == null) {
                            require(e.end == null) { Strings.fieldEnterPauseEndForCompleted(label) }
                        } else {
                            require(p.end > p.start) { Strings.fieldPauseMustEndAfterIt(label) }
                            require(p.end <= end) {
                                if (e.end == null) Strings.fieldFutureEnd(label) else Strings.fieldEndsAfterSleep(
                                    label
                                )
                            }
                        }
                        cursor = p.end ?: Long.MAX_VALUE
                    }
                } else if (e.kind == Kind.FEED) {
                    require(e.food != null) { Strings.selectFeedingType }
                    require(e.food != Food.BREAST || e.end != null) { Strings.enterFeedingDuration }
                    e.nursing?.let { t ->
                        require(
                            e.food == Food.BREAST && e.end != null && t.left >= 0 && t.right >= 0 &&
                                    t.total in 1..(e.end - e.start)
                        ) { Strings.checkFeedingDuration }
                    }
                    require(e.amount == null || (e.amount.isFinite() && e.amount >= 0)) { Strings.enterANonnegativeAmount }
                }
                if (e.kind == Kind.DIAPER) requireNotNull(e.diaper) { Strings.selectDiaperCondition }
                if (e.kind == Kind.GROWTH) {
                    val values = e.measurements?.values.orEmpty().filterNotNull()
                    require(values.isNotEmpty() && values.all { it.isFinite() && it > 0 }) {
                        Strings.enterAtLeastOnePositiveMeasurement
                    }
                }
                if (e.kind == Kind.MILESTONE || e.kind == Kind.ACTIVITY || e.food in listOf(
                        Food.MEAL,
                        Food.PUREE,
                        Food.DRINK
                    )
                ) {
                    require(e.title.isNotBlank()) { Strings.enterAName }
                }
            }
        }
    }

    // Invalidate only periods touched by the old or the new sleep.
    fun change(rows: List<Event>, now: Long, delete: Boolean = false): Family {
        val ids = rows.map { it.id }.toSet()
        val affected = (events.filter { it.id in ids } + rows).filter { it.sleep }
        val keep = confirmed.filterNot { key ->
            val (from, to) = bounds(LocalDate.parse(key.substringAfter('/')))
            affected.any {
                key.startsWith(it.child + "/") && it.start < to && (it.end ?: now) > from
            }
        }.toSet()
        return copy(events = events.filterNot { it.id in ids } + if (delete) emptyList() else rows,
            confirmed = keep,
            snoozed = snoozed - affected.map { it.child }.toSet()).also { it.validate(now) }
    }
}
