package com.bendaai.babysentry.domain.sleep

import com.bendaai.babysentry.Strings
import kotlinx.datetime.*
import kotlinx.serialization.Serializable

data class Reference(val month: Int, val low: Int, val high: Int = low)

// Daily sleep including naps, in minutes. See docs/BabySentry-MVP.md §2.
@Serializable
enum class SleepGuide(val url: String) {
    WHO("https://www.who.int/news-room/detail/24-04-2019-to-grow-up-healthy-children-need-to-sit-less-and-play-more"),
    NSF("https://www.thensf.org/sleep-duration-recommendations/"),
    AASM("https://pmc.ncbi.nlm.nih.gov/articles/PMC4877308/");

    val shortName get() = if (this == WHO) Strings.whoShort else name

    val title
        get() = when (this) {
            WHO -> Strings.whoName
            NSF -> Strings.nsfName
            AASM -> Strings.aasmName
        }

    fun daily(age: Int): Reference? = when (age) {
        in 0..3 -> if (this == AASM) null else Reference(0, 840, 1020)
        in 4..11 -> Reference(4, 720, if (this == NSF) 900 else 960)
        // Use the 1–2 year range from the first birthday, including for AASM.
        in 12..35 -> Reference(12, 660, 840)
        else -> null
    }
}

fun Child.age(date: LocalDate): Int {
    val birthDate = LocalDate.parse(birth)
    val months = (date.year - birthDate.year) * 12 + date.month.ordinal - birthDate.month.ordinal
    return if (birthDate.plus(months, DateTimeUnit.MONTH) > date) months - 1 else months
}

// Keep the 24-month CHOP point, then use HSE's 2–3 year guidance.
private val sleepBreakdown = mapOf(
    1 to listOf(
        Reference(0, 480),
        Reference(1, 420),
        Reference(3, 240, 300),
        Reference(6, 240),
        Reference(9, 180),
        Reference(12, 180),
        Reference(18, 150),
        Reference(24, 120),
        Reference(25, 60)
    ),
    2 to listOf(
        Reference(0, 480, 540),
        Reference(1, 480, 540),
        Reference(3, 540, 600),
        Reference(6, 600),
        Reference(9, 660),
        Reference(12, 660),
        Reference(18, 660),
        Reference(24, 660),
        Reference(25, 660, 720)
    ),
    3 to listOf(
        Reference(2, 4),
        Reference(6, 3),
        Reference(9, 2),
        Reference(12, 1, 2),
        Reference(18, 1),
        Reference(24, 1),
        Reference(25, 1)
    ),
)

fun reference(age: Int, metric: Int, guide: SleepGuide = SleepGuide.WHO): Reference? {
    if (metric == 0) return guide.daily(age)
    if (age !in 0..35) return null
    return sleepBreakdown[metric]?.lastOrNull { it.month <= age }
}

data class Report(
    val date: LocalDate, val day: Long, val night: Long, val count: Int,
    val age: Int, val finished: Boolean, val confirmed: Boolean, val regular: Boolean,
    val hasSleep: Boolean, val pauses: Int = 0,
    val guide: SleepGuide = SleepGuide.WHO,
) {
    val total = day + night
    val target = guide.daily(age)
    val evaluated = hasSleep && finished && confirmed && regular && target != null
    val debt = if (evaluated) (target!!.low * 60L - total).coerceAtLeast(0) else null
    val within = evaluated && total in target!!.low * 60L..target.high * 60L
    val status
        get() = when {
            !finished -> Strings.inProgress
            !hasSleep -> Strings.noSleepLoggedNotRated
            !confirmed -> Strings.incompleteData
            !regular -> Strings.clockChangeNotRated
            !evaluated -> Strings.notRated
            within -> Strings.inRange
            debt!! > 0 -> Strings.belowTargetBy + duration(debt)
            else -> Strings.aboveTargetBy + duration(total - target!!.high * 60)
        }

    fun reference(metric: Int) = reference(age, metric, guide)

    fun value(metric: Int) = when (metric) {
        0 -> total / 60f
        1 -> day / 60f
        2 -> night / 60f
        else -> count.toFloat()
    }
}

// The home screen keeps the last day's totals until night sleep is logged.
// The family timeline follows the first child to start the night.
internal fun Family.homeReportDate(now: Long, child: Child? = null): LocalDate {
    val current = reportDate(now)
    val previous = current.shift(-1)
    val (previousStart, boundary) = bounds(previous)
    var hasPreviousSleep = false
    for (event in events) {
        if (!event.sleep || event.start > now || (child != null && event.child != child.id)) continue
        if (event.kind == Kind.NIGHT && (event.end == null || event.end > boundary)) return current
        // If a night was skipped, show the next day's naps as soon as they are logged.
        if (event.kind == Kind.DAY && event.start >= boundary && today(event.start) == current) return current
        if (event.start < boundary && (event.end ?: now) > previousStart) hasPreviousSleep = true
    }
    return if (hasPreviousSleep) previous else current
}

fun Family.currentReport(child: Child, now: Long) = report(child, homeReportDate(now, child), now)

fun Family.report(c: Child, date: LocalDate, now: Long): Report {
    val (start, end) = bounds(date)
    var day = 0L
    var night = 0L
    var count = 0
    var pauses = 0
    for (e in events) {
        if (!e.sleep || e.child != c.id || e.start >= end || (e.end ?: now) <= start) continue
        pauses += e.pauses.count { it.start in start until end }
        val length =
            e.segments(now).sumOf { (a, b) -> (minOf(end, b) - maxOf(start, a)).coerceAtLeast(0) }
        if (e.kind == Kind.NIGHT) night += length else {
            day += length
            if (e.start >= start) count++
        }
    }
    return Report(
        date, day, night, count, if (c.compare) c.age(date) else -1, now >= end,
        key(c, date) in confirmed, end - start == 86400L, day + night > 0, pauses, sleepGuide
    )
}

fun Family.debt(c: Child, date: LocalDate, now: Long): List<Long> {
    val last = minOf(date, reportDate(now).shift(-1))
    return (0..2).mapNotNull { report(c, last.shift(-it), now).debt }
}

data class Reminder(
    val at: Long,
    val ids: List<String>,
    val names: String,
    val feeding: Boolean = false
)
