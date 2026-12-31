package com.bendaai.babysentry

import android.Manifest
import android.app.*
import android.content.*
import android.os.Build
import android.net.Uri
import java.io.File
import com.bendaai.babysentry.data.BACKUP_MIME
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.Base64
import androidx.activity.result.contract.ActivityResultContracts
import java.io.ByteArrayOutputStream
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.provider.Settings
import com.bendaai.babysentry.domain.sleep.*
import com.bendaai.babysentry.data.Database
import kotlin.concurrent.thread
import com.bendaai.babysentry.navigation.AlertAction
import com.bendaai.babysentry.navigation.Alerts

private const val FEED_CHANNEL = "feeding"
private const val CHANNEL = "bedtime"
private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

private val Context.preferencesForLanguage get() = getSharedPreferences("interface", Context.MODE_PRIVATE)

internal fun Context.initializeLanguage() {
    Languages.configure(resources.configuration.locales[0].toLanguageTag(), preferencesForLanguage.getString("language", null))
}

class MainActivity : ComponentActivity(), Alerts {
    override val systemTag get() = resources.configuration.locales[0].toLanguageTag()
    override val languageTag get() = preferencesForLanguage.getString("language", null)
    override fun saveLanguage(tag: String?) {
        preferencesForLanguage.edit().putString("language", tag).apply()
    }

    private var handler: ((List<String>, AlertAction) -> Unit)? = null

    private var photoResult: ((String?) -> Unit)? = null
    private val photos = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val callback = photoResult ?: return@registerForActivityResult
        photoResult = null
        if (uri == null) callback(null) else thread {
            val value = runCatching {
                val source = ImageDecoder.createSource(contentResolver, uri)
                val image = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val scale = 1024.0 / maxOf(info.size.width, info.size.height)
                    if (scale < 1) decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                val bytes = ByteArrayOutputStream()
                image.compress(Bitmap.CompressFormat.JPEG, 82, bytes)
                Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
            }.getOrDefault("")
            runOnUiThread { callback(value) }
        }
    }

    override fun pickPhoto(result: (String?) -> Unit) {
        photoResult = result
        photos.launch(arrayOf("image/*"))
    }

    override val backups by lazy {
        BackupFiles(cacheDir.absolutePath, { openBackup.launch(arrayOf("*/*")) }, ::saveBackup)
    }

    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readBackup(uri)
    }

    private fun readBackup(uri: Uri) {
        thread {
            val path = runCatching {
                require(uri.scheme == ContentResolver.SCHEME_CONTENT)
                val temp = File.createTempFile("restore-", ".tmp", cacheDir)
                try {
                    checkNotNull(contentResolver.openInputStream(uri)).use { input ->
                        temp.outputStream().use { input.copyTo(it) }
                    }
                    temp.absolutePath
                } catch (error: Exception) {
                    temp.delete()
                    throw error
                }
            }.getOrNull()
            runOnUiThread {
                if (isDestroyed) path?.let { File(it).delete() }
                else backups.open(path, temporary = true)
            }
        }
    }

    private var pendingBackup: File? = null
    private val createBackup = registerForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME)) { uri ->
        val file = pendingBackup ?: return@registerForActivityResult
        pendingBackup = null
        fun finishBackup(message: String) {
            // The picker can outlive the Activity that prepared this copy.
            file.delete()
            backups.saved(message)
        }
        if (uri == null) finishBackup(Strings.canceled) else thread {
            val saved = runCatching {
                checkNotNull(contentResolver.openOutputStream(uri, "wt")).use { output ->
                    file.inputStream().use { it.copyTo(output) }
                }
            }
            runOnUiThread { finishBackup(if (saved.isSuccess) Strings.fileSaved else Strings.couldNotWriteFile) }
        }
    }

    private fun saveBackup(path: String) {
        pendingBackup = File(path)
        createBackup.launch(File(path).name)
    }

    private var pendingFile: Pair<ByteArray, (String) -> Unit>? = null
    private val documents = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { response ->
        val (bytes, callback) = pendingFile ?: return@registerForActivityResult
        pendingFile = null
        val uri = response.data?.data
        if (response.resultCode != RESULT_OK || uri == null) callback(Strings.canceled) else thread {
            val saved = runCatching { checkNotNull(contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) } }
            runOnUiThread { callback(if (saved.isSuccess) Strings.fileSaved else Strings.couldNotWriteFile) }
        }
    }

    override fun export(name: String, data: ByteArray, result: (String) -> Unit) {
        pendingFile = data to result
        documents.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (name.endsWith(".pdf")) "application/pdf" else "text/csv"
            putExtra(Intent.EXTRA_TITLE, name)
        })
    }

    override val widgetsSupported = true
    override fun publish(family: Family) = publishWidgets(family)

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingBackup?.let { outState.putString("backupFileName", it.name) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        pendingBackup = savedInstanceState?.getString("backupFileName")?.let { File(cacheDir, it) }
        val file = getDatabasePath("family.db")
        file.parentFile?.mkdirs()
        setContent { App(file.absolutePath, this@MainActivity) }
    }

    private var requested = false

    override fun requestPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !requested &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requested = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            sendBroadcast(Intent(this, SleepWidget::class.java)
                .setAction(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE))
        }
    }

    override fun enable() {
        val alreadyRequested = requested
        requestPermission()
        if (alreadyRequested == requested) {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    override fun status(result: (String) -> Unit) {
        val manager = getSystemService(NotificationManager::class.java)
        result(when {
            !manager.areNotificationsEnabled() -> Strings.systemNotificationsBlocked
            manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE ->
                Strings.bedtimeChannelDisabled
            manager.getNotificationChannel(FEED_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE ->
                Strings.feedingChannelDisabled
            else -> Strings.notificationsAllowed
        })
    }

    override fun test() {
        val manager = getSystemService(NotificationManager::class.java)
        check(manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE) {
            Strings.allowNotificationsInAndroidSettings
        }
        manager.notify(10, Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_sleep)
            .setContentTitle("BabySentry").setContentText(Strings.testNotification).setAutoCancel(true).build())
    }

    override fun listen(handler: ((List<String>, AlertAction) -> Unit)?) {
        this.handler = handler
        if (handler != null) consume(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consume(intent)
    }

    private fun consume(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW) {
            val uri = intent.data ?: return
            intent.data = null
            readBackup(uri)
            return
        }
        val ids = intent.getStringArrayListExtra("children") ?: return
        intent.removeExtra("children")
        handler?.invoke(ids, when (intent.action) {
            "feed" -> AlertAction.FEED
            "snooze" -> AlertAction.SNOOZE
            else -> AlertAction.SLEEP
        })
    }

    override fun replace(reminders: List<Reminder>) = scheduleAlarms(reminders)
}

class RestoreReminders : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.initializeLanguage()
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val file = context.getDatabasePath("family.db")
        if (!file.exists()) return
        val pending = goAsync()
        thread {
            try {
                val db = Database(file.absolutePath)
                try {
                    val family = db.load()
                    context.scheduleAlarms(family.schedule(timestamp()))
                    context.publishWidgets(family)
                } finally {
                    db.close()
                }
            } catch (error: Exception) {
                android.util.Log.e("BabySentry", Strings.restoreFailed, error)
            } finally {
                pending.finish()
            }
        }
    }
}

