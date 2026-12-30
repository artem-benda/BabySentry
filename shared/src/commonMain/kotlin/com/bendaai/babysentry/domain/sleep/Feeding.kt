package com.bendaai.babysentry.domain.sleep

import com.bendaai.babysentry.Strings
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
enum class BreastSide(private val text: () -> String) {
    LEFT({ Strings.left }), RIGHT({ Strings.right });

    val label: String get() = text()
}

@Serializable
data class NursingTime(val left: Long, val right: Long, val last: BreastSide) {
    val total get() = left + right
    val sides get() = if (left > 0 && right > 0) FeedSide.BOTH else if (last == BreastSide.LEFT) FeedSide.LEFT else FeedSide.RIGHT
}

// Persist only transitions. An open segment keeps counting while the app is closed.
@Serializable
data class NursingTimer(
    val start: Long,
    val side: BreastSide,
    val since: Long? = start,
    val elapsed: NursingTime = NursingTime(0, 0, side),
) {
    fun reading(now: Long): NursingTime {
        val delta = since?.let { (now - it).coerceAtLeast(0) } ?: 0
        if (delta == 0L) return elapsed
        return when (side) {
            BreastSide.LEFT -> elapsed.copy(left = elapsed.left + delta, last = side)
            BreastSide.RIGHT -> elapsed.copy(right = elapsed.right + delta, last = side)
        }
    }

    fun change(next: BreastSide?, now: Long): NursingTimer {
        require(now >= (since ?: start)) { Strings.checkDeviceTime }
        return copy(side = next ?: side, since = next?.let { now }, elapsed = reading(now))
    }

    fun finish(child: String, now: Long): Event {
        val result = reading(now)
        require(result.total > 0) { Strings.runTheTimerForAtLeast }
        return Event(
            child = child, kind = Kind.FEED, start = start, end = now, food = Food.BREAST,
            side = result.sides, nursing = result
        )
    }
}

internal val Event.isMilkFeed
    get() = kind == Kind.FEED &&
            (food == Food.BREAST || food == Food.MILK || food == Food.FORMULA)

internal val Event.lastSide
    get() = nursing?.last?.label ?: side.takeIf { it.isNotBlank() }?.let(FeedSide::label)

internal fun Family.latestFeed(c: Child, breastOnly: Boolean = false) = events.asSequence()
    .filter { it.child == c.id && it.isMilkFeed && (!breastOnly || it.food == Food.BREAST) }
    .maxByOrNull { it.start }

internal fun Family.nextFeedReminder(c: Child): Long? {
    val interval = c.feedInterval ?: return null
    if (c.nursing != null) return null
    return latestFeed(c)?.start?.plus(interval * 60L)
}

internal fun Family.updateChild(id: String, change: (Child) -> Child): Family =
    copy(children = children.map { if (it.id == id) change(it) else it })

internal fun Family.finishFeed(id: String, now: Long): Family {
    val timer =
        requireNotNull(children.single { it.id == id }.nursing) { Strings.timerAlreadyStopped }
    return updateChild(id) { it.copy(nursing = null) }.change(listOf(timer.finish(id, now)), now)
}

internal data class FeedEntry(val event: Event, val gap: Long?)

internal class FeedSummary(val rows: List<FeedEntry>) {
    private fun volume(food: Food) = rows.sumOf {
        if (it.event.food == food && it.event.unit == VolumeUnit.ML) it.event.amount ?: 0.0 else 0.0
    }

    val formula = volume(Food.FORMULA)
    val milk = volume(Food.MILK)
    val missing =
        rows.count { it.event.food != Food.BREAST && (it.event.amount == null || it.event.unit != VolumeUnit.ML) }
    val nursing =
        rows.sumOf { if (it.event.food == Food.BREAST) it.event.length(it.event.start) else 0L }
    val averageGap =
        rows.mapNotNull { it.gap }.takeIf { it.isNotEmpty() }?.let { it.sum() / it.size }
}

internal data class FeedReport(val total: FeedSummary, val days: Map<LocalDate, FeedSummary>)

// Count a feed once on the local calendar day it started, even across midnight.
// Include one predecessor only for the first start-to-start interval.
internal fun Family.feedReport(
    child: Child,
    date: LocalDate,
    days: Int,
    previous: Event?
): FeedReport {
    val dates = (1 - days..0).map { date.shift(it) }
    var last = previous?.start
    val rows =
        events.filter { it.child == child.id && it.isMilkFeed && today(it.start) in dates.first()..date }
            .sortedBy { it.start }.map { event ->
                val gap = last?.let { event.start - it }
                last = event.start
                FeedEntry(event, gap)
            }
    val grouped = rows.groupBy { today(it.event.start) }
    return FeedReport(FeedSummary(rows), dates.associateWith { FeedSummary(grouped[it].orEmpty()) })
}
