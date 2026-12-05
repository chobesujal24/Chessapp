package com.example.chess

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random

data class MaiaPersonalityConfig(
    val targetElo: Int = 1500,
    val aggression: Float = 0.5f,
    val tacticalSharpness: Float = 0.6f,
    val riskAppetite: Float = 0.45f,
    val blunderRealism: Float = 0.35f,
    val openingStyle: String = "Balanced"
)

class MultiEngineCoordinator(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
) {
    companion object {
        private const val TT_SIZE = 1 shl 16 // 65,536 entries
        private const val TT_MASK = TT_SIZE - 1
        private const val TT_EXACT: Byte = 1
        private const val TT_LOWER: Byte = 2
        private const val TT_UPPER: Byte = 3

        private val zobristPieces = LongArray(64 * 12).also { arr ->
            val rng = Random(0x5F19C4E55A1B2C3DL)
            for (i in arr.indices) arr[i] = rng.nextLong()
        }
        private val zobristSideBlack = Random(0x19F00D987654321L).nextLong()
        private val zobristCastle = LongArray(16).also { arr ->
            val rng = Random(0x44571E0099887766L)
            for (i in arr.indices) arr[i] = rng.nextLong()
        }
        private val zobristEpFile = LongArray(9).also { arr ->
            val rng = Random(0x69A55A0123456789L)
            for (i in arr.indices) arr[i] = rng.nextLong()
        }
    }

    /**
     * Per-evaluation isolated Stockfish-19 Max search context with Zobrist Transposition Table,
     * 2-slot Killer Move table, and 64x64 History Heuristic table.
     */
    private class SearchContext(
        var nodes: Long = 0L,
        var deadlineMs: Long = Long.MAX_VALUE,
        var searchAborted: Boolean = false,
        val contemptCp: Int = 0,
        val ttKeys: LongArray = LongArray(TT_SIZE),
        val ttScores: IntArray = IntArray(TT_SIZE),
        val ttDepths: ByteArray = ByteArray(TT_SIZE),
        val ttFlags: ByteArray = ByteArray(TT_SIZE),
        val ttBestMoves: IntArray = IntArray(TT_SIZE),
        val killer1: IntArray = IntArray(40),
        val killer2: IntArray = IntArray(40),
        val history: IntArray = IntArray(64 * 64)
    )

    private fun packMove(m: ChessMove): Int {
        val promo = when (m.promotion) {
            PieceType.QUEEN -> 1
            PieceType.ROOK -> 2
            PieceType.BISHOP -> 3
            PieceType.KNIGHT -> 4
            else -> 0
        }
        return (m.from.index shl 10) or (m.to.index shl 4) or promo
    }

    private fun computeZobristHash(pos: ChessPosition): Long {
        var h = 0L
        for (sq in 0 until 64) {
            val p = pos.board[sq] ?: continue
            val typeIdx = when (p.type) {
                PieceType.PAWN -> 0
                PieceType.KNIGHT -> 1
                PieceType.BISHOP -> 2
                PieceType.ROOK -> 3
                PieceType.QUEEN -> 4
                PieceType.KING -> 5
            }
            val colorOffset = if (p.color == PieceColor.WHITE) 0 else 6
            h = h xor zobristPieces[sq * 12 + colorOffset + typeIdx]
        }
        if (pos.sideToMove == PieceColor.BLACK) h = h xor zobristSideBlack
        val castleIdx = (if ('K' in pos.castlingRights) 1 else 0) or
            (if ('Q' in pos.castlingRights) 2 else 0) or
            (if ('k' in pos.castlingRights) 4 else 0) or
            (if ('q' in pos.castlingRights) 8 else 0)
        h = h xor zobristCastle[castleIdx]
        val epIdx = pos.enPassantSquare?.file?.let { it + 1 } ?: 0
        h = h xor zobristEpFile[epIdx]
        return h
    }

    private fun storeTt(ctx: SearchContext, key: Long, depth: Int, flag: Byte, score: Int, bestMoveCode: Int) {
        val idx = (key.toInt() and TT_MASK)
        if (ctx.ttFlags[idx].toInt() == 0 || depth >= ctx.ttDepths[idx].toInt() || ctx.ttKeys[idx] != key) {
            ctx.ttKeys[idx] = key
            ctx.ttDepths[idx] = depth.coerceIn(0, 127).toByte()
            ctx.ttFlags[idx] = flag
            ctx.ttScores[idx] = score
            if (bestMoveCode != 0) ctx.ttBestMoves[idx] = bestMoveCode
        }
    }

    // Oriented rank 0 (White 1st rank) -> rank 7 (White 8th rank)
    private val pawnPst = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0,
        5, 10, 10, -22, -22, 10, 10, 5,
        5, -5, -10, 2, 2, -10, -5, 5,
        0, 0, 4, 26, 26, 4, 0, 0,
        5, 5, 14, 30, 30, 14, 5, 5,
        14, 14, 24, 34, 34, 24, 14, 14,
        55, 55, 55, 62, 62, 55, 55, 55,
        0, 0, 0, 0, 0, 0, 0, 0
    )

    private val knightPst = intArrayOf(
        -50, -40, -30, -30, -30, -30, -40, -50,
        -40, -20, 0, 5, 5, 0, -20, -40,
        -30, 5, 14, 18, 18, 14, 5, -30,
        -30, 2, 18, 24, 24, 18, 2, -30,
        -30, 6, 18, 24, 24, 18, 6, -30,
        -30, 2, 14, 18, 18, 14, 2, -30,
        -40, -20, 0, 0, 0, 0, -20, -40,
        -50, -40, -30, -30, -30, -30, -40, -50
    )

    private val bishopPst = intArrayOf(
        -20, -10, -10, -10, -10, -10, -10, -20,
        -10, 6, 0, 0, 0, 0, 6, -10,
        -10, 10, 12, 10, 10, 12, 10, -10,
        -10, 2, 14, 16, 16, 14, 2, -10,
        -10, 6, 8, 16, 16, 8, 6, -10,
        -10, 0, 8, 12, 12, 8, 0, -10,
        -10, 0, 0, 0, 0, 0, 0, -10,
        -20, -10, -10, -10, -10, -10, -10, -20
    )

    private val rookPst = intArrayOf(
        0, 0, 6, 12, 12, 6, 0, 0,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        -5, 0, 0, 0, 0, 0, 0, -5,
        8, 14, 14, 14, 14, 14, 14, 8,
        0, 0, 0, 5, 5, 0, 0, 0
    )

    private val queenPst = intArrayOf(
        -20, -10, -10, -5, -5, -10, -10, -20,
        -10, 0, 5, 0, 0, 0, 0, -10,
        -10, 5, 6, 6, 6, 6, 0, -10,
        0, 0, 6, 6, 6, 6, 0, -5,
        -5, 0, 6, 6, 6, 6, 0, -5,
        -10, 0, 6, 6, 6, 6, 0, -10,
        -10, 0, 0, 0, 0, 0, 0, -10,
        -20, -10, -10, -5, -5, -10, -10, -20
    )

    private val kingMidPst = intArrayOf(
        22, 34, 12, 0, 0, 10, 34, 22,
        20, 22, 0, 0, 0, 0, 22, 20,
        -10, -20, -20, -20, -20, -20, -20, -10,
        -20, -30, -30, -40, -40, -30, -30, -20,
        -30, -40, -40, -50, -50, -40, -40, -30,
        -30, -40, -40, -50, -50, -40, -40, -30,
        -30, -40, -40, -50, -50, -40, -40, -30,
        -30, -40, -40, -50, -50, -40, -40, -30
    )

    private val kingEndPst = intArrayOf(
        -40, -30, -20, -15, -15, -20, -30, -40,
        -25, -15, -5, 0, 0, -5, -15, -25,
        -15, -5, 12, 18, 18, 12, -5, -15,
        -15, 0, 18, 26, 26, 18, 0, -15,
        -15, 0, 18, 26, 26, 18, 0, -15,
        -15, -5, 12, 18, 18, 12, -5, -15,
        -25, -15, -5, 0, 0, -5, -15, -25,
        -40, -30, -20, -15, -15, -20, -30, -40
    )

    suspend fun evaluatePosition(
        pos: ChessPosition,
        profiles: List<EngineProfile>,
        maiaConfig: MaiaPersonalityConfig = MaiaPersonalityConfig(),
        bookHitUci: String? = null,
        perspective: PieceColor = pos.sideToMove,
        globalContemptCp: Int = 0,
        moveOverheadMs: Int = 40,
        premoveSafetyThresholdCp: Int = 80
    ): EngineEvaluation = withContext(Dispatchers.Default) {
        val enabled = profiles.filter { it.enabled }.ifEmpty {
            listOf(
                EngineProfile(
                    id = "sf_default",
                    name = "Stockfish-UCI (Local)",
                    kind = EngineKind.NATIVE_STOCKFISH_UCI
                )
            )
        }
        val primaryProfile = enabled.firstOrNull {
            it.kind == EngineKind.NATIVE_STOCKFISH_UCI ||
                it.kind == EngineKind.FAIRY_VARIANT ||
                it.kind == EngineKind.WASM_FALLBACK
        } ?: enabled.first()

        val wsProfile = enabled.firstOrNull { it.kind == EngineKind.EXTERNAL_WS }
        val maiaProfile = enabled.firstOrNull { it.kind == EngineKind.MAIA_HUMAN }

        val activeNames = enabled.map { it.name }
        val legal = ChessBoardEngine.generateLegalMoves(pos)

        if (legal.isEmpty()) {
            val whiteScore = when (pos.variant) {
                ChessVariant.ANTICHESS -> if (pos.sideToMove == PieceColor.WHITE) 29000 else -29000
                ChessVariant.HORDE -> {
                    val whitePieces = pos.board.count { it?.color == PieceColor.WHITE }
                    if (whitePieces == 0) -29000
                    else if (ChessBoardEngine.isKingInCheck(pos, PieceColor.BLACK)) 29000
                    else 0
                }
                else -> {
                    val inCheck = ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)
                    if (inCheck) {
                        if (pos.sideToMove == PieceColor.WHITE) -29000 else 29000
                    } else 0
                }
            }
            val inCheck = pos.variant != ChessVariant.ANTICHESS && ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)
            return@withContext EngineEvaluation(
                fen = pos.toFen(),
                variant = pos.variant,
                depth = 1,
                nodesEvaluated = 1,
                scoreCpWhite = whiteScore,
                mateIn = if (inCheck) 0 else null,
                squareControl = ChessBoardEngine.computeSquareControlHeatmap(pos, perspective),
                activeEngineNames = activeNames
            )
        }

        val legalUciSet = legal.map { it.uci }.toHashSet()
        val wsPvLines = if (wsProfile != null && wsProfile.wsUrl.startsWith("ws")) {
            queryExternalWebSocketUci(pos, wsProfile).filter { pv ->
                val first = pv.movesUci.firstOrNull()
                first != null && first in legalUciSet
            }
        } else emptyList()

        val requestedDepth = primaryProfile.depth.coerceIn(1, 16)
        val multiPv = primaryProfile.multiPv.coerceIn(1, 5)
        val rawBudget = primaryProfile.moveTimeMs.coerceIn(150, 6000)
        val effectiveBudget = (rawBudget - moveOverheadMs.coerceIn(0, 300)).coerceAtLeast(120)
        val clampedContempt = globalContemptCp.coerceIn(-100, 100)
        val clampedPremoveThreshold = premoveSafetyThresholdCp.coerceIn(10, 300)

        val ctx = SearchContext(
            nodes = 0L,
            deadlineMs = System.currentTimeMillis() + effectiveBudget,
            searchAborted = false,
            contemptCp = clampedContempt
        )

        val (scoredMoves, completedDepth) = iterativeDeepeningRootSearch(ctx, pos, legal, requestedDepth, primaryProfile)
        val sortedMoves = scoredMoves.sortedByDescending { it.second }
        val bookMove = bookHitUci?.let { uci -> legal.firstOrNull { it.uci == uci } }

        val localPvLines = sortedMoves.take(multiPv).mapIndexed { idx, (move, moverScoreCp) ->
            val whiteCp = if (pos.sideToMove == PieceColor.WHITE) moverScoreCp else -moverScoreCp
            val pvMoves = extractTacticalPvLine(ctx, pos, move, 6)
            val pvSans = mutableListOf<String>()
            val pvSpoken = mutableListOf<String>()
            var cur = pos
            for (pm in pvMoves) {
                val san = ChessBoardEngine.moveToSan(cur, pm)
                pvSans.add(san)
                pvSpoken.add(ChessBoardEngine.sanToSpoken(san))
                cur = ChessBoardEngine.applyMoveUnchecked(cur, pm)
            }
            val mateIn = if (abs(moverScoreCp) > 25000) {
                val sign = if (whiteCp > 0) 1 else -1
                val pliesToMate = (29000 - abs(moverScoreCp)).coerceAtLeast(1)
                sign * ((pliesToMate + 1) / 2).coerceAtLeast(1)
            } else null

            PvLine(
                rank = idx + 1,
                scoreCp = whiteCp,
                mateIn = mateIn,
                movesUci = pvMoves.map { it.uci },
                movesSan = pvSans,
                bestMoveSpoken = pvSpoken.firstOrNull() ?: move.uci,
                pvSpoken = pvSpoken,
                sourceEngine = primaryProfile.name
            )
        }.toMutableList()

        if (bookMove != null) {
            val bookPv = extractTacticalPvLine(ctx, pos, bookMove, 4)
            val bookSans = mutableListOf<String>()
            val bookSpoken = mutableListOf<String>()
            var cur = pos
            for (pm in bookPv) {
                val san = ChessBoardEngine.moveToSan(cur, pm)
                bookSans.add(san)
                bookSpoken.add(ChessBoardEngine.sanToSpoken(san))
                cur = ChessBoardEngine.applyMoveUnchecked(cur, pm)
            }
            val bookLine = PvLine(
                rank = 1,
                scoreCp = localPvLines.firstOrNull()?.scoreCp ?: 25,
                movesUci = bookPv.map { it.uci },
                movesSan = bookSans,
                bestMoveSpoken = bookSpoken.firstOrNull() ?: bookMove.uci,
                pvSpoken = bookSpoken,
                sourceEngine = "BookSmith Repertoire"
            )
            localPvLines.removeAll { it.movesUci.firstOrNull() == bookMove.uci }
            localPvLines.add(0, bookLine)
            for (i in localPvLines.indices) {
                localPvLines[i] = localPvLines[i].copy(rank = i + 1)
            }
        }

        val finalPvLines = if (wsPvLines.isNotEmpty()) wsPvLines else localPvLines.take(multiPv)
        val topLine = finalPvLines.firstOrNull()
        val bestMoveObj = topLine?.movesUci?.firstOrNull()?.let { uci -> legal.firstOrNull { it.uci == uci } }

        val maiaPrediction = if (maiaProfile != null || bestMoveObj != null) {
            val targetPos = if (bestMoveObj != null) ChessBoardEngine.applyMoveUnchecked(pos, bestMoveObj) else pos
            predictMaiaHumanMove(targetPos, maiaConfig)
        } else null

        // A.C.A.S Opponent Reply & Premove Intelligence
        val isOwnTurn = pos.sideToMove == perspective
        var oppReplyUci: String? = null
        var oppReplySan: String? = null
        var premoveUci: String? = null
        var premoveSan: String? = null
        var premoveSpoken: String? = null
        var premoveSafe = false
        var premoveConf = 0f
        var premoveReason = ""

        if (isOwnTurn) {
            oppReplyUci = topLine?.movesUci?.getOrNull(1) ?: maiaPrediction?.first?.uci
            oppReplySan = topLine?.movesSan?.getOrNull(1) ?: maiaPrediction?.second
            if (bestMoveObj != null && oppReplyUci != null) {
                val afterOwn = ChessBoardEngine.applyMoveUnchecked(pos, bestMoveObj)
                val oppLegal = ChessBoardEngine.generateLegalMoves(afterOwn)
                val oppMove = oppLegal.firstOrNull { it.uci == oppReplyUci }
                if (oppMove != null) {
                    val afterOpp = ChessBoardEngine.applyMoveUnchecked(afterOwn, oppMove)
                    val pmLegal = ChessBoardEngine.generateLegalMoves(afterOpp)
                    val pmMove = topLine?.movesUci?.getOrNull(2)?.let { u -> pmLegal.firstOrNull { it.uci == u } }
                        ?: pmLegal.maxByOrNull { m ->
                            val nxt = ChessBoardEngine.applyMoveUnchecked(afterOpp, m)
                            -quiescenceNoAbort(ctx, nxt, -25000, 25000, 2)
                        }
                    if (pmMove != null) {
                        premoveUci = pmMove.uci
                        premoveSan = ChessBoardEngine.moveToSan(afterOpp, pmMove)
                        premoveSpoken = ChessBoardEngine.sanToSpoken(premoveSan)
                        val isRecapture = afterOpp.pieceAt(pmMove.to) != null && pmMove.to == oppMove.to
                        val afterPm = ChessBoardEngine.applyMoveUnchecked(afterOpp, pmMove)
                        val givesCheck = ChessBoardEngine.isKingInCheck(afterPm, afterPm.sideToMove)
                        val evalAfterPm = -quiescenceNoAbort(ctx, afterPm, -25000, 25000, 2)
                        val evalBeforePm = quiescenceNoAbort(ctx, afterOpp, -25000, 25000, 2)
                        premoveSafe = (isRecapture || pmMove.isCastle || givesCheck) &&
                            (evalAfterPm >= evalBeforePm - clampedPremoveThreshold)
                        premoveConf = when {
                            isRecapture && premoveSafe -> 0.92f
                            givesCheck && premoveSafe -> 0.88f
                            pmMove.isCastle -> 0.84f
                            else -> 0.68f
                        }
                        premoveReason = when {
                            isRecapture -> "Safe recapture vs ${oppReplySan ?: "reply"}"
                            givesCheck -> "Forcing check vs ${oppReplySan ?: "reply"}"
                            pmMove.isCastle -> "Castle safety premove"
                            else -> "Follow-up vs ${oppReplySan ?: "reply"}"
                        }
                    }
                }
            }
        } else {
            oppReplyUci = topLine?.movesUci?.firstOrNull()
            oppReplySan = topLine?.movesSan?.firstOrNull()
            if (bestMoveObj != null) {
                val afterOpp = ChessBoardEngine.applyMoveUnchecked(pos, bestMoveObj)
                val pmLegal = ChessBoardEngine.generateLegalMoves(afterOpp)
                val pmMove = topLine?.movesUci?.getOrNull(1)?.let { u -> pmLegal.firstOrNull { it.uci == u } }
                    ?: maiaPrediction?.first?.takeIf { m -> pmLegal.any { it.uci == m.uci } }
                    ?: pmLegal.maxByOrNull { m ->
                        val nxt = ChessBoardEngine.applyMoveUnchecked(afterOpp, m)
                        -quiescenceNoAbort(ctx, nxt, -25000, 25000, 2)
                    }
                if (pmMove != null) {
                    premoveUci = pmMove.uci
                    premoveSan = ChessBoardEngine.moveToSan(afterOpp, pmMove)
                    premoveSpoken = ChessBoardEngine.sanToSpoken(premoveSan)
                    val isRecapture = afterOpp.pieceAt(pmMove.to) != null && pmMove.to == bestMoveObj.to
                    val afterPm = ChessBoardEngine.applyMoveUnchecked(afterOpp, pmMove)
                    val givesCheck = ChessBoardEngine.isKingInCheck(afterPm, afterPm.sideToMove)
                    val evalAfterPm = -quiescenceNoAbort(ctx, afterPm, -25000, 25000, 2)
                    val evalBeforePm = quiescenceNoAbort(ctx, afterOpp, -25000, 25000, 2)
                    premoveSafe = (isRecapture || pmMove.isCastle || givesCheck) &&
                        (evalAfterPm >= evalBeforePm - clampedPremoveThreshold)
                    premoveConf = when {
                        isRecapture && premoveSafe -> 0.94f
                        givesCheck && premoveSafe -> 0.89f
                        pmMove.isCastle -> 0.85f
                        else -> 0.74f
                    }
                    premoveReason = when {
                        isRecapture -> "Instant recapture vs ${oppReplySan ?: "enemy"}"
                        givesCheck -> "Instant check vs ${oppReplySan ?: "enemy"}"
                        pmMove.isCastle -> "Safe castle premove"
                        else -> "Queue premove vs ${oppReplySan ?: "enemy"}"
                    }
                }
            }
        }

        val (motifs, threat) = ChessBoardEngine.extractTacticalMotifs(pos, bestMoveObj)
        val heatmap = ChessBoardEngine.computeSquareControlHeatmap(pos, perspective)

        EngineEvaluation(
            fen = pos.toFen(),
            variant = pos.variant,
            depth = completedDepth,
            nodesEvaluated = ctx.nodes,
            scoreCpWhite = topLine?.scoreCp ?: 0,
            mateIn = topLine?.mateIn,
            pvLines = finalPvLines,
            maiaPredictionUci = maiaPrediction?.first?.uci,
            maiaPredictionSan = maiaPrediction?.second,
            maiaPredictionSpoken = maiaPrediction?.second?.let { ChessBoardEngine.sanToSpoken(it) },
            maiaConfidence = maiaPrediction?.third ?: 0f,
            opponentReplyUci = oppReplyUci,
            opponentReplySan = oppReplySan,
            premoveUci = premoveUci,
            premoveSan = premoveSan,
            premoveSpoken = premoveSpoken,
            premoveConfidence = premoveConf,
            premoveIsSafe = premoveSafe,
            premoveReason = premoveReason,
            squareControl = heatmap,
            tacticalMotifs = motifs,
            opponentThreatSpoken = threat,
            activeEngineNames = activeNames,
            bookHitMoveUci = bookMove?.uci
        )
    }

    fun predictMaiaHumanMove(
        pos: ChessPosition,
        config: MaiaPersonalityConfig
    ): Triple<ChessMove, String, Float>? {
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        if (legal.isEmpty()) return null
        val localCtx = SearchContext()

        val scored = legal.map { move ->
            val next = ChessBoardEngine.applyMoveUnchecked(pos, move)
            var score = -quiescenceNoAbort(localCtx, next, -25000, 25000, 3)
            val isCapture = pos.pieceAt(move.to) != null || move.isEnPassant
            val isCheck = ChessBoardEngine.isKingInCheck(next, next.sideToMove)
            val isCenter = move.to.file in 2..5 && move.to.rank in 2..5
            if (isCapture) score += (35 * config.aggression).toInt()
            if (isCheck) score += (45 * config.tacticalSharpness).toInt()
            if (isCenter) score += 18
            if (move.isCastle) score += (35 * (1f - config.riskAppetite)).toInt()
            // Subtle opening style bias
            when (config.openingStyle.lowercase()) {
                "gambit" -> if (isCapture || move.to.rank in 3..4) score += 14
                "solid" -> if (move.isCastle || !isCapture) score += 10
                "hypermodern" -> if (move.to.file in listOf(1, 6)) score += 12
            }
            move to score
        }.sortedByDescending { it.second }

        val eloFactor = ((2000 - config.targetElo).coerceIn(100, 1000)) / 1000.0
        val temp = (35.0 + eloFactor * 140.0 + config.blunderRealism * 60.0)
        val bestScore = scored.first().second
        val weights = scored.take(6).map { (_, s) ->
            exp((s - bestScore) / temp).coerceAtLeast(0.01)
        }
        val total = weights.sum()
        val probs = weights.map { (it / total).toFloat() }
        val chosenIdx = if (config.targetElo >= 1700) 0 else {
            val roll = (abs(pos.toFen().hashCode()) % 100) / 100f
            var acc = 0f
            var idx = 0
            for (i in probs.indices) {
                acc += probs[i]
                if (roll <= acc) {
                    idx = i
                    break
                }
            }
            idx
        }
        val chosen = scored[chosenIdx].first
        val san = ChessBoardEngine.moveToSan(pos, chosen)
        return Triple(chosen, san, probs[chosenIdx].coerceIn(0.18f, 0.94f))
    }

    private fun iterativeDeepeningRootSearch(
        ctx: SearchContext,
        pos: ChessPosition,
        legal: List<ChessMove>,
        requestedDepth: Int,
        profile: EngineProfile
    ): Pair<List<Pair<ChessMove, Int>>, Int> {
        val maxDepth = when {
            profile.limitStrength && profile.uciElo < 1300 -> 1
            profile.limitStrength && profile.uciElo < 1700 -> requestedDepth.coerceAtMost(2)
            profile.limitStrength && profile.uciElo < 2100 -> requestedDepth.coerceAtMost(4)
            profile.skillLevel < 6 -> 1
            profile.skillLevel < 12 -> requestedDepth.coerceAtMost(3)
            else -> requestedDepth.coerceIn(2, 16)
        }
        val noiseAmp = when {
            profile.limitStrength -> ((2500 - profile.uciElo).coerceAtLeast(0) / 18)
            profile.skillLevel < 20 -> (20 - profile.skillLevel) * 10
            else -> 0
        }

        val ordered = orderMoves(ctx, pos, legal, 0, 0)
        var bestCompleted = ArrayList<Pair<ChessMove, Int>>(ordered.size)
        for (move in ordered) {
            val next = ChessBoardEngine.applyMoveUnchecked(pos, move)
            val score = -quiescenceNoAbort(ctx, next, -30000, 30000, 6)
            bestCompleted.add(move to score)
        }
        bestCompleted.sortByDescending { it.second }
        var completedDepth = 1
        val multiPvTarget = profile.multiPv.coerceIn(1, 5)

        for (d in 2..maxDepth) {
            if (System.currentTimeMillis() >= ctx.deadlineMs) break
            ctx.searchAborted = false
            val candidateMoves = bestCompleted.map { it.first }
            val currentIter = ArrayList<Pair<ChessMove, Int>>(candidateMoves.size)

            var alpha = -30000
            val beta = 30000
            for (idx in candidateMoves.indices) {
                val move = candidateMoves[idx]
                val next = ChessBoardEngine.applyMoveUnchecked(pos, move)
                // Full-window search for top MultiPV slots, PVS null-window for remaining moves
                val score = if (idx < multiPvTarget || alpha <= -29500) {
                    -negamax(ctx, next, d - 1, -beta, -alpha, ply = 1, allowNullMove = true)
                } else {
                    var s = -negamax(ctx, next, d - 1, -alpha - 1, -alpha, ply = 1, allowNullMove = true)
                    if (!ctx.searchAborted && s > alpha) {
                        s = -negamax(ctx, next, d - 1, -beta, -alpha, ply = 1, allowNullMove = true)
                    }
                    s
                }
                if (ctx.searchAborted) break
                currentIter.add(move to score)
                // Keep alpha tight only after filling MultiPV candidates
                if (currentIter.size >= multiPvTarget) {
                    val nthBest = currentIter.map { it.second }.sortedDescending()[multiPvTarget - 1]
                    if (nthBest > alpha) alpha = nthBest
                }
            }
            if (!ctx.searchAborted && currentIter.size == candidateMoves.size) {
                currentIter.sortByDescending { it.second }
                bestCompleted = currentIter
                completedDepth = d
                val rootHash = computeZobristHash(pos)
                storeTt(ctx, rootHash, d, TT_EXACT, bestCompleted.first().second, packMove(bestCompleted.first().first))
                if (abs(bestCompleted.first().second) > 25000) break
            } else {
                // Salvage partial deep result if best move was proven stronger before timeout
                if (currentIter.isNotEmpty() && currentIter.first().second > bestCompleted.first().second + 40) {
                    val merged = LinkedHashMap<String, Pair<ChessMove, Int>>()
                    currentIter.forEach { merged[it.first.uci] = it }
                    bestCompleted.forEach { merged.putIfAbsent(it.first.uci, it) }
                    bestCompleted = ArrayList(merged.values.sortedByDescending { it.second })
                }
                break
            }
        }

        val finalScored = if (noiseAmp > 0) {
            bestCompleted.map { (m, s) -> m to (s + Random.nextInt(-noiseAmp, noiseAmp + 1)) }
        } else {
            bestCompleted
        }
        return finalScored to completedDepth
    }

    private fun hasNonPawnMaterial(pos: ChessPosition, color: PieceColor): Boolean {
        for (i in 0 until 64) {
            val p = pos.board[i] ?: continue
            if (p.color == color && p.type != PieceType.PAWN && p.type != PieceType.KING) return true
        }
        return false
    }

    private fun negamax(
        ctx: SearchContext,
        pos: ChessPosition,
        depthInit: Int,
        alphaInit: Int,
        betaInit: Int,
        ply: Int,
        allowNullMove: Boolean
    ): Int {
        ctx.nodes++
        if ((ctx.nodes and 255L) == 0L && System.currentTimeMillis() > ctx.deadlineMs) {
            ctx.searchAborted = true
            return 0
        }
        if (ctx.searchAborted) return 0

        if (pos.variant == ChessVariant.KING_OF_THE_HILL) {
            val wk = ChessBoardEngine.findKing(pos, PieceColor.WHITE)
            val bk = ChessBoardEngine.findKing(pos, PieceColor.BLACK)
            val center = { sq: Square? -> sq != null && sq.file in 3..4 && sq.rank in 3..4 }
            if (center(wk)) return if (pos.sideToMove == PieceColor.WHITE) 28000 - ply else -28000 + ply
            if (center(bk)) return if (pos.sideToMove == PieceColor.BLACK) 28000 - ply else -28000 + ply
        }
        if (pos.variant == ChessVariant.THREE_CHECK) {
            if (pos.whiteChecksGiven >= 3) return if (pos.sideToMove == PieceColor.WHITE) 28000 - ply else -28000 + ply
            if (pos.blackChecksGiven >= 3) return if (pos.sideToMove == PieceColor.BLACK) 28000 - ply else -28000 + ply
        }
        if (pos.variant == ChessVariant.RACING_KINGS) {
            val wk = ChessBoardEngine.findKing(pos, PieceColor.WHITE)
            val bk = ChessBoardEngine.findKing(pos, PieceColor.BLACK)
            if (wk?.rank == 7) return if (pos.sideToMove == PieceColor.WHITE) 28000 - ply else -28000 + ply
            if (bk?.rank == 7) return if (pos.sideToMove == PieceColor.BLACK) 28000 - ply else -28000 + ply
        }

        val inCheck = pos.variant != ChessVariant.ANTICHESS && ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)
        // Check extension: never drop into quiescence while in check (up to ply 24)
        val depth = if (inCheck && ply < 24) depthInit + 1 else depthInit

        if (depth <= 0) {
            return quiescence(ctx, pos, alphaInit, betaInit, 8)
        }

        var alpha = alphaInit
        var beta = betaInit
        val origAlpha = alpha

        // Transposition Table probe
        val hash = computeZobristHash(pos)
        val ttIdx = hash.toInt() and TT_MASK
        var ttBestMoveCode = 0
        if (ctx.ttFlags[ttIdx].toInt() != 0 && ctx.ttKeys[ttIdx] == hash) {
            ttBestMoveCode = ctx.ttBestMoves[ttIdx]
            if (ctx.ttDepths[ttIdx].toInt() >= depth) {
                val ttScore = ctx.ttScores[ttIdx]
                when (ctx.ttFlags[ttIdx]) {
                    TT_EXACT -> return ttScore
                    TT_LOWER -> if (ttScore > alpha) alpha = ttScore
                    TT_UPPER -> if (ttScore < beta) beta = ttScore
                }
                if (alpha >= beta) return ttScore
            }
        }

        val isPvNode = (beta - alpha) > 1

        // Null-Move Pruning (Standard Chess only, non-PV, not in check, has non-pawn pieces)
        if (allowNullMove &&
            !isPvNode &&
            !inCheck &&
            depth >= 3 &&
            pos.variant == ChessVariant.STANDARD &&
            hasNonPawnMaterial(pos, pos.sideToMove)
        ) {
            val nullPos = pos.copy(
                sideToMove = pos.sideToMove.opposite(),
                enPassantSquare = null
            )
            val reduction = if (depth >= 6) 3 else 2
            val nullScore = -negamax(ctx, nullPos, depth - 1 - reduction, -beta, -beta + 1, ply + 1, allowNullMove = false)
            if (ctx.searchAborted) return 0
            if (nullScore >= beta && abs(nullScore) < 25000) {
                return beta
            }
        }

        val moves = ChessBoardEngine.generateLegalMoves(pos)
        if (moves.isEmpty()) {
            if (pos.variant == ChessVariant.ANTICHESS) return 28000 - ply
            if (pos.variant == ChessVariant.HORDE) {
                val whitePieces = pos.board.count { it?.color == PieceColor.WHITE }
                if (whitePieces == 0) return if (pos.sideToMove == PieceColor.WHITE) -29000 + ply else 29000 - ply
            }
            return if (inCheck) -29000 + ply else -ctx.contemptCp
        }

        val ordered = orderMoves(ctx, pos, moves, ply, ttBestMoveCode)
        var best = -30000
        var bestMoveCode = 0

        for (moveIdx in ordered.indices) {
            val move = ordered[moveIdx]
            val isCaptureOrPromo = pos.pieceAt(move.to) != null || move.isEnPassant || move.promotion != null
            val next = ChessBoardEngine.applyMoveUnchecked(pos, move)

            val score: Int
            if (moveIdx == 0) {
                score = -negamax(ctx, next, depth - 1, -beta, -alpha, ply + 1, allowNullMove = true)
            } else {
                // Late Move Reductions (LMR) for quiet late moves
                val doLmr = depth >= 3 && moveIdx >= 3 && !inCheck && !isCaptureOrPromo && !move.isCastle
                val reducedDepth = if (doLmr) {
                    val r = if (moveIdx >= 10 && depth >= 5) 2 else 1
                    (depth - 1 - r).coerceAtLeast(1)
                } else {
                    depth - 1
                }

                var s = -negamax(ctx, next, reducedDepth, -alpha - 1, -alpha, ply + 1, allowNullMove = true)
                if (!ctx.searchAborted && s > alpha && reducedDepth < depth - 1) {
                    s = -negamax(ctx, next, depth - 1, -alpha - 1, -alpha, ply + 1, allowNullMove = true)
                }
                if (!ctx.searchAborted && s > alpha && s < beta) {
                    s = -negamax(ctx, next, depth - 1, -beta, -alpha, ply + 1, allowNullMove = true)
                }
                score = s
            }

            if (ctx.searchAborted) return 0
            if (score > best) {
                best = score
                bestMoveCode = packMove(move)
            }
            if (score > alpha) alpha = score
            if (alpha >= beta) {
                if (!isCaptureOrPromo && ply < ctx.killer1.size) {
                    val code = packMove(move)
                    if (ctx.killer1[ply] != code) {
                        ctx.killer2[ply] = ctx.killer1[ply]
                        ctx.killer1[ply] = code
                    }
                    val hIdx = move.from.index * 64 + move.to.index
                    ctx.history[hIdx] = (ctx.history[hIdx] + depth * depth).coerceAtMost(20000)
                }
                break
            }
        }

        val flag = when {
            best <= origAlpha -> TT_UPPER
            best >= beta -> TT_LOWER
            else -> TT_EXACT
        }
        storeTt(ctx, hash, depth, flag, best, bestMoveCode)
        return best
    }

    private fun quiescence(ctx: SearchContext, pos: ChessPosition, alphaInit: Int, beta: Int, qDepth: Int): Int {
        ctx.nodes++
        if ((ctx.nodes and 255L) == 0L && System.currentTimeMillis() > ctx.deadlineMs) {
            ctx.searchAborted = true
            return 0
        }
        if (ctx.searchAborted) return 0
        val standPat = staticEvaluate(pos, ctx.contemptCp)
        if (qDepth <= 0) return standPat
        var alpha = alphaInit
        if (standPat >= beta) return beta
        // Delta pruning: if even winning a queen cannot raise alpha, prune
        if (pos.variant == ChessVariant.STANDARD && standPat + 980 < alpha) return alpha
        if (standPat > alpha) alpha = standPat

        val tacticalMoves = ChessBoardEngine.generateLegalMoves(pos)
            .filter { pos.pieceAt(it.to) != null || it.isEnPassant || it.promotion != null }
            .sortedByDescending { m ->
                val victimVal = if (m.isEnPassant) PieceType.PAWN.valueCp else (pos.pieceAt(m.to)?.type?.valueCp ?: 0)
                val attackerVal = pos.pieceAt(m.from)?.type?.valueCp ?: 100
                10 * victimVal - attackerVal + (m.promotion?.valueCp ?: 0)
            }
        for (move in tacticalMoves.take(12)) {
            val next = ChessBoardEngine.applyMoveUnchecked(pos, move)
            val score = -quiescence(ctx, next, -beta, -alpha, qDepth - 1)
            if (ctx.searchAborted) return 0
            if (score >= beta) return beta
            if (score > alpha) alpha = score
        }
        return alpha
    }

    private fun quiescenceNoAbort(ctx: SearchContext, pos: ChessPosition, alphaInit: Int, beta: Int, qDepth: Int): Int {
        ctx.nodes++
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        if (legal.isEmpty()) {
            if (pos.variant == ChessVariant.ANTICHESS) return 28000
            if (pos.variant == ChessVariant.HORDE) {
                val whitePieces = pos.board.count { it?.color == PieceColor.WHITE }
                if (whitePieces == 0) return if (pos.sideToMove == PieceColor.WHITE) -29000 else 29000
            }
            return if (ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)) -29000 else -ctx.contemptCp
        }
        val standPat = staticEvaluate(pos, ctx.contemptCp)
        if (qDepth <= 0) return standPat
        var alpha = alphaInit
        if (standPat >= beta) return beta
        if (standPat > alpha) alpha = standPat

        val tacticalMoves = legal
            .filter { pos.pieceAt(it.to) != null || it.isEnPassant || it.promotion != null }
            .sortedByDescending { m ->
                val victimVal = if (m.isEnPassant) PieceType.PAWN.valueCp else (pos.pieceAt(m.to)?.type?.valueCp ?: 0)
                val attackerVal = pos.pieceAt(m.from)?.type?.valueCp ?: 100
                10 * victimVal - attackerVal + (m.promotion?.valueCp ?: 0)
            }
        for (move in tacticalMoves.take(10)) {
            val next = ChessBoardEngine.applyMoveUnchecked(pos, move)
            val score = -quiescenceNoAbort(ctx, next, -beta, -alpha, qDepth - 1)
            if (score >= beta) return beta
            if (score > alpha) alpha = score
        }
        return alpha
    }

    private fun orderMoves(
        ctx: SearchContext,
        pos: ChessPosition,
        moves: List<ChessMove>,
        ply: Int,
        ttBestMoveCode: Int
    ): List<ChessMove> {
        val k1 = if (ply < ctx.killer1.size) ctx.killer1[ply] else 0
        val k2 = if (ply < ctx.killer2.size) ctx.killer2[ply] else 0
        return moves.sortedByDescending { m ->
            val code = packMove(m)
            if (code == ttBestMoveCode && ttBestMoveCode != 0) return@sortedByDescending 1_000_000
            var score = 0
            val victim = pos.pieceAt(m.to)
            val attacker = pos.pieceAt(m.from)
            if (victim != null) {
                score += 100_000 + 10 * victim.type.valueCp - (attacker?.type?.valueCp ?: 0)
            } else if (m.isEnPassant) {
                score += 100_900
            } else {
                if (code == k1 && k1 != 0) score += 80_000
                else if (code == k2 && k2 != 0) score += 70_000
                score += ctx.history[m.from.index * 64 + m.to.index]
            }
            if (m.promotion != null) score += 120_000 + m.promotion.valueCp * 2
            if (m.isCastle) score += 250
            if (m.to.file in 3..4 && m.to.rank in 3..4) score += 35
            if (attacker != null && (attacker.type == PieceType.KNIGHT || attacker.type == PieceType.BISHOP)) {
                val homeRank = if (attacker.color == PieceColor.WHITE) 0 else 7
                if (m.from.rank == homeRank && m.to.rank != homeRank) score += 25
            }
            score
        }
    }

    private fun extractTacticalPvLine(ctx: SearchContext, pos: ChessPosition, firstMove: ChessMove, maxPlies: Int): List<ChessMove> {
        val line = mutableListOf(firstMove)
        var cur = ChessBoardEngine.applyMoveUnchecked(pos, firstMove)
        val seenHashes = HashSet<Long>()
        seenHashes.add(computeZobristHash(pos))

        repeat(maxPlies - 1) {
            val h = computeZobristHash(cur)
            if (!seenHashes.add(h)) return line
            val legal = ChessBoardEngine.generateLegalMoves(cur)
            if (legal.isEmpty()) return line

            val ttIdx = h.toInt() and TT_MASK
            val ttMove = if (ctx.ttFlags[ttIdx].toInt() != 0 && ctx.ttKeys[ttIdx] == h) {
                val code = ctx.ttBestMoves[ttIdx]
                legal.firstOrNull { packMove(it) == code }
            } else null

            val bestReply = ttMove ?: orderMoves(ctx, cur, legal, 1, 0).take(10).maxByOrNull { m ->
                -quiescenceNoAbort(ctx, ChessBoardEngine.applyMoveUnchecked(cur, m), -28000, 28000, 2)
            } ?: return line

            line.add(bestReply)
            cur = ChessBoardEngine.applyMoveUnchecked(cur, bestReply)
        }
        return line
    }

    fun staticEvaluate(pos: ChessPosition, contemptCp: Int = 0): Int {
        var mgWhite = 0
        var egWhite = 0
        var phase = 0
        var whiteBishops = 0
        var blackBishops = 0
        var whiteHordePieces = 0
        val whitePawnFiles = IntArray(8)
        val blackPawnFiles = IntArray(8)
        val whiteMaxPawnRank = IntArray(8) { -1 }
        val blackMinPawnRank = IntArray(8) { 8 }
        var whiteKingSq: Square? = null
        var blackKingSq: Square? = null

        for (idx in 0 until 64) {
            val p = pos.board[idx] ?: continue
            val file = idx % 8
            val rank = idx / 8
            when (p.type) {
                PieceType.KNIGHT, PieceType.BISHOP -> phase += 1
                PieceType.ROOK -> phase += 2
                PieceType.QUEEN -> phase += 4
                PieceType.PAWN -> {
                    if (p.color == PieceColor.WHITE) {
                        whitePawnFiles[file]++
                        if (rank > whiteMaxPawnRank[file]) whiteMaxPawnRank[file] = rank
                    } else {
                        blackPawnFiles[file]++
                        if (rank < blackMinPawnRank[file]) blackMinPawnRank[file] = rank
                    }
                }
                PieceType.KING -> {
                    if (p.color == PieceColor.WHITE) whiteKingSq = Square.fromIndex(idx)
                    else blackKingSq = Square.fromIndex(idx)
                }
            }
            if (pos.variant == ChessVariant.HORDE && p.color == PieceColor.WHITE) {
                whiteHordePieces++
            }
        }
        val clampedPhase = phase.coerceIn(0, 24)

        val passedMgBonus = intArrayOf(0, 8, 14, 24, 42, 74, 118, 0)
        val passedEgBonus = intArrayOf(0, 12, 22, 38, 68, 114, 175, 0)

        for (idx in 0 until 64) {
            val p = pos.board[idx] ?: continue
            val sq = Square.fromIndex(idx)
            val pstIdx = if (p.color == PieceColor.WHITE) sq.rank * 8 + sq.file else (7 - sq.rank) * 8 + sq.file
            val baseVal = if (pos.variant == ChessVariant.HORDE && p.type == PieceType.KING) 0 else p.type.valueCp
            var mgVal = baseVal
            var egVal = baseVal

            when (p.type) {
                PieceType.PAWN -> {
                    mgVal += pawnPst[pstIdx]
                    egVal += pawnPst[pstIdx] + (if (p.color == PieceColor.WHITE) sq.rank else (7 - sq.rank)) * 6
                    val ownFiles = if (p.color == PieceColor.WHITE) whitePawnFiles else blackPawnFiles
                    val oppMinOrMax = if (p.color == PieceColor.WHITE) blackMinPawnRank else whiteMaxPawnRank
                    if (ownFiles[sq.file] > 1 && pos.variant != ChessVariant.HORDE) {
                        mgVal -= 14; egVal -= 20
                    }
                    val leftAdj = if (sq.file > 0) ownFiles[sq.file - 1] else 0
                    val rightAdj = if (sq.file < 7) ownFiles[sq.file + 1] else 0
                    if (leftAdj == 0 && rightAdj == 0 && pos.variant != ChessVariant.HORDE) {
                        mgVal -= 15; egVal -= 18 // Isolated pawn penalty
                    }
                    // Passed pawn check
                    if (pos.variant != ChessVariant.HORDE) {
                        val isPassed = if (p.color == PieceColor.WHITE) {
                            var clear = true
                            for (f in (sq.file - 1).coerceAtLeast(0)..(sq.file + 1).coerceAtMost(7)) {
                                if (blackPawnFiles[f] > 0 && blackMinPawnRank[f] > sq.rank) {
                                    clear = false; break
                                }
                            }
                            clear
                        } else {
                            var clear = true
                            for (f in (sq.file - 1).coerceAtLeast(0)..(sq.file + 1).coerceAtMost(7)) {
                                if (whitePawnFiles[f] > 0 && whiteMaxPawnRank[f] < sq.rank) {
                                    clear = false; break
                                }
                            }
                            clear
                        }
                        if (isPassed) {
                            val relRank = if (p.color == PieceColor.WHITE) sq.rank else (7 - sq.rank)
                            mgVal += passedMgBonus[relRank]
                            egVal += passedEgBonus[relRank]
                        }
                    }
                    if (pos.variant == ChessVariant.HORDE && p.color == PieceColor.WHITE) {
                        mgVal += sq.rank * 12; egVal += sq.rank * 12
                    }
                }
                PieceType.KNIGHT -> {
                    mgVal += knightPst[pstIdx]
                    egVal += knightPst[pstIdx] - 6
                    // Knight outpost bonus in enemy territory supported on files c-f
                    val relRank = if (p.color == PieceColor.WHITE) sq.rank else (7 - sq.rank)
                    if (relRank in 4..5 && sq.file in 2..5) {
                        mgVal += 18; egVal += 12
                    }
                }
                PieceType.BISHOP -> {
                    if (p.color == PieceColor.WHITE) whiteBishops++ else blackBishops++
                    mgVal += bishopPst[pstIdx]
                    egVal += bishopPst[pstIdx] + 8
                }
                PieceType.ROOK -> {
                    var rBonus = rookPst[pstIdx]
                    val ownPawns = if (p.color == PieceColor.WHITE) whitePawnFiles[sq.file] else blackPawnFiles[sq.file]
                    val oppPawns = if (p.color == PieceColor.WHITE) blackPawnFiles[sq.file] else whitePawnFiles[sq.file]
                    if (ownPawns == 0) rBonus += if (oppPawns == 0) 26 else 14
                    val relRank = if (p.color == PieceColor.WHITE) sq.rank else (7 - sq.rank)
                    if (relRank == 6) rBonus += 26 // Rook on 7th rank
                    mgVal += rBonus
                    egVal += rBonus + 12
                }
                PieceType.QUEEN -> {
                    mgVal += queenPst[pstIdx]
                    egVal += queenPst[pstIdx]
                }
                PieceType.KING -> {
                    mgVal += kingMidPst[pstIdx]
                    egVal += kingEndPst[pstIdx]
                    if (pos.variant == ChessVariant.KING_OF_THE_HILL) {
                        val distCenter = abs(sq.file - 3.5) + abs(sq.rank - 3.5)
                        val koth = ((6.0 - distCenter) * 35).toInt()
                        mgVal += koth; egVal += koth
                    }
                    if (pos.variant == ChessVariant.RACING_KINGS) {
                        mgVal += sq.rank * 120; egVal += sq.rank * 120
                    }
                }
            }

            if (p.color == PieceColor.WHITE) {
                mgWhite += mgVal; egWhite += egVal
            } else {
                mgWhite -= mgVal; egWhite -= egVal
            }
        }

        // Middlegame King Pawn Shield evaluation
        if (pos.variant == ChessVariant.STANDARD && clampedPhase >= 8) {
            whiteKingSq?.let { wk ->
                if (wk.rank == 0 && (wk.file <= 2 || wk.file >= 5)) {
                    for (f in (wk.file - 1).coerceAtLeast(0)..(wk.file + 1).coerceAtMost(7)) {
                        if (pos.board[8 + f]?.let { it.color == PieceColor.WHITE && it.type == PieceType.PAWN } == true) {
                            mgWhite += 14
                        } else if (whitePawnFiles[f] == 0) {
                            mgWhite -= 16
                        }
                    }
                }
            }
            blackKingSq?.let { bk ->
                if (bk.rank == 7 && (bk.file <= 2 || bk.file >= 5)) {
                    for (f in (bk.file - 1).coerceAtLeast(0)..(bk.file + 1).coerceAtMost(7)) {
                        if (pos.board[48 + f]?.let { it.color == PieceColor.BLACK && it.type == PieceType.PAWN } == true) {
                            mgWhite -= 14
                        } else if (blackPawnFiles[f] == 0) {
                            mgWhite += 16
                        }
                    }
                }
            }
        }

        if (pos.variant == ChessVariant.HORDE && whiteHordePieces == 0) {
            return if (pos.sideToMove == PieceColor.WHITE) -29000 else 29000
        }

        if (whiteBishops >= 2) { mgWhite += 36; egWhite += 48 }
        if (blackBishops >= 2) { mgWhite -= 36; egWhite -= 48 }

        var whiteScore = (mgWhite * clampedPhase + egWhite * (24 - clampedPhase)) / 24

        if (pos.variant == ChessVariant.CRAZYHOUSE) {
            whiteScore += pos.whitePocket.sumOf { (it.valueCp * 0.8).toInt() }
            whiteScore -= pos.blackPocket.sumOf { (it.valueCp * 0.8).toInt() }
        }
        if (pos.variant == ChessVariant.THREE_CHECK) {
            whiteScore += (pos.whiteChecksGiven - pos.blackChecksGiven) * 180
        }
        if (pos.variant == ChessVariant.ANTICHESS) {
            whiteScore = -whiteScore
        }
        val sideScore = if (pos.sideToMove == PieceColor.WHITE) whiteScore else -whiteScore
        // Side-to-move tempo bonus (+12cp) + contempt
        return sideScore + 12 + (contemptCp / 4)
    }

    private suspend fun queryExternalWebSocketUci(
        pos: ChessPosition,
        profile: EngineProfile
    ): List<PvLine> {
        val resultDeferred = CompletableDeferred<List<PvLine>>()
        val parsed = LinkedHashMap<Int, PvLine>()
        val request = try {
            Request.Builder().url(profile.wsUrl).build()
        } catch (_: Exception) {
            return emptyList()
        }
        val socket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("uci")
                webSocket.send("setoption name MultiPV value ${profile.multiPv}")
                webSocket.send("setoption name Threads value ${profile.threads}")
                webSocket.send("setoption name Hash value ${profile.hashMb}")
                webSocket.send("setoption name Skill Level value ${profile.skillLevel}")
                if (profile.limitStrength) {
                    webSocket.send("setoption name UCI_LimitStrength value true")
                    webSocket.send("setoption name UCI_Elo value ${profile.uciElo}")
                }
                profile.customUciOptions.forEach { (k, v) ->
                    webSocket.send("setoption name $k value $v")
                }
                webSocket.send("position fen ${pos.toFen()}")
                webSocket.send("go movetime ${profile.moveTimeMs.coerceIn(150, 1500)}")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                for (line in text.lines()) {
                    if (line.startsWith("info ") && line.contains(" pv ")) {
                        val pvIdx = Regex("multipv (\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: 1
                        val cp = Regex("score cp (-?\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull()
                        val mate = Regex("score mate (-?\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull()
                        val movesUci = line.substringAfter(" pv ").trim().split(" ").take(4)
                        val firstMove = movesUci.firstOrNull()?.let { ChessMove.fromUci(it) }
                        val firstSan = firstMove?.let { ChessBoardEngine.moveToSan(pos, it) } ?: movesUci.firstOrNull().orEmpty()
                        val scoreWhite = if (pos.sideToMove == PieceColor.WHITE) (cp ?: 0) else -(cp ?: 0)
                        parsed[pvIdx] = PvLine(
                            rank = pvIdx,
                            scoreCp = scoreWhite,
                            mateIn = mate,
                            movesUci = movesUci,
                            movesSan = listOf(firstSan),
                            bestMoveSpoken = ChessBoardEngine.sanToSpoken(firstSan),
                            pvSpoken = listOf(ChessBoardEngine.sanToSpoken(firstSan)),
                            sourceEngine = "${profile.name} (WS)"
                        )
                    } else if (line.startsWith("bestmove")) {
                        if (!resultDeferred.isCompleted) {
                            resultDeferred.complete(parsed.values.sortedBy { it.rank })
                        }
                        webSocket.close(1000, "done")
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!resultDeferred.isCompleted) resultDeferred.complete(emptyList())
            }
        })

        val res = withTimeoutOrNull(profile.moveTimeMs.toLong() + 900L) {
            resultDeferred.await()
        } ?: emptyList()
        socket.cancel()
        return res
    }
}
