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
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.components.*
import com.bendaai.babysentry.ui.today.TodayScreen
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class ChildCardTest : RussianLocaleTest() {
    private fun SemanticsNode.descendants(): List<SemanticsNode> =
        listOf(this) + children.flatMap { it.descendants() }

    @Test
    fun tappingArrowRevealsStatsInViewportAndOnlyForSelectedChild() {
        val db = Database(":memory:")
        var schedules = 0
        val model = Model(db, object : Alerts {
            override fun replace(reminders: List<Reminder>) {
                schedules++
            }
        })
        val first = Child(
            name = "Миша", birth = model.family.today(model.now).shift(-180).toString(),
            slot = 0, compact = true
        )
        val second = first.copy(id = uid(), name = "Саша", slot = 1)
        assertTrue(model.save { f ->
            f.copy(children = listOf(first, second), events = listOf(first, second).map {
                Event(
                    child = it.id,
                    kind = Kind.DAY,
                    start = model.now - 7200,
                    end = model.now - 3600
                )
            })
        })
        val before = schedules
        val revision = model.historyRevision
        val scene = ImageComposeScene(390, 600) {
            MaterialTheme(colorScheme = Night) {
                Surface(color = Night.background) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        TodayScreen(model, false)
                    }
                }
            }
        }
        var time = 0L
        fun settle() {
            repeat(6) {
                time += 120
                scene.render(time * 1_000_000L).close()
            }
        }

        fun nodes() = scene.semanticsOwners.single().rootSemanticsNode.descendants()
        fun tapHeader(arrow: Boolean) {
            val header = nodes().single { node ->
                node.config.getOrNull(SemanticsActions.OnClick)?.label?.endsWith("сводку") == true &&
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                            .any { "Миша" in it.text }
            }
            val bounds = header.boundsInRoot
            val point = bounds.center.copy(x = if (arrow) bounds.right - 14f else bounds.left + 38f)
            scene.sendPointerEvent(PointerEventType.Press, point, timeMillis = time)
            scene.sendPointerEvent(PointerEventType.Release, point, timeMillis = time + 30)
            settle()
        }

        fun totals() = nodes().filter { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "За сутки" }
        }
        try {
            settle()
            assertTrue(totals().isEmpty())
            tapHeader(arrow = true)
            assertEquals(listOf(false, true), model.family.children.map { it.compact })
            assertTrue(
                totals().single().boundsInRoot.height > 0,
                "Сводка за сутки должна быть видна без прокрутки"
            )
            tapHeader(arrow = false)
            assertTrue(totals().isEmpty())
            assertTrue(db.load().children.all { it.compact })
            assertEquals(before, schedules)
            assertEquals(revision, model.historyRevision)
        } finally {
            scene.close()
            db.close()
        }
    }
}
