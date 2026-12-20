package com.bendaai.babysentry

import androidx.compose.ui.window.ComposeUIViewController
import com.bendaai.babysentry.domain.sleep.Reminder
import com.bendaai.babysentry.navigation.Alerts

class IosAlerts(
    private val requestPermission: () -> Unit,
    private val update: (List<Reminder>) -> Unit,
) : Alerts {
    private var handler: ((List<String>, Boolean) -> Unit)? = null
    private var pending: Pair<List<String>,Boolean>? = null

    override fun enable() = requestPermission()
    override fun replace(reminders: List<Reminder>) = update(reminders)
    override fun listen(handler: ((List<String>, Boolean) -> Unit)?) {
        this.handler = handler
        if (handler != null) {
            pending?.let { handler(it.first, it.second) }
            pending = null
        }
    }

    fun respond(ids: List<String>, snooze: Boolean) {
        handler?.invoke(ids, snooze) ?: run { pending = ids to snooze }
    }
}

fun MainViewController(path: String, alerts: IosAlerts) = ComposeUIViewController { App(path, alerts) }
