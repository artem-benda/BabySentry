package com.bendaai.babysentry

import com.bendaai.babysentry.data.Backup
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.data.writeBackup
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.Alerts
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlinx.io.Buffer
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.json.*
import kotlin.test.*

class BackupTest {
    private val now = 1767225600L
    private val child = Child(
        name = "Миша 🐣", birth = "2024-06-01", slot = 1,
        nursing = NursingTimer(now - 300, BreastSide.LEFT)
    )
    private val milestone = Event(
        child = child.id, kind = Kind.MILESTONE, start = now - 100 * 86400,
        title = "Зуб", note = "один\nдва", hasPhoto = true
    )
    private val jpeg = "/9j/2Q=="
    private val family = Family(
        zoneId = "Europe/Moscow", children = listOf(child), widgets = true, light = true,
        intervals = listOf(3, 10, 45), disabledIntervals = listOf(7, 20),
        sleepGuide = SleepGuide.NSF, paletteId = "nord",
        confirmed = setOf("${child.id}/2025-11-30"),
        events = listOf(milestone) + (1..9).map {
            Event(child = child.id, kind = Kind.DIAPER, diaper = Diaper.WET, start = now - 500)
        } + Event(child = child.id, kind = Kind.NIGHT, start = now - 100, pauses = listOf(Pause(now - 5)))
    )

    private fun export() = Database(":memory:").use { db ->
        val deleted = milestone.copy(id = uid(), title = "deleted", hasPhoto = false)
        val before = family.copy(events = family.events + deleted)
        db.save(db.load(now), before, now, milestone.id to jpeg)
        db.save(before, family, now)
        assertFalse(milestone in db.load(now).events)
        val data = Buffer()
        db.writeBackup(data, "es", now)
        data.readString()
    }

    private fun read(text: String) = Backup.read(Buffer().apply { writeString(text) }, now)

    @Test
    fun fullHistoryPhotosTimersLanguageAndSettingsSurviveReplacement() {
        val text = export()
        assertFalse(text.contains("deleted"))
        assertEquals(1, Json.parseToJsonElement(text).jsonObject.getValue("version").jsonPrimitive.int)
        Database(":memory:").use { db ->
            val oldChild = Child(name = "Old", slot = 0, birth = child.birth)
            val old = milestone.copy(child = oldChild.id, id = uid())
            val before = Family(children = listOf(oldChild), events = listOf(old))
            db.save(db.load(now), before, now, old.id to jpeg)
            read(text).use { preview ->
                assertEquals(family, preview.document.family)
                assertEquals("es", preview.document.language)
                assertEquals(now, preview.document.createdAt)
                assertEquals(before, db.load(now))
                db.restore(preview, db.revision, now)
            }
            assertEquals(2, db.revision)
            assertNull(db.photo(old.id))
            assertEquals(jpeg, db.photo(milestone.id))
            val restored = db.load(now)
            assertEquals(family, restored.copy(events = db.period(0, now + 1)))
            db.save(restored, restored.copy(light = false), now)
            assertFalse(db.load(now).light)
        }
    }

    @Test
    fun previousBackupsUseWhoByDefault() {
        val root = Json.parseToJsonElement(export()).jsonObject
        val old = JsonObject(root.getValue("family").jsonObject - "sleepGuide")
        read(JsonObject(root + ("family" to old)).toString()).use {
            assertEquals(SleepGuide.WHO, it.document.family.sleepGuide)
        }
    }

    @Test
    fun previousBackupsKeepUncheckedDefaultIntervals() {
        val root = Json.parseToJsonElement(export()).jsonObject
        val family = root.getValue("family").jsonObject
        val old = JsonObject((family - "disabledIntervals") + ("intervals" to JsonArray(listOf(JsonPrimitive(10)))))
        read(JsonObject(root + ("family" to old)).toString()).use {
            assertEquals(listOf(10), it.document.family.intervals)
            assertEquals(quickTimeIntervals, it.document.family.allIntervals)
        }
    }

