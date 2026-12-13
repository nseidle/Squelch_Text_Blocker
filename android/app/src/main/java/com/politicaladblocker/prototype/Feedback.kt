package com.politicaladblocker.prototype

import android.content.Context

/** The user's spam / not-spam verdicts, from a notification action or from the app. */
object Feedback {

    /** Blocks the sender, teaches the model this kind of text is spam, and files it in the spam box. */
    fun reportSpam(context: Context, sender: String?, number: String?, text: String?, receivedAt: Long) {
        (number ?: sender)?.let { PrototypeSettings(context).blockSender(it) }
        SpamClassifier.learn(context, text, number ?: sender, spam = true)
        SpamBox.add(context, sender, number, text, receivedAt, reason = "You reported it", trainedAsSpam = true)
        MessageLog.markReported(context, sender, number, text, receivedAt)
        val preview = text.orEmpty().replace('\n', ' ').take(60)
        EventLog.add("REPORTED ${sender ?: number}: \"$preview\" (sender blocked, moved to spam box)")
    }

    /** Removes [m] from the spam box, allows its sender, and teaches the model this kind of text is wanted. */
    fun notSpam(context: Context, m: SpamMessage) {
        SpamBox.remove(context, m.id)
        MessageLog.markNotSpam(context, m.sender, m.number, m.text, m.receivedAt)
        m.senderKey?.let(PrototypeSettings(context)::allowSender)
        // Take back any earlier "spam" lesson from this text before teaching the opposite.
        if (m.trainedAsSpam) SpamClassifier.learn(context, m.text, m.senderKey, spam = true, undo = true)
        SpamClassifier.learn(context, m.text, m.senderKey, spam = false)
        EventLog.add("NOT SPAM ${m.displaySender}: sender allowed from now on")
    }
}
