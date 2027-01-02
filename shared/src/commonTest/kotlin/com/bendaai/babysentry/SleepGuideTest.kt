package com.bendaai.babysentry

import com.bendaai.babysentry.domain.sleep.*
import kotlinx.datetime.LocalDate
import kotlin.test.*

class SleepGuideTest {
    @Test
    fun dayNightAndNapReferencesCoverTheThirdYearUsingHse() {
        for (guide in SleepGuide.entries) {
            assertEquals(Reference(24, 120), reference(24, 1, guide))
            for (age in 25..35) {
                assertEquals(Reference(25, 60), reference(age, 1, guide))
                assertEquals(Reference(25, 660, 720), reference(age, 2, guide))
                assertEquals(Reference(25, 1), reference(age, 3, guide))
            }
            for (metric in 0..3) assertNull(reference(36, metric, guide))
        }
    }

    @Test
    fun dailyRangesCoverOnlyPublishedAgesWithinTheFirstThreeYears() {
        for (guide in SleepGuide.entries) {
            assertNull(guide.daily(-1))
            for (age in 0..3) {
                val expected =
                    if (guide == SleepGuide.AASM) null else Reference(0, 14 * 60, 17 * 60)
                assertEquals(expected, guide.daily(age))
            }
            for (age in 4..11) {
                val upperHours = if (guide == SleepGuide.NSF) 15 else 16
                assertEquals(Reference(4, 12 * 60, upperHours * 60), guide.daily(age))
            }
            for (age in 12..35) assertEquals(Reference(12, 11 * 60, 14 * 60), guide.daily(age))
            assertNull(guide.daily(36))
        }
    }

    private val child = Child(name = "Mia", birth = "2025-10-31", slot = 0)
    private val date = LocalDate.parse("2026-02-28")
    private val family = Family(zoneId = "UTC", children = listOf(child))
    private val now = date.at("19:00", family.zone)

    @Test
    fun changingGuideUpdatesTotalWithoutChangingNapsOrNight() {
        val start = family.bounds(date).first
        val logged = family.copy(
            confirmed = setOf(family.key(child, date)),
            events = listOf(
                Event(child = child.id, kind = Kind.NIGHT, start = start, end = start + 12 * 3600),
                Event(
                    child = child.id,
                    kind = Kind.DAY,
                    start = start + 14 * 3600,
                    end = start + 18 * 3600
                )
            )
        )
        val original = logged.report(child, date, now)
        val nsf = logged.copy(sleepGuide = SleepGuide.NSF)
        val updated = nsf.report(child, date, now)
        assertTrue(original.within)
        assertTrue(updated.evaluated)
        assertFalse(updated.within)
        assertEquals(900, updated.reference(0)?.high)
        assertEquals(original.total, updated.total)
        for (metric in 1..3) assertEquals(original.reference(metric), updated.reference(metric))
        assertNull(nsf.report(child.copy(compare = false), date, now).target)
    }

    @Test
    fun missingAasmRangeSkipsDebtUntilFourCompletedMonths() {
        val dates = listOf(date.shift(-1), date)
        val logged = family.copy(
            sleepGuide = SleepGuide.AASM,
            confirmed = dates.map { family.key(child, it) }.toSet(),
            events = dates.map {
                val start = family.bounds(it).first
                Event(child = child.id, kind = Kind.NIGHT, start = start, end = start + 11 * 3600)
            }
        )
        val earlier = logged.report(child, dates.first(), now)
        assertNull(earlier.target)
        assertFalse(earlier.evaluated)
        assertNotNull(earlier.reference(2))
        assertEquals(listOf(3600L), logged.debt(child, date, now))
        assertEquals(
            listOf(3600L, 10800L),
            logged.copy(sleepGuide = SleepGuide.WHO).debt(child, date, now)
        )
    }
}
