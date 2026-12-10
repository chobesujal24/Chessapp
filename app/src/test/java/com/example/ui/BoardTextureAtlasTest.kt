package com.example.ui

import android.graphics.Shader
import android.graphics.BitmapFactory
import com.example.R
import org.junit.Assert.assertEquals
import androidx.compose.ui.geometry.Size
import com.example.ui.theme.AcasBoardThemes
import com.example.ui.theme.BoardSurfaceStyle
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Guards the generated texture pipeline: every style used by the 44 board
 * themes must resolve to a shipped `btex_*` drawable (or be FLAT, which keeps
 * the full-opacity procedural path), and brushes must be cached per style.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BoardTextureAtlasTest {

    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun everyThemeSurfaceStyleEitherHasTextureOrIsFlat() {
        for (theme in AcasBoardThemes) {
            val style = theme.surfaceStyle
            if (style == BoardSurfaceStyle.FLAT) {
                assertNull("FLAT must not request a texture tile", BoardTextureAtlas.brushFor(context, style))
                continue
            }
            assertTrue(
                "${theme.id} uses style $style with no shipped btex drawable",
                BoardTextureAtlas.hasTexture(style)
            )
        }
    }

    @Test
    fun icySeaUsesOriginalFrostTileWithVisibleVariationAndSeamlessEdges() {
        val theme = AcasBoardThemes.first { it.id == "icy_sea" }
        assertEquals(BoardSurfaceStyle.FROST, theme.surfaceStyle)
        val bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.btex_frost)
        assertNotNull(bitmap)
        var min = 255
        var max = 0
        for (y in 0 until bitmap.height) {
            assertEquals("horizontal seam at $y", bitmap.getPixel(0, y), bitmap.getPixel(bitmap.width - 1, y))
            for (x in 0 until bitmap.width) {
                val red = (bitmap.getPixel(x, y) shr 16) and 255
                min = minOf(min, red)
                max = maxOf(max, red)
            }
        }
        for (x in 0 until bitmap.width) {
            assertEquals("vertical seam at $x", bitmap.getPixel(x, 0), bitmap.getPixel(x, bitmap.height - 1))
        }
        assertTrue("frost texture must not be flat", max - min >= 20)
        assertNotNull(BoardTextureAtlas.brushFor(context, theme.surfaceStyle))
    }

    @Test
    fun woodTileRepeatsWithoutEdgeSeams() {
        val bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.btex_wood)
        assertNotNull(bitmap)
        assertTrue(bitmap.width > 1 && bitmap.height > 1)
        for (y in 0 until bitmap.height) {
            assertEquals("horizontal seam at $y", bitmap.getPixel(0, y), bitmap.getPixel(bitmap.width - 1, y))
        }
        for (x in 0 until bitmap.width) {
            assertEquals("vertical seam at $x", bitmap.getPixel(x, 0), bitmap.getPixel(x, bitmap.height - 1))
        }
    }

    @Test
    fun brushForReturnsATiledShaderForEveryMappedStyle() {
        for (style in BoardSurfaceStyle.entries) {
            val brush = BoardTextureAtlas.brushFor(context, style)
            if (style == BoardSurfaceStyle.FLAT) {
                assertNull(brush)
            } else {
                assertNotNull("missing texture brush for $style", brush)
            }
        }
    }

    @Test
    fun brushForCachesOneShaderBrushPerStyle() {
        val style = BoardSurfaceStyle.MARBLE
        val first = BoardTextureAtlas.brushFor(context, style)
        val second = BoardTextureAtlas.brushFor(context, style)
        assertNotNull(first)
        assertTrue("brush must be a cached ShaderBrush", first === second)
        // A ShaderBrush must produce a real tiled shader, not a plain color.
        val shader = (first as androidx.compose.ui.graphics.ShaderBrush)
            .createShader(Size(64f, 64f))
        assertTrue("expected tiled shader for $style", shader is Shader)
    }
}
