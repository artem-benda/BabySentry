package com.bendaai.babysentry

import com.bendaai.babysentry.ui.sleepstats.barGrowth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MotionTest {
    @Test
    fun barsStartInOrderAndAlwaysReachTheirExactHeight() {
        for (count in listOf(1, 4, 7, 30)) {
            for (index in 0 until count) {
                val frames = (0..100).map { barGrowth(it / 100f, index, count) }
                assertEquals(0f, frames.first())
                assertEquals(1f, frames.last())
                assertTrue(frames.zipWithNext().all { (a, b) -> a <= b })
            }
            if (count > 1) assertTrue(barGrowth(.25f, 0, count) > barGrowth(.25f, count - 1, count))
        }
    }
}
