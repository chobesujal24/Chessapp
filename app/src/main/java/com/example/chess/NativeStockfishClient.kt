package com.example.chess

import android.os.Build
import fr.axl_lvy.stockfish_multiplatform.StockfishEngine
import fr.axl_lvy.stockfish_multiplatform.getStockfish
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

/** The upstream JNI library has one process-wide engine. Serialize whole searches, not just UCI commands. */
internal class NativeStockfishClient {
    companion object {
        private val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "stockfish-search").apply { isDaemon = true }
        }
    }

    suspend fun search(pos: ChessPosition, profile: EngineProfile, history: List<ChessPosition>): UciStreamSnapshot? {
        if (Build.VERSION.SDK_INT < 26) return null
        return suspendCancellableCoroutine { continuation ->
            val active = AtomicReference<StockfishEngine?>(null)
            continuation.invokeOnCancellation { runCatching { active.get()?.stop() } }
            executor.execute {
                if (!continuation.isActive) return@execute
                val snapshot = try {
                    runBlocking {
                        val engine = getStockfish()
                        if (!continuation.isActive) return@runBlocking null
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
                        if (!continuation.isActive) return@runBlocking null
                        val result = engine.search(depth = profile.depth.coerceIn(1, 30), moveTime = profile.moveTimeMs.coerceIn(150, 15_000).toLong())
                        val latest = linkedMapOf<Int, ParsedUciInfo>()
                        for (info in result.info) {
                            // Bounds are not exact scores and may precede final MultiPV results.
                            if (info.bound != null) continue
                            val parsed = PersistentUciWsClient.parseUciInfoLine(info.raw, pos, "Stockfish 18 (local)") ?: continue
                            latest[parsed.rank] = parsed
                        }
                        val lines = latest.values.sortedBy { it.rank }
                        // Never claim an unrelated PV is the engine's final best move.
                        val first = lines.firstOrNull() ?: return@runBlocking null
                        if (!first.pvLine.movesUci.firstOrNull().equals(result.bestMove, ignoreCase = true)) return@runBlocking null
                        UciStreamSnapshot(first.depth, lines.maxOf { it.nodes }, lines.map { it.pvLine }, true)
                    }
                } catch (_: Exception) {
                    null
                } catch (_: LinkageError) {
                    null
                } finally {
                    active.set(null)
                }
                if (continuation.isActive) continuation.resume(snapshot)
            }
        }
    }
}
