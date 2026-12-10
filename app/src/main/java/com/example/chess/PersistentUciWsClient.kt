package com.example.chess

import com.example.net.SharedHttpClients
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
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

/** Structured descriptor parsed from a UCI `option name ... type ...` handshake line. */
data class UciOptionDescriptor(
    val name: String,
    val type: String,
    val defaultValue: String? = null,
    val min: Long? = null,
    val max: Long? = null,
    val vars: List<String> = emptyList()
)

/**
 * Persistent UCI-over-WebSocket client supporting raw UCI lines and selectable
 * generic JSON-wrapped UCI envelopes (`{"type":"uci","data":"..."}`).
 * Note: does NOT claim full parity with upstream A.C.A.S. desktop RPC handshakes.
 *
 * Maintains a single live WebSocket session per URL/wire-format with proper `uci`/`uciok`,
 * structured `option name ... type ...` discovery, diffed `setoption`, `isready`/`readyok`
 * synchronization, `stop` cancellation between positions, progressive MultiPV streaming,
 * full PV SAN conversion, and accurate White-perspective mate & centipawn sign normalization.
 */
class PersistentUciWsClient(
    private val okHttpClient: OkHttpClient = SharedHttpClients.base.newBuilder()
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

        /** Formats an outbound UCI command line according to [wireFormat]. */
        internal fun formatOutboundCommand(command: String, wireFormat: UciWsWireFormat): String =
            when (wireFormat) {
                UciWsWireFormat.RAW_UCI -> command
                UciWsWireFormat.JSON_ENVELOPE -> org.json.JSONObject()
                    .put("type", "uci")
                    .put("data", command)
                    .toString()
            }

        /**
         * Accepts both raw UCI text lines and JSON-wrapped UCI envelopes
         * (`{"type":"uci","data":"info ..."}`, `{"uci":"..."}`, `{"line":"..."}`,
         * `{"message":"..."}`, or `{"lines":["..."]}`).
         */
        internal fun unwrapIncomingUciLines(rawFrame: String): List<String> {
            val trimmed = rawFrame.trim()
            if (trimmed.isEmpty()) return emptyList()
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                val extracted = runCatching {
                    val obj = org.json.JSONObject(trimmed)
                    val arrayLines = obj.optJSONArray("lines")
                    if (arrayLines != null) {
                        buildList {
                            for (i in 0 until arrayLines.length()) {
                                val item = arrayLines.opt(i)
                                if (item is String && item.isNotBlank()) {
                                    addAll(item.lines().map { it.trim() }.filter { it.isNotEmpty() })
                                }
                            }
                        }
                    } else {
                        val str = listOf("data", "uci", "line", "message")
                            .firstNotNullOfOrNull { key -> obj.opt(key) as? String }
                            .orEmpty()
                        if (str.isNotBlank()) {
                            str.lines().map { it.trim() }.filter { it.isNotEmpty() }
                        } else emptyList()
                    }
                }.getOrDefault(emptyList())
                if (extracted.isNotEmpty()) return extracted
            }
            return trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        }

        private val OPTION_KEYWORDS = setOf("default", "min", "max", "var")
        private val VALID_OPTION_TYPES = setOf("check", "spin", "combo", "button", "string")
        private val WS_REGEX = Regex("\\s+")
        private val TYPE_MARKER_REGEX = Regex("""\s+type\s+""")
        private val STRING_DEFAULT_REGEX = Regex("""^string\s+default(?:\s+(.*))?$""", RegexOption.IGNORE_CASE)

        /**
         * Parses a standard UCI `option name <n> type <t> [default <d>] [min <m>] [max <M>] [var <v>]...`
         * handshake line into a structured [UciOptionDescriptor], preserving multi-word names/values.
         */
        fun parseUciOptionLine(line: String): UciOptionDescriptor? {
            val trimmed = line.trim()
            if (!trimmed.startsWith("option name ")) return null
            val afterName = trimmed.removePrefix("option name ")
            val typeMarker = TYPE_MARKER_REGEX.find(afterName) ?: return null
            val optName = afterName.substring(0, typeMarker.range.first).trim()
            if (optName.isEmpty()) return null
            val rest = afterName.substring(typeMarker.range.last + 1).trim()
            if (rest.isEmpty()) return null
            val tokens = rest.split(WS_REGEX)
            val optType = tokens[0].lowercase()
            if (optType !in VALID_OPTION_TYPES) return null

            var defaultValue: String? = null
            var minVal: Long? = null
            var maxVal: Long? = null
            val vars = mutableListOf<String>()

            if (optType == "string") {
                val defMatch = STRING_DEFAULT_REGEX.find(rest)
                if (defMatch != null) {
                    val raw = defMatch.groupValues[1].trim()
                    defaultValue = if (raw == "<empty>") "" else raw
                }
            } else {
                var i = 1
                while (i < tokens.size) {
                    val kw = tokens[i].lowercase()
                    if (kw !in OPTION_KEYWORDS) {
                        i++
                        continue
                    }
                    i++
                    val valueTokens = mutableListOf<String>()
                    while (i < tokens.size && tokens[i].lowercase() !in OPTION_KEYWORDS) {
                        valueTokens.add(tokens[i])
                        i++
                    }
                    val joined = valueTokens.joinToString(" ").trim()
                    when (kw) {
                        "default" -> defaultValue = if (joined == "<empty>") "" else joined
                        "min" -> minVal = joined.toLongOrNull()
                        "max" -> maxVal = joined.toLongOrNull()
                        "var" -> if (joined.isNotEmpty()) vars.add(joined)
                    }
                }
            }

            return UciOptionDescriptor(
                name = optName,
                type = optType,
                defaultValue = defaultValue,
                min = minVal,
                max = maxVal,
                vars = vars
            )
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
                .split(WS_REGEX)
                .filter { it.length >= 4 }
                .take(8)
            if (rawMoves.isEmpty()) return null

            val rootLegal = legalFirstMoves ?: ChessBoardEngine.generateLegalMoves(pos)
            val firstLegal = rootLegal.firstOrNull { it.uci.equals(rawMoves[0], ignoreCase = true) }
                ?: return null

            val pvIdx = MULTIPV_REGEX.find(line)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 256) ?: 1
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
    private val connectBackoff = UciWsConnectBackoff()
    private val stateLock = Any()
    private val searchGen = AtomicLong(0L)

    @Volatile
    var connectionState: UciWsConnectionState = UciWsConnectionState.DISCONNECTED
        private set

    private var activeSocket: WebSocket? = null
    private var activeUrl: String = ""
    private var activeWireFormat: UciWsWireFormat = UciWsWireFormat.RAW_UCI
    private var lastAppliedOptionsKey: String = ""
    private var lastAppliedVariant: ChessVariant? = null
    private var lastAppliedContempt: Int = 0
    private var lastCustomOptionKeys: Set<String> = emptySet()
    private val advertisedOptions = mutableMapOf<String, String>()
    private val discoveredOptions = linkedMapOf<String, UciOptionDescriptor>()

    private var openDeferred: CompletableDeferred<Boolean>? = null
    private var uciOkDeferred: CompletableDeferred<Boolean>? = null
    private var readyOkDeferred: CompletableDeferred<Boolean>? = null
    private var currentSearch: ActiveSearch? = null

    /** Snapshot of UCI options discovered during the active connection's `uci` handshake. */
    fun getDiscoveredOptions(): List<UciOptionDescriptor> =
        synchronized(stateLock) { discoveredOptions.values.toList() }

    private fun sendUci(ws: WebSocket, command: String, wireFormat: UciWsWireFormat): Boolean {
        val isCurrent = synchronized(stateLock) { activeSocket === ws }
        if (!isCurrent) return false
        return runCatching { ws.send(formatOutboundCommand(command, wireFormat)) }.getOrDefault(false)
    }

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
        val wireFormat = profile.wsWireFormat

        // UCI has no universal reset-to-default command for an individual option.
        // Reconnect when an option is removed or the wire format changes so old state cannot leak.
        val needsReconnect = synchronized(stateLock) {
            requiresOptionReset(lastCustomOptionKeys, profile.customUciOptions.keys) ||
                (activeSocket != null && activeWireFormat != wireFormat)
        }
        if (needsReconnect) resetSessionInternal()
        val existing = synchronized(stateLock) {
            if (activeSocket != null && activeUrl == url && activeWireFormat == wireFormat &&
                connectionState != UciWsConnectionState.DISCONNECTED
            ) {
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
            // Assign activeSocket inside stateLock before releasing so a fast loopback onOpen()
            // callback on OkHttp's dispatcher thread can never observe activeSocket == null.
            val ws = synchronized(stateLock) {
                connectionState = UciWsConnectionState.HANDSHAKING
                openDeferred = openSignal
                uciOkDeferred = uciSignal
                activeUrl = url
                activeWireFormat = wireFormat
                lastAppliedOptionsKey = ""
                okHttpClient.newWebSocket(request, createListener()).also { activeSocket = it }
            }

            val opened = withTimeoutOrNull(2200L) { openSignal.await() } ?: false
            if (!opened) {
                resetSessionInternal()
                return null
            }
            if (!sendUci(ws, "uci", wireFormat)) {
                resetSessionInternal()
                return null
            }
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
                else -> {
                    val desc = discoveredOptions["uci_variant"]
                    if (desc != null) {
                        desc.vars.any { it.equals(variant.uciName, ignoreCase = true) } ||
                            desc.defaultValue?.equals(variant.uciName, ignoreCase = true) == true
                    } else {
                        false
                    }
                }
            }
        }
        if (!supported) return null

        // Apply UCI options only when changed
        val optKey = buildOptionsFingerprint(profile, variant, contemptCp)
        val (shouldApply, prevVariant, prevContempt) = synchronized(stateLock) {
            Triple(optKey != lastAppliedOptionsKey, lastAppliedVariant, lastAppliedContempt)
        }
        if (shouldApply) {
            sendUci(socket, "setoption name MultiPV value ${profile.multiPv.coerceIn(1, 5)}", wireFormat)
            sendUci(socket, "setoption name Threads value ${profile.threads.coerceIn(1, 16)}", wireFormat)
            sendUci(socket, "setoption name Hash value ${profile.hashMb.coerceIn(8, 1024)}", wireFormat)
            sendUci(socket, "setoption name Skill Level value ${profile.skillLevel.coerceIn(0, 20)}", wireFormat)
            sendUci(socket, "setoption name UCI_LimitStrength value ${if (profile.limitStrength) "true" else "false"}", wireFormat)
            if (profile.limitStrength) {
                sendUci(socket, "setoption name UCI_Elo value ${profile.uciElo.coerceIn(800, 3200)}", wireFormat)
            }
            variantOptionCommands(variant, prevVariant).forEach { sendUci(socket, it, wireFormat) }
            contemptOptionCommand(contemptCp, prevContempt)?.let { sendUci(socket, it, wireFormat) }
            profile.customUciOptions.forEach { (k, v) ->
                UciSearchSettings.sanitizeCustomOption(k, v)?.let { (sk, sv) ->
                    sendUci(socket, "setoption name $sk value $sv", wireFormat)
                }
            }
            synchronized(stateLock) {
                if (activeSocket === socket) {
                    lastAppliedOptionsKey = optKey
                    lastCustomOptionKeys = profile.customUciOptions.keys.toSet()
                    lastAppliedVariant = variant
                    lastAppliedContempt = contemptCp
                }
            }
        }

        val readySignal = CompletableDeferred<Boolean>()
        synchronized(stateLock) {
            readyOkDeferred = readySignal
        }
        sendUci(socket, "isready", wireFormat)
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

        val wireFormat = profile.wsWireFormat
        var searchSocket: WebSocket? = null
        val activeSearch = ActiveSearch(
            genId = myGen,
            pos = pos,
            legalMoves = legalMoves,
            sourceEngine = "${profile.name} (WS)",
            multiPvTarget = minOf(profile.multiPv.coerceIn(1, 5), legalMoves.size),
            // Streaming frames may be dropped under back-pressure; the single final frame must not be.
            onSnapshot = { snap -> if (snap.isFinal) runCatching { trySendBlocking(snap) } else trySend(snap) }
        )

        val ready = sessionMutex.withLock {
            // isready can be answered while a search is still running. Reconnect instead
            // of allowing a late bestmove from the old search to finish the new search.
            if (synchronized(stateLock) { currentSearch != null }) resetSessionInternal()

            // After a failed connect, skip the WS for a growing interval so an unreachable server
            // does not add a multi-second handshake stall to every position before local fallback.
            val backoffKey = profile.wsUrl.trim()
            val ws = if (connectBackoff.isBlocked(backoffKey, System.currentTimeMillis())) {
                null
            } else {
                ensureReadySession(profile, pos.variant, contemptCp).also { session ->
                    if (session == null) connectBackoff.recordFailure(backoffKey, System.currentTimeMillis())
                    else connectBackoff.recordSuccess(backoffKey)
                }
            }
            if (ws == null) {
                false
            } else {
                searchSocket = ws
                synchronized(stateLock) {
                    currentSearch = activeSearch
                    connectionState = UciWsConnectionState.SEARCHING
                }
                val clampedBudget = moveBudgetMs.coerceIn(0, 15_000)
                val history = UciPositionHistory.from(pos, positionHistory)
                val moves = if (history.moves.isEmpty()) "" else " moves ${history.moves.joinToString(" ")}"
                sendUci(ws, "position fen ${history.rootFen}$moves", wireFormat)
                sendUci(ws, UciSearchSettings.goCommand(profile.depth, clampedBudget, profile.searchNodes, profile.searchMoves), wireFormat)
                true
            }
        }

        if (!ready) return@channelFlow

        val timeoutMs = NativeStockfishClient.computeSearchTimeoutMs(moveBudgetMs, profile.depth, profile.searchNodes)
        val completionWaiter = launch {
            val finishedNormally = withTimeoutOrNull(timeoutMs) {
                activeSearch.completed.await()
                true
            } ?: false

            if (!finishedNormally) {
                // Stop the remote server and discard unconfirmed results.
                synchronized(stateLock) {
                    if (currentSearch?.genId == myGen) {
                        searchSocket?.let { sendUci(it, "stop", wireFormat) }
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
                    activeSocket?.let { sendUci(it, "stop", wireFormat) }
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
            activeWireFormat = UciWsWireFormat.RAW_UCI
            lastAppliedOptionsKey = ""
            lastAppliedVariant = null
            lastAppliedContempt = 0
            lastCustomOptionKeys = emptySet()
            advertisedOptions.clear()
            discoveredOptions.clear()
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
                            val parsedOpt = parseUciOptionLine(line)
                            val key = (parsedOpt?.name
                                ?: line.substringAfter("option name ").substringBefore(" type ").trim())
                                .lowercase()
                            if (key.isNotEmpty()) {
                                advertisedOptions[key] = line
                                if (parsedOpt != null) {
                                    discoveredOptions[key] = parsedOpt
                                }
                            }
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
                            val bestMove = line.split(WS_REGEX).getOrNull(1)?.takeIf { it.isNotBlank() && it != "(none)" }
                            // Same rule as native Stockfish: fall back to the deepest completed line when
                            // a movetime cutoff lands right after a fail-high on a new best move.
                            val snap = bestMove?.let(search.tracker::finalSnapshot)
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

/**
 * Exponential connect backoff for one WebSocket URL (1 s, 2 s, 4 s ... capped at [maxMs]).
 * Changing the URL resets it, so fixing a typo in settings takes effect immediately.
 */
internal class UciWsConnectBackoff(
    private val baseMs: Long = 1_000L,
    private val maxMs: Long = 30_000L
) {
    private var key = ""
    private var failures = 0
    private var blockedUntilMs = 0L

    @Synchronized
    fun isBlocked(key: String, nowMs: Long): Boolean {
        resetIfNewKey(key)
        return nowMs < blockedUntilMs
    }

    @Synchronized
    fun recordFailure(key: String, nowMs: Long): Long {
        resetIfNewKey(key)
        failures++
        val delay = delayFor(failures)
        blockedUntilMs = nowMs + delay
        return delay
    }

    @Synchronized
    fun recordSuccess(key: String) {
        resetIfNewKey(key)
        failures = 0
        blockedUntilMs = 0L
    }

    fun delayFor(failures: Int): Long =
        if (failures <= 0) 0L else (baseMs shl (failures - 1).coerceAtMost(16)).coerceAtMost(maxMs)

    private fun resetIfNewKey(next: String) {
        if (next != key) {
            key = next
            failures = 0
            blockedUntilMs = 0L
        }
    }
}
