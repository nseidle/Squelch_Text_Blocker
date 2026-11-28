package com.politicaladblocker.prototype

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.PackageInfoCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    /** First-run setup steps, in order. The user sees only the first incomplete one. */
    private enum class Step { ALLOW_ALERTS, NOTIFICATION_ACCESS, SILENCE_SMS_APP, DONE }

    private lateinit var settings: PrototypeSettings
    private lateinit var setupView: View
    private lateinit var mainView: View

    // Set once the user has been sent to a step's settings screen; if they come back with the step
    // still incomplete, extra help is shown (e.g. Android's "restricted setting" block).
    private val attempted = mutableSetOf<Step>()

    // The step on screen last time we rendered, to detect a step that was just completed.
    private var shownStep: Step? = null
    private var celebrating = false
    // Set when the user is sent to the SMS app's settings; checked when they come back.
    private var checkSilenceOnReturn = false
    // What the status banner's fix button does for the problem currently shown.
    private var statusFix: (() -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        EventLog.init(this)
        Alerts.ensureChannel(this)
        settings = PrototypeSettings(this)

        setupView = findViewById(R.id.setup)
        mainView = findViewById(R.id.main)
        findViewById<TextView>(R.id.version).text = versionLabel()

        findViewById<Button>(R.id.step_action).setOnClickListener { onStepAction() }
        findViewById<Button>(R.id.step_secondary).setOnClickListener { onStepSecondary() }
        findViewById<Button>(R.id.status_action).setOnClickListener { statusFix?.invoke() }
        findViewById<Button>(R.id.show_rules).setOnClickListener {
            startActivity(Intent(this, RulesActivity::class.java))
        }
        Watchdog.schedule(this)
    }

    override fun onResume() {
        super.onResume()
        EventLog.onChange = { render() }
        render()
    }

    override fun onPause() {
        super.onPause()
        EventLog.onChange = null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    private fun render() {
        if (celebrating) return
        if (checkSilenceOnReturn) {
            checkSilenceOnReturn = false
            verifySmsAppSilenced()
        }
        val step = currentStep()
        val previous = shownStep
        shownStep = step
        // Only steps completed while this screen was open get a "Done!" (not on every app launch).
        if (previous != null && step.ordinal > previous.ordinal) celebrate(previous, step) else show(step)
    }

    private fun show(step: Step) {
        if (step == Step.DONE && settings.watchStartedAt == 0L) settings.watchStartedAt = System.currentTimeMillis()
        setupView.visibility = if (step == Step.DONE) View.GONE else View.VISIBLE
        mainView.visibility = if (step == Step.DONE) View.VISIBLE else View.GONE
        if (step == Step.DONE) renderMain() else renderStep(step)
    }

    // ---- Setup ----

    /**
     * Confirms a just-completed step. Intermediate steps auto-advance after a moment; finishing
     * setup waits for a tap so the user reads what happens next.
     */
    private fun celebrate(completed: Step, next: Step) {
        celebrating = true
        setupView.visibility = View.VISIBLE
        mainView.visibility = View.GONE
        findViewById<View>(R.id.step_intro).visibility = View.GONE
        findViewById<View>(R.id.step_hint).visibility = View.GONE
        findViewById<View>(R.id.step_secondary).visibility = View.GONE
        findViewById<TextView>(R.id.step_counter).text = "Step ${completed.ordinal + 1} of ${Step.DONE.ordinal} complete"
        val title = findViewById<TextView>(R.id.step_title)
        val text = findViewById<TextView>(R.id.step_text)
        val action = findViewById<Button>(R.id.step_action)
        if (next == Step.DONE) {
            title.text = "✓ You're all set!"
            text.text = "Squelch is now quietly working. Spam won't make a sound, and real messages will " +
                "alert you as usual. Everything Squelch catches shows up under Messages Squelched."
            action.text = "Show me"
            action.visibility = View.VISIBLE
        } else {
            title.text = "✓ Done!"
            text.text = when (completed) {
                Step.ALLOW_ALERTS -> "Squelch can now let you know when a real message arrives."
                else -> "Squelch can now see incoming messages and quietly set spam aside."
            }
            action.visibility = View.GONE
            handler.postDelayed({ finishCelebrating() }, CELEBRATE_MS)
        }
    }

    private fun finishCelebrating() {
        if (!celebrating) return
        celebrating = false
        findViewById<View>(R.id.step_action).visibility = View.VISIBLE
        render()
    }

    private fun currentStep(): Step = when {
        !NotificationManagerCompat.from(this).areNotificationsEnabled() -> Step.ALLOW_ALERTS
        packageName !in NotificationManagerCompat.getEnabledListenerPackages(this) -> Step.NOTIFICATION_ACCESS
        !smsAppSilenced() -> Step.SILENCE_SMS_APP
        else -> Step.DONE
    }

    private fun renderStep(step: Step) {
        val smsApp = smsAppLabel()
        val retrying = step in attempted
        val (title, text, action) = when (step) {
            Step.ALLOW_ALERTS -> Triple(
                "Allow Squelch's alerts",
                "Squelch alerts you when a real message arrives, so it needs permission to show notifications.",
                "Allow notifications",
            )
            Step.NOTIFICATION_ACCESS -> Triple(
                "Allow device & app notifications",
                "Please allow this app to sit in between your messaging app so that we can silently move " +
                    "unwanted messages to the spam folder.",
                "Open notification settings",
            )
            Step.SILENCE_SMS_APP -> Triple(
                "Silence $smsApp",
                "Squelch now alerts you to real messages itself. In the next screen, keep $smsApp's " +
                    "notifications turned on, tap \"Incoming messages\" and choose Silent.",
                "Open $smsApp settings",
            )
            Step.DONE -> return
        }
        findViewById<TextView>(R.id.step_intro).visibility =
            if (step == Step.ALLOW_ALERTS) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.step_counter).text = "Step ${step.ordinal + 1} of ${Step.DONE.ordinal}"
        findViewById<TextView>(R.id.step_title).text = title
        findViewById<TextView>(R.id.step_text).text = text
        findViewById<Button>(R.id.step_action).text = action

        // Extra help appears only if the user came back without finishing the step.
        val hint = findViewById<TextView>(R.id.step_hint)
        val secondary = findViewById<Button>(R.id.step_secondary)
        val (hintText, secondaryText) = when {
            step == Step.NOTIFICATION_ACCESS && retrying -> Pair(
                "Switch greyed out or blocked as a \"restricted setting\"? Android does this for apps installed " +
                    "outside the Play Store. Open Squelch's app info, tap ⋮ in the top corner, choose " +
                    "\"Allow restricted settings\", then try again.",
                "Open app info",
            )
            step == Step.SILENCE_SMS_APP && settings.observedSmsImportance > NotificationManager.IMPORTANCE_LOW -> Pair(
                "$smsApp is still making sound for incoming messages. In its settings, set incoming messages " +
                    "to Silent. If a conversation is marked Priority, change it to Default too.",
                null,
            )
            step == Step.SILENCE_SMS_APP -> Pair(
                "Don't turn off all $smsApp notifications. Squelch needs to see them to work.",
                null,
            )
            else -> Pair(null, null)
        }
        hint.text = hintText
        hint.visibility = if (hintText == null) View.GONE else View.VISIBLE
        secondary.text = secondaryText
        secondary.visibility = if (secondaryText == null) View.GONE else View.VISIBLE
    }

    private fun onStepAction() {
        if (celebrating) {
            finishCelebrating()
            return
        }
        val step = currentStep()
        attempted += step
        when (step) {
            Step.ALLOW_ALERTS ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    shouldAskForPostNotifications()
                ) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                } else {
                    openAppNotificationSettings(packageName)
                }
            Step.NOTIFICATION_ACCESS -> openNotificationAccessSettings()
            Step.SILENCE_SMS_APP -> {
                val smsPackage = SmsApps.defaultPackage(this)
                if (smsPackage == null) {
                    Toast.makeText(this, "No messaging app found", Toast.LENGTH_SHORT).show()
                } else {
                    checkSilenceOnReturn = true
                    openAppNotificationSettings(smsPackage)
                }
            }
            Step.DONE -> Unit
        }
    }

    private fun onStepSecondary() {
        when (currentStep()) {
            Step.NOTIFICATION_ACCESS -> startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            )
            else -> Unit
        }
    }

    /**
     * Back from the SMS app's settings: if one of its notifications is showing, read its current
     * importance (it reflects the new setting immediately). Otherwise assume the user silenced it;
     * the next incoming text re-checks, and the listener warns if it still makes sound.
     */
    private fun verifySmsAppSilenced() {
        settings.observedSmsImportance = PrototypeSettings.UNKNOWN_IMPORTANCE
        if (SmsNotificationListener.instance?.refreshSmsImportance() != true) settings.confirmSmsAppSilenced()
    }

    // The system dialog can only be shown until the user denies twice; after that, send them to Settings.
    private fun shouldAskForPostNotifications() =
        Step.ALLOW_ALERTS !in attempted || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)

    /** Silent if the last observed SMS notification was silent; otherwise trust the user's confirmation. */
    private fun smsAppSilenced(): Boolean {
        val observed = settings.observedSmsImportance
        if (observed != PrototypeSettings.UNKNOWN_IMPORTANCE) return observed <= NotificationManager.IMPORTANCE_LOW
        return settings.smsSilencedConfirmed
    }

    private fun smsAppLabel(): String {
        val pkg = SmsApps.defaultPackage(this) ?: return "your messaging app"
        return try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            "your messaging app"
        }
    }

    private fun openNotificationAccessSettings() {
        // Android 11+ can open Squelch's own toggle directly instead of the full list.
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(this, SmsNotificationListener::class.java).flattenToString(),
            )
        } else {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    }

    private fun openAppNotificationSettings(pkg: String) {
        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg))
    }

    // ---- Main screen (after setup) ----

    private fun renderMain() {
        renderStatusBanner()
        renderRecent()
        val messages = SpamBox.all(this)
        findViewById<TextView>(R.id.spam_header).text = "Messages Squelched (${messages.size})"
        val list = findViewById<LinearLayout>(R.id.spam_list)
        list.removeAllViews()
        if (messages.isEmpty()) {
            list.addView(emptyNote("Nothing here yet. Spam Squelch blocks or you report will show up here."))
            return
        }
        for (m in messages) {
            list.addView(messageItem(list, m.displaySender, m.receivedAt, m.text, m.reason, "Not spam") { markNotSpam(m) })
        }
    }

    private fun renderRecent() {
        val messages = MessageLog.all(this).take(RECENT_SHOWN)
        val list = findViewById<LinearLayout>(R.id.recent_list)
        list.removeAllViews()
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

    /**
     * Problems that silence real texts come first. After that, setup only proves itself when a real
     * text arrives silently, so until then say we're waiting; if nothing arrives for a day, the SMS
     * app's notifications are probably off.
     */
    private fun renderStatusBanner() {
        val banner = findViewById<TextView>(R.id.status_banner)
        val action = findViewById<Button>(R.id.status_action)
        val smsApp = smsAppLabel()
        val verified = settings.observedSmsImportance != PrototypeSettings.UNKNOWN_IMPORTANCE &&
            settings.observedSmsImportance <= NotificationManager.IMPORTANCE_LOW
        val openSmsSettings = { SmsApps.defaultPackage(this)?.let(::openAppNotificationSettings) ?: Unit }
        val (text, fixButton) = when {
            !Alerts.messageAlertsAudible(this) -> {
                statusFix = { Alerts.openMessageAlertSettings(this) }
                Pair(
                    "Squelch's Message alerts are set to Silent, so real texts arrive without a sound. " +
                        "Set them back to Alerting.",
                    "Open Message alerts settings",
                )
            }
            !SmsNotificationListener.isConnected -> {
                statusFix = ::openNotificationAccessSettings
                Pair(
                    "Squelch isn't connected to your notifications right now, so texts may arrive silently. " +
                        "Turn Squelch's notification access off and on again.",
                    "Open notification access",
                )
            }
            Watchdog.isQuiet(settings) -> {
                statusFix = openSmsSettings
                val since = if (settings.lastSmsSeenAt > 0) {
                    SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(settings.lastSmsSeenAt))
                } else {
                    "setup"
                }
                Pair(
                    "Squelch hasn't seen a text since $since. If you've received texts since then, $smsApp's " +
                        "notifications may be turned off. Keep them on and set only \"Incoming messages\" to Silent.",
                    "Open $smsApp settings",
                )
            }
            !verified -> Pair(
                "Waiting for your next text to confirm everything works. You don't need to do anything.",
                null,
            )
            else -> Pair(null, null)
        }
        banner.text = text
        banner.visibility = if (text == null) View.GONE else View.VISIBLE
        action.text = fixButton
        action.visibility = if (fixButton == null) View.GONE else View.VISIBLE
    }

    private fun markNotSpam(m: SpamMessage) {
        Feedback.notSpam(this, m)
        Toast.makeText(this, "${m.displaySender} will get through from now on", Toast.LENGTH_SHORT).show()
        render()
    }

    private fun reportSpam(m: LoggedMessage) {
        Feedback.reportSpam(this, m.sender, m.number, m.text, m.receivedAt)
        MessageLog.markReported(this, m.id)
        Toast.makeText(this, "Reported. Texts like this will be squelched.", Toast.LENGTH_SHORT).show()
        render()
    }

    /** e.g. "v0.5.0 (build 5) · installed Oct 15 20:41", so each sideloaded build is identifiable. */
    private fun versionLabel(): String {
        val info = packageManager.getPackageInfo(packageName, 0)
        val installed = SimpleDateFormat("MMM d HH:mm", Locale.US).format(Date(info.lastUpdateTime))
        return "v${info.versionName} (build ${PackageInfoCompat.getLongVersionCode(info)}) · installed $installed"
    }

    private companion object {
        /** How long a step's "Done!" stays up before moving on. */
        const val CELEBRATE_MS = 1500L
        /** How many recent messages the main screen lists. */
        const val RECENT_SHOWN = 50

        val timeFormat = SimpleDateFormat("MMM d, h:mm a", Locale.US)
    }
}
