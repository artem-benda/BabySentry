package com.bendaai.babysentry

import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.ui.components.*
import com.bendaai.babysentry.ui.feeding.frequentVolumes
import com.bendaai.babysentry.ui.today.recommendation
import kotlinx.datetime.LocalDate
import kotlin.test.*

class UsabilityTest : RussianLocaleTest() {
    @Test
    fun historicalButtonsOnlyChangeClockEvenIfPresetCrossedMidnight() {
        val family = Family(zoneId = "Europe/Moscow")
        val opened = "2026-03-04 00:07".parse(family.zone, "Время")
        val date = LocalDate.parse("2026-01-21")
        assertEquals(family.quickTimes(opened), family.timeOptions(opened, family.today(opened)))
        assertEquals(
            listOf("00:07", "00:05", "00:00", "23:55", "23:50", "23:45", "23:40").map { "$date $it" },
            family.timeOptions(opened, date).map { it.stamp(family.zone) })
    }

    @Test
    fun openWindowTakesPriorityOverLaterPreparationTime() {
        val prediction =
            Prediction(SleepWindow(10000L, 11800L, false), "Профиль", prepareAt = 10900L)
        assertEquals("Можно укладывать", prediction.recommendation(10000L))
        assertEquals("Позже прогноза", prediction.recommendation(12000L))
        assertEquals(
            "Пора готовиться ко сну",
            prediction.copy(prepareAt = 8500L).recommendation(9000L)
        )
    }

    @Test
    fun volumeChoicesRespectMilkTypeFrequencyAndRecency() {
        val feed = Event(child = "a", start = 1L, kind = Kind.FEED, food = Food.MILK)
        val rows = listOf(70.0, 60.0, 80.0, 90.0, 90.0, 0.0).map { feed.copy(amount = it) } +
                feed.copy(food = Food.FORMULA, amount = 100.0)
        assertEquals(listOf(90.0, 70.0, 60.0), rows.frequentVolumes(Food.MILK))
        assertEquals(listOf(100.0), rows.frequentVolumes(Food.FORMULA))
    }
}
