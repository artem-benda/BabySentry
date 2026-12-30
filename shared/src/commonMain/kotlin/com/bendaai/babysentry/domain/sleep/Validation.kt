package com.bendaai.babysentry.domain.sleep

import com.bendaai.babysentry.Strings
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone

private val datePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
private val timePattern = Regex("[0-9]{2}:[0-9]{2}")

internal fun parseDate(value: String, field: String): LocalDate {
    require(value.isNotBlank()) { Strings.fieldEnterADate(field) }
    require(datePattern.matches(value)) { Strings.fieldUseYyyyMmDd(field) }
    return requireNotNull(LocalDate.Formats.ISO.parseOrNull(value)?.takeIf { it.year > 0 }) {
        Strings.fieldInvalidDate(field)
    }
}

internal fun parseTime(value: String, field: String): LocalTime {
    require(value.isNotBlank()) { Strings.fieldEnterATime(field) }
    require(timePattern.matches(value)) { Strings.fieldUseHhMm(field) }
    val hour = value.take(2).toInt()
    val minute = value.takeLast(2).toInt()
    require(hour < 24) { Strings.fieldHoursMustBe0023(field) }
    require(minute < 60) { Strings.fieldMinutesMustBe0059(field) }
    return LocalTime(hour, minute)
}

internal fun parseMinutes(value: String, field: String, allowZero: Boolean = false): Int {
    val minutes = value.trim().toIntOrNull()
    require(minutes != null && minutes >= 0 && (allowZero || minutes > 0)) {
        if (allowZero) Strings.fieldNonnegativeMinutes(field)
        else Strings.fieldPositiveMinutes(field)
    }
    return minutes
}

internal fun parseZone(value: String): String = try {
    TimeZone.of(value.trim()).id
} catch (_: IllegalArgumentException) {
    throw IllegalArgumentException(Strings.unknownTimeZoneExampleEuropeMoscow)
}
