package com.bendaai.babysentry

import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.MotionDurationScale
import com.bendaai.babysentry.ui.components.MotionProvider
import com.bendaai.babysentry.ui.components.revealProgress
import kotlinx.coroutines.Dispatchers
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class MotionSceneTest {
    @Test
    fun systemZeroDurationOverridesEnabledPreference() {
        val scale = object : MotionDurationScale {
            override val scaleFactor = 0f
        }
        lateinit var progress: State<Float>
        val scene = ImageComposeScene(32, 32, coroutineContext = Dispatchers.Unconfined + scale) {
            MotionProvider(true) {
                val value = revealProgress(Unit, delay = 200)
                SideEffect { progress = value }
            }
        }
        try {
            scene.render(0L).close()
            assertEquals(1f, progress.value)
        } finally {
            scene.close()
        }
    }

    @Test
    fun clockTicksKeepTheEntranceAndDisablingMotionFinishesIt() {
        var enabled by mutableStateOf(true)
        var tick by mutableIntStateOf(0)
        var page by mutableIntStateOf(0)
        lateinit var progress: State<Float>
        var renderedTick = -1
        val scene = ImageComposeScene(32, 32) {
            MotionProvider(enabled) {
                val value = revealProgress(page, duration = 400, easing = LinearEasing)
                val now = tick
                SideEffect {
                    progress = value
                    renderedTick = now
                }
            }
        }
        fun render(ms: Long) = scene.render(ms * 1_000_000L).close()
        try {
            render(0)
            render(10)
            render(160)
            val entrance = progress
            assertTrue(progress.value in 0.1f..0.6f)
            tick++
            render(250)
            assertEquals(1, renderedTick)
            assertSame(entrance, progress)
            render(600)
            assertEquals(1f, progress.value)
            page++
            render(610)
            assertTrue(progress.value < 1f)
            enabled = false
            render(620)
            assertEquals(1f, progress.value)
            page++
            render(630)
            assertEquals(1f, progress.value)
        } finally {
            scene.close()
        }
    }
}
