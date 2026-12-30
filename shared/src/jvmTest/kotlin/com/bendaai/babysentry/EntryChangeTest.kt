package com.bendaai.babysentry

import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import kotlin.test.*

class EntryChangeTest {
    private val first = Child(name = "Миша", birth = "2024-01-01", slot = 0)
    private val second = first.copy(id = uid(), name = "Саша", slot = 1)

    private fun withFamily(test: (Model, Database) -> Unit) {
        val db = Database(":memory:")
        try {
            val model = Model(db, object : Alerts {})
            assertTrue(model.save { it.copy(children = listOf(first, second)) })
            test(model, db)
        } finally {
            db.close()
        }
    }

    @Test
    fun quickWakeCanRestoreTheActiveNightAndItsPauses() = withFamily { m, db ->
        val sleep = Event(
            child = first.id, kind = Kind.NIGHT, start = m.now - 3600,
            pauses = listOf(Pause(m.now - 240, m.now - 120))
        )
        assertTrue(m.write(sleep))
        assertTrue(m.wake(sleep))
        assertNull(db.load().active(first))
        m.toggleSleepSummary(first.id)
        m.undoLast()
        assertEquals(sleep, db.load().active(first))
        assertFalse(m.family.children.first().compact)
    }

    @Test
    fun quickActionsIgnoreDuplicateTapsAndKeepSiblingsIndependent() = withFamily { m, db ->
        m.shortcut(second.id, Shortcut.DIAPER)
        assertEquals(second.id, assertIs<Sheet.Quick>(m.sheet).child)
        assertTrue(m.recordDiaper(second.id, Diaper.WET))
        assertFalse(m.recordDiaper(second.id, Diaper.WET))
        assertTrue(m.recordDiaper(first.id, Diaper.DRY))
        m.undoLast()
        assertEquals(second.id, db.load().events.single().child)
    }

    @Test
    fun diaryAdditionKeepsChildDateTypeAndFood() = withFamily { m, _ ->
        m.tab(Page.DIARY)
        m.filter = second.id
        m.diaryDate = m.diaryDate.shift(-5)
        m.diaryKind = Kind.FEED
        m.diaryFood = Food.FORMULA
        m.addEntry()
        assertEquals(Sheet.Editor(null, second.id, Kind.FEED, m.diaryDate, Food.FORMULA), m.sheet)
        m.tab(Page.EXPORT)
        assertNull(m.addLabel)
    }

    @Test
    fun historicalPhotoAndItsRecordAreRestoredTogether() = withFamily { m, db ->
        val event = Event(
            child = first.id, start = m.now - 80 * 86400, kind = Kind.MILESTONE,
            title = "Зуб", hasPhoto = true
        )
        val recent = (1..7).map { event.copy(id = uid(), start = m.now - it, hasPhoto = false) }
        assertTrue(m.save(event.id to "before") { it.change(recent + event, m.now) })
        assertFalse(event in m.family.events)
        m.edit(event)
        assertTrue(m.save(event.id to "after") {
            it.change(
                listOf(event.copy(note = "правка")),
                m.now
            )
        })
        m.undoLast()
        assertEquals(event, db.event(event.id))
        assertEquals("before", db.photo(event.id))
        assertEquals(recent.size + 1, db.journal(first.id, listOf(Kind.MILESTONE)).size)
    }

    @Test
    fun undoFinishedFeedReopensOriginalTimer() = withFamily { m, db ->
        val timer = NursingTimer(m.now - 180, BreastSide.LEFT)
        assertTrue(m.save { f -> f.updateChild(second.id) { it.copy(nursing = timer) } })
        assertTrue(m.save { it.finishFeed(second.id, m.now) })
        m.undoLast()
        assertEquals(timer, db.load().children.last().nursing)
        assertTrue(db.load().events.isEmpty())
    }
}
