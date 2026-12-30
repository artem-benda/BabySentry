package com.bendaai.babysentry.domain.sleep

import kotlinx.datetime.*
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(kotlin.uuid.ExperimentalUuidApi::class)
fun uid() = Uuid.random().toString()
fun timestamp() = Clock.System.now().epochSeconds
fun Long.local(zone: TimeZone) = Instant.fromEpochSeconds(this).toLocalDateTime(zone)
fun Long.hm(zone: TimeZone) = local(zone).time.toString().take(5)
fun LocalDate.at(time: String, zone: TimeZone, field: String = "Время"): Long {
    val value = LocalDateTime(this, parseTime(time, field))
    return value.toInstant(zone).epochSeconds.also { require(it.local(zone) == value) { "$field — это время не существует в выбранном часовом поясе" } }
}
fun LocalDate.shift(days: Int) = plus(days, DateTimeUnit.DAY)
fun duration(seconds: Long): String {
    val m = seconds.coerceAtLeast(0) / 60
    return if (m < 60) "$m мин" else "${m / 60} ч ${m % 60} мин"
}

enum class Food(val label: String) {
    BREAST("Грудь"), MILK("Сцеженное молоко"), FORMULA("Смесь"),
    PUREE("Прикорм"), DRINK("Напиток"), MEAL("Еда")
}
enum class Diet(val label: String) {
    UNSPECIFIED("Не указано"), BREAST("Грудное"), FORMULA("Искусственное"),
    MIXED("Смешанное"), TABLE("Общий стол")
}

@Serializable
data class Child(
    val id: String = uid(), val name: String, val birth: String, val slot: Int,
    val diet: Diet = Diet.UNSPECIFIED, val solid: Boolean = false,
    val compare: Boolean = true, val reminders: Boolean = false,
    val bedtime: String = "", val rise: String = "",
    val awake: Int = 0, val prepare: Int = 0,
    val adaptive: Boolean = true, val compact: Boolean = true,
    val favorites: List<Favorite> = emptyList(),
    val nursing: NursingTimer? = null,
    val feedInterval: Int? = null,
) {
    fun foods(): List<Food> {
        val base = when (diet) {
            Diet.UNSPECIFIED -> return Food.entries
            Diet.TABLE -> return listOf(Food.MEAL, Food.DRINK)
            Diet.BREAST -> listOf(Food.BREAST, Food.MILK)
            Diet.FORMULA -> listOf(Food.FORMULA)
            Diet.MIXED -> listOf(Food.BREAST, Food.MILK, Food.FORMULA)
        }
        return if (solid) base + listOf(Food.PUREE, Food.DRINK) else base
    }

    fun suggested(time: String): Kind? {
        if (bedtime.isBlank() || rise.isBlank()) return null
        val night = if (bedtime > rise) time >= bedtime || time < rise
            else time >= bedtime && time < rise
        return if (night) Kind.NIGHT else Kind.DAY
    }
}

enum class Kind(val label: String) {
    DAY("Дневной сон"), NIGHT("Ночной сон"), FEED("Питание"), ACTIVITY("Активность"),
    DIAPER("Подгузник"), GROWTH("Измерения"), MILESTONE("Достижение")
}

@Serializable
data class Favorite(
    val kind: Kind, val title: String, val food: Food?, val amount: Double?, val unit: String,
    val side: String, val minutes: Int?,
)

fun Event.favorite() = Favorite(kind, title, food, amount, unit, side,
    if (food == Food.BREAST && end != null) (length(end) / 60).toInt().coerceAtLeast(1) else null)

@Serializable
data class Pause(val start: Long, val end: Long? = null)

