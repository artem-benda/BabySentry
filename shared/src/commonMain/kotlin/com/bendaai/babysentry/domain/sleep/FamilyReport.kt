package com.bendaai.babysentry.domain.sleep

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

internal enum class Scope(val title: String) {
    ALL("Хронология"), SLEEP("Сон"), FOOD("Питание")
}

internal data class ReportLine(val start: String, val finish: String, val name: String, val kind: String,
    val detail: String, val seconds: Long?) {
    fun fields() = listOf(start, finish, name, kind, detail, seconds?.toString().orEmpty())
}

internal data class FamilyReport(
    val title: String, val comparison: List<String>, val lines: List<ReportLine>,
) {
    fun csv(): String {
        fun row(values: List<String>) = values.joinToString(";") { value ->
            val literal = if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$value" else value
            "\"" + literal.replace("\"", "\"\"") + "\""
        } + "\r\n"
        return buildString {
            append('\uFEFF')
            append(row(listOf("Начало", "Конец", "Ребёнок", "Событие", "Подробности", "Длительность, с")))
            lines.forEach { append(row(it.fields())) }
            (listOf(title) + comparison).forEach { append(row(listOf("", "", "", "Сводка", it, ""))) }
        }
    }

    fun printable() = listOf(title) + comparison + listOf("", "Хронология") + lines.map { line ->
        listOfNotNull(line.start, line.finish.takeIf { it.isNotBlank() }?.let { "до $it" },
            line.name, line.detail, line.seconds?.let { if (it < 60) "$it с" else duration(it) }).joinToString("  ")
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
        if (entries.isEmpty()) return "нет записей"
        return buildList {
            if (scope != Scope.FOOD) {
                val sleeps = entries.filter { it.sleep }
                add(if (sleeps.isEmpty()) "сон не записан" else "сон " + duration(sleeps.sumOf { it.seconds(a, b) ?: 0L }))
            }
            if (scope != Scope.SLEEP) {
                val food = entries.filter { it.kind == Kind.FEED }
                val feeds = FeedSummary(food.filter { it.isMilkFeed }.map { FeedEntry(it, null) })
                add("питание ${food.size} раз")
                if (feeds.rows.isNotEmpty()) {
                    add("грудь ${duration(feeds.nursing)}")
                    add("смесь ${feeds.formula.numberText()} мл")
                    add("молоко ${feeds.milk.numberText()} мл")
                    if (feeds.missing > 0) add("без объёма ${feeds.missing}")
                }
            }
            if (scope == Scope.ALL) add("смен подгузника ${entries.count { it.kind == Kind.DIAPER }}")
        }.joinToString(" · ")
    }
    fun stamp(t: Long) = "${today(t)} ${t.hm(zone)}"
    val comparison = selected.flatMap { c ->
        listOf(c.name, "Выбрано · " + summary(c, from, until),
            "Ранее ($previous — ${first.shift(-1)}) · " + summary(c, before, from))
    }
    val lines = rows.filter { it.inPeriod(from, until) }.sortedBy { it.start }.map { e ->
        val start = maxOf(e.start, from)
        val finish = if (e.sleep) minOf(e.end ?: now, until, now) else e.end
        val detail = buildList {
            add(e.description())
            if (e.sleep && e.start < from) add("начался раньше")
            if (e.sleep && (e.end ?: Long.MAX_VALUE) > until) {
                add(if (until > now) "сон продолжается" else "продолжился после периода")
            }
        }.joinToString(" · ")
        ReportLine(stamp(start), finish?.let { stamp(it) }.orEmpty(), selected.first { it.id == e.child }.name,
            e.kind.label, detail, e.seconds(from, until))
    }
    val cutoff = if (last == today(now)) " до ${now.hm(zone)}" else ""
    return FamilyReport("${scope.title} · $first — $last$cutoff · $zoneId", comparison, lines)
}
