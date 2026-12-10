package com.example.live

import com.example.chess.EngineKind
import com.example.chess.EngineProfile

/** Whether automatic live search is useful for the currently observed turn. */
internal fun shouldSearchLiveTurn(onlyOwnTurn: Boolean, isOwnTurn: Boolean): Boolean =
    !onlyOwnTurn || isOwnTurn

/** Automatic suspension must never override a user's manual pause on return. */
internal fun shouldPauseLive(manual: Boolean, hostActive: Boolean, gameFinished: Boolean): Boolean =
    manual || !hostActive || gameFinished

/** Final-only affects publication, not how many variations the engine searches. */
internal fun shouldPublishLiveEngineUpdate(finalOnly: Boolean, isFinal: Boolean): Boolean = !finalOnly || isFinal

/** Prefer the bundled Lite profile without modifying external or disabled non-native engines. */
internal fun lowLatencyProfiles(profiles: List<EngineProfile>): List<EngineProfile> {
    val hasLite = profiles.any { it.id == "stockfish_19_lite" && it.kind == EngineKind.NATIVE_STOCKFISH_UCI }
    return profiles.map { profile ->
        if (hasLite && profile.kind == EngineKind.NATIVE_STOCKFISH_UCI) {
            lowLatencyNativeProfile(profile.copy(enabled = profile.id == "stockfish_19_lite"))
        } else lowLatencyNativeProfile(profile)
    }
}

/** Explicit opt-in changes enabled native profiles; other engine choices are untouched. */
internal fun lowLatencyNativeProfile(profile: EngineProfile): EngineProfile =
    if (profile.enabled && profile.kind == EngineKind.NATIVE_STOCKFISH_UCI) {
        profile.copy(threads = 1, hashMb = 32, multiPv = 1, depth = 8,
            searchNodes = 50_000L, moveTimeMs = 50)
    } else profile
