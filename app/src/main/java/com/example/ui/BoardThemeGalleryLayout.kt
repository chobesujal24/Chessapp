package com.example.ui

/** Avoid tiny touch targets when the gallery is shown in a narrow phone or split pane. */
internal fun boardThemeGalleryColumns(widthDp: Float): Int = when {
    widthDp < 360f -> 3
    widthDp < 560f -> 4
    else -> 5
}
