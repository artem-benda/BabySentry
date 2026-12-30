package com.bendaai.babysentry

import com.bendaai.babysentry.domain.sleep.*
import kotlinx.datetime.LocalDate
import kotlin.test.*

class FamilyJournalTest : RussianLocaleTest() {
    private val date = LocalDate(2026, 12, 12)
    private val a = Child(
        name = "Миша", slot = 0, birth = "2026-01-01", awake = 120, adaptive = false,
        bedtime = "20:30", rise = "07:00"
    )
    private val b = a.copy(id = uid(), name = "Саша", slot = 1)
    private val f = Family(zoneId = "Europe/Moscow", children = listOf(a, b))
    private fun at(time: String, day: Int = 0) = date.shift(day).at(time, f.zone)
    private fun event(kind: Kind, time: String, day: Int = 0) =
        Event(child = a.id, kind = kind, start = at(time, day))

    @Test
    fun planUsesActualWakeAndRecalculatesAfterActiveNapWithoutSavingPredictions() {
        val history = (1..4).map { event(Kind.DAY, "09:00", -it).copy(end = at("09:55", -it)) }
        val night = event(Kind.NIGHT, "20:30", -1).copy(end = at("07:15"))
        val family = f.copy(events = history + night)
        fun naps(f: Family, now: Long) =
            f.dayPlan(now).filter { !it.actual && it.child == a && "Дневной" in it.label }
        assertEquals(at("09:15"), naps(family, at("08:00")).first().time)
        val active = event(Kind.DAY, "09:40")
        val sleeping = family.change(listOf(active), at("10:00"))
        assertEquals(at("12:35"), naps(sleeping, at("10:00")).first().time)
        val awake = sleeping.change(listOf(active.copy(end = at("10:10"))), at("10:10"))
        assertEquals(at("12:10"), naps(awake, at("10:10")).first().time)
        assertEquals(6, awake.events.size)
        assertTrue(awake.dayPlan(at("10:10")).all { f.today(it.time) == date })
    }

    @Test
    fun routineWalkAndMilkFeedUseOnlyOwnHistory() {
        val history = (1..3).map { event(Kind.ACTIVITY, "16:00", -it).copy(title = "Прогулка") }
        val feeds = listOf("07:00", "09:00", "11:00", "13:00").map {
            event(
                Kind.FEED,
                it
            ).copy(food = Food.MILK)
        }
        val plan = f.copy(events = history + feeds).dayPlan(at("13:15")).filterNot { it.actual }
        assertTrue(plan.any { it.label == "Прогулка" && it.time == at("16:00") })
        assertTrue(plan.any { it.label == "Кормление" && it.time == at("15:00") })
        assertTrue(plan.filter { it.child == b }.all { it.label == "Ночной сон" })
    }

    @Test
    fun productHistoryOrdersFirstTasteAndSkipsDrinks() {
        val first = event(Kind.FEED, "10:00", -1).copy(
            food = Food.PUREE,
            title = "Тыква",
            amount = 5.0,
            unit = "г"
        )
        val repeat =
            first.copy(id = uid(), title = " тыква ", start = at("10:10"), food = Food.MEAL)
        val drink = first.copy(id = uid(), food = Food.DRINK)
        assertEquals(listOf(first, repeat), listOf(repeat, drink, first).products().single())
    }

