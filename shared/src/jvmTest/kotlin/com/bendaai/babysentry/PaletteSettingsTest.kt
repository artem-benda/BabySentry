package com.bendaai.babysentry

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.Child
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class PaletteSettingsTest : RussianLocaleTest() {
    private fun SemanticsNode.descendants(): List<SemanticsNode> =
        listOf(this) + children.flatMap { it.descendants() }

    @Test
    fun switchPaletteAndBrightnessIndependentlyAndReopenJournal() {
        Database(":memory:").use { db ->
            val alerts = object : Alerts {}
            val model = Model(db, alerts)
            val child = Child(name = "Миша", birth = "2024-01-01", slot = 0)
            assertTrue(model.save { it.copy(children = listOf(child)) })
            model.tab(Page.SETTINGS)
            val scene = ImageComposeScene(390, 944) {
                MotionProvider(false) { FamilyContent(model) }
            }

            fun button(label: String): SemanticsNode {
                repeat(3) { scene.render().close() }
                return scene.semanticsOwners.single().rootSemanticsNode.descendants()
                    .single { node ->
                        SemanticsActions.OnClick in node.config &&
                                node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                                    .any { it.text == label } &&
                                (label == Strings.colorScheme || SemanticsProperties.Selected in node.config)
                    }
            }

            fun tap(label: String) {
                assertTrue(button(label).config[SemanticsActions.OnClick].action!!.invoke())
            }

            fun capture(name: String) {
                val dir = File("build/reports/ux").apply { mkdirs() }
                scene.render().use {
                    File(
                        dir,
                        "$name.png"
                    ).writeBytes(assertNotNull(it.encodeToData()).bytes)
                }
            }
            try {
                tap(Strings.colorScheme)
                assertTrue(button("BabySentry").config[SemanticsProperties.Selected])
                tap("Dracula")
                assertFalse(model.family.light)
                assertTrue(button("Dracula").config[SemanticsProperties.Selected])
                capture("palettes-dark")
                tap(Strings.lightTheme)
                assertTrue(button("Dracula").config[SemanticsProperties.Selected])
                tap("Gruvbox")
                assertTrue(button(Strings.lightTheme).config[SemanticsProperties.Selected])
                capture("palettes-light")
                val saved = Model(db, alerts).family
                assertTrue(saved.light)
                assertEquals(Palette.GRUVBOX, saved.palette)
                tap(Strings.darkTheme)
                assertFalse(model.family.light)
                assertEquals(Palette.GRUVBOX, model.family.palette)
            } finally {
                scene.close()
            }
        }
    }
}
