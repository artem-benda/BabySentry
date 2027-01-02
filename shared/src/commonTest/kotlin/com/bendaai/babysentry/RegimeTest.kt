package com.bendaai.babysentry

import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.ui.components.*
import kotlinx.datetime.LocalDate
import kotlin.test.*

class RegimeTest : RussianLocaleTest() {
    private val date = LocalDate.parse("2026-12-15")
    private val a = Child(
        name = "Миша", birth = "2026-05-01", slot = 0, awake = 120,
        prepare = 15, bedtime = "20:00", rise = "07:00", reminders = true
    )
    private val f = Family(zoneId = "Europe/Moscow", children = listOf(a))
    private fun at(time: String, days: Int = 0) = date.shift(days).at(time, f.zone)
    private fun nap(start: Long, minutes: Int) =
        Event(child = a.id, kind = Kind.DAY, start = start, end = start + minutes * 60L)

    @Test
    fun presetsAreLocalPastClockTimesWithAccurateFiveMinuteMode() {
        val now = at("00:07") + 32
        assertEquals(
            listOf("00:07", "00:05", "00:00", "23:55", "23:50", "23:45", "23:40"),
            f.quickTimes(now).map { it.hm(f.zone) })
        assertEquals(at("23:55", -1), f.quickTimes(now)[3])
        assertEquals(
            listOf("10:00", "09:55", "09:50", "09:45", "09:40", "09:35", "09:30"),
            f.quickTimes(at("10:00")).map { it.hm(f.zone) }
        )
        val selected = f.copy(intervals = listOf(5, 15, 30), roundTimes = false)
        assertEquals(
            listOf("00:07", "00:02", "23:52", "23:37"),
            selected.quickTimes(now).map { it.hm(f.zone) })
    }

    @Test
    fun customIntervalsStayInThePastAndAvoidDuplicateButtons() {
        val now = at("00:02") + 30
        val custom = f.copy(intervals = listOf(1, 2, 5, 7, 45, 90))
        assertEquals(
            listOf("00:02", "00:01", "00:00", "23:55", "23:20", "22:35"),
            custom.quickTimes(now).map { it.hm(f.zone) }
        )
        assertEquals(
            listOf("00:02", "00:01", "00:00", "23:57", "23:55", "23:17", "22:32"),
            custom.copy(roundTimes = false).quickTimes(now).map { it.hm(f.zone) }
        )
        assertEquals(listOf(now), f.copy(intervals = emptyList()).quickTimes(now))
    }

    @Test
    fun intervalChangesPreserveDisabledChoicesAndRejectDuplicates() {
        val now = at("10:30")
        val custom = f.changeInterval(null, 45).changeInterval(10, 10, enabled = false)
        val edited = custom.changeInterval(10, 7).changeInterval(45, 60).changeInterval(15, null)
        assertEquals(listOf(5, 20, 25, 30, 60), edited.intervals)
        assertEquals(listOf(7), edited.disabledIntervals)
        assertEquals(listOf(5, 7, 20, 25, 30, 60), edited.allIntervals)
        edited.validate(now)
        assertEquals(edited.allIntervals, edited.changeInterval(7, 7, enabled = true).intervals)
        assertEquals(edited.intervals, edited.changeInterval(7, null).allIntervals)
        for (invalid in listOf(-1, 0, 7, 30, 1441)) {
            assertFailsWith<IllegalArgumentException> { edited.changeInterval(null, invalid).validate(now) }
        }
    }

    @Test
    fun adaptiveIntervalRespectsManualModeAndIgnoresOldDays() {
        val history = (-4..0).flatMap { day ->
            listOf(nap(at("08:00", day), 60), nap(at("10:30", day), 60))
        }
        val s = f.copy(events = history + nap(at("12:00", -20), 30))
        val now = at("11:45")
        val plan = assertNotNull(s.predict(a, now))
        assertEquals(5, plan.samples)
        assertEquals(at("13:00"), plan.target)
        assertEquals(at("12:45"), s.schedule(now).single().at)
        assertEquals(at("13:30"), s.predict(a.copy(adaptive = false), now)?.target)
    }

