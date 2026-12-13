package com.politicaladblocker.prototype

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One of the main screen's message lists: every recent text, or the ones Squelch kept quiet. */
class MessagesActivity : Activity() {

    private val showSquelched get() = intent.getBooleanExtra(EXTRA_SQUELCHED, false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_messages)
        EventLog.init(this)
        if (showSquelched) PrototypeSettings(this).squelchedSeenAt = System.currentTimeMillis()
        findViewById<Button>(R.id.back).setOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        // A text that arrives while the list is open shows up right away.
        EventLog.onChange = { render() }
        render()
    }

    override fun onPause() {
        super.onPause()
        EventLog.onChange = null
    }

    private fun render() {
        if (showSquelched) renderSquelched() else renderRecent()
    }

    private fun renderRecent() {
        val all = MessageLog.all(this)
        title("Recent Messages (${all.size})")
        val messages = all.take(RECENT_SHOWN)
        val list = clearList()
        if (messages.isEmpty()) {
            list.addView(emptyNote("No texts yet. Each text you receive will show up here."))
            return
        }
        for (m in messages) {
            val (status, button) = when {
                m.reported -> Pair("You reported it", null)
                m.blockedReason != null -> Pair("Squelched: ${m.blockedReason}", null)
                else -> Pair("Let through", "Spam")
            }
            list.addView(messageItem(list, m.displaySender, m.receivedAt, m.text, status, button) { reportSpam(m) })
        }
    }

    private fun renderSquelched() {
        val messages = SpamBox.all(this)
        title("Squelched Messages (${messages.size})")
        val list = clearList()
        if (messages.isEmpty()) {
            list.addView(emptyNote("Nothing here yet. Spam Squelch blocks or you report will show up here."))
            return
        }
        for (m in messages) {
            list.addView(messageItem(list, m.displaySender, m.receivedAt, m.text, m.reason, "Not spam") { markNotSpam(m) })
        }
    }

    private fun title(text: String) {
        findViewById<TextView>(R.id.messages_title).text = text
    }

    private fun clearList() = findViewById<LinearLayout>(R.id.messages_list).apply { removeAllViews() }

    private fun messageItem(
        list: LinearLayout, sender: String, receivedAt: Long, text: String?, status: String,
        buttonText: String?, onButton: () -> Unit,
    ): View {
        val item = LayoutInflater.from(this).inflate(R.layout.item_spam, list, false)
        item.findViewById<TextView>(R.id.spam_sender).text = sender
        item.findViewById<TextView>(R.id.spam_time).text = timeFormat.format(Date(receivedAt))
        item.findViewById<TextView>(R.id.spam_text).text = text.orEmpty()
        item.findViewById<TextView>(R.id.spam_reason).text = status
        val button = item.findViewById<Button>(R.id.spam_not_spam)
        if (buttonText == null) {
            button.visibility = View.GONE
        } else {
            button.text = buttonText
            button.setOnClickListener { onButton() }
        }
        return item
    }

    private fun emptyNote(note: String) = TextView(this).apply {
        text = note
        textSize = 15f
        setPadding(0, 24, 0, 0)
    }

    private fun markNotSpam(m: SpamMessage) {
        Feedback.notSpam(this, m)
        Toast.makeText(this, "${m.displaySender} will get through from now on", Toast.LENGTH_SHORT).show()
        render()
    }

    private fun reportSpam(m: LoggedMessage) {
        Feedback.reportSpam(this, m.sender, m.number, m.text, m.receivedAt)
        Toast.makeText(this, "Reported. Texts like this will be squelched.", Toast.LENGTH_SHORT).show()
        render()
    }

    companion object {
        private const val EXTRA_SQUELCHED = "squelched"

        /** How many recent messages the list shows. */
        const val RECENT_SHOWN = 50

        private val timeFormat = SimpleDateFormat("MMM d, h:mm a", Locale.US)

        fun intent(context: Context, squelched: Boolean) =
            Intent(context, MessagesActivity::class.java).putExtra(EXTRA_SQUELCHED, squelched)
    }
}
