package com.bendaai.babysentry

import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import kotlin.test.*
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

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
    fun replacingOneNoticeDoesNotRestartTheOtherOrLetAnOlderActionUndoIt() {
        Database(":memory:").use { db ->
            val clock = TestTimeSource()
            val m = Model(db, object : Alerts {}, clock)
            assertTrue(m.save { it.copy(children = listOf(first, second)) })
            val a = Event(child = first.id, kind = Kind.ACTIVITY, title = "Прогулка", start = m.now - 120)
            val b = a.copy(id = uid(), child = second.id)
            assertTrue(m.write(a))
            val old = m.undoNotices.single()
            clock += 1.seconds
            assertTrue(m.write(b))
            val sibling = m.undoNotices.last()
            clock += 2.seconds
            val edited = a.copy(title = "Купание")
            assertTrue(m.write(edited))
            val latest = m.undoNotices.last()
            assertEquals(listOf(sibling, latest), m.undoNotices)
            m.dismissChange(old)
            m.undo(old)
            assertEquals(edited, db.event(a.id))
            assertEquals(3.seconds, sibling.remaining)
            clock += 2999.milliseconds
            assertFalse(sibling.expired)
            clock += 1.milliseconds
            assertTrue(sibling.expired)
            m.undo(sibling)
            assertEquals(b, db.event(b.id))
            assertEquals(2.seconds, latest.remaining)
            m.undo(latest)
            assertEquals(a, db.event(a.id))
            assertNull(m.lastChange)
        }
    }

    @Test
    fun jointSleepCanBeUndoneSeparatelyWithIndependentConfirmationsAndReminders() = withFamily { m, db ->
        val start = m.now - 600
        val date = m.family.reportDate(start)
        val a = m.family.key(first, date)
        val b = m.family.key(second, date)
        val reminders = mapOf(first.id to m.now + 120, second.id to m.now + 240)
        assertTrue(m.save { it.copy(confirmed = setOf(a, b), snoozed = reminders) })
        val naps = listOf(first, second).map { Event(child = it.id, kind = Kind.DAY, start = start) }
        assertTrue(m.write(*naps.toTypedArray()))
        assertEquals(2, m.undoNotices.size)
        val firstNotice = m.undoNotices.single { it.change.childId == first.id }
        m.undo(firstNotice)
        val partial = db.load()
        assertEquals(listOf(naps.last()), partial.events)
        assertEquals(setOf(a), partial.confirmed)
        assertEquals(reminders - second.id, partial.snoozed)
        assertEquals(second.id, m.undoNotices.single().change.childId)
        m.undoLast()
        val restored = db.load()
        assertTrue(restored.events.isEmpty())
        assertEquals(setOf(a, b), restored.confirmed)
        assertEquals(reminders, restored.snoozed)
    }

    @Test
    fun undoForOneChildLeavesTheOtherFinishedFeedAndFavoritesIntact() = withFamily { m, db ->
        val timer = NursingTimer(m.now - 180, BreastSide.LEFT)
        assertTrue(m.save { f -> f.updateChild(second.id) { it.copy(nursing = timer) } })
        assertTrue(m.recordDiaper(first.id, Diaper.DRY))
        val diaper = m.undoNotices.single()
        assertTrue(m.save { family ->
            val finished = family.finishFeed(second.id, m.now)
            val favorite = finished.events.single { it.child == second.id }.favorite()
            finished.updateChild(second.id) { it.copy(favorites = listOf(favorite)) }
        })
        m.undo(diaper)
        val child = db.load().children.last()
        assertNull(child.nursing)
        assertEquals(1, child.favorites.size)
        assertEquals(Kind.FEED, db.load().events.single().kind)
        m.undoLast()
        assertEquals(timer, db.load().children.last().nursing)
        assertTrue(db.load().children.last().favorites.isEmpty())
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
