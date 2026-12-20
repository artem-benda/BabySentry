package com.bendaai.babysentry.domain.sleep

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone

private val datePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
private val timePattern = Regex("[0-9]{2}:[0-9]{2}")

internal fun parseDate(value: String, field: String): LocalDate {
    require(value.isNotBlank()) { "$field — укажите дату" }
    require(datePattern.matches(value)) { "$field — введите дату в формате ГГГГ-ММ-ДД" }
    return requireNotNull(LocalDate.Formats.ISO.parseOrNull(value)?.takeIf { it.year > 0 }) {
        "$field — такой даты не существует"
    }
}

internal fun parseTime(value: String, field: String): LocalTime {
    require(value.isNotBlank()) { "$field — укажите время" }
    require(timePattern.matches(value)) { "$field — введите время в формате ЧЧ:ММ" }
    val hour = value.take(2).toInt()
    val minute = value.takeLast(2).toInt()
    require(hour < 24) { "$field — часы должны быть от 00 до 23" }
    require(minute < 60) { "$field — минуты должны быть от 00 до 59" }
    return LocalTime(hour, minute)
}

internal fun parseMinutes(value: String, field: String, allowZero: Boolean = false): Int {
    val minutes = value.trim().toIntOrNull()
    require(minutes != null && minutes >= 0 && (allowZero || minutes > 0)) {
        if (allowZero) "$field — введите целое число минут от 0"
        else "$field — введите целое число минут больше 0"
    }
    return minutes
}

internal fun parseZone(value: String): String = try {
    TimeZone.of(value.trim()).id
} catch (_: IllegalArgumentException) {
    throw IllegalArgumentException("Часовой пояс не найден. Пример — Europe/Moscow")
}
