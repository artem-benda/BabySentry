package com.bendaai.babysentry

import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.*
import kotlin.test.*
import java.io.File
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.serialization.json.Json

class HistoryTest {
    @Test
    fun periodReadsAndHistoricalEditsPreserveUnloadedRowsAndValidateOverlaps() {
        val db = Database(":memory:")
        try {
            val now = timestamp()
            val old = now - 60 * 86400
            val a = Child(name = "Аня", birth = "2020-01-01", slot = 0)
            val b = a.copy(id = uid(), name = "Саша", slot = 1)
            val history = (0..35).map {
                val start = old + it * 86400
                Event(child = a.id, kind = Kind.DAY, start = start, end = start + 3600)
            }
            val feed = Event(child = b.id, kind = Kind.FEED, start = old, food = Food.MILK, amount = 100.0)
            val initial = db.load()
            db.save(initial, initial.copy(children = listOf(a, b), events = history + feed), now)
            val loaded = db.load()
            assertTrue(loaded.events.size <= 6)
            assertEquals(history.take(1), db.period(old + 30, old + 60))
            assertEquals(emptyList(), db.period(old + 3600, old + 7200))
            assertTrue(db.suggestions(a.id, Kind.FEED).isEmpty())
            assertEquals(feed.favorite(), db.suggestions(b.id, Kind.FEED).single())
            val overlap = history.first().copy(id = uid(), start = old + 60)
            assertFailsWith<IllegalArgumentException> { db.save(loaded, loaded.change(listOf(overlap), now), now) }
            val m = Model(db, object : Alerts {})
            val version = m.historyRevision
            m.edit(history.first())
            assertTrue(m.write(history.first().copy(note = "Исправлено")))
            assertTrue(m.historyRevision > version)
            assertEquals("Исправлено", db.period(old + 60, old + 120).single().note)
            m.edit(history[1])
            m.remove(history[1])
            assertEquals(36, db.period(old, now).size)
            m.undoLast()
            assertEquals(37, db.period(old, now).size)
            assertTrue(m.save { it.copy(children = listOf(b), events = it.events.filter { e -> e.child == b.id }) })
            assertEquals(listOf(feed), db.period(old, now))
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationFromVersionTwoRetainsTimersAndIgnoresDeletedPayloads() {
        val file = File.createTempFile("family-v2", ".db")
        val now = timestamp()
        try {
            val child = Child(name = "Миша", birth = "2021-01-01", slot = 0)
            val family = Family(children = listOf(child))
            val night = Event(child = child.id, kind = Kind.NIGHT, start = now - 900, pauses = listOf(Pause(now - 300)))
            BundledSQLiteDriver().open(file.path).use { sql ->
                sql.execSQL("CREATE TABLE family (id INTEGER PRIMARY KEY, payload TEXT, revision INTEGER)")
                sql.execSQL("CREATE TABLE events (id TEXT PRIMARY KEY, child TEXT, start INTEGER, payload TEXT, version INTEGER, modified INTEGER, author TEXT, deleted INTEGER)")
                sql.execSQL("CREATE TABLE confirmations (child TEXT, date TEXT, start INTEGER, end INTEGER, confirmedAt INTEGER, PRIMARY KEY(child,date))")
                sql.prepare("INSERT INTO family VALUES(1,?,1)").use {
                    it.bindText(1, Json.encodeToString(family))
                    it.step()
                }
                sql.prepare("INSERT INTO events VALUES(?,?,?,?,1,0,'',0)").use {
                    it.bindText(1, night.id)
                    it.bindText(2, child.id)
                    it.bindLong(3, night.start)
                    it.bindText(4, Json.encodeToString(night))
                    it.step()
                }
                sql.execSQL("INSERT INTO events VALUES('deleted','',0,'',1,0,'',1)")
                sql.execSQL("PRAGMA user_version=2")
            }
            val migrated = Database(file.path)
            try {
                assertEquals(family.copy(events = listOf(night)), migrated.load())
                assertEquals(listOf(night), migrated.period(now - 60, now))
            } finally {
                migrated.close()
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun quickStartCanBeUndoneAndMissingScheduleRequiresType() {
        val db = Database(":memory:")
        try {
            val m = Model(db, object : Alerts {})
            val child = Child(name = "Аня", birth = "2021-01-01", slot = 0)
            assertTrue(m.save { it.copy(children = listOf(child)) })
            m.start(child)
            assertTrue((m.sheet as Sheet.Sleep).startNow)
            assertNull(m.lastChange?.after?.single())
            val profile = child.copy(bedtime = "20:00", rise = "07:00")
            assertTrue(m.save { it.copy(children = listOf(profile)) })
            m.start(profile)
            val started = assertNotNull(m.lastChange?.after?.single())
            assertEquals(started, m.family.active(profile))
            m.undoLast()
            assertNull(db.load().active(profile))
        } finally {
            db.close()
        }
    }
}
