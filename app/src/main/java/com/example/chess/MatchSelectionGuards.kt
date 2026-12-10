package com.example.chess

/** Selecting an already-active match option must not silently reset a game or its clock. */
internal object MatchSelectionGuards {
    fun modeChanges(current: StudioPlayMode, requested: StudioPlayMode): Boolean = current != requested
    fun colorChanges(currentWhite: Boolean, requestedWhite: Boolean): Boolean = currentWhite != requestedWhite
    fun timeControlChanges(current: BotTimeControl, requested: BotTimeControl): Boolean = current != requested
    fun botChanges(currentId: String, requestedId: String, mode: StudioPlayMode, variantChanges: Boolean): Boolean =
        currentId != requestedId || mode == StudioPlayMode.ANALYZE || variantChanges
}
