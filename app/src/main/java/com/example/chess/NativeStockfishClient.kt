package com.example.chess

import android.content.Context
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** JNI entry points for the two independently namespaced Stockfish 19 engines. */
internal object StockfishNative {
    val available = try { System.loadLibrary("acas_sf_bridge"); true } catch (_: LinkageError) { false }
    external fun init(lite: Boolean): Int
    external fun run(lite: Boolean): Int
    external fun write(lite: Boolean, line: String): Boolean
    external fun read(lite: Boolean): String?
}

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
        private const val FULL_NETWORK = "nn-1a298aa575a0.nnue"
        private const val FULL_HASH = "1a298aa575a085434d29027978dc36867fe9c5bcea9376654b7a8eba1e52dfc2"

        private fun networkFile(context: Context, cancelled: AtomicBoolean): File {
            val dir = File(context.filesDir, "stockfish").apply { mkdirs() }
            val out = File(dir, FULL_NETWORK)
            fun valid(file: File): Boolean {
                if (!file.isFile || file.length() != 98511183L) return false
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) { if (cancelled.get()) return false; val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
                }
                return digest.digest().joinToString("") { "%02x".format(it) } == FULL_HASH
            }
            if (valid(out)) return out
            check(!cancelled.get())
            val part = File(dir, "$FULL_NETWORK.part")
            try {
                context.assets.open("stockfish/$FULL_NETWORK").use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) { check(!cancelled.get()); val n = input.read(buffer); if (n < 0) break; output.write(buffer, 0, n) }
                    }
                }
                check(valid(part)) { "Stockfish full network checksum mismatch" }
                if (out.exists()) check(out.delete())
                check(part.renameTo(out)) { "Could not install Stockfish network" }
                return out
            } finally { part.delete() }
        }
    }

    fun close() { executor.execute { session?.shutdown(); session = null } }

    fun searchStream(pos: ChessPosition, profile: EngineProfile, history: List<ChessPosition>): Flow<UciStreamSnapshot> = channelFlow {
        val cancelled = AtomicBoolean(false)
        val active = AtomicReference<Session?>(null)
        executor.execute {
            try {
                val app = context?.applicationContext ?: return@execute
                if (!StockfishNative.available || cancelled.get()) return@execute
                val lite = StockfishProfiles.isLite(profile)
                if (session?.lite != lite) { session?.shutdown(); session = null }
                var current = session
                if (current == null || !current.isAlive()) {
                    current?.shutdown()
                    val network = if (lite) null else networkFile(app, cancelled)
                    if (cancelled.get()) return@execute
                    current = Session(lite)
                    session = current
                    current.start(network)
                }
                if (cancelled.get()) return@execute
                val engine = current
                engine.send("setoption name Threads value ${profile.threads.coerceIn(1, 16)}")
                engine.send("setoption name Hash value ${profile.hashMb.coerceIn(8, 512)}")
                engine.send("setoption name MultiPV value ${profile.multiPv.coerceIn(1, 5)}")
                engine.send("setoption name Skill Level value ${profile.skillLevel.coerceIn(0, 20)}")
                engine.send("setoption name UCI_LimitStrength value ${profile.limitStrength}")
                if (profile.limitStrength) engine.send("setoption name UCI_Elo value ${profile.uciElo.coerceIn(1320, 3190)}")
                engine.send("setoption name UCI_Chess960 value ${pos.variant == ChessVariant.CHESS960}")
                engine.send("isready")
                engine.await("readyok", 90_000)
                if (cancelled.get()) return@execute
                val position = UciPositionHistory.from(pos, history)
                engine.send("position fen ${position.rootFen}" + if (position.moves.isEmpty()) "" else " moves ${position.moves.joinToString(" ")}")
                val legal = ChessBoardEngine.generateLegalMoves(pos)
                val tracker = UciPvTracker(minOf(profile.multiPv.coerceIn(1, 5), legal.size))
                var lastDepth = 0
                var lastEmitMs = 0L
                synchronized(active) {
                    if (cancelled.get()) return@execute
                    active.set(engine)
                    engine.send(UciSearchSettings.goCommand(profile.depth, profile.moveTimeMs))
                }
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(40)
                while (System.nanoTime() < deadline) {
                    val line = engine.poll(200) ?: continue
                    if (line == Session.EOF) error("Stockfish engine stopped")
                    if (line.startsWith("bestmove ")) {
                        active.compareAndSet(engine, null)
                        if (!cancelled.get()) {
                            val best = line.split(' ').getOrNull(1)
                            tracker.snapshot(best)?.let { trySend(it) }
                        }
                        return@execute
                    }
                    if (!cancelled.get() && !line.contains(" lowerbound") && !line.contains(" upperbound")) {
                        val parsed = PersistentUciWsClient.parseUciInfoLine(line, pos, StockfishProfiles.name(profile), legal)
                        if (parsed != null && tracker.accept(line, parsed)) tracker.snapshot()?.let { snapshot ->
                            val now = System.nanoTime() / 1_000_000
                            if (snapshot.depth > lastDepth || now - lastEmitMs >= 90) {
                                lastDepth = snapshot.depth; lastEmitMs = now; trySend(snapshot)
                            }
                        }
                    }
                }
                error("Stockfish search timed out")
            } catch (_: Exception) {
                session?.shutdown(); session = null
            } catch (_: LinkageError) {
                session?.shutdown(); session = null
            } finally {
                active.set(null)
                close()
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
        fun shutdown() {
            runCatching { send("stop"); send("quit") }
            engineThread?.join(5000)
            readerThread?.join(5000)
        }
    }
}
