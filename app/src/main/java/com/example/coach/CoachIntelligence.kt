package com.example.coach

import com.example.chess.ChessBoardEngine
import com.example.chess.ChessPosition
import com.example.chess.EngineEvaluation
import com.example.chess.PieceColor
import com.example.chess.Square

/**
 * Pena-style AI Coach intelligence layer (upstream A.C.A.S. v2.6):
 * - Extracts referenced algebraic squares for contextual board highlighting
 * - Detects chess concept citations (Pin, Fork, Outpost, Passed Pawn, King Safety, etc.)
 * - Redacts explicit best-move notations in Ask-Only / Move-Hiding coaching mode
 * - Guards against hallucinated illegal moves or blatant evaluation contradictions
 */
object CoachIntelligence {

    private val BRACKET_SQ_REGEX = Regex("""\[([a-h][1-8])\]""")
    private val SAN_MOVE_REGEX = Regex("""(?<![A-Za-z0-9])(O-O-O|O-O|[KQRBN][a-h]?[1-8]?x?[a-h][1-8](?:=[QRBN])?[+#]?|[a-h]x[a-h][1-8](?:=[QRBN])?[+#]?|[a-h][1-8](?:=[QRBN])?[+#]?)(?![A-Za-z0-9])""")
    private val UCI_MOVE_REGEX = Regex("""(?<![A-Za-z0-9])([a-h][1-8][a-h][1-8][qrbn]?)(?![A-Za-z0-9])""")
    private val DEST_SQ_REGEX = Regex("""([a-h][1-8])""")

    private val CONCEPT_RULES: List<Pair<String, Regex>> = listOf(
        "Pin" to Regex("""\b(pin|pinned|pinning)\b""", RegexOption.IGNORE_CASE),
        "Fork" to Regex("""\b(fork|forked|forking|double attack)\b""", RegexOption.IGNORE_CASE),
        "Skewer" to Regex("""\b(skewer|skewered)\b""", RegexOption.IGNORE_CASE),
        "Discovered Attack" to Regex("""\b(discovered attack|discovered check|discovery)\b""", RegexOption.IGNORE_CASE),
        "Back Rank" to Regex("""\b(back[- ]rank)\b""", RegexOption.IGNORE_CASE),
        "Outpost" to Regex("""\b(outpost)\b""", RegexOption.IGNORE_CASE),
        "Passed Pawn" to Regex("""\b(passed pawn|passer)\b""", RegexOption.IGNORE_CASE),
        "King Safety" to Regex("""\b(king safety|castl(?:e|ing|ed)|exposed king|king shelter)\b""", RegexOption.IGNORE_CASE),
        "Open File" to Regex("""\b(open file|semi-open file|half-open file)\b""", RegexOption.IGNORE_CASE),
        "Center Control" to Regex("""\b(center|central control|central square)\b""", RegexOption.IGNORE_CASE),
        "Development" to Regex("""\b(develop(?:ment|ing|ed)?|piece activity|active piece)\b""", RegexOption.IGNORE_CASE),
        "Pawn Structure" to Regex("""\b(pawn structure|isolated pawn|doubled pawn|backward pawn|pawn chain|pawn majority)\b""", RegexOption.IGNORE_CASE),
        "Hanging Piece" to Regex("""\b(hanging|undefended|loose piece|en prise)\b""", RegexOption.IGNORE_CASE),
        "Tempo" to Regex("""\b(tempo|initiative|forcing)\b""", RegexOption.IGNORE_CASE),
        "Weak Square" to Regex("""\b(weak square|hole|color complex|dark squares|light squares)\b""", RegexOption.IGNORE_CASE),
        "Battery" to Regex("""\b(battery|doubled rooks|seventh rank|7th rank)\b""", RegexOption.IGNORE_CASE),
        "Prophylaxis" to Regex("""\b(prophylax|prevent|restrain|blockade)\b""", RegexOption.IGNORE_CASE),
        "Space" to Regex("""\b(space advantage|cramped|space)\b""", RegexOption.IGNORE_CASE),
        "Overloaded" to Regex("""\b(overload(?:ed)?|deflection|decoy)\b""", RegexOption.IGNORE_CASE),
        "Endgame" to Regex("""\b(endgame|opposition|zugzwang|promotion|lucena|philidor)\b""", RegexOption.IGNORE_CASE)
    )

    /** Returns up to [maxSquares] unique algebraic square strings (`e4`, `d5`, …) cited in [text]. */
    fun extractHighlightedSquares(text: String, maxSquares: Int = 6): List<String> {
        if (text.isBlank()) return emptyList()
        val found = LinkedHashSet<String>()
        BRACKET_SQ_REGEX.findAll(text).forEach { m ->
            found.add(m.groupValues[1].lowercase())
            if (found.size >= maxSquares) return found.toList()
        }
        SAN_MOVE_REGEX.findAll(text).forEach { m ->
            val tok = m.groupValues[1]
            if (tok == "O-O" || tok == "O-O-O") return@forEach
            // Skip plain coordinate like "a1" ONLY when lowercase standalone looks fine (chess context is safe)
            val sqs = DEST_SQ_REGEX.findAll(tok).map { it.groupValues[1] }.toList()
            val dest = sqs.lastOrNull() ?: return@forEach
            found.add(dest.lowercase())
            if (found.size >= maxSquares) return found.toList()
        }
        return found.toList()
    }

