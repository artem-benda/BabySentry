package com.bendaai.babysentry

import androidx.compose.runtime.*
import platform.Foundation.*
import androidx.compose.ui.window.ComposeUIViewController
import com.bendaai.babysentry.domain.sleep.*
import kotlin.io.encoding.Base64
import com.bendaai.babysentry.navigation.AlertAction
import com.bendaai.babysentry.navigation.Alerts

class IosAlerts(
    private val ask: (Boolean) -> Unit,
    private val checkPermission: () -> Unit,
    private val sendTest: () -> Unit,
    private val update: (List<Reminder>) -> Unit,
    private val choose: () -> Unit,
    chooseBackup: () -> Unit,
    saveBackup: (String) -> Unit,
    private val saveFile: (String, String) -> Unit,
    private val snapshot: (String) -> Unit,
) : Alerts {
    override val backups = BackupFiles(NSTemporaryDirectory(), chooseBackup, saveBackup)

    fun receiveBackup(path: String?) = backups.open(path, temporary = true)
    fun backupSaved(message: String) = backups.saved(message)

    private val preferences = NSUserDefaults.standardUserDefaults
    override val systemTag get() = NSLocale.preferredLanguages.firstOrNull() as? String ?: "en-US"
    override val languageTag get() = preferences.stringForKey("language")
    override fun saveLanguage(tag: String?) {
        if (tag == null) preferences.removeObjectForKey("language")
        else preferences.setObject(tag, forKey = "language")
    }

    init {
        Languages.configure(systemTag, languageTag)
    }

    private var handler: ((List<String>, AlertAction) -> Unit)? = null
    private var pending: Pair<List<String>, AlertAction>? = null

    private var onStatus: ((String) -> Unit)? = null

    private var onPhoto: ((String?) -> Unit)? = null
    private var onFile: ((String) -> Unit)? = null

    override fun pickPhoto(result: (String?) -> Unit) {
        onPhoto = result
        choose()
    }

    fun picked(value: String?) {
        onPhoto?.invoke(value)
        onPhoto = null
    }

    override fun export(name: String, data: ByteArray, result: (String) -> Unit) {
        onFile = result
        saveFile(name, Base64.encode(data))
    }

    fun exported(message: String) {
        onFile?.invoke(message)
        onFile = null
    }

    override val widgetsSupported = true
    override fun publish(family: Family) = snapshot(widgetJson(family))

    fun quickAction(path: String, child: String, token: String, operation: String): Boolean =
        runCatching {
            val family = performQuickChange(path, child, token, operation)
            replace(family.schedule(timestamp()))
            publish(family)
        }.isSuccess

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
