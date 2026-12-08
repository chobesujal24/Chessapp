package com.example.chess

import android.content.Context
import android.os.Process
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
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
 * UCI conversation. Cancellation sends stop, then drains bestmove before the
 * next search can start, so stale lines cannot become the next position's PV.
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
                val multiPv = minOf(profile.multiPv.coerceIn(1, 5), legal.size).coerceAtLeast(1)
                val skill = profile.skillLevel.coerceIn(0, 20)
                val limitStrength = profile.limitStrength
                val uciElo = profile.uciElo.coerceIn(1320, 3190)
                val chess960 = pos.variant == ChessVariant.CHESS960
                if (engine.applyOptionsIfChanged(threads, hashMb, multiPv, skill, limitStrength, uciElo, chess960, sanitizedCustom)) {
                    engine.send("isready")
                    engine.await("readyok", 90_000)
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
                engine.send(posCmd)
                val tracker = UciPvTracker(multiPv)
                val engineName = StockfishProfiles.name(profile)
                var lastDepth = 0
                var lastEmitMs = 0L
                var lastBoundedLine: String? = null
                var criticalError: String? = null
                synchronized(active) {
                    if (cancelled.get()) return@execute
                    active.set(engine)
                    engine.send(UciSearchSettings.goCommand(profile.depth, profile.moveTimeMs, profile.searchNodes))
                }
                val timeoutSec = maxOf(40L, (profile.moveTimeMs / 1000L) + 25L)
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSec)
                while (System.nanoTime() < deadline) {
                    val line = engine.poll(200) ?: continue
                    if (line == Session.EOF) error("Stockfish engine stopped unexpectedly")
                    if (line.startsWith("info string CRITICAL ERROR:")) {
                        // In-process Stockfish rejected the command safely without exiting;
                        // wait briefly for its paired bestmove (none) below.
                        criticalError = line.removePrefix("info string CRITICAL ERROR:").trim()
                        continue
                    }
                    if (line.startsWith("bestmove ")) {
                        active.compareAndSet(engine, null)
                        if (!cancelled.get()) {
                            val rawBest = line.split(' ').getOrNull(1).orEmpty()
                            val best = normalizeBestMove(rawBest, legal)
                            val finalSnap = if (best != null) {
                                tracker.finalSnapshot(best)
                                    ?: lastBoundedLine?.let { bounded ->
                                        PersistentUciWsClient.parseUciInfoLine(bounded, pos, engineName, legal)?.let { p ->
                                            UciStreamSnapshot(p.depth, p.nodes, listOf(p.pvLine), isFinal = true)
                                        }
                                    }
                            } else {
                                null
                            }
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
                    if (!cancelled.get() && line.startsWith("info ")) {
                        if (line.contains(" lowerbound") || line.contains(" upperbound")) {
                            if (line.contains(" pv ")) lastBoundedLine = line
                        } else {
                            val parsed = PersistentUciWsClient.parseUciInfoLine(line, pos, engineName, legal)
                            if (parsed != null && tracker.accept(line, parsed)) tracker.snapshot()?.let { snapshot ->
                                val now = System.nanoTime() / 1_000_000
                                if (snapshot.depth > lastDepth || now - lastEmitMs >= 90) {
                                    lastDepth = snapshot.depth; lastEmitMs = now; trySend(snapshot)
                                }
                            }
                        }
                    }
                }
                error("Stockfish search timed out after ${timeoutSec}s")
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
        companion object { const val EOF = "\u0000ENGINE_EXITED" }
        private val lines = LinkedBlockingQueue<String>()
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
            engineThread?.join(5000)
            readerThread?.join(5000)
            return engineThread?.isAlive != true && readerThread?.isAlive != true
        }
    }
}
