package com.example.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class BoardThemeGalleryLayoutTest {
    @Test fun adaptsColumnsToTheGalleryWidth() {
        assertEquals(3, boardThemeGalleryColumns(250f))
        assertEquals(3, boardThemeGalleryColumns(359f))
        assertEquals(4, boardThemeGalleryColumns(360f))
        assertEquals(4, boardThemeGalleryColumns(559f))
        assertEquals(5, boardThemeGalleryColumns(560f))
    }
}
