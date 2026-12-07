package com.example.chess

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

enum class UciWsConnectionState {
    DISCONNECTED,
    HANDSHAKING,
    READY,
    SEARCHING
}

data class UciStreamSnapshot(
    val depth: Int,
    val nodes: Long,
    val pvLines: List<PvLine>,
    val isFinal: Boolean
)

data class ParsedUciInfo(
    val rank: Int,
    val depth: Int,
    val nodes: Long,
    val pvLine: PvLine
)

/**
 * Persistent raw-UCI WebSocket client (not the upstream A.C.A.S JSON protocol).
 *
 * Maintains a single live WebSocket session per URL with proper `uci`/`uciok`,
 * diffed `setoption`, `isready`/`readyok` synchronization, `stop` cancellation
 * between positions, progressive MultiPV streaming, full PV SAN conversion, and
 * accurate White-perspective mate & centipawn sign normalization.
 */
class PersistentUciWsClient(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        internal fun variantOptionCommands(variant: ChessVariant, previous: ChessVariant?): List<String> = buildList {
            // Fairy-Stockfish must be switched back to chess when leaving a variant.
            if (variant != ChessVariant.STANDARD && variant != ChessVariant.CHESS960) {
                add("setoption name UCI_Variant value ${variant.uciName}")
            } else if (previous != null && previous != ChessVariant.STANDARD && previous != ChessVariant.CHESS960) {
                add("setoption name UCI_Variant value chess")
            }
            add("setoption name UCI_Chess960 value ${variant == ChessVariant.CHESS960}")
        }

        internal fun contemptOptionCommand(current: Int, previous: Int): String? =
            if (current != 0 || previous != 0) "setoption name Contempt value ${current.coerceIn(-100, 100)}" else null

        internal fun requiresOptionReset(previousKeys: Set<String>, currentKeys: Set<String>): Boolean =
            previousKeys.any { old -> currentKeys.none { it.equals(old, ignoreCase = true) } }

        /**
         * Accepts both raw UCI text lines and upstream A.C.A.S. external-engine JSON envelopes
         * (`{"type":"uci","data":"info ..."}`, `{"uci":"..."}`, `{"line":"..."}`, `{"message":"..."}`).
         */
        internal fun unwrapIncomingUciLines(rawFrame: String): List<String> {
            val trimmed = rawFrame.trim()
            if (trimmed.isEmpty()) return emptyList()
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                val extracted = runCatching {
                    val obj = org.json.JSONObject(trimmed)
                    when {
                        obj.has("data") && obj.opt("data") is String -> obj.optString("data")
                        obj.has("uci") -> obj.optString("uci")
                        obj.has("line") -> obj.optString("line")
                        obj.has("message") -> obj.optString("message")
                        else -> ""
                    }
                }.getOrDefault("")
                if (extracted.isNotBlank()) {
                    return extracted.lines().map { it.trim() }.filter { it.isNotEmpty() }
                }
            }
            return trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        }

        private val DEPTH_REGEX = Regex("\\bdepth\\s+(\\d+)")
        private val NODES_REGEX = Regex("\\bnodes\\s+(\\d+)")
        private val MULTIPV_REGEX = Regex("\\bmultipv\\s+(\\d+)")
        private val SCORE_CP_REGEX = Regex("\\bscore\\s+cp\\s+(-?\\d+)")
        private val SCORE_MATE_REGEX = Regex("\\bscore\\s+mate\\s+(-?\\d+)")

        /**
         * Parses a single UCI `info ... pv ...` line into a validated [ParsedUciInfo].
         * Flips BOTH centipawn and mate scores to White's perspective when Black is to move,
         * and walks the legal move tree to build complete multi-move SAN and spoken PV lines.
         */
        fun parseUciInfoLine(
            line: String,
            pos: ChessPosition,
            sourceEngine: String,
            legalFirstMoves: List<ChessMove>? = null
        ): ParsedUciInfo? {
            if (!line.startsWith("info ") || !line.contains(" pv ")) return null
            val rawMoves = line.substringAfter(" pv ").trim()
                .split(Regex("\\s+"))
                .filter { it.length >= 4 }
                .take(8)
            if (rawMoves.isEmpty()) return null

            val rootLegal = legalFirstMoves ?: ChessBoardEngine.generateLegalMoves(pos)
            val firstLegal = rootLegal.firstOrNull { it.uci.equals(rawMoves[0], ignoreCase = true) }
                ?: return null

            val pvIdx = MULTIPV_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 10) ?: 1
            val depth = DEPTH_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            val nodes = NODES_REGEX.find(line)?.groupValues?.get(1)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val rawCp = SCORE_CP_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull()
            val rawMate = SCORE_MATE_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull()
            if (rawCp == null && rawMate == null) return null

            val isWhiteToMove = pos.sideToMove == PieceColor.WHITE
            val mateWhite = rawMate?.let { m -> if (isWhiteToMove) m else -m }
            val scoreWhite = when {
                mateWhite != null -> {
                    val mag = (29000 - abs(mateWhite).coerceAtMost(200) * 10).coerceAtLeast(25001)
                    if (mateWhite >= 0) mag else -mag
                }
                else -> if (isWhiteToMove) (rawCp ?: 0) else -(rawCp ?: 0)
            }

            // Walk the PV sequence legally to generate complete SAN & spoken continuations
            val verifiedUci = ArrayList<String>(rawMoves.size)
            val pvSans = ArrayList<String>(rawMoves.size)
            val pvSpoken = ArrayList<String>(rawMoves.size)
            var cur = pos
            var curMove: ChessMove? = firstLegal

            for (i in rawMoves.indices) {
                val m = if (i == 0) {
                    curMove
                } else {
                    val legalAtNode = ChessBoardEngine.generateLegalMoves(cur)
                    legalAtNode.firstOrNull { it.uci.equals(rawMoves[i], ignoreCase = true) }
                } ?: break
                val san = ChessBoardEngine.moveToSan(cur, m)
                verifiedUci.add(m.uci)
                pvSans.add(san)
                pvSpoken.add(ChessBoardEngine.sanToSpoken(san))
                cur = ChessBoardEngine.applyMoveUnchecked(cur, m)
            }

            if (verifiedUci.isEmpty()) return null

            return ParsedUciInfo(
                rank = pvIdx,
                depth = depth,
                nodes = nodes,
                pvLine = PvLine(
                    rank = pvIdx,
                    scoreCp = scoreWhite,
                    mateIn = mateWhite,
                    movesUci = verifiedUci,
                    movesSan = pvSans,
                    bestMoveSpoken = pvSpoken.firstOrNull() ?: firstLegal.uci,
                    pvSpoken = pvSpoken,
                    sourceEngine = sourceEngine
                )
            )
        }
    }

    private data class ActiveSearch(
        val genId: Long,
        val pos: ChessPosition,
        val legalMoves: List<ChessMove>,
        val sourceEngine: String,
        val multiPvTarget: Int,
        val tracker: UciPvTracker = UciPvTracker(multiPvTarget),
        var lastEmittedDepth: Int = 0,
        var lastEmitTimeMs: Long = 0L,
        val onSnapshot: (UciStreamSnapshot) -> Unit,
        val completed: CompletableDeferred<Unit> = CompletableDeferred()
    )

    private val sessionMutex = Mutex()
    private val stateLock = Any()
    private val searchGen = AtomicLong(0L)

    @Volatile
    var connectionState: UciWsConnectionState = UciWsConnectionState.DISCONNECTED
        private set

    private var activeSocket: WebSocket? = null
    private var activeUrl: String = ""
    private var lastAppliedOptionsKey: String = ""
    private var lastAppliedVariant: ChessVariant? = null
    private var lastAppliedContempt: Int = 0
    private var lastCustomOptionKeys: Set<String> = emptySet()
    private val advertisedOptions = mutableMapOf<String, String>()

    private var openDeferred: CompletableDeferred<Boolean>? = null
    private var uciOkDeferred: CompletableDeferred<Boolean>? = null
    private var readyOkDeferred: CompletableDeferred<Boolean>? = null
    private var currentSearch: ActiveSearch? = null

    private fun buildOptionsFingerprint(
        profile: EngineProfile,
        variant: ChessVariant,
        contemptCp: Int
    ): String = buildString {
        append(profile.multiPv).append('|')
        append(profile.threads).append('|')
        append(profile.hashMb).append('|')
        append(profile.skillLevel).append('|')
        append(profile.limitStrength).append('|')
        append(profile.uciElo).append('|')
        append(variant.uciName).append('|')
        append(variant == ChessVariant.CHESS960).append('|')
        append(contemptCp).append('|')
        profile.customUciOptions.entries.sortedBy { it.key }.forEach { (k, v) ->
            append(k).append('=').append(v).append(';')
        }
    }

    private suspend fun ensureReadySession(
        profile: EngineProfile,
        variant: ChessVariant,
        contemptCp: Int
    ): WebSocket? {
        val url = profile.wsUrl.trim()
        if (!url.startsWith("ws://") && !url.startsWith("wss://")) return null

        // UCI has no universal reset-to-default command for an individual option.
        // Reconnect when an option is removed so its old value cannot leak forward.
        val removedOption = synchronized(stateLock) {
            requiresOptionReset(lastCustomOptionKeys, profile.customUciOptions.keys)
        }
        if (removedOption) resetSessionInternal()
        val existing = synchronized(stateLock) {
            if (activeSocket != null && activeUrl == url && connectionState != UciWsConnectionState.DISCONNECTED) {
                activeSocket
            } else {
                null
            }
        }

        val socket = if (existing != null) {
            existing
        } else {
            resetSessionInternal()
            val request = try {
                Request.Builder().url(url).build()
            } catch (_: Exception) {
                return null
            }
            val openSignal = CompletableDeferred<Boolean>()
            val uciSignal = CompletableDeferred<Boolean>()
            synchronized(stateLock) {
                connectionState = UciWsConnectionState.HANDSHAKING
                openDeferred = openSignal
                uciOkDeferred = uciSignal
                activeUrl = url
                lastAppliedOptionsKey = ""
            }
            val ws = okHttpClient.newWebSocket(request, createListener())
            synchronized(stateLock) { activeSocket = ws }

            val opened = withTimeoutOrNull(2200L) { openSignal.await() } ?: false
            if (!opened) {
                resetSessionInternal()
                return null
            }
            ws.send("uci")
            val gotUciOk = withTimeoutOrNull(2200L) { uciSignal.await() } ?: false
            if (!gotUciOk) {
                resetSessionInternal()
                return null
            }
            ws
        }

        // UCI engines silently ignore unknown options. Do not send variant positions
        // unless the engine advertised the required option and variant value.
        val supported = synchronized(stateLock) {
            when (variant) {
                ChessVariant.STANDARD -> true
                ChessVariant.CHESS960 -> advertisedOptions.containsKey("uci_chess960")
                else -> advertisedOptions["uci_variant"]?.split(Regex("\\s+"))
                    ?.any { it.equals(variant.uciName, ignoreCase = true) } == true
            }
        }
        if (!supported) return null

        // Apply UCI options only when changed
        val optKey = buildOptionsFingerprint(profile, variant, contemptCp)
        if (optKey != lastAppliedOptionsKey) {
            socket.send("setoption name MultiPV value ${profile.multiPv.coerceIn(1, 5)}")
            socket.send("setoption name Threads value ${profile.threads.coerceIn(1, 16)}")
            socket.send("setoption name Hash value ${profile.hashMb.coerceIn(8, 1024)}")
            socket.send("setoption name Skill Level value ${profile.skillLevel.coerceIn(0, 20)}")
            socket.send("setoption name UCI_LimitStrength value ${if (profile.limitStrength) "true" else "false"}")
            if (profile.limitStrength) {
                socket.send("setoption name UCI_Elo value ${profile.uciElo.coerceIn(800, 3200)}")
            }
            variantOptionCommands(variant, lastAppliedVariant).forEach { socket.send(it) }
            contemptOptionCommand(contemptCp, lastAppliedContempt)?.let { socket.send(it) }
            profile.customUciOptions.forEach { (k, v) ->
                UciSearchSettings.sanitizeCustomOption(k, v)?.let { (sk, sv) ->
                    socket.send("setoption name $sk value $sv")
                }
            }
            lastAppliedOptionsKey = optKey
            lastCustomOptionKeys = profile.customUciOptions.keys.toSet()
            lastAppliedVariant = variant
            lastAppliedContempt = contemptCp
        }

        val readySignal = CompletableDeferred<Boolean>()
        synchronized(stateLock) {
            readyOkDeferred = readySignal
        }
        socket.send("isready")
        val isReady = withTimeoutOrNull(1800L) { readySignal.await() } ?: false
        if (!isReady) {
            resetSessionInternal()
            return null
        }

        synchronized(stateLock) {
            connectionState = UciWsConnectionState.READY
        }
        return socket
    }

    /**
     * Streams progressive MultiPV [UciStreamSnapshot] updates for [pos] over the persistent
     * WebSocket UCI connection. Emits zero items and completes cleanly if the server is
     * unreachable so callers can seamlessly fall back to local search.
     */
    fun streamSearch(
        pos: ChessPosition,
        profile: EngineProfile,
        moveBudgetMs: Int,
        contemptCp: Int = 0,
        positionHistory: List<ChessPosition> = emptyList()
    ): Flow<UciStreamSnapshot> = channelFlow {
        if (!pos.externalStateComplete) return@channelFlow
        val myGen = searchGen.incrementAndGet()
        val legalMoves = ChessBoardEngine.generateLegalMoves(pos)
        if (legalMoves.isEmpty()) return@channelFlow

        var searchSocket: WebSocket? = null
        val activeSearch = ActiveSearch(
            genId = myGen,
            pos = pos,
            legalMoves = legalMoves,
            sourceEngine = "${profile.name} (WS)",
            multiPvTarget = minOf(profile.multiPv.coerceIn(1, 5), legalMoves.size),
            onSnapshot = { snap -> trySend(snap) }
        )

        val ready = sessionMutex.withLock {
            // isready can be answered while a search is still running. Reconnect instead
            // of allowing a late bestmove from the old search to finish the new search.
            if (synchronized(stateLock) { currentSearch != null }) resetSessionInternal()

            val ws = ensureReadySession(profile, pos.variant, contemptCp)
            if (ws == null) {
                false
            } else {
                searchSocket = ws
                synchronized(stateLock) {
                    currentSearch = activeSearch
                    connectionState = UciWsConnectionState.SEARCHING
                }
                val clampedBudget = moveBudgetMs.coerceIn(150, 15_000)
                val history = UciPositionHistory.from(pos, positionHistory)
                val moves = if (history.moves.isEmpty()) "" else " moves ${history.moves.joinToString(" ")}"
                ws.send("position fen ${history.rootFen}$moves")
                ws.send(UciSearchSettings.goCommand(profile.depth, clampedBudget, profile.searchNodes))
                true
            }
        }

        if (!ready) return@channelFlow

        val timeoutMs = moveBudgetMs.coerceIn(150, 15_000).toLong() + 1800L
        val completionWaiter = launch {
            val finishedNormally = withTimeoutOrNull(timeoutMs) {
                activeSearch.completed.await()
                true
            } ?: false

            if (!finishedNormally) {
                // Stop the remote server and discard unconfirmed results.
                synchronized(stateLock) {
                    if (currentSearch?.genId == myGen) {
                        searchSocket?.send("stop")
                        // A timeout has no confirmed bestmove: discard partial scores.
                        resetSessionInternal()
                    }
                }
            }
            close()
        }

        awaitClose {
            completionWaiter.cancel()
            synchronized(stateLock) {
                if (currentSearch?.genId == myGen) {
                    activeSocket?.send("stop")
                    resetSessionInternal()
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    fun close() {
        resetSessionInternal()
    }

    private fun resetSessionInternal() {
        synchronized(stateLock) {
            currentSearch?.completed?.complete(Unit)
            currentSearch = null
            openDeferred?.complete(false)
            openDeferred = null
            uciOkDeferred?.complete(false)
            uciOkDeferred = null
            readyOkDeferred?.complete(false)
            readyOkDeferred = null
            val ws = activeSocket
            activeSocket = null
            activeUrl = ""
            lastAppliedOptionsKey = ""
            lastAppliedVariant = null
            lastAppliedContempt = 0
            lastCustomOptionKeys = emptySet()
            advertisedOptions.clear()
            connectionState = UciWsConnectionState.DISCONNECTED
            runCatching { ws?.close(1000, "session_reset") }
            runCatching { ws?.cancel() }
        }
    }

    private fun createListener(): WebSocketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            synchronized(stateLock) {
                if (webSocket === activeSocket) {
                    openDeferred?.complete(true)
                }
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            for (line in unwrapIncomingUciLines(text)) {
                when {
                    line.startsWith("option name ") -> synchronized(stateLock) {
                        if (webSocket === activeSocket) {
                            val name = line.substringAfter("option name ").substringBefore(" type ").trim().lowercase()
                            advertisedOptions[name] = line
                        }
                    }
                    line == "uciok" -> synchronized(stateLock) {
                        if (webSocket === activeSocket) uciOkDeferred?.complete(true)
                    }
                    line == "readyok" -> synchronized(stateLock) {
                        if (webSocket === activeSocket) readyOkDeferred?.complete(true)
                    }
                    line.startsWith("info ") && line.contains(" pv ") -> {
                        val output = synchronized(stateLock) {
                            if (webSocket !== activeSocket) return@synchronized null
                            val search = currentSearch ?: return@synchronized null
                            val parsed = parseUciInfoLine(
                                line = line,
                                pos = search.pos,
                                sourceEngine = search.sourceEngine,
                                legalFirstMoves = search.legalMoves
                            ) ?: return@synchronized null

                            if (!search.tracker.accept(line, parsed)) return@synchronized null
                            val candidate = search.tracker.snapshot() ?: return@synchronized null
                            val now = System.currentTimeMillis()
                            val depthAdvanced = candidate.depth > search.lastEmittedDepth
                            val enoughElapsed = (now - search.lastEmitTimeMs) >= 90L
                            if (depthAdvanced || enoughElapsed) {
                                search.lastEmittedDepth = candidate.depth
                                search.lastEmitTimeMs = now
                                search.onSnapshot to candidate
                            } else null
                        }
                        output?.first?.invoke(output.second)
                    }
                    line.startsWith("bestmove") -> {
                        val (callback, finalSnap, doneSignal) = synchronized(stateLock) {
                            if (webSocket !== activeSocket) return@synchronized Triple(null, null, null)
                            val search = currentSearch ?: return@synchronized Triple(null, null, null)
                            val bestMove = line.split(Regex("\\s+")).getOrNull(1)
                            val snap = bestMove?.let(search.tracker::snapshot)
                            currentSearch = null
                            connectionState = UciWsConnectionState.READY
                            Triple(search.onSnapshot, snap, search.completed)
                        }
                        if (finalSnap != null) callback?.invoke(finalSnap)
                        doneSignal?.complete(Unit)
                    }
                }
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            synchronized(stateLock) {
                if (webSocket === activeSocket) {
                    resetSessionInternal()
                }
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            synchronized(stateLock) {
                if (webSocket === activeSocket) {
                    resetSessionInternal()
                }
            }
        }
    }
}
