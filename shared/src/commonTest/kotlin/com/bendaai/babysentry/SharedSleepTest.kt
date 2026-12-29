package com.bendaai.babysentry

import com.bendaai.babysentry.domain.sleep.*
import kotlinx.datetime.LocalDate
import kotlin.test.*

class SharedSleepTest {
    private val date = LocalDate(2026, 12, 12)
    private val misha = Child(name = "Миша", birth = "2026-02-01", slot = 0, awake = 120,
        adaptive = false, bedtime = "21:00", rise = "07:00")
    private val sasha = misha.copy(id = uid(), name = "Саша", slot = 1)
    private val lena = misha.copy(id = uid(), name = "Лена", slot = 2)
    private val twins = Family(zoneId = "Europe/Moscow", children = listOf(misha, sasha))
    private val three = twins.copy(children = twins.children + lena)
    private fun at(time: String, days: Int = 0) = date.shift(days).at(time, twins.zone)
    private fun nap(c: Child, start: String, end: String? = null, days: Int = 0) =
        Event(child = c.id, kind = Kind.DAY, start = at(start, days), end = end?.let { at(it, days) })

    private val morning = listOf(nap(misha, "10:25", "11:25"), nap(sasha, "10:40", "11:40"))
    private val history = (1..3).flatMap {
        listOf(nap(misha, "13:25", "14:25", -it), nap(sasha, "13:40", "15:00", -it))
    }

    private fun Family.plan(now: Long = at("13:05")) =
        assertNotNull(familyPlan(now, children.associateWith { predict(it, now) }))

    @Test
    fun twinsIntersectOnsetWindowsEvenWithoutEnoughDurationHistory() {
        val f = twins.copy(events = morning)
        val p = f.plan()
        assertEquals(SleepSpan(at("13:25"), at("13:40")), p.bedtime)
        assertEquals(900L, p.onsetSpread)
        assertNull(p.simultaneous)
        assertTrue(p.plans.all { it.limit == SleepLimit.NO_DURATION })
        val withHistory = f.copy(events = morning + history).plan()
        assertEquals(p.bedtime, withHistory.bedtime)
        assertEquals(SleepSpan(at("13:40"), at("14:25")), withHistory.simultaneous)
    }

    @Test
    fun thirdChildNarrowsBothPredictionsAndCannotBeIgnored() {
        val recent = morning + history + nap(lena, "11:00", "11:50")
        val f = three.copy(events = recent + (1..3).map { nap(lena, "13:50", "14:15", -it) })
        assertEquals(SleepSpan(at("13:35"), at("13:40")), f.plan().bedtime)
        assertEquals(SleepSpan(at("13:50"), at("14:15")), f.plan().simultaneous)
        val missing = three.copy(events = morning + history, children = listOf(misha, sasha, lena.copy(bedtime = "", rise = "")))
        assertNull(missing.plan().bedtime)
        assertNull(missing.plan().simultaneous)
        assertEquals(SleepLimit.NO_ONSET, missing.plan().plans.last().limit)
    }

    @Test
    fun touchingOnsetWindowsAreEmptyButSleepCanStillOverlap() {
        val f = twins.copy(events = history + morning.first() + nap(sasha, "11:05", "11:55"))
        assertNull(f.plan().bedtime)
        assertEquals(SleepSpan(at("13:55"), at("14:25")), f.plan().simultaneous)
        val later = f.copy(events = history + morning.first() + nap(sasha, "11:40", "12:40")).plan()
        assertNull(later.bedtime)
        assertNull(later.simultaneous)
        assertTrue(later.plans.all { it.limit == null })
    }

    @Test
    fun activeSleepLimitsWindowForSiblingAndPausedSleepBlocksIt() {
        val sleep = nap(misha, "12:45")
        val f = twins.copy(events = history + morning + sleep)
        val p = f.plan()
        assertEquals(SleepSpan(at("13:25"), at("13:45")), p.bedtime)
        assertEquals(SleepSpan(at("13:40"), at("13:45")), p.simultaneous)
        val paused = sleep.copy(kind = Kind.NIGHT, pauses = listOf(Pause(at("13:00"))))
        val interrupted = twins.copy(events = history + morning + paused).plan()
        assertNull(interrupted.bedtime)
        assertNull(interrupted.simultaneous)
        assertEquals(SleepLimit.PAUSED, interrupted.plans.first().limit)
        val expired = f.plan(at("13:46"))
        assertEquals(SleepLimit.WAKE_PASSED, expired.plans.first().limit)
        assertNull(expired.bedtime)
    }

