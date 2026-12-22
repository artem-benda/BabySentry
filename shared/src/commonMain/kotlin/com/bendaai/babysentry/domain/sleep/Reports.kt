package com.bendaai.babysentry.domain.sleep

import kotlinx.datetime.*

data class Reference(val month: Int, val low: Int, val high: Int = low)

fun Child.age(date: LocalDate): Int {
    val birthDate = LocalDate.parse(birth)
    val months = (date.year - birthDate.year) * 12 + date.month.ordinal - birthDate.month.ordinal
    return if (birthDate.plus(months, DateTimeUnit.MONTH) > date) months - 1 else months
}

// Durations in minutes. Reference version 1, sources in docs/BabySentry-MVP.md §2.
fun reference(age: Int, metric: Int): Reference? {
    if (metric == 0) return when (age) {
        in 0..3 -> Reference(0, 840, 1020)
        in 4..11 -> Reference(4, 720, 960)
        in 12..35 -> Reference(12, 660, 840)
        else -> null
    }
    if (age !in 0..24) return null
    val rows = when (metric) {
        1 -> listOf(Reference(0,480), Reference(1,420), Reference(3,240,300),
            Reference(6,240), Reference(9,180), Reference(12,180), Reference(18,150), Reference(24,120))
        2 -> listOf(Reference(0,480,540), Reference(1,480,540), Reference(3,540,600),
            Reference(6,600), Reference(9,660), Reference(12,660), Reference(18,660), Reference(24,660))
        else -> listOf(Reference(2,4), Reference(6,3), Reference(9,2), Reference(12,1,2), Reference(18,1), Reference(24,1))
    }
    return rows.lastOrNull { it.month <= age }
}

data class Report(
    val date: LocalDate, val day: Long, val night: Long, val count: Int,
    val age: Int, val finished: Boolean, val confirmed: Boolean, val regular: Boolean,
    val hasSleep: Boolean,
) {
    val total = day + night
    val target = reference(age, 0)
    val evaluated = finished && confirmed && regular && target != null
    val debt = if (evaluated) (target!!.low * 60L - total).coerceAtLeast(0) else null
    val within = evaluated && total in target!!.low * 60L..target.high * 60L
    val status get() = when {
        !finished -> "Ещё идёт"
        !confirmed -> "Данные неполные"
        !regular -> "Перевод часов • без оценки"
        !evaluated -> "Без оценки"
        within -> "В диапазоне"
        debt!! > 0 -> "Ниже рекомендации на " + duration(debt)
        else -> "Выше рекомендации на " + duration(total - target!!.high * 60)
    }
    fun value(metric: Int) = when (metric) {
        0 -> total / 60f
        1 -> day / 60f
        2 -> night / 60f
        else -> count.toFloat()
    }
}

fun Family.currentReport(child: Child, now: Long) = report(child, reportDate(now), now)

fun Family.report(c: Child, date: LocalDate, now: Long): Report {
    val (start, end) = bounds(date)
    var day = 0L
    var night = 0L
    var count = 0
    var found = false
    for (e in events) {
        if (!e.sleep || e.child != c.id || e.start >= end || (e.end ?: now) <= start) continue
        found = true
        val length = e.segments(now).sumOf { (a,b) -> (minOf(end,b) - maxOf(start,a)).coerceAtLeast(0) }
        if (e.kind == Kind.NIGHT) night += length else {
            day += length
            if (e.start >= start) count++
        }
    }
    return Report(date, day, night, count, if (c.compare) c.age(date) else -1, now >= end,
        key(c,date) in confirmed, end-start == 86400L, found)
}

fun Family.debt(c: Child, date: LocalDate, now: Long): List<Long> {
    val last = minOf(date, reportDate(now).shift(-1))
    return (0..2).mapNotNull { report(c, last.shift(-it), now).debt }
}

data class Reminder(val at: Long, val ids: List<String>, val names: String)

fun Family.schedule(now: Long): List<Reminder> = children.mapNotNull { child ->
    if (!child.reminders || active(child) != null) return@mapNotNull null
    val date = today(now)
    val bed = date.shift(if (now.hm(zone) >= child.bedtime) 1 else 0).at(child.bedtime, zone)
    val nap = last(child)?.plus(child.awake * 60L)
    val prepare = child.prepare * 60L
    val target = snoozed[child.id]?.takeIf { it > now } ?: minOf(bed, nap?.takeIf { it - prepare > now } ?: bed) - prepare
    if (target > now) target to child else null
}.groupBy({ it.first / 60 }, { it }).map { (_, group) ->
    Reminder(group.minOf { it.first }, group.map { it.second.id }, group.joinToString { it.second.name })
}.sortedBy { it.at }
