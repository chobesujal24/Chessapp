package com.example.live

import com.example.chess.EngineKind
import com.example.chess.EngineProfile
import com.example.chess.EngineEvaluation
import com.example.chess.ChessPosition
import com.example.chess.HintFilters
import com.example.chess.PieceColor
import com.example.chess.Square
import com.example.chess.ChessBoardEngine
import com.example.chess.ChessVariant

/** Replay only legal PV plies; a hypothetical opposite turn is accepted only when safe. */
internal fun replayLiveLine(fen: String, moves: List<String>, maxFuturePlies: Int): List<ChessPosition> {
    val observed = runCatching { ChessBoardEngine.fromFen(fen, ChessVariant.STANDARD) }.getOrNull() ?: return emptyList()
    val first = moves.firstOrNull() ?: return listOf(observed)
    val initial = if (ChessBoardEngine.generateLegalMoves(observed).any { it.uci == first }) observed
        else HintFilters.flipSideToMoveSafely(observed)?.takeIf { flipped ->
            ChessBoardEngine.generateLegalMoves(flipped).any { it.uci == first }
        } ?: return listOf(observed)
    val frames = mutableListOf(initial)
    var pos = initial
    for (uci in moves.take(1 + maxFuturePlies.coerceIn(0, 100))) {
        val move = ChessBoardEngine.generateLegalMoves(pos).firstOrNull { it.uci == uci } ?: break
        pos = ChessBoardEngine.applyMove(pos, move) ?: break
        frames.add(pos)
    }
    return frames
}

/** Pick the pressed piece's side, or the configured perspective for hypothetical turn analysis. */
internal fun liveSearchPosition(observed: ChessPosition, selected: Square?, alwaysMyTurn: Boolean, perspective: PieceColor): ChessPosition? {
    val target = if (selected != null) observed.board[selected.index]?.color ?: return null
        else if (alwaysMyTurn) perspective else observed.sideToMove
    return if (target == observed.sideToMove) observed else HintFilters.flipSideToMoveSafely(observed)
}

/** Whether automatic live search is useful for the currently observed turn. */
internal fun shouldSearchLiveTurn(onlyOwnTurn: Boolean, isOwnTurn: Boolean, showPremove: Boolean, showOpponentGuess: Boolean): Boolean =
    !onlyOwnTurn || isOwnTurn || showPremove || showOpponentGuess

/** Keep just the explicitly enabled off-turn predictions; never display the opponent PV as our move. */
internal fun offTurnPredictions(evaluation: EngineEvaluation?, showPremove: Boolean, showOpponentGuess: Boolean): EngineEvaluation? {
    if (evaluation == null || (!showPremove && !showOpponentGuess)) return null
    return evaluation.copy(
        pvLines = emptyList(), fusionObjectiveLines = emptyList(),
        maiaPredictionUci = null, maiaPredictionSan = null, maiaPredictionSpoken = null,
        opponentReplyUci = if (showOpponentGuess) evaluation.opponentReplyUci else null,
        opponentReplySan = if (showOpponentGuess) evaluation.opponentReplySan else null,
        premoveUci = if (showPremove) evaluation.premoveUci else null,
        premoveSan = if (showPremove) evaluation.premoveSan else null,
        premoveSpoken = if (showPremove) evaluation.premoveSpoken else null
    )
}

/** Automatic suspension must never override a user's manual pause on return. */
internal fun shouldPauseLive(manual: Boolean, hostActive: Boolean, gameFinished: Boolean): Boolean =
    manual || !hostActive || gameFinished

/** Final-only affects publication, not how many variations the engine searches. */
internal fun shouldPublishLiveEngineUpdate(finalOnly: Boolean, isFinal: Boolean): Boolean = !finalOnly || isFinal

/** Prefer the bundled Lite profile without modifying external or disabled non-native engines. */
internal fun lowLatencyProfiles(profiles: List<EngineProfile>): List<EngineProfile> {
    val hasLite = profiles.any { it.id == "stockfish_19_lite" && it.kind == EngineKind.NATIVE_STOCKFISH_UCI }
    return profiles.map { profile ->
        if (hasLite && profile.kind == EngineKind.NATIVE_STOCKFISH_UCI) {
            lowLatencyNativeProfile(profile.copy(enabled = profile.id == "stockfish_19_lite"))
        } else lowLatencyNativeProfile(profile)
    }
}

/** Explicit opt-in changes enabled native profiles; other engine choices are untouched. */
internal fun lowLatencyNativeProfile(profile: EngineProfile): EngineProfile =
    if (profile.enabled && profile.kind == EngineKind.NATIVE_STOCKFISH_UCI) {
        profile.copy(threads = 1, hashMb = 32, multiPv = 1, depth = 8,
            searchNodes = 50_000L, moveTimeMs = 50)
    } else profile
