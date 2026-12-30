package com.bendaai.babysentry.domain.sleep

import com.bendaai.babysentry.Strings

internal val Child.awakeMinutes get() = awake.takeIf { it > 0 } ?: 135

internal data class SleepWindow(val start: Long, val end: Long, val waking: Boolean) {
    fun pending(now: Long) = now / 60 <= end / 60
}

internal data class Prediction(
    val window: SleepWindow,
    val source: String,
    val samples: Int = 0,
    val spread: Long = 0,
    val prepareAt: Long? = null,
    val target: Long? = null,
    val expectedWake: Long? = null,
) {
    val confidence
        get() = when {
            samples == 0 -> Strings.fromSettings
            samples >= 7 && spread <= 1800 -> Strings.high
            samples >= 4 && spread <= 3600 -> Strings.medium
            else -> Strings.low
        }
}

private data class Sample(val seconds: Long, val ageDays: Int)

// A week-old observation carries half the weight of today's. Use a weighted
// median and quartiles so an isolated unusually long sleep cannot set the mean.
private class Estimate(samples: List<Sample>) {
    private val sorted = samples.sortedBy { it.seconds }
    val count = sorted.size
    private fun quantile(fraction: Double): Long {
        fun Sample.weight() = 7.0 / (7 + ageDays)
        var remaining = sorted.sumOf { it.weight() } * fraction
        for (sample in sorted) {
            remaining -= sample.weight()
            if (remaining <= 0) return sample.seconds
        }
        return sorted.last().seconds
    }

    val middle = quantile(.5)
    val low = quantile(.25).coerceAtLeast(middle / 2)
    val high = quantile(.75).coerceAtMost(middle * 3 / 2)
}

private fun Family.sleepHistory(child: Child, anchor: Long) = events.filter {
    it.child == child.id && it.sleep && it.end != null && it.start in (anchor - 14 * 86400)..anchor
}.sortedBy { it.start }

private fun Family.wakePrediction(
    start: Long,
    kind: Kind,
    history: List<Event>,
    pausedSeconds: Long = 0,
    napIndex: Int? = null,
): Prediction? {
    val matching = history.filter { it.kind == kind && it.end!! <= start }
    val byDate = if (kind == Kind.DAY) matching.groupBy { today(it.start) } else emptyMap()
    val index = napIndex ?: byDate[today(start)].orEmpty().size
    val same = byDate.values.mapNotNull { it.getOrNull(index) }
    val useOrdinal = same.size >= 3
    val samples = (if (useOrdinal) same else matching).map { e ->
        Sample(e.length(start), ((start - e.start) / 86400).toInt())
    }
    if (samples.size < 3) return null
    val estimate = Estimate(samples)
    val offset = start + pausedSeconds
    val source = if (useOrdinal) Strings.nap0(index + 1) else kind.label
    return Prediction(
        SleepWindow(offset + estimate.low, offset + estimate.high, waking = true),
        source, estimate.count, estimate.high - estimate.low,
        expectedWake = offset + estimate.middle,
    )
}

// With no configured night hours, use only a clear pattern near this local time.
internal fun Family.projectedKind(child: Child, start: Long): Kind? =
    child.suggested(start.hm(zone)) ?: run {
        val minute = start.local(zone).time.toSecondOfDay() / 60
        val nearby = sleepHistory(child, start).filter {
            val delta = kotlin.math.abs(it.start.local(zone).time.toSecondOfDay() / 60 - minute)
            minOf(delta, 1440 - delta) <= 120
        }
        val days = nearby.count { it.kind == Kind.DAY }
        val nights = nearby.size - days
        when {
            days >= 3 && days > nights -> Kind.DAY
            nights >= 3 && nights > days -> Kind.NIGHT
            else -> null
        }
    }

internal fun Family.projectedWake(child: Child, start: Long, napIndex: Int? = null): Long? {
    val kind = projectedKind(child, start) ?: return null
    return wakePrediction(
        start,
        kind,
        sleepHistory(child, start),
        napIndex = napIndex
    )?.expectedWake
}

private fun gapEstimate(child: Child, anchor: Long, history: List<Event>): Estimate? {
    val gaps = history.zipWithNext().mapNotNull { (a, b) ->
        val gap = b.start - a.end!!
        // Ignore missing nights and accidental splits.
        if (gap !in 300L..(12 * 3600L)) null else Sample(gap, ((anchor - b.start) / 86400).toInt())
    }
    return if (child.adaptive && gaps.size >= 3) Estimate(gaps) else null
}

