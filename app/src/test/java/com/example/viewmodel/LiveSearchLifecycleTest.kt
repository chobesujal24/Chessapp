package com.example.viewmodel

import com.example.chess.ChessBoardEngine
import com.example.chess.ChessVariant
import com.example.chess.EngineEvaluation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LiveSearchLifecycleTest {
    @Test fun delayedRestartUsesCurrentPositionAndRejectsDisconnectedSession() = runTest {
        var session = 1L
        var position = "A"
        val gate = CompletableDeferred<Unit>()
        val restarted = mutableListOf<String>()
        val first = launch {
            restartCurrentLiveSession(1, { gate.await(); true }, { session }, { position }, { restarted.add(it) })
        }
        runCurrent()
        position = "B"
        gate.complete(Unit)
        first.join()
        assertEquals(listOf("B"), restarted)

        val nextGate = CompletableDeferred<Unit>()
        val second = launch {
            restartCurrentLiveSession(1, { nextGate.await(); true }, { session }, { position }, { restarted.add(it) })
        }
        runCurrent()
        session = 2 // disconnected and came back, even if board/FEN is the same
        position = "A"
        nextGate.complete(Unit)
        second.join()
        assertEquals(listOf("B"), restarted)

        // A preference wait timeout must still restart the current board.
        restartCurrentLiveSession(2, { false }, { session }, { position }, { restarted.add(it) })
        assertEquals(listOf("B", "A"), restarted)
    }

    @Test fun timeoutRestartReadsLatestBoardAndStillHonorsSessionAndPauseGuards() = runTest {
        var session = 1L
        var position: String? = "old"
        val gate = CompletableDeferred<Boolean>()
        val restarted = mutableListOf<String>()
        val job = launch {
            restartCurrentLiveSession(1, { gate.await() }, { session }, { position }, { restarted.add(it) })
        }
        runCurrent()
        position = "latest"
        gate.complete(false)
        job.join()
        assertEquals(listOf("latest"), restarted)

        session++
        restartCurrentLiveSession(1, { false }, { session }, { position }, { restarted.add(it) })
        position = null // paused, disconnected, or no board
        restartCurrentLiveSession<String>(2, { false }, { session }, { position }, { restarted.add(it) })
        assertEquals(listOf("latest"), restarted)
    }

    @Test fun unrestrictedMissingFinalKeepsStreamedEvaluationAndBar() {
        val fen = ChessBoardEngine.STANDARD_START_FEN
        val evaluation = EngineEvaluation(fen, ChessVariant.STANDARD, 11, 900, 15)
        val state = LiveArenaUiState(boardDetected = true, detectedFen = fen, demandSequence = 8,
            evaluation = evaluation, barEvaluation = evaluation, isEvaluating = true)
        val retained = state.clearIncompleteSearch(fen, null)
        assertEquals(evaluation, retained.evaluation)
        assertEquals(evaluation, retained.barEvaluation)
        assertFalse(retained.isEvaluating)
    }

    @Test fun restrictedIncompleteSearchClearsOnlyItsOwnInterimResults() {
        val fen = ChessBoardEngine.STANDARD_START_FEN
        val evaluation = EngineEvaluation(fen, ChessVariant.STANDARD, 11, 900, 15)
        val state = LiveArenaUiState(boardDetected = true, detectedFen = fen, demandSequence = 8,
            evaluation = evaluation, barEvaluation = evaluation, isEvaluating = true)
        val cleared = state.clearIncompleteSearch(fen, 8)
        assertNull(cleared.evaluation)
        assertNull(cleared.barEvaluation)
        assertFalse(cleared.isEvaluating)
        assertEquals(state, state.clearIncompleteSearch(fen, 7))
        assertEquals(state, state.clearIncompleteSearch("another position", 8))
    }

    @Test fun incompleteSearchCannotTouchAnotherBoardOrDisconnectedState() {
        val fen = ChessBoardEngine.STANDARD_START_FEN
        val state = LiveArenaUiState(boardDetected = true, detectedFen = fen, isEvaluating = true)
        for (demand in listOf(null, 0L)) {
            assertEquals(state, state.clearIncompleteSearch("other board", demand))
            val disconnected = state.copy(boardDetected = false)
            assertEquals(disconnected, disconnected.clearIncompleteSearch(fen, demand))
        }
        val empty = state.clearIncompleteSearch(fen, null)
        assertNull(empty.evaluation)
        assertNull(empty.barEvaluation)
        assertFalse(empty.isEvaluating)
    }
}
