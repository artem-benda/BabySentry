package com.bendaai.babysentry.navigation

import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*

internal class EntryChange(
    val ids: Set<String>,
    val before: List<Event>,
    val after: List<Event>,
    val photo: Pair<String, String>?,
    val children: List<Child>,
    val confirmed: Set<String>,
    val snoozed: Map<String, Long>,
) {
    fun message(family: Family): String {
        val rows = after.ifEmpty { before }
        val names = children.filter { c -> rows.any { it.child == c.id } }.joinToString { it.name }
        val event = rows.first()
        val wakeTime = event.end?.takeIf {
            event.sleep && before.singleOrNull()
                ?.let { prior -> prior.sleep && prior.end == null } == true
        }
        val label = when {
            after.isEmpty() -> Strings.deleted0(event.label)
            wakeTime != null -> Strings.wokeDuration(duration(event.length(wakeTime)))
            rows.size > 1 -> Strings.sleepSaved
            event.amount != null -> "${event.label} ${event.amount.numberText()} ${
                VolumeUnit.label(
                    event.unit
                )
            }"

            else -> event.label
        }
        val time = wakeTime ?: event.start
        return if (rows.size > 1) "$names · $label" else "$names · $label · ${time.hm(family.zone)}"
    }
}

internal fun entryChange(old: Family, next: Family, imageId: String?, db: Database): EntryChange? {
    if (old.events == next.events && imageId == null) return null
    if (old.children.map { it.id } != next.children.map { it.id }) return null
    val before = old.events.associateBy { it.id }
    val after = next.events.associateBy { it.id }
    val ids =
        (before.keys + after.keys).filterTo(mutableSetOf()) { before[it] != after[it] || it == imageId }
    if (ids.isEmpty()) return null
    // A single editor transaction can replace or remove at most one photo.
    val photo =
        ids.firstOrNull { before[it]?.hasPhoto == true && (after[it]?.hasPhoto != true || it == imageId) }
            ?.let { id -> db.photo(id)?.let { id to it } }
    return EntryChange(
        ids, ids.mapNotNull(before::get), ids.mapNotNull(after::get), photo,
        old.children, old.confirmed, old.snoozed
    )
}
