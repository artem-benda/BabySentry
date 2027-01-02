package com.bendaai.babysentry.data

import com.bendaai.babysentry.Strings
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.bendaai.babysentry.domain.sleep.*
import kotlinx.serialization.json.Json
import kotlinx.datetime.LocalDate

// Family metadata and per-event payloads are committed together.
class Database(path: String) : AutoCloseable {
    private val db = BundledSQLiteDriver().open(path)
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    init {
        db.execSQL("PRAGMA busy_timeout=1000")
        db.execSQL("PRAGMA secure_delete=ON")
        val version = query("PRAGMA user_version") { it.step(); it.getLong(0) }
        check(version in 0L..5L) { Strings.unknownLogVersion }
        if (version < 3) {
            db.execSQL("BEGIN IMMEDIATE")
            try {
                if (version == 0L) {
                    db.execSQL("CREATE TABLE family (id INTEGER PRIMARY KEY, payload TEXT NOT NULL, revision INTEGER NOT NULL)")
                    db.execSQL(
                        """CREATE TABLE events (
                        id TEXT PRIMARY KEY, child TEXT, start INTEGER, payload TEXT,
                        version INTEGER, modified INTEGER, author TEXT, deleted INTEGER)"""
                    )
                    db.execSQL("CREATE INDEX byChild ON events(child,start)")
                }
                if (version < 2) db.execSQL(
                    """CREATE TABLE confirmations (
                    child TEXT NOT NULL, date TEXT NOT NULL, start INTEGER NOT NULL,
                    end INTEGER NOT NULL, confirmedAt INTEGER NOT NULL, PRIMARY KEY(child,date))"""
                )
                if (version == 1L) {
                    val family = metadata()
                    family.confirmed.forEach { confirm(family, it, timestamp()) }
                    query("UPDATE family SET payload=?") {
                        it.bindText(1, json.encodeToString(family.copy(confirmed = emptySet())))
                        it.step()
                    }
                }
                // Tombstones have an empty payload. Only index live events.
                db.execSQL(
                    """ALTER TABLE events ADD COLUMN kind TEXT GENERATED ALWAYS AS
                    (CASE WHEN deleted=0 THEN json_extract(payload,'$.kind') END) VIRTUAL"""
                )
                db.execSQL(
                    """ALTER TABLE events ADD COLUMN finish INTEGER GENERATED ALWAYS AS
                    (CASE WHEN deleted=0 THEN COALESCE(json_extract(payload,'$.end'),
                    CASE WHEN kind IN ('DAY','NIGHT') THEN 9223372036854775807 ELSE start END) END) VIRTUAL"""
                )
                db.execSQL("CREATE INDEX eventStart ON events(start) WHERE deleted=0")
                db.execSQL("CREATE INDEX eventFinish ON events(finish) WHERE deleted=0")
                db.execSQL("CREATE INDEX childKind ON events(child,kind,start) WHERE deleted=0")
                db.execSQL("PRAGMA user_version=3")
                db.execSQL("COMMIT")
            } catch (e: Throwable) {
                db.execSQL("ROLLBACK")
                db.close()
                throw e
            }
        }
        if (version < 4) {
            db.execSQL("CREATE TABLE IF NOT EXISTS photos(event TEXT PRIMARY KEY, jpeg TEXT NOT NULL)")
            db.execSQL("PRAGMA user_version=4")
        }
        if (version < 5) {
            // Expand only the previous default. Later selections of 10, 20, 30 must stick.
            db.execSQL(
                """UPDATE family SET payload=json_set(payload, '$.intervals', json('[5,10,15,20,25,30]'))
                   WHERE json_extract(payload, '$.intervals')='[10,20,30]'"""
            )
            db.execSQL("PRAGMA user_version=5")
        }
    }

    private fun <T> query(sql: String, block: (SQLiteStatement) -> T): T =
        db.prepare(sql).use { block(it) }

    private fun revision() =
        query("SELECT revision FROM family") { if (it.step()) it.getLong(0) else 0L }

    internal var revision = 0L
        private set
    fun changed() = revision != revision()

    internal fun event(id: String) = rows("id=?") { it.bindText(1, id) }.singleOrNull()

    fun photo(id: String) = query("SELECT jpeg FROM photos WHERE event=?") {
        it.bindText(1, id)
        if (it.step()) it.getText(0) else null
    }