    /** Parses chess concept citation tags present in a coach reply (capped at [maxConcepts]). */
    fun extractConceptCitations(text: String, maxConcepts: Int = 4): List<String> {
        if (text.isBlank()) return emptyList()
        val out = mutableListOf<String>()
        for ((label, regex) in CONCEPT_RULES) {
            if (regex.containsMatchIn(text)) {
                out.add(label)
                if (out.size >= maxConcepts) break
            }
        }
        return out
    }

    /** Prompt instruction prepended when Ask-Only / Move-Hiding coaching mode is enabled. */
    const val MOVE_HIDING_PROMPT_PREFIX: String =
        "[COACHING RULE: Ask-only mode is ON. Explain strategic plans, tactical motifs, threats, and candidate ideas WITHOUT naming exact best-move coordinates or SAN move notation.] "

    /**
     * Post-processes a coach reply when Ask-Only / Move-Hiding mode is enabled so neither
     * remote LLMs nor offline fallback templates accidentally spoil the exact best move.
     */
    fun redactExactMoves(text: String, bestMoveSan: String?, bestMoveUci: String?): String {
        var out = text
        val cleanSan = bestMoveSan?.trim()?.trimEnd('+', '#', '!', '?').orEmpty()
        if (cleanSan.length >= 2) {
            val escaped = Regex.escape(cleanSan)
            out = out.replace(Regex("(?<![A-Za-z0-9])$escaped[+#!?]*(?![A-Za-z0-9])"), "[best move hidden]")
        }
        val cleanUci = bestMoveUci?.trim().orEmpty()
        if (cleanUci.length >= 4) {
            out = out.replace(Regex("(?<![A-Za-z0-9])${Regex.escape(cleanUci)}(?![A-Za-z0-9])", RegexOption.IGNORE_CASE), "[best move hidden]")
        }
        out = UCI_MOVE_REGEX.replace(out, "[move hidden]")
        return out
    }

    /**
     * Checks explicit move recommendations & decisive advantage claims against [pos] and Stockfish [eval].
     * Returns a concise warning line when a misleading/hallucinated claim is detected, or null if consistent.
     */
    fun factCheckCoachReply(
        text: String,
        pos: ChessPosition?,
        eval: EngineEvaluation?
    ): String? {
        if (text.isBlank() || pos == null) return null
        val notes = mutableListOf<String>()

        // 1. Check explicitly recommended SAN moves ("play Nf3", "try Bb5", "best move is Qd4")
        val recRegex = Regex("""\b(?:play|try|best move is|recommend(?:s|ed)?|consider)\s+(O-O-O|O-O|[KQRBN][a-h]?[1-8]?x?[a-h][1-8](?:=[QRBN])?[+#]?|[a-h]x[a-h][1-8](?:=[QRBN])?[+#]?)\b""")
        val legalSans = ChessBoardEngine.generateLegalMoves(pos)
            .map { normalizeSan(ChessBoardEngine.moveToSan(pos, it)) }
            .toSet()
        val illegalRecommended = recRegex.findAll(text)
            .map { it.groupValues[1] }
            .filter { normalizeSan(it) !in legalSans }
            .distinct()
            .take(2)
            .toList()
        if (illegalRecommended.isNotEmpty()) {
            notes.add("Illegal in current position: ${illegalRecommended.joinToString(", ")}")
        }

        // 2. Check decisive advantage claim contradictions against Stockfish eval
        if (eval != null && !eval.isMaiaPrimary && eval.depth > 0) {
            val cpW = eval.scoreCpWhite
            val claimsWhiteWinning = Regex("""\bwhite is (?:completely |clearly )?winning\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)
            val claimsBlackWinning = Regex("""\bblack is (?:completely |clearly )?winning\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)
            if (claimsWhiteWinning && cpW <= -250 && (eval.mateIn == null || eval.mateIn < 0)) {
                notes.add("Engine disagrees: Black is ahead (${eval.pvLines.firstOrNull()?.formattedScore ?: ""})")
            } else if (claimsBlackWinning && cpW >= 250 && (eval.mateIn == null || eval.mateIn > 0)) {
                notes.add("Engine disagrees: White is ahead (${eval.pvLines.firstOrNull()?.formattedScore ?: ""})")
            }
            val claimsForcedMate = Regex("""\bforced (?:check)?mate in \d+\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)
            if (claimsForcedMate && eval.mateIn == null) {
                notes.add("Engine sees no forced mate at depth ${eval.depth}")
            }
        }

        return notes.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    fun squaresFromLabels(labels: List<String>): List<Square> =
        labels.mapNotNull { Square.fromAlgebraic(it) }

    private fun normalizeSan(san: String): String =
        san.trim().trimEnd('+', '#', '!', '?').replace("0-0-0", "O-O-O").replace("0-0", "O-O")
}
