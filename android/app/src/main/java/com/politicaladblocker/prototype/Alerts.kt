package com.politicaladblocker.prototype

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification

/** Our own alerting notifications, posted for messages that pass the spam filter. */
object Alerts {
    private const val CHANNEL_ID = "message_alerts"
    private const val SETUP_CHANNEL_ID = "setup_problems"
    private const val SILENCE_WARNING_ID = 1
    const val WATCHDOG_WARNING_ID = 2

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
            .setSmallIcon(R.drawable.ic_stat_squelch)
            .setColor(context.getColor(R.color.squash_orange))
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

    /** "Spam may be making noise": the SMS app isn't silent. Tapping opens Squelch at the fix-it step. */
    fun warnSmsAppNotSilent(context: Context) = warnSetupProblem(
        context, SILENCE_WARNING_ID,
        "Spam may be making noise",
        "Your messaging app isn't silenced. Tap to fix it.",
    )

    /** A problem that stops Squelch from working. Tapping opens Squelch, which shows how to fix it. */
    fun warnSetupProblem(context: Context, id: Int, title: String, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(SETUP_CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(SETUP_CHANNEL_ID, "Setup problems", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Tells you when something stops Squelch from keeping spam quiet"
                }
            )
        }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(context, SETUP_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_squelch)
            .setColor(context.getColor(R.color.squash_orange))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(id, notification)
    }

    /** False if the user turned Squelch's message alerts down to Silent (or off), so real texts make no sound. */
    fun messageAlertsAudible(context: Context): Boolean {
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL_ID)
            ?: return true
        return channel.importance >= NotificationManager.IMPORTANCE_DEFAULT
    }

    fun openMessageAlertSettings(context: Context) {
        context.startActivity(
            Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
        )
    }

    fun cancel(context: Context, id: Int) {
        context.getSystemService(NotificationManager::class.java).cancel(id)
    }
}
