package com.bendaai.babysentry.domain.sleep

import kotlinx.datetime.LocalDate

internal data class SleepSpan(val start: Long, val end: Long) {
    val seconds get() = end - start
}

internal data class SharedSleep(
    val spans: List<SleepSpan>,
    val missing: List<Child>,
) {
    val total = spans.sumOf { it.seconds }
}

// Each child's sleep segments are disjoint. Intersect in chronological order
// so a third child can only narrow the result and never double-count a pair.
private fun intersect(left: List<SleepSpan>, right: List<SleepSpan>) = buildList {
    var i = 0
    var j = 0
    while (i < left.size && j < right.size) {
        val a = left[i]
        val b = right[j]
        val start = maxOf(a.start, b.start)
        val end = minOf(a.end, b.end)
        if (start < end) add(SleepSpan(start, end))
        if (a.end <= b.end) i++
        if (b.end <= a.end) j++
    }
}

internal fun Family.sharedSleep(date: LocalDate, now: Long): SharedSleep? {
    if (children.size < 2) return null
    val (from, until) = bounds(date)
    val limit = minOf(now, until)
    val segments = children.associateWith { child ->
        events.asSequence()
            .filter { it.child == child.id && it.sleep && it.start < limit && (it.end ?: now) > from }
            .sortedBy { it.start }
            .flatMap { it.segments(now) }
            .mapNotNull { (a, b) ->
                val start = maxOf(from, a)
                val end = minOf(limit, b)
                if (start < end) SleepSpan(start, end) else null
            }.toList()
    }
    return SharedSleep(segments.values.reduce(::intersect), segments.filterValues { it.isEmpty() }.keys.toList())
}

internal enum class SleepLimit {
    PAUSED, NO_ONSET, ONSET_PASSED, NO_DURATION, WAKE_PASSED
}

internal data class ChildPlan(
    val child: Child,
    val sleeping: Boolean,
    val window: SleepWindow?,
    val onset: Long?,
    val wake: Long?,
    val limit: SleepLimit?,
)

internal data class FamilyPlan(
    val plans: List<ChildPlan>,
    val bedtime: SleepSpan?,
    val simultaneous: SleepSpan?,
) {
    val blocked = plans.filter { it.onset == null || it.sleeping && it.limit != null }
    val sleeping = plans.count { it.sleeping }
    val onsetSpread = plans.mapNotNull { it.onset }.takeIf { it.size == plans.size }?.let {
        it.max() - it.min()
    }
}

internal fun Family.familyPlan(now: Long, forecasts: Map<Child, Prediction?>): FamilyPlan? {
    if (children.size < 2) return null
    val plans = children.map { child ->
        val sleep = active(child)
        val forecast = forecasts[child]
        if (sleep != null) {
            val wake = forecast?.expectedWake
            val limit = when {
                sleep.paused -> SleepLimit.PAUSED
                wake == null -> SleepLimit.NO_DURATION
                wake <= now -> SleepLimit.WAKE_PASSED
                else -> null
            }
            ChildPlan(child, !sleep.paused, forecast?.window, sleep.start.takeUnless { sleep.paused }, wake, limit)
        } else {
            val target = forecast?.target
            val onset = if (target != null && forecast.window.pending(now)) maxOf(now, target) else null
            val wake = onset?.let { projectedWake(child, it) }
            val limit = when {
                target == null -> SleepLimit.NO_ONSET
                onset == null -> SleepLimit.ONSET_PASSED
                wake == null -> SleepLimit.NO_DURATION
                else -> null
            }
            ChildPlan(child, false, forecast?.window, onset, wake, limit)
        }
    }

    // A sleeping sibling needs no new settling window, but must still be
    // asleep when the others settle. A missing duration only blocks that
    // calculation for a sibling who is already asleep.
    val bedtime = if (plans.all { it.sleeping }) null else plans.commonSpan(now) { p ->
        when {
            p.onset == null -> null
            p.sleeping -> p.wake?.let { SleepSpan(now, it) }
            else -> p.window?.let { SleepSpan(it.start, it.end) }
        }
    }

    // Independent onsets can still yield simultaneous sleep even if the
    // settling windows don't intersect. Never move a child's own forecast.
    val simultaneous = plans.commonSpan(now) { p ->
        if (p.onset != null && p.wake != null) SleepSpan(p.onset, p.wake) else null
    }
    return FamilyPlan(plans, bedtime, simultaneous)
}

private fun List<ChildPlan>.commonSpan(now: Long, span: (ChildPlan) -> SleepSpan?): SleepSpan? {
    val spans = map { span(it) ?: return null }
    val start = maxOf(now, spans.maxOf { it.start })
    val end = spans.minOf { it.end }
    // Forecasts are displayed to the minute. Never offer e.g. 13:40–13:40.
    return if (start / 60 < end / 60) SleepSpan(start, end) else null
}
