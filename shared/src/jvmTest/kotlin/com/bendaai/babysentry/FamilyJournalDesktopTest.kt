package com.bendaai.babysentry

import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import com.bendaai.babysentry.ui.family.pdf
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.*

class FamilyJournalDesktopTest {
    private val child = Child(name = "Миша", birth = "2024-01-01", slot = 0)

    @Test
    fun separatePhotoStorageFollowsHistoricalEditRemovalAndUndo() {
        val db = Database(":memory:")
        try {
            val m = Model(db, object : Alerts {})
            val sibling = child.copy(id = uid(), name = "Лена", slot = 1)
            val old = Event(child = child.id, kind = Kind.FEED, food = Food.PUREE, start = m.now - 70 * 86400,
                title = "Банан", hasPhoto = true)
            val recent = (1..8).map { old.copy(id = uid(), child = sibling.id, start = m.now - it * 3600, hasPhoto = false) }
            assertTrue(m.save(old.id to "abc") { it.copy(children = listOf(child, sibling), events = recent + old) })
            assertTrue(old !in m.family.events)
            assertEquals(old, m.journal(child, Kind.FEED).single())
            assertEquals(8, m.journal(sibling, Kind.FEED).size)
            m.edit(old)
            assertTrue(m.save(old.id to "xyz") { it.change(listOf(old), m.now) })
            assertEquals("xyz", m.photo(old))
            m.edit(old)
            m.remove(old)
            assertNull(db.photo(old.id))
            m.undoRemove()
            assertEquals("xyz", db.photo(old.id))
            m.edit(old)
            assertTrue(m.write(old.copy(hasPhoto = false)))
            assertNull(db.photo(old.id))
        } finally { db.close() }
    }

    @Test
    fun widgetTransactionUpdatesAlreadyOpenDiary() {
        val file = File.createTempFile("widget", ".db")
        val db = Database(file.path)
        try {
            val m = Model(db, object : Alerts {})
            assertTrue(m.save { it.copy(children = listOf(child), widgets = true) })
            val button = m.family.quickChildren(m.now).single()
            performQuickChange(file.path, child.id, button.token, "night")
            m.refreshExternal()
            assertEquals(Kind.NIGHT, m.family.active(child)?.kind)
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun widgetWakeCannotBeOverwrittenByAnOpenForm() {
        val file = File.createTempFile("journal", ".db")
        val db = Database(file.path)
        try {
            val m = Model(db, object : Alerts {})
            val sleep = Event(child = child.id, kind = Kind.DAY, start = m.now - 3600)
            assertTrue(m.save { it.copy(children = listOf(child), events = listOf(sleep), widgets = true) })
            m.edit(sleep)
            val button = m.family.quickChildren(m.now).single()
            val updated = performQuickChange(file.path, child.id, button.token, button.action)
            m.refreshExternal()
            assertFalse(m.write(sleep.copy(note = "правка")))
            m.sheet = Sheet.SleepChange(sleep, SleepAction.WAKE)
            assertFalse(m.write(sleep.copy(end = m.now - 120)))
            assertNotNull(updated.last(child))
            assertEquals(updated.last(child), db.load().last(child))
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun photoAndProductStayWithSelectedProfileAndRepeatStartsWithBlankPortion() {
        val db = Database(":memory:")
        try {
            val m = Model(db, object : Alerts {})
            val second = child.copy(id = uid(), name = "Саша", slot = 1)
            val product = Event(child = second.id, start = m.now - 60, kind = Kind.FEED, food = Food.MEAL,
                title = "Каша", unit = "г", amount = 25.0, note = "Заметка", hasPhoto = true)
            val bottle = Event(child = second.id, start = m.now, kind = Kind.FEED, food = Food.MILK)
            assertTrue(m.save(product.id to "abc") {
                it.copy(children = listOf(child, second), events = listOf(product, bottle))
            })
            assertTrue(m.products(child).isEmpty())
            assertEquals(product, m.products(second).single().single())
            m.journalChild = second.id
            m.solidEntry(product)
            val form = assertIs<Sheet.Editor>(m.sheet)
            assertNull(form.event)
            assertEquals(Food.MEAL, form.food)
            assertEquals("Каша", form.title)
            assertEquals("г", form.unit)
            assertEquals("", form.note)
            assertEquals(second.id, form.child)
            assertTrue(m.save { it.copy(children = listOf(child), events = emptyList()) })
            assertNull(db.photo(product.id))
        } finally {
            db.close()
        }
    }

    @Test
    fun widgetRefreshDoesNotCancelRemindersAndPublicationFailureDoesNotBlockScheduling() {
        val db = Database(":memory:")
        var updates = 0
        var schedules = 0
        val alerts = object : Alerts {
            override val widgetsSupported = true
            override fun publish(family: Family) {
                if (++updates == 1) error("widget")
            }
            override fun replace(reminders: List<Reminder>) {
                schedules++
            }
        }
        try {
            val m = Model(db, alerts)
            val sleep = Event(child = child.id, kind = Kind.DAY, start = m.now - 7200, end = m.now - 3600)
            assertTrue(m.save { it.copy(children = listOf(child), events = listOf(sleep), widgets = true) })
            assertEquals(1, schedules)
            assertNotNull(m.warning)
            m.refreshAlerts(timer = true)
            assertEquals(2, updates)
            val end = assertNotNull(m.family.quickChildren(m.now).single().forecastUntil)
            m.now = end
            m.refreshAlerts(timer = true)
            assertEquals(3, updates)
            assertEquals(1, schedules)
        } finally {
            db.close()
        }
    }

    @Test
    fun pdfEmbedsCyrillicMappingAndPaginates() = runBlocking {
        val line = ReportLine("2026-12-29 12:00", "", "Миша", "Прикорм", "Тыква · 15 г", null)
        val pdf = FamilyReport("Семейный отчёт", listOf("Сон · 9 ч 20 мин"), List(105) { line }).pdf()
        val content = pdf.decodeToString()
        assertTrue(content.startsWith("%PDF-"))
        assertTrue(content.contains("/Count 3 "))
        assertTrue(content.contains("/ToUnicode"))
        assertTrue(content.endsWith("%%EOF\n"))
    }
}
