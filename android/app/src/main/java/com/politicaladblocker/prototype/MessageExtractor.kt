package com.politicaladblocker.prototype

import android.app.Notification
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

data class IncomingMessage(
    val sender: String?,
    /** Phone number from the sender's `tel:` URI, when the SMS app provides one. */
    val senderNumber: String?,
    val conversationTitle: String?,
    val text: String?,
    val timestamp: Long,
    /** True when the newest message is the user's own (e.g. an inline reply was appended). */
    val fromSelf: Boolean,
    /** Identifies the newest message so notification updates without a new message can be ignored. */
    val fingerprint: String,
) {
    val displaySender: String get() = sender ?: senderNumber ?: conversationTitle ?: "(unknown)"
}

object MessageExtractor {

    fun extract(sbn: StatusBarNotification): IncomingMessage? {
        val notification = sbn.notification

        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        val last = style?.messages?.lastOrNull()
        if (style != null && last != null) {
            val person = last.person
            val user = style.user
            // MessagingStyle convention: a null sender means the message came from the device user.
            val fromSelf = person == null ||
                (person.key != null && person.key == user.key) ||
                (person.name != null && person.name.toString() == user.name?.toString())
            return IncomingMessage(
                sender = person?.name?.toString(),
                senderNumber = person?.uri?.takeIf { it.startsWith("tel:") }?.removePrefix("tel:"),
                conversationTitle = style.conversationTitle?.toString(),
                text = last.text?.toString(),
                timestamp = last.timestamp,
                fromSelf = fromSelf,
                fingerprint = "${last.timestamp}|${person?.name}|${last.text}",
            )
        }

        // Fallback for SMS apps that don't use MessagingStyle.
        if (notification.category != Notification.CATEGORY_MESSAGE) return null
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()
        if (title == null && text == null) return null
        return IncomingMessage(
            sender = title,
            senderNumber = null,
            conversationTitle = null,
            text = text,
            timestamp = sbn.postTime,
            fromSelf = false,
            fingerprint = "$title|$text",
        )
    }
}
