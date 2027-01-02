package com.bendaai.babysentry

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import com.bendaai.babysentry.ui.settings.QuickTimeSettings
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class QuickTimeSettingsTest : RussianLocaleTest() {
    private fun SemanticsNode.descendants(): List<SemanticsNode> =
        listOf(this) + children.flatMap { it.descendants() }

    @Test
    fun manageQuickTimesAndReloadSavedChoices() {
        Database(":memory:").use { db ->
            val m = Model(db, object : Alerts {})
            val child = Child(name = "Миша", birth = "2024-01-01", slot = 0)
            assertTrue(m.save { it.copy(children = listOf(child)) })
            val now = m.family.today(m.now).at("13:07", m.family.zone)
            val scene = ImageComposeScene(360, 840) {
                MaterialTheme(colorScheme = Night) {
                    Surface(color = Night.background) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                            QuickTimeSettings(m)
                        }
                    }
                }
            }
            fun nodes(): List<SemanticsNode> {
                m.now = now
                repeat(4) { scene.render().close() }
                return scene.semanticsOwners.single().rootSemanticsNode.descendants()
            }
            fun button(label: String) = nodes().single { node ->
                SemanticsActions.OnClick in node.config && (
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                        label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                    )
            }
            fun tap(label: String) {
                assertTrue(button(label).config[SemanticsActions.OnClick].action!!.invoke())
            }
            fun enter(value: String) {
                val field = nodes().single { SemanticsActions.SetText in it.config }
                assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(value)))
            }
            fun capture(name: String) {
                nodes()
                val dir = File("build/reports/ux").apply { mkdirs() }
                scene.render(System.nanoTime() + 500_000_000L).use {
                    File(dir, "$name.png").writeBytes(assertNotNull(it.encodeToData()).bytes)
                }
            }
            try {
                tap("Добавить интервал")
                enter("10")
                assertTrue(SemanticsProperties.Disabled in button("Сохранить").config)
                enter("45")
                tap("Сохранить")
                tap("13:00 · 10 мин")
                capture("quick-intervals")
                tap("Изменить · 12:25 · 45 мин")
                enter("7")
                capture("quick-interval-edit")
                tap("Сохранить")
                tap("Удалить · 13:05 · 5 мин")
                tap("Добавить интервал")
                enter("25")
                tap("Отмена")
                val saved = Model(db, object : Alerts {}).family
                assertEquals(listOf(7, 15, 20, 25, 30), saved.intervals)
                assertEquals(listOf(10), saved.disabledIntervals)
                assertEquals("13:00", saved.quickTimes(now)[1].hm(saved.zone))
            } finally {
                scene.close()
            }
        }
    }
}