    @Test
    fun allSleepingUsesRemainingTimeAndCompletedPauseMovesWake() {
        val nights = history.map { it.copy(kind = Kind.NIGHT) }
        val first = nap(misha, "12:30").copy(kind = Kind.NIGHT, pauses = listOf(Pause(at("12:45"), at("12:55"))))
        val f = twins.copy(events = nights + first + nap(sasha, "13:00").copy(kind = Kind.NIGHT))
        val p = f.plan()
        assertEquals(2, p.sleeping)
        assertNull(p.bedtime)
        assertEquals(SleepSpan(at("13:05"), at("13:40")), p.simultaneous)
    }

    @Test
    fun scheduleOverridesNapAndProjectsNightAcrossMidnight() {
        val nights = (1..3).flatMap { day ->
            twins.children.map {
                Event(child = it.id, kind = Kind.NIGHT, start = at("21:00", -day), end = at("06:30", 1 - day))
            }
        }
        val f = twins.copy(events = nights + twins.children.map { nap(it, "18:30", "19:30") })
        val p = f.plan(at("20:55"))
        assertEquals(SleepSpan(at("20:55"), at("21:15")), p.bedtime)
        assertEquals(SleepSpan(at("21:00"), at("06:30", 1)), p.simultaneous)
    }

    @Test
    fun withoutScheduleOnlySimilarTimesSupportPredictionAndPastWindowsExpire() {
        val f = twins.copy(children = twins.children.map { it.copy(bedtime = "", rise = "") }, events = history + morning)
        assertNotNull(f.plan().simultaneous)
        val expired = f.plan(at("13:45"))
        assertEquals(SleepLimit.ONSET_PASSED, expired.plans.first().limit)
        assertNull(expired.bedtime)
        val earlier = f.copy(events = morning + history.map { it.copy(start = it.start - 21600, end = it.end!! - 21600) })
        assertNull(earlier.plan().simultaneous)
    }

    @Test
    fun tripleOverlapClipsAtReportBoundaryAndSplitsAtEveryPause() {
        val f = three.copy(boundary = "06:00", events = listOf(
            nap(lena, "05:10"),
            nap(misha, "05:00").copy(kind = Kind.NIGHT,
                pauses = listOf(Pause(at("05:30"), at("05:35")), Pause(at("05:50")))),
            nap(sasha, "05:05", "06:10").copy(kind = Kind.NIGHT,
                pauses = listOf(Pause(at("05:20"), at("05:25")))),
            nap(sasha, "05:25", "05:30").copy(kind = Kind.FEED),
        ))
        val shared = assertNotNull(f.sharedSleep(date, at("06:15")))
        assertEquals(listOf(
            SleepSpan(at("05:10"), at("05:20")), SleepSpan(at("05:25"), at("05:30")),
            SleepSpan(at("05:35"), at("05:50")),
        ), shared.spans)
        assertEquals(1800L, shared.total)
        assertEquals(0L, f.sharedSleep(date.shift(1), at("06:15"))?.total)
    }

    @Test
    fun overlapIsLimitedToNowAndSplitBetweenDays() {
        val f = twins.copy(events = twins.children.map { nap(it, "17:15") })
        val now = at("18:20")
        assertEquals(2700L, f.sharedSleep(date, now)?.total)
        assertEquals(1200L, f.sharedSleep(date.shift(1), now)?.total)
    }

    @Test
    fun missingDiaryDiffersFromNoOverlapAndSingleProfileHasNoComparison() {
        val f = twins.copy(events = listOf(nap(misha, "12:00", "12:30"), nap(sasha, "12:30", "13:00")))
        val now = at("14:00")
        assertEquals(SharedSleep(emptyList(), emptyList()), f.sharedSleep(date, now))
        assertEquals(listOf(lena), three.copy(events = f.events).sharedSleep(date, now)?.missing)
        val single = twins.copy(children = listOf(misha))
        assertNull(single.sharedSleep(date, now))
        assertNull(single.familyPlan(now, emptyMap()))
    }

    @Test
    fun repeatedHourCountsTwiceOnAutumnClockChange() {
        val day = LocalDate(2026, 10, 25)
        val f = twins.copy(zoneId = "Europe/Berlin")
        val start = day.at("01:30", f.zone)
        val end = day.at("03:30", f.zone)
        val sleeping = f.copy(events = f.children.map {
            Event(child = it.id, kind = Kind.NIGHT, start = start, end = end)
        })
        assertEquals(10800L, sleeping.sharedSleep(day, end)?.total)
    }

    @Test
    fun forecastsWithinTheSameDisplayedMinuteDoNotProduceZeroLengthWindow() {
        val late = nap(sasha, "11:05", "11:55")
        val first = morning.first()
        val f = twins.copy(events = listOf(first.copy(end = at("11:25") + 30), late))
        assertNull(f.plan().bedtime)
    }
}
