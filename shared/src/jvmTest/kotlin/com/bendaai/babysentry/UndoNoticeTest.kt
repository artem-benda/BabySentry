package com.bendaai.babysentry

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.Alerts
import com.bendaai.babysentry.navigation.Model
import com.bendaai.babysentry.ui.components.MotionProvider
import java.io.File
import kotlin.test.*
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalComposeUiApi::class)
class UndoNoticeTest : RussianLocaleTest() {
    private fun SemanticsNode.descendants(): List<SemanticsNode> =
        listOf(this) + children.flatMap { it.descendants() }

    @Test
    fun undoAndDismissTargetTheirOwnCardsWithMotionOff() {
        Database(":memory:").use { db ->
            val m = Model(db, object : Alerts {})
            val a = Child(name = "Миша", birth = "2024-01-01", slot = 0)
            val b = a.copy(id = uid(), name = "Саша", slot = 1)
            assertTrue(m.save { it.copy(children = listOf(a, b), light = true) })
            assertTrue(m.recordDiaper(a.id, Diaper.DRY))
            assertTrue(m.recordDiaper(b.id, Diaper.WET))
            val scene = ImageComposeScene(360, 740) {
                MotionProvider(false) { FamilyContent(m) }
            }
            fun nodes(): List<SemanticsNode> {
                repeat(5) { scene.render().close() }
                return scene.semanticsOwners.single().rootSemanticsNode.descendants()
            }
            try {
                val undo = nodes().filter { node ->
                    SemanticsActions.OnClick in node.config &&
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == Strings.undo }
                }
                assertEquals(2, undo.size)
                assertTrue(undo.first().config[SemanticsActions.OnClick].action!!.invoke())
                assertEquals(b.id, m.undoNotices.single().change.childId)
                val dismiss = nodes().single { node ->
                    Strings.dismissMessage in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                }
                assertTrue(dismiss.config[SemanticsActions.OnClick].action!!.invoke())
                nodes()
                assertTrue(m.undoNotices.isEmpty())
                assertEquals(b.id, db.load().events.single().child)
            } finally {
                scene.close()
            }
        }
    }

    @Test
    fun noticesCountDownIndependentlyAndSlideOutAfterFiveSeconds() {
        Database(":memory:").use { db ->
            val clock = TestTimeSource()
            val m = Model(db, object : Alerts {}, clock)
            val a = Child(name = "Миша", birth = "2024-01-01", slot = 0)
            val b = a.copy(id = uid(), name = "Саша", slot = 1)
            assertTrue(m.save { it.copy(children = listOf(a, b)) })
            val time = m.family.today(m.now).shift(-1).at("09:47", m.family.zone)
            val feed = Event(child = a.id, kind = Kind.FEED, start = time, food = Food.FORMULA, amount = 120.0)
            val diaper = Event(child = b.id, kind = Kind.DIAPER, start = time, diaper = Diaper.WET)
            assertTrue(m.write(feed))
            m.now = time
            val scene = ImageComposeScene(390, 844) {
                MotionProvider(true) { FamilyContent(m) }
            }
            var elapsed = 0L
            fun render(ms: Long, screenshot: String? = null) {
                clock += (ms - elapsed).milliseconds
                elapsed = ms
                repeat(3) { scene.render(ms * 1_000_000L).close() }
                if (screenshot != null) {
                    val dir = File("build/reports/ux").apply { mkdirs() }
                    scene.render(ms * 1_000_000L).use {
                        File(dir, "$screenshot.png").writeBytes(assertNotNull(it.encodeToData()).bytes)
                    }
                }
            }
            fun actions() = scene.semanticsOwners.single().rootSemanticsNode.descendants().filter { node ->
                SemanticsActions.OnClick in node.config &&
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == Strings.undo }
            }
            try {
                render(0)
                render(500)
                render(2000)
                assertTrue(m.write(diaper))
                m.now = time
                render(2000)
                render(2500, "undo-children")
                assertEquals(2, actions().size)
                assertEquals(0.5f, m.undoNotices.first().fraction, 0.001f)
                assertEquals(0.9f, m.undoNotices.last().fraction, 0.001f)
                render(4999)
                assertEquals(2, actions().size)
                render(5000)
                render(5100)
                assertEquals(2, m.undoNotices.size)
                render(5300)
                assertEquals(1, actions().size)
                assertEquals(b.id, m.undoNotices.single().change.childId)
                render(7000)
                render(7300)
                assertTrue(actions().isEmpty())
                assertTrue(m.undoNotices.isEmpty())
                assertEquals(setOf(feed, diaper), db.load().events.toSet())
            } finally {
                scene.close()
            }
        }
    }
}
