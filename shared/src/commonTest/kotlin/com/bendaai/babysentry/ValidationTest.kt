package com.bendaai.babysentry

import androidx.compose.ui.text.AnnotatedString
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.ui.components.TemporalFormat
import kotlin.test.*

class ValidationTest : RussianLocaleTest() {
    private val child =
        Child(name = "Миша", birth = "2024-02-29", slot = 0, bedtime = "21:00", rise = "07:00")

    private fun validate(c: Child) =
        Family(zoneId = "UTC", children = listOf(c)).validate(1_800_000_000L)

    private fun errorFor(c: Child) =
        assertFailsWith<IllegalArgumentException> { validate(c) }.message

    @Test
    fun scheduleErrorsIdentifyFieldAndReason() {
        validate(child)
        validate(child.copy(bedtime = "", rise = ""))
        assertEquals(
            "Миша • Отбой — введите время в формате ЧЧ:ММ",
            errorFor(child.copy(bedtime = "2:00"))
        )
        assertEquals("Миша • Подъём — укажите время", errorFor(child.copy(rise = "")))
        assertEquals(
            "Миша • Отбой — часы должны быть от 00 до 23",
            errorFor(child.copy(bedtime = "24:00"))
        )
        assertEquals(
            "Миша • Подъём — минуты должны быть от 00 до 59",
            errorFor(child.copy(rise = "07:60"))
        )
        assertEquals(
            "Миша • Время отбоя и подъёма должно различаться",
            errorFor(child.copy(rise = "21:00"))
        )
    }

    @Test
    fun birthErrorsDistinguishMissingInvalidAndFutureDates() {
        assertEquals("Миша • Дата рождения — укажите дату", errorFor(child.copy(birth = "")))
        assertEquals(
            "Миша • Дата рождения — такой даты не существует",
            errorFor(child.copy(birth = "2025-02-29"))
        )
        assertEquals(
            "Миша • Дата рождения не может быть в будущем",
            errorFor(child.copy(birth = "2030-01-01"))
        )
    }

    @Test
    fun separatorsPreserveCursorPositionsForPartialInput() {
        for ((format, expected) in listOf(
            TemporalFormat.TIME to "07:05",
            TemporalFormat.DATE to "2024-02-29",
            TemporalFormat.DATE_TIME to "2024-02-29 07:05",
        )) {
            val digits = expected.filter(Char::isDigit)
            assertEquals(expected, format.format(digits))
            assertEquals(expected, format.format(expected))
            assertNull(format.format(digits + "0"))
            for (length in 0..digits.length) {
                val input = digits.take(length)
                val display = format.filter(AnnotatedString(input))
                assertEquals(format.format(input), display.text.text)
                with(display.offsetMapping) {
                    for (i in 0..length) assertEquals(
                        i,
                        transformedToOriginal(originalToTransformed(i))
                    )
                }
            }
        }
    }

    @Test
    fun invalidNumericAndZoneInputsAreExplained() {
        assertEquals(0, parseMinutes("0", "Подготовка", allowZero = true))
        assertFailsWith<IllegalArgumentException> { parseMinutes("0", "Бодрствование") }
        assertFailsWith<IllegalArgumentException> {
            parseMinutes(
                "abc",
                "Подготовка",
                allowZero = true
            )
        }
        assertEquals(
            "Часовой пояс не найден. Пример — Europe/Moscow",
            assertFailsWith<IllegalArgumentException> { parseZone("Bad/Zone") }.message
        )
    }

    @Test
    fun pauseErrorUsesOriginalRowNumber() {
        val now = 1_800_000_000L
        val event = Event(
            child = child.id, kind = Kind.NIGHT, start = now - 600, end = now,
            pauses = listOf(Pause(now - 100, now), Pause(now - 500)),
        )
        val family = Family(zoneId = "UTC", children = listOf(child))
        val error = assertFailsWith<IllegalArgumentException> { family.change(listOf(event), now) }
        assertEquals("Миша • Пауза 2 — укажите конец паузы для завершённого сна", error.message)
    }
}
