package com.example.live

/** Whether automatic live search is useful for the currently observed turn. */
internal fun shouldSearchLiveTurn(
    onlyOwnTurn: Boolean,
    isOwnTurn: Boolean,
    showPremove: Boolean,
    showOpponentGuess: Boolean
): Boolean = !onlyOwnTurn || isOwnTurn || showPremove || showOpponentGuess

/** Automatic suspension must never override a user's manual pause on return. */
internal fun shouldPauseLive(manual: Boolean, hostActive: Boolean, gameFinished: Boolean): Boolean =
    manual || !hostActive || gameFinished