internal fun Family.awakeInterval(child: Child, now: Long) =
    gapEstimate(child, now, sleepHistory(child, now))?.middle ?: child.awakeMinutes * 60L

internal fun Family.predict(child: Child, now: Long): Prediction? {
    val sleep = active(child)
    val anchor = sleep?.start ?: now
    val history = sleepHistory(child, anchor)
    if (sleep != null) {
        if (sleep.paused) return null
        return wakePrediction(
            sleep.start,
            sleep.kind,
            history,
            sleep.pauses.sumOf { (it.end ?: it.start) - it.start })
    }

    val woke = last(child)
    val estimate = gapEstimate(child, anchor, history)
    val interval = estimate?.middle ?: (child.awakeMinutes * 60L)
    val nap = woke?.plus(interval)
    val bed = child.bedtime.takeIf { it.isNotBlank() }?.let {
        val date = today(now)
        val tonight = edge(date, it)
        if (tonight + 900 < now || tonight <= (woke ?: Long.MIN_VALUE)) edge(
            date.shift(1),
            it
        ) else tonight
    }
    val bedtime = bed != null && (nap == null || bed <= nap || nap + 900 < now)
    val target = if (bedtime) bed!! else nap ?: return null
    val used = estimate.takeUnless { bedtime }
    val source = when {
        bedtime -> Strings.scheduledBedtime
        used != null -> Strings.awakeTime0(duration(interval))
        else -> Strings.profileInterval0(duration(interval))
    }
    val snooze = snoozed[child.id]?.takeIf { it > now }
    return Prediction(
        SleepWindow(maxOf(woke ?: Long.MIN_VALUE, target - 900), target + 900, waking = false),
        source, used?.count ?: 0, used?.let { it.high - it.low } ?: 0,
        snooze ?: (target - child.prepare * 60L), target,
    )
}

internal fun Family.forecast(child: Child): SleepWindow? =
    predict(child, active(child)?.start ?: last(child) ?: timestamp())?.window

fun Family.schedule(now: Long): List<Reminder> {
    val feeding = children.mapNotNull { c ->
        val at = nextFeedReminder(c) ?: return@mapNotNull null
        if (at > now) Reminder(at, listOf(c.id), c.name, feeding = true) else null
    }
    return (sleepReminders(now) + feeding).sortedBy { it.at }
}

private fun Family.sleepReminders(now: Long): List<Reminder> = children.mapNotNull { child ->
    if (!child.reminders) return@mapNotNull null
    val at = predict(child, now)?.prepareAt ?: return@mapNotNull null
    if (at > now) at to child else null
}.groupBy({ it.first / 60 }, { it }).map { (_, group) ->
    Reminder(
        group.minOf { it.first },
        group.map { it.second.id },
        group.joinToString { it.second.name })
}

internal data class Banner(val title: String, val detail: String)

internal fun Family.banner(now: Long, predictions: Map<Child, Prediction?>): Banner {
    val paused = children.filter { active(it)?.paused == true }.joinToString { it.name }
    val upcoming = predictions.mapNotNull { (child, prediction) ->
        val at = prediction?.prepareAt ?: return@mapNotNull null
        if (prediction.window.pending(now)) child to at else null
    }
    val earliest = upcoming.minOfOrNull { it.second / 60 }
    if (earliest != null) {
        val group = upcoming.filter { it.second / 60 == earliest }.joinToString { it.first.name }
        val time = if (earliest <= now / 60) Strings.now else (earliest * 60).hm(zone)
        return Banner(
            Strings.prepareAt(time),
            group + if (paused.isEmpty()) "" else Strings.pauseLine(paused)
        )
    }
    if (paused.isNotEmpty()) return Banner(Strings.nightPause, paused)
    val wake = predictions.values.mapNotNull { it?.window }.filter { it.waking && it.pending(now) }
        .minByOrNull { it.start }
    if (wake != null) {
        val names =
            predictions.filterValues { it?.window?.start?.div(60) == wake.start / 60 }.keys.joinToString { it.name }
        return Banner(Strings.wakeUp, "$names · ${wake.start.hm(zone)}–${wake.end.hm(zone)}")
    }
    if (children.all { active(it) != null }) return Banner(
        Strings.quietTime,
        Strings.allChildrenAreSleeping
    )
    return Banner(Strings.familyRoutine, Strings.setReminders)
}
