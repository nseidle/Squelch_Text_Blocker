package com.politicaladblocker.prototype

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat

/**
 * Catches Squelch failing silently: notification access revoked, the listener dropped by Android,
 * or no texts seen for a day (e.g. the SMS app's notifications turned off entirely, which Android
 * doesn't let other apps detect directly).
 */
object Watchdog {
    private const val JOB_ID = 1001
    private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
    private const val WARNING_INTERVAL_MS = 24 * 60 * 60 * 1000L
    const val QUIET_LIMIT_MS = 24 * 60 * 60 * 1000L

    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (scheduler.getPendingJob(JOB_ID) != null) return
        scheduler.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, WatchdogJob::class.java))
                .setPeriodic(CHECK_INTERVAL_MS)
                .setPersisted(true)
                .build()
        )
    }

    /** No SMS app notification seen for a day since setup finished (or since the last one). */
    fun isQuiet(settings: PrototypeSettings): Boolean {
        if (settings.watchStartedAt == 0L) return false
        val lastActivity = maxOf(settings.lastSmsSeenAt, settings.watchStartedAt)
        return System.currentTimeMillis() - lastActivity > QUIET_LIMIT_MS
    }

    fun check(context: Context) {
        val settings = PrototypeSettings(context)
        if (settings.watchStartedAt == 0L) return // setup not finished; the app itself guides the user

        if (context.packageName !in NotificationManagerCompat.getEnabledListenerPackages(context)) {
            warn(context, settings, "Squelch is off", "Notification access was turned off, so texts may arrive silently. Tap to fix.")
            return
        }
        if (SmsNotificationListener.instance == null) {
            NotificationListenerService.requestRebind(ComponentName(context, SmsNotificationListener::class.java))
            EventLog.add("Watchdog: listener not connected, requested rebind")
        }
        if (isQuiet(settings)) {
            warn(
                context, settings,
                "Squelch hasn't seen a text in a day",
                "If you've received texts since, your messaging app's notifications may be turned off. Tap to check.",
            )
        }
    }

    private fun warn(context: Context, settings: PrototypeSettings, title: String, text: String) {
        val now = System.currentTimeMillis()
        if (now - settings.lastWatchdogWarningAt < WARNING_INTERVAL_MS) return
        settings.lastWatchdogWarningAt = now
        EventLog.add("Watchdog warning: $title")
        Alerts.warnSetupProblem(context, Alerts.WATCHDOG_WARNING_ID, title, text)
    }
}

class WatchdogJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        EventLog.init(this)
        Watchdog.check(this)
        return false
    }

    override fun onStopJob(params: JobParameters) = false
}
