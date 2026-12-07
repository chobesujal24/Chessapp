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
    private val SAN_MOVE_REGEX = Regex("""(?<![A-Za-z0-9-])(O-O-O|O-O|0-0-0|0-0|[KQRBN][a-h]?[1-8]?x?[a-h][1-8](?:=[QRBN])?[+#]?|[a-h]x[a-h][1-8](?:=[QRBN])?[+#]?|[a-h][18]=[QRBN][+#]?|[a-h][1-8](?:=[QRBN])?[+#]?)(?![A-Za-z0-9-])""")
    private val EXPLICIT_SAN_REDACT_REGEX = Regex("""(?<![A-Za-z0-9-])(O-O-O|O-O|0-0-0|0-0|[KQRBN][a-h]?[1-8]?x?[a-h][1-8](?:=[QRBN])?[+#!?]*|[a-h]x[a-h][1-8](?:=[QRBN])?[+#!?]*|[a-h][18]=[QRBN][+#!?]*)(?![A-Za-z0-9-])""")
    private val CONTEXTUAL_PAWN_MOVE_REGEX = Regex("""(\b(?i:play|try|push|advance|move|recommend(?:s|ed)?|consider|best\s+move\s+is|prefer|choose)\s+|(?<![A-Za-z0-9])\d+\.(?:\.\.)?\s*)([a-h][1-8][+#!?]*)(?![A-Za-z0-9=-])""")
    private val PLAIN_ENGLISH_MOVE_REGEX = Regex("""\b(?i:king|queen|rook|bishop|knight|pawn)\s+(?i:to|takes|captures|x)\s+[a-h][1-8](?![A-Za-z0-9-])""")
    private val UCI_MOVE_REGEX = Regex("""(?<![A-Za-z0-9])([a-h][1-8][a-h][1-8][qrbn]?)(?![A-Za-z0-9])""")
    private val DEST_SQ_REGEX = Regex("""([a-h][1-8])""")
    private val REC_EXPLICIT_SAN_REGEX = Regex("""\b(?i:play|try|best\s+move\s+is|recommend(?:s|ed)?|consider)\s+(O-O-O|O-O|0-0-0|0-0|[KQRBN][a-h]?[1-8]?x?[a-h][1-8](?:=[QRBN])?[+#]?|[a-h]x[a-h][1-8](?:=[QRBN])?[+#]?|[a-h][18]=[QRBN][+#]?)(?![A-Za-z0-9=-])""")
    private val REC_PAWN_PUSH_REGEX = Regex("""\b(?i:play|try|best\s+move\s+is|recommend(?:s|ed)?)\s+([a-h][1-8][+#]?)(?![A-Za-z0-9=-])""")
    private val REC_UCI_REGEX = Regex("""\b(?i:play|try|best\s+move\s+is|recommend(?:s|ed)?|consider)\s+([a-h][1-8][a-h][1-8][qrbn]?)(?![A-Za-z0-9-])""")
    private val WHITE_WINNING_REGEX = Regex("""\bwhite is (?:completely |clearly )?winning\b""", RegexOption.IGNORE_CASE)
    private val BLACK_WINNING_REGEX = Regex("""\bblack is (?:completely |clearly )?winning\b""", RegexOption.IGNORE_CASE)
    private val WHITE_MATE_REGEX = Regex("""\b(?:white\s+(?:has|gets|forces|delivers)\s+(?:a\s+)?forced\s+(?:check)?mate|forced\s+(?:check)?mate(?:\s+in\s+\d+)?\s+for\s+white)\b""", RegexOption.IGNORE_CASE)
    private val BLACK_MATE_REGEX = Regex("""\b(?:black\s+(?:has|gets|forces|delivers)\s+(?:a\s+)?forced\s+(?:check)?mate|forced\s+(?:check)?mate(?:\s+in\s+\d+)?\s+for\s+black)\b""", RegexOption.IGNORE_CASE)
    private val FORCED_MATE_IN_N_REGEX = Regex("""\bforced\s+(?:check)?mate\s+in\s+\d+\b""", RegexOption.IGNORE_CASE)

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
            if (tok == "O-O" || tok == "O-O-O" || tok == "0-0" || tok == "0-0-0") return@forEach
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
     * remote LLMs nor offline fallback templates accidentally spoil exact best or candidate moves,
     * while keeping descriptive square discussions (e.g. "outpost on e5", "pin on d6") intact.
     */
    fun redactExactMoves(text: String, bestMoveSan: String?, bestMoveUci: String?): String {
        var out = text
        val cleanSan = bestMoveSan?.trim()?.trimEnd('+', '#', '!', '?').orEmpty()
        if (cleanSan.length >= 2) {
            val forms = buildList {
                add(cleanSan)
                if (cleanSan == "O-O") add("0-0")
                if (cleanSan == "O-O-O") add("0-0-0")
            }
            for (form in forms) {
                val escaped = Regex.escape(form)
                out = out.replace(Regex("(?<![A-Za-z0-9-])$escaped[+#!?]*(?![A-Za-z0-9=-])"), "[best move hidden]")
            }
        }
        val cleanUci = bestMoveUci?.trim().orEmpty()
        if (cleanUci.length >= 4) {
            out = out.replace(
                Regex("(?<![A-Za-z0-9])${Regex.escape(cleanUci)}(?![A-Za-z0-9])", RegexOption.IGNORE_CASE),
                "[best move hidden]"
            )
        }
        out = UCI_MOVE_REGEX.replace(out, "[move hidden]")
        out = EXPLICIT_SAN_REDACT_REGEX.replace(out, "[move hidden]")
        out = CONTEXTUAL_PAWN_MOVE_REGEX.replace(out) { m -> "${m.groupValues[1]}[move hidden]" }
        out = PLAIN_ENGLISH_MOVE_REGEX.replace(out, "[move hidden]")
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

        // 1. Check explicitly recommended SAN & UCI moves (including promotions, castling, check/mate suffixes)
        val legalMoves = ChessBoardEngine.generateLegalMoves(pos)
        val legalSans = legalMoves
            .map { normalizeSan(ChessBoardEngine.moveToSan(pos, it)) }
            .toSet()
        val legalUcis = legalMoves.map { it.uci.lowercase() }.toSet()

        val illegalSan = (REC_EXPLICIT_SAN_REGEX.findAll(text) + REC_PAWN_PUSH_REGEX.findAll(text))
            .map { it.groupValues[1] }
            .filter { normalizeSan(it) !in legalSans }
        val illegalUci = REC_UCI_REGEX.findAll(text)
            .map { it.groupValues[1] }
            .filter { it.lowercase() !in legalUcis }
        val illegalRecommended = (illegalSan + illegalUci)
            .distinct()
            .take(2)
            .toList()
        if (illegalRecommended.isNotEmpty()) {
            notes.add("Illegal in current position: ${illegalRecommended.joinToString(", ")}")
        }

        // 2. Check decisive advantage & forced-mate direction contradictions against Stockfish eval
        if (eval != null && !eval.isMaiaPrimary && eval.depth > 0) {
            val cpW = eval.scoreCpWhite
            val mate = eval.mateIn
            val whiteHasMate = mate != null && (mate > 0 || (mate == 0 && cpW > 0))
            val blackHasMate = mate != null && (mate < 0 || (mate == 0 && cpW < 0))
            val scoreSuffix = eval.pvLines.firstOrNull()?.formattedScore
                ?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()

            val claimsWhiteWinning = WHITE_WINNING_REGEX.containsMatchIn(text)
            val claimsBlackWinning = BLACK_WINNING_REGEX.containsMatchIn(text)
            if (claimsWhiteWinning && (blackHasMate || (cpW <= -250 && !whiteHasMate))) {
                notes.add("Engine disagrees: Black is ahead$scoreSuffix")
            } else if (claimsBlackWinning && (whiteHasMate || (cpW >= 250 && !blackHasMate))) {
                notes.add("Engine disagrees: White is ahead$scoreSuffix")
            }

            val claimsWhiteMate = WHITE_MATE_REGEX.containsMatchIn(text)
            val claimsBlackMate = BLACK_MATE_REGEX.containsMatchIn(text)
            val claimsForcedMateInN = FORCED_MATE_IN_N_REGEX.containsMatchIn(text)
            when {
                claimsWhiteMate && blackHasMate ->
                    notes.add("Engine disagrees: Black has the forced mate$scoreSuffix")
                claimsBlackMate && whiteHasMate ->
                    notes.add("Engine disagrees: White has the forced mate$scoreSuffix")
                (claimsWhiteMate || claimsBlackMate || claimsForcedMateInN) && mate == null ->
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
