package com.bendaai.babysentry

import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.ui.components.*
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class EventTimeTest {
    @Test
    fun presetsCrossMidnightInFamilyZone() {
        val zone = TimeZone.of("Europe/Moscow")
        val opened = "2026-01-01 00:15".parse(zone, "Время")
        assertEquals(
            listOf("2026-01-01 00:15", "2026-01-01 00:05", "2025-12-31 23:55", "2025-12-31 23:45"),
            Family(zoneId = zone.id, roundTimes = false).quickTimes(opened).map { it.stamp(zone) },
        )
    }

    @Test
    fun selectedTimesApplyToSleepAndPreserveEarlierPauses() {
        val sleep = Event(child = "a", start = 100, kind = Kind.NIGHT, pauses = listOf(Pause(120, 180)))
        val paused = SleepAction.PAUSE.applyTo(sleep, 300)
        assertEquals(Pause(300), paused.pauses.last())
        val resumed = SleepAction.RESUME.applyTo(paused, 420)
        assertEquals(sleep.pauses + Pause(300, 420), resumed.pauses)
        assertEquals(resumed.copy(end = 600), SleepAction.WAKE.applyTo(resumed, 600))
        assertEquals(sleep.copy(end = 320), SleepAction.FINISH.applyTo(paused, 320))
    }
}