@Serializable
data class Event(
    val id: String = uid(), val child: String, val kind: Kind, val start: Long,
    val end: Long? = null, val pauses: List<Pause> = emptyList(),
    val note: String = "", val title: String = "", val food: Food? = null,
    val amount: Double? = null, val unit: String = "мл", val side: String = "",
    val nursing: NursingTime? = null,
    val diaper: Diaper? = null,
    val measurements: Measurements? = null,
    val hasPhoto: Boolean = false,
) {
    val sleep get() = kind == Kind.DAY || kind == Kind.NIGHT
    val label get() = when (kind) {
        Kind.DIAPER -> "Подгузник · ${diaper?.label}"
        Kind.GROWTH -> measurements?.label ?: kind.label
        Kind.MILESTONE -> "Достижение · $title"
        else -> food?.label ?: title.ifBlank { kind.label }
    }
    val paused get() = pauses.any { it.end == null }
    fun segments(now: Long): List<Pair<Long, Long>> = buildList {
        var cursor = start
        for (p in pauses.sortedBy { it.start }) {
            add(cursor to p.start)
            cursor = p.end ?: now
        }
        add(cursor to (end ?: now))
    }
    fun length(now: Long) = nursing?.total ?: segments(now).sumOf { it.second - it.first }
}

@Serializable
enum class Shortcut(val label: String) {
    FEED("Питание"), DIAPER("Подгузник"), TIMER("Таймер кормления"),
    ACTIVITY("Занятие"), GROWTH("Измерения"), MILESTONE("Достижение")
}

