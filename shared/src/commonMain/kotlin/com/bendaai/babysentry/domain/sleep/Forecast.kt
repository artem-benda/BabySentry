package com.bendaai.babysentry.domain.sleep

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
) {
    val confidence get() = when {
        samples == 0 -> "по настройкам"
        samples >= 7 && spread <= 1800 -> "высокая"
        samples >= 4 && spread <= 3600 -> "средняя"
        else -> "низкая"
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

private fun Family.wakePrediction(sleep: Event, history: List<Event>): Prediction? {
    if (sleep.paused) return null
    val naps = mutableMapOf<kotlinx.datetime.LocalDate, Int>()
    fun number(e: Event): Int {
        if (e.kind != Kind.DAY) return 0
        val date = today(e.start)
        val index = (naps[date] ?: 0) + 1
        naps[date] = index
        return index
    }
    val matching = history.filter { it.kind == sleep.kind && it.end!! <= sleep.start }
        .map { it to number(it) }
    val index = number(sleep)
    val same = matching.filter { it.second == index }
    val useOrdinal = index > 0 && same.size >= 3
    val samples = (if (useOrdinal) same else matching).map { (e, _) ->
        Sample(e.length(sleep.start), ((sleep.start - e.start) / 86400).toInt())
    }
    if (samples.size < 3) return null
    val estimate = Estimate(samples)
    val offset = sleep.start + sleep.pauses.sumOf { (it.end ?: it.start) - it.start }
    return Prediction(
        SleepWindow(offset + estimate.low, offset + estimate.high, waking = true),
        if (useOrdinal) "Дневной сон №$index" else sleep.kind.label,
        estimate.count, estimate.high - estimate.low,
    )
}

internal fun Family.predict(child: Child, now: Long): Prediction? {
    val sleep = active(child)
    val anchor = sleep?.start ?: now
    val history = events.filter {
        it.child == child.id && it.sleep && it.end != null && it.start in (anchor - 14 * 86400)..anchor
    }.sortedBy { it.start }
    if (sleep != null) return wakePrediction(sleep, history)

    val woke = last(child)
    val gaps = history.zipWithNext().mapNotNull { (a, b) ->
        val gap = b.start - a.end!!
        // Ignore missing nights and accidental splits.
        if (gap !in 300L..(12 * 3600L)) null else Sample(gap, ((anchor - b.start) / 86400).toInt())
    }
    val estimate = if (child.adaptive && gaps.size >= 3) Estimate(gaps) else null
    val interval = estimate?.middle ?: (child.awakeMinutes * 60L)
    val nap = woke?.plus(interval)
    val bed = child.bedtime.takeIf { it.isNotBlank() }?.let {
        val date = today(now)
        val tonight = edge(date, it)
        if (tonight + 900 < now || tonight <= (woke ?: Long.MIN_VALUE)) edge(date.shift(1), it) else tonight
    }
    val bedtime = bed != null && (nap == null || bed <= nap || nap + 900 < now)
    val target = if (bedtime) bed!! else nap ?: return null
    val used = estimate.takeUnless { bedtime }
    val source = when {
        bedtime -> "Отбой по режиму"
        used != null -> "Бодрствование · ${duration(interval)}"
        else -> "Интервал профиля · ${duration(interval)}"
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

fun Family.schedule(now: Long): List<Reminder> = children.mapNotNull { child ->
    if (!child.reminders) return@mapNotNull null
    val at = predict(child, now)?.prepareAt ?: return@mapNotNull null
    if (at > now) at to child else null
}.groupBy({ it.first / 60 }, { it }).map { (_, group) ->
    Reminder(group.minOf { it.first }, group.map { it.second.id }, group.joinToString { it.second.name })
}.sortedBy { it.at }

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
        val time = if (earliest <= now / 60) "сейчас" else (earliest * 60).hm(zone)
        return Banner("Подготовка · $time", group + if (paused.isEmpty()) "" else "\nПауза · $paused")
    }
    if (paused.isNotEmpty()) return Banner("Ночная пауза", paused)
    val wake = predictions.values.mapNotNull { it?.window }.filter { it.waking && it.pending(now) }.minByOrNull { it.start }
    if (wake != null) {
        val names = predictions.filterValues { it?.window?.start?.div(60) == wake.start / 60 }.keys.joinToString { it.name }
        return Banner("Пробуждение", "$names · ${wake.start.hm(zone)}–${wake.end.hm(zone)}")
    }
    if (children.all { active(it) != null }) return Banner("Тихий час", "Все малыши спят")
    return Banner("Режим семьи", "Настроить напоминания ›")
}
