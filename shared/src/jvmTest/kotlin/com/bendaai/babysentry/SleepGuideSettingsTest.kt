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
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.Alerts
import com.bendaai.babysentry.navigation.Model
import com.bendaai.babysentry.ui.components.Night
import com.bendaai.babysentry.ui.settings.SleepGuideSettings
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class SleepGuideSettingsTest : RussianLocaleTest() {
    private fun SemanticsNode.descendants(): List<SemanticsNode> =
        listOf(this) + children.flatMap { it.descendants() }

    @Test
    fun compareWithoutChangingGuideThenSelectAndReload() {
        Database(":memory:").use { db ->
            val model = Model(db, object : Alerts {})
            val birth = model.family.today(model.now).minus(6, DateTimeUnit.MONTH)
            val child = Child(name = "Миша", birth = birth.toString(), slot = 0)
            assertTrue(model.save { it.copy(children = listOf(child)) })
            val scene = ImageComposeScene(390, 1230) {
                MaterialTheme(colorScheme = Night) {
                    Surface(color = Night.background) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            SleepGuideSettings(model)
                        }
                    }
                }
            }

            fun nodes(): List<SemanticsNode> {
                repeat(4) { scene.render().close() }
                return scene.semanticsOwners.single().rootSemanticsNode.descendants()
            }

            fun SemanticsNode.labels() =
                config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

            fun tap(label: String) {
                val node =
                    nodes().single { SemanticsActions.OnClick in it.config && label in it.labels() }
                assertTrue(node.config[SemanticsActions.OnClick].action!!.invoke())
            }

            fun checkYear(start: Int) {
                val labels = nodes().flatMap { it.labels() }
                for (age in 0..35) assertEquals(
                    age in start..start + 11,
                    Strings.ageMonths(age) in labels
                )
            }

            fun checkMonth(month: Int, vararg values: String) {
                val age = Strings.ageMonths(month)
                val row = nodes().single { age in it.labels() }
                assertEquals(listOf(age) + values, row.labels())
            }

            try {
                tap("Сравнить по месяцам")
                checkYear(0)
                checkMonth(0, "14–17 ч", "≈ 8 ч", "8–9 ч", "—")
                checkMonth(5, "12–16 ч", "4–5 ч", "9–10 ч", "≈ 4")
                tap(Strings.sleepCompareTotals)
                val labels = nodes().flatMap { it.labels() }
                assertEquals(4, labels.count { it == "—" })
                assertEquals(8, labels.count { it == "12–15 ч" })
                tap("12–23 мес.")
                tap(Strings.sleepAllMetrics)
                checkYear(12)
                checkMonth(12, "11–14 ч", "≈ 3 ч", "≈ 11 ч", "1–2")
                checkMonth(18, "11–14 ч", "≈ 150 мин", "≈ 11 ч", "≈ 1")
                tap("24–35 мес.")
                checkYear(24)
                checkMonth(24, "11–14 ч", "≈ 2 ч", "≈ 11 ч", "≈ 1")
                checkMonth(35, "11–14 ч", "≈ 1 ч", "11–12 ч", "≈ 1")
                assertEquals(SleepGuide.WHO, db.load().sleepGuide)
                tap("0–11 мес.")
                tap("NSF")
                assertEquals(SleepGuide.NSF, db.load().sleepGuide)
                checkMonth(6, "12–15 ч", "≈ 4 ч", "≈ 10 ч", "≈ 3")
                val dir = File("build/reports/ux").apply { mkdirs() }
                scene.render(System.nanoTime() + 500_000_000L).use {
                    File(dir, "sleep-guides.png").writeBytes(assertNotNull(it.encodeToData()).bytes)
                }
                tap("AASM")
                checkMonth(2, "—", "≈ 7 ч", "8–9 ч", "≈ 4")
                assertEquals(SleepGuide.AASM, Model(db, object : Alerts {}).family.sleepGuide)
                tap(Strings.hideLabel)
                assertFalse(nodes().any { "0 мес." in it.labels() })
            } finally {
                scene.close()
            }
        }
    }
}
