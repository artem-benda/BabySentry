package com.bendaai.babysentry

import android.Manifest
import android.app.*
import android.content.*
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bendaai.babysentry.domain.sleep.Reminder
import com.bendaai.babysentry.navigation.Alerts

private const val CHANNEL = "bedtime"
private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

class MainActivity : ComponentActivity(), Alerts {
    private var handler: ((List<String>, Boolean) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val file = getDatabasePath("family.db")
        file.parentFile?.mkdirs()
        setContent { App(file.absolutePath, this@MainActivity) }
    }

    override fun enable() {
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun listen(handler: ((List<String>, Boolean) -> Unit)?) {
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
        handler?.invoke(ids, intent.action == "snooze")
    }

    override fun replace(reminders: List<Reminder>) {
        val alarms = getSystemService(AlarmManager::class.java)
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL,"Укладывание",NotificationManager.IMPORTANCE_DEFAULT))
        for (index in 0..2) {
            val reminder = reminders.getOrNull(index)
            val message = Intent(this, BedtimeReceiver::class.java).putExtra("index",index)
            if (reminder != null) {
                message.putStringArrayListExtra("children",ArrayList(reminder.ids))
                message.putExtra("names", reminder.names)
            }
            val pending = PendingIntent.getBroadcast(this,index,message,FLAGS)
            alarms.cancel(pending)
            notifications.cancel(index)
            if (reminder != null) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,reminder.at*1000,pending)
        }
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
        val notification = Notification.Builder(context,CHANNEL)
            .setSmallIcon(R.drawable.ic_sleep)
            .setContentTitle("Пора готовиться ко сну")
            .setContentText(intent.getStringExtra("names"))
            .setAutoCancel(true)
            .setContentIntent(open("sleep"))
            .addAction(Notification.Action.Builder(null,"Уснул",open("sleep")).build())
            .addAction(Notification.Action.Builder(null,"Через 10 минут",open("snooze")).build())
            .build()
        manager.notify(index,notification)
    }
}
