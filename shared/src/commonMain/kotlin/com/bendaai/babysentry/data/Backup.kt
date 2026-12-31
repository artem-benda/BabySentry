@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.bendaai.babysentry.data

import com.bendaai.babysentry.AppLanguage
import com.bendaai.babysentry.domain.sleep.*
import kotlinx.io.Sink
import kotlinx.io.Source
import kotlinx.serialization.*
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.io.decodeFromSource
import kotlinx.serialization.json.io.encodeToSink
import kotlinx.serialization.modules.SerializersModule
import kotlin.io.encoding.Base64

const val BACKUP_EXTENSION = "babysentry"
const val BACKUP_MIME = "application/vnd.bendaai.babysentry+json"
private const val FORMAT = "BabySentry"
private const val VERSION = 1

@Serializable
internal data class BackupDocument(
    val format: String,
    val version: Int,
    val createdAt: Long,
    val language: String?,
    val family: Family,
    val entryCount: Int,
    val photos: List<@Contextual PhotoRef>,
) {
    fun validate(now: Long) {
        require(format == FORMAT && version == VERSION)
        require(language == null || AppLanguage.entries.any { it.tag == language })
        require(createdAt > 0 && family.today(createdAt).year in 1..9999)
        require(family.id.isNotBlank() && family.children.isNotEmpty())
        val ids = family.children.map { it.id }.toSet()
        require(ids.size == family.children.size && ids.all { it.isNotBlank() && '/' !in it })
        require(family.children.all { it.slot in 0..2 })
        require(family.shortcuts.toSet().size == 3 && family.shortcuts.size == 3)
        require(family.intervals.all { it in listOf(5, 10, 15, 20, 30) })
        require(ids.containsAll(family.snoozed.keys))
        for (key in family.confirmed) {
            require(key.substringBefore('/') in ids && '/' in key)
            parseDate(key.substringAfter('/'), "")
        }
        require(entryCount == family.events.size)
        val eventIds = mutableSetOf<String>()
        val images = mutableSetOf<String>()
        for (event in family.events) {
            require(event.id.isNotBlank() && eventIds.add(event.id))
            if (event.hasPhoto) images.add(event.id)
        }
        require(photos.size == images.size && photos.all { images.remove(it.event) })
        family.validate(now)
    }
}

// Read and write a single JPEG at a time. While the preview is open, the decoded
// photos live in an isolated temporary SQLite database, never in the live journal.
internal class PhotoRef(val event: String)

@Serializable
private data class Photo(val event: String, val jpeg: String)

private class PhotoSerializer(private val db: Database) : KSerializer<PhotoRef> {
    override val descriptor = Photo.serializer().descriptor

    override fun serialize(encoder: Encoder, value: PhotoRef) {
        val photo = Photo(value.event, checkNotNull(db.photo(value.event)))
        encoder.encodeSerializableValue(Photo.serializer(), photo)
    }

    override fun deserialize(decoder: Decoder): PhotoRef {
        val photo = decoder.decodeSerializableValue(Photo.serializer())
        val bytes = Base64.decode(photo.jpeg)
        require(bytes.size >= 4 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() &&
                bytes[bytes.lastIndex - 1] == 0xff.toByte() && bytes.last() == 0xd9.toByte())
        db.setPhoto(photo.event, photo.jpeg)
        return PhotoRef(photo.event)
    }
}

private fun backupJson(db: Database) = Json {
    encodeDefaults = true
    serializersModule = SerializersModule { contextual(PhotoRef::class, PhotoSerializer(db)) }
}

internal fun Database.writeBackup(output: Sink, language: String?, now: Long) = snapshot { family ->
    val photos = family.events.filter { it.hasPhoto }.map { PhotoRef(it.id) }
    val document = BackupDocument(FORMAT, VERSION, now, language, family, family.events.size, photos)
    document.validate(now)
    backupJson(this).encodeToSink(document, output)
}

internal class Backup private constructor(val document: BackupDocument, val images: Database) : AutoCloseable {
    override fun close() = images.close()

    companion object {
        fun read(input: Source, now: Long): Backup {
            // An empty SQLite filename creates a private database deleted on close.
            val images = Database("")
            try {
                val document = backupJson(images).decodeFromSource<BackupDocument>(input)
                document.validate(now)
                return Backup(document, images)
            } catch (error: Throwable) {
                images.close()
                throw error
            }
        }
    }
}
