package com.bendaai.babysentry.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bendaai.babysentry.*
import com.bendaai.babysentry.data.*
import com.bendaai.babysentry.navigation.Alerts
import com.bendaai.babysentry.ui.components.*

@Composable
internal fun BackupPanel(files: BackupFiles) {
    Panel {
        Heading(Strings.backup)
        Hint(Strings.backupDescription)
        Action(Strings.createBackup, Modifier.fillMaxWidth(), primary = true) { files.create() }
        Action(Strings.openBackup, Modifier.fillMaxWidth()) { files.pick() }
    }
}

@Composable
internal fun BackupDialogs(
    files: BackupFiles, alerts: Alerts, path: String, db: Database, onRestored: () -> Unit
) {
    val request = files.request
    var preview by remember { mutableStateOf<BackupPreview?>(null) }
    LaunchedEffect(request) {
        if (request != null) {
            files.process(request, alerts, path, db.revision, onRestored) { prompt ->
                preview = prompt
                try {
                    prompt.decision.await()
                } finally {
                    preview = null
                }
            }
        }
    }

    val prompt = preview
    if (prompt != null) {
        RestoreDialog(prompt.document, alerts.widgetsSupported) { prompt.decision.complete(it) }
    } else if (request != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(Strings.backup) },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = {}
        )
    } else files.message?.let { message ->
        AlertDialog(
            { files.message = null },
            title = { Text(Strings.backup) },
            text = { Text(message) },
            confirmButton = { TextButton({ files.message = null }) { Text(Strings.close) } }
        )
    }
}

@Composable
private fun RestoreDialog(document: BackupDocument, widgetsSupported: Boolean, decide: (Boolean) -> Unit) {
    val family = document.family
    AlertDialog(
        { decide(false) },
        title = { Text(Strings.restoreBackup) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(document.createdAt.stamp(family.zone) + " · " + family.zoneId)
                Text(family.children.joinToString { it.name }, maxLines = 3)
                Text(Strings.backupCounts(document.entryCount, document.photos.size))
                if (widgetsSupported && family.widgets) Text(Strings.widgetPrivacy)
                Text(Strings.backupReplaceWarning, color = colors.error)
            }
        },
        confirmButton = { TextButton({ decide(true) }) { Text(Strings.restore) } },
        dismissButton = { TextButton({ decide(false) }) { Text(Strings.cancel) } }
    )
}
