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
import java.io.File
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
            val image = BufferedImage((source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1), BufferedImage.TYPE_INT_RGB)
            val g = image.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.drawImage(source, 0, 0, image.width, image.height, null)
            g.dispose()
            val out = ByteArrayOutputStream()
            ImageIO.write(image, "jpg", out)
            Base64.getEncoder().encodeToString(out.toByteArray())
        }.getOrDefault(""))
    }

    override fun export(name: String, data: ByteArray, result: (String) -> Unit) {
        val chooser = JFileChooser().apply { selectedFile = File(name) }
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return result("Отменено")
        val file = chooser.selectedFile
        if (file.exists() && JOptionPane.showConfirmDialog(null, "Заменить файл?", "BabySentry",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return result("Отменено")
        result(runCatching { file.writeBytes(data); "Файл сохранён" }.getOrDefault("Ошибка записи файла"))
    }

    override fun test() {
        SwingUtilities.invokeLater { JOptionPane.showMessageDialog(null, "BabySentry · Тестовое уведомление") }
    }

    override fun enable() {
        SwingUtilities.invokeLater { JOptionPane.showMessageDialog(null, "Отдельное разрешение не требуется. Оставьте приложение открытым.") }
    }

    override fun replace(reminders: List<Reminder>) {
        jobs.forEach { it.cancel() }
        jobs = reminders.map { reminder ->
            timer.schedule(((reminder.at - timestamp()) * 1000).coerceAtLeast(0)) {
                SwingUtilities.invokeLater {
                    if (reminder.feeding) {
                        val open = JOptionPane.showOptionDialog(null, "Напоминание о кормлении • ${reminder.names}",
                            "BabySentry", JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null,
                            arrayOf("Открыть питание", "Закрыть"), null)
                        if (open == 0) action?.invoke(reminder.ids, AlertAction.FEED)
                        return@invokeLater
                    }
                    val result = JOptionPane.showOptionDialog(null, "Пора готовиться ко сну • ${reminder.names}",
                        "BabySentry", JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null,
                        arrayOf("Уснул", "Через 10 минут", "Закрыть"), null)
                    if (result in 0..1) action?.invoke(reminder.ids, if (result == 1) AlertAction.SNOOZE else AlertAction.SLEEP)
                }
            }
        }
    }

    fun close() = timer.cancel()
}

fun main() = application {
    val alerts = remember { DesktopAlerts() }
    val path = remember {
        val folder = File(System.getProperty("user.home"),".babysentry")
        folder.mkdirs()
        File(folder,"family.db").absolutePath
    }
    DisposableEffect(Unit) { onDispose { alerts.close() } }
    val icon = remember {
        val bytes = DesktopAlerts::class.java.getResource("/babysentry.png")!!.readBytes()
        BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
    }
    Window(onCloseRequest = ::exitApplication, title = "BabySentry", icon = icon) {
        App(path,alerts)
    }
}
