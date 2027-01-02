package com.bendaai.babysentry

import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.ui.components.caption
import kotlinx.datetime.*
import kotlin.test.*

class SharedCommonTest : RussianLocaleTest() {
    private val date = LocalDate.parse("2026-12-20")
    private val a = Child(name = "Миша", birth = "2026-06-20", slot = 0)
    private val b = a.copy(id = uid(), name = "Саша", slot = 1)
    private val f = Family(zoneId = "Europe/Moscow", children = listOf(a,b))
    private fun at(time: String, days: Int = 0) = date.shift(days).at(time,f.zone)
    private fun sleep(start: Long, end: Long? = null, child: Child = a, kind: Kind = Kind.DAY) =
        Event(child = child.id, kind = kind, start = start, end = end)

    @Test
    fun homeKeepsDayTotalsUntilNightSleepIsLogged() {
        val family = f.copy(events = listOf(
            sleep(at("21:00", -1), at("07:00"), kind = Kind.NIGHT),
            sleep(at("12:00"), at("13:00")),
            sleep(at("18:10"), at("18:25")),
        ))
        val now = at("19:00")
        val previous = family.report(a, date, now)
        assertEquals(11 * 3600L, previous.total)
        assertEquals(previous, family.currentReport(a, at("18:00")))
        assertEquals(previous, family.currentReport(a, now))
        assertEquals(date, family.homeReportDate(now))
        assertEquals(date.shift(1), family.reportDate(now))
        assertEquals(900L, family.report(a, date.shift(1), now).day)

        val night = sleep(now, kind = Kind.NIGHT)
        val started = family.change(listOf(night), now)
        assertEquals(date.shift(1), started.currentReport(a, now).date)
        assertEquals(date.shift(1), started.homeReportDate(now))
        assertEquals(600L, started.currentReport(a, at("19:10")).night)
        assertEquals(previous, started.change(listOf(night), now, delete = true).currentReport(a, now))
    }

    @Test
    fun homeUsesEachChildsNightAndTheConfiguredBoundary() {
        val now = at("21:00")
        val family = f.copy(boundary = "19:30", events = listOf(
            sleep(at("18:30"), at("19:30"), kind = Kind.NIGHT),
            sleep(at("18:30"), at("19:00"), b),
            sleep(at("19:30"), at("20:30"), b, Kind.NIGHT),
        ))
        assertEquals(date, family.currentReport(a, now).date)
        assertEquals(date.shift(1), family.currentReport(b, now).date)
        assertEquals(date.shift(1), family.homeReportDate(now))
    }

    @Test
    fun missingNightDoesNotHideTheNextDaysNaps() {
        val family = f.copy(events = listOf(sleep(at("12:00"), at("13:00"))))
        assertEquals(date, family.homeReportDate(at("00:15", 1)))
        val nap = sleep(at("09:00", 1), at("09:45", 1))
        val now = at("10:00", 1)
        assertEquals(2700L, family.change(listOf(nap), now).currentReport(a, now).day)
        assertEquals(date.shift(1), f.homeReportDate(at("18:15")))
    }

    @Test fun currentReportUsesNewWindowAfterSixPm() {
        val family = f.copy(events = listOf(sleep(at("17:30"), kind = Kind.NIGHT)))
        assertEquals(date, family.currentReport(a, at("17:59")).date)
        assertEquals(0L, family.currentReport(a, at("18:00")).total)
        val current = family.currentReport(a, at("18:15"))
        assertEquals(date.shift(1), current.date)
        assertEquals(900L, current.night)
        assertNull(family.currentReport(a.copy(compare = false), at("18:15")).target)
    }

    @Test fun sleepReferenceCaptionsUseHoursMinutesAndCounts() {
        assertEquals("12–16 ч", reference(6, 0)!!.caption(0))
        assertEquals("≈ 4 ч", reference(6, 1)!!.caption(1))
        assertEquals("≈ 10 ч", reference(6, 2)!!.caption(2))
        assertEquals("≈ 150 мин", reference(18, 1)!!.caption(1))
        assertEquals("1–2", reference(12, 3)!!.caption(3))
    }

    @Test fun delayedTwinsAndRecovery() {
        val opened = at("14:20")
        val save = at("14:21")
        val rows = listOf(sleep(opened-600),sleep(opened-300,child=b))
        val s = f.change(rows,save)
        assertEquals(660L,s.active(a)!!.length(save))
        assertEquals(360L,s.active(b)!!.length(save))
        assertFailsWith<IllegalArgumentException> { f.copy(events=listOf(rows[1].copy(id=uid()))).change(rows,save) }
        assertEquals(date.shift(-1), f.today(at("00:07")-600))
    }

