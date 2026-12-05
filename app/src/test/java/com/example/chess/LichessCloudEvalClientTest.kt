package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LichessCloudEvalClientTest {
    @Test
    fun whitePerspectiveScoresArePreservedForBlackToMove() {
        val pos = ChessBoardEngine.fromFen("rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq - 0 2")
        val raw = """{"fen":"${pos.toFen()}","depth":14,"knodes":42,
            "pvs":[{"moves":"d8h4","mate":-1}]}"""
        val result = LichessCloudEvalClient.parse(raw, pos)!!
        assertEquals(42000L, result.nodes)
        assertEquals(-1, result.pvLines.single().mateIn)
        assertTrue(result.pvLines.single().scoreCp < 0)
        assertEquals(listOf("Qh4#"), result.pvLines.single().movesSan)
    }

    @Test
    fun rejectsWrongPositionAndIllegalLines() {
        val pos = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
        assertNull(LichessCloudEvalClient.parse("""{"fen":"wrong position","depth":1,"pvs":[]}""", pos))
        val invalid = """{"fen":"${pos.toFen()}","depth":1,"pvs":[{"moves":"e2e5","cp":20}]}"""
        assertNull(LichessCloudEvalClient.parse(invalid, pos))
    }
    @Test
    fun normalizesLichessKingToRookCastling() {
        val pos = ChessBoardEngine.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1")
        val raw = """{"fen":"${pos.toFen()}","depth":20,"pvs":[{"moves":"e1h1","cp":12}]}"""
        val line = LichessCloudEvalClient.parse(raw, pos)!!.pvLines.single()
        assertEquals(listOf("e1g1"), line.movesUci)
        assertEquals(listOf("O-O"), line.movesSan)
    }

}
