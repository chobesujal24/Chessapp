package com.example.viewmodel

/** Never restart a captured board after suspension, nor cross a disconnect/game change. */
internal suspend fun <T : Any> restartCurrentLiveSession(
    session: Long,
    awaitSettings: suspend () -> Boolean,
    currentSession: () -> Long,
    currentState: () -> T?,
    restart: (T) -> Unit
) {
    // A bounded preference wait may time out; still use the current board, never a captured one.
    awaitSettings()
    if (currentSession() != session) return
    currentState()?.let(restart)
}

/** Remove incomplete output only when it still belongs to this exact board/demand request. */
internal fun LiveArenaUiState.clearIncompleteSearch(fen: String, demandSequence: Long?): LiveArenaUiState =
    if (!boardDetected || detectedFen != fen || (demandSequence != null && this.demandSequence != demandSequence)) this
    else if (demandSequence == null) {
        // An unrestricted search can end without a terminal frame after already streaming
        // a usable PV. Keep that same-board overlay (including its eval bar); only a
        // genuine Moves-on-Demand failure invalidates its restricted interim result.
        copy(isEvaluating = false)
    } else copy(evaluation = null, barEvaluation = null, isEvaluating = false)
