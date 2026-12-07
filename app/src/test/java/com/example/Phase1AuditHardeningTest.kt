package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.chess.ChessBoardEngine
import com.example.chess.ChessVariant
import com.example.chess.EngineEvaluation
import com.example.chess.EngineKind
import com.example.chess.EngineProfile
import com.example.chess.HintFilters
import com.example.chess.OpeningExplorer
import com.example.chess.PersistentUciWsClient
import com.example.chess.PieceColor
import com.example.chess.PolyglotOpeningBook
import com.example.chess.PvLine
import com.example.chess.UciWsWireFormat
import com.example.coach.CoachIntelligence
import com.example.data.AcasPreferencesStore
import com.example.live.LiveChessSite
import com.example.live.LiveOriginPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class Phase1AuditHardeningTest {

    // -------------------------------------------------------------------------
    // #6 LiveOriginPolicy: strict HTTPS origin allowlist & ad-shield boundaries
    // -------------------------------------------------------------------------

    @Test
    fun liveOriginPolicy_acceptsAllEightHttpsSitesAndSubdomains() {
        val allowed = listOf(
            "https://lichess.org/",
            "https://www.chess.com/play/online?ref=nav|1",
            "https://pychess.org/play",
            "https://playstrategy.org/abc12345/white",
            "https://chesstempo.com/chess-tactics/",
            "https://old.chesstempo.com/play-chess-online/",
            "https://www.chess.org/",
            "https://papergames.io/en/chess",
            "https://www.chess.net/play"
        )
        allowed.forEach { url ->
            assertTrue("Expected trusted URL: $url", LiveOriginPolicy.isTrustedBridgeUrl(url))
        }
        LiveChessSite.entries.forEach { site ->
            assertTrue("playUrl rejected for ${site.id}", LiveOriginPolicy.isTrustedBridgeUrl(site.playUrl))
            assertTrue("botPracticeUrl rejected for ${site.id}", LiveOriginPolicy.isTrustedBridgeUrl(site.botPracticeUrl))
        }
    }

    @Test
    fun liveOriginPolicy_rejectsSpoofedHostsHttpSchemesOauthAndCdns() {
        val rejected = listOf(
            "",
            "http://lichess.org/",
            "http://www.chess.com/play",
            "https://evilchess.com/play",
            "https://chess.com.attacker.example/play",
            "https://mylichess.org/game",
            "https://chess.com@evil.example/play",
            "https://user:pass@lichess.org/",
            "https://accounts.google.com/o/oauth2/v2/auth",
            "https://appleid.apple.com/auth/authorize",
            "https://lichess1.org/assets/compiled/app.js",
            "https://www.chesscomfiles.com/bundles/app/js/board.js",
            "file:///android_asset/index.html",
            "javascript:alert(1)",
            "data:text/html,<h1>hi</h1>",
            "about:blank"
        )
        rejected.forEach { url ->
            assertFalse("Expected untrusted URL: $url", LiveOriginPolicy.isTrustedBridgeUrl(url))
        }
    }

    @Test
    fun liveOriginPolicy_navigationSchemeAndAdShieldBoundaries() {
        assertTrue(LiveOriginPolicy.isAllowedNavigationUrl("https://accounts.google.com/signin"))
        assertTrue(LiveOriginPolicy.isAllowedNavigationUrl("http://example.com"))
        assertFalse(LiveOriginPolicy.isAllowedNavigationUrl("file:///etc/hosts"))
        assertFalse(LiveOriginPolicy.isAllowedNavigationUrl("javascript:void(0)"))
        assertFalse(LiveOriginPolicy.isAllowedNavigationUrl("content://com.example.provider/secret"))

        assertTrue(LiveOriginPolicy.isBlockedHeavyAsset("https://securepubads.g.doubleclick.net/tag/js/gpt.js", false))
        assertTrue(LiveOriginPolicy.isBlockedHeavyAsset("https://cdn.prebid.example/bundle.js", false))
        assertFalse(LiveOriginPolicy.isBlockedHeavyAsset("https://playstrategy.org/assets/board.js", true))
        assertFalse(LiveOriginPolicy.isBlockedHeavyAsset("https://chesstempo.com/js/ct-board.js", true))
        assertFalse(LiveOriginPolicy.isBlockedHeavyAsset("https://papergames.io/static/chess.wasm", true))
        assertFalse(LiveOriginPolicy.isBlockedHeavyAsset("https://lichess.org/@/prebidfan", true))
        assertFalse(LiveOriginPolicy.isBlockedHeavyAsset("https://www.chess.com/uploads/v1/news/hero.jpg", false))
        assertTrue(LiveOriginPolicy.isBlockedHeavyAsset("https://www.chess.com/uploads/v1/news/hero.jpg", true))
        assertFalse(LiveOriginPolicy.isBlockedHeavyAsset("https://evilchess.com/uploads/v1/news/hero.jpg", true))
    }

    @Test
    fun liveOriginPolicy_extractLiveGameKeyNormalizesPerspectiveAndQuery() {
        assertEquals(
            "lichess.org:/abcd1234",
            LiveOriginPolicy.extractLiveGameKey("https://lichess.org/abcd1234/white?foo=bar#12")
        )
        assertEquals(
            "lichess.org:/abcd1234",
            LiveOriginPolicy.extractLiveGameKey("https://lichess.org/abcd1234/black")
        )
        assertEquals(
            "playstrategy.org:/xyz98765",
            LiveOriginPolicy.extractLiveGameKey("https://playstrategy.org/xyz98765/black/")
        )
        assertEquals(
            "pychess.org:/match42",
            LiveOriginPolicy.extractLiveGameKey("https://pychess.org/match42/white")
        )
        assertNull(LiveOriginPolicy.extractLiveGameKey("https://accounts.google.com/signin"))
    }

    // -------------------------------------------------------------------------
    // #2 & #3 HintFilters: delay reveal & safe flipSideToMoveSafely
    // -------------------------------------------------------------------------

    @Test
    fun hintFilters_delayPendingSuppressesRevealUntilCleared() {
        val start = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
        val eval = EngineEvaluation(
            fen = start.toFen(),
            variant = ChessVariant.STANDARD,
            depth = 12,
            nodesEvaluated = 5_000,
            scoreCpWhite = 35,
            pvLines = listOf(
                PvLine(
                    rank = 1,
                    scoreCp = 35,
                    movesUci = listOf("e2e4"),
                    movesSan = listOf("e4"),
                    bestMoveSpoken = "e4",
                    pvSpoken = listOf("e4")
                )
            )
        )
        assertNull(
            HintFilters.filterForDisplay(
                evaluation = eval,
                sideToMove = PieceColor.WHITE,
                playerColor = PieceColor.WHITE,
                onlyOwnTurn = true,
                movesOnDemand = false,
                selectedSquare = null,
                concealed = false,
                delayPending = true
            )
        )
        assertNotNull(
            HintFilters.filterForDisplay(
                evaluation = eval,
                sideToMove = PieceColor.WHITE,
                playerColor = PieceColor.WHITE,
                onlyOwnTurn = true,
                movesOnDemand = false,
                selectedSquare = null,
                concealed = false,
                delayPending = false
            )
        )
    }

    @Test
    fun flipSideToMoveSafely_guardsCheckedKingAndPreservesLegalPositions() {
        val start = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
        val flipped = HintFilters.flipSideToMoveSafely(start)
        assertNotNull(flipped)
        assertEquals(start.sideToMove.opposite(), flipped!!.sideToMove)

        // White king on e1 is in check from Black rook on e8 — flipping to Black creates illegal position
        val inCheck = ChessBoardEngine.fromFen("4r2k/8/8/8/8/8/8/4K3 w - - 0 1", ChessVariant.STANDARD)
        assertNull(HintFilters.flipSideToMoveSafely(inCheck))

        // Antichess allows kings to be captured, so check guard does not block flipping
        val anti = ChessBoardEngine.fromFen("4r2k/8/8/8/8/8/8/4K3 w - - 0 1", ChessVariant.ANTICHESS)
        assertNotNull(HintFilters.flipSideToMoveSafely(anti))
    }

    // -------------------------------------------------------------------------
    // #8 Polyglot spec edge cases (.bin promo/pinned-EP/Chess960 + .epd BOM/EP/quotes)
    // -------------------------------------------------------------------------

    @Test
    fun polyglot_pinnedPawnEnPassantAndInvalidEpValidation() {
        // White pawn on e5 is horizontally pinned to White king on a5 by Black rook on h5.
        // Canonical Polyglot spec includes EP Zobrist key based on pseudo-legal adjacency.
        val pinnedWithEp = ChessBoardEngine.fromFen("4k3/8/8/K2pP2r/8/8/8/8 w - d6 0 1", ChessVariant.STANDARD)
        val pinnedNoEp = ChessBoardEngine.fromFen("4k3/8/8/K2pP2r/8/8/8/8 w - - 0 1", ChessVariant.STANDARD)
        assertTrue(PolyglotOpeningBook.hasPseudoLegalEnPassant(pinnedWithEp))
        assertTrue(PolyglotOpeningBook.zobristHash(pinnedWithEp) != PolyglotOpeningBook.zobristHash(pinnedNoEp))

        // Bogus EP square without opposing pushed pawn on d5 must NOT hash EP key
        val missingPushed = ChessBoardEngine.fromFen("4k3/8/8/K3P3/8/8/8/8 w - d6 0 1", ChessVariant.STANDARD)
        val missingPushedNoEp = ChessBoardEngine.fromFen("4k3/8/8/K3P3/8/8/8/8 w - - 0 1", ChessVariant.STANDARD)
        assertFalse(PolyglotOpeningBook.hasPseudoLegalEnPassant(missingPushed))
        assertEquals(
            PolyglotOpeningBook.zobristHash(missingPushedNoEp),
            PolyglotOpeningBook.zobristHash(missingPushed)
        )
    }

    @Test
    fun polyglot_decodeMoveRejectsCorruptPromotionsAndHandlesChess960Castling() {
        val stdPos = ChessBoardEngine.fromFen("4k3/4P3/8/8/8/8/8/4K2R w K - 0 1", ChessVariant.STANDARD)
        fun encode(ff: Int, fr: Int, tf: Int, tr: Int, promo: Int): Int =
            tf or (tr shl 3) or (ff shl 6) or (fr shl 9) or (promo shl 12)

        assertEquals("e7e8n", PolyglotOpeningBook.decodePolyglotMove(encode(4, 6, 4, 7, 1), stdPos))
        assertEquals("e7e8b", PolyglotOpeningBook.decodePolyglotMove(encode(4, 6, 4, 7, 2), stdPos))
        assertEquals("e7e8r", PolyglotOpeningBook.decodePolyglotMove(encode(4, 6, 4, 7, 3), stdPos))
        assertEquals("e7e8q", PolyglotOpeningBook.decodePolyglotMove(encode(4, 6, 4, 7, 4), stdPos))
        assertEquals("", PolyglotOpeningBook.decodePolyglotMove(encode(4, 6, 4, 7, 5), stdPos))
        assertEquals("", PolyglotOpeningBook.decodePolyglotMove(encode(4, 6, 4, 7, 7), stdPos))

        assertEquals("e1g1", PolyglotOpeningBook.decodePolyglotMove(encode(4, 0, 7, 0, 0), stdPos))
        val pos960 = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/4K2R w K - 0 1", ChessVariant.CHESS960)
        assertEquals("e1h1", PolyglotOpeningBook.decodePolyglotMove(encode(4, 0, 7, 0, 0), pos960))

        assertTrue(PolyglotOpeningBook.fromBinBytes("bad.bin", ByteArray(15)).isFailure)
    }

    @Test
    fun polyglot_epdHandlesBomQuotedSemicolonsAndNonCapturableEpFallback() {
        val epd = "\uFEFFrnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - bm c5; c0 \"Sicilian; bm h5\";\n"
        val book = PolyglotOpeningBook.fromEpdText("repertoire.epd", epd).getOrThrow()
        val afterE4 = ChessBoardEngine.fromFen(
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1",
            ChessVariant.STANDARD
        )
        val moves = book.lookup(afterE4)
        assertEquals(listOf("c7c5"), moves.map { it.uci })
        assertEquals("Sicilian; bm h5", moves.first().annotation)
    }

    // -------------------------------------------------------------------------
    // #9 OpeningExplorer middlegame guard & transposition retention
    // -------------------------------------------------------------------------

    @Test
    fun openingExplorer_doesNotLabelMiddlegameAsStartingPosition() {
        val start = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
        val startRec = OpeningExplorer.recognize(emptyList(), start)
        assertNotNull(startRec)
        assertEquals("A00", startRec!!.eco)
        assertEquals("Starting Position", startRec.name)

        val mid = ChessBoardEngine.fromFen(
            "2r2rk1/1p1q1ppp/p2pbn2/4p3/4P3/1NN1BP2/PPP1Q1PP/2KR3R w - - 0 14",
            ChessVariant.STANDARD
        )
        val midRec = OpeningExplorer.recognize(emptyList(), mid)
        assertNotNull(midRec)
        assertEquals("—", midRec!!.eco)
        assertEquals("Custom / Middlegame", midRec.name)

        // Transposition from 1. c4 e6 2. d4 d5 matches Queen's Gambit Declined even with empty move list
        val qgd = ChessBoardEngine.fromFen(
            "rnbqkbnr/ppp2ppp/4p3/3p4/2PP4/8/PP2PPPP/RNBQKBNR w KQkq - 0 3",
            ChessVariant.STANDARD
        )
        val qgdRec = OpeningExplorer.recognize(emptyList(), qgd)
        assertNotNull(qgdRec)
        assertTrue("Expected non-blank ECO on QGD transposition, got ${qgdRec!!.eco}", qgdRec.eco != "—")
    }

    // -------------------------------------------------------------------------
    // #10 CoachIntelligence redaction & fact-checking hardening
    // -------------------------------------------------------------------------

    @Test
    fun coachRedaction_masksAlternativeSanCastlingPawnAndPlainEnglishPreservingSquares() {
        val reply = "Keep an eye on the outpost on e5 and the pin on d6. " +
            "Consider O-O-O or O-O, or try Bb5, Qxh7+, exd5, e8=Q#, 1. d4, 1... c5, play e4, or knight to f3 (g1f3)."
        val redacted = CoachIntelligence.redactExactMoves(reply, bestMoveSan = "O-O", bestMoveUci = "e1g1")
        assertTrue(redacted.contains("outpost on e5"))
        assertTrue(redacted.contains("pin on d6"))
        assertTrue(redacted.contains("[best move hidden]"))
        assertFalse(redacted.contains("O-O-O"))
        assertFalse(redacted.contains("O-O"))
        assertFalse(redacted.contains("Bb5"))
        assertFalse(redacted.contains("Qxh7"))
        assertFalse(redacted.contains("exd5"))
        assertFalse(redacted.contains("e8=Q"))
        assertFalse(redacted.contains("1. d4"))
        assertFalse(redacted.contains("1... c5"))
        assertFalse(redacted.contains("play e4"))
        assertFalse(redacted.contains("knight to f3"))
        assertFalse(redacted.contains("g1f3"))
    }

    @Test
    fun coachFactCheck_catchesIllegalCheckMatePromotionsCastlingUciAndMateInversions() {
        val start = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
        val note1 = CoachIntelligence.factCheckCoachReply("Play Qh8+ immediately or try 0-0.", start, null)
        assertNotNull(note1)
        assertTrue(note1!!.contains("Qh8+"))
        assertTrue(note1.contains("0-0"))

        val noteUci = CoachIntelligence.factCheckCoachReply("Recommend e2e8 right away.", start, null)
        assertNotNull(noteUci)
        assertTrue(noteUci!!.contains("e2e8"))

        val promoPos = ChessBoardEngine.fromFen("7k/4P3/8/8/8/8/8/4K3 w - - 0 1", ChessVariant.STANDARD)
        assertNull(CoachIntelligence.factCheckCoachReply("Play e8=Q+ to win.", promoPos, null))

        val blackMateEval = EngineEvaluation(
            fen = start.toFen(),
            variant = ChessVariant.STANDARD,
            depth = 14,
            nodesEvaluated = 10_000,
            scoreCpWhite = -10_000,
            mateIn = -2,
            pvLines = listOf(
                PvLine(
                    rank = 1,
                    scoreCp = -10_000,
                    mateIn = -2,
                    movesUci = emptyList(),
                    movesSan = emptyList(),
                    bestMoveSpoken = "",
                    pvSpoken = emptyList()
                )
            )
        )
        val mateWarn = CoachIntelligence.factCheckCoachReply(
            "White has forced mate in 2 here!",
            start,
            blackMateEval
        )
        assertNotNull(mateWarn)
        assertTrue(mateWarn!!.contains("Black has the forced mate"))

        val terminalBlackMate = blackMateEval.copy(mateIn = 0, scoreCpWhite = -10_000)
        val winWarn = CoachIntelligence.factCheckCoachReply(
            "White is completely winning here.",
            start,
            terminalBlackMate
        )
        assertNotNull(winWarn)
        assertTrue(winWarn!!.contains("Black is ahead"))
    }

    // -------------------------------------------------------------------------
    // #7 PersistentUciWsClient outbound framing, JSON NULL safety, option parsing
    // -------------------------------------------------------------------------

    @Test
    fun persistentUciWs_wireFormatUnwrapAndOptionParsing() {
        assertEquals("uci", PersistentUciWsClient.formatOutboundCommand("uci", UciWsWireFormat.RAW_UCI))
        val wrapped = PersistentUciWsClient.formatOutboundCommand("go depth 12", UciWsWireFormat.JSON_ENVELOPE)
        assertEquals(listOf("go depth 12"), PersistentUciWsClient.unwrapIncomingUciLines(wrapped))

        // JSON null fields must NOT coerce to literal string "null"
        val nullFrame = """{"data":null,"uci":null,"line":"readyok"}"""
        assertEquals(listOf("readyok"), PersistentUciWsClient.unwrapIncomingUciLines(nullFrame))

        val arrayFrame = """{"lines":["id name SF","uciok"]}"""
        assertEquals(listOf("id name SF", "uciok"), PersistentUciWsClient.unwrapIncomingUciLines(arrayFrame))

        val combo = PersistentUciWsClient.parseUciOptionLine(
            "option name UCI_Variant type combo default chess var chess var crazyhouse var atomic"
        )
        assertNotNull(combo)
        assertEquals("UCI_Variant", combo!!.name)
        assertEquals("combo", combo.type)
        assertEquals("chess", combo.defaultValue)
        assertEquals(listOf("chess", "crazyhouse", "atomic"), combo.vars)

        val spin = PersistentUciWsClient.parseUciOptionLine(
            "option name MultiPV type spin default 1 min 1 max 500"
        )
        assertNotNull(spin)
        assertEquals(1L, spin!!.min)
        assertEquals(500L, spin.max)

        val strOpt = PersistentUciWsClient.parseUciOptionLine(
            "option name SyzygyPath type string default <empty>"
        )
        assertNotNull(strOpt)
        assertEquals("", strOpt!!.defaultValue)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = AcasPreferencesStore(context)
        val profile = EngineProfile(
            id = "ext_1",
            name = "Remote SF",
            kind = EngineKind.EXTERNAL_WS,
            wsUrl = "wss://engine.example/uci",
            wsWireFormat = UciWsWireFormat.JSON_ENVELOPE
        )
        val parsed = store.parseEngineProfiles(store.serializeEngineProfiles(listOf(profile)))
        assertEquals(UciWsWireFormat.JSON_ENVELOPE, parsed.single { it.id == "ext_1" }.wsWireFormat)

        val legacy = store.parseEngineProfiles(
            """[{"id":"old","name":"Old","kind":"EXTERNAL_WS","wsUrl":"wss://a.example"}]"""
        )
        assertEquals(UciWsWireFormat.RAW_UCI, legacy.single { it.id == "old" }.wsWireFormat)
    }
}