    internal fun setPhoto(id: String, data: String?) {
        val sql =
            if (data == null) "DELETE FROM photos WHERE event=?" else "INSERT OR REPLACE INTO photos VALUES(?,?)"
        query(sql) {
            it.bindText(1, id)
            if (data != null) it.bindText(2, data)
            it.step()
        }
    }

    private fun metadata() = query("SELECT payload FROM family") {
        if (it.step()) json.decodeFromString<Family>(it.getText(0)) else Family()
    }

    private fun confirm(family: Family, key: String, now: Long) {
        val date = LocalDate.parse(key.substringAfter('/'))
        val (start, end) = family.bounds(date)
        query("INSERT INTO confirmations VALUES(?,?,?,?,?)") {
            it.bindText(1, key.substringBefore('/'))
            it.bindText(2, date.toString())
            it.bindLong(3, start)
            it.bindLong(4, end)
            it.bindLong(5, now)
            it.step()
        }
    }

    private fun rows(sql: String, bind: (SQLiteStatement) -> Unit = {}) =
        query("SELECT payload FROM events WHERE deleted=0 AND $sql") { statement ->
            bind(statement)
            buildList<Event> {
                while (statement.step()) add(json.decodeFromString(statement.getText(0)))
            }
        }

    fun journal(child: String, kinds: List<Kind>, limit: Int? = null): List<Event> {
        val filter = kinds.joinToString { "'${it.name}'" }
        val tail = limit?.let { " LIMIT $it" }.orEmpty()
        return rows("child=? AND kind IN ($filter) ORDER BY start DESC, rowid DESC$tail") {
            it.bindText(
                1,
                child
            )
        }
    }

    fun solids(child: String) = rows(
        """child=? AND kind='FEED'
        AND json_extract(payload,'$.food') IN ('PUREE','MEAL') ORDER BY start, rowid"""
    ) { it.bindText(1, child) }

    fun period(from: Long, until: Long): List<Event> =
        rows("((start>=? AND start<?) OR (finish>? AND start<?)) ORDER BY start, rowid") {
            it.bindLong(1, from)
            it.bindLong(2, until)
            it.bindLong(3, from)
            it.bindLong(4, from)
        }

    fun suggestions(child: String, kind: Kind) = suggestions(listOf(child), kind)

    internal fun suggestions(children: List<String>, kind: Kind): List<Favorite> {
        if (children.isEmpty()) return emptyList()
        val placeholders = children.joinToString { "?" }
        return rows("kind=? AND child IN ($placeholders) ORDER BY start DESC LIMIT 50") { statement ->
            statement.bindText(1, kind.name)
            children.forEachIndexed { index, id -> statement.bindText(index + 2, id) }
        }.map { it.favorite() }.distinct()
    }

    internal fun lastFeed(child: String, before: Long, breastOnly: Boolean = false): Event? {
        val types = if (breastOnly) "('BREAST')" else "('BREAST','MILK','FORMULA')"
        return rows(
            """child=? AND kind='FEED' AND start<? AND json_extract(payload,'$.food') IN $types
            ORDER BY start DESC, rowid DESC LIMIT 1"""
        ) {
            it.bindText(1, child)
            it.bindLong(2, before)
        }.firstOrNull()
    }

    fun firstStart(child: String) =
        query("SELECT MIN(start) FROM events WHERE deleted=0 AND child=?") {
            it.bindText(1, child)
            if (it.step() && !it.isNull(0)) it.getLong(0) else null
        }

    private fun confirmations() = query("SELECT child,date FROM confirmations") { s ->
        buildSet { while (s.step()) add(s.getText(0) + "/" + s.getText(1)) }
    }

    // Include the complete journal, preserving insertion order for simultaneous entries.
    // Keep the read transaction open while the encoder fetches the individual photos.
    internal fun snapshot(write: (Family) -> Unit) {
        db.execSQL("BEGIN")
        try {
            write(metadata().copy(
                events = rows("1 ORDER BY rowid"),
                confirmed = confirmations()
            ))
        } finally {
            db.execSQL("ROLLBACK")
        }
    }

    fun load(now: Long = timestamp()): Family {
        val loadedRevision = revision()
        val family = metadata()
        val confirmed = confirmations()
        val events = buildList {
            addAll(period(now - 15 * 86400, now + 1))
            addAll(rows("1 ORDER BY start DESC LIMIT 5"))
            for (child in family.children) {
                lastFeed(child.id, now + 1)?.let { add(it) }
                lastFeed(child.id, now + 1, breastOnly = true)?.let { add(it) }
                addAll(rows("child=? AND kind IN ('DAY','NIGHT') ORDER BY start DESC LIMIT 1") {
                    it.bindText(1, child.id)
                })
            }
        }.distinctBy { it.id }.sortedBy { it.start }
        revision = loadedRevision
        return family.copy(events = events, confirmed = confirmed)
    }

