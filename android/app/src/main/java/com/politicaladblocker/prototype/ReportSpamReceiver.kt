package com.politicaladblocker.prototype

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles the "Report spam" action on our re-posted alerts: blocks the sender, moves the message
 * into the spam box (also the future training data), and dismisses both notifications.
 */
class ReportSpamReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val sender = intent.getStringExtra(EXTRA_SENDER)
        val number = intent.getStringExtra(EXTRA_NUMBER)
        val text = intent.getStringExtra(EXTRA_TEXT)
        val originalKey = intent.getStringExtra(EXTRA_ORIGINAL_KEY)
        EventLog.init(context)

        (number ?: sender)?.let { PrototypeSettings(context).blockSender(it) }
        SpamClassifier.learn(context, text, number ?: sender, spam = true)
        SpamBox.add(
            context, sender, number, text,
            receivedAt = intent.getLongExtra(EXTRA_RECEIVED_AT, System.currentTimeMillis()),
            reason = "You reported it",
            trainedAsSpam = true,
        )

        Alerts.cancel(context, intent.getIntExtra(EXTRA_ALERT_ID, 0))
        originalKey?.let { SmsNotificationListener.instance?.cancelOriginal(it) }
        val preview = text.orEmpty().replace('\n', ' ').take(60)
        EventLog.add("REPORTED ${sender ?: number}: \"$preview\" (sender blocked, moved to spam box)")
    }

    companion object {
        private const val EXTRA_SENDER = "sender"
        private const val EXTRA_NUMBER = "number"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_ORIGINAL_KEY = "original_key"
        private const val EXTRA_ALERT_ID = "alert_id"
        private const val EXTRA_RECEIVED_AT = "received_at"

        fun pendingIntent(context: Context, alertId: Int, originalKey: String, msg: IncomingMessage): PendingIntent {
            val intent = Intent(context, ReportSpamReceiver::class.java)
                .putExtra(EXTRA_SENDER, msg.sender)
                .putExtra(EXTRA_NUMBER, msg.senderNumber)
                .putExtra(EXTRA_TEXT, msg.text)
                .putExtra(EXTRA_ORIGINAL_KEY, originalKey)
                .putExtra(EXTRA_ALERT_ID, alertId)
                .putExtra(EXTRA_RECEIVED_AT, msg.timestamp)
            return PendingIntent.getBroadcast(
                context, alertId, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
