package com.bendaai.babysentry

import android.Manifest
import android.app.*
import android.appwidget.*
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.bendaai.babysentry.data.Database
import com.bendaai.babysentry.domain.sleep.*
import kotlin.concurrent.thread

private const val QUICK = "com.bendaai.babysentry.SLEEP_ACTION"
private const val CHANNEL = "timers"

class SleepWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        context.initializeLanguage()
        if (intent.action != QUICK && intent.action != AppWidgetManager.ACTION_APPWIDGET_UPDATE) {
            super.onReceive(context, intent)
            return
        }
        val pending = goAsync()
        thread {
            try {
                val path = context.getDatabasePath("family.db").absolutePath
                val family = if (intent.action == QUICK) {
                    performQuickChange(
                        path,
                        intent.getStringExtra("child").orEmpty(),
                        intent.getStringExtra("token").orEmpty(),
                        intent.getStringExtra("operation").orEmpty()
                    )
                } else {
                    val db = Database(path)
                    try {
                        db.load()
                    } finally {
                        db.close()
                    }
                }
                if (intent.action == QUICK) context.scheduleAlarms(family.schedule(timestamp()))
                context.publishWidgets(family)
            } catch (e: Exception) {
                android.util.Log.e("BabySentry", Strings.widgetFailed, e)
            } finally {
                pending.finish()
            }
        }
    }
}

internal fun Context.publishWidgets(family: Family) {
    val now = timestamp()
    val rows = family.quickChildren(now)
    val manager = AppWidgetManager.getInstance(this)
    val root = RemoteViews(packageName, R.layout.sleep_widget)
    root.removeAllViews(R.id.widgetRows)
    root.setTextViewText(
        R.id.widgetTitle,
        if (rows.isEmpty()) Strings.babysentryEnableWidgetsInSettings else "BabySentry"
    )
    val launch = Intent(this, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val open = PendingIntent.getActivity(this, 77, launch, PendingIntent.FLAG_IMMUTABLE)
    root.setOnClickPendingIntent(R.id.widgetTitle, open)
    val notifications = getSystemService(NotificationManager::class.java)
    val notify =
        Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    if (rows.isNotEmpty()) notifications.createNotificationChannel(
        NotificationChannel(CHANNEL, Strings.babyTimers, NotificationManager.IMPORTANCE_LOW)
    )
    for (index in 0..2) {
        val c = rows.getOrNull(index)
        if (c == null) {
            notifications.cancel(100 + index)
            continue
        }
        val view = RemoteViews(packageName, R.layout.sleep_row)
        val state = "${c.name} · ${c.state}"
        view.setTextViewText(R.id.childState, state)
        view.setTextViewText(R.id.forecast, c.forecast)
        if (c.forecast.isEmpty()) view.setViewVisibility(R.id.forecast, View.GONE)
        val notification = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_sleep)
            .setContentTitle(state).setContentText(c.forecast).setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setOnlyAlertOnce(true).setOngoing(true)
        val since = c.since
        if (since != null) {
            view.setChronometer(
                R.id.timer,
                SystemClock.elapsedRealtime() - (now - since) * 1000,
                null,
                true
            )
            notification.setWhen(since * 1000).setUsesChronometer(true)
        } else view.setViewVisibility(R.id.timer, View.GONE)
        val buttons = when (c.action) {
            "wake" -> listOf(Strings.wokeUp to "wake")
            "resume" -> listOf(Strings.backAsleep to "resume")
            "choose" -> listOf(Strings.day to "day", Strings.night to "night")
            else -> listOf(Strings.asleep to c.action)
        }
        if (buttons.size == 1) view.setViewVisibility(R.id.secondAction, View.GONE)
        buttons.forEachIndexed { i, (label, action) ->
            val button = if (i == 0) R.id.firstAction else R.id.secondAction
            val intent = Intent(this, SleepWidget::class.java).setAction(QUICK)
                .setData(
                    Uri.Builder().scheme("babysentry").authority("widget").appendPath(c.id)
                        .appendPath(c.token).appendPath(action).build()
                )
                .putExtra("operation", action).putExtra("token", c.token).putExtra("child", c.id)
            val operation =
                PendingIntent.getBroadcast(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            view.setTextViewText(button, label)
            view.setContentDescription(button, "${c.name} · $label")
            view.setOnClickPendingIntent(button, operation)
            notification.addAction(Notification.Action.Builder(null, label, operation).build())
        }
        root.addView(R.id.widgetRows, view)
        if (notify) notifications.notify(100 + index, notification.build())
    }
    manager.updateAppWidget(ComponentName(this, SleepWidget::class.java), root)
}
