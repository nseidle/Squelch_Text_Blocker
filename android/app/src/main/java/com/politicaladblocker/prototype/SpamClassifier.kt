package com.politicaladblocker.prototype

import android.content.Context
import org.json.JSONObject
import java.io.File
import kotlin.math.exp

/**
 * The on-device spam model: the built-in starter model (trained from assets/starter_corpus.tsv)
 * plus everything this user taught it with Report spam / Not spam. The user's lessons are kept in
 * their own file, so app updates can improve the starter model without losing them.
 */
object SpamClassifier {
    /** Block at or above this spam probability. Conservative: a wrongly blocked text costs more than a missed spam. */
    const val BLOCK_THRESHOLD = 0.95

    /** One report or correction counts as much as this many starter examples. */
    private const val USER_WEIGHT = 2.0

    /** Weaker signals barely move a score, so the rules screen leaves them out. */
    private const val MIN_SIGNAL_SHOWN = 1.5

    private const val CORPUS_ASSET = "starter_corpus.tsv"
    private const val USER_MODEL_FILE = "user_model.json"

    private var starter: NaiveBayes? = null
    private var user: NaiveBayes? = null
    private var combined: NaiveBayes? = null

    data class Verdict(val spamProbability: Double, val reasons: List<String>) {
        val isSpam: Boolean get() = spamProbability >= BLOCK_THRESHOLD

        /** e.g. Looks like spam (98%): "chip in", link to an4fl.com */
        val summary: String
            get() = "Looks like spam (${(spamProbability * 100).toInt()}%)" +
                if (reasons.isEmpty()) "" else ": " + reasons.joinToString(", ")
    }

    @Synchronized
    fun score(context: Context, text: String?, sender: String?): Verdict {
        val result = model(context).score(Features.extract(text, sender))
        val reasons = result.topReasons.mapNotNull(Features::describe).distinct().take(3)
        return Verdict(result.spamProbability, reasons)
    }

    /** A word, phrase, link, or number pattern the model treats as a sign of spam. */
    data class Signal(val description: String, val timesMoreLikely: Double)

    /**
     * The model's strongest spam signals, as the user would read them. With [learnedOnly], just the
     * ones that came from the user's own reports.
     */
    @Synchronized
    fun spamSignals(context: Context, limit: Int, learnedOnly: Boolean = false): List<Signal> {
        val learned = userModel(context).spamCounts.keys
        return model(context).spamSignals()
            .filter { (feature, _) -> !learnedOnly || feature in learned }
            .mapNotNull { (feature, evidence) -> Features.describe(feature)?.let { Signal(it, exp(evidence)) } }
            .filter { it.timesMoreLikely >= MIN_SIGNAL_SHOWN }
            .distinctBy { it.description }
            .take(limit)
    }

    /** How many example texts the built-in starter model was trained on: (spam, wanted). */
    @Synchronized
    fun starterExampleCounts(context: Context): Pair<Int, Int> =
        starterModel(context).let { it.spamDocs.toInt() to it.hamDocs.toInt() }

    /** Teach the model from the user's feedback. [undo] removes an earlier lesson. */
    @Synchronized
    fun learn(context: Context, text: String?, sender: String?, spam: Boolean, undo: Boolean = false) {
        val features = Features.extract(text, sender)
        val weight = if (undo) -USER_WEIGHT else USER_WEIGHT
        userModel(context).learn(features, spam, weight)
        combined?.learn(features, spam, weight)
        saveUserModel(context)
    }

    /** Forgets every Spam / Not spam lesson; the model goes back to the built-in examples (if used). */
    @Synchronized
    fun forgetLearning(context: Context) {
        File(context.filesDir, USER_MODEL_FILE).delete()
        user = null
        combined = null
    }

    /** Call after the user switches the built-in examples on or off. */
    @Synchronized
    fun reload() {
        combined = null
    }

    private fun model(context: Context): NaiveBayes = combined ?: NaiveBayes().also {
        if (PrototypeSettings(context).useStarterModel) it.addAll(starterModel(context))
        it.addAll(userModel(context))
        combined = it
    }

    private fun starterModel(context: Context): NaiveBayes = starter ?: NaiveBayes().also { model ->
        context.assets.open(CORPUS_ASSET).bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
                val (label, sender, text) = line.split('\t', limit = 3)
                model.learn(Features.extract(text, sender), spam = label == "spam")
            }
        }
        starter = model
    }

    private fun userModel(context: Context): NaiveBayes = user ?: NaiveBayes().also { model ->
        val file = File(context.filesDir, USER_MODEL_FILE)
        if (file.exists()) {
            val json = JSONObject(file.readText())
            model.spamDocs = json.optDouble("spamDocs", 0.0)
            model.hamDocs = json.optDouble("hamDocs", 0.0)
            json.optJSONObject("spam")?.let { o -> o.keys().forEach { model.spamCounts[it] = o.getDouble(it) } }
            json.optJSONObject("ham")?.let { o -> o.keys().forEach { model.hamCounts[it] = o.getDouble(it) } }
            model.recount()
        }
        user = model
    }

    private fun saveUserModel(context: Context) {
        val model = user ?: return
        val json = JSONObject()
            .put("spamDocs", model.spamDocs)
            .put("hamDocs", model.hamDocs)
            .put("spam", JSONObject(model.spamCounts as Map<*, *>))
            .put("ham", JSONObject(model.hamCounts as Map<*, *>))
        File(context.filesDir, USER_MODEL_FILE).writeText(json.toString())
    }
}
