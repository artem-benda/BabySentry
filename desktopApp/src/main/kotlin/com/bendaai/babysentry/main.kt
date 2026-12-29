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
