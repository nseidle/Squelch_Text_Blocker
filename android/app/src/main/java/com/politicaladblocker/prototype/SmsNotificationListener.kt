package com.politicaladblocker.prototype

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.NotificationListenerService.Ranking
import android.service.notification.NotificationListenerService.RankingMap
import android.service.notification.StatusBarNotification

/**
 * Watches the SMS app's notifications. Spam is cancelled; everything else is re-posted on our own
 * alerting channel, so the SMS app's channel can be muted without missing real texts.
 */
class SmsNotificationListener : NotificationListenerService() {

    companion object {
        @Volatile
        var isConnected = false
            private set

        /** The connected listener, so other components can cancel SMS app notifications. */
        @Volatile
        var instance: SmsNotificationListener? = null
            private set

        private const val SILENCE_WARNING_INTERVAL_MS = 12 * 60 * 60 * 1000L
    }

    // Newest message fingerprint per notification key, so updates without a new message are ignored.
    private val lastSeen = HashMap<String, String>()
    // Original notification key -> id of the alert we posted for it.
    private val reposted = HashMap<String, Int>()
    // Keys we cancelled ourselves; their removal callbacks are ignored.
    private val selfCancelled = HashSet<String>()

    override fun onListenerConnected() {
        isConnected = true
        instance = this
        EventLog.init(this)
        Alerts.ensureChannel(this)
        // Notifications already showing aren't new; don't re-alert when they're next updated.
        activeNotifications?.filter(::isWatched)?.forEach { sbn ->
            MessageExtractor.extract(sbn)?.let { lastSeen[sbn.key] = it.fingerprint }
        }
        EventLog.add("Listener connected, watching: ${watchedPackages().joinToString()}")
        // Load the spam model now rather than on the first text.
        try {
            SpamClassifier.score(this, null, null)
        } catch (e: Exception) {
            EventLog.add("ERROR loading spam model: $e")
        }
    }

    override fun onListenerDisconnected() {
        isConnected = false
        instance = null
        EventLog.add("Listener disconnected, requesting rebind")
        requestRebind(ComponentName(this, SmsNotificationListener::class.java))
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val seenAt = System.currentTimeMillis()
        if (!isWatched(sbn)) return
        val notification = sbn.notification
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val msg = MessageExtractor.extract(sbn) ?: return
        // Proof of life for the watchdog: the SMS app is posting and Squelch is receiving.
        PrototypeSettings(this).lastSmsSeenAt = System.currentTimeMillis()
        if (lastSeen[sbn.key] == msg.fingerprint) return
        lastSeen[sbn.key] = msg.fingerprint

        if (msg.fromSelf) {
            // The user replied (possibly from our alert); our copy is stale and may show a "sending" spinner.
            reposted.remove(sbn.key)?.let { Alerts.cancel(this, it) }
            return
        }

        val settings = PrototypeSettings(this)
        // Effective importance, including per-conversation overrides; tells setup whether the SMS app is silent.
        val importance = importanceOf(sbn.key)
        if (importance != null) settings.observedSmsImportance = importance
        val alerting = importance != null && importance > NotificationManager.IMPORTANCE_LOW
        if (alerting) warnNotSilent(settings)

        val who = msg.displaySender
        val preview = msg.text.orEmpty().replace('\n', ' ').take(60)
        val diag = "channel=${notification.channelId}, importance=$importance, " +
            "actions=${notification.actions?.size ?: 0}, seen ${seenAt - sbn.postTime}ms after post"

        // The SMS app is silenced, so a failure here must never swallow a text: anything that goes
        // wrong while judging it lets it through.
        val reason = try {
            SpamRules.match(this, settings, msg)
        } catch (e: Exception) {
            EventLog.add("ERROR judging $who, letting it through: $e")
            null
        }
        try {
            MessageLog.add(this, msg, reason)
        } catch (e: Exception) {
            EventLog.add("ERROR saving $who to recent messages: $e")
        }

        if (reason != null) {
            cancelOwn(sbn.key)
            SpamBox.add(this, msg.sender, msg.senderNumber, msg.text, msg.timestamp, reason)
            val cancelledAfter = System.currentTimeMillis() - sbn.postTime
            val warning = if (alerting) " WARNING: SMS app is not silent, so this spam may have made noise" else ""
            EventLog.add("BLOCKED [$reason] $who: \"$preview\" ($diag, cancelled ${cancelledAfter}ms after post)$warning")
            return
        }

        // Our alert replaces the SMS app's silent one, so each real message shows a single notification.
        // If posting it fails, the SMS app's own (silent) notification is left in place.
        try {
            reposted[sbn.key] = Alerts.repost(this, sbn, msg)
        } catch (e: Exception) {
            EventLog.add("ERROR re-alerting $who, left the original in place: $e")
            return
        }
        cancelOwn(sbn.key)
        EventLog.add("ALLOWED $who: \"$preview\" ($diag, re-alerted)")
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap, reason: Int) {
        if (selfCancelled.remove(sbn.key)) return
        // The SMS app dismissed its notification (e.g. the conversation was read), so dismiss ours too.
        reposted.remove(sbn.key)?.let { Alerts.cancel(this, it) }
    }

    // Fires when the user changes notification settings, e.g. silences the SMS app while one of its
    // notifications is showing, so setup can confirm it without waiting for the next text.
    override fun onNotificationRankingUpdate(rankingMap: RankingMap) {
        refreshSmsImportance()
    }

    /** Records the current importance of an SMS app notification on screen; false if none is showing. */
    fun refreshSmsImportance(): Boolean {
        val sbn = activeNotifications?.firstOrNull { isWatched(it) && MessageExtractor.extract(it) != null }
            ?: return false
        val importance = importanceOf(sbn.key) ?: return false
        PrototypeSettings(this).observedSmsImportance = importance
        return true
    }

    /** The SMS app made noise: tell the user (at most twice a day) and send them back to setup step 3. */
    private fun warnNotSilent(settings: PrototypeSettings) {
        val now = System.currentTimeMillis()
        if (now - settings.lastSilenceWarningAt < SILENCE_WARNING_INTERVAL_MS) return
        settings.lastSilenceWarningAt = now
        Alerts.warnSmsAppNotSilent(this)
    }

    /** Cancels the SMS app's notification after the user reported it as spam from our alert. */
    fun cancelOriginal(key: String) {
        reposted.remove(key)
        cancelOwn(key)
    }

    private fun cancelOwn(key: String) {
        selfCancelled += key
        cancelNotification(key)
    }

    private fun importanceOf(key: String): Int? {
        val ranking = Ranking()
        return if (currentRanking?.getRanking(key, ranking) == true) ranking.importance else null
    }

    private fun isWatched(sbn: StatusBarNotification) =
        sbn.packageName != packageName && sbn.packageName in watchedPackages()

    private fun watchedPackages(): Set<String> = SmsApps.watchedPackages(this)
}