    @Test
    fun earlierBedtimeAndPreparationAreSharedByBannerAndNotifications() {
        val b = a.copy(id = uid(), name = "Саша", slot = 1)
        val rows = listOf(a, b).map { nap(at("18:00"), 60).copy(child = it.id) }
        val s = f.copy(children = listOf(a, b), events = rows)
        val now = at("19:15")
        val predictions = s.children.associateWith { s.predict(it, now) }
        assertEquals(at("20:00"), predictions[a]?.target)
        assertEquals(at("19:45"), predictions[a]?.prepareAt)
        assertEquals(at("19:45"), s.schedule(now).single().at)
        assertEquals(Banner("Подготовка · 19:45", "Миша, Саша"), s.banner(now, predictions))
    }

    @Test
    fun secondNapForecastUsesRecentSecondNapsAndLimitsOutliers() {
        val rows = (-7..0).flatMap { day ->
            val start = at("13:00", day)
            listOf(
                nap(at("09:00", day), 120), when (day) {
                    0 -> Event(child = a.id, kind = Kind.DAY, start = start)
                    -1 -> nap(start, 360)
                    else -> nap(start, 40)
                }
            )
        }
        val plan = f.copy(events = rows.reversed()).predict(a, at("13:10"))!!
        assertEquals(7, plan.samples)
        assertEquals(SleepWindow(at("13:40"), at("13:40"), true), plan.window)
    }

    @Test
    fun recentDurationsOutweighOlderOnes() {
        val rows =
            listOf(-13, -12, -11, -1, -2).map { nap(at("10:00", it), if (it < -10) 100 else 40) }
        val active = Event(child = a.id, kind = Kind.DAY, start = at("10:00"))
        val plan = f.copy(events = rows + active).predict(a, at("10:01"))!!
        assertEquals(at("11:00"), plan.window.end)
    }

    @Test
    fun pausedNightNeverAnnouncesQuietTime() {
        val row = Event(
            child = a.id, kind = Kind.NIGHT, start = at("21:00", -1),
            pauses = listOf(Pause(at("01:00"), at("01:20")), Pause(at("03:00")))
        )
        val now = at("03:30")
        val s = f.copy(events = listOf(row))
        assertNull(s.predict(a, now))
        assertEquals("Ночная пауза", s.banner(now, mapOf(a to null)).title)
        assertEquals(2, s.report(a, date, now).pauses)
        assertTrue(s.schedule(now).isEmpty())
    }

    @Test
    fun movingBoundarySplitsSleepAndExcludesEmptyConfirmedDays() {
        val now = at("22:00")
        val s = f.copy(
            boundary = "19:30", events = listOf(nap(at("19:00"), 60)),
            confirmed = setOf(f.key(a, date), f.key(a, date.shift(-1)))
        )
        assertEquals(date, s.reportDate(at("19:29")))
        assertEquals(date.shift(1), s.reportDate(at("19:30")))
        assertEquals(1800L, s.report(a, date, now).day)
        assertEquals(1800L, s.currentReport(a, now).day)
        assertNull(s.report(a, date.shift(-1), now).debt)
        assertEquals(1, s.debt(a, date, now).size)
    }

    @Test
    fun trendsAverageAcrossMidnightAndSkipMissingAndUnfinishedDays() {
        val now = at("20:00")
        val s = f.copy(
            events = listOf(
                nap(at("23:50", -2), 420).copy(kind = Kind.NIGHT),
                nap(at("00:10"), 420).copy(kind = Kind.NIGHT),
            )
        )
        val trends = s.trends(a, (-2..1).map { s.report(a, date.shift(it), now) })
        assertEquals(1, trends.missing)
        assertEquals(2, trends.days)
        assertEquals(25200L, trends.average)
        assertEquals("00:00", trends.bedtime)
        assertEquals("07:00", trends.rise)
    }

    @Test
    fun reportingBoundaryInDaylightSavingGapIsContinuous() {
        val berlin = f.copy(zoneId = "Europe/Berlin", boundary = "02:30")
        val day = LocalDate.parse("2026-03-29")
        val edge = berlin.bounds(day).second
        assertEquals(edge, berlin.bounds(day.shift(1)).first)
        assertEquals(day, berlin.reportDate(edge - 1))
        assertEquals(day.shift(1), berlin.reportDate(edge))
    }
}
