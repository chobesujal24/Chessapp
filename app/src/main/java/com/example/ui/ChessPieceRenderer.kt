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
 * High-resolution procedural vector chess piece renderer modeled after Chess.com's iconic piece sets:
 * Neo, Classic, Wood, Glass, Alpha, Metal, Gothic, and Icy Sea.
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
                PieceType.PAWN -> drawPawn(s, fillBrush, mat, outlineStroke, detailStroke)
                PieceType.ROOK -> drawRook(s, fillBrush, mat, outlineStroke, detailStroke)
                PieceType.KNIGHT -> drawKnight(s, fillBrush, mat, outlineStroke, detailStroke)
                PieceType.BISHOP -> drawBishop(s, fillBrush, mat, outlineStroke, detailStroke)
                PieceType.QUEEN -> drawQueen(s, fillBrush, mat, outlineStroke, detailStroke)
                PieceType.KING -> drawKing(s, fillBrush, mat, outlineStroke, detailStroke)
            }
        }
    }

    private fun DrawScope.drawPawn(
        s: Float,
        fill: Brush,
        mat: PieceMaterial,
        outline: Stroke,
        detail: Stroke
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
    }

    private fun DrawScope.drawRook(
        s: Float,
        fill: Brush,
        mat: PieceMaterial,
        outline: Stroke,
        detail: Stroke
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
    }

    private fun DrawScope.drawKnight(
        s: Float,
        fill: Brush,
        mat: PieceMaterial,
        outline: Stroke,
        detail: Stroke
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
    }

    private fun DrawScope.drawBishop(
        s: Float,
        fill: Brush,
        mat: PieceMaterial,
        outline: Stroke,
        detail: Stroke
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
    }

    private fun DrawScope.drawQueen(
        s: Float,
        fill: Brush,
        mat: PieceMaterial,
        outline: Stroke,
        detail: Stroke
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
    }

    private fun DrawScope.drawKing(
        s: Float,
        fill: Brush,
        mat: PieceMaterial,
        outline: Stroke,
        detail: Stroke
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
    }
}
