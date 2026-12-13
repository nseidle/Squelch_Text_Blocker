package com.politicaladblocker.prototype

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class LoggedMessage(
    val id: Long,
    val receivedAt: Long,
    val sender: String?,
    val number: String?,
    val text: String?,
    /** Why Squelch blocked it, or null if it was let through. */
    val blockedReason: String?,
    /** The user flagged it as spam from the app. */
    val reported: Boolean = false,
) {
    val displaySender: String get() = sender ?: number ?: "(unknown)"
}

/** Every incoming text Squelch saw, blocked or not, so the user can flag spam that got through. */
object MessageLog {
    private const val FILE_NAME = "recent_messages.json"
    private const val MAX_MESSAGES = 200

    @Synchronized
    fun all(context: Context): List<LoggedMessage> {
        val file = file(context)
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            LoggedMessage(
                id = o.getLong("id"),
                receivedAt = o.getLong("receivedAt"),
                sender = o.optStringOrNull("sender"),
                number = o.optStringOrNull("number"),
                text = o.optStringOrNull("text"),
                blockedReason = o.optStringOrNull("blockedReason"),
                reported = o.optBoolean("reported", false),
            )
        }
    }

    @Synchronized
    fun add(context: Context, msg: IncomingMessage, blockedReason: String?) {
        val entry = LoggedMessage(
            System.currentTimeMillis(), msg.timestamp, msg.sender, msg.senderNumber, msg.text, blockedReason
        )
        save(context, (listOf(entry) + all(context)).take(MAX_MESSAGES))
    }

    /** Labels a text the user reported as spam. */
    @Synchronized
    fun markReported(context: Context, sender: String?, number: String?, text: String?, receivedAt: Long) {
        save(context, all(context).map {
            if (it.matches(sender, number, text, receivedAt)) it.copy(reported = true) else it
        })
    }

    /** Relabels a text the user marked "Not spam" as let through. */
    @Synchronized
    fun markNotSpam(context: Context, sender: String?, number: String?, text: String?, receivedAt: Long) {
        save(context, all(context).map {
            if (it.matches(sender, number, text, receivedAt)) it.copy(blockedReason = null, reported = false) else it
        })
    }

    private fun LoggedMessage.matches(sender: String?, number: String?, text: String?, receivedAt: Long) =
        this.receivedAt == receivedAt && this.text == text && this.sender == sender && this.number == number

    private fun save(context: Context, messages: List<LoggedMessage>) {
        val array = JSONArray()
        messages.forEach { m ->
            array.put(
                JSONObject()
                    .put("id", m.id)
                    .put("receivedAt", m.receivedAt)
                    .put("sender", m.sender)
                    .put("number", m.number)
                    .put("text", m.text)
                    .put("blockedReason", m.blockedReason)
                    .put("reported", m.reported)
            )
        }
        file(context).writeText(array.toString())
    }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    private fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key)) null else optString(key)
}
