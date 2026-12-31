package com.bendaai.babysentry

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.navigation.AlertAction
import com.bendaai.babysentry.navigation.Alerts
import com.bendaai.babysentry.data.BACKUP_EXTENSION
import java.awt.Desktop
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.swing.filechooser.FileNameExtensionFilter
import java.io.ByteArrayOutputStream
import java.awt.image.BufferedImage
import java.awt.RenderingHints
import java.util.Base64
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import java.util.Timer
import javax.swing.JOptionPane
import javax.swing.SwingUtilities
import kotlin.concurrent.schedule

private class DesktopAlerts : Alerts {
    private val preferences =
        java.util.prefs.Preferences.userNodeForPackage(DesktopAlerts::class.java)
    override val systemTag get() = java.util.Locale.getDefault().toLanguageTag()
    override val languageTag: String? get() = preferences.get("language", null)
    override fun saveLanguage(tag: String?) {
        if (tag == null) preferences.remove("language") else preferences.put("language", tag)
    }

    private val cache = Files.createTempDirectory("babysentry-").toFile()
    override val backups = BackupFiles(cache.path, ::pickBackup, ::saveBackup)

    private fun backupChooser() = JFileChooser().apply {
        fileFilter = FileNameExtensionFilter("BabySentry (*.$BACKUP_EXTENSION)", BACKUP_EXTENSION)
    }

    private fun pickBackup() {
        val chooser = backupChooser()
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            backups.open(chooser.selectedFile.absolutePath, temporary = false)
        }
    }

    private fun saveBackup(path: String) {
        val chooser = backupChooser().apply { selectedFile = File(File(path).name) }
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return backups.saved(Strings.canceled)
        val chosen = chooser.selectedFile
        val file = if (chosen.extension.equals(BACKUP_EXTENSION, true)) chosen
            else File("${chosen.path}.$BACKUP_EXTENSION")
        if (file.exists() && JOptionPane.showConfirmDialog(
                null, Strings.replaceFile, "BabySentry", JOptionPane.YES_NO_OPTION
            ) != JOptionPane.YES_OPTION
        ) return backups.saved(Strings.canceled)
        // Write next to the destination first so a failed copy preserves an older backup.
        Thread {
            val result = runCatching {
                val temp = Files.createTempFile(file.absoluteFile.parentFile.toPath(), ".babysentry", ".tmp")
                try {
                    Files.newOutputStream(temp).use { output ->
                        File(path).inputStream().use { it.copyTo(output) }
                    }
                    Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                } finally {
                    Files.deleteIfExists(temp)
                }
                Strings.fileSaved
            }.getOrDefault(Strings.couldNotWriteFile)
            SwingUtilities.invokeLater { backups.saved(result) }
        }.start()
    }

    private val timer = Timer(true)
    private var jobs = listOf<java.util.TimerTask>()
    private var action: ((List<String>, AlertAction) -> Unit)? = null
    override fun listen(handler: ((List<String>, AlertAction) -> Unit)?) {
        action = handler
    }

    override fun pickPhoto(result: (String?) -> Unit) {
        val chooser = JFileChooser()
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return result(null)
        result(runCatching {
            val source = checkNotNull(ImageIO.read(chooser.selectedFile))
            val scale = minOf(1.0, 1024.0 / maxOf(source.width, source.height))
            val image = BufferedImage(
                (source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1), BufferedImage.TYPE_INT_RGB
            )
            val g = image.createGraphics()
            g.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BICUBIC
            )
            g.drawImage(source, 0, 0, image.width, image.height, null)
            g.dispose()
            val out = ByteArrayOutputStream()
            ImageIO.write(image, "jpg", out)
            Base64.getEncoder().encodeToString(out.toByteArray())
        }.getOrDefault(""))
    }

    override fun export(name: String, data: ByteArray, result: (String) -> Unit) {
        val chooser = JFileChooser().apply { selectedFile = File(name) }
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return result(Strings.canceled)
        val file = chooser.selectedFile
        if (file.exists() && JOptionPane.showConfirmDialog(
                null, Strings.replaceFile, "BabySentry",
                JOptionPane.YES_NO_OPTION
            ) != JOptionPane.YES_OPTION
        ) return result(Strings.canceled)
        result(runCatching { file.writeBytes(data); Strings.fileSaved }.getOrDefault(Strings.couldNotWriteFile))
    }

    override fun test() {
        SwingUtilities.invokeLater {
            JOptionPane.showMessageDialog(
                null,
                Strings.babysentryTestNotification
            )
        }
    }

    override fun enable() {
        SwingUtilities.invokeLater {
            JOptionPane.showMessageDialog(
                null,
                Strings.noPermissionNeededKeepTheApp
            )
        }
    }

    override fun replace(reminders: List<Reminder>) {
        jobs.forEach { it.cancel() }
        jobs = reminders.map { reminder ->
            timer.schedule(((reminder.at - timestamp()) * 1000).coerceAtLeast(0)) {
                SwingUtilities.invokeLater {
                    if (reminder.feeding) {
                        val open = JOptionPane.showOptionDialog(
                            null,
                            Strings.feedingReminder0(reminder.names),
                            "BabySentry",
                            JOptionPane.DEFAULT_OPTION,
                            JOptionPane.INFORMATION_MESSAGE,
                            null,
                            arrayOf(Strings.openFeeding, Strings.close),
                            null
                        )
                        if (open == 0) action?.invoke(reminder.ids, AlertAction.FEED)
                        return@invokeLater
                    }
                    val result = JOptionPane.showOptionDialog(
                        null,
                        Strings.timeToGetReadyForBedFormatted(reminder.names),
                        "BabySentry",
                        JOptionPane.DEFAULT_OPTION,
                        JOptionPane.INFORMATION_MESSAGE,
                        null,
                        arrayOf(Strings.asleep, Strings.in10Minutes, Strings.close),
                        null
                    )
                    if (result in 0..1) action?.invoke(
                        reminder.ids,
                        if (result == 1) AlertAction.SNOOZE else AlertAction.SLEEP
                    )
                }
            }
        }
    }

    fun close() {
        timer.cancel()
        cache.deleteRecursively()
    }
}

fun main(args: Array<String>) = application {
    val alerts = remember { DesktopAlerts() }
    val path = remember {
        val folder = File(System.getProperty("user.home"), ".babysentry")
        folder.mkdirs()
        File(folder, "family.db").absolutePath
    }
    DisposableEffect(alerts) {
        args.firstOrNull { File(it).extension.equals(BACKUP_EXTENSION, true) }?.let {
            alerts.backups.open(File(it).absolutePath, temporary = false)
        }
        val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
        if (desktop?.isSupported(Desktop.Action.APP_OPEN_FILE) == true) {
            desktop.setOpenFileHandler { event ->
                event.files.firstOrNull()?.let { alerts.backups.open(it.absolutePath, temporary = false) }
            }
        }
        onDispose { alerts.close() }
    }
    val icon = remember {
        val bytes = DesktopAlerts::class.java.getResource("/babysentry.png")!!.readBytes()
        BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
    }
    Window(onCloseRequest = ::exitApplication, title = "BabySentry", icon = icon) {
        App(path, alerts)
    }
}
