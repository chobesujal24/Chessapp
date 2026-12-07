package com.example.chess

import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

enum class BotTimeControl(
    val id: String,
    val label: String,
    val initialSeconds: Int,
    val incrementSeconds: Int
) {
    UNLIMITED("unlimited", "No clock", 0, 0),
    BULLET_2_1("2+1", "2+1", 120, 1),
    BLITZ_3_2("3+2", "3+2", 180, 2),
    BLITZ_5_0("5+0", "5+0", 300, 0),
    BLITZ_5_3("5+3", "5+3", 300, 3),
    RAPID_10_0("10+0", "10+0", 600, 0),
    RAPID_15_10("15+10", "15+10", 900, 10);

    val initialMs: Long get() = initialSeconds * 1000L
    val incrementMs: Long get() = incrementSeconds * 1000L
    val isTimed: Boolean get() = initialSeconds > 0
}

/**
 * Temperature + Top-P (nucleus) sampling and human-like timing utilities for playing
 * offline games against Neural Maia 3 or a trained DoppelMaia twin.
 */
object MaiaMoveSampler {

    const val NEURAL_MAIA_BOT_ID = "bot_neural_maia"

    fun sample(
        candidates: List<Pair<ChessMove, Float>>,
        temperature: Float = 0.85f,
        topP: Float = 0.90f,
        plyCount: Int = 0,
        openingVariety: Boolean = true,
        random: Random = Random.Default
    ): ChessMove? {
        if (candidates.isEmpty()) return null
        val cleaned = candidates
            .map { (move, prob) ->
                move to (prob.takeIf { it.isFinite() && it > 0f } ?: 1e-6f)
            }
            .sortedByDescending { it.second }

        if (cleaned.size == 1) return cleaned.first().first

        val baseTemp = temperature.takeIf { it.isFinite() }?.coerceIn(0f, 2.0f) ?: 0.85f
        // Boost opening variety gently during the first 5 full moves (10 plies)
        // so games don't always repeat the exact same opening line.
        val effectiveTemp = if (openingVariety && plyCount < 10) maxOf(baseTemp, 1.15f) else baseTemp
        if (effectiveTemp <= 0.05f) return cleaned.first().first

        val invTemp = 1.0 / effectiveTemp.toDouble()
        val logits = cleaned.map { (_, p) -> ln(p.toDouble().coerceAtLeast(1e-7)) * invTemp }
        val maxLogit = logits.maxOrNull() ?: 0.0
        val unnormalized = logits.map { exp(it - maxLogit) }
        val total = unnormalized.sum().takeIf { it > 0.0 && it.isFinite() } ?: return cleaned.first().first
        val probs = unnormalized.map { it / total }

        val clampedTopP = topP.takeIf { it.isFinite() }?.coerceIn(0.1f, 1.0f)?.toDouble() ?: 0.90
        val nucleus = mutableListOf<Pair<ChessMove, Double>>()
        var cumulative = 0.0
        for (i in cleaned.indices) {
            nucleus.add(cleaned[i].first to probs[i])
            cumulative += probs[i]
            if (cumulative >= clampedTopP) break
        }

        val nucleusSum = nucleus.sumOf { it.second }.takeIf { it > 0.0 } ?: return cleaned.first().first
        var r = random.nextDouble() * nucleusSum
        for ((move, weight) in nucleus) {
            r -= weight
            if (r <= 0.0) return move
        }
        return nucleus.last().first
    }

    /** Returns a realistic human-like think pause (milliseconds) scaled by confidence and game phase. */
    fun computeHumanThinkDelayMs(
        plyCount: Int,
        topConfidence: Float,
        enabled: Boolean,
        random: Random = Random.Default
    ): Long {
        if (!enabled) return 120L
        val conf = topConfidence.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.4f
        val base = when {
            plyCount < 6 -> 320L
            conf >= 0.75f -> 380L
            conf >= 0.45f -> 680L
            else -> 980L
        }
        val jitter = random.nextLong(0L, if (plyCount < 6) 280L else 520L)
        return (base + jitter).coerceIn(220L, 1800L)
    }

    fun formatClockMs(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        if (safe < 10_000L) {
            val sec = safe / 1000L
            val tenths = (safe % 1000L) / 100L
            return String.format(Locale.US, "0:%02d.%d", sec, tenths)
        }
        val totalSec = (safe + 999L) / 1000L
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%d:%02d", mins, secs)
    }
}
