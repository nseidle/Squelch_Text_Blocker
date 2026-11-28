package com.politicaladblocker.prototype

import android.content.Context
import java.text.Normalizer
import java.util.Locale

object SpamRules {

    /** Returns a user-facing reason if [msg] should be blocked, or null to allow it. */
    fun match(context: Context, settings: PrototypeSettings, msg: IncomingMessage): String? {
        val candidates = listOfNotNull(msg.sender, msg.senderNumber, msg.conversationTitle)
        if (settings.allowedSenders.any { allowed -> candidates.any { sameSender(allowed, it) } }) return null

        if (settings.blockedSenders.any { blocked -> candidates.any { sameSender(blocked, it) } }) {
            return "Sender you reported"
        }
        // Saved contacts are only ever blocked by an explicit report, never by phrases or the model.
        if (isSavedContact(msg)) return null

        matchedPhrase(settings.blockPhrases, msg.text)?.let { return "Contains \"$it\"" }

        val verdict = SpamClassifier.score(context, msg.text, msg.senderNumber ?: msg.sender)
        return if (verdict.isSpam) verdict.summary else null
    }

    /** The first of [phrases] that appears in [text] as whole words, ignoring case and punctuation. */
    fun matchedPhrase(phrases: List<String>, text: String?): String? {
        if (text.isNullOrBlank()) return null
        val words = " ${normalize(text)} "
        return phrases.firstOrNull { phrase -> normalize(phrase).let { it.isNotEmpty() && " $it " in words } }
    }

    // NFKC folds stylized Unicode (𝗯𝗼𝗹𝗱) to plain letters, so "𝗯𝘂𝘀𝗶𝗻𝗲𝘀𝘀 𝗹𝗼𝗮𝗻" still matches.
    private fun normalize(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC)
        .lowercase(Locale.US)
        .replace('’', '\'')
        .replace("'", "")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

    /** Messaging apps show a saved contact by name; unknown senders appear as a number or short code. */
    private fun isSavedContact(msg: IncomingMessage) = msg.sender?.any(Char::isLetter) == true

    /** Numbers compare on their last 10 digits (ignores +1, dashes, spaces); names compare case-insensitively. */
    fun sameSender(a: String, b: String): Boolean {
        val digitsA = a.filter(Char::isDigit)
        val digitsB = b.filter(Char::isDigit)
        if (digitsA.length >= 5 && digitsB.length >= 5) return digitsA.takeLast(10) == digitsB.takeLast(10)
        return a.trim().equals(b.trim(), ignoreCase = true)
    }
}
