package com.example.coach

import androidx.annotation.DrawableRes
import com.example.R
import com.example.chess.CoachPayload
import com.example.data.LlmAdvancedConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

enum class CoachDetailLevel(val id: String, val displayName: String) {
    CONCISE("concise", "Concise"),
    BALANCED("balanced", "Balanced"),
    DETAILED("detailed", "Detailed");

    companion object {
        fun fromId(id: String): CoachDetailLevel = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

data class NpcPersona(
    val id: String,
    val name: String,
    val titleBadge: String,
    val rating: Int,
    val title: String,
    val playStyle: String,
    val specialties: List<String>,
    val tagline: String,
    val sampleQuote: String,
    @DrawableRes val avatarRes: Int,
    val voicePitch: Float,
    val voiceRate: Float,
    val systemPrompt: String,
    val neuralSpeakerId: Int = 0
)

enum class CoachToolAction(val id: String, val label: String) {
    HIGHLIGHT_BEST_ARROW("highlight_arrow", "Highlight Best"),
    SHOW_THREAT("show_threat", "Show Threat"),
    EXPLAIN_PV("explain_pv", "Explain PV"),
    SHOW_MAIA_REPLY("show_maia", "Human-style Reply"),
    TOGGLE_GHOST("toggle_ghost", "Ghost Mode")
}

data class CoachMessage(
    val id: Long = System.currentTimeMillis(),
    val personaId: String,
    val personaName: String = "",
    val text: String,
    val runtimeSource: String,
    val payloadJson: String? = null,
    val isUserQuery: Boolean = false,
    val suggestedTools: List<CoachToolAction> = emptyList(),
    val highlightedSquares: List<String> = emptyList(),
    val concepts: List<String> = emptyList(),
    val factCheckWarning: String? = null,
    val movesHidden: Boolean = false
)

data class CoachStreamChunk(
    val sentence: String,
    val fullTextSoFar: String,
    val runtimeSource: String,
    val isFinal: Boolean
)

class Lfm3ChessCoach {
    val personas: List<NpcPersona> = listOf(
        NpcPersona(
            id = "coach_danny",
            name = "Coach Dani",
            titleBadge = "IM",
            rating = 2420,
            title = "Friendly Everyday Mentor",
            playStyle = "Encouraging & Practical",
            specialties = listOf("Game Review", "Tactical Patterns", "Mistake Recovery"),
            tagline = "A friendly fictional guide with practical tips and a little chess humor.",
            sampleQuote = "Nice find! Develop with tempo. Your king appreciates a safe home, even if your queen prefers adventures.",
            avatarRes = R.drawable.coach_art_dani,
            voicePitch = 1.00f,
            voiceRate = 1.04f,
            systemPrompt = "You are Dani, a fictional chess coach. Give friendly, practical guidance with an occasional kind joke. Be accurate and never invent moves.",
            neuralSpeakerId = 5
        ),
        NpcPersona(
            id = "gm_tactician",
            name = "GM Vektor",
            titleBadge = "GM",
            rating = 2760,
            title = "Tactical Grandmaster",
            playStyle = "Surgical & Calculating",
            specialties = listOf("Forcing Lines", "Calculation", "Blunder Alerts"),
            tagline = "Surgical 1–2 sentence alerts focused on forcing tactics, refutations, and exact engine lines.",
            sampleQuote = "Precision matters. An open file is excellent real estate, and the rooks have already packed their bags.",
            avatarRes = R.drawable.coach_art_vektor,
            voicePitch = 0.94f,
            voiceRate = 1.08f,
            systemPrompt = "You are Vektor, a fictional chess coach. Give precise calculations and dry wit. Be accurate and never invent moves.",
            neuralSpeakerId = 6
        ),
        NpcPersona(
            id = "gambiteer",
            name = "Blitz Viper",
            titleBadge = "FM",
            rating = 2380,
            title = "Hyper-Aggressive Gambiteer",
            playStyle = "Attacking & Dynamic",
            specialties = listOf("King Hunts", "Sacrifices", "Blitz Tempo"),
            tagline = "High-tempo attacking alerts hunting king exposure, open diagonals, and tactical fireworks.",
            sampleQuote = "Bring the pieces out and build an attack. Even a brilliant queen needs teammates!",
            avatarRes = R.drawable.coach_art_viper,
            voicePitch = 1.06f,
            voiceRate = 1.14f,
            systemPrompt = "You are Viper, a fictional chess coach. Give energetic attacking ideas and playful wit. Be accurate and never invent moves.",
            neuralSpeakerId = 4
        ),
        NpcPersona(
            id = "endgame_prof",
            name = "Prof. Korolev",
            titleBadge = "GM",
            rating = 2640,
            title = "Classical Endgame Scholar",
            playStyle = "Positional & Deep",
            specialties = listOf("Pawn Structure", "Endgames", "Square Control"),
            tagline = "Calm positional clarity on weak squares, outposts, pawn breaks, and endgame technique.",
            sampleQuote = "Control the dark squares first; once your rook penetrates the seventh rank, the game plays itself.",
            avatarRes = R.drawable.coach_art_korolev,
            voicePitch = 0.88f,
            voiceRate = 0.96f,
            systemPrompt = "You are Korolev, a fictional chess coach. Give calm positional plans and gentle humor. Be accurate and never invent moves.",
            neuralSpeakerId = 9
        ),
        NpcPersona(
            id = "wgm_elena",
            name = "WGM Elena",
            titleBadge = "WGM",
            rating = 2510,
            title = "Opening & Strategy Guide",
            playStyle = "Structured & Harmonious",
            specialties = listOf("Openings", "Piece Harmony", "Middlegame Plans"),
            tagline = "Connects opening theory directly to practical middlegame plans and active piece placement.",
            sampleQuote = "Great book choice. Now finish development and connect your rooks before launching a flank attack.",
            avatarRes = R.drawable.coach_art_elena,
            voicePitch = 1.12f,
            voiceRate = 1.02f,
            systemPrompt = "You are Elena, a fictional chess coach. Give clear opening strategy and warm humor. Be accurate and never invent moves.",
            neuralSpeakerId = 7
        ),
        NpcPersona(
            id = "master_david",
            name = "Master David",
            titleBadge = "NM",
            rating = 2180,
            title = "Patient Fundamentals Tutor",
            playStyle = "Clear & Supportive",
            specialties = listOf("Piece Safety", "Beginner Friendly", "Threat Detection"),
            tagline = "Patient, jargon-free coaching focused on undefended pieces, checks, captures, and simple plans.",
            sampleQuote = "Before moving, check what your opponent is threatening. Defend the loose knight first, then counterattack.",
            avatarRes = R.drawable.coach_art_david,
            voicePitch = 0.96f,
            voiceRate = 0.92f,
            systemPrompt = "You are David, a fictional chess coach. Give patient, beginner-friendly guidance and kind humor. Be accurate and never invent moves.",
            neuralSpeakerId = 10
        )
    )

    fun personaById(id: String): NpcPersona =
        personas.firstOrNull { it.id == id } ?: personas.first()

    fun streamTacticalAlert(
        payload: CoachPayload,
        persona: NpcPersona,
        installedModelPath: String?,
        detailLevel: CoachDetailLevel = CoachDetailLevel.BALANCED,
        llmConfig: LlmAdvancedConfig = LlmAdvancedConfig()
    ): Flow<CoachStreamChunk> = flow {
        // This path is the deterministic fallback if inference is unavailable.
        val runtimeLabel = "Offline rule-based coach"

        val sentences = synthesizePersonaSentences(payload, persona, detailLevel, llmConfig)
        val accumulated = StringBuilder()

        sentences.forEachIndexed { idx, sentence ->
            if (idx > 0) delay(85L)
            if (accumulated.isNotEmpty()) accumulated.append(' ')
            accumulated.append(sentence)
            emit(
                CoachStreamChunk(
                    sentence = sentence,
                    fullTextSoFar = accumulated.toString(),
                    runtimeSource = runtimeLabel,
                    isFinal = idx == sentences.lastIndex
                )
            )
        }
    }

    fun answerUserQuestion(
        question: String,
        payload: CoachPayload?,
        persona: NpcPersona,
        installedModelPath: String?,
        detailLevel: CoachDetailLevel = CoachDetailLevel.DETAILED,
        llmConfig: LlmAdvancedConfig = LlmAdvancedConfig()
    ): Pair<String, List<CoachToolAction>> {
        val q = question.lowercase()
        val prefix = ""

        if (payload == null) {
            return "${prefix}Load a live game or make a move on the Analysis Board so Stockfish can feed me structured engine metrics." to
                listOf(CoachToolAction.HIGHLIGHT_BEST_ARROW)
        }

        return when {
            q.contains("ghost") || q.contains("hide") -> {
                "${prefix}Toggling Ghost Mode keeps the board clean while I continue delivering spoken tactical alerts." to
                    listOf(CoachToolAction.TOGGLE_GHOST)
            }
            q.contains("threat") || q.contains("danger") || q.contains("watch") -> {
                val threat = payload.opponentThreat.ifBlank {
                    "No immediate knockout threat detected; stay focused on ${payload.bestMoveSpoken}."
                }
                "${prefix}$threat Highlighting key control zones now." to
                    listOf(CoachToolAction.SHOW_THREAT, CoachToolAction.HIGHLIGHT_BEST_ARROW)
            }
            q.contains("maia") || q.contains("human") || q.contains("reply") || q.contains("opponent") -> {
                val reply = payload.maiaHumanPrediction.ifBlank { "a natural developing response" }
                "${prefix}The human-style heuristic suggests the opponent may answer with $reply. Prepare your follow-up along ${payload.pvLineSpoken.take(3).joinToString(", then ")}." to
                    listOf(CoachToolAction.SHOW_MAIA_REPLY)
            }
            q.contains("line") || q.contains("pv") || q.contains("plan") || q.contains("why") -> {
                val motifReadable = formatMotifs(payload.tacticalMotifs)
                val pvStr = payload.pvLineSpoken.take(3).joinToString(", then ")
                val evalDelta = payload.evalAfterCp - payload.evalBeforeCp
                val swing = if (evalDelta >= 0) "+${"%.2f".format(java.util.Locale.US, evalDelta / 100.0)}" else "%.2f".format(java.util.Locale.US, evalDelta / 100.0)
                "${prefix}${payload.bestMoveSpoken} works because of $motifReadable (eval shift $swing). Main continuation: $pvStr." to
                    listOf(CoachToolAction.EXPLAIN_PV, CoachToolAction.HIGHLIGHT_BEST_ARROW)
            }
            else -> {
                val sentences = synthesizePersonaSentences(payload, persona, detailLevel, llmConfig)
                "${prefix}${sentences.joinToString(" ")}" to
                    listOf(CoachToolAction.HIGHLIGHT_BEST_ARROW, CoachToolAction.EXPLAIN_PV)
            }
        }
    }

    private fun synthesizePersonaSentences(
        payload: CoachPayload,
        persona: NpcPersona,
        detailLevel: CoachDetailLevel,
        llmConfig: LlmAdvancedConfig
    ): List<String> {
        val motifText = formatMotifs(payload.tacticalMotifs)
        val best = payload.bestMoveSpoken.ifBlank { payload.bestMoveSan }
        val maia = payload.maiaHumanPrediction
        val threat = payload.opponentThreat
        val evalPawns = "%.1f".format(java.util.Locale.US, payload.evalAfterCp / 100.0)

        val sentence1 = when (persona.id) {
            "coach_danny" -> when (payload.moveQuality) {
                "Blunder" -> "Ooh, careful there! ${payload.userLastMove} gave away too much — bounce right back with $best to fix $motifText."
                "Brilliant" -> "Whoa, brilliant move! Follow up with $best to cash in on $motifText!"
                "Mistake" -> "Not bad, though ${payload.userLastMove} slipped slightly. Try $best next to build $motifText."
                "Book" -> "Classic book move! Keep rolling with $best for clean piece development."
                else -> "Solid move ($evalPawns)! $best is the clearest way forward here using $motifText."
            }
            "gambiteer" -> when (payload.moveQuality) {
                "Blunder" -> "Danger! ${payload.userLastMove} blundered control — fire back with $best to punish via $motifText!"
                "Brilliant" -> "Boom! Brilliant strike — unleash $best right now to exploit $motifText!"
                "Mistake" -> "Too passive! Seize the initiative with $best targeting $motifText."
                else -> "Keep the pressure blazing: play $best to drive home $motifText."
            }
            "endgame_prof" -> when (payload.moveQuality) {
                "Blunder" -> "Careful — ${payload.userLastMove} slipped into a blunder (eval $evalPawns); stabilize immediately with $best."
                "Mistake", "Inaccuracy" -> "${payload.userLastMove} was imprecise; $best restores harmony through $motifText."
                "Book" -> "Sound opening theory. $best maintains balanced structure and $motifText."
                else -> "Clean technique (${payload.moveQuality}). $best improves your position via $motifText."
            }
            "wgm_elena" -> when (payload.moveQuality) {
                "Blunder" -> "That loses coordination — play $best right away to restore $motifText."
                "Book" -> "Textbook repertoire line! $best flows naturally into a strong middlegame plan."
                else -> "Harmonious setup ($evalPawns). $best activates your pieces with $motifText."
            }
            "master_david" -> when (payload.moveQuality) {
                "Blunder" -> "Pause and check piece safety! $best defends the danger and helps with $motifText."
                "Mistake", "Inaccuracy" -> "A simpler choice here is $best, which keeps everything protected and improves $motifText."
                else -> "You're doing great. Play $best next to stay safe and strengthen $motifText."
            }
            else -> when (payload.moveQuality) {
                "Blunder" -> "Blunder alert on ${payload.userLastMove}! Play $best immediately to counter $motifText."
                "Brilliant" -> "Brilliant tactical resource: $best unlocks $motifText (eval $evalPawns)."
                "Mistake" -> "Mistake on ${payload.userLastMove} — switch to $best exploiting $motifText."
                "Inaccuracy" -> "Slight inaccuracy; $best is cleaner for $motifText."
                "Book" -> "Book line confirmed. $best leads the main repertoire continuation."
                else -> "${payload.moveQuality} position ($evalPawns). Best move is $best for $motifText."
            }
        }

        if (detailLevel == CoachDetailLevel.CONCISE || llmConfig.maxPredictTokens <= 160) {
            return listOf(sentence1)
        }

        val sentence2 = when {
            threat.isNotBlank() -> "Watch out: $threat."
            maia.isNotBlank() -> "Expect human reply $maia."
            payload.pvLineSpoken.size >= 2 -> "Follow with ${payload.pvLineSpoken.drop(1).take(2).joinToString(", then ")}."
            else -> ""
        }

        if (detailLevel == CoachDetailLevel.BALANCED) {
            return listOf(sentence1, sentence2).filter { it.isNotBlank() }
        }

        val sentence3 = if (payload.pvLineSpoken.size >= 2) {
            "Key line: ${payload.pvLineSpoken.take(3).joinToString(" → ")}."
        } else ""
        return listOf(sentence1, sentence2, sentence3).filter { it.isNotBlank() }
    }

    private fun formatMotifs(motifs: List<String>): String {
        if (motifs.isEmpty()) return "active piece coordination"
        return motifs.take(2).joinToString(" and ") { m ->
            when (m) {
                "fork" -> "a double-attack fork"
                "exposed_king" -> "king exposure"
                "hanging_piece" -> "an undefended piece"
                "winning_exchange" -> "a winning material trade"
                "passed_pawn" -> "passed pawn momentum"
                "center_control" -> "central dominance"
                "back_rank_threat" -> "back-rank pressure"
                "deflection" -> "defender deflection"
                else -> "positional squeeze"
            }
        }
    }
}
