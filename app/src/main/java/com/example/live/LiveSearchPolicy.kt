package com.example.live

import com.example.chess.EngineKind
import com.example.chess.EngineProfile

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

/** Final-only affects publication, not how many variations the engine searches. */
internal fun shouldPublishLiveEngineUpdate(finalOnly: Boolean, isFinal: Boolean): Boolean = !finalOnly || isFinal

/** Share only when native Stockfish is the actual primary source, not Fusion or a remote engine. */
internal fun mayShareNativeBar(enabled: Boolean, profiles: List<EngineProfile>,
    maiaPrimary: Boolean, maiaBar: Boolean, fusion: Boolean): Boolean =
    enabled && !maiaPrimary && !maiaBar && !fusion &&
        profiles.any { it.enabled && it.kind == EngineKind.NATIVE_STOCKFISH_UCI } &&
        profiles.none { it.enabled && it.kind in setOf(EngineKind.EXTERNAL_WS, EngineKind.LICHESS_CLOUD) }

/** Explicit opt-in changes enabled native profiles; other engine choices are untouched. */
internal fun lowLatencyNativeProfile(profile: EngineProfile): EngineProfile =
    if (profile.enabled && profile.kind == EngineKind.NATIVE_STOCKFISH_UCI) {
        profile.copy(threads = 1, hashMb = 32, multiPv = 1, depth = 8,
            searchNodes = 50_000L, moveTimeMs = 300)
    } else profile
