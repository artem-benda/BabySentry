package com.bendaai.babysentry

import com.bendaai.babysentry.domain.sleep.*
import kotlinx.datetime.LocalDate
import kotlin.test.*

class FeedingTest : RussianLocaleTest() {
    private val date = LocalDate(2026, 12, 12)
    private val a = Child(name = "Миша", birth = "2026-03-01", slot = 0)
    private val b = a.copy(id = uid(), name = "Лена", slot = 1)
    private val f = Family(zoneId = "Europe/Moscow", children = listOf(a, b))
    private fun at(time: String, days: Int = 0) = date.shift(days).at(time, f.zone)
    private fun bottle(start: Long, ml: Double?, type: Food = Food.FORMULA) =
        Event(child = a.id, kind = Kind.FEED, start = start, food = type, amount = ml)

    @Test
    fun bothSidesAndPausesBecomeOneFeedWithoutTouchingOtherTimers() {
        val start = at("11:00")
        val first = NursingTimer(start, BreastSide.LEFT)
            .change(BreastSide.RIGHT, start + 75)
            .change(null, start + 95)
        assertEquals(95L, first.reading(start + 300).total)
        val resumed = first.change(BreastSide.LEFT, start + 300)
        val second = NursingTimer(start, BreastSide.RIGHT)
        val running = f.copy(children = listOf(a.copy(nursing = resumed), b.copy(nursing = second)))
        val saved = running.finishFeed(a.id, start + 320)
        val event = saved.events.single()
        assertEquals(115L, event.length(start + 500))
        assertEquals(NursingTime(95, 20, BreastSide.LEFT), event.nursing)
        assertEquals("Обе", event.side)
        assertEquals("Левая", event.lastSide)
        assertEquals(1, event.favorite().minutes)
        assertNull(saved.children.first().nursing)
        assertEquals(second, saved.children.last().nursing)
        assertFailsWith<IllegalArgumentException> { saved.finishFeed(a.id, start + 400) }
    }

    @Test
    fun finishingPausedTimerKeepsLastSideWithActualTimeAndSeconds() {
        val start = at("12:00")
        val timer = NursingTimer(start, BreastSide.RIGHT)
        assertFailsWith<IllegalArgumentException> { timer.finish(a.id, start) }
        val switched = timer.change(BreastSide.LEFT, start + 18).change(null, start + 18)
        val saved = switched.finish(a.id, start + 120)
        assertEquals("Правая", saved.lastSide)
        assertEquals(18L, saved.length(start + 120))
        assertEquals("Правая", saved.side)
        f.change(listOf(saved), start + 120)
    }

    @Test
    fun reportSeparatesVolumesAndSkipsFoodsAndSibling() {
        val prior = bottle(at("23:45", -1), 80.0)
        val rows = listOf(
            bottle(at("00:15"), 50.5),
            bottle(at("00:45"), 200.0, Food.DRINK).copy(title = "Вода"),
            bottle(at("01:00"), 160.0).copy(child = b.id),
            bottle(at("02:15"), 40.0, Food.MILK),
            bottle(at("04:15"), null),
            bottle(at("05:15"), 12.0, Food.PUREE).copy(unit = "г", title = "Яблоко"),
            bottle(at("00:00", 1), 150.0),
        )
        val report = f.copy(events = rows.reversed()).feedReport(a, date, 1, prior)
        assertEquals(3, report.total.rows.size)
        assertEquals(1, report.total.missing)
        assertEquals(50.5, report.total.formula)
        assertEquals(40.0, report.total.milk)
        assertEquals(listOf(1800L, 7200L, 7200L), report.total.rows.map { it.gap })
        assertEquals(5400L, report.total.averageGap)
    }

    @Test
    fun overnightNursingBelongsToStartDateOnlyAndMissingDaysStayEmpty() {
        val event = NursingTimer(at("23:55", -1), BreastSide.LEFT).finish(a.id, at("00:15"))
        val family = f.copy(events = listOf(event))
        for (days in listOf(7, 30)) {
            val report = family.feedReport(a, date, days, null)
            assertEquals(days, report.days.size)
            assertEquals(1200L, report.total.nursing)
            assertEquals(1200L, report.days.getValue(date.shift(-1)).nursing)
            assertNull(report.total.averageGap)
            assertTrue(report.days.getValue(date).rows.isEmpty())
        }
        assertTrue(family.feedReport(a, date, 1, null).total.rows.isEmpty())
    }

    @Test
    fun reminderIsOptInAndIgnoresSolidFoodAndExpiredTriggers() {
        val feeds = listOf(
            bottle(at("12:00"), 100.0), bottle(at("10:30"), 50.0),
            bottle(at("12:45"), 10.0, Food.MEAL).copy(title = "Обед")
        )
        val family = f.copy(events = feeds)
        assertTrue(family.schedule(at("13:00")).isEmpty())
        val enabled = family.updateChild(a.id) { it.copy(feedInterval = 90) }
        assertEquals(
            listOf(Reminder(at("13:30"), listOf(a.id), a.name, feeding = true)),
            enabled.schedule(at("13:00"))
        )
        assertTrue(enabled.schedule(at("13:30")).isEmpty())
        assertFailsWith<IllegalArgumentException> {
            enabled.updateChild(a.id) { it.copy(feedInterval = 0) }.validate(at("13:00"))
        }
    }

    @Test
    fun nursingSuspendsPreviousReminderAndCompletionReschedulesFromStart() {
        val active = f.copy(events = listOf(bottle(at("12:00"), 50.0))).updateChild(a.id) {
            it.copy(feedInterval = 120, nursing = NursingTimer(at("13:40"), BreastSide.LEFT))
        }
        assertTrue(active.schedule(at("13:45")).isEmpty())
        val finished = active.finishFeed(a.id, at("13:55"))
        assertEquals(at("15:40"), finished.schedule(at("13:55")).single().at)
        val deleted = finished.change(listOf(finished.events.last()), at("13:55"), delete = true)
        assertEquals(at("14:00"), deleted.schedule(at("13:55")).single().at)
    }

    @Test
    fun concurrentSleepAndFeedingRemindersRemainDistinctForTriplets() {
        val children = (0..2).map { slot ->
            a.copy(
                id = uid(), slot = slot, name = "Ребёнок $slot", bedtime = "21:00", rise = "07:00",
                reminders = true, adaptive = false, awake = 120 + slot, feedInterval = 120 + slot
            )
        }
        val events = children.flatMap {
            listOf(
                bottle(at("10:00"), 90.0).copy(child = it.id),
                Event(child = it.id, kind = Kind.DAY, start = at("09:00"), end = at("10:00"))
            )
        }
        val planned = f.copy(children = children, events = events).schedule(at("11:00"))
        assertEquals(6, planned.size)
        assertEquals(3, planned.count { it.feeding })
        assertEquals(
            planned.filter { it.feeding }.map { it.at },
            planned.filterNot { it.feeding }.map { it.at })
    }
}
