package com.politicaladblocker.prototype

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SpamModelTest {

    private data class Example(val spam: Boolean, val sender: String, val text: String)

    private val corpus: List<Example> by lazy {
        File("src/main/assets/starter_corpus.tsv").readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line -> line.split('\t', limit = 3).let { Example(it[0] == "spam", it[1], it[2]) } }
    }

    private fun train(examples: List<Example>) = NaiveBayes().apply {
        examples.forEach { learn(Features.extract(it.text, it.sender), it.spam) }
    }

    /** Each message is scored by a model trained on all the others: accuracy on unseen texts. */
    @Test
    fun leaveOneOutAccuracy() {
        val scored = corpus.indices.map { i ->
            val model = train(corpus.filterIndexed { j, _ -> j != i })
            corpus[i] to model.score(Features.extract(corpus[i].text, corpus[i].sender)).spamProbability
        }
        val spamTotal = corpus.count { it.spam }
        val hamTotal = corpus.size - spamTotal
        for (threshold in listOf(0.5, 0.8, 0.9, 0.95, 0.99)) {
            val caught = scored.count { (e, p) -> e.spam && p >= threshold }
            val wronglyBlocked = scored.count { (e, p) -> !e.spam && p >= threshold }
            println("threshold %.2f: caught %d/%d spam (%.0f%%), wrongly blocked %d/%d wanted"
                .format(threshold, caught, spamTotal, 100.0 * caught / spamTotal, wronglyBlocked, hamTotal))
        }
        val t = SpamClassifier.BLOCK_THRESHOLD
        println("\nMisses and false alarms at the app threshold ($t):")
        scored.filter { (e, p) -> e.spam != (p >= t) }.forEach { (e, p) ->
            println("  [%s %.2f] %s".format(if (e.spam) "MISSED" else "BLOCKED", p, e.text.take(110)))
        }
        val caught = scored.count { (e, p) -> e.spam && p >= t }
        val wronglyBlocked = scored.count { (e, p) -> !e.spam && p >= t }
        assertTrue("catch at least 85% of unseen spam", caught >= 0.85 * spamTotal)
        assertTrue("block at most 1 unseen wanted text", wronglyBlocked <= 1)
    }

    @Test
    fun blockedPhrases() {
        val phrases = PrototypeSettings.DEFAULT_BLOCK_PHRASES
        assertEquals("help your business", SpamRules.matchedPhrase(phrases, "Would 164,000 help YOUR business right now?"))
        assertEquals("legal fund", SpamRules.matchedPhrase(phrases, "Chip in to his legal-fund today"))
        assertEquals("business loan", SpamRules.matchedPhrase(phrases, "𝗕𝘂𝘀𝗶𝗻𝗲𝘀𝘀 𝗟𝗼𝗮𝗻 approved"))
        // Whole words only, so a phrase doesn't fire inside other words.
        assertNull(SpamRules.matchedPhrase(listOf("loan"), "The library has a loaner laptop"))
        assertNull(SpamRules.matchedPhrase(phrases, "Can you help with my business plan?"))
        assertNull(SpamRules.matchedPhrase(phrases, null))
    }

    /** New texts written for this test, not in the training data. */
    @Test
    fun unseenExamples() {
        val model = train(corpus)
        fun p(text: String, sender: String = "") = model.score(Features.extract(text, sender)).spamProbability
        val spam = listOf(
            "Hi it's Sarah from Senate Majority. We're short of our goal before midnight. Chip in $5 now: smp-action.org/l/x9 Stop2End",
            "PATRIOTS: Biden's allies are trying to steal the House. Rush $10 and your gift is 600% matched! gop-win.com/l/aa Reply STOP to quit",
            "Hey, we can fund your business $150k today with same day approval. What's the best email for the terms?",
            "USPS: Your package could not be delivered. Update your address here: usps-track-help.info",
        )
        val wanted = listOf(
            "Hey, are we still on for dinner at 7? I can grab bread on the way.",
            "Your Chase verification code is 448211. Don't share it with anyone.",
            "Did you see the debate? The Senate race is getting interesting",
            "Your prescription is ready for pickup at Walgreens. Reply STOP to opt out.",
        )
        // Genuinely ambiguous out of context; in the app, texts from saved contacts skip the model.
        val hard = listOf("Can you chip in $15 for the teacher gift? I'm collecting by Friday")
        spam.forEach { println("spam   %.3f  %s".format(p(it), it.take(70))) }
        wanted.forEach { println("wanted %.3f  %s".format(p(it), it.take(70))) }
        hard.forEach { println("hard   %.3f  %s".format(p(it), it.take(70))) }
        val t = SpamClassifier.BLOCK_THRESHOLD
        spam.forEach { assertTrue("should block: $it", p(it) >= t) }
        wanted.forEach { assertTrue("should allow: $it", p(it) < t) }
    }
}
