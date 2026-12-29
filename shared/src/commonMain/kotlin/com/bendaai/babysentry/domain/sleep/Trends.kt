package com.bendaai.babysentry.domain.sleep

import kotlinx.datetime.LocalDate
import kotlin.math.*

internal data class Trends(
    val days: Int,
    val missing: Int,
    val average: Long?,
    val bedtime: String?,
    val rise: String?,
    val awakenings: Int,
)

// Circular mean keeps 23:50 and 00:10 close even if the family moves the reporting boundary.
private fun Family.meanTime(times: List<Long>): String? {
    val angles = times.map { it.local(zone).time.toSecondOfDay() * PI / 43200 }
    val x = angles.sumOf { cos(it) }
    val y = angles.sumOf { sin(it) }
    if (hypot(x, y) < 1e-8) return null
    val minutes = ((atan2(y, x) * 720 / PI).roundToInt() + 1440) % 1440
    return (minutes / 60).toString().padStart(2, '0') + ":" + (minutes % 60).toString().padStart(2, '0')
}

internal fun Family.trends(c: Child, reports: List<Report>): Trends {
    val days = reports.filter { it.finished && it.date >= LocalDate.parse(c.birth) }
    val recorded = days.filter { it.hasSleep }
    val dates = days.map { it.date }.toSet()
    val nights = events.filter { it.child == c.id && it.kind == Kind.NIGHT }
    return Trends(
        recorded.size, days.size - recorded.size,
        if (recorded.isEmpty()) null else recorded.sumOf { it.total } / recorded.size,
        meanTime(nights.map { it.start }.filter { reportDate(it) in dates }),
        meanTime(nights.mapNotNull { it.end }.filter { reportDate(it - 1) in dates }),
        recorded.sumOf { it.pauses },
    )
}
