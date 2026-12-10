package com.example.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class BoardThemeGalleryLayoutTest {
    @Test fun adaptsColumnsToTheGalleryWidth() {
        assertEquals(1, boardThemeGalleryColumns(48f))
        assertEquals(2, boardThemeGalleryColumns(250f))
        assertEquals(2, boardThemeGalleryColumns(300f))
        assertEquals(3, boardThemeGalleryColumns(360f))
        assertEquals(5, boardThemeGalleryColumns(560f))
    }
}
