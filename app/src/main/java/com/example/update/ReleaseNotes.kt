package com.example.update

/** Older manifests may contain raw Git subjects instead of user-facing notes. */
internal fun isUserFacingReleaseNote(note: String): Boolean {
    val text = note.trim()
    if (text.isEmpty()) return false
    return !Regex("(?i)\\bmerge\\b|\\bpull request\\b|(?:^|\\s)#[0-9]+\\b").containsMatchIn(text)
}
