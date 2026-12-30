package com.bendaai.babysentry.domain.sleep

import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.AppLanguage
import com.bendaai.babysentry.Languages
import kotlinx.serialization.Serializable

@Serializable
enum class Diaper(private val text: () -> String) {
    WET({ Strings.wet }), DIRTY({ Strings.dirty }), MIXED({ Strings.both }), DRY({ Strings.dry });

    val label: String get() = text()
}

@Serializable
data class Measurements(val weight: Double?, val height: Double?, val head: Double?) {
    val values get() = listOf(weight, height, head)
    val label
        get() = values.mapIndexedNotNull { i, value ->
            value?.let { "${labels[i]} · ${it.numberText()}" }
        }.joinToString("  ")

    companion object {
        val labels get() = listOf(Strings.weightKg, Strings.heightCm, Strings.headCm)
    }
}

internal fun Double.numberText(): String {
    val number = toString().removeSuffix(".0")
    return when (Languages.current) {
        AppLanguage.RU, AppLanguage.ES -> number.replace('.', ',')
        else -> number
    }
}

internal val Event.solidFood get() = kind == Kind.FEED && food in listOf(Food.PUREE, Food.MEAL)
internal val Event.photoAllowed get() = solidFood || kind == Kind.GROWTH || kind == Kind.MILESTONE

internal fun List<Event>.products() = filter { it.solidFood }.sortedBy { it.start }
    .groupBy { it.title.trim().lowercase() }.values.sortedByDescending { it.last().start }

internal fun Event.description(): String = listOfNotNull(
    label,
    title.takeIf { food != null && it.isNotBlank() },
    amount?.let { "${it.numberText()} ${VolumeUnit.label(unit)}" },
    side.takeIf { it.isNotBlank() }?.let(FeedSide::label),
    nursing?.let { Strings.left0SRight1S(it.left, it.right) },
    note.takeIf { it.isNotBlank() }
).joinToString(" · ")

internal data class PlanItem(
    val time: Long,
    val child: Child,
    val label: String,
    val actual: Boolean
)

// Use observed durations only. Projected sleeps never become samples for later predictions.
internal fun Family.dayPlan(now: Long): List<PlanItem> = buildList {
    val date = today(now)
    val from = edge(date, "00:00")
    val until = edge(date.shift(1), "00:00")
    for (child in children) {
        val history = events.filter { it.child == child.id && it.start in (now - 14 * 86400)..now }
            .sortedBy { it.start }

        fun item(at: Long, label: String, actual: Boolean = false) {
            if (at in from until until && (actual || at >= now)) add(
                PlanItem(
                    at,
                    child,
                    label,
                    actual
                )
            )
        }
        for (e in history) {
            if (e.sleep || e.kind == Kind.FEED || e.kind == Kind.ACTIVITY) {
                item(e.start, if (e.solidFood) "${e.label} · ${e.title}" else e.label, true)
            }
            if (e.sleep) e.end?.let { item(it, Strings.wakeUp, true) }
        }
        // Repeat only regular activities on at least three different days.
        val activities =
            history.filter { it.kind == Kind.ACTIVITY }.groupBy { it.title.trim().lowercase() }
        for (events in activities.values) {
            if (events.any { it.start >= from }) continue
            val minutes = events.distinctBy { today(it.start) }.map {
                it.start.local(zone).time.toSecondOfDay() / 60
            }.sorted()
            if (minutes.size < 3) continue
            val middle = minutes[minutes.size / 2]
            if (minutes.count { kotlin.math.abs(it - middle) <= 60 } * 3 < minutes.size * 2) continue
            val clock = (middle / 60).toString().padStart(2, '0') + ":" + (middle % 60).toString()
                .padStart(2, '0')
            item(edge(date, clock), events.last().title)
        }
        val timer = child.nursing
        timer?.let { item(it.start, Strings.feeding, true) }
        val feeds = history.filter { it.isMilkFeed }.map { it.start } + listOfNotNull(timer?.start)
        val gaps = feeds.sorted().zipWithNext { a, b -> b - a }.filter { it in 600..28800 }.sorted()
        val feedGap =
            child.feedInterval?.times(60L) ?: gaps.takeIf { it.size >= 3 }?.get(gaps.size / 2)
        if (feedGap != null && feeds.isNotEmpty()) {
            var next = feeds.max() + feedGap
            // Do not fill in unrecorded feeds after a missed interval.
            while (next in now until until && next - feeds.max() <= 86400) {
                item(next, Strings.feeding)
                next += feedGap
            }
        }
        val active = active(child)
        val prediction = predict(child, now)
        val bedtime =
            child.bedtime.takeIf { it.isNotBlank() }?.let { edge(date, it) }?.takeIf { it >= now }
        val rise = child.rise.takeIf { it.isNotBlank() }?.let { edge(date, it) }
        var awakeAt: Long? = null
        if (active != null) {
            if (active.paused) continue
            awakeAt =
                prediction?.expectedWake ?: rise?.takeIf { active.kind == Kind.NIGHT && it > now }
            if (awakeAt == null || awakeAt <= now) continue
            item(awakeAt, Strings.wakeUp)
        }
        val interval = awakeInterval(child, now)
        var nap = awakeAt?.plus(interval)
            ?: prediction?.target?.takeIf { prediction.window.pending(now) }?.coerceAtLeast(now)
        var ordinal = history.count { it.kind == Kind.DAY && it.start >= from }
        while (nap != null && nap < until && (bedtime == null || nap < bedtime)) {
            when (projectedKind(child, nap)) {
                Kind.NIGHT -> {
                    if (bedtime == null) item(nap, Strings.nightSleep)
                    break
                }

                null -> {
                    item(nap, Strings.sleep)
                    break
                }

                else -> Unit
            }
            val wake = projectedWake(child, nap, ordinal)
            // A projected nap spanning bedtime would suggest two overlapping sleeps.
            if (bedtime != null && wake != null && wake >= bedtime) break
            item(nap, Strings.nap0(++ordinal))
            if (wake == null || wake >= until) break
            item(wake, Strings.wakeUp)
            nap = wake + interval
        }
        if (bedtime != null && (awakeAt == null || bedtime > awakeAt)) item(
            bedtime,
            Strings.nightSleep
        )
    }
}.sortedBy { it.time }
