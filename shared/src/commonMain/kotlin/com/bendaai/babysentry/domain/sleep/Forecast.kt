package com.bendaai.babysentry.domain.sleep

internal val Child.awakeMinutes get() = awake.takeIf { it > 0 } ?: 135

internal data class SleepWindow(val start: Long, val end: Long, val waking: Boolean) {
    fun pending(now: Long) = now / 60 <= end / 60
}

internal fun Family.forecast(child: Child): SleepWindow? {
    val sleep = active(child)
    if (sleep == null) {
        val woke = last(child) ?: return null
        val target = woke + child.awakeMinutes * 60L
        return SleepWindow(maxOf(woke, target - 900), target + 900, waking = false)
    }
    if (sleep.paused) return null

    val lengths = events.asSequence()
        .filter { it.child == child.id && it.kind == sleep.kind && it.end != null && it.end <= sleep.start }
        .map { it.length(sleep.start) }
        .sorted()
        .toList()
    if (lengths.size < 3) return null

    // Match the prototype's rounded 25th and 75th percentile indices.
    val lower = lengths[(lengths.lastIndex + 2) / 4]
    val upper = lengths[(3 * lengths.lastIndex + 2) / 4]
    val offset = sleep.start + sleep.pauses.sumOf { (it.end ?: it.start) - it.start }
    return SleepWindow(offset + lower, offset + upper, waking = true)
}
