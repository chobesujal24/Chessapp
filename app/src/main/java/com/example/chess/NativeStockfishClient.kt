package com.example.chess

import android.os.Build
import fr.axl_lvy.stockfish_multiplatform.StockfishEngine
import fr.axl_lvy.stockfish_multiplatform.getStockfish
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** The upstream JNI engine is process-wide. Serialize complete searches and stop on cancellation. */
internal class NativeStockfishClient {
    companion object {
        private val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "stockfish-search").apply { isDaemon = true }
        }
    }

    fun searchStream(pos: ChessPosition, profile: EngineProfile, history: List<ChessPosition>): Flow<UciStreamSnapshot> = channelFlow {
        if (Build.VERSION.SDK_INT < 26) return@channelFlow
        val active = AtomicReference<StockfishEngine?>(null)
        val cancelled = AtomicBoolean(false)
        executor.execute {
            if (cancelled.get()) return@execute
            try {
                runBlocking {
                    val engine = getStockfish()
                    if (cancelled.get()) return@runBlocking
                    engine.setOption("Threads", profile.threads.coerceIn(1, 16).toString())
                    engine.setOption("Hash", profile.hashMb.coerceIn(8, 1024).toString())
                    engine.setOption("MultiPV", profile.multiPv.coerceIn(1, 5).toString())
                    engine.setOption("Skill Level", profile.skillLevel.coerceIn(0, 20).toString())
                    engine.setOption("UCI_LimitStrength", profile.limitStrength.toString())
                    if (profile.limitStrength) engine.setOption("UCI_Elo", profile.uciElo.coerceIn(1320, 3190).toString())
                    engine.setOption("UCI_Chess960", (pos.variant == ChessVariant.CHESS960).toString())
                    val position = UciPositionHistory.from(pos, history)
                    engine.setPosition(position.rootFen, position.moves)
                    active.set(engine)
                    if (cancelled.get()) { active.set(null); return@runBlocking }
                    val legal = ChessBoardEngine.generateLegalMoves(pos)
                    val tracker = UciPvTracker(minOf(profile.multiPv.coerceIn(1, 5), legal.size))
                    var lastDepth = 0
                    var lastEmitMs = 0L
                    val result = engine.search(
                        depth = UciSearchSettings.depthLimit(profile.depth),
                        moveTime = profile.moveTimeMs.coerceIn(150, 15_000).toLong(),
                        onInfo = { info ->
                            if (!cancelled.get() && info.bound == null) {
                                val parsed = PersistentUciWsClient.parseUciInfoLine(info.raw, pos, "Stockfish 18 (local)", legal)
                                if (parsed != null && tracker.accept(info.raw, parsed)) {
                                    tracker.snapshot()?.let { snapshot ->
                                        val now = System.nanoTime() / 1_000_000
                                        if (snapshot.depth > lastDepth || now - lastEmitMs >= 90) {
                                            lastDepth = snapshot.depth
                                            lastEmitMs = now
                                            trySend(snapshot)
                                        }
                                    }
                                }
                            }
                        }
                    )
                    if (!cancelled.get()) tracker.snapshot(result.bestMove)?.let { send(it) }
                }
            } catch (_: Exception) {
                // Coordinator falls back to another supported engine.
            } catch (_: LinkageError) {
                // JNI is unavailable on this ABI.
            } finally {
                active.set(null)
                close()
            }
        }
        awaitClose {
            cancelled.set(true)
            runCatching { active.getAndSet(null)?.stop() }
        }
    }
}
