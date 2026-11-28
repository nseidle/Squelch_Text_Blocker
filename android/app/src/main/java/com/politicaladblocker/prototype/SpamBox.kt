package com.politicaladblocker.prototype

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SpamMessage(
    val id: Long,
    val receivedAt: Long,
    val sender: String?,
    val number: String?,
    val text: String?,
    /** Why it's here, shown to the user, e.g. "Sender you reported". */
    val reason: String,
    /** The model was taught this message is spam (the user reported it); "Not spam" must undo that. */
    val trainedAsSpam: Boolean = false,
) {
    val displaySender: String get() = sender ?: number ?: "(unknown)"
    /** What to block or allow: the number when known, else the displayed name. */
    val senderKey: String? get() = number ?: sender
}

/** Messages Squelch blocked or the user reported, kept on the device for review ("Not spam"). */
object SpamBox {
    private const val FILE_NAME = "spam_box.json"
    private const val MAX_MESSAGES = 500

    @Synchronized
    fun all(context: Context): List<SpamMessage> {
        val file = file(context)
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            SpamMessage(
                id = o.getLong("id"),
                receivedAt = o.getLong("receivedAt"),
                sender = o.optStringOrNull("sender"),
                number = o.optStringOrNull("number"),
                text = o.optStringOrNull("text"),
                reason = o.getString("reason"),
                trainedAsSpam = o.optBoolean("trainedAsSpam", false),
            )
        }
    }

    @Synchronized
    fun add(
        context: Context, sender: String?, number: String?, text: String?, receivedAt: Long, reason: String,
        trainedAsSpam: Boolean = false,
    ) {
        val message = SpamMessage(System.currentTimeMillis(), receivedAt, sender, number, text, reason, trainedAsSpam)
        save(context, (listOf(message) + all(context)).take(MAX_MESSAGES))
    }

    @Synchronized
    fun remove(context: Context, id: Long) {
        save(context, all(context).filterNot { it.id == id })
    }

    private fun save(context: Context, messages: List<SpamMessage>) {
        val array = JSONArray()
        messages.forEach { m ->
            array.put(
                JSONObject()
                    .put("id", m.id)
                    .put("receivedAt", m.receivedAt)
                    .put("sender", m.sender)
                    .put("number", m.number)
                    .put("text", m.text)
                    .put("reason", m.reason)
                    .put("trainedAsSpam", m.trainedAsSpam)
            )
        }
        file(context).writeText(array.toString())
    }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    private fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key)) null else optString(key)
}
