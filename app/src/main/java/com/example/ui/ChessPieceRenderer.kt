package com.example.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.chess.Piece
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.ui.theme.PieceVisualStyle

/**
 * High-resolution procedural vector chess piece renderer modeled after Chess.com's iconic piece sets.
 * The eight original finishes (Neo, Classic, Wood, Glass, Alpha, Metal, Gothic, Icy Sea) plus the
 * material catalogue (marble, chrome, gold leaf, carved ivory, frost, neon, carbon, porcelain and the
 * coloured resin/stone/glass sets) all share one set of sculpted silhouettes; [drawMaterialAccents]
 * layers the surface character that makes each material read distinctly.
 * Drawn purely with vector Canvas Paths + directional shading gradients + crisp outlines + specular rims
 * so pieces stay razor-sharp at any DPI, zoom level, or full-screen size with zero bitmap blur or font glitches.
 */
object ChessPieceRenderer {

    private data class PieceMaterial(
        val fillTop: Color,
        val fillMid: Color,
        val fillBottom: Color,
        val stroke: Color,
        val detailLine: Color,
        val highlight: Color,
        val strokeWidthFactor: Float = 0.044f,
        val glossy: Boolean = false
    )

    private fun materialFor(color: PieceColor, style: PieceVisualStyle): PieceMaterial {
        val isWhite = color == PieceColor.WHITE
        return when (style) {
            PieceVisualStyle.NEO -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFFFFF),
                    fillMid = Color(0xFFF6F6F4),
                    fillBottom = Color(0xFFDCDAD2),
                    stroke = Color(0xFF2B2A28),
                    detailLine = Color(0xFF3E3D3A),
                    highlight = Color(0x99FFFFFF),
                    strokeWidthFactor = 0.040f
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF565552),
                    fillMid = Color(0xFF343330),
                    fillBottom = Color(0xFF1C1B19),
                    stroke = Color(0xFF121110),
                    detailLine = Color(0xFFD0CEC6),
                    highlight = Color(0x45FFFFFF),
                    strokeWidthFactor = 0.040f
                )
            }

            PieceVisualStyle.CLASSIC -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFFDF7),
                    fillMid = Color(0xFFF4EEDB),
                    fillBottom = Color(0xFFD9CCA8),
                    stroke = Color(0xFF1E1A15),
                    detailLine = Color(0xFF2D261E),
                    highlight = Color(0x88FFFFFF),
                    strokeWidthFactor = 0.048f
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF47423B),
                    fillMid = Color(0xFF272420),
                    fillBottom = Color(0xFF12100E),
                    stroke = Color(0xFF0A0908),
                    detailLine = Color(0xFFE0D7C5),
                    highlight = Color(0x38FFF8E8),
                    strokeWidthFactor = 0.048f
                )
            }

            PieceVisualStyle.WOOD -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFF9E5C1),
                    fillMid = Color(0xFFE4C08A),
                    fillBottom = Color(0xFFC19258),
                    stroke = Color(0xFF4A2E14),
                    detailLine = Color(0xFF5C3A1B),
                    highlight = Color(0x80FFF4DE),
                    strokeWidthFactor = 0.045f
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF8C5A34),
                    fillMid = Color(0xFF5E371B),
                    fillBottom = Color(0xFF381E0D),
                    stroke = Color(0xFF1F1006),
                    detailLine = Color(0xFFE0BA8B),
                    highlight = Color(0x45FFD9B0),
                    strokeWidthFactor = 0.045f
                )
            }

            PieceVisualStyle.GLASS -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xE8F5FAFF),
                    fillMid = Color(0xC8DCEAF7),
                    fillBottom = Color(0xD89DB8D4),
                    stroke = Color(0xFF3E5670),
                    detailLine = Color(0xFFFFFFFF),
                    highlight = Color(0xCCFFFFFF),
                    strokeWidthFactor = 0.038f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xDE58708A),
                    fillMid = Color(0xD42A3B4F),
                    fillBottom = Color(0xE8131D29),
                    stroke = Color(0xFF0A1018),
                    detailLine = Color(0xFFB5D2EC),
                    highlight = Color(0x70D8EEFF),
                    strokeWidthFactor = 0.038f,
                    glossy = true
                )
            }

            PieceVisualStyle.ALPHA -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFFFFF),
                    fillMid = Color(0xFFF3F4F6),
                    fillBottom = Color(0xFFE2E4E8),
                    stroke = Color(0xFF141518),
                    detailLine = Color(0xFF1C1E22),
                    highlight = Color(0x75FFFFFF),
                    strokeWidthFactor = 0.052f
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF2B2D33),
                    fillMid = Color(0xFF1A1B1F),
                    fillBottom = Color(0xFF0D0E11),
                    stroke = Color(0xFF050507),
                    detailLine = Color(0xFFF0F2F5),
                    highlight = Color(0x38FFFFFF),
                    strokeWidthFactor = 0.052f
                )
            }

            PieceVisualStyle.METAL -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFF6F8FA),
                    fillMid = Color(0xFFC8D0D8),
                    fillBottom = Color(0xFF8F9AA6),
                    stroke = Color(0xFF262D35),
                    detailLine = Color(0xFF38424D),
                    highlight = Color(0xC8FFFFFF),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF6B7480),
                    fillMid = Color(0xFF3E454F),
                    fillBottom = Color(0xFF1E2228),
                    stroke = Color(0xFF0C0E12),
                    detailLine = Color(0xFFD5DDE6),
                    highlight = Color(0x66E4ECF5),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            }

            PieceVisualStyle.GOTHIC -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFF4DC),
                    fillMid = Color(0xFFEAD2A2),
                    fillBottom = Color(0xFFC4A162),
                    stroke = Color(0xFF2B1E12),
                    detailLine = Color(0xFF422E1A),
                    highlight = Color(0x99FFF7E4),
                    strokeWidthFactor = 0.046f
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF42363C),
                    fillMid = Color(0xFF241C21),
                    fillBottom = Color(0xFF120D10),
                    stroke = Color(0xFF090608),
                    detailLine = Color(0xFFD8B572),
                    highlight = Color(0x45F2CF88),
                    strokeWidthFactor = 0.046f
                )
            }

            PieceVisualStyle.ICY_SEA -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFFFFF),
                    fillMid = Color(0xFFE6F4FA),
                    fillBottom = Color(0xFFB5D8EB),
                    stroke = Color(0xFF1E425E),
                    detailLine = Color(0xFF2B5B7D),
                    highlight = Color(0xCCFFFFFF),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF3B6688),
                    fillMid = Color(0xFF1F3E59),
                    fillBottom = Color(0xFF102235),
                    stroke = Color(0xFF08121D),
                    detailLine = Color(0xFFBDE3F7),
                    highlight = Color(0x60D4F2FF),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            }

            PieceVisualStyle.MARBLE -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFFFFF),
                    fillMid = Color(0xFFEDEDEA),
                    fillBottom = Color(0xFFC9CCD2),
                    stroke = Color(0xFF3A4048),
                    detailLine = Color(0xFF555C66),
                    highlight = Color(0xA8FFFFFF),
                    strokeWidthFactor = 0.040f
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF6E7479),
                    fillMid = Color(0xFF43484D),
                    fillBottom = Color(0xFF212528),
                    stroke = Color(0xFF0E1113),
                    detailLine = Color(0xFFDDE2E8),
                    highlight = Color(0x4DFFFFFF),
                    strokeWidthFactor = 0.040f
                )
            }

            PieceVisualStyle.CHROME -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFFFFF),
                    fillMid = Color(0xFFE3E9EF),
                    fillBottom = Color(0xFF9AA6B4),
                    stroke = Color(0xFF2A3138),
                    detailLine = Color(0xFF3C454F),
                    highlight = Color(0xE6FFFFFF),
                    strokeWidthFactor = 0.038f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF8E99A6),
                    fillMid = Color(0xFF4A535E),
                    fillBottom = Color(0xFF1B2026),
                    stroke = Color(0xFF080A0D),
                    detailLine = Color(0xFFEAF2FA),
                    highlight = Color(0x80FFFFFF),
                    strokeWidthFactor = 0.038f,
                    glossy = true
                )
            }

            PieceVisualStyle.GOLD_LEAF -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFF6D2),
                    fillMid = Color(0xFFF2D07A),
                    fillBottom = Color(0xFFC49A38),
                    stroke = Color(0xFF4A3310),
                    detailLine = Color(0xFF6B4A15),
                    highlight = Color(0xD9FFF8DE),
                    strokeWidthFactor = 0.044f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF8A6A2A),
                    fillMid = Color(0xFF5A4114),
                    fillBottom = Color(0xFF2E210A),
                    stroke = Color(0xFF140D03),
                    detailLine = Color(0xFFFFE8A8),
                    highlight = Color(0x66FFD97A),
                    strokeWidthFactor = 0.044f,
                    glossy = true
                )
            }

            PieceVisualStyle.CARVED_IVORY -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFFBF0),
                    fillMid = Color(0xFFF0E6CE),
                    fillBottom = Color(0xFFD3C3A2),
                    stroke = Color(0xFF3E3423),
                    detailLine = Color(0xFF554732),
                    highlight = Color(0x99FFFFFF),
                    strokeWidthFactor = 0.046f
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF5A4C36),
                    fillMid = Color(0xFF372C1E),
                    fillBottom = Color(0xFF1C150D),
                    stroke = Color(0xFF080603),
                    detailLine = Color(0xFFE8DAC0),
                    highlight = Color(0x45FFFFFF),
                    strokeWidthFactor = 0.046f
                )
            }

            PieceVisualStyle.FROST_ICE -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFF7FDFF),
                    fillMid = Color(0xFFDCF0FA),
                    fillBottom = Color(0xFFA6CFE4),
                    stroke = Color(0xFF2C4A5E),
                    detailLine = Color(0xFF3E6478),
                    highlight = Color(0xD9FFFFFF),
                    strokeWidthFactor = 0.038f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF5D88A2),
                    fillMid = Color(0xFF2B4A5E),
                    fillBottom = Color(0xFF132530),
                    stroke = Color(0xFF060F14),
                    detailLine = Color(0xFFCDEAF7),
                    highlight = Color(0x70E6FAFF),
                    strokeWidthFactor = 0.038f,
                    glossy = true
                )
            }

            PieceVisualStyle.NEON_GLOW -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFFFFF),
                    fillMid = Color(0xFF9FF6FF),
                    fillBottom = Color(0xFF4FB6E8),
                    stroke = Color(0xFF0B2A3A),
                    detailLine = Color(0xFF2AE4FF),
                    highlight = Color(0xF2FFFFFF),
                    strokeWidthFactor = 0.036f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF2B1E52),
                    fillMid = Color(0xFF1A1030),
                    fillBottom = Color(0xFF0A0618),
                    stroke = Color(0xFFD946EF),
                    detailLine = Color(0xFF64F9FF),
                    highlight = Color(0x99D946EF),
                    strokeWidthFactor = 0.036f,
                    glossy = true
                )
            }

            PieceVisualStyle.CARBON_FIBER -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFF3B3F44),
                    fillMid = Color(0xFF23262A),
                    fillBottom = Color(0xFF111315),
                    stroke = Color(0xFF070809),
                    detailLine = Color(0xFFD6DBE1),
                    highlight = Color(0x59FFFFFF),
                    strokeWidthFactor = 0.040f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF191B1E),
                    fillMid = Color(0xFF0E1012),
                    fillBottom = Color(0xFF050607),
                    stroke = Color(0xFF000000),
                    detailLine = Color(0xFF8FE9FF),
                    highlight = Color(0x40FFFFFF),
                    strokeWidthFactor = 0.040f,
                    glossy = true
                )
            }

            PieceVisualStyle.PORCELAIN -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFFFFF),
                    fillMid = Color(0xFFF3F6FB),
                    fillBottom = Color(0xFFD6DEE9),
                    stroke = Color(0xFF1E3A66),
                    detailLine = Color(0xFF2C5188),
                    highlight = Color(0x8CFFFFFF),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF2B4A7C),
                    fillMid = Color(0xFF183059),
                    fillBottom = Color(0xFF0B1830),
                    stroke = Color(0xFF050C18),
                    detailLine = Color(0xFFFFFFFF),
                    highlight = Color(0x66B8D6FF),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            }

            PieceVisualStyle.RUBY_RESIN -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFE3EC),
                    fillMid = Color(0xFFF2A0BC),
                    fillBottom = Color(0xFFC25A85),
                    stroke = Color(0xFF4A1024),
                    detailLine = Color(0xFF701A38),
                    highlight = Color(0xAAFFFFFF),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF8E1A3C),
                    fillMid = Color(0xFF5C0F27),
                    fillBottom = Color(0xFF2E0513),
                    stroke = Color(0xFF12000A),
                    detailLine = Color(0xFFFFB6CE),
                    highlight = Color(0x59FF6E9E),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            }

            PieceVisualStyle.EMERALD_RESIN -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFE3FFEC),
                    fillMid = Color(0xFF8FE8AE),
                    fillBottom = Color(0xFF3F9E68),
                    stroke = Color(0xFF0E3A22),
                    detailLine = Color(0xFF175434),
                    highlight = Color(0xA6FFFFFF),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF10703C),
                    fillMid = Color(0xFF084A26),
                    fillBottom = Color(0xFF032513),
                    stroke = Color(0xFF001208),
                    detailLine = Color(0xFF9FFFBE),
                    highlight = Color(0x59A7FFC4),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            }

            PieceVisualStyle.LAPIS_GLASS -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFE6F2FF),
                    fillMid = Color(0xFFA8CBFF),
                    fillBottom = Color(0xFF5A8FDB),
                    stroke = Color(0xFF16305E),
                    detailLine = Color(0xFF254A85),
                    highlight = Color(0xBFFFFFFF),
                    strokeWidthFactor = 0.040f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF17397A),
                    fillMid = Color(0xFF0C2350),
                    fillBottom = Color(0xFF051026),
                    stroke = Color(0xFF02060F),
                    detailLine = Color(0xFFB9D6FF),
                    highlight = Color(0x66A6C9FF),
                    strokeWidthFactor = 0.040f,
                    glossy = true
                )
            }

            PieceVisualStyle.ROSE_GOLD -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFFFF6F4),
                    fillMid = Color(0xFFFBE2DE),
                    fillBottom = Color(0xFFE3B2AC),
                    stroke = Color(0xFF4C2A28),
                    detailLine = Color(0xFF6B3C38),
                    highlight = Color(0x8CFFFFFF),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF6B3A38),
                    fillMid = Color(0xFF42221F),
                    fillBottom = Color(0xFF20100F),
                    stroke = Color(0xFF0A0505),
                    detailLine = Color(0xFFFFDAD4),
                    highlight = Color(0x59FFE8E2),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            }

            PieceVisualStyle.SANDSTONE_STONE -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFEEDCC0),
                    fillMid = Color(0xFFCDB08A),
                    fillBottom = Color(0xFF9E8161),
                    stroke = Color(0xFF3A2C1E),
                    detailLine = Color(0xFF5A452F),
                    highlight = Color(0x78FFF6E2),
                    strokeWidthFactor = 0.046f
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF4E3C2A),
                    fillMid = Color(0xFF33261A),
                    fillBottom = Color(0xFF19120C),
                    stroke = Color(0xFF080503),
                    detailLine = Color(0xFFE6D3B8),
                    highlight = Color(0x40FFFFFF),
                    strokeWidthFactor = 0.046f
                )
            }

            PieceVisualStyle.SLATE_STONE -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFC8D0D8),
                    fillMid = Color(0xFF9AA6B2),
                    fillBottom = Color(0xFF6E7A86),
                    stroke = Color(0xFF232A31),
                    detailLine = Color(0xFF3A444D),
                    highlight = Color(0x8CFFFFFF),
                    strokeWidthFactor = 0.044f
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF3E464E),
                    fillMid = Color(0xFF272D33),
                    fillBottom = Color(0xFF14171B),
                    stroke = Color(0xFF050708),
                    detailLine = Color(0xFFC6D1DB),
                    highlight = Color(0x4DFFFFFF),
                    strokeWidthFactor = 0.044f
                )
            }

            PieceVisualStyle.BRONZE_ANTIQUE -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFFF3D9A6),
                    fillMid = Color(0xFFC99B54),
                    fillBottom = Color(0xFF8E6425),
                    stroke = Color(0xFF33240F),
                    detailLine = Color(0xFF4A3414),
                    highlight = Color(0xC8FFF0CC),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF6A4A22),
                    fillMid = Color(0xFF452D12),
                    fillBottom = Color(0xFF241705),
                    stroke = Color(0xFF0D0802),
                    detailLine = Color(0xFFE2C48C),
                    highlight = Color(0x59FFD79A),
                    strokeWidthFactor = 0.042f,
                    glossy = true
                )
            }

            PieceVisualStyle.ONYX_GLOSS -> if (isWhite) {
                PieceMaterial(
                    fillTop = Color(0xFF4A4E57),
                    fillMid = Color(0xFF2A2D34),
                    fillBottom = Color(0xFF14161A),
                    stroke = Color(0xFF050607),
                    detailLine = Color(0xFFDDE3EA),
                    highlight = Color(0x8CFFFFFF),
                    strokeWidthFactor = 0.038f,
                    glossy = true
                )
            } else {
                PieceMaterial(
                    fillTop = Color(0xFF15171B),
                    fillMid = Color(0xFF0A0B0E),
                    fillBottom = Color(0xFF020203),
                    stroke = Color(0xFF000000),
                    detailLine = Color(0xFFE6EDF5),
                    highlight = Color(0x66FFFFFF),
                    strokeWidthFactor = 0.038f,
                    glossy = true
                )
            }

        }
    }

    fun DrawScope.drawChessComPiece(
        piece: Piece,
        center: Offset,
        sqSize: Float,
        style: PieceVisualStyle,
        scale: Float = 1f,
        elevatedShadow: Boolean = false
    ) {
        val mat = materialFor(piece.color, style)
        val unit = sqSize * 0.86f * scale
        val left = center.x - unit / 2f
        val top = center.y - unit / 2f

        // Ground contact shadow (stronger when dragged or sliding mid-air)
        drawOval(
            color = Color(if (elevatedShadow) 0x52000000 else 0x33000000),
            topLeft = Offset(
                center.x - unit * (if (elevatedShadow) 0.37f else 0.34f),
                top + unit * (if (elevatedShadow) 0.88f else 0.83f)
            ),
            size = Size(
                unit * (if (elevatedShadow) 0.74f else 0.68f),
                unit * (if (elevatedShadow) 0.14f else 0.11f)
            )
        )

        val fillBrush = Brush.linearGradient(
            colors = listOf(mat.fillTop, mat.fillMid, mat.fillBottom),
            start = Offset(left + unit * 0.22f, top + unit * 0.08f),
            end = Offset(left + unit * 0.82f, top + unit * 0.94f)
        )
        val strokeW = (unit * mat.strokeWidthFactor).coerceAtLeast(1.6f)
        val outlineStroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val detailStroke = Stroke(width = (strokeW * 0.72f).coerceAtLeast(1.2f), cap = StrokeCap.Round, join = StrokeJoin.Round)

        withTransform({
            translate(left = left, top = top)
        }) {
            val s = unit
            when (piece.type) {
                PieceType.PAWN -> drawPawn(s, fillBrush, mat, outlineStroke, detailStroke, style)
                PieceType.ROOK -> drawRook(s, fillBrush, mat, outlineStroke, detailStroke, style)
                PieceType.KNIGHT -> drawKnight(s, fillBrush, mat, outlineStroke, detailStroke, style)
                PieceType.BISHOP -> drawBishop(s, fillBrush, mat, outlineStroke, detailStroke, style)
                PieceType.QUEEN -> drawQueen(s, fillBrush, mat, outlineStroke, detailStroke, style)
                PieceType.KING -> drawKing(s, fillBrush, mat, outlineStroke, detailStroke, style)
            }
        }
    }

    /**
     * Extra per-material detail that the shared silhouettes would otherwise miss: stone veining,
     * carbon weave, machined sheen and the neon rim light. Drawn on top of a finished silhouette so
     * all ten-plus material sets keep one razor-sharp body with a distinct surface character.
     */
    private fun DrawScope.drawMaterialAccents(
        s: Float,
        mat: PieceMaterial,
        style: PieceVisualStyle,
        alphaScale: Float = 1f
    ) {
        when (style) {
            PieceVisualStyle.MARBLE, PieceVisualStyle.SANDSTONE_STONE, PieceVisualStyle.SLATE_STONE -> {
                val vein = mat.stroke.copy(alpha = mat.stroke.alpha * 0.34f * alphaScale)
                drawLine(vein, Offset(s * 0.30f, s * 0.46f), Offset(s * 0.52f, s * 0.60f), s * 0.014f, StrokeCap.Round)
                drawLine(vein, Offset(s * 0.52f, s * 0.60f), Offset(s * 0.70f, s * 0.55f), s * 0.010f, StrokeCap.Round)
                drawLine(vein, Offset(s * 0.36f, s * 0.78f), Offset(s * 0.62f, s * 0.86f), s * 0.008f, StrokeCap.Round)
            }
            PieceVisualStyle.CARBON_FIBER -> {
                val weave = mat.highlight.copy(alpha = mat.highlight.alpha * 0.42f * alphaScale)
                var d = s * 0.22f
                while (d < s * 0.90f) {
                    drawLine(weave, Offset(d, s * 0.90f), Offset(d + s * 0.16f, s * 0.74f), s * 0.006f)
                    d += s * 0.13f
                }
            }
            PieceVisualStyle.CHROME, PieceVisualStyle.GOLD_LEAF, PieceVisualStyle.BRONZE_ANTIQUE,
            PieceVisualStyle.ONYX_GLOSS, PieceVisualStyle.PORCELAIN -> {
                // Long machined specular streak down the left flank.
                drawLine(
                    mat.highlight.copy(alpha = mat.highlight.alpha * 0.75f * alphaScale),
                    Offset(s * 0.31f, s * 0.40f),
                    Offset(s * 0.27f, s * 0.74f),
                    s * 0.026f,
                    StrokeCap.Round
                )
            }
            PieceVisualStyle.NEON_GLOW -> {
                drawCircle(
                    color = mat.detailLine.copy(alpha = 0.30f * alphaScale),
                    radius = s * 0.10f,
                    center = Offset(s * 0.50f, s * 0.30f)
                )
                drawCircle(
                    color = mat.highlight.copy(alpha = mat.highlight.alpha * 0.9f * alphaScale),
                    radius = s * 0.032f,
                    center = Offset(s * 0.47f, s * 0.26f)
                )
            }
            PieceVisualStyle.FROST_ICE, PieceVisualStyle.LAPIS_GLASS, PieceVisualStyle.ROSE_GOLD,
            PieceVisualStyle.RUBY_RESIN, PieceVisualStyle.EMERALD_RESIN -> {
                // Translucent edge glow along the base.
                drawLine(
                    mat.detailLine.copy(alpha = 0.36f * alphaScale),
                    Offset(s * 0.26f, s * 0.88f),
                    Offset(s * 0.74f, s * 0.88f),
                    s * 0.018f,
                    StrokeCap.Round
                )
            }
            PieceVisualStyle.CARVED_IVORY -> {
                drawLine(
                    mat.stroke.copy(alpha = 0.22f * alphaScale),
                    Offset(s * 0.38f, s * 0.52f),
                    Offset(s * 0.62f, s * 0.48f),
                    s * 0.008f,
                    StrokeCap.Round
                )
            }
            else -> Unit
        }
    }

    private fun DrawScope.drawPawn(
        s: Float,
        fill: Brush,
        mat: PieceMaterial,
        outline: Stroke,
        detail: Stroke,
        style: PieceVisualStyle
    ) {
        val body = Path().apply {
            // Smooth Chess.com Neo/Staunton Pawn silhouette
            moveTo(s * 0.24f, s * 0.89f)
            lineTo(s * 0.76f, s * 0.89f)
            cubicTo(s * 0.76f, s * 0.79f, s * 0.67f, s * 0.74f, s * 0.62f, s * 0.68f)
            cubicTo(s * 0.59f, s * 0.61f, s * 0.57f, s * 0.52f, s * 0.58f, s * 0.45f)
            lineTo(s * 0.64f, s * 0.43f)
            cubicTo(s * 0.65f, s * 0.39f, s * 0.61f, s * 0.37f, s * 0.56f, s * 0.37f)
            lineTo(s * 0.44f, s * 0.37f)
            cubicTo(s * 0.39f, s * 0.37f, s * 0.35f, s * 0.39f, s * 0.36f, s * 0.43f)
            lineTo(s * 0.42f, s * 0.45f)
            cubicTo(s * 0.43f, s * 0.52f, s * 0.41f, s * 0.61f, s * 0.38f, s * 0.68f)
            cubicTo(s * 0.33f, s * 0.74f, s * 0.24f, s * 0.79f, s * 0.24f, s * 0.89f)
            close()
        }
        drawPath(body, brush = fill)
        drawPath(body, color = mat.stroke, style = outline)

        // Head sphere
        val headCenter = Offset(s * 0.50f, s * 0.27f)
        val headR = s * 0.135f
        drawCircle(brush = fill, radius = headR, center = headCenter)
        drawCircle(color = mat.stroke, radius = headR, center = headCenter, style = outline)

        // Subtle collar & base accent line
        drawLine(mat.detailLine, Offset(s * 0.31f, s * 0.81f), Offset(s * 0.69f, s * 0.81f), detail.width, StrokeCap.Round)
        // Specular highlight dot on pawn head
        drawCircle(mat.highlight, radius = headR * 0.32f, center = Offset(s * 0.45f, s * 0.23f))
        drawMaterialAccents(s, mat, style, alphaScale = 0.9f)
    }

    private fun DrawScope.drawRook(
        s: Float,
        fill: Brush,
        mat: PieceMaterial,
        outline: Stroke,
        detail: Stroke,
        style: PieceVisualStyle
    ) {
        val path = Path().apply {
            moveTo(s * 0.21f, s * 0.89f)
            lineTo(s * 0.79f, s * 0.89f)
            lineTo(s * 0.79f, s * 0.80f)
            lineTo(s * 0.71f, s * 0.74f)
            lineTo(s * 0.67f, s * 0.39f)
            lineTo(s * 0.76f, s * 0.32f)
            lineTo(s * 0.76f, s * 0.16f)
            // Crenellations (3 towers, 2 notches)
            lineTo(s * 0.64f, s * 0.16f)
            lineTo(s * 0.64f, s * 0.24f)
            lineTo(s * 0.56f, s * 0.24f)
            lineTo(s * 0.56f, s * 0.16f)
            lineTo(s * 0.44f, s * 0.16f)
            lineTo(s * 0.44f, s * 0.24f)
            lineTo(s * 0.36f, s * 0.24f)
            lineTo(s * 0.36f, s * 0.16f)
            lineTo(s * 0.24f, s * 0.16f)
            lineTo(s * 0.24f, s * 0.32f)
            lineTo(s * 0.33f, s * 0.39f)
            lineTo(s * 0.29f, s * 0.74f)
            lineTo(s * 0.21f, s * 0.80f)
            close()
        }
        drawPath(path, brush = fill)
        drawPath(path, color = mat.stroke, style = outline)

        // Architectural bands
        drawLine(mat.detailLine, Offset(s * 0.31f, s * 0.38f), Offset(s * 0.69f, s * 0.38f), detail.width, StrokeCap.Round)
        drawLine(mat.detailLine, Offset(s * 0.28f, s * 0.74f), Offset(s * 0.72f, s * 0.74f), detail.width, StrokeCap.Round)
        drawLine(mat.detailLine, Offset(s * 0.24f, s * 0.82f), Offset(s * 0.76f, s * 0.82f), detail.width, StrokeCap.Round)
        if (mat.glossy) {
            drawLine(mat.highlight, Offset(s * 0.38f, s * 0.44f), Offset(s * 0.36f, s * 0.68f), detail.width * 1.4f, StrokeCap.Round)
        }
        drawMaterialAccents(s, mat, style, alphaScale = 0.9f)
    }

    private fun DrawScope.drawKnight(
        s: Float,
        fill: Brush,
        mat: PieceMaterial,
        outline: Stroke,
        detail: Stroke,
        style: PieceVisualStyle
    ) {
        val horse = Path().apply {
            // Base
            moveTo(s * 0.21f, s * 0.89f)
            lineTo(s * 0.79f, s * 0.89f)
            lineTo(s * 0.79f, s * 0.80f)
            // Back of powerful arched neck & mane
            cubicTo(s * 0.78f, s * 0.56f, s * 0.76f, s * 0.32f, s * 0.62f, s * 0.20f)
            // Ear tip
            lineTo(s * 0.55f, s * 0.12f)
            lineTo(s * 0.49f, s * 0.19f)
            // Forehead down to sculpted muzzle
            cubicTo(s * 0.36f, s * 0.21f, s * 0.24f, s * 0.34f, s * 0.18f, s * 0.48f)
            // Nose / chin
            cubicTo(s * 0.16f, s * 0.54f, s * 0.21f, s * 0.59f, s * 0.28f, s * 0.56f)
            // Jawline tuck
            lineTo(s * 0.41f, s * 0.49f)
            cubicTo(s * 0.46f, s * 0.48f, s * 0.46f, s * 0.56f, s * 0.38f, s * 0.64f)
            // Chest sweep to base
            cubicTo(s * 0.28f, s * 0.71f, s * 0.22f, s * 0.76f, s * 0.21f, s * 0.89f)
            close()
        }
        drawPath(horse, brush = fill)
        drawPath(horse, color = mat.stroke, style = outline)

        // Eye & nostril + mane ridge + base trim
        drawCircle(mat.detailLine, radius = s * 0.032f, center = Offset(s * 0.38f, s * 0.32f))
        drawCircle(mat.detailLine, radius = s * 0.018f, center = Offset(s * 0.24f, s * 0.49f))
        val mane = Path().apply {
            moveTo(s * 0.59f, s * 0.26f)
            cubicTo(s * 0.68f, s * 0.39f, s * 0.69f, s * 0.56f, s * 0.68f, s * 0.75f)
        }
        drawPath(mane, color = mat.detailLine, style = detail)
        drawLine(mat.detailLine, Offset(s * 0.24f, s * 0.81f), Offset(s * 0.76f, s * 0.81f), detail.width, StrokeCap.Round)
        drawCircle(mat.highlight, radius = s * 0.035f, center = Offset(s * 0.46f, s * 0.27f))
        drawMaterialAccents(s, mat, style, alphaScale = 1f)
    }

    private fun DrawScope.drawBishop(
        s: Float,
        fill: Brush,
        mat: PieceMaterial,
        outline: Stroke,
        detail: Stroke,
        style: PieceVisualStyle
    ) {
        val body = Path().apply {
            moveTo(s * 0.20f, s * 0.89f)
            lineTo(s * 0.80f, s * 0.89f)
            cubicTo(s * 0.77f, s * 0.78f, s * 0.66f, s * 0.74f, s * 0.60f, s * 0.69f)
            // Mitre dome
            cubicTo(s * 0.71f, s * 0.55f, s * 0.69f, s * 0.33f, s * 0.50f, s * 0.21f)
            cubicTo(s * 0.31f, s * 0.33f, s * 0.29f, s * 0.55f, s * 0.40f, s * 0.69f)
            cubicTo(s * 0.34f, s * 0.74f, s * 0.23f, s * 0.78f, s * 0.20f, s * 0.89f)
            close()
        }
        drawPath(body, brush = fill)
        drawPath(body, color = mat.stroke, style = outline)

        // Top finial knob
        val knobCenter = Offset(s * 0.50f, s * 0.16f)
        drawCircle(brush = fill, radius = s * 0.06f, center = knobCenter)
        drawCircle(color = mat.stroke, radius = s * 0.06f, center = knobCenter, style = outline)

        // Iconic Chess.com diagonal mitre slash + cross + collar bands
        drawLine(mat.detailLine, Offset(s * 0.50f, s * 0.37f), Offset(s * 0.63f, s * 0.29f), detail.width * 1.15f, StrokeCap.Round)
        drawLine(mat.detailLine, Offset(s * 0.50f, s * 0.43f), Offset(s * 0.50f, s * 0.56f), detail.width, StrokeCap.Round)
        drawLine(mat.detailLine, Offset(s * 0.43f, s * 0.495f), Offset(s * 0.57f, s * 0.495f), detail.width, StrokeCap.Round)
        drawLine(mat.detailLine, Offset(s * 0.37f, s * 0.69f), Offset(s * 0.63f, s * 0.69f), detail.width, StrokeCap.Round)
        drawLine(mat.detailLine, Offset(s * 0.25f, s * 0.81f), Offset(s * 0.75f, s * 0.81f), detail.width, StrokeCap.Round)
        drawMaterialAccents(s, mat, style, alphaScale = 0.9f)
    }

    private fun DrawScope.drawQueen(
        s: Float,
        fill: Brush,
        mat: PieceMaterial,
        outline: Stroke,
        detail: Stroke,
        style: PieceVisualStyle
    ) {
        val crown = Path().apply {
            moveTo(s * 0.22f, s * 0.88f)
            lineTo(s * 0.78f, s * 0.88f)
            lineTo(s * 0.76f, s * 0.77f)
            lineTo(s * 0.86f, s * 0.31f)
            lineTo(s * 0.69f, s * 0.54f)
            lineTo(s * 0.67f, s * 0.23f)
            lineTo(s * 0.55f, s * 0.50f)
            lineTo(s * 0.50f, s * 0.19f)
            lineTo(s * 0.45f, s * 0.50f)
            lineTo(s * 0.33f, s * 0.23f)
            lineTo(s * 0.31f, s * 0.54f)
            lineTo(s * 0.14f, s * 0.31f)
            lineTo(s * 0.24f, s * 0.77f)
            close()
        }
        drawPath(crown, brush = fill)
        drawPath(crown, color = mat.stroke, style = outline)

        // 5 Royal coronet pearls
        val pearls = listOf(
            Offset(s * 0.14f, s * 0.28f),
            Offset(s * 0.32f, s * 0.20f),
            Offset(s * 0.50f, s * 0.16f),
            Offset(s * 0.68f, s * 0.20f),
            Offset(s * 0.86f, s * 0.28f)
        )
        pearls.forEach { pt ->
            drawCircle(brush = fill, radius = s * 0.048f, center = pt)
            drawCircle(color = mat.stroke, radius = s * 0.048f, center = pt, style = outline)
        }

        // Curved crown waist bands
        drawLine(mat.detailLine, Offset(s * 0.26f, s * 0.72f), Offset(s * 0.74f, s * 0.72f), detail.width, StrokeCap.Round)
        drawLine(mat.detailLine, Offset(s * 0.24f, s * 0.80f), Offset(s * 0.76f, s * 0.80f), detail.width, StrokeCap.Round)
        drawMaterialAccents(s, mat, style, alphaScale = 0.9f)
    }

    private fun DrawScope.drawKing(
        s: Float,
        fill: Brush,
        mat: PieceMaterial,
        outline: Stroke,
        detail: Stroke,
        style: PieceVisualStyle
    ) {
        // Royal Cross atop King
        val crossW = s * 0.06f
        drawRoundRect(
            brush = fill,
            topLeft = Offset(s * 0.50f - crossW / 2f, s * 0.09f),
            size = Size(crossW, s * 0.20f),
            cornerRadius = CornerRadius(s * 0.02f, s * 0.02f)
        )
        drawRoundRect(
            brush = fill,
            topLeft = Offset(s * 0.41f, s * 0.14f),
            size = Size(s * 0.18f, crossW),
            cornerRadius = CornerRadius(s * 0.02f, s * 0.02f)
        )
        drawLine(mat.stroke, Offset(s * 0.50f, s * 0.09f), Offset(s * 0.50f, s * 0.28f), outline.width * 1.1f, StrokeCap.Round)
        drawLine(mat.stroke, Offset(s * 0.41f, s * 0.165f), Offset(s * 0.59f, s * 0.165f), outline.width * 1.1f, StrokeCap.Round)

        // Sculpted Royal Lobed Crown Body
        val body = Path().apply {
            moveTo(s * 0.22f, s * 0.89f)
            lineTo(s * 0.78f, s * 0.89f)
            lineTo(s * 0.77f, s * 0.76f)
            // Right lobe
            cubicTo(s * 0.88f, s * 0.56f, s * 0.85f, s * 0.34f, s * 0.67f, s * 0.33f)
            cubicTo(s * 0.59f, s * 0.33f, s * 0.54f, s * 0.38f, s * 0.50f, s * 0.43f)
            // Left lobe
            cubicTo(s * 0.46f, s * 0.38f, s * 0.41f, s * 0.33f, s * 0.33f, s * 0.33f)
            cubicTo(s * 0.15f, s * 0.34f, s * 0.12f, s * 0.56f, s * 0.23f, s * 0.76f)
            close()
        }
        drawPath(body, brush = fill)
        drawPath(body, color = mat.stroke, style = outline)

        // Center ridge + crown base bands
        drawLine(mat.detailLine, Offset(s * 0.50f, s * 0.42f), Offset(s * 0.50f, s * 0.71f), detail.width, StrokeCap.Round)
        drawLine(mat.detailLine, Offset(s * 0.25f, s * 0.72f), Offset(s * 0.75f, s * 0.72f), detail.width, StrokeCap.Round)
        drawLine(mat.detailLine, Offset(s * 0.24f, s * 0.81f), Offset(s * 0.76f, s * 0.81f), detail.width, StrokeCap.Round)
        // Specular highlights on crown lobes
        drawCircle(mat.highlight, radius = s * 0.04f, center = Offset(s * 0.31f, s * 0.44f))
        drawCircle(mat.highlight, radius = s * 0.032f, center = Offset(s * 0.68f, s * 0.44f))
        drawMaterialAccents(s, mat, style, alphaScale = 0.9f)
    }
}
