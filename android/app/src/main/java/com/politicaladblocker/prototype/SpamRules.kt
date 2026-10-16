package com.politicaladblocker.prototype

object SpamRules {

    /** Returns a human-readable reason if [msg] should be blocked, or null to allow it. */
    fun match(settings: PrototypeSettings, msg: IncomingMessage): String? {
        val body = msg.text.orEmpty()
        settings.keywords.firstOrNull { body.contains(it, ignoreCase = true) }
            ?.let { return "keyword: $it" }

        val candidates = listOfNotNull(msg.sender, msg.senderNumber, msg.conversationTitle)
        for (blocked in settings.senders) {
            if (candidates.any { sameSender(blocked, it) }) return "sender: $blocked"
        }
        return null
    }

    /** Numbers compare on their last 10 digits (ignores +1, dashes, spaces); names compare case-insensitively. */
    private fun sameSender(a: String, b: String): Boolean {
        val digitsA = a.filter(Char::isDigit)
        val digitsB = b.filter(Char::isDigit)
        if (digitsA.length >= 5 && digitsB.length >= 5) return digitsA.takeLast(10) == digitsB.takeLast(10)
        return a.trim().equals(b.trim(), ignoreCase = true)
    }
}
