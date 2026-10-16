package com.politicaladblocker.prototype

object SpamRules {

    /** Returns a user-facing reason if [msg] should be blocked, or null to allow it. */
    fun match(settings: PrototypeSettings, msg: IncomingMessage): String? {
        val candidates = listOfNotNull(msg.sender, msg.senderNumber, msg.conversationTitle)
        if (settings.allowedSenders.any { allowed -> candidates.any { sameSender(allowed, it) } }) return null

        if (settings.blockedSenders.any { blocked -> candidates.any { sameSender(blocked, it) } }) {
            return "Sender you reported"
        }
        val body = msg.text.orEmpty()
        settings.keywords.firstOrNull { body.contains(it, ignoreCase = true) }
            ?.let { return "Contains \"$it\"" }
        return null
    }

    /** Numbers compare on their last 10 digits (ignores +1, dashes, spaces); names compare case-insensitively. */
    fun sameSender(a: String, b: String): Boolean {
        val digitsA = a.filter(Char::isDigit)
        val digitsB = b.filter(Char::isDigit)
        if (digitsA.length >= 5 && digitsB.length >= 5) return digitsA.takeLast(10) == digitsB.takeLast(10)
        return a.trim().equals(b.trim(), ignoreCase = true)
    }
}
