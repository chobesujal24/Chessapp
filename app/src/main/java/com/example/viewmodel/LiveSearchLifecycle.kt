package com.example.viewmodel

/** Never restart a captured board after suspension, nor cross a disconnect/game change. */
internal suspend fun <T : Any> restartCurrentLiveSession(
    session: Long,
    awaitSettings: suspend () -> Unit,
    currentSession: () -> Long,
    currentState: () -> T?,
    restart: (T) -> Unit
) {
    awaitSettings()
    if (currentSession() != session) return
    currentState()?.let(restart)
}

/** Remove incomplete output only when it still belongs to this exact request. */
internal fun LiveArenaUiState.clearIncompleteSearch(fen: String, demandSequence: Long?): LiveArenaUiState =
    if (!boardDetected || detectedFen != fen || (demandSequence != null && this.demandSequence != demandSequence)) this
    else copy(evaluation = null, barEvaluation = null, isEvaluating = false)
