package com.bendaai.babysentry.navigation

import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark

private val undoWindow = 5.seconds

internal class UndoNotice(val change: EntryChange, private val started: TimeMark) {
    val remaining get() = (undoWindow - started.elapsedNow()).coerceAtLeast(Duration.ZERO)
    val expired get() = remaining == Duration.ZERO
    val fraction get() = (remaining / undoWindow).toFloat()
}

internal class EntryChange(
    val ids: Set<String>,
    val before: List<Event>,
    val after: List<Event>,
    val photo: Pair<String, String>?,
    private val children: List<Child>,
    private val confirmed: Set<String>,
    private val snoozed: Map<String, Long>,
) {
    private val event = after.firstOrNull() ?: before.first()
    val childId = event.child
    val childIds = children.map { it.id }.toSet()
    private val wakeTime = event.end?.takeIf {
        event.sleep && before.singleOrNull()?.let { prior -> prior.sleep && prior.end == null } == true
    }
    val time = wakeTime ?: event.start
    val label: String
        get() = when {
            after.isEmpty() -> Strings.deleted0(event.label)
            wakeTime != null -> Strings.wokeDuration(duration(event.length(wakeTime)))
            after.size > 1 -> Strings.sleepSaved
            event.amount != null -> "${event.label} ${event.amount.numberText()} ${VolumeUnit.label(event.unit)}"
            else -> event.label
        }

    // Only restore metadata for the affected children. A move between profiles touches both.
    fun restore(current: Family): Family = current.copy(
        events = current.events.filterNot { it.id in ids } + before,
        confirmed = current.confirmed.filterNot { it.substringBefore('/') in childIds }.toSet() + confirmed,
        snoozed = current.snoozed - childIds + snoozed,
        children = current.children.map { child ->
            val prior = children.find { it.id == child.id } ?: return@map child
            child.copy(nursing = prior.nursing, favorites = prior.favorites)
        }
    )
}

internal fun entryChanges(old: Family, next: Family, imageIds: Set<String>, db: Database): List<EntryChange> {
    if (old.events == next.events && imageIds.isEmpty()) return emptyList()
    if (old.children.map { it.id } != next.children.map { it.id }) return emptyList()
    val before = old.events.associateBy { it.id }
    val after = next.events.associateBy { it.id }
    val changed = (before.keys + after.keys).filter { before[it] != after[it] || it in imageIds }
    // A shared entry creates one independently reversible change per child.
    return changed.groupBy { (after[it] ?: before.getValue(it)).child }.values.map { group ->
        val previous = group.mapNotNull(before::get)
        val saved = group.mapNotNull(after::get)
        val children = (previous + saved).map { it.child }.toSet()
        val photo = previous.firstOrNull { it.hasPhoto && (after[it.id]?.hasPhoto != true || it.id in imageIds) }
            ?.let { row -> db.photo(row.id)?.let { row.id to it } }
        EntryChange(
            group.toSet(), previous, saved, photo,
            old.children.filter { it.id in children },
            old.confirmed.filter { it.substringBefore('/') in children }.toSet(),
            old.snoozed.filterKeys { it in children }
        )
    }
}
