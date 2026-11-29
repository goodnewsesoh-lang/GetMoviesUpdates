package com.getmovies.updates

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri

object Notifier {
    private const val UPDATES = "updates"
    private const val REMINDERS = "reminders"
    private const val GROUP = "gm_updates"
    private const val SUMMARY_ID = 1

    fun createChannels(c: Context) {
        val m = c.getSystemService(NotificationManager::class.java) ?: return
        m.createNotificationChannel(
            NotificationChannel(UPDATES, "New updates", NotificationManager.IMPORTANCE_DEFAULT))
        m.createNotificationChannel(
            NotificationChannel(REMINDERS, "Release reminders", NotificationManager.IMPORTANCE_HIGH))
    }

    fun allowed(c: Context): Boolean =
        c.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true

    private fun open(c: Context, id: String): PendingIntent {
        val intent = Intent(c, DetailActivity::class.java)
            .setData(Uri.parse("gmupdates://item/$id"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(c, id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun openList(c: Context): PendingIntent =
        PendingIntent.getActivity(c, 0,
            Intent(c, NewUpdatesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun base(c: Context, channel: String) = Notification.Builder(c, channel)
        .setSmallIcon(R.drawable.ic_notify)
        .setColor(c.getColor(R.color.purple))
        .setAutoCancel(true)

    /** Shows new updates, grouping them when several arrive together. */
    fun updates(c: Context, list: List<Item>) {
        if (list.isEmpty() || !Prefs.notifications(c) || !allowed(c)) return
        val m = c.getSystemService(NotificationManager::class.java) ?: return
        val sorted = list.sortedByDescending { it.time }
        if (sorted.size <= 5) {
            for (i in sorted.reversed()) {
                val n = base(c, UPDATES)
                    .setContentTitle("${Tag.label(i.kind)} • ${i.source}")
                    .setContentText(i.title)
                    .setStyle(Notification.BigTextStyle().bigText(i.title))
                    .setContentIntent(open(c, i.id))
                    .setGroup(GROUP)
                    .build()
                m.notify(i.id.hashCode(), n)
            }
            if (sorted.size == 1) return
        }
        val style = Notification.InboxStyle()
        sorted.take(6).forEach { style.addLine(it.title) }
        if (sorted.size > 6) style.setSummaryText("+${sorted.size - 6} more")
        val summary = base(c, UPDATES)
            .setContentTitle("${sorted.size} new updates")
            .setContentText(sorted.first().title)
            .setStyle(style)
            .setContentIntent(openList(c))
            .setGroup(GROUP)
            .setGroupSummary(true)
        // When items are shown one by one, only they should make a sound.
        if (sorted.size <= 5) summary.setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
        m.notify(SUMMARY_ID, summary.build())
    }

    fun reminder(c: Context, item: Item, today: Boolean): Boolean {
        if (!allowed(c)) return false
        val m = c.getSystemService(NotificationManager::class.java) ?: return false
        val text = if (today) "${item.title} is out today" else "${item.title} comes out tomorrow"
        m.notify(("r" + item.id).hashCode(), base(c, REMINDERS)
            .setContentTitle("Release reminder")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open(c, item.id))
            .build())
        return true
    }

    fun test(c: Context) {
        val m = c.getSystemService(NotificationManager::class.java) ?: return
        m.notify(2, base(c, UPDATES)
            .setContentTitle("Get Movies Updates")
            .setContentText("Notifications are working.")
            .setContentIntent(openList(c))
            .build())
    }
}
