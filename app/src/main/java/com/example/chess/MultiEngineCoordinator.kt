package com.example.chess

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.lastOrNull
import com.example.net.SharedHttpClients
import okhttp3.OkHttpClient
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

data class StreamingEvalUpdate(
    val evaluation: EngineEvaluation,
    val isFinal: Boolean,
    /** Non-null when a restricted search ended without an exact final result. */
    val failureReason: String? = null
)

internal fun incompleteRestrictedSearch(pos: ChessPosition, source: String): StreamingEvalUpdate =
    StreamingEvalUpdate(
        EngineEvaluation(fen = pos.toFen(), variant = pos.variant, depth = 0,
            nodesEvaluated = 0, scoreCpWhite = 0, activeEngineNames = listOf(source)),
        isFinal = false,
        failureReason = "Restricted analysis did not complete. Please retry."
    )

class MultiEngineCoordinator(
    private val context: android.content.Context? = null,
    okHttpClient: OkHttpClient = SharedHttpClients.base.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()
) {
    private val uciWsClient = PersistentUciWsClient(okHttpClient)
    private val lichessCloudClient = LichessCloudEvalClient()
    private val nativeStockfishClient = NativeStockfishClient(context)
    // JVM rules/search callers have no Android context or Looper.
    private val fusionStockfishClient = context?.let { FusionStockfishClient(it) }

    fun close() {
        uciWsClient.close()
        nativeStockfishClient.close()
        fusionStockfishClient?.close()
    }

    /** Recreating the isolated Fusion engine clears its transposition hash. */
    fun clearFusionHash() { fusionStockfishClient?.close() }

    /** Releases the in-process native Stockfish session under system memory pressure; lazily restarts on next search. */
    fun releaseNativeEngine() {
        nativeStockfishClient.close()
    }

    val wsConnectionState: UciWsConnectionState
        get() = uciWsClient.connectionState

    companion object {
        private const val TT_SIZE = 1 shl 16 // 65,536 entries
        private const val TT_MASK = TT_SIZE - 1
        private const val TT_EXACT: Byte = 1
        private const val TT_LOWER: Byte = 2
        private const val TT_UPPER: Byte = 3
        internal const val MATE_SCORE = 29_000
        internal const val MATE_THRESHOLD = 25_000

        private val zobristPieces = LongArray(64 * 12).also { arr ->
            val rng = Random(0x5F19C4E55A1B2C3DL)
            for (i in arr.indices) arr[i] = rng.nextLong()
        }
        private val zobristPromoted = LongArray(64).also { arr ->
            val rng = Random(0x3546387290L)
            for (i in arr.indices) arr[i] = rng.nextLong()
        }
        private val zobrist960Rights = LongArray(16).also { arr ->
            val rng = Random(0x486915872L)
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
        private val zobristVariant = LongArray(ChessVariant.entries.size).also { arr ->
            val rng = Random(0x7A2B91C3405E1122L)
            for (i in arr.indices) arr[i] = rng.nextLong()
        }
        private val zobristWhiteChecks = LongArray(4).also { arr ->
            val rng = Random(0x3141592653589793L)
            for (i in arr.indices) arr[i] = rng.nextLong()
        }
        private val zobristBlackChecks = LongArray(4).also { arr ->
            val rng = Random(0x2718281828459045L)
            for (i in arr.indices) arr[i] = rng.nextLong()
        }
        // [color (0..1) * 6 * 9 + pieceType (0..5) * 9 + count (0..8)]
        private val zobristPocket = LongArray(2 * 6 * 33).also { arr ->
            val rng = Random(0x5C0FFEE123456789L)
            for (i in arr.indices) arr[i] = rng.nextLong()
        }

        internal fun toTtScore(score: Int, ply: Int): Int = when {
            score > MATE_THRESHOLD -> score + ply
            score < -MATE_THRESHOLD -> score - ply
            else -> score
        }

        internal fun fromTtScore(ttScore: Int, ply: Int): Int = when {
            ttScore > MATE_THRESHOLD -> ttScore - ply
            ttScore < -MATE_THRESHOLD -> ttScore + ply
            else -> ttScore
        }
    }

    /**
     * Per-evaluation isolated search context with Zobrist Transposition Table,
     * 2-slot Killer Move table, 64x64 History Heuristic table, and repetition tracking.
     */
    private class SearchContext(
        var nodes: Long = 0L,
        var deadlineMs: Long = Long.MAX_VALUE,
        var searchAborted: Boolean = false,
        val contemptCp: Int = 0,
        val gameHistoryHashes: Map<Long, Int> = emptyMap(),
        val searchPathHashes: MutableMap<Long, Int> = HashMap()
        // The transposition/killer/history tables below are only meaningful for a
        // local search. Every other snapshot (cloud cache, external UCI, bar display)
        // used to allocate ~1.1 MB of them just to read a few eval numbers, which was
        // the single biggest allocation on the live board. They are created on first
        // use, so only the code paths that actually search ever pay for them.
    ) {
        val ttKeys: LongArray by lazy(NONE) { LongArray(TT_SIZE) }
        val ttScores: IntArray by lazy(NONE) { IntArray(TT_SIZE) }
        val ttDepths: ByteArray by lazy(NONE) { ByteArray(TT_SIZE) }
        val ttFlags: ByteArray by lazy(NONE) { ByteArray(TT_SIZE) }
        val ttBestMoves: IntArray by lazy(NONE) { IntArray(TT_SIZE) }
        val killer1: IntArray by lazy(NONE) { IntArray(40) }
        val killer2: IntArray by lazy(NONE) { IntArray(40) }
        val history: IntArray by lazy(NONE) { IntArray(64 * 64) }

        private companion object {
            val NONE = kotlin.LazyThreadSafetyMode.NONE
        }
    }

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

    internal fun computeZobristHash(pos: ChessPosition): Long {
        var h = zobristVariant[pos.variant.ordinal]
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
            if (pos.variant == ChessVariant.CRAZYHOUSE && p.promoted) h = h xor zobristPromoted[sq]
        }
        if (pos.sideToMove == PieceColor.BLACK) h = h xor zobristSideBlack
        val castleIdx = (if ('K' in pos.castlingRights) 1 else 0) or
            (if ('Q' in pos.castlingRights) 2 else 0) or
            (if ('k' in pos.castlingRights) 4 else 0) or
            (if ('q' in pos.castlingRights) 8 else 0)
        h = h xor zobristCastle[castleIdx]
        if (pos.variant == ChessVariant.CHESS960) {
            for (right in pos.castlingRights) {
                val idx = when (right) { in 'A'..'H' -> right - 'A'; in 'a'..'h' -> 8 + (right - 'a'); else -> -1 }
                if (idx in 0..15) h = h xor zobrist960Rights[idx]
            }
        }
        val epIdx = pos.enPassantSquare?.file?.let { it + 1 } ?: 0
        h = h xor zobristEpFile[epIdx]

        if (pos.variant == ChessVariant.THREE_CHECK) {
            h = h xor zobristWhiteChecks[pos.whiteChecksGiven.coerceIn(0, 3)]
            h = h xor zobristBlackChecks[pos.blackChecksGiven.coerceIn(0, 3)]
        }
        if (pos.variant == ChessVariant.CRAZYHOUSE) {
            if (pos.whitePocket.isNotEmpty()) {
                val counts = IntArray(6)
                for (pt in pos.whitePocket) counts[pieceTypeIndex(pt)]++
                for (t in 0 until 6) {
                    val c = counts[t].coerceIn(0, 32)
                    if (c > 0) h = h xor zobristPocket[t * 33 + c]
                }
            }
            if (pos.blackPocket.isNotEmpty()) {
                val counts = IntArray(6)
                for (pt in pos.blackPocket) counts[pieceTypeIndex(pt)]++
                for (t in 0 until 6) {
                    val c = counts[t].coerceIn(0, 32)
                    if (c > 0) h = h xor zobristPocket[(6 + t) * 33 + c]
                }
            }
        }
        return h
    }

    internal fun repetitionHash(pos: ChessPosition): Long {
        val ep = pos.enPassantSquare
        val normalized = if (ep != null && ChessBoardEngine.generateLegalMoves(pos).none { it.isEnPassant }) {
            pos.copy(enPassantSquare = null)
        } else pos
        return computeZobristHash(normalized)
    }

    private fun searchHash(pos: ChessPosition): Long =
        computeZobristHash(pos) xor (pos.halfMoveClock.coerceIn(0, 100).toLong() * -7046029254386353131L)

    private fun pieceTypeIndex(pt: PieceType): Int = when (pt) {
        PieceType.PAWN -> 0
        PieceType.KNIGHT -> 1
        PieceType.BISHOP -> 2
        PieceType.ROOK -> 3
        PieceType.QUEEN -> 4
        PieceType.KING -> 5
    }

    private fun storeTt(
        ctx: SearchContext,
        key: Long,
        depth: Int,
        flag: Byte,
        score: Int,
        ply: Int,
        bestMoveCode: Int
    ) {
        val idx = (key.toInt() and TT_MASK)
        if (ctx.ttFlags[idx].toInt() == 0 || depth >= ctx.ttDepths[idx].toInt() || ctx.ttKeys[idx] != key) {
            ctx.ttKeys[idx] = key
            ctx.ttDepths[idx] = depth.coerceIn(0, 127).toByte()
            ctx.ttFlags[idx] = flag
            ctx.ttScores[idx] = toTtScore(score, ply)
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

    /**
     * Progressive streaming evaluation API modeled after A.C.A.S's live UCI pipeline.
     *
     * If an External WebSocket UCI profile is enabled and reachable, streams progressive
     * depth/MultiPV snapshots directly from the persistent WebSocket session and skips
     * redundant local search. Otherwise, runs local iterative deepening and emits an
     * update after every completed depth until the final depth or time budget completes.
     */
    fun evaluatePositionStream(
        pos: ChessPosition,
        profiles: List<EngineProfile>,
        maiaConfig: MaiaPersonalityConfig = MaiaPersonalityConfig(),
        bookHitUci: String? = null,
        perspective: PieceColor = pos.sideToMove,
        globalContemptCp: Int = 0,
        moveOverheadMs: Int = 40,
        premoveSafetyThresholdCp: Int = 80,
        positionHistory: List<ChessPosition> = emptyList(),
        fusionStockfish: FusionAlphaOptions? = null,
        restrictedMoves: List<String> = emptyList()
    ): Flow<StreamingEvalUpdate> = flow {
        // A disabled Stockfish profile must not silently become enabled again.
        // The Kotlin rules/search fallback remains available even with all profiles off.
        val enabled = profiles.filter { it.enabled }
        val primaryProfile = enabled.firstOrNull {
            it.kind == EngineKind.NATIVE_STOCKFISH_UCI ||
                it.kind == EngineKind.FAIRY_VARIANT ||
                it.kind == EngineKind.WASM_FALLBACK
        } ?: EngineProfile(
            id = "local_fallback", name = "Local Kotlin search",
            kind = EngineKind.NATIVE_STOCKFISH_UCI
        )

        val wsProfile = enabled.firstOrNull { it.kind == EngineKind.EXTERNAL_WS }
        val cloudProfile = enabled.firstOrNull { it.kind == EngineKind.LICHESS_CLOUD }
        val maiaProfile = enabled.firstOrNull { it.kind == EngineKind.MAIA_HUMAN }
        val stockfishProfile = enabled.firstOrNull { it.kind == EngineKind.NATIVE_STOCKFISH_UCI }
        val localNames = listOf("Local Kotlin search")
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        val heatmap = ChessBoardEngine.computeSquareControlHeatmap(pos, perspective)

        if (legal.isEmpty()) {
            val whiteScore = when (pos.variant) {
                ChessVariant.ANTICHESS -> if (pos.sideToMove == PieceColor.WHITE) MATE_SCORE else -MATE_SCORE
                ChessVariant.HORDE -> {
                    val whitePieces = pos.board.count { it?.color == PieceColor.WHITE }
                    if (whitePieces == 0) -MATE_SCORE
                    else if (ChessBoardEngine.isKingInCheck(pos, PieceColor.BLACK)) MATE_SCORE
                    else 0
                }
                else -> {
                    val inCheck = ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)
                    if (inCheck) {
                        if (pos.sideToMove == PieceColor.WHITE) -MATE_SCORE else MATE_SCORE
                    } else 0
                }
            }
            val inCheck = pos.variant != ChessVariant.ANTICHESS && ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)
            emit(
                StreamingEvalUpdate(
                    evaluation = EngineEvaluation(
                        fen = pos.toFen(),
                        variant = pos.variant,
                        depth = 1,
                        nodesEvaluated = 1,
                        scoreCpWhite = whiteScore,
                        mateIn = if (inCheck) 0 else null,
                        squareControl = heatmap,
                        activeEngineNames = listOf("Local rules")
                    ),
                    isFinal = true
                )
            )
            return@flow
        }

        val bookMove = bookHitUci?.let { uci -> legal.firstOrNull { it.uci == uci } }
        val clampedContempt = globalContemptCp.coerceIn(-100, 100)
        val clampedPremoveThreshold = premoveSafetyThresholdCp.coerceIn(10, 300)

        // Fusion is a distinct engine: it must use upstream Stockfish 18 Lite WASM,
        // never silently substitute native Stockfish or cloud/heuristic search.
        if (fusionStockfish != null && pos.variant == ChessVariant.STANDARD) {
            var completed = false
            try {
                val searchProfile = FusionBlender.fusionSearchProfile(
                    FusionBlender.fusionBaseProfile(profiles),
                    fusionStockfish, if (restrictedMoves.isEmpty()) legal.size else restrictedMoves.size
                ).copy(searchMoves = restrictedMoves)
                val client = fusionStockfishClient ?: error("Fusion Stockfish requires an Android context.")
                client.searchStream(pos, searchProfile, fusionStockfish).collect { snap ->
                        val evaluation = buildEvaluationSnapshot(
                            ctx = SearchContext(contemptCp = clampedContempt), pos = pos, legal = legal,
                            pvLines = snap.pvLines, depth = snap.depth, nodes = snap.nodes,
                            bookMove = bookMove, maiaProfile = null, maiaConfig = maiaConfig,
                            perspective = perspective, clampedPremoveThreshold = clampedPremoveThreshold,
                            heatmap = heatmap, activeNames = listOf(FusionStockfishClient.ENGINE_NAME),
                            // Raw-objective premoves/motifs are not Fusion suggestions and
                            // would waste a synchronous heuristic search before being hidden.
                            includeFullIntelligence = false
                        )
                        emit(StreamingEvalUpdate(FusionBlender.holdFusionObjective(evaluation), snap.isFinal))
                        if (snap.isFinal) completed = true
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // No raw Stockfish substitution: report an unavailable Fusion search below.
            }
            if (!completed) emit(StreamingEvalUpdate(EngineEvaluation(
                fen = pos.toFen(), variant = pos.variant, depth = 0, nodesEvaluated = 0,
                scoreCpWhite = 0, activeEngineNames = listOf("Fusion α unavailable")
            ), isFinal = true))
            return@flow
        }

        // 1. Prefer Persistent Streaming External UCI WebSocket when enabled & reachable
        if (wsProfile != null && (wsProfile.wsUrl.startsWith("ws://") || wsProfile.wsUrl.startsWith("wss://"))) {
            // Analysis movetime is a cap, not a clock allocation; zero means no cap.
            val wsBudget = wsProfile.moveTimeMs.coerceIn(0, 15_000)
            var emittedFinalFromWs = false
            val lightCtx = SearchContext(contemptCp = clampedContempt)

            uciWsClient.streamSearch(
                pos = pos,
                profile = wsProfile,
                moveBudgetMs = wsBudget,
                contemptCp = clampedContempt,
                positionHistory = positionHistory
            ).collect { snap ->
                currentCoroutineContext().ensureActive()
                if (snap.pvLines.isNotEmpty()) {
                    val eval = buildEvaluationSnapshot(
                        ctx = lightCtx,
                        pos = pos,
                        legal = legal,
                        pvLines = snap.pvLines.take(wsProfile.multiPv.coerceIn(1, 5)),
                        depth = snap.depth,
                        nodes = snap.nodes,
                        bookMove = bookMove,
                        maiaProfile = maiaProfile,
                        maiaConfig = maiaConfig,
                        perspective = perspective,
                        clampedPremoveThreshold = clampedPremoveThreshold,
                        heatmap = heatmap,
                        activeNames = listOf("${wsProfile.name} (WS)"),
                        includeFullIntelligence = snap.isFinal
                    )
                    emit(StreamingEvalUpdate(evaluation = eval, isFinal = snap.isFinal))
                    if (snap.isFinal) emittedFinalFromWs = true
                }
            }

            if (emittedFinalFromWs) return@flow
            if (wsProfile.searchMoves.isNotEmpty()) {
                emit(incompleteRestrictedSearch(pos, wsProfile.name))
                return@flow
            }
            // Unconfirmed / timed-out WS output cannot be treated as a completed search.
            // External WS was unreachable or returned nothing -> fall through cleanly to local engine
        }

        // Lichess is an optional public cache, not the upstream A.C.A.S server.
        // A 404, network error, or unsupported variant falls back to local search.
        if (cloudProfile != null) {
            val snap = lichessCloudClient.lookup(pos, cloudProfile.multiPv)
            if (snap != null) {
                val eval = buildEvaluationSnapshot(
                    ctx = SearchContext(contemptCp = clampedContempt),
                    pos = pos, legal = legal, pvLines = snap.pvLines,
                    depth = snap.depth, nodes = snap.nodes, bookMove = bookMove,
                    maiaProfile = maiaProfile, maiaConfig = maiaConfig,
                    perspective = perspective, clampedPremoveThreshold = clampedPremoveThreshold,
                    heatmap = heatmap, activeNames = listOf("Lichess cloud cache"),
                    includeFullIntelligence = true
                )
                emit(StreamingEvalUpdate(evaluation = eval, isFinal = true))
                return@flow
            }
        }

        // Native Stockfish supports standard chess and Chess960 only.
        if (stockfishProfile != null && pos.variant in setOf(ChessVariant.STANDARD, ChessVariant.CHESS960)) {
            var nativeFinal = false
            nativeStockfishClient.searchStream(pos, stockfishProfile, positionHistory).collect { snap ->
                val eval = buildEvaluationSnapshot(
                    ctx = SearchContext(contemptCp = clampedContempt), pos = pos, legal = legal,
                    pvLines = snap.pvLines, depth = snap.depth, nodes = snap.nodes,
                    bookMove = bookMove, maiaProfile = maiaProfile, maiaConfig = maiaConfig,
                    perspective = perspective, clampedPremoveThreshold = clampedPremoveThreshold,
                    heatmap = heatmap, activeNames = listOf(StockfishProfiles.name(stockfishProfile)),
                    includeFullIntelligence = snap.isFinal
                )
                emit(StreamingEvalUpdate(evaluation = eval, isFinal = snap.isFinal))
                if (snap.isFinal) nativeFinal = true
            }
            if (nativeFinal) return@flow
            if (stockfishProfile.searchMoves.isNotEmpty()) {
                emit(incompleteRestrictedSearch(pos, StockfishProfiles.name(stockfishProfile)))
                return@flow
            }
        }

        // 2. Local Progressive Iterative Deepening Search
        val requestedDepth = if (primaryProfile.depth <= 0) 16 else primaryProfile.depth.coerceIn(1, 16)
        val multiPv = primaryProfile.multiPv.coerceIn(1, 5)
        val rawBudget = primaryProfile.moveTimeMs.coerceIn(150, 6000)
        val effectiveBudget = (rawBudget - moveOverheadMs.coerceIn(0, 300)).coerceAtLeast(120)

        val rootHash = searchHash(pos)
        val historyHashes = positionHistory.groupingBy { repetitionHash(it) }.eachCount()

        val ctx = SearchContext(
            nodes = 0L,
            deadlineMs = System.currentTimeMillis() + effectiveBudget,
            searchAborted = false,
            contemptCp = clampedContempt,
            gameHistoryHashes = historyHashes
        )

        val maxDepth = resolveMaxDepth(primaryProfile, requestedDepth)
        val noiseAmp = resolveNoiseAmp(primaryProfile)

        // Depth 1 baseline (fast quiescence root pass)
        val ordered = orderMoves(ctx, pos, legal, 0, 0)
        var bestCompleted = ArrayList<Pair<ChessMove, Int>>(ordered.size)
        for (move in ordered) {
            currentCoroutineContext().ensureActive()
            val next = ChessBoardEngine.applyMoveUnchecked(pos, move)
            val priorCount = (historyHashes[repetitionHash(next)] ?: 0) +
                if (repetitionHash(next) == repetitionHash(pos)) 1 else 0
            val nextLegal = ChessBoardEngine.generateLegalMoves(next)
            val mated = nextLegal.isEmpty() && ChessBoardEngine.isKingInCheck(next, next.sideToMove)
            val draw = !mated && (next.halfMoveClock >= 100 || priorCount >= 2)
            val score = if (draw) ctx.contemptCp else -quiescenceNoAbort(ctx, next, -30000, 30000, 6)
            bestCompleted.add(move to score)
        }
        bestCompleted.sortByDescending { it.second }
        var completedDepth = 1

        // Emit depth-1 progressive update if we're going deeper
        if (maxDepth > 1 && System.currentTimeMillis() < ctx.deadlineMs) {
            val d1Pvs = buildLocalPvLines(ctx, pos, bestCompleted, multiPv, "Local Kotlin search", bookMove, pvLength = 4)
            val d1Eval = buildEvaluationSnapshot(
                ctx = ctx,
                pos = pos,
                legal = legal,
                pvLines = d1Pvs,
                depth = 1,
                nodes = ctx.nodes,
                bookMove = bookMove,
                maiaProfile = maiaProfile,
                maiaConfig = maiaConfig,
                perspective = perspective,
                clampedPremoveThreshold = clampedPremoveThreshold,
                heatmap = heatmap,
                activeNames = localNames,
                includeFullIntelligence = false
            )
            emit(StreamingEvalUpdate(evaluation = d1Eval, isFinal = false))
        }

        for (d in 2..maxDepth) {
            currentCoroutineContext().ensureActive()
            if (System.currentTimeMillis() >= ctx.deadlineMs) break
            ctx.searchAborted = false
            ctx.searchPathHashes.clear()
            ctx.searchPathHashes[repetitionHash(pos)] = 1

            val candidateMoves = bestCompleted.map { it.first }
            val currentIter = ArrayList<Pair<ChessMove, Int>>(candidateMoves.size)
            var alpha = -30000
            val beta = 30000

            for (idx in candidateMoves.indices) {
                val move = candidateMoves[idx]
                val next = ChessBoardEngine.applyMoveUnchecked(pos, move)
                val score = if (idx < multiPv || alpha <= -29500) {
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
                if (currentIter.size >= multiPv) {
                    val nthBest = currentIter.map { it.second }.sortedDescending()[multiPv - 1]
                    if (nthBest > alpha) alpha = nthBest
                }
            }

            if (!ctx.searchAborted && currentIter.size == candidateMoves.size) {
                currentIter.sortByDescending { it.second }
                bestCompleted = currentIter
                completedDepth = d
                storeTt(ctx, rootHash, d, TT_EXACT, bestCompleted.first().second, ply = 0, bestMoveCode = packMove(bestCompleted.first().first))

                val foundForcedMate = abs(bestCompleted.first().second) > MATE_THRESHOLD
                val isLastDepth = (d == maxDepth) || foundForcedMate || (System.currentTimeMillis() >= ctx.deadlineMs)
                if (!isLastDepth) {
                    val progPvs = buildLocalPvLines(ctx, pos, bestCompleted, multiPv, "Local Kotlin search", bookMove, pvLength = 6)
                    val progEval = buildEvaluationSnapshot(
                        ctx = ctx,
                        pos = pos,
                        legal = legal,
                        pvLines = progPvs,
                        depth = completedDepth,
                        nodes = ctx.nodes,
                        bookMove = bookMove,
                        maiaProfile = maiaProfile,
                        maiaConfig = maiaConfig,
                        perspective = perspective,
                        clampedPremoveThreshold = clampedPremoveThreshold,
                        heatmap = heatmap,
                        activeNames = localNames,
                        includeFullIntelligence = false
                    )
                    emit(StreamingEvalUpdate(evaluation = progEval, isFinal = false))
                }
                if (foundForcedMate) break
            } else {
                // Never merge depth d and depth d-1 scores (prevents MultiPV ranking corruption).
                // Only adopt currentIter if all MultiPV slots completed at depth d and found a forced mate.
                if (currentIter.size >= multiPv) {
                    val sortedPartial = currentIter.sortedByDescending { it.second }
                    if (abs(sortedPartial.first().second) > MATE_THRESHOLD) {
                        bestCompleted = ArrayList(sortedPartial)
                        completedDepth = d
                    }
                }
                break
            }
        }

        val finalScored = if (noiseAmp > 0) {
            bestCompleted.map { (m, s) -> m to (s + Random.nextInt(-noiseAmp, noiseAmp + 1)) }
                .sortedByDescending { it.second }
        } else {
            bestCompleted
        }

        val finalPvs = buildLocalPvLines(ctx, pos, finalScored, multiPv, "Local Kotlin search", bookMove, pvLength = 6)
        val finalEval = buildEvaluationSnapshot(
            ctx = ctx,
            pos = pos,
            legal = legal,
            pvLines = finalPvs,
            depth = completedDepth,
            nodes = ctx.nodes,
            bookMove = bookMove,
            maiaProfile = maiaProfile,
            maiaConfig = maiaConfig,
            perspective = perspective,
            clampedPremoveThreshold = clampedPremoveThreshold,
            heatmap = heatmap,
            activeNames = localNames,
            includeFullIntelligence = true
        )
        // Always emit the terminal snapshot, but report depth 0 when no legal line was
        // completed, so "no search happened" stays distinguishable from a real
        // evaluation instead of looking like a finished depth-1 result.
        val finalUpdate = if (finalPvs.isNotEmpty()) finalEval else finalEval.copy(depth = 0)
        emit(StreamingEvalUpdate(evaluation = finalUpdate, isFinal = true))
    }.flowOn(Dispatchers.Default)

    suspend fun evaluatePosition(
        pos: ChessPosition,
        profiles: List<EngineProfile>,
        maiaConfig: MaiaPersonalityConfig = MaiaPersonalityConfig(),
        bookHitUci: String? = null,
        perspective: PieceColor = pos.sideToMove,
        globalContemptCp: Int = 0,
        moveOverheadMs: Int = 40,
        premoveSafetyThresholdCp: Int = 80,
        positionHistory: List<ChessPosition> = emptyList()
    ): EngineEvaluation {
        val last = evaluatePositionStream(
            pos = pos,
            profiles = profiles,
            maiaConfig = maiaConfig,
            bookHitUci = bookHitUci,
            perspective = perspective,
            globalContemptCp = globalContemptCp,
            moveOverheadMs = moveOverheadMs,
            premoveSafetyThresholdCp = premoveSafetyThresholdCp,
            positionHistory = positionHistory
        ).lastOrNull()
        last?.failureReason?.let { error(it) }
        return last?.evaluation ?: EngineEvaluation(
            fen = pos.toFen(),
            variant = pos.variant,
            depth = 1,
            nodesEvaluated = 0,
            scoreCpWhite = 0,
            activeEngineNames = profiles.filter { it.enabled }.map { it.name }
        )
    }

    /** Review needs final Stockfish scores and PVs, not live heatmaps or premove searches.
     * Avoid the UI intelligence pipeline and fail promptly instead of running a fallback
     * search whose scores cannot be compared with the rest of the review. */
    internal suspend fun evaluateForGameReview(
        pos: ChessPosition,
        profile: EngineProfile,
        history: List<ChessPosition>
    ): EngineEvaluation {
        require(pos.variant == ChessVariant.STANDARD || pos.variant == ChessVariant.CHESS960)
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        if (legal.isEmpty()) {
            val checkmate = ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)
            val score = if (!checkmate) 0 else if (pos.sideToMove == PieceColor.WHITE) -MATE_SCORE else MATE_SCORE
            return EngineEvaluation(
                fen = pos.toFen(), variant = pos.variant, depth = 1, nodesEvaluated = 1,
                scoreCpWhite = score, mateIn = if (checkmate) 0 else null,
                activeEngineNames = listOf("Local rules")
            )
        }
        var snapshot = nativeStockfishClient.searchStream(pos, profile, history)
            .filter { it.isFinal }
            .lastOrNull()
        if (snapshot == null) {
            currentCoroutineContext().ensureActive()
            val firstError = NativeStockfishClient.lastErrorDetail
            val wedged = firstError?.contains("restart the app", ignoreCase = true) == true
            val rejected = firstError?.startsWith("Position rejected:", ignoreCase = true) == true
            val missingLib = firstError?.contains("not available on this device", ignoreCase = true) == true
            if (!wedged && !rejected && !missingLib) {
                // Retry once to recover from transient mid-cutoff empty PVs, session restart,
                // or a rejected history replay (e.g., variant castling notation).
                yield()
                val retryProfile = profile.copy(moveTimeMs = maxOf(profile.moveTimeMs, 400))
                val retryHistory = if (history.isNotEmpty()) emptyList() else history
                snapshot = nativeStockfishClient.searchStream(pos, retryProfile, retryHistory)
                    .filter { it.isFinal }
                    .lastOrNull()
            }
        }
        val finalSnapshot = snapshot ?: run {
            val detail = NativeStockfishClient.lastErrorDetail
            if (detail.isNullOrBlank()) {
                error("Stockfish 19 Full is unavailable; review was stopped.")
            } else {
                error("Stockfish 19 Full is unavailable ($detail); review was stopped.")
            }
        }
        val top = finalSnapshot.pvLines.firstOrNull()
            ?: error("Stockfish did not return a review line.")
        return EngineEvaluation(
            fen = pos.toFen(), variant = pos.variant, depth = finalSnapshot.depth,
            nodesEvaluated = finalSnapshot.nodes, scoreCpWhite = top.scoreCp,
            mateIn = top.mateIn, pvLines = finalSnapshot.pvLines,
            activeEngineNames = listOf(StockfishProfiles.name(profile))
        )
    }

    private fun resolveMaxDepth(profile: EngineProfile, requestedDepth: Int): Int = when {
        profile.limitStrength && profile.uciElo < 1300 -> 1
        profile.limitStrength && profile.uciElo < 1700 -> requestedDepth.coerceAtMost(2)
        profile.limitStrength && profile.uciElo < 2100 -> requestedDepth.coerceAtMost(4)
        profile.skillLevel < 6 -> 1
        profile.skillLevel < 12 -> requestedDepth.coerceAtMost(3)
        else -> requestedDepth.coerceIn(1, 16)
    }

    private fun resolveNoiseAmp(profile: EngineProfile): Int = when {
        profile.limitStrength -> ((2500 - profile.uciElo).coerceAtLeast(0) / 18)
        profile.skillLevel < 20 -> (20 - profile.skillLevel) * 10
        else -> 0
    }

    private fun buildLocalPvLines(
        ctx: SearchContext,
        pos: ChessPosition,
        sortedMoves: List<Pair<ChessMove, Int>>,
        multiPv: Int,
        sourceName: String,
        bookMove: ChessMove?,
        pvLength: Int
    ): List<PvLine> {
        val localPvLines = sortedMoves.take(multiPv).mapIndexed { idx, (move, moverScoreCp) ->
            val whiteCp = if (pos.sideToMove == PieceColor.WHITE) moverScoreCp else -moverScoreCp
            val pvMoves = extractTacticalPvLine(ctx, pos, move, pvLength)
            val pvSans = mutableListOf<String>()
            val pvSpoken = mutableListOf<String>()
            var cur = pos
            for (pm in pvMoves) {
                val san = ChessBoardEngine.moveToSan(cur, pm)
                pvSans.add(san)
                pvSpoken.add(ChessBoardEngine.sanToSpoken(san))
                cur = ChessBoardEngine.applyMoveUnchecked(cur, pm)
            }
            val mateIn = if (abs(moverScoreCp) > MATE_THRESHOLD) {
                val sign = if (whiteCp > 0) 1 else -1
                val pliesToMate = (MATE_SCORE - abs(moverScoreCp)).coerceAtLeast(1)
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
                sourceEngine = sourceName
            )
        }.toMutableList()

        return localPvLines.take(multiPv)
    }

    private fun buildEvaluationSnapshot(
        ctx: SearchContext,
        pos: ChessPosition,
        legal: List<ChessMove>,
        pvLines: List<PvLine>,
        depth: Int,
        nodes: Long,
        bookMove: ChessMove?,
        maiaProfile: EngineProfile?,
        maiaConfig: MaiaPersonalityConfig,
        perspective: PieceColor,
        clampedPremoveThreshold: Int,
        heatmap: Map<Int, SquareControlStatus>,
        activeNames: List<String>,
        includeFullIntelligence: Boolean
    ): EngineEvaluation {
        val topLine = pvLines.firstOrNull()
        val bestMoveObj = topLine?.movesUci?.firstOrNull()?.let { uci -> legal.firstOrNull { it.uci == uci } }

        // The human-style predictor is opt-in. On our turn it predicts the reply
        // after the leading move; on the opponent's turn it predicts their current move.
        val maiaPrediction = if (includeFullIntelligence && maiaProfile != null) {
            val targetPos = if (pos.sideToMove == perspective && bestMoveObj != null)
                ChessBoardEngine.applyMoveUnchecked(pos, bestMoveObj) else pos
            predictMaiaHumanMove(targetPos, maiaConfig)
        } else null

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
            if (includeFullIntelligence && bestMoveObj != null && oppReplyUci != null) {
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
            if (includeFullIntelligence && bestMoveObj != null) {
                val afterOpp = ChessBoardEngine.applyMoveUnchecked(pos, bestMoveObj)
                val pmLegal = ChessBoardEngine.generateLegalMoves(afterOpp)
                val pmMove = topLine?.movesUci?.getOrNull(1)?.let { u -> pmLegal.firstOrNull { it.uci == u } }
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

        val (motifs, threat) = if (includeFullIntelligence) {
            ChessBoardEngine.extractTacticalMotifs(pos, bestMoveObj)
        } else {
            emptyList<String>() to ""
        }

        return EngineEvaluation(
            fen = pos.toFen(),
            variant = pos.variant,
            depth = depth,
            nodesEvaluated = nodes,
            scoreCpWhite = topLine?.scoreCp ?: 0,
            mateIn = topLine?.mateIn,
            pvLines = pvLines,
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
            val roll = Math.floorMod(pos.toFen().hashCode(), 100) / 100f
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

        val hash = searchHash(pos)
        // Repetition & 50-move draw detection (prevents winning sides from blundering into perpetual/threefold draw)
        if (ply > 0) {
            val repetitionKey = repetitionHash(pos)
            if (pos.halfMoveClock >= 100 ||
                (ctx.gameHistoryHashes[repetitionKey] ?: 0) + (ctx.searchPathHashes[repetitionKey] ?: 0) >= 2) {
                val inCheck = pos.variant != ChessVariant.ANTICHESS && ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)
                if (inCheck && ChessBoardEngine.generateLegalMoves(pos).isEmpty()) return -MATE_SCORE + ply
                return -ctx.contemptCp
            }
        }

        val inCheck = pos.variant != ChessVariant.ANTICHESS && ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)
        val depth = if (inCheck && ply < 24) depthInit + 1 else depthInit

        if (depth <= 0) {
            return quiescence(ctx, pos, alphaInit, betaInit, 8)
        }

        var alpha = alphaInit
        var beta = betaInit
        val origAlpha = alpha

        // Transposition Table probe with root-ply mate normalization
        val ttIdx = hash.toInt() and TT_MASK
        var ttBestMoveCode = 0
        if (ctx.ttFlags[ttIdx].toInt() != 0 && ctx.ttKeys[ttIdx] == hash) {
            ttBestMoveCode = ctx.ttBestMoves[ttIdx]
            // TT scores depend on the full repetition history; only use its move for ordering.

        }

        val isPvNode = (beta - alpha) > 1

        // Do not count artificial null moves as positions in the legal game history.
        // Repetition-aware search therefore does not use null-move pruning.

        val moves = ChessBoardEngine.generateLegalMoves(pos)
        if (moves.isEmpty()) {
            if (pos.variant == ChessVariant.ANTICHESS) return 28000 - ply
            if (pos.variant == ChessVariant.HORDE) {
                val whitePieces = pos.board.count { it?.color == PieceColor.WHITE }
                if (whitePieces == 0) return if (pos.sideToMove == PieceColor.WHITE) -MATE_SCORE + ply else MATE_SCORE - ply
            }
            return if (inCheck) -MATE_SCORE + ply else -ctx.contemptCp
        }

        val ordered = orderMoves(ctx, pos, moves, ply, ttBestMoveCode)
        var best = -30000
        var bestMoveCode = 0
        val repetitionKey = repetitionHash(pos)
        ctx.searchPathHashes[repetitionKey] = (ctx.searchPathHashes[repetitionKey] ?: 0) + 1

        try {
            for (moveIdx in ordered.indices) {
                val move = ordered[moveIdx]
                val isCaptureOrPromo = pos.pieceAt(move.to) != null || move.isEnPassant || move.promotion != null
                val next = ChessBoardEngine.applyMoveUnchecked(pos, move)

                val score: Int
                if (moveIdx == 0) {
                    score = -negamax(ctx, next, depth - 1, -beta, -alpha, ply + 1, allowNullMove = true)
                } else {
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
        } finally {
            val count = (ctx.searchPathHashes[repetitionKey] ?: 1) - 1
            if (count == 0) ctx.searchPathHashes.remove(repetitionKey) else ctx.searchPathHashes[repetitionKey] = count
        }

        val flag = when {
            best <= origAlpha -> TT_UPPER
            best >= beta -> TT_LOWER
            else -> TT_EXACT
        }
        storeTt(ctx, hash, depth, flag, best, ply, bestMoveCode)
        return best
    }

    private fun quiescence(ctx: SearchContext, pos: ChessPosition, alphaInit: Int, beta: Int, qDepth: Int): Int =
        quiescenceSearch(ctx, pos, alphaInit, beta, qDepth, enforceDeadline = true)

    private fun quiescenceNoAbort(ctx: SearchContext, pos: ChessPosition, alphaInit: Int, beta: Int, qDepth: Int): Int =
        quiescenceSearch(ctx, pos, alphaInit, beta, qDepth, enforceDeadline = false)

    private fun quiescenceSearch(
        ctx: SearchContext, pos: ChessPosition, alphaInit: Int, beta: Int, qDepth: Int,
        enforceDeadline: Boolean
    ): Int {
        ctx.nodes++
        if (enforceDeadline && (ctx.nodes and 255L) == 0L && System.currentTimeMillis() > ctx.deadlineMs) {
            ctx.searchAborted = true
            return 0
        }
        if (ctx.searchAborted) return 0
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        val inCheck = pos.variant != ChessVariant.ANTICHESS && ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)
        if (legal.isEmpty()) {
            if (pos.variant == ChessVariant.ANTICHESS) return MATE_SCORE
            return if (inCheck) -MATE_SCORE else -ctx.contemptCp
        }
        if (pos.halfMoveClock >= 100) return -ctx.contemptCp
        val standPat = staticEvaluate(pos, ctx.contemptCp)
        // Cap check extensions to avoid unbounded checking sequences.
        if (qDepth <= 0 && !inCheck) return standPat
        if (qDepth <= -4) {
            // Do not turn an unresolved check into a legal stand-pat. Discard the
            // iteration; a bounded emergency fallback uses an explicitly neutral score.
            if (enforceDeadline) ctx.searchAborted = true
            return 0
        }
        var alpha = alphaInit
        if (!inCheck) {
            if (standPat >= beta) return beta
            if (pos.variant == ChessVariant.STANDARD && standPat + 980 < alpha) return alpha
            if (standPat > alpha) alpha = standPat
        }
        val candidates = (if (inCheck) legal else legal.filter {
            pos.pieceAt(it.to) != null || it.isEnPassant || it.promotion != null
        }).sortedByDescending { m ->
            val victimVal = if (m.isEnPassant) PieceType.PAWN.valueCp else (pos.pieceAt(m.to)?.type?.valueCp ?: 0)
            val attackerVal = pos.pieceAt(m.from)?.type?.valueCp ?: 100
            10 * victimVal - attackerVal + (m.promotion?.valueCp ?: 0)
        }
        for (move in if (inCheck) candidates else candidates.take(12)) {
            val next = ChessBoardEngine.applyMoveUnchecked(pos, move)
            val currentKey = repetitionHash(pos)
            ctx.searchPathHashes[currentKey] = (ctx.searchPathHashes[currentKey] ?: 0) + 1
            val nextKey = repetitionHash(next)
            val nextRepeated = (ctx.gameHistoryHashes[nextKey] ?: 0) + (ctx.searchPathHashes[nextKey] ?: 0) >= 2
            val nextMated = nextRepeated && ChessBoardEngine.isKingInCheck(next, next.sideToMove) && ChessBoardEngine.generateLegalMoves(next).isEmpty()
            val score = try {
                if (nextRepeated && !nextMated) ctx.contemptCp
                else -quiescenceSearch(ctx, next, -beta, -alpha, qDepth - 1, enforceDeadline)
            } finally {
                val count = (ctx.searchPathHashes[currentKey] ?: 1) - 1
                if (count == 0) ctx.searchPathHashes.remove(currentKey) else ctx.searchPathHashes[currentKey] = count
            }
            if (ctx.searchAborted) return 0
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
        seenHashes.add(repetitionHash(pos))

        repeat(maxPlies - 1) {
            val repetitionKey = repetitionHash(cur)
            if (!seenHashes.add(repetitionKey)) return line
            val h = searchHash(cur)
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

    internal fun isPassedPawn(
        pos: ChessPosition,
        sq: Square,
        color: PieceColor,
        whitePawnMaskByFile: IntArray,
        blackPawnMaskByFile: IntArray
    ): Boolean {
        if (pos.variant == ChessVariant.HORDE) return false
        val startF = (sq.file - 1).coerceAtLeast(0)
        val endF = (sq.file + 1).coerceAtMost(7)
        return if (color == PieceColor.WHITE) {
            val aheadMask = (0xFF shl (sq.rank + 1)) and 0xFF
            var clear = true
            for (f in startF..endF) {
                if ((blackPawnMaskByFile[f] and aheadMask) != 0) {
                    clear = false
                    break
                }
            }
            clear
        } else {
            val aheadMask = (1 shl sq.rank) - 1
            var clear = true
            for (f in startF..endF) {
                if ((whitePawnMaskByFile[f] and aheadMask) != 0) {
                    clear = false
                    break
                }
            }
            clear
        }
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
        val whitePawnMaskByFile = IntArray(8)
        val blackPawnMaskByFile = IntArray(8)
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
                        whitePawnMaskByFile[file] = whitePawnMaskByFile[file] or (1 shl rank)
                    } else {
                        blackPawnFiles[file]++
                        blackPawnMaskByFile[file] = blackPawnMaskByFile[file] or (1 shl rank)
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
                    if (ownFiles[sq.file] > 1 && pos.variant != ChessVariant.HORDE) {
                        mgVal -= 14; egVal -= 20
                    }
                    val leftAdj = if (sq.file > 0) ownFiles[sq.file - 1] else 0
                    val rightAdj = if (sq.file < 7) ownFiles[sq.file + 1] else 0
                    if (leftAdj == 0 && rightAdj == 0 && pos.variant != ChessVariant.HORDE) {
                        mgVal -= 15; egVal -= 18
                    }
                    if (isPassedPawn(pos, sq, p.color, whitePawnMaskByFile, blackPawnMaskByFile)) {
                        val relRank = if (p.color == PieceColor.WHITE) sq.rank else (7 - sq.rank)
                        mgVal += passedMgBonus[relRank]
                        egVal += passedEgBonus[relRank]
                    }
                    if (pos.variant == ChessVariant.HORDE && p.color == PieceColor.WHITE) {
                        mgVal += sq.rank * 12; egVal += sq.rank * 12
                    }
                }
                PieceType.KNIGHT -> {
                    mgVal += knightPst[pstIdx]
                    egVal += knightPst[pstIdx] - 6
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
                    if (relRank == 6) rBonus += 26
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
            return if (pos.sideToMove == PieceColor.WHITE) -MATE_SCORE else MATE_SCORE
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
        return sideScore + 12 + (contemptCp / 4)
    }
}
