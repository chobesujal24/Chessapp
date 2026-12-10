package com.example.ui

/** Leave room for readable theme names while adapting to narrow phones and tablets. */
internal fun boardThemeGalleryColumns(widthDp: Float): Int =
    ((widthDp + 8f) / 104f).toInt().coerceIn(1, 5)