    @Test fun pausedNightAndTwoNaps() {
        val night = sleep(at("21:00",-1),at("07:00"),kind=Kind.NIGHT)
            .copy(pauses=listOf(Pause(at("01:00"),at("01:30"))))
        val now = at("19:00")
        val s = f.change(listOf(night,sleep(at("09:00"),at("10:30")),sleep(at("14:00"),at("15:30"))),now)
        val r = s.copy(confirmed=setOf(f.key(a,date))).report(a,date,now)
        assertEquals(45000L,r.total)
        assertEquals(34200L,r.night)
        assertEquals(2,r.count)
        assertTrue(r.within)
        assertFails { s.change(listOf(night.copy(pauses=listOf(Pause(at("08:00"))))),now) }
    }

    @Test fun splitAtBoundary() {
        val now = at("19:00")
        val s = f.change(listOf(sleep(at("17:40"),at("18:10"))),now)
        val first = s.report(a,date,now)
        val second = s.report(a,date.shift(1),now)
        assertEquals(1200L,first.day)
        assertEquals(600L,second.day)
        assertEquals(1,first.count)
        assertEquals(0,second.count)
    }

    @Test fun debtAndInvalidation() {
        val now = at("19:00")
        val rows = listOf(660,690,840).mapIndexed { i,m ->
            val t = at("20:00",i-3)
            sleep(t,t+m*60)
        }
        val s = f.change(rows,now).copy(confirmed=(-2..0).map { f.key(a,date.shift(it)) }.toSet())
        assertEquals(5400L,s.debt(a,date,now).sum())
        val changed = s.change(listOf(rows.first().copy(child=b.id)),now)
        assertEquals(listOf(0L,1800L),changed.debt(a,date,now))
        assertTrue(changed.debt(b,date,now).isEmpty())
    }

    @Test fun dstAndCalendarAge() {
        val short = LocalDate.parse("2026-03-29")
        val c = a.copy(birth="2025-12-31")
        assertEquals(2,c.age(LocalDate.parse("2026-02-28")))
        val berlin = f.copy(zoneId="Europe/Berlin",confirmed=setOf(f.key(c,short)))
        assertFalse(berlin.report(c,short,at("20:00")).evaluated)
        assertEquals(840,reference(3,0)?.low)
        assertEquals(720,reference(4,0)?.low)
        assertNull(reference(36,0))
        assertNull(reference(36, 1))
    }

    @Test fun feedingChoices() {
        assertEquals(listOf(Food.FORMULA),a.copy(diet=Diet.FORMULA).foods())
        assertTrue(Food.PUREE in b.copy(diet=Diet.BREAST,solid=true).foods())
    }

    @Test fun groupingAndCancellation() {
        val children = f.children.map { it.copy(bedtime="20:00",rise="07:00",awake=120,prepare=15,reminders=true) }
        val now = at("10:15")
        val s = f.copy(children=children).change(children.map { sleep(at("09:00"),at("10:00"),it) },now)
        assertEquals(at("11:45"),s.schedule(now).single().at)
        assertEquals(2,s.schedule(now).single().ids.size)
        assertEquals(listOf(b.id),s.change(listOf(sleep(now)),now).schedule(now).single().ids)
    }

    @Test fun exactBoundariesAndMissingConfirmation() {
        val now = at("19:00")
        for (hours in listOf(12,16)) {
            val t = at("19:00",-1)
            val s = f.change(listOf(sleep(t,t+hours*3600)),now)
            assertFalse(s.report(a,date,now).evaluated)
            val ok = s.copy(confirmed=setOf(f.key(a,date)))
            assertTrue(ok.report(a,date,now).within)
            assertFalse(ok.report(a.copy(compare=false),date,now).evaluated)
        }
    }

    @Test fun snoozeAndReschedule() {
        val c = a.copy(reminders=true,bedtime="20:00",rise="07:00",awake=120)
        val now = at("14:00")
        val s = f.copy(children=listOf(c),snoozed=mapOf(c.id to now+600))
        assertEquals(now+600,s.schedule(now).single().at)
        assertTrue(s.change(listOf(sleep(now)),now).schedule(now).isEmpty())
    }

    @Test fun pauseAndFeedingCanOverlapNight() {
        val now = at("03:00")
        val p = Pause(at("01:00"))
        val night = sleep(at("22:00",-1),kind=Kind.NIGHT).copy(pauses=listOf(p))
        val feed = Event(child=a.id,kind=Kind.FEED,start=at("01:30"),food=Food.FORMULA,amount=80.0)
        val s = f.change(listOf(night,feed),now)
        assertEquals(10800L,s.report(a,date,now).night)
        assertFails { s.change(listOf(sleep(at("02:00"))),now) }
        assertFails { s.change(listOf(feed.copy(amount=-1.0)),now) }
    }
}
