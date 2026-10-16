package com.politicaladblocker.prototype

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.PackageInfoCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var settings: PrototypeSettings
    private lateinit var statusView: TextView
    private lateinit var logView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        EventLog.init(this)
        Alerts.ensureChannel(this)
        settings = PrototypeSettings(this)

        statusView = findViewById(R.id.status)
        logView = findViewById(R.id.log)
        findViewById<TextView>(R.id.version).text = versionLabel()
        val keywords = findViewById<EditText>(R.id.keywords).apply { setText(settings.keywordsText) }
        val senders = findViewById<EditText>(R.id.senders).apply { setText(settings.sendersText) }

        findViewById<Switch>(R.id.realert).apply {
            isChecked = settings.realertAllowed
            setOnCheckedChangeListener { _, checked -> settings.realertAllowed = checked }
        }
        findViewById<Switch>(R.id.hide_original).apply {
            isChecked = settings.hideOriginal
            setOnCheckedChangeListener { _, checked -> settings.hideOriginal = checked }
        }

        findViewById<Button>(R.id.grant_access).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<Button>(R.id.mute_sms_app).setOnClickListener { openSmsAppNotificationSettings() }
        findViewById<Button>(R.id.save).setOnClickListener {
            settings.keywordsText = keywords.text.toString()
            settings.sendersText = senders.text.toString()
            Toast.makeText(this, "Rules saved", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.share_log).setOnClickListener {
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, EventLog.snapshot().joinToString("\n"))
            startActivity(Intent.createChooser(send, "Share log"))
        }
        findViewById<Button>(R.id.clear_log).setOnClickListener { EventLog.clear() }

        // Ask once per launch. Asking from onResume would loop: the permission dialog pauses and resumes us.
        requestPostNotificationsIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        EventLog.onChange = ::renderLog
        // "Report spam" may have added senders while we were in the background.
        findViewById<EditText>(R.id.senders).setText(settings.sendersText)
        renderLog()
        renderStatus()
    }

    override fun onPause() {
        super.onPause()
        EventLog.onChange = null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        renderStatus()
    }

    private fun renderStatus() {
        val accessGranted = packageName in NotificationManagerCompat.getEnabledListenerPackages(this)
        statusView.text = buildString {
            appendLine("Notification access: ${if (accessGranted) "granted" else "NOT GRANTED"}")
            appendLine("Listener connected:  ${SmsNotificationListener.isConnected}")
            appendLine("Can post alerts:     ${if (canPostNotifications()) "yes" else "NO"}")
            append("Default SMS app:     ${SmsApps.defaultPackage(this@MainActivity) ?: "unknown"}")
        }
    }

    /** e.g. "v0.2.0 (build 2) · installed Oct 15 20:41", so each sideloaded build is identifiable. */
    private fun versionLabel(): String {
        val info = packageManager.getPackageInfo(packageName, 0)
        val installed = SimpleDateFormat("MMM d HH:mm", Locale.US).format(Date(info.lastUpdateTime))
        return "v${info.versionName} (build ${PackageInfoCompat.getLongVersionCode(info)}) · installed $installed"
    }

    private fun renderLog() {
        logView.text = EventLog.snapshot().joinToString("\n").ifEmpty { "No events yet." }
    }

    private fun openSmsAppNotificationSettings() {
        val smsPackage = SmsApps.defaultPackage(this)
        if (smsPackage == null) {
            Toast.makeText(this, "No default SMS app found", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, smsPackage)
        )
    }

    private fun canPostNotifications() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun requestPostNotificationsIfNeeded() {
        if (!canPostNotifications()) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }
}
