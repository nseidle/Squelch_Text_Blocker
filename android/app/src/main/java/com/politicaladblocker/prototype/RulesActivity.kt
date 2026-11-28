package com.politicaladblocker.prototype

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** Shows the user the rules Squelch is filtering with right now, in the order they're checked. */
class RulesActivity : Activity() {

    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_rules)
        findViewById<Button>(R.id.rules_back).setOnClickListener { finish() }
        content = findViewById(R.id.rules_content)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        content.removeAllViews()
        val settings = PrototypeSettings(this)
        val threshold = (SpamClassifier.BLOCK_THRESHOLD * 100).roundToInt()

        body(
            "Squelch checks each text against these rules, in this order. The first rule that applies " +
                "decides. Everything stays on your phone."
        )

        heading("1. Senders you always allow (${settings.allowedSenders.size})")
        body("Always let through. A sender lands here when you tap Not spam.")
        list(settings.allowedSenders, empty = "None yet.")

        heading("2. Senders you reported (${settings.blockedSenders.size})")
        body("Always squelched. A sender lands here when you tap Spam or Report spam.")
        list(settings.blockedSenders, empty = "None yet.")

        heading("3. Your saved contacts")
        body("Never squelched by the spam model below. Only an explicit report blocks a contact.")

        heading("4. Spam model")
        val (spamExamples, wantedExamples) = SpamClassifier.starterExampleCounts(this)
        body(
            "Every other text gets a spam score from words, phrases, links, dollar amounts, and the " +
                "sender's number range. At $threshold% or more, it's squelched. The model started from " +
                "$spamExamples spam and $wantedExamples wanted example texts, and learns from every " +
                "Spam and Not spam you tap."
        )

        subheading("Learned from your reports")
        signals(SpamClassifier.spamSignals(this, LEARNED_SHOWN, learnedOnly = true), empty = "Nothing yet. Tap Spam on a text to teach Squelch.")

        subheading("Strongest spam signals")
        body("How many times more often each one shows up in spam than in wanted texts.")
        signals(SpamClassifier.spamSignals(this, SIGNALS_SHOWN), empty = "The model isn't loaded yet.")
    }

    private fun signals(signals: List<SpamClassifier.Signal>, empty: String) =
        list(signals.map { "${it.description}  ·  ${formatRatio(it.timesMoreLikely)}" }, empty)

    private fun formatRatio(ratio: Double) = if (ratio >= 10) "${ratio.roundToInt()}×" else "%.1f×".format(ratio)

    private fun heading(text: String) = add(text, 18f, bold = true, top = 28)

    private fun subheading(text: String) = add(text, 16f, bold = true, top = 20)

    private fun body(text: String) = add(text, 15f, top = 6)

    private fun list(items: List<String>, empty: String) {
        if (items.isEmpty()) {
            add(empty, 15f, top = 6, italic = true)
            return
        }
        items.forEach { add("•  $it", 15f, top = 4) }
    }

    private fun add(text: String, size: Float, bold: Boolean = false, italic: Boolean = false, top: Int) {
        content.addView(TextView(this).apply {
            this.text = text
            textSize = size
            setLineSpacing(0f, 1.15f)
            val style = when {
                bold -> Typeface.BOLD
                italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            setTypeface(typeface, style)
            setPadding(0, (top * resources.displayMetrics.density).roundToInt(), 0, 0)
        })
    }

    private companion object {
        const val LEARNED_SHOWN = 30
        const val SIGNALS_SHOWN = 40
    }
}
