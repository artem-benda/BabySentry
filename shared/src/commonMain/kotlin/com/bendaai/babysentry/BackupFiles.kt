package com.bendaai.babysentry

import androidx.compose.runtime.*
import com.bendaai.babysentry.data.*
import com.bendaai.babysentry.domain.sleep.timestamp
import com.bendaai.babysentry.domain.sleep.uid
import com.bendaai.babysentry.navigation.Alerts
import kotlinx.coroutines.*
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

internal class BackupPreview(val document: BackupDocument) {
    val decision = CompletableDeferred<Boolean>()
}

/** Native pickers deliver files here, including when a document launches the app. */
class BackupFiles(
    private val cacheDirectory: String,
    private val choose: () -> Unit,
    private val save: (String) -> Unit,
) {
    internal class Request(val path: String?, val temporary: Boolean = false)

    internal var request by mutableStateOf<Request?>(null)
    internal var message by mutableStateOf<String?>(null)
    private var outgoing: Path? = null

    internal fun pick() {
        runCatching { choose() }.onFailure { message = Strings.invalidBackup }
    }

    fun open(path: String?, temporary: Boolean) {
        if (path == null) {
            message = Strings.invalidBackup
        } else if (request == null) {
            request = Request(path, temporary)
        } else if (temporary) {
            deleteTemporary(Path(path))
        }
    }

    internal fun create() {
        if (outgoing == null && request == null) request = Request(null)
    }

    internal suspend fun process(
        job: Request, alerts: Alerts, databasePath: String, revision: Long,
        onRestored: () -> Unit, confirm: suspend (BackupPreview) -> Boolean
    ) {
        try {
            if (job.path == null) createFile(databasePath, alerts.languageTag)
            else restoreFile(job.path, databasePath, revision, confirm) { language ->
                // Language is the only preference stored outside SQLite.
                runCatching { alerts.saveLanguage(language) }
                Languages.configure(alerts.systemTag, alerts.languageTag)
                onRestored()
                message = Strings.backupRestored
            }
        } finally {
            if (job.temporary && job.path != null) deleteTemporary(Path(job.path))
            request = null
        }
    }

    private suspend fun createFile(databasePath: String, language: String?) {
        val date = kotlin.time.Clock.System.now().toString().take(10)
        val file = Path(cacheDirectory, "BabySentry-$date-${uid().take(8)}.$BACKUP_EXTENSION")
        outgoing = file
        try {
            withContext(Dispatchers.Default) {
                Database(databasePath).use { db ->
                    SystemFileSystem.sink(file).buffered().use {
                        db.writeBackup(it, language, timestamp())
                    }
                }
            }
            save(file.toString())
        } catch (error: Exception) {
            saved(Strings.couldNotWriteFile)
            if (error is CancellationException) throw error
        }
    }

    private suspend fun restoreFile(
        input: String, databasePath: String, revision: Long,
        confirm: suspend (BackupPreview) -> Boolean, restored: (String?) -> Unit,
    ) {
        var staged: Backup? = null
        var confirmed = false
        try {
            withContext(Dispatchers.Default) {
                SystemFileSystem.source(Path(input)).buffered().use {
                    staged = Backup.read(it, timestamp())
                }
            }
            val backup = checkNotNull(staged)
            confirmed = confirm(BackupPreview(backup.document))
            if (!confirmed) return
            withContext(Dispatchers.Default) {
                Database(databasePath).use { it.restore(backup, revision, timestamp()) }
            }
            restored(backup.document.language)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            message = if (confirmed) Strings.backupRestoreFailed else Strings.invalidBackup
        } finally {
            staged?.close()
        }
    }

    fun saved(message: String) {
        outgoing?.let(::deleteTemporary)
        outgoing = null
        this.message = message
    }

    private fun deleteTemporary(path: Path) {
        runCatching { SystemFileSystem.delete(path, mustExist = false) }
    }
}
