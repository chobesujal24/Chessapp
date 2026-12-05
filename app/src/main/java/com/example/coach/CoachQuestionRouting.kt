package com.example.coach

/** Hybrid chat prefers an installed local model; explicit cloud or custom API selections remain intact. */
internal fun shouldUseLocalForCoachQuestion(mode: String, customApiSelected: Boolean, hasLocalModel: Boolean): Boolean =
    hasLocalModel && !customApiSelected && mode != "gemini_cloud"
