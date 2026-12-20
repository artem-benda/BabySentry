package com.bendaai.babysentry.data

import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.bendaai.babysentry.domain.sleep.*
import kotlinx.serialization.json.Json
import kotlinx.datetime.LocalDate

// Family metadata and per-event payloads are committed together.
class Database(path: String) {
    private val db = BundledSQLiteDriver().open(path)
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    init {
        db.execSQL("PRAGMA secure_delete=ON")
        val version = query("PRAGMA user_version") { it.step(); it.getLong(0) }
        check(version in 0L..2L) { "Неизвестная версия дневника" }
        if (version < 2) {
            db.execSQL("BEGIN IMMEDIATE")
            try {
                if (version == 0L) {
                    db.execSQL("CREATE TABLE family (id INTEGER PRIMARY KEY, payload TEXT NOT NULL, revision INTEGER NOT NULL)")
                    db.execSQL("""CREATE TABLE events (
                        id TEXT PRIMARY KEY, child TEXT, start INTEGER, payload TEXT,
                        version INTEGER, modified INTEGER, author TEXT, deleted INTEGER)""")
                    db.execSQL("CREATE INDEX byChild ON events(child,start)")
                }
                db.execSQL("""CREATE TABLE confirmations (
                    child TEXT NOT NULL, date TEXT NOT NULL, start INTEGER NOT NULL,
                    end INTEGER NOT NULL, confirmedAt INTEGER NOT NULL, PRIMARY KEY(child,date))""")
                if (version == 1L) {
                    val family = metadata()
                    family.confirmed.forEach { confirm(family, it, timestamp()) }
                    query("UPDATE family SET payload=?") {
                        it.bindText(1, json.encodeToString(family.copy(confirmed = emptySet())))
                        it.step()
                    }
                }
                db.execSQL("PRAGMA user_version=2")
                db.execSQL("COMMIT")
            } catch (e: Throwable) {
                db.execSQL("ROLLBACK")
                db.close()
                throw e
            }
        }
    }

    private fun <T> query(sql: String, block: (SQLiteStatement) -> T): T =
        db.prepare(sql).use { block(it) }

    private fun revision() = query("SELECT revision FROM family") { if (it.step()) it.getLong(0) else 0L }
    private var revision = 0L

    private fun metadata() = query("SELECT payload FROM family") {
        if (it.step()) json.decodeFromString<Family>(it.getText(0)) else Family()
    }

    private fun confirm(family: Family, key: String, now: Long) {
        val date = LocalDate.parse(key.substringAfter('/'))
        val (start,end) = family.bounds(date)
        query("INSERT INTO confirmations VALUES(?,?,?,?,?)") {
            it.bindText(1, key.substringBefore('/'))
            it.bindText(2, date.toString())
            it.bindLong(3, start)
            it.bindLong(4, end)
            it.bindLong(5, now)
            it.step()
        }
    }

    fun load(): Family {
        revision = revision()
        val family = metadata()
        val confirmed = query("SELECT child,date FROM confirmations") { s ->
            buildSet { while (s.step()) add(s.getText(0) + "/" + s.getText(1)) }
        }
        val events = query("SELECT payload FROM events WHERE deleted=0 ORDER BY start") { statement ->
            buildList<Event> {
                while (statement.step()) add(json.decodeFromString(statement.getText(0)))
            }
        }
        return family.copy(events = events, confirmed = confirmed)
    }

    fun save(old: Family, next: Family, now: Long) {
        db.execSQL("BEGIN IMMEDIATE")
        try {
            check(revision == revision()) { "Дневник изменён в другом окне. Откройте приложение заново." }
            next.validate(now)
            val before = old.events.associateBy { it.id }
            val after = next.events.associateBy { it.id }
            if (next.children.isEmpty()) {
                db.execSQL("DELETE FROM confirmations")
                db.execSQL("DELETE FROM events")
                db.execSQL("DELETE FROM family")
            } else {
                for (key in old.confirmed - next.confirmed) {
                    query("DELETE FROM confirmations WHERE child=? AND date=?") {
                        it.bindText(1, key.substringBefore('/'))
                        it.bindText(2, key.substringAfter('/'))
                        it.step()
                    }
                }
                (next.confirmed - old.confirmed).forEach { confirm(next, it, now) }
                for (id in before.keys + after.keys) {
                    val event = after[id]
                    if (before[id] == event) continue
                    query("""INSERT INTO events VALUES(?,?,?,?,1,?,?,?)
                        ON CONFLICT(id) DO UPDATE SET child=excluded.child,start=excluded.start,
                        payload=excluded.payload,version=events.version+1,modified=excluded.modified,
                        author=excluded.author,deleted=excluded.deleted""") {
                        it.bindText(1, id)
                        it.bindText(2, event?.child.orEmpty())
                        it.bindLong(3, event?.start ?: 0)
                        it.bindText(4, event?.let { row -> json.encodeToString(row) }.orEmpty())
                        it.bindLong(5, now)
                        it.bindText(6, next.id)
                        it.bindLong(7, if (event == null) 1L else 0L)
                        it.step()
                    }
                }
                query("INSERT OR REPLACE INTO family VALUES(1,?,?)") {
                    it.bindText(1, json.encodeToString(next.copy(events = emptyList(), confirmed = emptySet())))
                    it.bindLong(2, revision + 1)
                    it.step()
                }
            }
            db.execSQL("COMMIT")
            revision = if (next.children.isEmpty()) 0 else revision + 1
        } catch (error: Throwable) {
            db.execSQL("ROLLBACK")
            throw error
        }
    }

    fun close() = db.close()
}
