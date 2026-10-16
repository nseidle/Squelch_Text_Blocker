package com.politicaladblocker.prototype

import android.content.Context

class PrototypeSettings(context: Context) {
    private val prefs = context.getSharedPreferences("prototype", Context.MODE_PRIVATE)

    var keywordsText: String
        get() = prefs.getString(KEY_KEYWORDS, DEFAULT_KEYWORDS)!!
        set(value) = prefs.edit().putString(KEY_KEYWORDS, value).apply()

    var sendersText: String
        get() = prefs.getString(KEY_SENDERS, "")!!
        set(value) = prefs.edit().putString(KEY_SENDERS, value).apply()

    var realertAllowed: Boolean
        get() = prefs.getBoolean(KEY_REALERT, true)
        set(value) = prefs.edit().putBoolean(KEY_REALERT, value).apply()

    var hideOriginal: Boolean
        get() = prefs.getBoolean(KEY_HIDE_ORIGINAL, false)
        set(value) = prefs.edit().putBoolean(KEY_HIDE_ORIGINAL, value).apply()

    /** Importance of the SMS app's most recent message notification, or [UNKNOWN_IMPORTANCE]. */
    var observedSmsImportance: Int
        get() = prefs.getInt(KEY_OBSERVED_IMPORTANCE, UNKNOWN_IMPORTANCE)
        set(value) = prefs.edit().putInt(KEY_OBSERVED_IMPORTANCE, value).apply()

    /** The user said they silenced the SMS app; trusted until a message shows otherwise. */
    val smsSilencedConfirmed: Boolean get() = prefs.getBoolean(KEY_SILENCED_CONFIRMED, false)

    fun confirmSmsAppSilenced() {
        // Forget any earlier "still alerting" observation; the next message re-checks.
        prefs.edit()
            .putBoolean(KEY_SILENCED_CONFIRMED, true)
            .putInt(KEY_OBSERVED_IMPORTANCE, UNKNOWN_IMPORTANCE)
            .apply()
    }

    val keywords: List<String> get() = lines(keywordsText)
    val senders: List<String> get() = lines(sendersText)

    private fun lines(text: String) = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val UNKNOWN_IMPORTANCE = Int.MIN_VALUE

        private const val KEY_KEYWORDS = "keywords"
        private const val KEY_SENDERS = "senders"
        private const val KEY_REALERT = "realert"
        private const val KEY_HIDE_ORIGINAL = "hide_original"
        private const val KEY_OBSERVED_IMPORTANCE = "observed_sms_importance"
        private const val KEY_SILENCED_CONFIRMED = "sms_silenced_confirmed"

        // A token that never appears in real texts, so testing can't block anything important.
        private const val DEFAULT_KEYWORDS = "TESTSPAM"
    }
}
