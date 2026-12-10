package com.example.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.ui.theme.BoardFinishPalette
import com.example.ui.theme.BoardSurfaceStyle

/**
 * Procedural board-square material painter.
 *
 * The board canvas repaints 64 squares on every frame (slides, drags, arrows, eval heatmaps), so this
 * painter is deliberately allocation-light: only `drawRect` / `drawLine` / `drawCircle` with inline
 * value types, a reused [Stroke], and a cheap integer hash for per-square jitter. No bitmaps, no
 * shaders, no `Path` building, no per-square `Brush` objects.
 *
 * Every texture is clipped analytically to the square (diagonals are solved edge-to-edge) so nothing
 * bleeds into a neighbouring square and the highlight/ghost layers stay readable.
 */

/** Deterministic 0..1 hash so the same square always shows the same vein/speckle pattern. */
internal fun surfaceNoise(seed: Int, salt: Int): Float {
    var h = seed * 374761393 + salt * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
}

/**
 * Solves the line `x + y = intercept` clipped to the square `[0, side]^2`.
 *
 * Returns the two edge intersection points, or `null` when the line misses the square entirely.
 * Pure and cheap (no allocation beyond the returned pair) so the stripe/denim/twill textures never
 * need a clip Path per square, and so the solver can be unit-tested off-device.
 */
internal fun diagonalSegmentFor(intercept: Float, side: Float): Pair<Offset, Offset>? {
    if (side <= 0f) return null
    if (intercept <= 0f || intercept >= side * 2f) return null
    val ax = (intercept - side).coerceAtLeast(0f)
    val ay = intercept - ax
    val bx = intercept.coerceAtMost(side)
    val by = intercept - bx
    if (ax == bx && ay == by) return null
    return Offset(ax, ay) to Offset(bx, by)
}

private fun DrawScope.drawSquareDiagonal(
    color: Color,
    left: Float,
    top: Float,
    side: Float,
    intercept: Float,
    width: Float
) {
    val segment = diagonalSegmentFor(intercept, side) ?: return
    drawLine(
        color = color,
        start = Offset(left + segment.first.x, top + segment.first.y),
        end = Offset(left + segment.second.x, top + segment.second.y),
        strokeWidth = width,
        cap = StrokeCap.Butt
    )
}

/**
 * Paints the material finish on top of an already filled board square.
 *
 * @param squareSize edge length of one square in pixels
 * @param isLight whether this is a light square (textures flip tone so both colours read)
 * @param seed stable per-square index (0..63) used for grain/vein/speckle jitter
 */