internal fun Context.scheduleAlarms(reminders: List<Reminder>) {
    val alarms = getSystemService(AlarmManager::class.java)
    val notifications = getSystemService(NotificationManager::class.java)
    notifications.createNotificationChannel(NotificationChannel(CHANNEL,Strings.bedtime,NotificationManager.IMPORTANCE_DEFAULT))
    notifications.createNotificationChannel(NotificationChannel(FEED_CHANNEL, Strings.feeding, NotificationManager.IMPORTANCE_DEFAULT))
    // At most one sleep and one feeding reminder per child.
    for (index in 0..5) {
        val reminder = reminders.getOrNull(index)
        val message = Intent(this, BedtimeReceiver::class.java).putExtra("index",index)
        if (reminder != null) {
            message.putStringArrayListExtra("children",ArrayList(reminder.ids))
            message.putExtra("names", reminder.names)
            message.putExtra("feeding", reminder.feeding)
        }
        val pending = PendingIntent.getBroadcast(this,index,message,FLAGS)
        alarms.cancel(pending)
        notifications.cancel(index)
        if (reminder != null) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,reminder.at*1000,pending)
    }
}

class BedtimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.initializeLanguage()
        val index = intent.getIntExtra("index",0)
        val ids = intent.getStringArrayListExtra("children") ?: return
        fun open(action: String) = PendingIntent.getActivity(context,index,
            Intent(context,MainActivity::class.java).setAction(action)
                .putStringArrayListExtra("children",ids)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), FLAGS)
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        val feeding = intent.getBooleanExtra("feeding", false)
        val notification = Notification.Builder(context, if (feeding) FEED_CHANNEL else CHANNEL)
            .setSmallIcon(R.drawable.ic_sleep)
            .setContentTitle(if (feeding) Strings.feedingReminder else Strings.timeToGetReadyForBed)
            .setContentText(intent.getStringExtra("names"))
            .setAutoCancel(true)
            .setContentIntent(open(if (feeding) "feed" else "sleep"))
        if (!feeding) {
            notification.addAction(Notification.Action.Builder(null, Strings.asleep, open("sleep")).build())
                .addAction(Notification.Action.Builder(null, Strings.in10Minutes, open("snooze")).build())
        }
        manager.notify(index, notification.build())
    }
}