    @Test
    fun invalidIncompleteAndNewerBackupsAreRejected() {
        val text = export()
        val root = Json.parseToJsonElement(text).jsonObject
        val data = root.getValue("family").jsonObject
        val rows = data.getValue("events").jsonArray
        val duplicate = JsonArray(rows.dropLast(1) + rows[1])
        fun replaceFamily(key: String, value: JsonElement) =
            JsonObject(root + ("family" to JsonObject(data + (key to value)))).toString()
        for (invalid in listOf(
            "{}", text.dropLast(1), text + "garbage",
            text.replace("\"BabySentry\"", "\"Other\""),
            text.replace("\"version\":1", "\"version\":2"),
            text.replace("\"slot\":1", "\"slot\":4"),
            text.replace(jpeg, "not-base64"),
            text.replace("2025-11-30", "bad-date"),
            replaceFamily("events", duplicate),
            replaceFamily("intervals", JsonArray(listOf(JsonPrimitive(7)))),
            replaceFamily("disabledIntervals", JsonArray(listOf(JsonPrimitive(0)))),
            replaceFamily("events", JsonArray(emptyList())),
            replaceFamily("children", JsonArray(emptyList())),
            JsonObject(root + ("photos" to JsonArray(emptyList()))).toString()
        )) {
            assertNotEquals(text, invalid)
            assertFails { read(invalid).close() }
        }
    }

    @Test
    fun changedJournalAndInterruptedPhotoRestoreKeepTheOriginal() {
        val data = export()
        Database(":memory:").use { db ->
            val original = Family(children = listOf(child), events = listOf(milestone))
            val initial = db.load(now)
            val revision = db.revision
            read(data).use { backup ->
                db.save(initial, original, now, milestone.id to jpeg)
                assertFails { db.restore(backup, revision, now) }
                assertEquals(original, db.load(now))
                // Simulate an image disappearing after the preview, after DELETE has run.
                backup.images.setPhoto(milestone.id, null)
                assertFails { db.restore(backup, db.revision, now) }
            }
            assertEquals(original, db.load(now))
            assertEquals(jpeg, db.photo(milestone.id))
            assertEquals(1, db.revision)
        }
    }

    @Test
    fun filePickerAndColdStartUseTheSameConfirmationAndKeepSourceFile() = runBlocking {
        Languages.configure("en-US", null)
        val dir = Files.createTempDirectory("backup-test").toFile()
        try {
            val journal = File(dir, "journal.db").path
            val copy = File(dir, "copy.babysentry")
            val target = File(dir, "new.db").path
            val alerts = object : Alerts {
                override var languageTag: String? = "ru"
                override fun saveLanguage(tag: String?) {
                    languageTag = tag
                }
            }
            Database(journal).use { db ->
                db.save(db.load(now), family, now, milestone.id to jpeg)
            }
            var restored = false
            lateinit var files: BackupFiles
            files = BackupFiles(
                dir.path,
                choose = { files.open(copy.path, temporary = false) },
                save = { path ->
                    assertEquals("babysentry", File(path).extension)
                    File(path).copyTo(copy)
                    files.saved(Strings.fileSaved)
                    assertFalse(File(path).exists())
                }
            )
            files.create()
            files.process(assertNotNull(files.request), alerts, journal, 1, { fail() }) { fail() }
            assertEquals(Strings.fileSaved, files.message)
            alerts.languageTag = null
            files.pick()
            files.process(assertNotNull(files.request), alerts, target, 0, { fail() }) { prompt ->
                assertEquals(family, prompt.document.family)
                false
            }
            assertNull(alerts.languageTag)
            assertFalse(File(target).exists())
            assertTrue(copy.exists())
            val incoming = copy.copyTo(File(dir, "incoming.tmp"))
            val launch = BackupFiles(dir.path, {}, {})
            launch.open(incoming.path, temporary = true)
            launch.process(assertNotNull(launch.request), alerts, target, 0, { restored = true }) {
                incoming.writeText("modified after preview")
                true
            }
            assertTrue(restored)
            assertEquals("Дневник восстановлен.", launch.message)
            assertEquals("ru", alerts.languageTag)
            assertFalse(incoming.exists())
            Database(target).use { db ->
                assertEquals(family, db.load(now).copy(events = db.period(0, now + 1)))
                assertEquals(jpeg, db.photo(milestone.id))
            }
        } finally {
            Languages.configure("en-US", null)
            dir.deleteRecursively()
        }
    }
}
