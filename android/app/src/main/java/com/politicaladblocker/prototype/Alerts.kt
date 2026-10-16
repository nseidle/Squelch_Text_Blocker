package com.politicaladblocker.prototype

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.service.notification.StatusBarNotification

/** Our own alerting notifications, posted for messages that pass the spam filter. */
object Alerts {
    private const val CHANNEL_ID = "message_alerts"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, "Message alerts", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alerts for texts that passed the spam filter"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Re-posts [msg] with sound/vibration. The original's tap intent and actions (Reply, Mark as read)
     * are reused as-is, so they still target the SMS app. Returns the id of the posted notification.
     */
    fun repost(context: Context, sbn: StatusBarNotification, msg: IncomingMessage): Int {
        val original = sbn.notification
        val id = sbn.key.hashCode()
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentTitle(msg.displaySender)
            .setContentText(msg.text)
            .setStyle(Notification.BigTextStyle().bigText(msg.text))
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setWhen(msg.timestamp)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(original.contentIntent)
        original.actions?.forEach { builder.addAction(it) }
        builder.addAction(
            Notification.Action.Builder(
                null, "Report spam", ReportSpamReceiver.pendingIntent(context, id, sbn.key, msg)
            ).build()
        )
        context.getSystemService(NotificationManager::class.java).notify(id, builder.build())
        return id
    }

    fun cancel(context: Context, id: Int) {
        context.getSystemService(NotificationManager::class.java).cancel(id)
    }
}
