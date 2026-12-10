package com.example.ui

/** Keep each visual swatch at least 64dp when space permits, and never below 48dp. */
internal fun boardThemeGalleryColumns(widthDp: Float): Int =
    ((widthDp + 8f) / 72f).toInt().coerceIn(1, 5)
