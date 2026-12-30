package com.bendaai.babysentry

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.AnnotatedString
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import com.bendaai.babysentry.ui.feeding.FeedingScreen
import com.bendaai.babysentry.ui.eventeditor.EventEditorScreen
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class FeedingScreenTest : RussianLocaleTest() {
    private val child = Child(name = "Миша", birth = "2024-01-01", slot = 0)
    private val sibling = child.copy(id = uid(), name = "Саша", slot = 1)

    @Test
    fun restartKeepsRunningTimerAndHistoryOutsideRecentRange() {
        val file = File.createTempFile("feeding", ".db")
        val now = timestamp()
        val timer = NursingTimer(now - 720, BreastSide.LEFT).change(BreastSide.RIGHT, now - 240)
        val old = NursingTimer(now - 70 * 86400, BreastSide.RIGHT)
            .finish(child.id, now - 70 * 86400 + 45)
        val history = (1..10).map {
            Event(
                child = child.id,
                kind = Kind.FEED,
                food = Food.MILK,
                amount = 80.0,
                start = now - it * 86400
            )
        }
        val original = Database(file.path)
        try {
            val f = original.load()
            original.save(
                f,
                f.copy(children = listOf(child.copy(nursing = timer)), events = history + old),
                now
            )
        } finally {
            original.close()
        }
        val reopened = Database(file.path)
        try {
            val m = Model(reopened, object : Alerts {})
            assertEquals(timer, m.family.children.single().nursing)
            assertEquals(old, m.family.latestFeed(child, true))
            assertEquals(history.first(), m.family.latestFeed(child))
            assertTrue(m.save { it.finishFeed(child.id, m.now) })
            val saved = assertNotNull(m.family.latestFeed(child, true))
            assertEquals(480L, saved.nursing?.left)
            assertEquals("Правая", saved.lastSide)
            assertNull(reopened.load().children.single().nursing)
            m.feedDate = m.family.today(old.start)
            assertEquals(45L, m.feedReport(child).total.nursing)
            m.feedDate = m.family.today(now)
            m.feedDays = 30
            assertEquals(11, m.feedReport(child).total.rows.size)
            assertEquals(
                history.last().start - old.start,
                m.feedReport(child).total.rows.first().gap
            )
        } finally {
            reopened.close()
            file.delete()
        }
    }

    private fun SemanticsNode.descendants(): List<SemanticsNode> =
        listOf(this) + children.flatMap { it.descendants() }

    @Test
    fun switchPauseResumeAndFinishSaveOneEntryForSelectedChild() {
        val db = Database(":memory:")
        val m = Model(db, object : Alerts {})
        val t = timestamp()
        val active = child.copy(nursing = NursingTimer(t - 198, BreastSide.LEFT))
        assertTrue(m.save { it.copy(children = listOf(active, sibling)) })
        m.openFeeding(child.id)
        val scene = ImageComposeScene(390, 1050) {
            MotionProvider(false) {
                MaterialTheme(colorScheme = Night) {
                    Surface(color = Night.background) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            FeedingScreen(m, false)
                        }
                    }
                }
            }
        }

        fun settle() = repeat(4) { scene.render().close() }
        fun tap(label: String) {
            val button =
                scene.semanticsOwners.single().rootSemanticsNode.descendants().single { node ->
                    node.config.contains(SemanticsActions.OnClick) &&
                            node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                                .any { it.text.startsWith(label) }
                }
            scene.sendPointerEvent(PointerEventType.Press, button.boundsInRoot.center)
            scene.sendPointerEvent(PointerEventType.Release, button.boundsInRoot.center)
            settle()
        }
        try {
            settle()
            tap("Правая")
            assertEquals(BreastSide.RIGHT, m.family.children.first().nursing?.side)
            tap("Пауза")
            assertNull(m.family.children.first().nursing?.since)
            tap("Продолжить")
            assertNotNull(m.family.children.first().nursing?.since)
            tap("Завершить")
            assertEquals(child.id, db.load().events.single().child)
            assertNull(m.family.children.first().nursing)
            tap("Саша")
            tap("Левая")
            assertEquals(BreastSide.LEFT, m.family.children.last().nursing?.side)
            m.edit()
            val editor = assertIs<Sheet.Editor>(m.sheet)
            assertEquals(sibling.id, editor.child)
            assertEquals(Kind.FEED, editor.kind)
        } finally {
            scene.close()
            db.close()
        }
    }

    @Test
    fun feedingPermissionAndResponseDoNotDependOnSleepReminders() {
        var requests = 0
        var scheduled = emptyList<Reminder>()
        val db = Database(":memory:")
        try {
            val m = Model(db, object : Alerts {
                override fun requestPermission() {
                    requests++
                }

                override fun replace(reminders: List<Reminder>) {
                    scheduled = reminders
                }
            })
            assertTrue(m.save { it.copy(children = listOf(child, sibling)) })
            val feed = Event(
                child = sibling.id,
                kind = Kind.FEED,
                food = Food.MILK,
                start = timestamp() - 1500
            )
            assertTrue(m.write(feed))
            assertEquals(0, requests)
            assertTrue(m.save { f -> f.updateChild(sibling.id) { it.copy(feedInterval = 90) } })
            assertEquals(1, requests)
            assertEquals(feed.start + 5400, scheduled.single().at)
            m.respond(scheduled.single().ids, AlertAction.FEED)
            assertEquals(Page.FEED, m.stack.last())
            assertEquals(sibling.id, m.feedChild)
            assertNull(m.sheet)
            assertTrue(m.save { f -> f.updateChild(sibling.id) { it.copy(feedInterval = null) } })
            assertTrue(scheduled.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun editingNoteKeepsExactTimerMeasurementsAndPauses() {
        val db = Database(":memory:")
        val m = Model(db, object : Alerts {})
        val t = m.now - 200
        val feed = NursingTimer(t, BreastSide.LEFT).change(null, t + 21)
            .change(BreastSide.RIGHT, t + 112).finish(child.id, t + 123)
        assertTrue(m.save { it.copy(children = listOf(child), events = listOf(feed)) })
        m.edit(feed)
        val editor = assertIs<Sheet.Editor>(m.sheet)
        val scene = ImageComposeScene(480, 1500) {
            MotionProvider(false) {
                MaterialTheme(colorScheme = Night) {
                    Column { EventEditorScreen(m, editor) }
                }
            }
        }
        try {
            fun nodes() = scene.semanticsOwners.single().rootSemanticsNode.descendants()
            repeat(3) { scene.render().close() }
            val note = nodes().last { it.config.contains(SemanticsActions.SetText) }
            assertTrue(note.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("Заметка")))
            repeat(3) { scene.render().close() }
            val save = nodes().single { node ->
                node.config.contains(SemanticsActions.OnClick) &&
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                            .any { it.text == "Сохранить" }
            }
            assertTrue(save.config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals(feed.copy(note = "Заметка"), db.load().events.single())
        } finally {
            scene.close()
            db.close()
        }
    }
}
