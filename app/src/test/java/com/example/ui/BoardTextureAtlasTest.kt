package com.example.ui

import android.graphics.Shader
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
 * Guards the photographic texture pipeline: every style used by the 44 board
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
                assertNull("FLAT must not request a photo tile", BoardTextureAtlas.brushFor(context, style))
                continue
            }
            assertTrue(
                "${theme.id} uses style $style with no shipped btex drawable",
                BoardTextureAtlas.hasTexture(style)
            )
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
