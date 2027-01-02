package com.bendaai.babysentry

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import com.bendaai.babysentry.ui.eventeditor.*
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class EventEditorScreenTest : RussianLocaleTest() {
    private val child = Child(name = "Миша", birth = "2024-01-01", slot = 0, diet = Diet.FORMULA)

    private fun SemanticsNode.descendants(): List<SemanticsNode> =
        listOf(this) + children.flatMap { it.descendants() }

    private fun ImageComposeScene.nodes(): List<SemanticsNode> {
        repeat(3) { render().close() }
        return semanticsOwners.single().rootSemanticsNode.descendants()
    }

    private fun ImageComposeScene.buttons(label: String) = nodes().filter { node ->
        SemanticsActions.OnClick in node.config &&
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
    }

    private fun ImageComposeScene.tap(label: String) {
        assertTrue(buttons(label).single().config[SemanticsActions.OnClick].action!!.invoke(), label)
    }

    private fun ImageComposeScene.capture(name: String) {
        val dir = File("build/reports/ux").apply { mkdirs() }
        render(System.nanoTime() + 500_000_000L).use {
            File(dir, "$name.png").writeBytes(assertNotNull(it.encodeToData()).bytes)
        }
    }

    private fun scene(m: Model, width: Int = 360, height: Int = 740, font: Float = 1f) =
        ImageComposeScene(width, height, density = Density(1f, font)) {
            MotionProvider(false) {
                MaterialTheme(colorScheme = Night) {
                    Surface(color = Night.background) {
                        Box(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.BottomCenter) {
                            when (val sheet = m.sheet) {
                                is Sheet.PickKind -> EventKindPicker(m, sheet) { m.sheet = null }
                                is Sheet.Editor -> EventEditorScreen(m, sheet) { m.sheet = null }
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }

    @Test
    fun generalAddPicksOneKindAndSavesEveryKindForTheOnlyChild() {
        for (kind in Kind.entries) {
            Database(":memory:").use { db ->
                val m = Model(db, object : Alerts {})
                assertTrue(m.save { it.copy(children = listOf(child)) })
                m.now = m.family.today(m.now).shift(-1).at("14:23", m.family.zone)
                m.addEntry()
                val scene = scene(m)
                try {
                    assertIs<Sheet.PickKind>(m.sheet)
                    scene.nodes()
                    if (kind == Kind.DAY) scene.capture("event-picker")
                    scene.tap(kind.label)
                    assertEquals(kind, assertIs<Sheet.Editor>(m.sheet).kind)
                    val nodes = scene.nodes()
                    assertTrue(nodes.any { node ->
                        SemanticsProperties.Heading in node.config &&
                            node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                                .any { it.text == kind.formTitle(false) }
                    })
                    assertTrue(nodes.none { it.config.getOrNull(SemanticsProperties.Role) == Role.RadioButton })
                    assertTrue(scene.buttons(if (kind == Kind.DAY) Kind.NIGHT.label else Kind.DAY.label).isEmpty())
                    when (kind) {
                        Kind.DIAPER -> scene.tap(Diaper.WET.label)
                        Kind.MILESTONE -> scene.tap(Strings.firstTooth)
                        Kind.ACTIVITY, Kind.GROWTH, Kind.FEED -> {
                            val value = when (kind) {
                                Kind.ACTIVITY -> "Прогулка"
                                Kind.GROWTH -> "8,5"
                                else -> "120"
                            }
                            val field = nodes.first { SemanticsActions.SetText in it.config }
                            assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(value)))
                        }
                        else -> Unit
                    }
                    scene.tap("14:05")
                    scene.nodes()
                    scene.capture("event-${kind.name.lowercase()}")
                    scene.tap(Strings.save)
                    assertNull(m.error)
                    assertNull(m.sheet)
                    val event = db.journal(child.id, listOf(kind)).single()
                    assertEquals("14:05", event.start.hm(m.family.zone))
                    when (kind) {
                        Kind.GROWTH -> assertEquals(8.5, event.measurements?.weight)
                        Kind.ACTIVITY -> assertEquals("Прогулка", event.title)
                        Kind.DIAPER -> assertEquals(Diaper.WET, event.diaper)
                        Kind.MILESTONE -> assertEquals(Strings.firstTooth, event.title)
                        Kind.FEED -> assertEquals(120.0, event.amount)
                        else -> assertTrue(event.sleep && event.end == null)
                    }
                } finally {
                    scene.close()
                }
            }
        }
    }

    @Test
    fun pickerKeepsDiaryContextAndSleepShortcutOffersOnlySleepKinds() {
        Database(":memory:").use { db ->
            val m = Model(db, object : Alerts {})
            assertTrue(m.save { it.copy(children = listOf(child)) })
            m.tab(Page.DIARY)
            m.diaryDate = m.diaryDate.shift(-2)
            m.filter = child.id
            m.addEntry()
            val scene = scene(m)
            try {
                scene.tap(Kind.ACTIVITY.label)
                assertEquals(Sheet.Editor(null, child.id, Kind.ACTIVITY, m.diaryDate), m.sheet)
                m.tab(Page.TODAY)
                m.sheet = Sheet.PickKind(sleepChild = child.id)
                assertTrue(scene.buttons(Kind.FEED.label).isEmpty())
                assertEquals(1, scene.buttons(Kind.DAY.label).size)
                scene.tap(Kind.NIGHT.label)
                val editor = assertIs<Sheet.Editor>(m.sheet)
                assertEquals(Kind.NIGHT, editor.kind)
                assertEquals(child.id, editor.child)
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun favoritesPrecedeUniqueRecentSuggestionsAndApplyOnlyToTheSelectedChild() {
        Database(":memory:").use { db ->
            val m = Model(db, object : Alerts {})
            val now = m.family.today(m.now).shift(-1).at("14:23", m.family.zone)
            val feeds = listOf(120.0, 100.0, 90.0, 100.0).mapIndexed { i, ml ->
                Event(child = child.id, kind = Kind.FEED, food = Food.FORMULA, amount = ml, start = now - 60L * (i + 1))
            }
            val first = child.copy(favorites = listOf(feeds.first().favorite()))
            val second = Child(name = "Саша", birth = child.birth, slot = 1)
            assertTrue(m.save { it.copy(children = listOf(first, second), events = feeds) })
            m.now = now
            m.edit(child = first.id, kind = Kind.FEED)
            val scene = scene(m, 390, 750)
            try {
                fun presets() = scene.nodes().mapNotNull { node ->
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
                        ?.takeIf { it.startsWith("Избранное ·") || it.startsWith("Недавнее ·") }
                }
                assertEquals(
                    listOf("Избранное · Смесь · 120 мл", "Недавнее · Смесь · 100 мл", "Недавнее · Смесь · 90 мл"),
                    presets()
                )
                val controls = scene.nodes()
                val food = controls.single { it.config.getOrNull(SemanticsProperties.Role) == Role.DropdownList }
                val amount = controls.first { SemanticsActions.SetText in it.config }
                assertTrue(food.boundsInRoot.right < amount.boundsInRoot.left)
                assertTrue(controls.any { SemanticsProperties.HorizontalScrollAxisRange in it.config })
                scene.capture("event-feeding")
                scene.tap("Саша")
                assertTrue(presets().isEmpty())
                scene.tap("Миша")
                scene.tap("Смесь · 100 мл")
                scene.tap(Strings.save)
                assertEquals(100.0, db.journal(child.id, listOf(Kind.FEED)).first().amount)
                assertTrue(db.journal(second.id, listOf(Kind.FEED)).isEmpty())
            } finally {
                scene.close()
            }
            m.edit(child = first.id, kind = Kind.FEED)
            val compact = scene(m, 320, 420, 1.5f)
            try {
                val save = compact.buttons(Strings.save).single().boundsInRoot
                assertTrue(save.height >= 48 && save.bottom <= 420)
                compact.capture("event-compact")
            } finally {
                compact.close()
            }
        }
    }
}
