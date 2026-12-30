package com.bendaai.babysentry.domain.sleep

import com.bendaai.babysentry.Strings
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

internal enum class Scope(private val text: () -> String) {
    ALL({ Strings.timeline }), SLEEP({ Strings.sleep }), FOOD({ Strings.feeds });

    val title: String get() = text()
}

internal data class ReportLine(
    val start: String, val finish: String, val name: String, val kind: String,
    val detail: String, val seconds: Long?
) {
    fun fields() = listOf(start, finish, name, kind, detail, seconds?.toString().orEmpty())
}

internal data class FamilyReport(
    val title: String, val comparison: List<String>, val lines: List<ReportLine>,
) {
    fun csv(): String {
        fun row(values: List<String>) = values.joinToString(";") { value ->
            val literal = if (value.trimStart().firstOrNull() in listOf(
                    '=',
                    '+',
                    '-',
                    '@'
                )
            ) "'$value" else value
            "\"" + literal.replace("\"", "\"\"") + "\""
        } + "\r\n"
        return buildString {
            append('\uFEFF')
            append(
                row(
                    listOf(
                        Strings.start,
                        Strings.end,
                        Strings.child,
                        Strings.event,
                        Strings.details,
                        Strings.durationSec
                    )
                )
            )
            lines.forEach { append(row(it.fields())) }
            (listOf(title) + comparison).forEach {
                append(
                    row(
                        listOf(
                            "",
                            "",
                            "",
                            Strings.summary,
                            it,
                            ""
                        )
                    )
                )
            }
        }
    }

    fun printable() =
        listOf(title) + comparison + listOf("", Strings.timeline) + lines.map { line ->
            listOfNotNull(
                line.start,
                line.finish.takeIf { it.isNotBlank() }?.let { Strings.untilTime(it) },
                line.name,
                line.detail,
                line.seconds?.let { if (it < 60) Strings.durationSeconds(it) else duration(it) }).joinToString(
                "  "
            )
        }
}

internal fun Family.familyReport(
    first: LocalDate, last: LocalDate, child: String?, scope: Scope, now: Long,
): FamilyReport {
    require(first <= last && last <= today(now))
    val count = first.daysUntil(last) + 1
    val previous = first.shift(-count)
    val from = edge(first, "00:00")
    val until = minOf(now + 1, edge(last.shift(1), "00:00"))
    val before = edge(previous, "00:00")
    val selected = children.filter { child == null || child == it.id }
    val rows = events.filter { e ->
        selected.any { it.id == e.child } && when (scope) {
            Scope.ALL -> true
            Scope.SLEEP -> e.sleep
            Scope.FOOD -> e.kind == Kind.FEED
        }
    }

    fun Event.inPeriod(a: Long, b: Long) = start < b && (start >= a || sleep && (end ?: now) > a)
    fun Event.seconds(a: Long, b: Long) = when {
        sleep -> segments(now).sumOf { (x, y) -> (minOf(y, b, now) - maxOf(x, a)).coerceAtLeast(0) }
        end != null -> length(now)
        else -> null
    }

    fun summary(c: Child, a: Long, b: Long): String {
        val entries = rows.filter { it.child == c.id && it.inPeriod(a, b) }
        if (entries.isEmpty()) return Strings.noEntries
        return buildList {
            if (scope != Scope.FOOD) {
                val sleeps = entries.filter { it.sleep }
                add(
                    if (sleeps.isEmpty()) Strings.noSleepLogged else Strings.sleepIntervalPrefix + duration(
                        sleeps.sumOf { it.seconds(a, b) ?: 0L })
                )
            }
            if (scope != Scope.SLEEP) {
                val food = entries.filter { it.kind == Kind.FEED }
                val feeds = FeedSummary(food.filter { it.isMilkFeed }.map { FeedEntry(it, null) })
                add(Strings.feeds0(food.size))
                if (feeds.rows.isNotEmpty()) {
                    add(Strings.breastDuration(duration(feeds.nursing)))
                    add(Strings.formulaAmount(feeds.formula.numberText()))
                    add(Strings.milkAmount(feeds.milk.numberText()))
                    if (feeds.missing > 0) add(Strings.missingVolume0(feeds.missing))
                }
            }
            if (scope == Scope.ALL) add(Strings.diaperChanges0(entries.count { it.kind == Kind.DIAPER }))
        }.joinToString(" · ")
    }

    fun stamp(t: Long) = "${today(t)} ${t.hm(zone)}"
    val comparison = selected.flatMap { c ->
        listOf(
            c.name, Strings.selected + summary(c, from, until),
            Strings.previous01(previous, first.shift(-1)) + summary(c, before, from)
        )
    }
    val lines = rows.filter { it.inPeriod(from, until) }.sortedBy { it.start }.map { e ->
        val start = maxOf(e.start, from)
        val finish = if (e.sleep) minOf(e.end ?: now, until, now) else e.end
        val detail = buildList {
            add(e.description())
            if (e.sleep && e.start < from) add(Strings.startedEarlier)
            if (e.sleep && (e.end ?: Long.MAX_VALUE) > until) {
                add(if (until > now) Strings.stillSleeping else Strings.continuedBeyondPeriod)
            }
        }.joinToString(" · ")
        ReportLine(
            stamp(start),
            finish?.let { stamp(it) }.orEmpty(),
            selected.first { it.id == e.child }.name,
            e.kind.label,
            detail,
            e.seconds(from, until)
        )
    }
    val cutoff = if (last == today(now)) Strings.until0(now.hm(zone)) else ""
    return FamilyReport("${scope.title} · $first — $last$cutoff · $zoneId", comparison, lines)
}
