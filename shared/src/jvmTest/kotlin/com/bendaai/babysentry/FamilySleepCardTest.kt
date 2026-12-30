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
import com.bendaai.babysentry.ui.sleepstats.SleepStatsScreen
import com.bendaai.babysentry.ui.today.TodayScreen
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class FamilySleepCardTest : RussianLocaleTest() {
    private fun SemanticsNode.descendants(): List<SemanticsNode> =
        listOf(this) + children.flatMap { it.descendants() }

    @Test
    fun calculationTogglesIndependentlyAndReactsToThirdChild() {
        val db = Database(":memory:")
        val f = db.load()
        val date = f.today(timestamp()).shift(-1)
        val now = date.at("13:05", f.zone)
        val children = listOf("Миша", "Саша").mapIndexed { i, name ->
            Child(
                name = name, birth = date.shift(-180).toString(), slot = i, awake = 120,
                bedtime = "21:00", rise = "07:00", adaptive = false, prepare = 15
            )
        }
        val events = children.flatMap { child ->
            val start = date.at("10:25", f.zone) + child.slot * 900L
            val previous = (1..3).map {
                val at = date.shift(-it).at("13:25", f.zone) + child.slot * 900L
                Event(
                    child = child.id,
                    kind = Kind.DAY,
                    start = at,
                    end = at + 3600 + child.slot * 1200
                )
            }
            previous + Event(child = child.id, kind = Kind.DAY, start = start, end = start + 3600)
        }
        db.save(f, f.copy(children = children, events = events), now)
        val model = Model(db, object : Alerts {})
        model.now = now
        val scene = ImageComposeScene(390, 1050) {
            MotionProvider(false) {
                MaterialTheme(colorScheme = Night) {
                    Surface(color = Night.background) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            TodayScreen(model, false)
                        }
                    }
                }
            }
        }

        fun nodes() = scene.semanticsOwners.single().rootSemanticsNode.descendants()
        fun hasText(value: String) = nodes().any { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { value in it.text }
        }

        var time = 0L
        fun settle() = repeat(5) {
            time += 150
            scene.render(time * 1_000_000L).close()
        }

        fun tap(label: String) {
            val card =
                nodes().single { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
            scene.sendPointerEvent(
                PointerEventType.Press,
                card.boundsInRoot.center,
                timeMillis = time
            )
            scene.sendPointerEvent(
                PointerEventType.Release,
                card.boundsInRoot.center,
                timeMillis = time
            )
            settle()
        }
        try {
            settle()
            assertTrue(hasText("Уложить вместе · 13:25–13:40"))
            assertTrue(hasText("Общий сон ≈ 13:40–14:25"))
            assertTrue(hasText("Спали вместе за сутки · 45 мин"))
            assertFalse(hasText("Разница во времени засыпания"))
            tap("Показать расчёт")
            assertTrue(hasText("Разница во времени засыпания · 15 мин"))
            tap("Скрыть расчёт")
            assertFalse(hasText("Разница во времени засыпания"))
            assertEquals(children, model.family.children)
            val third = children.first().copy(id = uid(), name = "Лена", slot = 2, awake = 175)
            assertTrue(model.save { family ->
                val thirdHistory = events.filter { it.child == children.first().id }.map {
                    it.copy(id = uid(), child = third.id)
                }
                family.copy(children = children + third, events = family.events + thirdHistory)
            })
            model.now = now
            settle()
            assertTrue(hasText("Общего окна укладывания нет"))
            assertTrue(hasText("Общий сон ≈ 14:20–14:25"))
            tap("Показать расчёт")
            assertTrue(hasText("Лена  окно 14:05–14:35"))
        } finally {
            scene.close()
            db.close()
        }
    }

    @Test
    fun tripletStatsReadSelectedDayOutsideRecentHistoryAndRefreshAfterEdit() {
        val db = Database(":memory:")
        val f = db.load()
        val now = timestamp()
        val date = f.today(now).shift(-60)
        val children = listOf("Миша", "Саша", "Лена").mapIndexed { i, name ->
            Child(name = name, birth = date.shift(-180).toString(), slot = i)
        }
        val events = (0..3).flatMap { day ->
            children.map { child ->
                val start = date.shift(day).at("10:00", f.zone) + child.slot * 900
                Event(child = child.id, kind = Kind.DAY, start = start, end = start + 3600)
            }
        }
        db.save(f, f.copy(children = children, events = events), now)
        val m = Model(db, object : Alerts {})
        m.reportDate = date.shift(2)
        m.selected = date
        assertTrue(events.take(3).none { it in m.family.events })
        val scene = ImageComposeScene(620, 900) {
            MotionProvider(false) {
                MaterialTheme(colorScheme = Day) {
                    Surface(color = Day.background) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            SleepStatsScreen(m)
                        }
                    }
                }
            }
        }

        fun checkTotal(minutes: Int) {
            repeat(4) { scene.render().close() }
            val nodes = scene.semanticsOwners.single().rootSemanticsNode.descendants()
            assertTrue(nodes.any { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                    it.text == "Одновременный сон · $minutes мин"
                }
            })
        }
        try {
            checkTotal(30)
            val last = events[2]
            assertTrue(m.write(last.copy(start = last.start + 600)))
            checkTotal(20)
        } finally {
            scene.close()
            db.close()
        }
    }
}
