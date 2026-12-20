package com.aira.radar.engine

import com.aira.radar.model.BubbleSide
import com.aira.radar.model.ChatBubble
import com.aira.radar.model.LocalAnalysis
import com.aira.radar.model.OrbMood
import kotlin.math.E
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object LocalSignalEngine {

    private val dryKillers = setOf(
        "hmm", "hm", "ok", "okay", "k", "kk", "accha", "acha", "achha",
        "nice", "oh", "ohh", "sahi hai", "yup", "yes", "no", "lol", "haan", "han"
    )

    private val warmTokens = listOf(
        "haha", "hehe", "arre", "oye", "pagal", "yaar", "cute", "miss", "aww",
        "sach", "batao", "bata", "😂", "🤣", "❤️", "🥹", "👀", "✨", "🔥", "!"
    )

    private val stretchedRegex = Regex("([a-zA-Z])\\1{2,}")

    fun analyze(bubbles: List<ChatBubble>, previousInterest: Int? = null): LocalAnalysis {
        if (bubbles.isEmpty()) return LocalAnalysis()

        val themBubbles = bubbles.filter { it.side == BubbleSide.THEM }
        val youBubbles = bubbles.filter { it.side == BubbleSide.YOU }

        // 1. Word Depth & Effort Ratio
        val themWords = themBubbles.sumOf { countWords(it.text) }.coerceAtLeast(1)
        val youWords = youBubbles.sumOf { countWords(it.text) }.coerceAtLeast(1)
        val totalWords = themWords + youWords
        val youEffort = ((youWords.toDouble() / totalWords) * 100.0).roundToInt().coerceIn(5, 95)
        val themEffort = 100 - youEffort

        // 2. Dry-Text Killers
        var dryCount = 0
        themBubbles.forEach { b ->
            val cleaned = b.text.lowercase().trim().replace(Regex("[^a-z0-9 ]"), "")
            if (cleaned in dryKillers || cleaned.length <= 3) {
                dryCount++
            }
        }
        val dryPenalty = if (themBubbles.isNotEmpty()) {
            ((dryCount.toDouble() / themBubbles.size) * 35.0).roundToInt()
        } else 0

        // 3. Curiosity / Question-Back Ratio
        val themQuestions = themBubbles.count { b ->
            val t = b.text.lowercase()
            t.contains("?") || t.contains("kya") || t.contains("kyu") ||
                t.contains("kaise") || t.contains("aur bata") || t.contains("tum ") || t.contains("tu ")
        }
        val questionScore = if (themBubbles.isNotEmpty()) {
            ((themQuestions.toDouble() / themBubbles.size) * 100.0).roundToInt().coerceIn(0, 100)
        } else 40

        // 4. Warmth & Gen-Z Micro-Signals (stretched vowels, playful teasing, emojis)
        var warmHits = 0
        themBubbles.forEach { b ->
            val lower = b.text.lowercase()
            if (stretchedRegex.containsMatchIn(lower)) warmHits += 2
            if (warmTokens.any { lower.contains(it) }) warmHits += 2
            if (countWords(b.text) >= 7) warmHits += 1
        }
        val warmthScore = if (themBubbles.isNotEmpty()) {
            ((warmHits.toDouble() / (themBubbles.size * 3.0)) * 100.0).roundToInt().coerceIn(10, 100)
        } else 50

        // 5. Double-Text Count (user chasing)
        var doubleTexts = 0
        for (i in 1 until bubbles.size) {
            if (bubbles[i].side == BubbleSide.YOU && bubbles[i - 1].side == BubbleSide.YOU) {
                doubleTexts++
            }
        }

        // 6. Reply Latency Math: d* = m * ln(1 + tau / m)
        val themGaps = mutableListOf<Double>()
        val youGaps = mutableListOf<Double>()
        for (i in 1 until bubbles.size) {
            val prev = bubbles[i - 1]
            val curr = bubbles[i]
            if (prev.side != curr.side && prev.timeMinutesOfDay != null && curr.timeMinutesOfDay != null) {
                var diff = curr.timeMinutesOfDay - prev.timeMinutesOfDay
                if (diff < 0) diff += 24 * 60
                if (diff in 0..720) {
                    val mins = max(0.5, diff.toDouble())
                    if (curr.side == BubbleSide.THEM) themGaps.add(mins) else youGaps.add(mins)
                }
            }
        }

        val avgThemReply = if (themGaps.isNotEmpty()) themGaps.average() else 6.0
        val avgYouReply = if (youGaps.isNotEmpty()) youGaps.average() else 2.5
        val tauMinutes = max(30.0, avgThemReply * 6.0).coerceAtMost(720.0)
        val optimalWait = avgThemReply * ln(1.0 + (tauMinutes / max(0.5, avgThemReply)))
        val mirrorConvergence = tauMinutes / (E - 1.0)

        // Timing score (20% weight only — busy warm texters still score high!)
        val timingScore = when {
            avgThemReply <= 5.0 -> 90
            avgThemReply <= 20.0 -> 75
            avgThemReply <= 60.0 -> 58
            else -> 38
        }

        val balanceScore = (100 - abs(50 - themEffort) * 1.4).roundToInt().coerceIn(15, 100)

        // Weighted 6-Signal Interest Score
        val rawInterest = (
            warmthScore * 0.28 +
            questionScore * 0.22 +
            balanceScore * 0.20 +
            timingScore * 0.20 +
            max(0, 100 - dryPenalty * 2) * 0.10
        ).roundToInt() - (doubleTexts * 3)

        val interest = rawInterest.coerceIn(12, 98)

        // Markov-inspired Ghost Risk %
        val ghostRisk = (100 - interest + (dryCount * 6) + (if (avgThemReply > avgYouReply * 3) 10 else 0))
            .coerceIn(5, 95)

        val mood = when {
            interest >= 75 -> OrbMood.HAPPY
            interest >= 45 -> OrbMood.CHILL
            else -> OrbMood.DRY
        }

        val lastThem = themBubbles.lastOrNull()?.text?.lowercase()?.trim() ?: ""
        val reaction = when {
            lastThem in dryKillers -> "Dry alert 💀"
            previousInterest != null && interest - previousInterest >= 8 -> "Vibe ↑ +${interest - previousInterest}%"
            previousInterest != null && previousInterest - interest >= 8 -> "Energy ↓"
            else -> null
        }

        return LocalAnalysis(
            interestScore = interest,
            optimalWaitMinutes = optimalWait,
            mirrorMinutes = mirrorConvergence,
            ghostRiskPercent = ghostRisk,
            youEffortPercent = youEffort,
            themEffortPercent = themEffort,
            dryCount = dryCount,
            questionRatioPercent = questionScore,
            warmthScore = warmthScore,
            doubleTextCount = doubleTexts,
            avgThemReplyMin = avgThemReply,
            avgYouReplyMin = avgYouReply,
            mood = mood,
            quickReaction = reaction
        )
    }

    private fun countWords(text: String): Int =
        text.trim().split(Regex("\\s+")).count { it.isNotBlank() }

    fun formatWait(minutes: Double): String {
        val totalMin = minutes.roundToInt().coerceAtLeast(1)
        return if (totalMin >= 60) {
            val h = totalMin / 60
            val m = totalMin % 60
            if (m == 0) "${h}h" else "${h}h ${m}m"
        } else {
            "${totalMin}m"
        }
    }
}
