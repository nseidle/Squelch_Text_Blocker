package com.politicaladblocker.prototype

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import kotlin.math.roundToInt

/** Shows the user the rules Squelch is filtering with right now, in the order they're checked, and lets them change them. */
class FiltersActivity : Activity() {

    private lateinit var content: LinearLayout
    private lateinit var settings: PrototypeSettings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_filters)
        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        content = findViewById(R.id.filters_content)
        settings = PrototypeSettings(this)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        content.removeAllViews()
        val threshold = (SpamClassifier.BLOCK_THRESHOLD * 100).roundToInt()

        body("Squelch checks each text against these rules, in this order.")

        heading("1. Senders you always allow (${settings.allowedSenders.size})")
        body("Always let through. A sender lands here when you tap Not spam.")
        list(settings.allowedSenders, empty = "None yet.")

        heading("2. Senders you reported (${settings.blockedSenders.size})")
        body("Always squelched. A sender lands here when you tap Spam or Report spam.")
        list(settings.blockedSenders, empty = "None yet.")

        heading("3. Your saved contacts")
        body("Initially allow texts from anyone in your contacts. Only an explicit report blocks a contact.")

        val phrases = settings.blockPhrases
        heading("4. Blocked phrases (${phrases.size})")
        body("Texts containing any of these words or phrases are squelched. Capitals and punctuation don't matter.")
        if (phrases.isEmpty()) add("None.", 15f, top = 6, italic = true)
        phrases.forEach { phrase ->
            row("“$phrase”", "Remove") {
                settings.removeBlockPhrase(phrase)
                render()
            }
        }
        addPhraseField()

        heading("5. Spam model")
        val (spamExamples, wantedExamples) = SpamClassifier.starterExampleCounts(this)
        body(
            "Every other text gets a spam score from its words, phrases, links, dollar amounts, and the " +
                "sender's number range. At $threshold% or more, it's squelched. The model learns from every " +
                "Spam and Not spam you tap."
        )
        starterSwitch(spamExamples, wantedExamples)

        subheading("Learned from your reports")
        signals(SpamClassifier.spamSignals(this, LEARNED_SHOWN, learnedOnly = true), empty = "Nothing yet. Tap Spam on a text to teach Squelch.")
        content.addView(textButton("Forget what Squelch learned") { confirmForget() })

        subheading("Strongest spam signals")
        body("How many times more often each one shows up in spam than in wanted texts.")
        signals(SpamClassifier.spamSignals(this, SIGNALS_SHOWN), empty = "None yet.")
    }

    private fun starterSwitch(spamExamples: Int, wantedExamples: Int) {
        content.addView(Switch(this).apply {
            text = "Start from built-in examples"
            textSize = 16f
            isChecked = settings.useStarterModel
            setPadding(0, dp(16), 0, 0)
            setOnCheckedChangeListener { _, checked ->
                settings.useStarterModel = checked
                SpamClassifier.reload()
                render()
            }
        })
        body(
            if (settings.useStarterModel) {
                "Squelch starts out knowing $spamExamples spam and $wantedExamples wanted example texts. Turn " +
                    "this off to train your own model from scratch, using only your Spam and Not spam taps."
            } else {
                "Off: the model knows only what you've taught it. Until you tap Spam on a few texts, it " +
                    "squelches nothing; your reported senders and blocked phrases still work."
            }
        )
    }

    private fun addPhraseField() {
        val field = EditText(this).apply {
            hint = "Add a word or phrase"
            textSize = 16f
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_DONE
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val add = {
            settings.addBlockPhrase(field.text.toString())
            render()
        }
        field.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) add()
            actionId == EditorInfo.IME_ACTION_DONE
        }
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, 0)
            addView(field)
            addView(textButton("Add") { add() })
        })
    }

    private fun confirmForget() {
        AlertDialog.Builder(this)
            .setTitle("Forget what Squelch learned?")
            .setMessage(
                "This clears every Spam and Not spam lesson from the spam model. Your reported and allowed " +
                    "senders and your blocked phrases stay."
            )
            .setPositiveButton("Forget") { _, _ ->
                SpamClassifier.forgetLearning(this)
                EventLog.add("Spam model: forgot everything learned from reports")
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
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

    /** A line of text with a button on the right, e.g. a phrase and Remove. */
    private fun row(text: String, buttonText: String, onClick: () -> Unit) {
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                this.text = text
                textSize = 16f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(textButton(buttonText, onClick))
        })
    }

    private fun textButton(text: String, onClick: () -> Unit): View =
        Button(ContextThemeWrapper(this, R.style.SquelchButton_Borderless), null, 0).apply {
            this.text = text
            setOnClickListener { onClick() }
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
            setPadding(0, dp(top), 0, 0)
        })
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val LEARNED_SHOWN = 30
        const val SIGNALS_SHOWN = 40
    }
}
