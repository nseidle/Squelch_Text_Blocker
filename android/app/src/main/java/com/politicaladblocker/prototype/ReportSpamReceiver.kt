package com.politicaladblocker.prototype

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONObject
import java.io.File

/**
 * Handles the "Report spam" action on our re-posted alerts: blocks the sender, keeps the message
 * locally as a flagged example (for future learning), and dismisses both notifications.
 */
class ReportSpamReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val sender = intent.getStringExtra(EXTRA_SENDER)
        val number = intent.getStringExtra(EXTRA_NUMBER)
        val text = intent.getStringExtra(EXTRA_TEXT)
        val originalKey = intent.getStringExtra(EXTRA_ORIGINAL_KEY)
        EventLog.init(context)

        val blockAs = number ?: sender
        if (blockAs != null) {
            val settings = PrototypeSettings(context)
            if (settings.senders.none { it.equals(blockAs, ignoreCase = true) }) {
                settings.sendersText = (settings.senders + blockAs).joinToString("\n")
            }
        }
        saveFlagged(context, sender, number, text)

        Alerts.cancel(context, intent.getIntExtra(EXTRA_ALERT_ID, 0))
        originalKey?.let { SmsNotificationListener.instance?.cancelOriginal(it) }
        val preview = text.orEmpty().replace('\n', ' ').take(60)
        EventLog.add("REPORTED ${sender ?: number}: \"$preview\" (sender blocked, saved to flagged.jsonl)")
    }

    private fun saveFlagged(context: Context, sender: String?, number: String?, text: String?) {
        val record = JSONObject()
            .put("reportedAt", System.currentTimeMillis())
            .put("sender", sender)
            .put("number", number)
            .put("text", text)
        File(context.filesDir, "flagged.jsonl").appendText("$record\n")
    }

    companion object {
        private const val EXTRA_SENDER = "sender"
        private const val EXTRA_NUMBER = "number"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_ORIGINAL_KEY = "original_key"
        private const val EXTRA_ALERT_ID = "alert_id"

        fun pendingIntent(context: Context, alertId: Int, originalKey: String, msg: IncomingMessage): PendingIntent {
            val intent = Intent(context, ReportSpamReceiver::class.java)
                .putExtra(EXTRA_SENDER, msg.sender)
                .putExtra(EXTRA_NUMBER, msg.senderNumber)
                .putExtra(EXTRA_TEXT, msg.text)
                .putExtra(EXTRA_ORIGINAL_KEY, originalKey)
                .putExtra(EXTRA_ALERT_ID, alertId)
            return PendingIntent.getBroadcast(
                context, alertId, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