    @Test
    fun journalRejectsInvalidMeasurementsAndIncompleteChanges() {
        val growth = event(Kind.GROWTH, "12:00")
        for (weight in listOf(null, 0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException> {
                f.change(
                    listOf(growth.copy(measurements = Measurements(weight, null, null))),
                    at("13:00")
                )
            }
        }
        for (kind in listOf(Kind.DIAPER, Kind.MILESTONE)) {
            assertFailsWith<IllegalArgumentException> {
                f.change(
                    listOf(event(kind, "12:00")),
                    at("13:00")
                )
            }
        }
        val changed =
            f.change(Diaper.entries.map { event(Kind.DIAPER, "12:00").copy(diaper = it) } +
                    growth.copy(measurements = Measurements(null, 71.5, null)), at("13:00"))
        assertEquals(5, changed.events.size)
    }

    @Test
    fun widgetOptInAndStaleActionProtection() {
        val now = at("10:00")
        assertTrue(f.quickChildren(now).isEmpty())
        val allowed = f.copy(widgets = true)
        val button = allowed.quickChildren(now).first()
        val asleep = allowed.quickChange(button.id, button.token, button.action, now)
        assertEquals(Kind.DAY, asleep.active(a)?.kind)
        assertEquals(asleep, asleep.quickChange(button.id, button.token, "day", now + 30))
        val stop = asleep.quickChildren(now + 1800).first()
        val awake = asleep.quickChange(a.id, stop.token, stop.action, now + 1800)
        assertEquals(now + 1800, awake.last(a))
        assertEquals(awake, awake.quickChange(button.id, button.token, "day", now + 1900))
        assertNull(awake.last(b))
    }

    @Test
    fun planRecognizesNightWithoutScheduleAndAvoidsNapAcrossBedtime() {
        val nights = (1..4).map { event(Kind.NIGHT, "20:30", -it).copy(end = at("07:00", 1 - it)) }
        val nap = event(Kind.DAY, "17:15").copy(end = at("18:30"))
        val manual = a.copy(bedtime = "", rise = "")
        val plan = f.copy(children = listOf(manual), events = nights + nap).dayPlan(at("19:00"))
        assertEquals("Ночной сон", plan.single { !it.actual }.label)

        val naps = (1..3).map { event(Kind.DAY, "16:30", -it).copy(end = at("17:30", -it)) }
        val scheduled = f.copy(children = listOf(a), events = naps + nap.copy(end = at("18:00")))
        val evening = scheduled.dayPlan(at("19:00")).single { !it.actual }
        assertEquals(at("20:30"), evening.time)
        assertEquals("Ночной сон", evening.label)
    }

    @Test
    fun widgetChoosesTypeAtTapTimeAndRejectsActionsAfterOptOutOrCorrection() {
        val family = f.copy(widgets = true)
        val button = family.quickChildren(at("19:30")).first()
        val sleeping = family.quickChange(a.id, button.token, button.action, at("21:00"))
        val sleep = assertNotNull(sleeping.active(a))
        assertEquals(Kind.NIGHT, sleep.kind)
        val stop = sleeping.quickChildren(at("21:10")).first()
        val edited = sleeping.change(listOf(sleep.copy(start = at("21:05"))), at("21:12"))
        for (state in listOf(edited, sleeping.copy(widgets = false))) {
            assertEquals(state, state.quickChange(a.id, stop.token, stop.action, at("21:15")))
        }
    }

    @Test
    fun widgetResumesPausedNightAndExcludesPauseInTimer() {
        val night = event(Kind.NIGHT, "21:00", -1).copy(pauses = listOf(Pause(at("01:00"))))
        val family = f.copy(events = listOf(night), widgets = true)
        val button = family.quickChildren(at("01:02")).first()
        assertEquals("resume", button.action)
        val resumed = family.quickChange(a.id, button.token, button.action, at("01:10"))
        assertEquals(night.start + 600, resumed.quickChildren(at("01:15")).first().since)
    }

    @Test
    fun reportMarksRunningSleepAndProtectsSpreadsheetCells() {
        val child = a.copy(name = "=2+2")
        val sleep = event(Kind.NIGHT, "23:00", -1)
        val activity = event(Kind.ACTIVITY, "00:20").copy(title = " +еда")
        val family = f.copy(children = listOf(child), events = listOf(sleep, activity))
        val report = family.familyReport(date, date, null, Scope.ALL, at("01:00"))
        assertEquals(3600L, report.lines.first().seconds)
        assertTrue("сон продолжается" in report.lines.first().detail)
        assertTrue("до 01:00" in report.title)
        assertTrue("'=2+2" in report.csv())
        assertTrue("' +еда" in report.csv())
    }

    @Test
    fun reportScopesChildrenAndClipsSleepAndPauseAtCalendarBoundary() {
        val night = event(Kind.NIGHT, "22:30", -1).copy(
            end = at("06:00"),
            pauses = listOf(Pause(at("23:55", -1), at("00:15")))
        )
        val feed = event(Kind.FEED, "07:00").copy(
            food = Food.FORMULA,
            amount = 90.0,
            note = "Заметка \"раз\";\nещё"
        )
        val family = f.copy(
            events = listOf(
                feed,
                night,
                feed.copy(id = uid(), child = b.id, note = "секрет")
            )
        )
        val report = family.familyReport(date, date, a.id, Scope.ALL, at("12:00"))
        assertEquals(2, report.lines.size)
        assertEquals(20700L, report.lines.first().seconds)
        assertTrue(report.comparison.last().contains("1 ч 25 мин"))
        assertFalse(report.csv().contains("секрет"))
        assertTrue(report.csv().contains("\"\"раз\"\";\nещё"))
        assertEquals(1, family.familyReport(date, date, null, Scope.SLEEP, at("12:00")).lines.size)
        assertEquals(2, family.familyReport(date, date, null, Scope.FOOD, at("12:00")).lines.size)
    }
}
