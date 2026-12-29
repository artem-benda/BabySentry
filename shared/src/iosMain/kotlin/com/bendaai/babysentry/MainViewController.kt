package com.bendaai.babysentry

import androidx.compose.runtime.*
import androidx.compose.ui.window.ComposeUIViewController
import com.bendaai.babysentry.domain.sleep.Reminder
import com.bendaai.babysentry.navigation.AlertAction
import com.bendaai.babysentry.navigation.Alerts

class IosAlerts(
    private val ask: (Boolean) -> Unit,
    private val checkPermission: () -> Unit,
    private val sendTest: () -> Unit,
    private val update: (List<Reminder>) -> Unit,
) : Alerts {
    private var handler: ((List<String>, AlertAction) -> Unit)? = null
    private var pending: Pair<List<String>, AlertAction>? = null

    private var onStatus: ((String) -> Unit)? = null

    override fun status(result: (String) -> Unit) {
        onStatus = result
        checkPermission()
    }

    fun permissionStatus(message: String) {
        onStatus?.invoke(message)
        onStatus = null
    }

    override fun test() = sendTest()
    override fun requestPermission() = ask(false)
    override fun enable() = ask(true)
    override fun replace(reminders: List<Reminder>) = update(reminders)
    override fun listen(handler: ((List<String>, AlertAction) -> Unit)?) {
        this.handler = handler
        if (handler != null) {
            pending?.let { handler(it.first, it.second) }
            pending = null
        }
    }

    fun respond(ids: List<String>, snooze: Boolean, feeding: Boolean) {
        val action = when {
            feeding -> AlertAction.FEED
            snooze -> AlertAction.SNOOZE
            else -> AlertAction.SLEEP
        }
        handler?.invoke(ids, action) ?: run { pending = ids to action }
    }
}

class MotionPreference {
    var reduced by mutableStateOf(false)
}

fun MainViewController(path: String, alerts: IosAlerts, motion: MotionPreference) =
    ComposeUIViewController { App(path, alerts, motion.reduced) }