    // Validate against rows outside the in-memory window, after all edits in this transaction.
    private fun checkOverlap(event: Event) {
        query(
            """SELECT 1 FROM events WHERE deleted=0 AND child=? AND id<>?
            AND kind IN ('DAY','NIGHT') AND start<? AND finish>? LIMIT 1"""
        ) {
            it.bindText(1, event.child)
            it.bindText(2, event.id)
            it.bindLong(3, event.end ?: Long.MAX_VALUE)
            it.bindLong(4, event.start)
            require(!it.step()) { Strings.overlapsAnotherSleep }
        }
    }

    fun save(old: Family, next: Family, now: Long, image: Pair<String, String>? = null) {
        saveWithPhotos(old, next, now, image?.let { mapOf(it) }.orEmpty())
    }

    internal fun saveWithPhotos(old: Family, next: Family, now: Long, photos: Map<String, String>) {
        commit(old, next, now, revision, photos)
    }

    internal fun restore(backup: Backup, expectedRevision: Long, now: Long) {
        commit(Family(), backup.document.family, now, expectedRevision, backup = backup)
    }

    private fun clear() {
        db.execSQL("DELETE FROM photos")
        db.execSQL("DELETE FROM confirmations")
        db.execSQL("DELETE FROM events")
        db.execSQL("DELETE FROM family")
    }

    private fun commit(
        old: Family, next: Family, now: Long, expectedRevision: Long,
        photos: Map<String, String> = emptyMap(), backup: Backup? = null,
    ) {
        db.execSQL("BEGIN IMMEDIATE")
        try {
            check(expectedRevision == revision()) { Strings.logChangedElsewhereReopenTheApp }
            next.validate(now)
            if (backup != null) {
                clear()
                backup.document.photos.forEach { ref ->
                    setPhoto(ref.event, checkNotNull(backup.images.photo(ref.event)))
                }
            }
            val before = old.events.associateBy { it.id }
            val after = next.events.associateBy { it.id }
            if (next.children.isEmpty()) {
                clear()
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
                    val photoData = photos[id]
                    if (photoData != null && event?.hasPhoto == true) {
                        setPhoto(id, photoData)
                    } else if (before[id]?.hasPhoto == true && event?.hasPhoto != true) {
                        setPhoto(id, null)
                    } else if (event?.hasPhoto == true && before[id]?.hasPhoto != true) {
                        require(photo(id) != null) { Strings.couldNotLoadPhoto }
                    }
                    if (before[id] == event) continue
                    query(
                        """INSERT INTO events VALUES(?,?,?,?,1,?,?,?)
                        ON CONFLICT(id) DO UPDATE SET child=excluded.child,start=excluded.start,
                        payload=excluded.payload,version=events.version+1,modified=excluded.modified,
                        author=excluded.author,deleted=excluded.deleted"""
                    ) {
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
                for (child in old.children.filter { c -> next.children.none { it.id == c.id } }) {
                    query("DELETE FROM photos WHERE event IN (SELECT id FROM events WHERE child=?)") {
                        it.bindText(1, child.id)
                        it.step()
                    }
                    query("DELETE FROM events WHERE child=?") {
                        it.bindText(1, child.id)
                        it.step()
                    }
                }
                next.children.forEach { child ->
                    firstStart(child.id)?.let {
                        require(
                            next.today(it).toString() >= child.birth
                        ) { Strings.entryBeforeBirth(child.name) }
                    }
                }
                if (backup == null) {
                    next.events.filter { it.sleep && it != before[it.id] }.forEach(::checkOverlap)
                }
                query("INSERT OR REPLACE INTO family VALUES(1,?,?)") {
                    it.bindText(
                        1,
                        json.encodeToString(next.copy(events = emptyList(), confirmed = emptySet()))
                    )
                    it.bindLong(2, expectedRevision + 1)
                    it.step()
                }
            }
            db.execSQL("COMMIT")
            revision = if (next.children.isEmpty()) 0 else expectedRevision + 1
        } catch (error: Throwable) {
            db.execSQL("ROLLBACK")
            throw error
        }
    }

    override fun close() = db.close()
}
