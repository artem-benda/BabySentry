package com.bendaai.babysentry

import android.Manifest
import android.app.*
import android.content.*
import android.os.Build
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

class MainActivity : ComponentActivity(), Alerts {
    private var handler: ((List<String>, AlertAction) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val file = getDatabasePath("family.db")
        file.parentFile?.mkdirs()
        setContent { App(file.absolutePath, this@MainActivity) }
    }

    private var requested = false

    override fun requestPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !requested &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requested = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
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
            !manager.areNotificationsEnabled() -> "Уведомления запрещены системой"
            manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE ->
                "Канал «Укладывание» отключён"
            manager.getNotificationChannel(FEED_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE ->
                "Канал «Кормление» отключён"
            else -> "Уведомления разрешены"
        })
    }

    override fun test() {
        val manager = getSystemService(NotificationManager::class.java)
        check(manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE) {
            "Разрешите уведомления в настройках Android"
        }
        manager.notify(10, Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_sleep)
            .setContentTitle("BabySentry").setContentText("Тестовое уведомление").setAutoCancel(true).build())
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
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val file = context.getDatabasePath("family.db")
        if (!file.exists()) return
        val pending = goAsync()
        thread {
            try {
                val db = Database(file.absolutePath)
                try {
                    context.scheduleAlarms(db.load().schedule(timestamp()))
                } finally {
                    db.close()
                }
            } catch (error: Exception) {
                android.util.Log.e("BabySentry", "Не удалось восстановить напоминания", error)
            } finally {
                pending.finish()
            }
        }
    }
}

private fun Context.scheduleAlarms(reminders: List<Reminder>) {
    val alarms = getSystemService(AlarmManager::class.java)
    val notifications = getSystemService(NotificationManager::class.java)
    notifications.createNotificationChannel(NotificationChannel(CHANNEL,"Укладывание",NotificationManager.IMPORTANCE_DEFAULT))
    notifications.createNotificationChannel(NotificationChannel(FEED_CHANNEL, "Кормление", NotificationManager.IMPORTANCE_DEFAULT))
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
            .setContentTitle(if (feeding) "Напоминание о кормлении" else "Пора готовиться ко сну")
            .setContentText(intent.getStringExtra("names"))
            .setAutoCancel(true)
            .setContentIntent(open(if (feeding) "feed" else "sleep"))
        if (!feeding) {
            notification.addAction(Notification.Action.Builder(null, "Уснул", open("sleep")).build())
                .addAction(Notification.Action.Builder(null, "Через 10 минут", open("snooze")).build())
        }
        manager.notify(index, notification.build())
    }
}
