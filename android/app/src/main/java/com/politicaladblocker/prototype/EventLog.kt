package com.politicaladblocker.prototype

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Newest-first event log, persisted to a file so it survives process death. Also mirrored to logcat. */
object EventLog {
    private const val TAG = "SpamProto"
    private const val MAX_ENTRIES = 300

    private val entries = ArrayDeque<String>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private var file: File? = null

    /** Called on the main thread whenever the log changes. */
    var onChange: (() -> Unit)? = null

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        val f = File(context.filesDir, "events.log")
        file = f
        if (f.exists()) {
            val kept = f.readLines().takeLast(MAX_ENTRIES)
            f.writeText(kept.joinToString("") { "$it\n" })
            kept.forEach { entries.addFirst(it) }
        }
    }

    @Synchronized
    fun add(message: String) {
        val line = "${timeFormat.format(Date())}  $message"
        Log.i(TAG, line)
        entries.addFirst(line)
        while (entries.size > MAX_ENTRIES) entries.removeLast()
        file?.appendText("$line\n")
        notifyChanged()
    }

    @Synchronized
    fun snapshot(): List<String> = entries.toList()

    @Synchronized
    fun clear() {
        entries.clear()
        file?.writeText("")
        notifyChanged()
    }

    private fun notifyChanged() {
        mainHandler.post { onChange?.invoke() }
    }
}
