package com.bendaai.babysentry

import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class QuickChild(
    val id: String,
    val name: String,
    val state: String,
    val since: Long?,
    val forecast: String,
    val token: String,
    val action: String,
    val forecastUntil: Long?,
)

fun Family.quickChildren(now: Long): List<QuickChild> =
    if (!widgets) emptyList() else children.map { child ->
        val sleep = active(child)
        val paused = sleep?.paused == true
        val wake = last(child)
        val time = when {
            sleep == null -> wake
            paused -> sleep.pauses.first { it.end == null }.start
            else -> now - sleep.length(now)
        }
        val prediction = predict(child, now)?.window?.takeIf { it.pending(now) }
        val forecast = prediction?.let {
            val start = it.start.hm(zone)
            val end = it.end.hm(zone)
            val day = if (today(it.start) > today(now)) Strings.tomorrow else ""
            (if (it.waking) Strings.wake else Strings.sleepLabel) + day + if (start == end) start else "$start–$end"
        } ?: ""
        val token = listOf(
            sleep?.id,
            sleep?.start,
            wake,
            sleep?.pauses?.size,
            sleep?.pauses?.lastOrNull()?.start,
            paused
        )
            .joinToString(":")
        QuickChild(
            child.id, child.name.take(36), when {
                paused -> Strings.pause
                sleep != null -> Strings.sleeping
                else -> Strings.awake
            }, time, forecast, token, when {
                paused -> "resume"
                sleep != null -> "wake"
                child.suggested(now.hm(zone)) != null -> "start"
                else -> "choose"
            }, prediction?.let { (it.end / 60 + 1) * 60 })
    }

fun Family.quickChange(childId: String, token: String, action: String, now: Long): Family {
    val current = quickChildren(now).singleOrNull { it.id == childId } ?: return this
    if (current.token != token) return this
    val child = children.single { it.id == childId }
    val sleep = active(child)
    val updated = when {
        action == "resume" && sleep?.paused == true && now > sleep.pauses.first { it.end == null }.start ->
            SleepAction.RESUME.applyTo(sleep, now)

        action == "wake" && sleep != null && !sleep.paused && now > sleep.start ->
            SleepAction.WAKE.applyTo(sleep, now)

        sleep == null && action in listOf("start", "day", "night") -> {
            // The button may have been rendered before the configured bedtime.
            val kind = child.suggested(now.hm(zone)) ?: when (action) {
                "day" -> Kind.DAY
                "night" -> Kind.NIGHT
                else -> return this
            }
            Event(child = childId, kind = kind, start = now)
        }

        else -> return this
    }
    return change(listOf(updated), now)
}

// The iOS app intent and the Android receiver both use the same validated transaction.
fun performQuickChange(path: String, childId: String, token: String, action: String): Family {
    val db = Database(path)
    try {
        val now = timestamp()
        val f = db.load(now)
        val next = f.quickChange(childId, token, action, now)
        if (next != f) db.save(f, next, now)
        return next
    } finally {
        db.close()
    }
}

fun widgetJson(family: Family): String = Json.encodeToString(family.quickChildren(timestamp()))
