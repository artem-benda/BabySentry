package com.bendaai.babysentry

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import com.bendaai.babysentry.ui.components.*
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalComposeUiApi::class)
class MinuteButtonsTest : RussianLocaleTest() {
    private fun SemanticsNode.descendants(): List<SemanticsNode> =
        listOf(this) + children.flatMap { it.descendants() }

    @Test
    fun minuteButtonsStayCenteredWithLargeTextAndValidationErrors() {
        for (scale in listOf(1f, 1.65f)) {
            for (time in listOf("", "13:07", "25:10")) {
                val scene = ImageComposeScene(390, 240, Density(1f, scale)) {
                    MaterialTheme {
                        TemporalField("ЧЧ:ММ", time, TemporalFormat.TIME, onMinuteStep = {}) {}
                    }
                }
                try {
                    scene.render(0L).close()
                    val nodes = scene.semanticsOwners.single().rootSemanticsNode.descendants()
                    val field = nodes.single { SemanticsProperties.EditableText in it.config }
                    // Material adds half a 16 sp label line above the outlined field.
                    val center = field.boundsInRoot.center.y + 4f * scale
                    for (label in listOf("На минуту раньше", "На минуту позже")) {
                        val button = nodes.single {
                            label in it.config.getOrNull(SemanticsProperties.ContentDescription)
                                .orEmpty()
                        }
                        assertEquals(
                            center,
                            button.boundsInRoot.center.y,
                            1f,
                            "$time, $label, $scale"
                        )
                    }
                } finally {
                    scene.close()
                }
            }
        }
    }
}