internal fun DrawScope.drawBoardSquareSurface(
    style: BoardSurfaceStyle,
    topLeft: Offset,
    squareSize: Float,
    isLight: Boolean,
    finish: BoardFinishPalette?,
    bevelStroke: Stroke,
    seed: Int
) {
    if (style == BoardSurfaceStyle.FLAT) return

    val x = topLeft.x
    val y = topLeft.y
    val w = squareSize
    val strokeColor = finish?.stroke ?: Color(0x1A3A2A18)
    val sheen = finish?.sheen ?: Color(0x1FFFFFFF)
    val hairline = (w * 0.012f).coerceAtLeast(0.7f)

    when (style) {
        BoardSurfaceStyle.FLAT, BoardSurfaceStyle.FROST -> Unit

        BoardSurfaceStyle.WOOD_GRAIN -> {
            val grain = if (isLight) Color(0x2A5A3A1E) else Color(0x33000000)
            val bend1 = (surfaceNoise(seed, 1) - 0.5f) * w * 0.10f
            val bend2 = (surfaceNoise(seed, 2) - 0.5f) * w * 0.10f
            drawLine(
                color = grain,
                start = Offset(x, y + w * 0.28f),
                end = Offset(x + w, y + w * 0.28f + bend1),
                strokeWidth = (w * 0.020f).coerceAtLeast(1.0f)
            )
            drawLine(
                color = grain,
                start = Offset(x, y + w * 0.52f),
                end = Offset(x + w, y + w * 0.52f + bend2),
                strokeWidth = (w * 0.010f).coerceAtLeast(0.7f)
            )
            drawLine(
                color = grain,
                start = Offset(x, y + w * 0.74f),
                end = Offset(x + w, y + w * 0.74f - bend1 * 0.6f),
                strokeWidth = (w * 0.014f).coerceAtLeast(0.8f)
            )
            // Knot: a small ellipse-ish double ring reads as figured grain without a Path.
            val knotX = x + w * (0.24f + surfaceNoise(seed, 3) * 0.52f)
            val knotY = y + w * (0.36f + surfaceNoise(seed, 4) * 0.30f)
            drawCircle(color = grain, radius = w * 0.030f, center = Offset(knotX, knotY))
            drawCircle(color = sheen, radius = w * 0.016f, center = Offset(knotX, knotY - w * 0.006f))
        }

        BoardSurfaceStyle.MARBLE -> {
            // Soft polished sheen band top-left (light source), darker foot bottom-right.
            drawRect(color = sheen, topLeft = topLeft, size = Size(w, w * 0.30f))
            drawRect(color = Color(0x12000000), topLeft = Offset(x, y + w * 0.76f), size = Size(w, w * 0.24f))
            // Two-bend mineral veins, one deep one faint.
            val start1 = x + w * (0.02f + surfaceNoise(seed, 11) * 0.30f)
            val knee1x = start1 + w * (0.24f + surfaceNoise(seed, 12) * 0.26f)
            val knee1y = y + w * (0.34f + surfaceNoise(seed, 13) * 0.22f)
            val end1x = knee1x + w * (0.18f + surfaceNoise(seed, 14) * 0.26f)
            val veinW = (w * 0.016f).coerceAtLeast(0.8f)
            drawLine(strokeColor, Offset(start1, y), Offset(knee1x, knee1y), veinW, StrokeCap.Round)
            drawLine(strokeColor, Offset(knee1x, knee1y), Offset(end1x, y + w), veinW, StrokeCap.Round)
            val start2 = x + w * (0.42f + surfaceNoise(seed, 15) * 0.36f)
            val knee2y = y + w * (0.28f + surfaceNoise(seed, 16) * 0.34f)
            drawLine(
                color = strokeColor.copy(alpha = strokeColor.alpha * 0.55f),
                start = Offset(start2, y + w * 0.06f),
                end = Offset(start2 - w * 0.20f, knee2y),
                strokeWidth = veinW * 0.7f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = strokeColor.copy(alpha = strokeColor.alpha * 0.55f),
                start = Offset(start2 - w * 0.20f, knee2y),
                end = Offset(start2 + w * 0.16f, y + w * 0.94f),
                strokeWidth = veinW * 0.7f,
                cap = StrokeCap.Round
            )
        }

        BoardSurfaceStyle.BRUSHED_METAL -> {
            drawRect(color = sheen, topLeft = topLeft, size = Size(w, w * 0.24f))
            drawRect(color = Color(0x1A000000), topLeft = Offset(x, y + w * 0.70f), size = Size(w, w * 0.30f))
            // Horizontal brush hairlines with a slight per-square drift.
            for (i in 0 until 4) {
                val ly = y + w * (0.18f + i * 0.22f) + (surfaceNoise(seed, 20 + i) - 0.5f) * w * 0.05f
                drawLine(
                    color = if (i % 2 == 0) strokeColor else sheen,
                    start = Offset(x + w * 0.04f, ly),
                    end = Offset(x + w * 0.96f, ly + (surfaceNoise(seed, 30 + i) - 0.5f) * w * 0.04f),
                    strokeWidth = (w * 0.008f).coerceAtLeast(0.6f)
                )
            }
            // Specular streak: reads as a machined highlight.
            drawLine(
                color = sheen,
                start = Offset(x + w * 0.10f, y + w * 0.52f),
                end = Offset(x + w * 0.66f, y + w * 0.48f),
                strokeWidth = (w * 0.030f).coerceAtLeast(1.2f)
            )
        }

        BoardSurfaceStyle.GLASS_BEVEL -> {
            drawRect(color = sheen, topLeft = topLeft, size = Size(w, w * 0.42f))
            drawRect(color = Color(0x14FFFFFF), topLeft = topLeft, size = Size(w, w), style = bevelStroke)
            // Corner glint.
            drawCircle(
                color = sheen,
                radius = (w * 0.055f).coerceAtLeast(1.5f),
                center = Offset(x + w * 0.20f, y + w * 0.20f)
            )
        }

        BoardSurfaceStyle.NEWSPRINT -> {
            if (!isLight) {
                drawLine(
                    color = Color(0x2A20201E),
                    start = Offset(x, y + w * 0.5f),
                    end = Offset(x + w * 0.5f, y),
                    strokeWidth = hairline
                )
                drawLine(
                    color = Color(0x2A20201E),
                    start = Offset(x + w * 0.5f, y + w),
                    end = Offset(x + w, y + w * 0.5f),
                    strokeWidth = hairline
                )
            } else {
                // Faint newsprint rule lines on the light squares.
                for (i in 1..3) {
                    drawLine(
                        color = Color(0x1420201E),
                        start = Offset(x + w * 0.10f, y + w * 0.24f * i),
                        end = Offset(x + w * 0.90f, y + w * 0.24f * i),
                        strokeWidth = (w * 0.006f).coerceAtLeast(0.5f)
                    )
                }
            }
        }

        BoardSurfaceStyle.CORK -> {
            // Granulated agglomerate: mixed-tone flecks plus a couple of darker pits.
            for (i in 0 until 9) {
                val px = x + w * (0.04f + surfaceNoise(seed, 40 + i) * 0.92f)
                val py = y + w * (0.04f + surfaceNoise(seed, 60 + i) * 0.92f)
                val r = (w * (0.010f + surfaceNoise(seed, 80 + i) * 0.020f)).coerceAtLeast(0.6f)
                drawCircle(
                    color = if (i % 3 == 0) strokeColor else sheen,
                    radius = r,
                    center = Offset(px, py)
                )
            }
            drawRect(color = Color(0x10000000), topLeft = Offset(x, y + w * 0.82f), size = Size(w, w * 0.18f))
        }

        BoardSurfaceStyle.LINEN -> {
            // Plain weave: warp threads one way, weft the other, plus nub ticks at intersections.
            val lw = (w * 0.010f).coerceAtLeast(0.6f)
            for (i in 1..3) {
                drawLine(strokeColor, Offset(x, y + w * i / 4f), Offset(x + w, y + w * i / 4f), lw)
                drawLine(sheen, Offset(x + w * i / 4f, y), Offset(x + w * i / 4f, y + w), lw)
            }
            for (i in 0 until 4) {
                val t = 0.25f + i * 0.25f
                val off = (surfaceNoise(seed, 100 + i) - 0.5f) * w * 0.06f
                drawLine(
                    color = sheen,
                    start = Offset(x + w * t - lw, y + w * t + off),
                    end = Offset(x + w * t + lw, y + w * t + off),
                    strokeWidth = lw * 2f
                )
            }
        }

        BoardSurfaceStyle.STRIPES -> {
            // Candy/awning diagonal ribbing, analytically clipped to the square.
            val bandW = (w * 0.11f).coerceAtLeast(2f)
            drawSquareDiagonal(sheen, x, y, w, w * 0.30f, bandW)
            drawSquareDiagonal(sheen, x, y, w, w * 0.86f, bandW)
            drawSquareDiagonal(sheen, x, y, w, w * 1.42f, bandW)
            drawSquareDiagonal(Color(0x14000000), x, y, w, w * 0.58f, bandW * 0.6f)
            drawSquareDiagonal(Color(0x14000000), x, y, w, w * 1.14f, bandW * 0.6f)
            drawSquareDiagonal(Color(0x14000000), x, y, w, w * 1.70f, bandW * 0.6f)
        }

        BoardSurfaceStyle.DENIM -> {
            // 2/1 twill: dense fine diagonals plus a selvedge shade on one edge.
            val twill = (w * 0.009f).coerceAtLeast(0.6f)
            var c = w * 0.10f
            while (c < w * 2f) {
                drawSquareDiagonal(strokeColor, x, y, w, c, twill)
                c += w * 0.17f
            }
            drawRect(color = sheen, topLeft = topLeft, size = Size(w * 0.10f, w))
            drawRect(color = Color(0x16000000), topLeft = Offset(x + w * 0.88f, y), size = Size(w * 0.12f, w))
            drawLine(
                color = Color(0x18FFFFFF),
                start = Offset(x, y + w * 0.62f),
                end = Offset(x + w, y + w * 0.62f),
                strokeWidth = (w * 0.014f).coerceAtLeast(0.8f)
            )
        }

        BoardSurfaceStyle.BASKET_WEAVE -> {
            // Alternating warp/weft ribs so neighbouring squares interlock.
            val ribW = (w * 0.13f).coerceAtLeast(1.4f)
            val ribStride = w * 0.30f
            if (isLight) {
                var ry = y + ribStride * 0.5f
                while (ry < y + w) {
                    drawLine(strokeColor, Offset(x, ry), Offset(x + w, ry), ribW)
                    drawLine(sheen, Offset(x, ry - ribW * 0.32f), Offset(x + w, ry - ribW * 0.32f), ribW * 0.30f)
                    ry += ribStride
                }
            } else {
                var rx = x + ribStride * 0.5f
                while (rx < x + w) {
                    drawLine(strokeColor, Offset(rx, y), Offset(rx, y + w), ribW)
                    drawLine(sheen, Offset(rx - ribW * 0.32f, y), Offset(rx - ribW * 0.32f, y + w), ribW * 0.30f)
                    rx += ribStride
                }
            }
        }

        BoardSurfaceStyle.MINIBOARD_CHECK -> {
            // Gingham: a half-scale contrast checker inside every square plus a thread grid.
            val h = w * 0.5f
            val tint = if (isLight) Color(0x1AFFFFFF) else Color(0x1F000000)
            drawRect(color = tint, topLeft = topLeft, size = Size(h, h))
            drawRect(color = tint, topLeft = Offset(x + h, y + h), size = Size(h, h))
            val thread = (w * 0.007f).coerceAtLeast(0.5f)
            drawLine(strokeColor, Offset(x + h, y), Offset(x + h, y + w), thread)
            drawLine(strokeColor, Offset(x, y + h), Offset(x + w, y + h), thread)
            drawRect(
                color = sheen,
                topLeft = topLeft,
                size = Size(w, w),
                style = bevelStroke
            )
        }
    }
}
