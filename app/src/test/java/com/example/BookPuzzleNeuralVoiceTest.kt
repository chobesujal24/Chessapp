package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.chess.ChessBoardEngine
import com.example.chess.ChessVariant
import com.example.chess.EngineEvaluation
import com.example.chess.GameReviewAnalyzer
import com.example.chess.GameReviewSpeedPreset
import com.example.chess.GameTermination
import com.example.chess.MoveQuality
import com.example.chess.OfflinePuzzleBank
import com.example.chess.OfflinePuzzleDifficulty
import com.example.chess.OfflinePuzzleTheme
import com.example.chess.OpeningExplorer
import com.example.chess.PgnParser
import com.example.chess.PolyglotOpeningBook
import com.example.chess.PvLine
import com.example.chess.TacticalPuzzleClient
import com.example.coach.EmbeddedNeuralVoice
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class BookPuzzleNeuralVoiceTest {

    private fun appContext(): Context = ApplicationProvider.getApplicationContext()

    // =========================================================================
    // 1. Chess.com-style Book Moves & Expanded CC0 ECO Opening Book
    // =========================================================================

    @Test
    fun bundledEcoBook_loadsThousandsOfLinesWithDeepMainlinesAndIrregularExclusions() {
        assertTrue(
            "OpeningExplorer.ensureBundledLoaded failed: ${OpeningExplorer.lastLoadError}",
            OpeningExplorer.ensureBundledLoaded(appContext())
        )
        assertTrue(
            "Expected >= 3,500 bundled ECO openings, got ${OpeningExplorer.totalEntryCount}",
            OpeningExplorer.totalEntryCount >= 3500
        )
        assertTrue(
            "Expected >= 5,000 indexed book prefixes, got ${OpeningExplorer.bookPrefixCount}",
            OpeningExplorer.bookPrefixCount >= 5000
        )

        // Deep classic mainlines should all be recognized as book theory:
        val najdorf = listOf("e2e4", "c7c5", "g1f3", "d7d6", "d2d4", "c5d4", "f3d4", "g8f6", "b1c3", "a7a6")
        assertTrue(OpeningExplorer.isKnownBookPrefix(najdorf))

        val ruyMorphy = listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6", "b5a4", "g8f6", "e1g1", "f8e7")
        assertTrue(OpeningExplorer.isKnownBookPrefix(ruyMorphy))

        val london = listOf("d2d4", "d7d5", "c1f4", "g8f6", "e2e3", "c7c5")
        assertTrue(OpeningExplorer.isKnownBookPrefix(london))

        val caroAdvance = listOf("e2e4", "c7c6", "d2d4", "d7d5", "e4e5", "c8f5")
        assertTrue(OpeningExplorer.isKnownBookPrefix(caroAdvance))

        // Irregular / joke lines are NOT awarded Book badges, preserving Chess.com & regression rules:
        assertFalse(OpeningExplorer.isKnownBookPrefix(listOf("a2a3")))
        assertFalse(OpeningExplorer.isKnownBookPrefix(listOf("e2e4", "e7e5", "a2a3")))
        assertFalse(OpeningExplorer.isKnownBookPrefix(listOf("e2e4", "e7e5", "e1e2")))
        assertFalse(OpeningExplorer.isKnownBookPrefix(listOf("g2g4")))
        assertFalse(OpeningExplorer.isKnownBookPrefix(listOf("f2f3")))

        // Yet irregular openings ARE still recognized by name for metadata display!
        val bongcloudGame = PgnParser.parseSanMoveList(listOf("e4", "e5", "Ke2"))!!
        val rec = OpeningExplorer.recognize(
            bongcloudGame.plies.map { it.uci },
            bongcloudGame.positions.last()
        )
        assertNotNull(rec)
        assertTrue("Expected named recognition for 1.e4 e5 2.Ke2, got ${rec!!.name}", rec.name != "Custom / Middlegame")
    }

    @Test
    fun bookContinuation_handlesTranspositionsCustomPolyglotAndStopsAfterExit() {
        assertTrue(
            "OpeningExplorer.ensureBundledLoaded failed: ${OpeningExplorer.lastLoadError}",
            OpeningExplorer.ensureBundledLoaded(appContext())
        )

        // QGD via 1. d4 e6 2. c4 d5 transposition
        val qgdTrans = PgnParser.parseSanMoveList(listOf("d4", "e6", "c4", "d5", "Nc3", "Nf6"))!!
        val bookFlags = GameReviewAnalyzer.computeContinuousBookPositions(qgdTrans)
        for (i in 1..6) {
            assertTrue("Expected ply $i of transposed QGD to be book", bookFlags[i])
        }

        // Exiting theory on ply 3 (2. a3) prevents later moves from getting Book badges:
        val exited = PgnParser.parseSanMoveList(listOf("e4", "e5", "a3", "Nc6", "Nf3"))!!
        val exitedFlags = GameReviewAnalyzer.computeContinuousBookPositions(exited)
        assertTrue(exitedFlags[1])
        assertTrue(exitedFlags[2])
        assertFalse(exitedFlags[3])
        assertFalse(exitedFlags[4])
        assertFalse(exitedFlags[5])

        // Optional user-loaded Polyglot book extends book recognition:
        val start = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
        val afterE4 = ChessBoardEngine.applyMove(start, exited.plies[0].move)!!
        val afterE5 = ChessBoardEngine.applyMove(afterE4, exited.plies[1].move)!!
        val key = PolyglotOpeningBook.zobristHash(afterE5)
        // Encode a2a3 (file 0 rank 1 -> file 0 rank 2)
        val bytes = PolyglotOpeningBook.encodeRecord(key, 0, 1, 0, 2, weight = 100)
        val customBook = PolyglotOpeningBook.fromBinBytes("custom.bin", bytes).getOrThrow()
        val withCustom = GameReviewAnalyzer.computeContinuousBookPositions(exited, customBook)
        assertTrue("Custom Polyglot book should qualify 2.a3 as book", withCustom[3])
    }

    @Test
    fun gameReview_classifiesDeepBookMovesGambitsAndPopulatesOpeningMetadata() = runBlocking {
        assertTrue(
            "OpeningExplorer.ensureBundledLoaded failed: ${OpeningExplorer.lastLoadError}",
            OpeningExplorer.ensureBundledLoaded(appContext())
        )
        val game = PgnParser.parseSanMoveList(
            listOf("e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5", "b4", "Bxb4", "c3", "Ba5", "h4")
        )!!
        val result = GameReviewAnalyzer.analyzeGameWithEvaluator(
            game = game,
            sessionId = 4242L,
            preset = GameReviewSpeedPreset.FAST,
            skipForcedMoves = false,
            resumeFrom = emptyList(),
            onProgress = {}
        ) { pos, history ->
            val plyIdx = history.size
            // On 4.b4 (plyIdx == 6), mock engine preferring 4.c3 and dropping eval +25 -> -50cp
            // (~0.069 EPL, which is <= BOOK_MAX_EPL 0.08 so mainline gambits still get Book badges).
            val nextUci = if (plyIdx == 6) "c2c3" else (game.plies.getOrNull(plyIdx)?.uci ?: "e2e4")
            val scoreCp = if (plyIdx >= 7) -50 else 25
            val bestSan = if (plyIdx == 6) "c3" else (game.plies.getOrNull(plyIdx)?.san ?: "e4")
            EngineEvaluation(
                fen = pos.toFen(),
                variant = pos.variant,
                depth = 14,
                nodesEvaluated = 500L,
                scoreCpWhite = scoreCp,
                pvLines = listOf(
                    PvLine(
                        rank = 1,
                        scoreCp = scoreCp,
                        mateIn = null,
                        movesUci = listOf(nextUci),
                        movesSan = listOf(bestSan),
                        bestMoveSpoken = bestSan,
                        pvSpoken = listOf(bestSan),
                        sourceEngine = "MockSF"
                    )
                ),
                activeEngineNames = listOf("MockSF")
            )
        }

        // First 10 plies are Evans Gambit mainline theory -> BOOK badges
        for (i in 0 until 10) {
            assertEquals(
                "Expected ply ${i + 1} (${game.plies[i].san}) to be BOOK",
                MoveQuality.BOOK,
                result.reviewedMoves[i].quality
            )
        }
        assertTrue(result.reviewedMoves[6].coachExplanation.contains("Evans", ignoreCase = true))
        assertEquals(5, result.whiteCounts[MoveQuality.BOOK])
        assertEquals(5, result.blackCounts[MoveQuality.BOOK])
        assertTrue("Expected auto-detected ECO code, got '${result.eco}'", result.eco.startsWith("C5"))
        assertTrue("Expected auto-detected opening name, got '${result.openingName}'", result.openingName.contains("Evans", ignoreCase = true))

        // ClassifyPly never awards BOOK when walking into forced mate!
        val blunder = GameReviewAnalyzer.classifyPly(
            isBookMove = true,
            isTopEngineMove = false,
            isSacrifice = false,
            winPctBeforeMover = 52.0,
            winPctAfterMover = 0.0,
            secondBestGapWinPct = 0.0,
            prevMoveWasOpponentBlunderOrMistake = false,
            missedForcedMate = false,
            allowedForcedMate = true
        )
        assertEquals(MoveQuality.BLUNDER, blunder)
    }

    // =========================================================================
    // 2. Near-Endless High-Quality Verified Offline Puzzles
    // =========================================================================

    @Test
    fun offlinePuzzleBank_loadsThousandsAndStratifiedSampleIsLegallyComplete() {
        assertTrue(
            "OfflinePuzzleBank.ensureLoaded failed: ${OfflinePuzzleBank.lastLoadError}",
            OfflinePuzzleBank.ensureLoaded(appContext())
        )
        assertTrue(
            "Expected >= 15,000 bundled offline puzzles, got ${OfflinePuzzleBank.bundledCount}",
            OfflinePuzzleBank.bundledCount >= 15_000
        )
        // Classic 12 curated entries remain untouched for backwards compatibility
        assertEquals(12, TacticalPuzzleClient.offlinePuzzlePack.size)
        assertEquals(OfflinePuzzleBank.bundledCount + 12, OfflinePuzzleBank.totalAvailableCount)

        val all = OfflinePuzzleBank.snapshotEntries()
        // Verify sorted rating invariant across entire bank
        for (i in 1 until all.size) {
            assertTrue("Offline puzzle bank must be sorted ascending by rating", all[i].rating >= all[i - 1].rating)
        }

        // Verify a 300-puzzle stratified sample spanning Elo 600..2799 with Kotlin ChessBoardEngine
        val step = (all.size / 300).coerceAtLeast(1)
        var verified = 0
        for (i in all.indices step step) {
            val entry = all[i]
            val puzzle = OfflinePuzzleBank.materialize(entry)
            assertNotNull("Failed to materialize offline puzzle ${entry.id}", puzzle)
            assertTrue(puzzle!!.setupMoveUci.length in 4..5)
            assertTrue(puzzle.solutionUci.isNotEmpty() && puzzle.solutionUci.size % 2 == 1)

            var pos = ChessBoardEngine.fromFen(puzzle.puzzleStartFen, ChessVariant.STANDARD)
            for (uci in puzzle.solutionUci) {
                val mv = ChessBoardEngine.generateLegalMoves(pos).firstOrNull { it.uci == uci }
                assertNotNull("Illegal solution move $uci in ${puzzle.id}", mv)
                pos = ChessBoardEngine.applyMoveUnchecked(pos, mv!!)
            }
            if (entry.themesSpace.split(' ').any { it == "mate" || it.startsWith("mateIn") }) {
                assertEquals(
                    "Mate puzzle ${puzzle.id} must terminate in checkmate",
                    GameTermination.CHECKMATE,
                    ChessBoardEngine.evaluateGameStatus(pos, emptyList()).termination
                )
            }
            verified++
        }
        assertTrue(verified >= 300)
    }

    @Test
    fun offlinePuzzleBank_adaptiveRatingThemesAndDeduplicationWork() {
        assertTrue(
            "OfflinePuzzleBank.ensureLoaded failed: ${OfflinePuzzleBank.lastLoadError}",
            OfflinePuzzleBank.ensureLoaded(appContext())
        )
        val rng = Random(12345)

        // Adaptive targeting picks within user's Elo neighborhood
        val adaptive = OfflinePuzzleBank.pickNextPuzzle(
            userRating = 1550,
            difficulty = OfflinePuzzleDifficulty.ADAPTIVE,
            theme = OfflinePuzzleTheme.ALL,
            random = rng
        )
        assertTrue("Expected adaptive puzzle near 1550, got ${adaptive.rating}", adaptive.rating in 1425..1675)

        // Every difficulty band & every tactical motif returns a substantial count & valid puzzle
        for (diff in OfflinePuzzleDifficulty.entries) {
            val count = OfflinePuzzleBank.countMatching(diff, OfflinePuzzleTheme.ALL)
            assertTrue("Expected >= 500 puzzles in ${diff.label}, got $count", count >= 500)
            val p = OfflinePuzzleBank.pickNextPuzzle(1500, diff, OfflinePuzzleTheme.ALL, random = rng)
            if (diff != OfflinePuzzleDifficulty.ADAPTIVE) {
                assertTrue("Puzzle ${p.rating} outside ${diff.label}", p.rating in diff.minRating..diff.maxRating)
            }
        }
        for (motif in OfflinePuzzleTheme.entries) {
            val count = OfflinePuzzleBank.countMatching(OfflinePuzzleDifficulty.ADAPTIVE, motif)
            assertTrue("Expected >= 100 puzzles for motif ${motif.label}, got $count", count >= 100)
            val p = OfflinePuzzleBank.pickNextPuzzle(1500, OfflinePuzzleDifficulty.ADAPTIVE, motif, random = rng)
            assertNotNull(p)
        }

        // Solved IDs and recent IDs are skipped without repeating
        val seen = mutableSetOf<String>()
        repeat(40) {
            val p = OfflinePuzzleBank.pickNextPuzzle(
                userRating = 1400,
                difficulty = OfflinePuzzleDifficulty.ADAPTIVE,
                theme = OfflinePuzzleTheme.FORK,
                solvedIds = seen,
                recentIds = seen,
                random = rng
            )
            assertTrue("Duplicate puzzle ${p.id} returned despite solved/recent filter", seen.add(p.id))
        }
    }

    // =========================================================================
    // 3. On-Device Neural Voice (Sherpa-ONNX Kokoro / Piper) Fixes
    // =========================================================================

    @Test
    fun neuralVoice_prepareSpeechChunksSplitsSentencesAndStripsNonBmpAndMarkdown() {
        val raw = "♟️ **GM Coach** ready! Knight to f3 controls the center — good move? Yes → castle next! 🎯"
        val chunks = EmbeddedNeuralVoice.prepareSpeechChunks(raw)
        assertEquals(3, chunks.size)
        assertEquals("GM Coach ready!", chunks[0])
        assertEquals("Knight to f3 controls the center, good move?", chunks[1])
        assertEquals("Yes to castle next!", chunks[2])
        chunks.forEach { chunk ->
            assertFalse("Surrogate/non-BMP char leaked into Sherpa input: $chunk", chunk.any { Character.isSurrogate(it) })
        }

        // Long single sentence wraps safely under maxChunkChars
        val longLine = List(40) { "development" }.joinToString(", ")
        val wrapped = EmbeddedNeuralVoice.prepareSpeechChunks(longLine, maxChunkChars = 80)
        assertTrue(wrapped.size >= 5)
        wrapped.forEach { assertTrue("Chunk exceeded maxChunkChars: ${it.length}", it.length <= 80) }

        // Empty / emoji-only text produces empty list
        assertTrue(EmbeddedNeuralVoice.prepareSpeechChunks("♟️🔥   ***").isEmpty())
    }

    @Test
    fun neuralVoice_selectOnnxModelPrefersFullPrecisionAndExtractsConcatenatedBzip2() {
        val tempDir = Files.createTempDirectory("neural-voice-test").toFile()
        try {
            val modelDir = File(tempDir, "pack").apply { mkdirs() }
            File(modelDir, "vocoder.onnx").writeBytes(byteArrayOf(1))
            File(modelDir, "model.int8.onnx").writeBytes(byteArrayOf(2))
            File(modelDir, "model.onnx").writeBytes(byteArrayOf(3))
            assertEquals("model.onnx", EmbeddedNeuralVoice.selectOnnxModel(modelDir)?.name)

            // Fallback to int8 when only int8 is present
            File(modelDir, "model.onnx").delete()
            assertEquals("model.int8.onnx", EmbeddedNeuralVoice.selectOnnxModel(modelDir)?.name)

            // Non-finite float samples become 0 PCM without throwing
            val pcm = EmbeddedNeuralVoice.floatToPcm16(floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, -2.0f, 0.5f, 2.0f))
            assertEquals(0.toShort(), pcm[0])
            assertEquals(0.toShort(), pcm[1])
            assertEquals((-Short.MAX_VALUE).toShort(), pcm[2])
            assertNotEquals(0.toShort(), pcm[3])
            assertEquals(Short.MAX_VALUE, pcm[4])

            // Concatenated multi-stream .tar.bz2 (as produced by pbzip2) extracts completely
            val tarBytes = buildUstarTar(
                listOf(
                    "kokoro-en-v0_19/tokens.txt" to "tokens-data".toByteArray(Charsets.UTF_8),
                    "kokoro-en-v0_19/espeak-ng-data/phontab" to "phontab-data".toByteArray(Charsets.UTF_8)
                )
            )
            val split = tarBytes.size / 2
            val archive = File(tempDir, "multi_stream.tar.bz2")
            archive.outputStream().use { out ->
                BZip2CompressorOutputStream(out).use { bz1 -> bz1.write(tarBytes, 0, split) }
            }
            // Append second independent bzip2 stream (mirrors pbzip2 concatenated blocks)
            java.io.FileOutputStream(archive, true).use { appendOut ->
                BZip2CompressorOutputStream(appendOut).use { bz2 ->
                    bz2.write(tarBytes, split, tarBytes.size - split)
                }
            }
            val staging = File(tempDir, "staging").apply { mkdirs() }
            val written = EmbeddedNeuralVoice.extractTarBz2Safely(archive, staging)
            assertEquals("tokens-data".length.toLong() + "phontab-data".length.toLong(), written)
            assertEquals("tokens-data", File(staging, "kokoro-en-v0_19/tokens.txt").readText())
            assertEquals("phontab-data", File(staging, "kokoro-en-v0_19/espeak-ng-data/phontab").readText())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun buildUstarTar(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((name, data) in entries) {
            val header = ByteArray(512)
            fun putAscii(offset: Int, text: String) {
                val bytes = text.toByteArray(Charsets.US_ASCII)
                System.arraycopy(bytes, 0, header, offset, bytes.size)
            }
            putAscii(0, name)
            putAscii(100, "0000644\u0000")
            putAscii(108, "0000000\u0000")
            putAscii(116, "0000000\u0000")
            putAscii(124, "%011o\u0000".format(java.util.Locale.US, data.size))
            putAscii(136, "00000000000\u0000")
            java.util.Arrays.fill(header, 148, 156, ' '.code.toByte())
            header[156] = '0'.code.toByte()
            putAscii(257, "ustar\u0000")
            putAscii(263, "00")
            var checksum = 0
            for (b in header) checksum += b.toInt() and 0xFF
            putAscii(148, "%06o\u0000 ".format(java.util.Locale.US, checksum))
            out.write(header)
            out.write(data)
            val pad = (512 - (data.size % 512)) % 512
            if (pad > 0) out.write(ByteArray(pad))
        }
        out.write(ByteArray(1024))
        return out.toByteArray()
    }
}
