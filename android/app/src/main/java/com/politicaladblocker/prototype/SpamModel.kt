package com.politicaladblocker.prototype

import java.text.Normalizer
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln

/** Turns a message into the set of features the spam model scores. Pure Kotlin, no Android. */
object Features {
    private val LINK = Regex(
        """(?:https?://)?(?:[a-z0-9-]+\.)+(?:com|org|net|us|gov|edu|io|co|win|gifts|info|biz|me|app|ly|link|site|online|xyz|ai|vote)(?:/\S*)?"""
    )
    private val MONEY = Regex("""\$\s?\d[\d,]*(?:\.\d+)?\s?(?:k|m|mil|million)?\b""")
    private val WORD = Regex("""[a-z0-9]+""")

    /**
     * Filler words that show up in every kind of text. On their own they only reflect how long the
     * training texts were, not whether they were spam, so they aren't features (phrases that contain
     * them still are, e.g. "chip in").
     */
    private val STOP_WORDS = setOf(
        "a", "also", "am", "an", "and", "are", "as", "at", "be", "been", "but", "by", "did", "do",
        "does", "even", "for", "from", "had", "has", "have", "he", "her", "him", "his", "if", "im",
        "in", "is", "it", "its", "like", "me", "more", "my", "of", "on", "or", "our", "she", "so",
        "that", "the", "their", "them", "there", "they", "this", "to", "us", "was", "we", "were",
        "which", "who", "with",
    )

    fun extract(text: String?, sender: String?): Set<String> {
        val out = LinkedHashSet<String>()
        // NFKC folds stylized Unicode (𝗯𝗼𝗹𝗱, 𝘪𝘵𝘢𝘭𝘪𝘤) and full-width text back to plain letters.
        var t = Normalizer.normalize(text.orEmpty(), Normalizer.Form.NFKC)
            .lowercase(Locale.US)
            .replace('’', '\'')
            .replace("'", "")

        for (m in LINK.findAll(t)) {
            out += "<link>"
            val domain = domainOf(m.value) ?: continue
            out += "dom:$domain"
            // Lookalike and throwaway domains: "usps-redelivery.com", "chase-verify.info", "shawn-4ga.com".
            if ('-' in domain) out += "<hyphen-domain>"
            out += "tld:" + domain.substringAfterLast('.')
        }
        t = LINK.replace(t, " ")
        if (MONEY.containsMatchIn(t)) out += "<money>"
        t = MONEY.replace(t, " ")

        val words = WORD.findAll(t).map { it.value }
            .map { if (it.all(Char::isDigit)) "<num>" else it }
            .filter { it.length >= 2 }
            .toList()
        out += words.filter { it !in STOP_WORDS }
        words.zipWithNext { a, b -> "$a $b" }.forEach { out += it }

        val digits = sender.orEmpty().filter(Char::isDigit)
        when {
            digits.length in 5..6 -> out += "shortcode"
            digits.length >= 10 -> out += "pfx:" + digits.takeLast(10).take(6) // area code + exchange
        }
        return out
    }

    /** "https://i.example.com/x?t=1" -> "example.com" */
    private fun domainOf(link: String): String? {
        val host = link.substringAfter("://").substringBefore('/').removePrefix("www.")
        val labels = host.split('.').filter { it.isNotEmpty() }
        return if (labels.size >= 2) labels.takeLast(2).joinToString(".") else null
    }

    /** User-facing wording for a feature, or null if it isn't worth showing. */
    fun describe(feature: String): String? = when {
        feature == "<num>" -> null
        feature == "<link>" -> "has a link"
        feature == "<money>" -> "dollar amount"
        feature == "<hyphen-domain>" -> "lookalike link"
        feature.startsWith("tld:") -> "link ending .${feature.removePrefix("tld:")}"
        feature == "shortcode" -> "short-code sender"
        feature.startsWith("dom:") -> "link to ${feature.removePrefix("dom:")}"
        feature.startsWith("pfx:") -> feature.removePrefix("pfx:").let { "number range (${it.take(3)}) ${it.drop(3)}-" }
        else -> "\"${feature.replace("<num>", "#")}\""
    }
}

/**
 * Naive Bayes over feature presence ("binarized multinomial"): a feature's evidence compares its
 * share of all spam features with its share of all wanted-text features, so long spam messages
 * don't make every common word look spammy. Counts can be added and removed, so the model can
 * learn from (and un-learn) individual messages. The prior leans toward "wanted" (most texts are),
 * so short texts need clear spam evidence; the training mix itself says nothing about a real inbox.
 */
class NaiveBayes {
    val spamCounts = HashMap<String, Double>()
    val hamCounts = HashMap<String, Double>()
    var spamDocs = 0.0
    var hamDocs = 0.0
    private var spamTotal = 0.0
    private var hamTotal = 0.0
    private var vocabulary = -1 // cached size of the combined vocabulary; -1 = recompute

    fun learn(features: Set<String>, spam: Boolean, weight: Double = 1.0) {
        val counts = if (spam) spamCounts else hamCounts
        for (f in features) {
            val v = (counts[f] ?: 0.0) + weight
            if (v <= 0.0) counts.remove(f) else counts[f] = v
        }
        if (spam) spamDocs = maxOf(0.0, spamDocs + weight) else hamDocs = maxOf(0.0, hamDocs + weight)
        recount()
    }

    fun addAll(other: NaiveBayes) {
        other.spamCounts.forEach { (f, c) -> spamCounts[f] = (spamCounts[f] ?: 0.0) + c }
        other.hamCounts.forEach { (f, c) -> hamCounts[f] = (hamCounts[f] ?: 0.0) + c }
        spamDocs += other.spamDocs
        hamDocs += other.hamDocs
        recount()
    }

    /** Call after changing the count maps directly (e.g. when loading a saved model). */
    fun recount() {
        spamTotal = spamCounts.values.sum()
        hamTotal = hamCounts.values.sum()
        vocabulary = -1
    }

    /** Log-likelihood ratio of a feature being present (spam vs. not), or null if never seen. */
    fun evidence(feature: String): Double? {
        val s = spamCounts[feature] ?: 0.0
        val h = hamCounts[feature] ?: 0.0
        if (s + h < MIN_SUPPORT) return null // seen once: more noise than signal
        if (vocabulary < 0) vocabulary = (spamCounts.keys + hamCounts.keys).size
        val v = vocabulary * ALPHA
        return ln((s + ALPHA) / (spamTotal + v)) - ln((h + ALPHA) / (hamTotal + v))
    }

    /** Features that point toward spam, strongest first, with their log-likelihood ratio. */
    fun spamSignals(): List<Pair<String, Double>> =
        spamCounts.keys.mapNotNull { f -> evidence(f)?.takeIf { it > 0 }?.let { f to it } }
            .sortedByDescending { it.second }

    data class Score(val spamProbability: Double, val topReasons: List<String>)

    fun score(features: Set<String>): Score {
        val evidence = features.mapNotNull { f -> evidence(f)?.let { f to it } }
        val logOdds = PRIOR_LOG_ODDS + evidence.sumOf { it.second }
        val reasons = evidence.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
        return Score(1.0 / (1.0 + exp(-logOdds)), reasons)
    }

    private companion object {
        const val ALPHA = 1.0
        /** Features must appear at least this often (one user report counts 2) to be used. */
        const val MIN_SUPPORT = 2.0
        /** ln(1/9): before reading a text, assume ~10% of texts are spam. */
        const val PRIOR_LOG_ODDS = -2.2
    }
}
