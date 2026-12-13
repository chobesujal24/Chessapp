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

        // A preference write that never becomes visible must not trigger a restart.
        restartCurrentLiveSession(2, { false }, { session }, { position }, { restarted.add(it) })
        assertEquals(listOf("B"), restarted)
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
}
