package com.bendaai.babysentry

import com.bendaai.babysentry.domain.sleep.*
import kotlin.test.*

class ForecastTest {
    private val child = Child(name = "Миша", birth = "2026-06-20", slot = 0)
    private val nap = Event(child = child.id, kind = Kind.DAY, start = 10000)
    private val family = Family(children = listOf(child))

    @Test
    fun bedtimeUsesProfileEvenWithoutAlerts() {
        assertNull(family.forecast(child))
        val awake = family.copy(events = listOf(nap.copy(end = 12000)))
        assertEquals(SleepWindow(19200, 21000, false), awake.forecast(child))
        assertEquals(SleepWindow(14700, 16500, false), awake.forecast(child.copy(awake = 60)))
    }

    @Test
    fun wakeUsesOnlyMatchingHistoryAndAccountsForPauses() {
        val night = nap.copy(kind = Kind.NIGHT, start = 100000)
        val history = (1L..5L).map {
            Event(child = child.id, kind = Kind.NIGHT, start = it * 15000, end = it * 15000 + it * 1200)
        }
        val unrelated = listOf(nap.copy(end = 12000), night.copy(child = "other", start = 0, end = 1000))
        assertNull(family.copy(events = unrelated + history.take(2) + night).forecast(child))
        val paused = night.copy(pauses = listOf(Pause(100600)))
        assertNull(family.copy(events = history + paused).forecast(child))
        val resumed = night.copy(pauses = listOf(Pause(100600, 101200)))
        val window = family.copy(events = history.reversed() + unrelated + resumed).forecast(child)
        assertEquals(SleepWindow(103000, 105400, true), window)
        assertFalse(assertNotNull(window).pending(105460))
    }
}
