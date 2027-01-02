package com.bendaai.babysentry

import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import java.io.File
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.serialization.json.Json
import kotlin.test.*

class SharedLogicDesktopTest {
    @Test
    fun upgradeExpandsOnlyTheOldQuickTimeDefaultsOnce() {
        val child = Child(name = "Аня", birth = "2024-01-01", slot = 0)
        val defaults = listOf(10, 20, 30)
        val custom = listOf(5, 15, 30)
        for (intervals in listOf(defaults, custom)) {
            val file = File.createTempFile("quick-times", ".db")
            try {
                val old = Family(children = listOf(child), intervals = intervals)
                Database(file.path).use { it.save(it.load(), old, timestamp()) }
                BundledSQLiteDriver().open(file.path).use {
                    it.execSQL("UPDATE family SET payload=json_remove(payload, '$.disabledIntervals')")
                    it.execSQL("PRAGMA user_version=4")
                }
                Database(file.path).use { db ->
                    val upgraded = db.load()
                    val expected = if (intervals == defaults) quickTimeIntervals else custom
                    assertEquals(old.copy(intervals = expected, disabledIntervals = quickTimeIntervals - expected.toSet()), upgraded)
                    assertEquals(quickTimeIntervals, upgraded.allIntervals)
                    upgraded.validate(timestamp())
                    db.save(upgraded, old, timestamp())
                }
                Database(file.path).use { assertEquals(old, it.load()) }
            } finally {
                file.delete()
            }
        }
    }

    @Test fun restartConflictAndErase() {
        val file = File.createTempFile("family",".db")
        val now = timestamp()
        try {
            val first = Database(file.path)
            val f = first.load()
            val children = (0..1).map { Child(name="Child $it",birth="2024-01-01",slot=it) }
            val open = f.copy(children=children,events=children.map { Event(child=it.id,kind=Kind.DAY,start=now-300) })
            first.save(f,open,now)
            first.close()
            val second = Database(file.path)
            val restored = second.load()
            assertEquals(open,restored)
            val bad = open.copy(events=open.events + open.events.first().copy(id=uid()))
            assertFails { second.save(open,bad,now) }
            assertEquals(restored,second.load())
            val ended = restored.change(listOf(restored.events.first().copy(end=now)),now)
            second.save(restored,ended,now)
            assertNotNull(second.load().active(children.last()))
            second.save(ended,Family(),now)
            assertTrue(second.load().events.isEmpty())
            second.close()
        } finally {
            file.delete()
        }
    }

    @Test fun migrateConfirmedDay() {
        val file = File.createTempFile("migration", ".db")
        try {
            val child = Child(name="Аня",birth="2024-01-01",slot=0)
            val family = Family(children=listOf(child), confirmed=setOf("${child.id}/2025-01-01"))
            BundledSQLiteDriver().open(file.path).use { db ->
                db.execSQL("CREATE TABLE family (id INTEGER PRIMARY KEY, payload TEXT, revision INTEGER)")
                db.execSQL("CREATE TABLE events (id TEXT PRIMARY KEY, child TEXT, start INTEGER, payload TEXT, version INTEGER, modified INTEGER, author TEXT, deleted INTEGER)")
                db.prepare("INSERT INTO family VALUES(1,?,1)").use {
                    it.bindText(1, Json { encodeDefaults = true }.encodeToString(family))
                    it.step()
                }
                db.execSQL("PRAGMA user_version=1")
            }
            val migrated = Database(file.path)
            assertEquals(family,migrated.load())
            migrated.save(family,family.copy(confirmed=emptySet()),timestamp())
            assertTrue(migrated.load().confirmed.isEmpty())
            migrated.close()
        } finally {
            file.delete()
        }
    }
}
