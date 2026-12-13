package com.example.chess

import android.content.Context
import android.os.Process
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.BlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

internal object StockfishProfiles {
    const val FULL_ID = "stockfish_arm64" // retained for existing installations
    const val LITE_ID = "stockfish_19_lite"
    const val FULL_NAME = "Stockfish 19 Full (local)"
    const val LITE_NAME = "Stockfish 19 Lite (local)"
    fun isLite(profile: EngineProfile) = profile.id == LITE_ID
    fun name(profile: EngineProfile) = if (isLite(profile)) LITE_NAME else FULL_NAME
}

/**
 * Both native engines use process-wide private pipes. A single executor owns the
 * UCI conversation. Cancellation sends stop, then drains bestmove within a short
 * deadline before the next search can start; if that fails the session is torn
 * down, so stale lines cannot become the next position's PV.
 */
internal class NativeStockfishClient(private val context: Context?) {
    companion object {
        private val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "stockfish-uci").apply { isDaemon = true }
        }
        private var session: Session? = null // accessed only on executor
        // If teardown ever fails to join the engine or reader thread within the timeout,
        // do not re-call init() on that process-wide shim while the old reader is still alive
        // (sfshim.h stdout_read() is explicitly single-caller and non-atomic).
        private var fullWedged = false
        private var liteWedged = false
        private val searchSeq = AtomicLong(0L)
        @Volatile
        internal var lastErrorDetail: String? = null
            private set
        private const val FULL_NETWORK = "nn-1a298aa575a0.nnue"
        private const val FULL_NETWORK_SIZE = 98511183L

        // Stockfish 19 allocates per-thread Workers (~4.5 MiB + pthread stack) and SharedHistories
        // on top of the 98.5 MB NNUE + TT while Chromium WebView(s) share the same app process.
        internal const val MAX_THREADS_64BIT = 4
        internal const val MAX_THREADS_32BIT = 2
        internal const val MAX_LIVE_OR_BOT_THREADS = 2
        internal const val MAX_HASH_MB_64BIT = 128
        internal const val MAX_HASH_MB_32BIT = 32
        internal const val MAX_LIVE_OR_BOT_HASH_MB = 64

        internal fun is64BitProcess(): Boolean =
            runCatching { Process.is64Bit() }
                .getOrElse { System.getProperty("os.arch")?.contains("64") == true }

        internal fun clampThreadsForRuntime(requested: Int, is64Bit: Boolean = is64BitProcess()): Int =
            requested.coerceIn(1, if (is64Bit) MAX_THREADS_64BIT else MAX_THREADS_32BIT)

        internal fun clampHashMbForRuntime(requested: Int, is64Bit: Boolean = is64BitProcess()): Int =
            requested.coerceIn(8, if (is64Bit) MAX_HASH_MB_64BIT else MAX_HASH_MB_32BIT)

        /**
         * Returns a single aligned `(threads, hashMb)` pair shared by the eval bar, main search,
         * and bot/puzzle searches on the single native UCI executor so alternating calls do not
         * tear down and reallocate threads, `SharedHistories`, and the transposition table per move.
         */
        internal fun interactiveSessionBudget(
            profiles: List<EngineProfile>,
            budgetThreads: Int,
            budgetHashMb: Int,
            conserveMemory: Boolean,
            is64Bit: Boolean = is64BitProcess()
        ): Pair<Int, Int> {
            val threadCap = clampThreadsForRuntime(
                if (conserveMemory) minOf(budgetThreads, MAX_LIVE_OR_BOT_THREADS) else budgetThreads,
                is64Bit
            )
            val hashCap = clampHashMbForRuntime(
                if (conserveMemory) minOf(budgetHashMb, MAX_LIVE_OR_BOT_HASH_MB) else budgetHashMb,
                is64Bit
            )
            val activeFull = profiles.firstOrNull {
                it.enabled && it.kind == EngineKind.NATIVE_STOCKFISH_UCI && !StockfishProfiles.isLite(it)
            }
            val activeNative = activeFull ?: profiles.firstOrNull {
                it.enabled && it.kind == EngineKind.NATIVE_STOCKFISH_UCI
            }
            val threads = (activeNative?.threads ?: threadCap).coerceIn(1, threadCap)
            val hashMb = (activeNative?.hashMb ?: hashCap).coerceIn(8, hashCap)
            return threads to hashMb
        }

        internal fun prefersLiteOnly(profiles: List<EngineProfile>): Boolean {
            val nativeEnabled = profiles.filter { it.enabled && it.kind == EngineKind.NATIVE_STOCKFISH_UCI }
            return nativeEnabled.isNotEmpty() && nativeEnabled.all { StockfishProfiles.isLite(it) }
        }
        private const val FULL_HASH = "1a298aa575a085434d29027978dc36867fe9c5bcea9376654b7a8eba1e52dfc2"

        internal const val ENGINE_EOF = "\u0000ENGINE_EXITED"
        internal const val SEARCH_TIMEOUT_MARGIN_MS = 8_000L
        internal const val MIN_UNTIMED_SEARCH_TIMEOUT_MS = 60_000L
        internal const val MAX_UNTIMED_SEARCH_TIMEOUT_MS = 300_000L
        private const val UNTIMED_MS_PER_DEPTH = 7_500L
        private const val WORST_CASE_NODES_PER_MS = 100L
        internal const val MIN_SHARED_BAR_DEPTH = 20
        internal const val MIN_SHARED_BAR_MOVE_TIME_MS = 2_000
        internal const val CANCEL_DRAIN_MS = 2_500L
        internal const val READY_SYNC_MS = 3_000L
        internal const val SHUTDOWN_JOIN_MS = 3_000L

        /**
         * Poll deadline for one search. `goCommand` clamps positive movetime to 1..15000 ms, so timed
         * searches get that bound plus a margin; depth- or node-limited searches without a
         * movetime scale with depth and node count (at least 60 s, at most 5 min) so deep
         * review presets never falsely time out.
         */
        internal fun computeSearchTimeoutMs(moveTimeMs: Int, depth: Int, searchNodes: Long): Long = when {
            moveTimeMs > 0 -> maxOf(SEARCH_TIMEOUT_MARGIN_MS, moveTimeMs.coerceIn(1, 15_000) + SEARCH_TIMEOUT_MARGIN_MS)
            depth > 0 || searchNodes > 0L -> maxOf(
                MIN_UNTIMED_SEARCH_TIMEOUT_MS,
                depth.coerceAtLeast(0) * UNTIMED_MS_PER_DEPTH,
                searchNodes.coerceAtLeast(0L) / WORST_CASE_NODES_PER_MS
            ).coerceAtMost(MAX_UNTIMED_SEARCH_TIMEOUT_MS)
            else -> MAX_UNTIMED_SEARCH_TIMEOUT_MS // depth defaults to 100 when no limit is selected
        }

        /** After cancellation the loop only waits [drainMs] for the paired bestmove. */
        internal fun pollDeadlineNanos(searchDeadlineNanos: Long, cancelledAtNanos: Long?, drainMs: Long = CANCEL_DRAIN_MS): Long =
            if (cancelledAtNanos == null) searchDeadlineNanos
            else minOf(searchDeadlineNanos, cancelledAtNanos + TimeUnit.MILLISECONDS.toNanos(drainMs))

        internal fun remainingMillis(deadlineNanos: Long, nowNanos: Long): Long =
            TimeUnit.NANOSECONDS.toMillis(deadlineNanos - nowNanos).coerceAtLeast(0L)

        /** Drops unread lines but keeps the EOF marker so a dead engine is still detected. */
        internal fun drainStaleLines(queue: BlockingQueue<String>, eof: String = ENGINE_EOF): Boolean {
            val stale = ArrayList<String>()
            queue.drainTo(stale)
            val sawEof = stale.any { it == eof }
            if (sawEof) queue.offer(eof)
            return sawEof || queue.contains(eof)
        }

        /** Joins every thread against one shared wall-clock deadline; true only when all exited. */
        internal fun joinAllWithin(threads: List<Thread?>, totalMs: Long): Boolean {
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(totalMs)
            for (thread in threads) {
                val remaining = remainingMillis(deadline, System.nanoTime())
                if (thread != null && remaining > 0L) thread.join(remaining)
            }
            return threads.all { it?.isAlive != true }
        }

        /**
         * True when the main analysis search already runs Stockfish 19 Full at full strength,
         * so a separate eval-bar search would only duplicate it on the shared native session.
         * Mirrors `MultiEngineCoordinator`: any enabled WS or Lichess cloud profile wins first.
         * Sharing must never weaken the bar, so the main search must be at least as deep and as
         * long as the independent bar profile (2 s, no depth cap, no node cap).
         */
        internal fun mainSearchProvidesFullBar(
            profiles: List<EngineProfile>,
            variant: ChessVariant,
            maiaPrimary: Boolean,
            maiaEvalBar: Boolean,
            maiaFusion: Boolean
        ): Boolean {
            if (maiaPrimary || maiaEvalBar || maiaFusion) return false
            if (variant != ChessVariant.STANDARD && variant != ChessVariant.CHESS960) return false
            val enabled = profiles.filter { it.enabled }
            if (enabled.any { it.kind == EngineKind.EXTERNAL_WS || it.kind == EngineKind.LICHESS_CLOUD }) return false
            val native = enabled.firstOrNull { it.kind == EngineKind.NATIVE_STOCKFISH_UCI } ?: return false
            if (StockfishProfiles.isLite(native) || native.skillLevel != 20 || native.limitStrength) return false
            val deepEnough = native.depth <= 0 || native.depth >= MIN_SHARED_BAR_DEPTH
            return deepEnough && native.moveTimeMs >= MIN_SHARED_BAR_MOVE_TIME_MS && native.searchNodes <= 0L
        }

        /** A streamed or final snapshot that may stand in for the Stockfish 19 Full eval bar. */
        internal fun isFullBarSnapshot(eval: EngineEvaluation): Boolean =
            eval.depth > 0 && StockfishProfiles.FULL_NAME in eval.activeEngineNames

        private fun recordError(detail: String, cause: Throwable? = null) {
            lastErrorDetail = detail
            runCatching { android.util.Log.w("NativeStockfishClient", detail, cause) }
        }

        /**
         * Returns only the suffix of [history] back to the most recent irreversible move
         * (`halfMoveClock == 0`) for Standard and Chess960 positions. Positions prior to a pawn
         * advance or capture can never repeat, so this preserves exact repetition and 50-move
         * rule detection while eliminating O(N^2) FEN scans on long game reviews.
         */
        internal fun reversibleHistorySuffix(
            pos: ChessPosition,
            history: List<ChessPosition>
        ): List<ChessPosition> {
            if (history.isEmpty() || pos.halfMoveClock <= 0) return emptyList()
            if (pos.variant != ChessVariant.STANDARD && pos.variant != ChessVariant.CHESS960) return history
            var start = history.lastIndex
            while (start > 0 && history[start].halfMoveClock > 0) start--
            return history.subList(start, history.size)
        }

        /** Matches a UCI `bestmove` token (including king-to-rook castling notation) to a legal move. */
        internal fun normalizeBestMove(rawBest: String, legal: List<ChessMove>): String? {
            if (rawBest.isBlank() || rawBest == "(none)") return null
            val direct = legal.firstOrNull { it.uci.equals(rawBest, ignoreCase = true) }
            if (direct != null) return direct.uci
            val castle = legal.firstOrNull { move ->
                move.isCastle && rawBest.equals(
                    "${move.from.algebraic}${('a' + (move.castleRookFromFile ?: if (move.to.file == 6) 7 else 0))}${move.from.rank + 1}",
                    ignoreCase = true
                )
            }
            return castle?.uci
        }

        private fun shutdownSession() {
            val s = session ?: return
            session = null
            if (!s.shutdown()) {
                if (s.lite) liteWedged = true else fullWedged = true
            }
        }

        private fun networkFile(context: Context, cancelled: AtomicBoolean): File {
            val dir = File(context.filesDir, "stockfish").apply { mkdirs() }
            val out = File(dir, FULL_NETWORK)
            val marker = File(dir, "$FULL_NETWORK.verified")
            fun markerKey(file: File): String = "${file.length()}|${file.lastModified()}|$FULL_HASH"
            fun validHash(file: File): Boolean {
                if (!file.isFile || file.length() != FULL_NETWORK_SIZE) return false
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) { if (cancelled.get()) return false; val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
                }
                return digest.digest().joinToString("") { String.format(java.util.Locale.ROOT, "%02x", it) } == FULL_HASH
            }
            // Fast path: app-private filesDir network already passed SHA-256 and length+mtime match.
            // Saves hashing 98.5 MB on every cold start or Full/Lite engine switch.
            if (out.isFile && out.length() == FULL_NETWORK_SIZE &&
                marker.isFile && marker.length() <= 256L &&
                runCatching { marker.readText() }.getOrNull() == markerKey(out)
            ) {
                return out
            }
            if (validHash(out)) {
                runCatching { marker.writeText(markerKey(out)) }
                return out
            }
            check(!cancelled.get())
            marker.delete()
            val part = File(dir, "$FULL_NETWORK.part")
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                context.assets.open("stockfish/$FULL_NETWORK").use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            check(!cancelled.get())
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                        }
                    }
                }
                val actualHash = digest.digest().joinToString("") { String.format(java.util.Locale.ROOT, "%02x", it) }
                check(part.length() == FULL_NETWORK_SIZE && actualHash == FULL_HASH) { "Stockfish full network checksum mismatch" }
                if (out.exists()) check(out.delete())
                check(part.renameTo(out)) { "Could not install Stockfish network" }
                runCatching { marker.writeText(markerKey(out)) }
                return out
            } finally { part.delete() }
        }
    }

    fun close() { executor.execute { shutdownSession() } }

    fun searchStream(pos: ChessPosition, profile: EngineProfile, history: List<ChessPosition>): Flow<UciStreamSnapshot> = channelFlow {
        val cancelled = AtomicBoolean(false)
        val active = AtomicReference<Session?>(null)
        val searchId = searchSeq.incrementAndGet()
        executor.execute {
            try {
                lastErrorDetail = null
                val app = context?.applicationContext ?: run {
                    recordError("Missing application context")
                    return@execute
                }
                if (cancelled.get()) return@execute
                if (!StockfishNative.available) {
                    recordError("Native Stockfish library is not available on this device")
                    return@execute
                }
                FenValidation.diagnoseForStockfish(pos)?.let { reason ->
                    recordError("Position rejected: $reason")
                    return@execute
                }
                val legal = ChessBoardEngine.generateLegalMoves(pos)
                if (legal.isEmpty() || cancelled.get()) return@execute
                val lite = StockfishProfiles.isLite(profile)
                if (if (lite) liteWedged else fullWedged) {
                    recordError("Engine thread became unresponsive; restart the app to recover")
                    return@execute
                }
                val sanitizedCustom = profile.customUciOptions.entries.mapNotNull { (k, v) ->
                    UciSearchSettings.sanitizeCustomOption(k, v)
                }.toMap()
                // UCI has no general way to restore a removed option to its default.
                // Recreate the engine so options cannot leak into another profile or review.
                if (session?.lite != lite || session?.requiresCustomReset(sanitizedCustom.keys) == true) {
                    shutdownSession()
                }
                // A late bestmove from an earlier, unconfirmed search must never be read as
                // this search's result: resynchronize the pipe or start a fresh session.
                if (session?.needsResync() == true && session?.resync() != true) {
                    shutdownSession()
                }
                if (if (lite) liteWedged else fullWedged) {
                    recordError("Engine thread did not stop cleanly; restart the app to recover")
                    return@execute
                }
                var current = session
                if (current == null || !current.isAlive()) {
                    shutdownSession()
                    if (if (lite) liteWedged else fullWedged) {
                        recordError("Engine thread did not stop cleanly; restart the app to recover")
                        return@execute
                    }
                    val network = if (lite) null else networkFile(app, cancelled)
                    if (cancelled.get()) return@execute
                    current = Session(lite)
                    session = current
                    current.start(network)
                }
                if (cancelled.get()) return@execute
                val engine = current
                val threads = clampThreadsForRuntime(profile.threads)
                val hashMb = clampHashMbForRuntime(profile.hashMb)
                val multiPv = minOf(profile.multiPv.coerceIn(1, 256), legal.size).coerceAtLeast(1)
                val skill = profile.skillLevel.coerceIn(0, 20)
                val limitStrength = profile.limitStrength
                val uciElo = profile.uciElo.coerceIn(1320, 3190)
                val chess960 = pos.variant == ChessVariant.CHESS960
                if (engine.applyOptionsIfChanged(threads, hashMb, multiPv, skill, limitStrength, uciElo, chess960, sanitizedCustom)) {
                    engine.send("isready")
                    if (!engine.awaitReady(90_000, cancelled)) {
                        // Cancelled while Stockfish was still applying options (e.g. a Hash resize):
                        // leave the pending readyok to the next search's resync instead of holding
                        // the single stockfish-uci executor for up to 90 s.
                        engine.readyPending = true
                        return@execute
                    }
                }
                if (cancelled.get()) return@execute
                val suffixHistory = reversibleHistorySuffix(pos, history)
                val rawHistory = UciPositionHistory.from(pos, suffixHistory)
                val rootSafe = rawHistory.moves.isEmpty() ||
                    FenValidation.parse(rawHistory.rootFen, pos.variant)?.let { FenValidation.isSafeForStockfish(it) } == true
                val posCmd = if (rootSafe && rawHistory.moves.isNotEmpty()) {
                    "position fen ${rawHistory.rootFen} moves ${rawHistory.moves.joinToString(" ")}"
                } else {
                    "position fen ${pos.toFen()}"
                }
                if (engine.drainStale()) error("Stockfish engine stopped unexpectedly")
                engine.send(posCmd)
                val tracker = UciPvTracker(multiPv)
                val engineName = StockfishProfiles.name(profile)
                var lastDepth = 0
                var lastEmitMs = 0L
                var criticalError: String? = null
                var lastBoundedLine: ParsedUciInfo? = null
                synchronized(active) {
                    if (cancelled.get()) return@execute
                    active.set(engine)
                    engine.search.begin(searchId)
                    engine.send(UciSearchSettings.goCommand(profile.depth, profile.moveTimeMs, profile.searchNodes, profile.searchMoves))
                }
                val timeoutMs = computeSearchTimeoutMs(profile.moveTimeMs, profile.depth, profile.searchNodes)
                val searchDeadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
                var cancelledAt: Long? = null
                while (true) {
                    val nowNanos = System.nanoTime()
                    if (cancelledAt == null && cancelled.get()) cancelledAt = nowNanos
                    val remainingMs = remainingMillis(pollDeadlineNanos(searchDeadline, cancelledAt), nowNanos)
                    if (remainingMs <= 0L) break
                    val line = engine.poll(minOf(200L, remainingMs)) ?: continue
                    if (line == Session.EOF) error("Stockfish engine stopped unexpectedly")
                    if (engine.search.activeSearchId != searchId) error("Stockfish search was superseded")
                    if (line.startsWith("info string CRITICAL ERROR:")) {
                        // In-process Stockfish rejected the command safely without exiting;
                        // wait briefly for its paired bestmove (none) below.
                        criticalError = line.removePrefix("info string CRITICAL ERROR:").trim()
                        continue
                    }
                    if (line.startsWith("bestmove ")) {
                        active.compareAndSet(engine, null)
                        val accepted = engine.search.accepts(searchId, cancelled.get())
                        engine.search.confirmBestMove(searchId)
                        if (accepted) {
                            val rawBest = line.split(' ').getOrNull(1).orEmpty()
                            val best = normalizeBestMove(rawBest, legal)
                            val boundedBest = if (best != null) lastBoundedLine?.takeIf {
                                it.rank == 1 && it.pvLine.movesUci.firstOrNull().equals(best, ignoreCase = true)
                            } else null
                            val finalSnap = if (best != null) {
                                tracker.snapshot(best)?.copy(isFinal = true)
                                    ?: boundedBest?.let { bounded ->
                                        UciStreamSnapshot(bounded.depth, bounded.nodes, listOf(bounded.pvLine), isFinal = true)
                                    }
                                    ?: tracker.finalSnapshot(best)
                            } else null
                            if (finalSnap != null) {
                                // Never silently drop the single final frame if the channel buffer is momentarily full.
                                runCatching { trySendBlocking(finalSnap) }
                            } else {
                                recordError(
                                    criticalError?.let { "Engine rejected position: $it" }
                                        ?: if (best == null) "Engine returned no best move ($rawBest)"
                                        else "Engine returned bestmove $best before completing a scored line"
                                )
                            }
                        }
                        return@execute
                    }
                    if (line.startsWith("info ") && engine.search.accepts(searchId, cancelled.get())) {
                        val parsed = PersistentUciWsClient.parseUciInfoLine(line, pos, engineName, legal)
                        if (parsed != null) {
                            val isBounded = line.contains(" lowerbound") || line.contains(" upperbound")
                            if (isBounded) {
                                // Aspiration fail-high/low lines are not exact scores, but the
                                // last bounded PV matching bestmove can still keep arrows alive
                                // if Stockfish is stopped before completing its retry.
                                if (parsed.rank == 1) lastBoundedLine = parsed
                            } else if (tracker.accept(line, parsed)) tracker.snapshot()?.let { snapshot ->
                                val now = System.nanoTime() / 1_000_000
                                if (snapshot.depth > lastDepth || now - lastEmitMs >= 90) {
                                    lastDepth = snapshot.depth; lastEmitMs = now; trySend(snapshot)
                                }
                            }
                        }
                    }
                }
                if (cancelledAt != null) {
                    // stop was sent but its bestmove never arrived: the pipe may still hold it.
                    shutdownSession()
                    return@execute
                }
                error("Stockfish search timed out after ${timeoutMs / 1000}s")
            } catch (e: Exception) {
                if (!cancelled.get()) recordError(e.message ?: e::class.java.simpleName, e)
                shutdownSession()
            } catch (e: LinkageError) {
                if (!cancelled.get()) recordError(e.message ?: "Native linkage error", e)
                shutdownSession()
            } finally {
                active.set(null)
                channel.close()
            }
        }
        awaitClose {
            cancelled.set(true)
            synchronized(active) {
                active.getAndSet(null)?.let { runCatching { it.send("stop") } }
            }
        }
    }

    private class Session(val lite: Boolean) {
        companion object { const val EOF = NativeStockfishClient.ENGINE_EOF }
        private val lines = LinkedBlockingQueue<String>()
        val search = UciSearchState()
        var readyPending = false
        private var engineThread: Thread? = null
        private var readerThread: Thread? = null
        private var lastThreads = -1
        private var lastHashMb = -1
        private var lastMultiPv = -1
        private var lastSkill = -1
        private var lastLimitStrength: Boolean? = null
        private var lastElo = -1
        private var lastChess960: Boolean? = null
        private var lastCustomOptions: Map<String, String> = emptyMap()

        fun requiresCustomReset(nextKeys: Set<String>): Boolean = lastCustomOptions.keys.any { old ->
            nextKeys.none { it.equals(old, ignoreCase = true) }
        }

        fun applyOptionsIfChanged(
            threads: Int,
            hashMb: Int,
            multiPv: Int,
            skill: Int,
            limitStrength: Boolean,
            uciElo: Int,
            chess960: Boolean,
            customOptions: Map<String, String> = emptyMap()
        ): Boolean {
            var changed = false
            if (threads != lastThreads) { send("setoption name Threads value $threads"); lastThreads = threads; changed = true }
            if (hashMb != lastHashMb) { send("setoption name Hash value $hashMb"); lastHashMb = hashMb; changed = true }
            if (multiPv != lastMultiPv) { send("setoption name MultiPV value $multiPv"); lastMultiPv = multiPv; changed = true }
            if (skill != lastSkill) { send("setoption name Skill Level value $skill"); lastSkill = skill; changed = true }
            if (limitStrength != lastLimitStrength) { send("setoption name UCI_LimitStrength value $limitStrength"); lastLimitStrength = limitStrength; changed = true }
            if (limitStrength && uciElo != lastElo) { send("setoption name UCI_Elo value $uciElo"); lastElo = uciElo; changed = true }
            if (chess960 != lastChess960) { send("setoption name UCI_Chess960 value $chess960"); lastChess960 = chess960; changed = true }
            if (customOptions != lastCustomOptions) {
                customOptions.forEach { (k, v) ->
                    if (lastCustomOptions[k] != v) {
                        send("setoption name $k value $v")
                        changed = true
                    }
                }
                lastCustomOptions = customOptions
            }
            return changed
        }
        fun start(network: File?) {
            check(StockfishNative.init(lite) == 0) { "Stockfish init failed" }
            engineThread = Thread({ StockfishNative.run(lite) }, "stockfish-engine").apply { isDaemon = true; start() }
            readerThread = Thread({
                val buffer = StringBuilder()
                while (true) {
                    val chunk = StockfishNative.read(lite) ?: break
                    buffer.append(chunk)
                    while (true) {
                        val end = buffer.indexOf("\n")
                        if (end < 0) break
                        lines.offer(buffer.substring(0, end).trimEnd('\r'))
                        buffer.delete(0, end + 1)
                    }
                }
                lines.offer(EOF)
            }, "stockfish-output").apply { isDaemon = true; start() }
            send("uci")
            await("uciok", 90_000)
            if (network != null) send("setoption name EvalFile value ${network.absolutePath}")
            send("isready")
            await("readyok", 90_000)
        }
        fun isAlive() = engineThread?.isAlive == true && readerThread?.isAlive == true
        fun send(command: String) { check(StockfishNative.write(lite, command)) { "Stockfish command failed" } }
        fun poll(timeoutMs: Long): String? = lines.poll(timeoutMs, TimeUnit.MILLISECONDS)
        fun drainStale(): Boolean = NativeStockfishClient.drainStaleLines(lines, EOF)
        fun needsResync(): Boolean = search.awaitingBestMove || readyPending

        /**
         * Waits for readyok after option changes. Once [cancelled] is observed it only waits the
         * short cancel-drain window; returns false when that window expires.
         */
        fun awaitReady(timeoutMs: Long, cancelled: AtomicBoolean): Boolean {
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
            var cancelledAt: Long? = null
            while (true) {
                val nowNanos = System.nanoTime()
                if (cancelledAt == null && cancelled.get()) cancelledAt = nowNanos
                val remaining = NativeStockfishClient.remainingMillis(
                    NativeStockfishClient.pollDeadlineNanos(deadline, cancelledAt), nowNanos
                )
                if (remaining <= 0L) {
                    if (cancelledAt != null) return false
                    error("Stockfish did not respond to readyok")
                }
                val line = poll(minOf(250L, remaining)) ?: continue
                if (line == EOF) error("Stockfish engine stopped")
                if (line == "readyok") return true
            }
        }

        /** Non-throwing bounded wait; false on timeout or engine exit (EOF stays queued). */
        fun awaitLine(timeoutMs: Long, match: (String) -> Boolean): Boolean {
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
            while (true) {
                val remaining = NativeStockfishClient.remainingMillis(deadline, System.nanoTime())
                if (remaining <= 0L) return false
                val line = poll(minOf(250L, remaining)) ?: continue
                if (line == EOF) { lines.offer(EOF); return false }
                if (match(line)) return true
            }
        }

        /** stop + drain any unconfirmed bestmove, then isready/readyok, all bounded. */
        fun resync(): Boolean = try {
            var synced = true
            if (search.awaitingBestMove) {
                send("stop")
                synced = awaitLine(NativeStockfishClient.CANCEL_DRAIN_MS) { it.startsWith("bestmove ") }
            }
            if (synced) {
                search.resynced()
                drainStale()
                send("isready")
                synced = awaitLine(NativeStockfishClient.READY_SYNC_MS) { it == "readyok" }
                if (synced) readyPending = false
            }
            synced
        } catch (e: Exception) {
            false
        }
        fun await(expected: String, timeoutMs: Long) {
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
            while (System.nanoTime() < deadline) {
                val line = poll(250) ?: continue
                if (line == EOF) error("Stockfish engine stopped")
                if (line == expected) return
            }
            error("Stockfish did not respond to $expected")
        }
        /** Returns true only when both the engine thread and stdout reader thread have exited cleanly. */
        fun shutdown(): Boolean {
            runCatching { send("stop"); send("quit") }
            return NativeStockfishClient.joinAllWithin(listOf(engineThread, readerThread), NativeStockfishClient.SHUTDOWN_JOIN_MS)
        }
    }
}

/**
 * Tracks which search owns the shared UCI pipe. Each `searchStream` call takes a fresh
 * monotonic id; a bestmove or info line is only accepted for the active, uncancelled id.
 */
internal class UciSearchState {
    @Volatile
    var activeSearchId = 0L
        private set
    /** True from `go` until the matching bestmove is consumed (or drained by a resync). */
    @Volatile
    var awaitingBestMove = false
        private set

    fun begin(searchId: Long) {
        activeSearchId = searchId
        awaitingBestMove = true
    }

    fun accepts(searchId: Long, cancelled: Boolean): Boolean =
        !cancelled && awaitingBestMove && searchId == activeSearchId

    fun confirmBestMove(searchId: Long): Boolean {
        if (searchId != activeSearchId) return false
        awaitingBestMove = false
        return true
    }

    /** Called only after the unconfirmed search's bestmove was drained from the pipe. */
    fun resynced() {
        awaitingBestMove = false
    }
}
