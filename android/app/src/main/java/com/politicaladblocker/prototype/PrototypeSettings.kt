package com.politicaladblocker.prototype

import android.content.Context

class PrototypeSettings(context: Context) {
    private val prefs = context.getSharedPreferences("prototype", Context.MODE_PRIVATE)

    /** Built-in test keyword(s); real content rules will come from the downloaded rules file. */
    val keywords: List<String> get() = lines(prefs.getString(KEY_KEYWORDS, DEFAULT_KEYWORDS)!!)

    /** Senders the user reported as spam. */
    val blockedSenders: List<String> get() = lines(prefs.getString(KEY_SENDERS, "")!!)

    /** Senders the user marked "Not spam"; always allowed. */
    val allowedSenders: List<String> get() = lines(prefs.getString(KEY_ALLOWED, "")!!)

    fun blockSender(sender: String) {
        setLines(KEY_ALLOWED, allowedSenders.filterNot { SpamRules.sameSender(it, sender) })
        if (blockedSenders.none { SpamRules.sameSender(it, sender) }) setLines(KEY_SENDERS, blockedSenders + sender)
    }

    fun allowSender(sender: String) {
        setLines(KEY_SENDERS, blockedSenders.filterNot { SpamRules.sameSender(it, sender) })
        if (allowedSenders.none { SpamRules.sameSender(it, sender) }) setLines(KEY_ALLOWED, allowedSenders + sender)
    }

    private fun setLines(key: String, values: List<String>) =
        prefs.edit().putString(key, values.joinToString("\n")).apply()

    /** Importance of the SMS app's most recent message notification, or [UNKNOWN_IMPORTANCE]. */
    var observedSmsImportance: Int
        get() = prefs.getInt(KEY_OBSERVED_IMPORTANCE, UNKNOWN_IMPORTANCE)
        set(value) = prefs.edit().putInt(KEY_OBSERVED_IMPORTANCE, value).apply()

    /** When Squelch last saw any message notification from the SMS app (0 = never). */
    var lastSmsSeenAt: Long
        get() = prefs.getLong(KEY_LAST_SMS_SEEN, 0)
        set(value) = prefs.edit().putLong(KEY_LAST_SMS_SEEN, value).apply()

    /** When setup was completed (0 = not yet); the watchdog measures quiet time from here. */
    var watchStartedAt: Long
        get() = prefs.getLong(KEY_WATCH_STARTED, 0)
        set(value) = prefs.edit().putLong(KEY_WATCH_STARTED, value).apply()

    /** When the watchdog last warned the user. */
    var lastWatchdogWarningAt: Long
        get() = prefs.getLong(KEY_LAST_WATCHDOG_WARNING, 0)
        set(value) = prefs.edit().putLong(KEY_LAST_WATCHDOG_WARNING, value).apply()

    /** When the user was last warned that the SMS app isn't silent. */
    var lastSilenceWarningAt: Long
        get() = prefs.getLong(KEY_LAST_SILENCE_WARNING, 0)
        set(value) = prefs.edit().putLong(KEY_LAST_SILENCE_WARNING, value).apply()

    /** The user said they silenced the SMS app; trusted until a message shows otherwise. */
    val smsSilencedConfirmed: Boolean get() = prefs.getBoolean(KEY_SILENCED_CONFIRMED, false)

    fun confirmSmsAppSilenced() {
        // Forget any earlier "still alerting" observation; the next message re-checks.
        prefs.edit()
            .putBoolean(KEY_SILENCED_CONFIRMED, true)
            .putInt(KEY_OBSERVED_IMPORTANCE, UNKNOWN_IMPORTANCE)
            .apply()
    }

    private fun lines(text: String) = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val UNKNOWN_IMPORTANCE = Int.MIN_VALUE

        private const val KEY_KEYWORDS = "keywords"
        private const val KEY_SENDERS = "senders"
        private const val KEY_ALLOWED = "allowed_senders"
        private const val KEY_OBSERVED_IMPORTANCE = "observed_sms_importance"
        private const val KEY_SILENCED_CONFIRMED = "sms_silenced_confirmed"
        private const val KEY_LAST_SILENCE_WARNING = "last_silence_warning_at"
        private const val KEY_LAST_SMS_SEEN = "last_sms_seen_at"
        private const val KEY_WATCH_STARTED = "watch_started_at"
        private const val KEY_LAST_WATCHDOG_WARNING = "last_watchdog_warning_at"

        // A token that never appears in real texts, so testing can't block anything important.
        private const val DEFAULT_KEYWORDS = "TESTSPAM"
    }
}