@Serializable
data class Family(
    val zoneId: String = TimeZone.currentSystemDefault().id,
    val light: Boolean = false, val id: String = uid(),
    val children: List<Child> = emptyList(), val events: List<Event> = emptyList(),
    val snoozed: Map<String, Long> = emptyMap(),
    val confirmed: Set<String> = emptySet(),
    val boundary: String = "18:00",
    val intervals: List<Int> = listOf(10, 20, 30),
    val roundTimes: Boolean = true,
    val animations: Boolean = true,
    val widgets: Boolean = false,
    val shortcuts: List<Shortcut> = listOf(Shortcut.FEED, Shortcut.DIAPER, Shortcut.TIMER),
) {
    val zone get() = TimeZone.of(zoneId)
    fun active(c: Child) = events.find { it.child == c.id && it.sleep && it.end == null }
    fun last(c: Child) = events.asSequence().filter { it.child == c.id && it.sleep }.mapNotNull { it.end }.maxOrNull()
    fun today(now: Long) = now.local(zone).date
    // Resolve gaps and repeated hours consistently at both ends of a reporting day.
    fun edge(date: LocalDate, time: String = boundary) =
        LocalDateTime(date, LocalTime.parse(time)).toInstant(zone).epochSeconds

    fun reportDate(now: Long): LocalDate {
        val date = today(now)
        return if (now >= edge(date)) date.shift(1) else date
    }

    fun bounds(date: LocalDate) = edge(date.shift(-1)) to edge(date)
    fun periodLabel(date: LocalDate) = "${date.shift(-1)} $boundary — $date $boundary"
    fun key(c: Child, date: LocalDate) = "${c.id}/$date"

    fun validate(now: Long) {
        parseTime(boundary, "Граница суток")
        require(children.size <= 3 && children.distinctBy { it.slot }.size == children.size)
        children.forEach { c ->
            require(c.name.isNotBlank()) { "Ребёнок ${c.slot + 1} — введите имя" }
            require(parseDate(c.birth, "${c.name} • Дата рождения") <= today(now)) {
                "${c.name} • Дата рождения не может быть в будущем"
            }
            require(c.feedInterval == null || c.feedInterval > 0) { "Интервал кормлений должен быть больше нуля" }
            c.nursing?.let { timer ->
                require(today(timer.start).toString() >= c.birth && timer.start <= now &&
                    (timer.since == null || timer.since in timer.start..now)) { "Проверьте время начала кормления" }
            }
            if (c.reminders || c.bedtime.isNotBlank() || c.rise.isNotBlank()) {
                val bedtime = parseTime(c.bedtime, "${c.name} • Отбой")
                val rise = parseTime(c.rise, "${c.name} • Подъём")
                require(bedtime != rise) { "${c.name} • Время отбоя и подъёма должно различаться" }
            }
            if (c.reminders) {
                require(c.awake > 0) { "${c.name} • Бодрствование должно длиться больше 0 минут" }
                require(c.prepare >= 0) { "${c.name} • Подготовка не может длиться меньше 0 минут" }
            }
        }
        events.groupBy { it.child }.forEach { (id, rows) ->
            val c = children.single { it.id == id }
            var prev = Long.MIN_VALUE
            for (e in rows.sortedBy { it.start }) {
                val end = e.end ?: now
                require(!e.hasPhoto || e.photoAllowed) { "Фото доступно для прикорма, еды, измерений и достижений" }
                require(e.start <= now) { "${c.name} • Начало записи не может быть в будущем" }
                require(end <= now) { "${c.name} • Конец записи не может быть в будущем" }
                require(e.start.local(zone).date >= LocalDate.parse(c.birth)) {
                    "${c.name} • Запись до рождения: ${e.start.local(zone).date}"
                }
                require(e.end == null || end > e.start) { "Конец должен быть позже начала" }
                if (e.sleep) {
                    require(e.start >= prev) { "${c.name} • Пересечение с другим сном" }
                    prev = e.end ?: Long.MAX_VALUE
                    var cursor = e.start
                    for ((index, p) in e.pauses.withIndex().sortedBy { it.value.start }) {
                        val label = "${c.name} • Пауза ${index + 1}"
                        require(e.kind == Kind.NIGHT) { "$label — паузы доступны только для ночного сна" }
                        require(p.start >= e.start) { "$label — начало раньше начала сна" }
                        require(p.start >= cursor) { "$label — пересечение с предыдущей паузой" }
                        require(p.start <= end) {
                            if (e.end == null) "$label — начало в будущем" else "$label — начало после окончания сна"
                        }
                        if (p.end == null) {
                            require(e.end == null) { "$label — укажите конец паузы для завершённого сна" }
                        } else {
                            require(p.end > p.start) { "$label — конец должен быть позже начала паузы" }
                            require(p.end <= end) {
                                if (e.end == null) "$label — конец в будущем" else "$label — конец после окончания сна"
                            }
                        }
                        cursor = p.end ?: Long.MAX_VALUE
                    }
                } else if (e.kind == Kind.FEED) {
                    require(e.food != null) { "Выберите вид питания" }
                    require(e.food != Food.BREAST || e.end != null) { "Укажите длительность кормления" }
                    e.nursing?.let { t ->
                        require(e.food == Food.BREAST && e.end != null && t.left >= 0 && t.right >= 0 &&
                            t.total in 1..(e.end - e.start)) { "Проверьте длительность кормления" }
                    }
                    require(e.amount == null || (e.amount.isFinite() && e.amount >= 0)) { "Количество должно быть числом не меньше 0" }
                }
                if (e.kind == Kind.DIAPER) requireNotNull(e.diaper) { "Выберите состояние подгузника" }
                if (e.kind == Kind.GROWTH) {
                    val values = e.measurements?.values.orEmpty().filterNotNull()
                    require(values.isNotEmpty() && values.all { it.isFinite() && it > 0 }) {
                        "Укажите хотя бы одно измерение. Значения должны быть больше нуля"
                    }
                }
                if (e.kind == Kind.MILESTONE || e.kind == Kind.ACTIVITY || e.food in listOf(Food.MEAL, Food.PUREE, Food.DRINK)) {
                    require(e.title.isNotBlank()) { "Введите название" }
                }
            }
        }
    }

    // Invalidate only periods touched by the old or the new sleep.
    fun change(rows: List<Event>, now: Long, delete: Boolean = false): Family {
        val ids = rows.map { it.id }.toSet()
        val affected = (events.filter { it.id in ids } + rows).filter { it.sleep }
        val keep = confirmed.filterNot { key ->
            val (from, to) = bounds(LocalDate.parse(key.substringAfter('/')))
            affected.any { key.startsWith(it.child + "/") && it.start < to && (it.end ?: now) > from }
        }.toSet()
        return copy(events = events.filterNot { it.id in ids } + if (delete) emptyList() else rows,
            confirmed = keep, snoozed = snoozed - affected.map { it.child }.toSet()).also { it.validate(now) }
    }
}
