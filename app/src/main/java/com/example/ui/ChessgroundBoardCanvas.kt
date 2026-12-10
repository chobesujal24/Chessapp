package com.example.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.chess.BookMoveEntry
import com.example.chess.ChessBoardEngine
import com.example.chess.ChessMove
import com.example.chess.ChessPosition
import com.example.chess.EngineEvaluation
import com.example.chess.GameReviewAnalyzer
import com.example.chess.HangingPieceMarker
import com.example.chess.MoveQuality
import com.example.chess.Piece
import com.example.chess.PieceColor
import com.example.chess.PieceSafetyState
import com.example.chess.formatMaiaBadge
import com.example.chess.formatMaiaWinProb
import com.example.chess.predictionArrows
import com.example.chess.Square
import com.example.chess.SquareControlStatus
import com.example.ui.components.NeumorphicWell
import com.example.ui.debug.recompositionDebugger
import com.example.ui.theme.AcasAppThemePalette
import com.example.ui.theme.AcasArrowPalettes
import com.example.ui.theme.AcasBoardThemes
import com.example.ui.theme.ArrowShapeStyle
import com.example.ui.theme.LocalAcasTheme
import com.example.ui.theme.MotionSpeedPreset
import com.example.ui.theme.PieceVisualStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

fun qualityColor(quality: MoveQuality): Color = Color(quality.colorHex)

fun qualityColor(quality: MoveQuality, @Suppress("UNUSED_PARAMETER") theme: AcasAppThemePalette): Color =
    Color(quality.colorHex)

@Composable
fun HorizontalEvalBar(
    scoreCpWhite: Int,
    mateIn: Int?,
    isEvalFresh: Boolean = true,
    maxPawnsScale: Int = 8,
    modifier: Modifier = Modifier,
    winProbWhite: Float? = null
) {
    val appTheme = LocalAcasTheme.current
    val scaleCp = (maxPawnsScale.coerceIn(4, 15) * 52.5).coerceAtLeast(210.0)
    val clampedWinProb = winProbWhite?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    val targetFraction = when {
        !isEvalFresh -> 0.5f
        clampedWinProb != null -> clampedWinProb.coerceIn(0.04f, 0.96f)
        mateIn != null -> if (GameReviewAnalyzer.mateIsWhiteWin(scoreCpWhite, mateIn)) 0.96f else 0.04f
        else -> (0.5 + 0.46 * tanh(scoreCpWhite / scaleCp)).toFloat().coerceIn(0.04f, 0.96f)
    }
    val heldTarget = remember { EvalBarTarget() }
    SideEffect { heldTarget.commit(isEvalFresh, targetFraction) }
    val whiteFraction by animateFloatAsState(
        targetValue = heldTarget.target(isEvalFresh, targetFraction),
        animationSpec = tween(durationMillis = 180),
        label = "eval_bar_anim"
    )
    val label = when {
        !isEvalFresh -> "…"
        clampedWinProb != null -> formatMaiaWinProb(clampedWinProb)
        mateIn != null -> GameReviewAnalyzer.formatCp(scoreCpWhite, mateIn)
        scoreCpWhite >= 0 -> "+${String.format(Locale.US, "%.2f", scoreCpWhite / 100.0)}"
        else -> String.format(Locale.US, "%.2f", scoreCpWhite / 100.0)
    }

    NeumorphicWell(
        cornerRadius = 12.dp,
        contentPadding = PaddingValues(2.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
            .testTag("horizontal_eval_bar")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(appTheme.neuWellFill)
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(whiteFraction)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFFF3F1EC), Color(0xFFD5D1C8))
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(1f)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF282623), Color(0xFF171614))
                            )
                        )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.45f)
                    .background(Brush.verticalGradient(listOf(appTheme.glassInnerSheen, Color.Transparent)))
            )
            val labelOnWhiteSide = if (clampedWinProb != null) clampedWinProb >= 0.5f else whiteFraction >= 0.55f
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (labelOnWhiteSide) Color(0xFF16161A) else Color(0xFFF2F1EE),
                modifier = Modifier
                    .align(if (labelOnWhiteSide) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 10.dp)
            )
        }
    }
}

@Composable
fun VerticalEvalBar(
    scoreCpWhite: Int,
    mateIn: Int?,
    orientationWhite: Boolean = true,
    isLiveActive: Boolean = true,
    maxPawnsScale: Int = 8,
    modifier: Modifier = Modifier,
    winProbWhite: Float? = null
) {
    val appTheme = LocalAcasTheme.current
    val scaleCp = (maxPawnsScale.coerceIn(4, 15) * 52.5).coerceAtLeast(210.0)
    val clampedWinProb = winProbWhite?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
    val targetWhiteFraction = when {
        !isLiveActive -> 0.50f
        clampedWinProb != null -> clampedWinProb.coerceIn(0.04f, 0.96f)
        mateIn != null -> if (GameReviewAnalyzer.mateIsWhiteWin(scoreCpWhite, mateIn)) 0.96f else 0.04f
        else -> (0.5 + 0.46 * tanh(scoreCpWhite / scaleCp)).toFloat().coerceIn(0.04f, 0.96f)
    }
    val heldTarget = remember { EvalBarTarget() }
    SideEffect { heldTarget.commit(isLiveActive, targetWhiteFraction) }
    val whiteFraction by animateFloatAsState(
        targetValue = heldTarget.target(isLiveActive, targetWhiteFraction),
        animationSpec = tween(durationMillis = 180),
        label = "vertical_eval_bar_anim"
    )
    val shortLabel = when {
        !isLiveActive -> "…"
        clampedWinProb != null -> formatMaiaWinProb(clampedWinProb, short = true)
        mateIn != null -> "M${abs(mateIn)}"
        abs(scoreCpWhite) >= 1000 -> String.format(Locale.US, "%.0f", abs(scoreCpWhite) / 100.0)
        else -> String.format(Locale.US, "%.1f", abs(scoreCpWhite) / 100.0)
    }
    val whiteWinning = when {
        !isLiveActive -> true
        clampedWinProb != null -> clampedWinProb >= 0.5f
        mateIn != null -> GameReviewAnalyzer.mateIsWhiteWin(scoreCpWhite, mateIn)
        else -> scoreCpWhite >= 0
    }
    val topIsBlack = orientationWhite
    val topFraction = if (topIsBlack) (1f - whiteFraction) else whiteFraction
    val topBg = if (topIsBlack) {
        Brush.horizontalGradient(listOf(Color(0xFF282725), Color(0xFF1B1A18)))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFFF5F3EE), Color(0xFFE0DDD4)))
    }
    val bottomBg = if (topIsBlack) {
        Brush.horizontalGradient(listOf(Color(0xFFF5F3EE), Color(0xFFE0DDD4)))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFF282725), Color(0xFF1B1A18)))
    }

    Box(
        modifier = modifier
            .width(26.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1C1B19))
            .border(1.dp, appTheme.outline.copy(alpha = 0.70f), RoundedCornerShape(8.dp))
            .testTag("vertical_live_eval_bar")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(topFraction.coerceIn(0.03f, 0.97f))
                    .background(topBg)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(bottomBg)
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(1.dp)
                .background(appTheme.tertiary.copy(alpha = 0.55f))
        )
        val labelAtBottom = (orientationWhite && whiteWinning) || (!orientationWhite && !whiteWinning)
        val labelColor = if (whiteWinning) Color(0xFF181715) else Color(0xFFF5F3EE)
        Text(
            text = shortLabel,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            color = labelColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .align(if (labelAtBottom) Alignment.BottomCenter else Alignment.TopCenter)
                .padding(vertical = 5.dp, horizontal = 1.dp)
        )
    }
}

@Composable
fun ChessgroundBoardCanvas(
    position: ChessPosition,
    evaluation: EngineEvaluation?,
    selectedSquare: Square?,
    legalTargets: List<Square>,
    lastMove: ChessMove?,
    highlightedThreatSquare: Square?,
    flipped: Boolean,
    ghostMode: Boolean,
    showHeatmap: Boolean,
    showMaiaArrow: Boolean,
    boardThemeId: String,
    customBoardFile: String = "",
    arrowPaletteId: String,
    arrowStyleId: String = "acas_gradient",
    pieceStyleId: String = "neo",
    motionSpeedId: String = "smooth",
    arrowOpacity: Float = 0.90f,
    arrowThicknessScale: Float = 1.0f,
    maxPvArrows: Int = 2,
    curvedKnightArrows: Boolean = true,
    showArrowRankBadges: Boolean = true,
    showArrowEvalLabels: Boolean = true,
    showPremoveArrow: Boolean = true,
    showOpponentMoveGuess: Boolean = true,
    renderMoveAsSquare: Boolean = false,
    onlySuggestPiece: Boolean = false,
    bookMoves: List<BookMoveEntry> = emptyList(),
    bookArrowOpacity: Float = 0.88f,
    hangingMarkers: List<HangingPieceMarker> = emptyList(),
    coachHighlightSquares: List<Square> = emptyList(),
    queuedPremove: ChessMove? = null,
    showBoardCoordinates: Boolean = true,
    showLegalMoveDots: Boolean = true,
    showLastMoveHighlight: Boolean = true,
    showMoveQualityBadges: Boolean = true,
    lastMoveQuality: MoveQuality? = null,
    opponentThreatMove: ChessMove? = null,
    showThreatArrow: Boolean = false,
    hapticFeedbackEnabled: Boolean = true,
    moveHistoryCount: Int = 0,
    canPremoveColor: PieceColor? = null,
    spriteCache: ChessComPieceSpriteCache? = null,
    onlineSpritesEnabled: Boolean = true,
    hintHighlightSquare: Square? = null,
    onSquareTap: (Square) -> Unit,
    onDragMove: ((Square, Square) -> Boolean)? = null,
    modifier: Modifier = Modifier
) {
    val appTheme = LocalAcasTheme.current
    val theme = remember(boardThemeId) { AcasBoardThemes.firstOrNull { it.id == boardThemeId } ?: AcasBoardThemes.first() }
    // Photographic material tile for this finish; null falls back to the procedural painter.
    val boardTextureBrush = rememberBoardTextureBrush(theme.surfaceStyle)
    val fullBoardImage = rememberFullBoardImage(theme.id, customBoardFile)
    val arrowPalette = remember(arrowPaletteId) { AcasArrowPalettes.firstOrNull { it.id == arrowPaletteId } ?: AcasArrowPalettes.first() }
    val arrowStyle = remember(arrowStyleId, renderMoveAsSquare) {
        if (renderMoveAsSquare) ArrowShapeStyle.COLORED_SQUARES else ArrowShapeStyle.fromId(arrowStyleId)
    }
    val pieceStyle = remember(pieceStyleId) { PieceVisualStyle.fromId(pieceStyleId) }
    val motionPreset = remember(motionSpeedId) { MotionSpeedPreset.fromId(motionSpeedId) }
    val haptics = LocalHapticFeedback.current

    // Trigger redraw automatically when Chess.com HD PNG sprites finish downloading
    val spriteRevision = if (spriteCache != null) {
        spriteCache.cacheRevision.collectAsStateWithLifecycle().value
    } else 0

    val currentPosition by rememberUpdatedState(position)
    val currentFlipped by rememberUpdatedState(flipped)
    val currentOnTap by rememberUpdatedState(onSquareTap)
    val currentOnDragMove by rememberUpdatedState(onDragMove)
    val currentHaptics by rememberUpdatedState(hapticFeedbackEnabled)
    val currentPremoveColor by rememberUpdatedState(canPremoveColor)
    val currentMotionPreset by rememberUpdatedState(motionPreset)

    val posFen = remember(position) { position.toFen() }
    val legalMovesNow = remember(position) { ChessBoardEngine.generateLegalMoves(position) }
    val currentLegalMoves by rememberUpdatedState(legalMovesNow)
    val legalUciSet = remember(legalMovesNow) { legalMovesNow.map { it.uci }.toHashSet() }
    val legalSet = remember(legalTargets) { legalTargets.map { it.index }.toSet() }
    val checkedKingSquare = remember(position) {
        if (ChessBoardEngine.isKingInCheck(position, position.sideToMove)) {
            ChessBoardEngine.findKing(position, position.sideToMove)
        } else null
    }

    // Track manual drag completion & move history depth so undo/drag-drop don't double-slide
    var lastDraggedPair by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var prevMoveCount by remember { mutableIntStateOf(moveHistoryCount) }

    // Bounded piece slide animation with synchronous key check to eliminate 1-frame destination flash
    val pieceSlideProgress = remember { Animatable(1f) }
    val animatedMoveKey = remember(lastMove, posFen, moveHistoryCount) {
        "${lastMove?.uci.orEmpty()}@$posFen#$moveHistoryCount"
    }
    var lastHandledMoveKey by remember { mutableStateOf(animatedMoveKey) }
    val isPendingForwardSlide = remember(
        animatedMoveKey,
        lastHandledMoveKey,
        moveHistoryCount,
        prevMoveCount,
        lastMove,
        lastDraggedPair,
        motionPreset
    ) {
        val dragged = lastDraggedPair
        val draggedMatch = lastMove != null &&
            dragged != null &&
            dragged.first == lastMove.from.index &&
            dragged.second == lastMove.to.index
        animatedMoveKey != lastHandledMoveKey &&
            lastMove != null &&
            lastMove.dropPiece == null &&
            moveHistoryCount > prevMoveCount &&
            !draggedMatch &&
            motionPreset != MotionSpeedPreset.INSTANT
    }

    LaunchedEffect(animatedMoveKey) {
        val isForwardMove = moveHistoryCount > prevMoveCount
        prevMoveCount = moveHistoryCount
        val draggedMatch = lastMove != null &&
            lastDraggedPair != null &&
            lastDraggedPair!!.first == lastMove.from.index &&
            lastDraggedPair!!.second == lastMove.to.index
        lastDraggedPair = null
        lastHandledMoveKey = animatedMoveKey

        if (lastMove != null &&
            lastMove.dropPiece == null &&
            isForwardMove &&
            !draggedMatch &&
            motionPreset != MotionSpeedPreset.INSTANT
        ) {
            pieceSlideProgress.snapTo(0f)
            pieceSlideProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = motionPreset.pieceDurationMs, easing = FastOutSlowInEasing)
            )
        } else {
            pieceSlideProgress.snapTo(1f)
        }
    }

    // Smooth arrow reveal animation tied once per fresh position once any arrow is ready,
    // avoiding a full blink-and-regrow every time PV #1 fluctuates during deepening.
    val isEvalFresh = evaluation != null && evaluation.fen == posFen
    val evalArrowKey = remember(evaluation, isEvalFresh) {
        val eval = evaluation
        if (!isEvalFresh || eval == null) {
            ""
        } else {
            val hasArrow = eval.pvLines.isNotEmpty() ||
                !eval.maiaPredictionUci.isNullOrBlank() ||
                !eval.opponentReplyUci.isNullOrBlank() ||
                !eval.premoveUci.isNullOrBlank()
            if (hasArrow) "${eval.fen}|1" else ""
        }
    }
    val arrowGrowProgress = remember { Animatable(1f) }
    LaunchedEffect(evalArrowKey) {
        if (evalArrowKey.isNotEmpty() && motionPreset.arrowDurationMs > 0) {
            arrowGrowProgress.snapTo(0f)
            arrowGrowProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = motionPreset.arrowDurationMs,
                    easing = FastOutSlowInEasing
                )
            )
        } else {
            arrowGrowProgress.snapTo(1f)
        }
    }

    // Interactive drag-and-drop and bounded snapback state
    val snapbackScope = rememberCoroutineScope()
    var draggingFrom by remember { mutableStateOf<Square?>(null) }
    var dragFingerOffset by remember { mutableStateOf(Offset.Zero) }
    var dragHoverSquare by remember { mutableStateOf<Square?>(null) }
    var dragLegalTargets by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var dragOutOfBounds by remember { mutableStateOf(false) }

    var snapbackSquare by remember { mutableStateOf<Square?>(null) }
    var snapbackPiece by remember { mutableStateOf<Piece?>(null) }
    var snapbackStartOffset by remember { mutableStateOf(Offset.Zero) }
    val snapbackProgress = remember { Animatable(1f) }
    var snapbackJob by remember { mutableStateOf<Job?>(null) }
    val dragMemory = remember { BoardDragMemory() }

    fun triggerSnapback(fromSq: Square, liftedOffset: Offset) {
        snapbackJob?.cancel()
        snapbackJob = null
        val piece = currentPosition.pieceAt(fromSq) ?: return
        val preset = currentMotionPreset
        if (preset == MotionSpeedPreset.INSTANT) {
            snapbackSquare = null
            snapbackPiece = null
            return
        }
        snapbackSquare = fromSq
        snapbackPiece = piece
        snapbackStartOffset = liftedOffset
        snapbackJob = snapbackScope.launch {
            snapbackProgress.snapTo(0f)
            snapbackProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = preset.pieceDurationMs, easing = FastOutSlowInEasing)
            )
            if (snapbackSquare == fromSq) {
                snapbackSquare = null
                snapbackPiece = null
            }
        }
    }

    // Reset snapback on every position/orientation change. An active drag survives an opponent
    // reply (premove drags) but is dropped on a flip or when its piece left the origin square.
    LaunchedEffect(posFen, flipped) {
        val keepDrag = keepDragAcrossPositionChange(
            flippedChanged = dragMemory.lastFlipped != null && dragMemory.lastFlipped != flipped,
            draggedPiece = dragMemory.piece,
            pieceOnOrigin = draggingFrom?.let { position.pieceAt(it) }
        )
        dragMemory.lastFlipped = flipped
        snapbackJob?.cancel()
        snapbackJob = null
        if (keepDrag) {
            // Targets were computed for the previous position.
            dragLegalTargets = emptySet()
        } else {
            draggingFrom = null
            dragMemory.piece = null
            dragHoverSquare = null
            dragLegalTargets = emptySet()
            dragOutOfBounds = false
        }
        snapbackSquare = null
        snapbackPiece = null
        snapbackProgress.snapTo(1f)
    }

    // Pre-allocated Paint & Path objects outside onDraw to guarantee zero GC stutter
    val coordPaint = remember {
        Paint().apply {
            isAntiAlias = true
            typeface = Typeface.DEFAULT_BOLD
        }
    }
    val badgePaint = remember {
        Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    }
    val reusablePath = remember { Path() }
    val glassBevelStroke = remember { Stroke(width = 0.8f) }

    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (ghostMode) cs.tertiary.copy(alpha = 0.65f) else cs.outlineVariant
        ),
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .recompositionDebugger("ChessBoard")
            .testTag("chessground_board_canvas")
    ) {
        val innerShape = remember { RoundedCornerShape(14.dp) }
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .clip(innerShape)
                .pointerInput(Unit) {
                    // Observe (never consume) each touch-down so a drag picks up the touched square.
                    awaitEachGesture {
                        dragMemory.downOffset = awaitFirstDown(requireUnconsumed = false).position
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val sqSize = size.width / 8f
                        if (sqSize <= 0f) return@detectTapGestures
                        val sq = offsetToSquare(offset, sqSize, currentFlipped)
                        if (currentHaptics) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnTap(sq)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            val sqSize = size.width / 8f
                            if (sqSize <= 0f) return@detectDragGestures
                            val down = dragMemory.downOffset
                            val sq = dragOriginSquare(down?.x, down?.y, startOffset.x, startOffset.y, sqSize, currentFlipped)
                            val p = currentPosition.pieceAt(sq)
                            val isOwnTurnPiece = p != null && p.color == currentPosition.sideToMove
                            val isPremoveDragPiece = p != null &&
                                currentPremoveColor != null &&
                                p.color == currentPremoveColor &&
                                currentPosition.sideToMove != currentPremoveColor

                            if ((isOwnTurnPiece || isPremoveDragPiece) &&
                                canDragBoardPiece(p?.color, currentPosition.sideToMove, currentPremoveColor)) {
                                snapbackJob?.cancel()
                                snapbackJob = null
                                snapbackSquare = null
                                snapbackPiece = null
                                draggingFrom = sq
                                dragMemory.piece = p
                                dragFingerOffset = startOffset
                                dragHoverSquare = sq
                                dragOutOfBounds = false
                                dragLegalTargets = if (isOwnTurnPiece) {
                                    currentLegalMoves
                                        .filter { it.from == sq && it.dropPiece == null }
                                        .map { it.to.index }
                                        .toSet()
                                } else {
                                    emptySet()
                                }
                                if (currentHaptics) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        },
                        onDrag = { change, dragAmount ->
                            if (draggingFrom != null) {
                                change.consume()
                                val sqSize = size.width / 8f
                                if (sqSize <= 0f) return@detectDragGestures
                                val next = Offset(
                                    dragFingerOffset.x + dragAmount.x,
                                    dragFingerOffset.y + dragAmount.y
                                )
                                dragFingerOffset = next
                                // Align hit-test point with the visual lifted piece center
                                val hitPoint = Offset(next.x, next.y - sqSize * 0.12f)
                                val out = hitPoint.x < -sqSize * 0.28f ||
                                    hitPoint.y < -sqSize * 0.28f ||
                                    hitPoint.x > size.width + sqSize * 0.28f ||
                                    hitPoint.y > size.height + sqSize * 0.28f
                                dragOutOfBounds = out
                                dragHoverSquare = if (out) null else offsetToSquare(
                                    Offset(
                                        hitPoint.x.coerceIn(0f, (size.width - 1f).coerceAtLeast(0f)),
                                        hitPoint.y.coerceIn(0f, (size.height - 1f).coerceAtLeast(0f))
                                    ),
                                    sqSize,
                                    currentFlipped
                                )
                            }
                        },
                        onDragEnd = {
                            val sqSize = size.width / 8f
                            val from = draggingFrom
                            val to = if (dragOutOfBounds) null else dragHoverSquare
                            val liftedPos = dragFingerOffset - Offset(0f, sqSize * 0.15f)
                            draggingFrom = null
                            dragMemory.piece = null
                            dragHoverSquare = null
                            dragLegalTargets = emptySet()
                            dragOutOfBounds = false
                            if (from != null && to != null && from != to) {
                                // A premove only queues the move. Do not suppress the eventual
                                // animation when the bot reply and premove are applied together.
                                lastDraggedPair = if (suppressSlideAfterDrag(currentPosition.sideToMove, currentPremoveColor)) {
                                    from.index to to.index
                                } else null
                                val moved = currentOnDragMove?.invoke(from, to) ?: false
                                if (!moved) {
                                    lastDraggedPair = null
                                    triggerSnapback(from, liftedPos)
                                } else if (currentHaptics) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            } else if (from != null) {
                                triggerSnapback(from, liftedPos)
                            }
                        },
                        onDragCancel = {
                            val sqSize = size.width / 8f
                            val from = draggingFrom
                            val liftedPos = dragFingerOffset - Offset(0f, sqSize * 0.15f)
                            draggingFrom = null
                            dragMemory.piece = null
                            dragHoverSquare = null
                            dragLegalTargets = emptySet()
                            dragOutOfBounds = false
                            if (from != null) {
                                triggerSnapback(from, liftedPos)
                            }
                        }
                    )
                }
        ) {
            // Read spriteRevision so Compose redraws when cached HD Chess.com sprites become ready
            @Suppress("UNUSED_VARIABLE")
            val rev = spriteRevision

            val sqSize = size.width / 8f
            coordPaint.textSize = sqSize * 0.19f
            badgePaint.textSize = sqSize * 0.19f

            val activeLegalDots = if (draggingFrom != null) dragLegalTargets else legalSet
            val slideT = if (isPendingForwardSlide) 0f else pieceSlideProgress.value.coerceIn(0f, 1f)
            val isSlidingPiece = lastMove != null && lastMove.dropPiece == null && (isPendingForwardSlide || slideT < 0.995f)
            val castleRookDestSq: Square? = if (isSlidingPiece && lastMove!!.isCastle) {
                val r = lastMove.from.rank
                if (lastMove.to.file == 6) Square(5, r) else if (lastMove.to.file == 2) Square(3, r) else null
            } else null

            val arrowProgress = arrowGrowProgress.value.coerceIn(0f, 1f)
            val visiblePvs = if (!ghostMode && isEvalFresh && evaluation != null && arrowProgress > 0.02f) {
                evaluation.pvLines
                    .take(maxPvArrows.coerceIn(1, 3))
                    .filter { pv ->
                        val uci = pv.movesUci.firstOrNull()
                        uci != null && uci in legalUciSet
                    }
            } else emptyList()

            // Generated material runs continuously across the whole board; the per-square
            // theme tints below repaint the checkerboard on top of the grain.
            if (fullBoardImage != null) {
                drawImage(fullBoardImage, dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)), filterQuality = FilterQuality.Medium)
            } else if (boardTextureBrush != null) {
                drawRect(brush = boardTextureBrush, topLeft = Offset.Zero, size = size)
            }

            // 1. Static Board Squares, Surface Finishes, Heatmaps, Last Move, Check Halo, Coordinates
            for (row in 0 until 8) {
                for (col in 0 until 8) {
                    val file = if (flipped) 7 - col else col
                    val rank = if (flipped) row else 7 - row
                    val sq = Square(file, rank)
                    val isLight = (file + rank) % 2 == 1
                    val topLeft = Offset(col * sqSize, row * sqSize)
                    val center = Offset(topLeft.x + sqSize / 2f, topLeft.y + sqSize / 2f)

                    val flatColor = if (isLight) theme.lightSquare else theme.darkSquare
                    if (fullBoardImage == null) drawRect(
                        color = if (boardTextureBrush != null) {
                            flatColor.copy(
                                alpha = if (isLight) {
                                    BoardTextureAtlas.TEXTURE_LIGHT_TINT_ALPHA
                                } else {
                                    BoardTextureAtlas.TEXTURE_DARK_TINT_ALPHA
                                }
                            )
                        } else {
                            flatColor
                        },
                        topLeft = topLeft,
                        size = Size(sqSize, sqSize)
                    )

                    // The procedural finish only runs when no photographic tile is available
                    // (decode failure / unmapped style) so the two never double up.
                    if (fullBoardImage == null && boardTextureBrush == null) {
                        drawBoardSquareSurface(
                            style = theme.surfaceStyle,
                            topLeft = topLeft,
                            squareSize = sqSize,
                            isLight = isLight,
                            finish = theme.finish,
                            bevelStroke = glassBevelStroke,
                            // Row-major seed so the grain/vein/speckle jitter follows board squares, not
                            // the on-screen position — flipping the board must not reshuffle textures.
                            seed = rank * 8 + file
                        )
                    }

                    if (!ghostMode && showHeatmap && isEvalFresh && evaluation != null) {
                        val heat = when (evaluation.squareControl[sq.index]) {
                            SquareControlStatus.SAFE -> appTheme.accentPrimary.copy(alpha = 0.22f)
                            SquareControlStatus.CONTESTED -> appTheme.tertiary.copy(alpha = 0.22f)
                            SquareControlStatus.ENEMY_CONTROLLED -> appTheme.danger.copy(alpha = 0.24f)
                            else -> null
                        }
                        if (heat != null) {
                            drawRect(color = heat, topLeft = topLeft, size = Size(sqSize, sqSize))
                        }
                    }

                    if (showLastMoveHighlight && lastMove != null && (sq == lastMove.from || sq == lastMove.to)) {
                        drawRect(
                            color = if (sq == lastMove.from) theme.highlightFrom else theme.highlightTo,
                            topLeft = topLeft,
                            size = Size(sqSize, sqSize)
                        )
                    }

                    if (queuedPremove != null && (sq == queuedPremove.from || sq == queuedPremove.to)) {
                        drawRect(
                            color = appTheme.premoveAccent.copy(alpha = 0.48f),
                            topLeft = topLeft,
                            size = Size(sqSize, sqSize)
                        )
                    }

                    if (selectedSquare == sq || draggingFrom == sq) {
                        drawRect(
                            color = appTheme.accentPrimary.copy(alpha = 0.42f),
                            topLeft = topLeft,
                            size = Size(sqSize, sqSize)
                        )
                    }

                    if (draggingFrom != null && dragHoverSquare == sq) {
                        drawRect(
                            color = if (sq.index in dragLegalTargets) appTheme.accentBright.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.14f),
                            topLeft = topLeft,
                            size = Size(sqSize, sqSize)
                        )
                        drawRect(
                            color = if (sq.index in dragLegalTargets) appTheme.accentBright else Color.White.copy(alpha = 0.45f),
                            topLeft = topLeft + Offset(2f, 2f),
                            size = Size(sqSize - 4f, sqSize - 4f),
                            style = Stroke(width = 3.5f)
                        )
                    }

                    if (checkedKingSquare == sq) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xE0D93838),
                                    Color(0x88C84242),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = sqSize * 0.62f
                            ),
                            radius = sqSize * 0.62f,
                            center = center
                        )
                    }

                    if (highlightedThreatSquare == sq) {
                        drawRect(
                            color = appTheme.danger.copy(alpha = 0.34f),
                            topLeft = topLeft,
                            size = Size(sqSize, sqSize)
                        )
                        drawRect(
                            color = appTheme.danger,
                            topLeft = topLeft + Offset(2f, 2f),
                            size = Size(sqSize - 4f, sqSize - 4f),
                            style = Stroke(width = 4f)
                        )
                    }

                    if (hintHighlightSquare == sq) {
                        drawRect(
                            color = appTheme.secondary.copy(alpha = 0.34f),
                            topLeft = topLeft,
                            size = Size(sqSize, sqSize)
                        )
                        drawRect(
                            color = appTheme.secondary,
                            topLeft = topLeft + Offset(2.5f, 2.5f),
                            size = Size(sqSize - 5f, sqSize - 5f),
                            style = Stroke(width = 4.5f)
                        )
                    }

                    if (showBoardCoordinates) {
                        if (col == 0) {
                            coordPaint.color = (if (isLight) theme.coordLight else theme.coordDark).toArgb()
                            drawContext.canvas.nativeCanvas.drawText(
                                "${rank + 1}",
                                topLeft.x + sqSize * 0.08f,
                                topLeft.y + sqSize * 0.24f,
                                coordPaint
                            )
                        }
                        if (row == 7) {
                            coordPaint.color = (if (isLight) theme.coordLight else theme.coordDark).toArgb()
                            drawContext.canvas.nativeCanvas.drawText(
                                "${'a' + file}",
                                topLeft.x + sqSize * 0.80f,
                                topLeft.y + sqSize * 0.92f,
                                coordPaint
                            )
                        }
                    }
                }
            }

            // 1.5 Z-Order Fix: COLORED_SQUARES mode renders beneath pieces so pieces stay crisp & readable
            if (arrowStyle == ArrowShapeStyle.COLORED_SQUARES && visiblePvs.isNotEmpty()) {
                visiblePvs.reversed().forEach { pv ->
                    val uci = pv.movesUci.firstOrNull() ?: return@forEach
                    val move = ChessMove.fromUci(uci) ?: return@forEach
                    if (move.dropPiece != null) return@forEach
                    val baseColor = when (pv.rank) {
                        1 -> arrowPalette.pv1
                        2 -> arrowPalette.pv2
                        else -> arrowPalette.pv3
                    }
                    val color = baseColor.copy(alpha = (baseColor.alpha * arrowOpacity).coerceIn(0.32f, 1f))
                    drawColoredSquareHighlight(
                        from = move.from,
                        to = move.to,
                        flipped = flipped,
                        sqSize = sqSize,
                        color = color,
                        progress = arrowProgress
                    )
                }
            }

            // 2. Stationary Pieces + Cleanly Layered Legal Move Dots / Capture Rings
            for (row in 0 until 8) {
                for (col in 0 until 8) {
                    val file = if (flipped) 7 - col else col
                    val rank = if (flipped) row else 7 - row
                    val sq = Square(file, rank)
                    val center = Offset(col * sqSize + sqSize / 2f, row * sqSize + sqSize / 2f)

                    val piece = position.pieceAt(sq)
                    val skipForSlide = isSlidingPiece && (sq == lastMove?.to || sq == castleRookDestSq)
                    val skipForDrag = draggingFrom == sq
                    val skipForSnapback = snapbackSquare == sq && snapbackPiece != null && snapbackProgress.value < 0.995f

                    if (piece != null && !skipForSlide && !skipForDrag && !skipForSnapback) {
                        drawBoardPiece(
                            piece = piece,
                            center = center,
                            sqSize = sqSize,
                            style = pieceStyle,
                            spriteCache = spriteCache,
                            onlineSpritesEnabled = onlineSpritesEnabled,
                            scale = 1f,
                            elevatedShadow = false
                        )
                    }

                    if (showLegalMoveDots && sq.index in activeLegalDots) {
                        if (piece != null) {
                            drawCircle(
                                color = appTheme.accentBright.copy(alpha = 0.78f),
                                radius = sqSize * 0.44f,
                                center = center,
                                style = Stroke(width = sqSize * 0.08f)
                            )
                        } else {
                            drawCircle(
                                color = appTheme.accentBright.copy(alpha = 0.62f),
                                radius = sqSize * 0.145f,
                                center = center
                            )
                        }
                    }
                }
            }

            // 3. Smoothly Sliding Pieces (Main Move + Standard/Chess960 Castling Rook)
            if (isSlidingPiece && lastMove != null) {
                val movedPiece = position.pieceAt(lastMove.to)
                if (movedPiece != null) {
                    val startCenter = squareCenter(lastMove.from, flipped, sqSize)
                    val endCenter = squareCenter(lastMove.to, flipped, sqSize)
                    val cur = Offset(
                        startCenter.x + (endCenter.x - startCenter.x) * slideT,
                        startCenter.y + (endCenter.y - startCenter.y) * slideT
                    )
                    val liftScale = 1f + sin(slideT * Math.PI).toFloat() * 0.08f
                    drawBoardPiece(
                        piece = movedPiece,
                        center = cur,
                        sqSize = sqSize,
                        style = pieceStyle,
                        spriteCache = spriteCache,
                        onlineSpritesEnabled = onlineSpritesEnabled,
                        scale = liftScale,
                        elevatedShadow = true
                    )
                }
                if (castleRookDestSq != null) {
                    val rookPiece = position.pieceAt(castleRookDestSq)
                    if (rookPiece != null) {
                        val rookStartFile = lastMove.castleRookFromFile
                            ?: if (lastMove.to.file == 6) 7 else 0
                        val rookFromSq = Square(rookStartFile, lastMove.from.rank)
                        val rStart = squareCenter(rookFromSq, flipped, sqSize)
                        val rEnd = squareCenter(castleRookDestSq, flipped, sqSize)
                        val rCur = Offset(
                            rStart.x + (rEnd.x - rStart.x) * slideT,
                            rStart.y + (rEnd.y - rStart.y) * slideT
                        )
                        drawBoardPiece(
                            piece = rookPiece,
                            center = rCur,
                            sqSize = sqSize,
                            style = pieceStyle,
                            spriteCache = spriteCache,
                            onlineSpritesEnabled = onlineSpritesEnabled,
                            scale = 1f,
                            elevatedShadow = false
                        )
                    }
                }
            }

            // 3.9 Pena-style contextual Coach highlight squares
            if (coachHighlightSquares.isNotEmpty()) {
                coachHighlightSquares.forEach { sq ->
                    val c = squareCenter(sq, flipped, sqSize)
                    val left = c.x - sqSize * 0.46f
                    val top = c.y - sqSize * 0.46f
                    val boxSide = sqSize * 0.92f
                    drawRoundRect(
                        color = Color(0x337C3AED),
                        topLeft = Offset(left, top),
                        size = Size(boxSide, boxSide),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(sqSize * 0.16f)
                    )
                    drawRoundRect(
                        color = Color(0xD98B5CF6),
                        topLeft = Offset(left, top),
                        size = Size(boxSide, boxSide),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(sqSize * 0.16f),
                        style = Stroke(width = sqSize * 0.065f)
                    )
                }
            }

            // 3.95 Polyglot / EPD White Opening Book Arrows (drawn beneath engine arrows)
            if (!ghostMode && bookMoves.isNotEmpty()) {
                val clampedAlpha = bookArrowOpacity.coerceIn(0.25f, 1.0f)
                val visibleBook = bookMoves.take(3)
                visibleBook.asReversed().forEachIndexed { revIdx, bm ->
                    val bMove = ChessMove.fromUci(bm.uci) ?: return@forEachIndexed
                    if (bMove.dropPiece != null) return@forEachIndexed
                    val isTop = revIdx == visibleBook.lastIndex
                    val a = if (isTop) clampedAlpha else (clampedAlpha * 0.70f)
                    if (onlySuggestPiece) {
                        val c = squareCenter(bMove.from, flipped, sqSize)
                        drawCircle(
                            color = Color.White.copy(alpha = a),
                            radius = sqSize * 0.42f,
                            center = c,
                            style = Stroke(width = sqSize * 0.06f)
                        )
                    } else {
                        drawAcasBoardArrow(
                            from = bMove.from,
                            to = bMove.to,
                            flipped = flipped,
                            sqSize = sqSize,
                            color = Color.White.copy(alpha = a),
                            strokeWidth = sqSize * (if (isTop) 0.16f else 0.12f) * arrowThicknessScale,
                            style = ArrowShapeStyle.ACAS_FLAT,
                            progress = 1f,
                            curvedKnight = curvedKnightArrows,
                            dashed = false,
                            badgeText = if (showArrowRankBadges || showArrowEvalLabels) bm.badgeText else null,
                            path = reusablePath,
                            badgePaint = badgePaint
                        )
                    }
                }
            }

            // 4. MultiPV, Opponent Reply, Premove & Threat Arrows (PV #1 cleanly on top)
            var pv1DestSqIndex = -1
            if (!ghostMode && isEvalFresh && evaluation != null && arrowProgress > 0.02f && onlySuggestPiece) {
                // Only Suggest Piece mode: highlight only the source square(s) without revealing target square
                evaluation.pvLines.take(maxPvArrows.coerceIn(1, 3)).asReversed().forEach { pv ->
                    val move = pv.movesUci.firstOrNull()?.let { ChessMove.fromUci(it) } ?: return@forEach
                    val idx = (pv.rank - 1).coerceAtLeast(0)
                    val baseCol = when (idx) { 0 -> arrowPalette.pv1; 1 -> arrowPalette.pv2; else -> arrowPalette.pv3 }
                    val c = squareCenter(move.from, flipped, sqSize)
                    val pad = sqSize * 0.45f
                    drawRoundRect(
                        color = baseCol.copy(alpha = (0.26f * arrowOpacity).coerceIn(0.12f, 0.40f)),
                        topLeft = Offset(c.x - pad, c.y - pad),
                        size = Size(pad * 2f, pad * 2f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(sqSize * 0.16f)
                    )
                    drawRoundRect(
                        color = baseCol.copy(alpha = (baseCol.alpha * arrowOpacity).coerceIn(0.45f, 1.0f)),
                        topLeft = Offset(c.x - pad, c.y - pad),
                        size = Size(pad * 2f, pad * 2f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(sqSize * 0.16f),
                        style = Stroke(width = sqSize * 0.075f)
                    )
                }
            } else if (!ghostMode && isEvalFresh && evaluation != null && arrowProgress > 0.02f) {
                // Draw Opponent Reply, Premove, Threat, Secondary PVs first -> PV #1 last so it sits on top!
                val predictions = predictionArrows(evaluation, showOpponentMoveGuess, showMaiaArrow)
                val oppMove = predictions.opponent?.let { ChessMove.fromUci(it) }
                if (oppMove != null && oppMove.dropPiece == null) {
                    val mColor = arrowPalette.maiaPrediction.copy(
                        alpha = (arrowPalette.maiaPrediction.alpha * arrowOpacity).coerceIn(0.32f, 0.94f)
                    )
                    drawAcasBoardArrow(
                        from = oppMove.from,
                        to = oppMove.to,
                        flipped = flipped,
                        sqSize = sqSize,
                        color = mColor,
                        strokeWidth = sqSize * 0.13f * arrowThicknessScale,
                        style = arrowStyle,
                        progress = arrowProgress,
                        curvedKnight = curvedKnightArrows,
                        dashed = true,
                        badgeText = if (showArrowRankBadges) "OPP" else null,
                        path = reusablePath,
                        badgePaint = badgePaint
                    )
                }

                val humanMove = predictions.humanStyle?.let { ChessMove.fromUci(it) }
                if (humanMove != null && humanMove.dropPiece == null) {
                    val humanColor = arrowPalette.humanPrediction.copy(
                        alpha = (arrowPalette.humanPrediction.alpha * arrowOpacity).coerceIn(0.32f, 0.94f)
                    )
                    drawAcasBoardArrow(
                        from = humanMove.from, to = humanMove.to, flipped = flipped, sqSize = sqSize,
                        color = humanColor, strokeWidth = sqSize * 0.13f * arrowThicknessScale,
                        style = arrowStyle, progress = arrowProgress, curvedKnight = curvedKnightArrows,
                        dashed = true,
                        badgeText = if (showArrowRankBadges || showArrowEvalLabels) formatMaiaBadge(evaluation.maiaConfidence) else null,
                        path = reusablePath, badgePaint = badgePaint
                    )
                }

                val pmMove = evaluation.premoveUci?.let { ChessMove.fromUci(it) }
                if (showPremoveArrow && pmMove != null && pmMove.dropPiece == null) {
                    val pmColor = arrowPalette.premove.copy(
                        alpha = (arrowPalette.premove.alpha * arrowOpacity).coerceIn(0.38f, 0.98f)
                    )
                    drawAcasBoardArrow(
                        from = pmMove.from,
                        to = pmMove.to,
                        flipped = flipped,
                        sqSize = sqSize,
                        color = pmColor,
                        strokeWidth = sqSize * 0.15f * arrowThicknessScale,
                        style = arrowStyle,
                        progress = arrowProgress,
                        curvedKnight = curvedKnightArrows,
                        dashed = false,
                        badgeText = if (showArrowRankBadges || showArrowEvalLabels) "PM" else null,
                        path = reusablePath,
                        badgePaint = badgePaint
                    )
                }

                if (showThreatArrow && opponentThreatMove != null && opponentThreatMove.dropPiece == null) {
                    val tColor = arrowPalette.threat.copy(
                        alpha = (arrowPalette.threat.alpha * arrowOpacity).coerceIn(0.35f, 0.95f)
                    )
                    drawAcasBoardArrow(
                        from = opponentThreatMove.from,
                        to = opponentThreatMove.to,
                        flipped = flipped,
                        sqSize = sqSize,
                        color = tColor,
                        strokeWidth = sqSize * 0.135f * arrowThicknessScale,
                        style = arrowStyle,
                        progress = arrowProgress,
                        curvedKnight = curvedKnightArrows,
                        dashed = true,
                        badgeText = if (showArrowRankBadges) "!" else null,
                        path = reusablePath,
                        badgePaint = badgePaint
                    )
                }

                visiblePvs.reversed().forEach { pv ->
                    val uci = pv.movesUci.firstOrNull() ?: return@forEach
                    val move = ChessMove.fromUci(uci) ?: return@forEach
                    if (move.dropPiece != null) return@forEach
                    if (pv.rank == 1) pv1DestSqIndex = move.to.index

                    val baseColor = when (pv.rank) {
                        1 -> arrowPalette.pv1
                        2 -> arrowPalette.pv2
                        else -> arrowPalette.pv3
                    }
                    val color = baseColor.copy(alpha = (baseColor.alpha * arrowOpacity).coerceIn(0.32f, 1f))
                    val strokeW = when (pv.rank) {
                        1 -> sqSize * 0.21f * arrowThicknessScale
                        2 -> sqSize * 0.155f * arrowThicknessScale
                        else -> sqSize * 0.12f * arrowThicknessScale
                    }
                    val label = when {
                        showArrowEvalLabels && (pv.rank == 1 || pv.policyProbability != null) -> pv.formattedScore
                        showArrowRankBadges && visiblePvs.size > 1 -> "${pv.rank}"
                        else -> null
                    }
                    if (arrowStyle == ArrowShapeStyle.COLORED_SQUARES) {
                        if (!label.isNullOrBlank() && arrowProgress > 0.7f) {
                            drawArrowBadgePill(squareCenter(move.to, flipped, sqSize), sqSize, label, color, badgePaint)
                        }
                    } else {
                        drawAcasBoardArrow(
                            from = move.from,
                            to = move.to,
                            flipped = flipped,
                            sqSize = sqSize,
                            color = color,
                            strokeWidth = strokeW,
                            style = arrowStyle,
                            progress = arrowProgress,
                            curvedKnight = curvedKnightArrows,
                            dashed = false,
                            badgeText = label,
                            path = reusablePath,
                            badgePaint = badgePaint
                        )
                    }
                }
            }

            // 4.9 Hanging / Capturable Piece Tactical Markers (top-left corner dot badge)
            if (!ghostMode && hangingMarkers.isNotEmpty() && !isSlidingPiece) {
                val markerR = sqSize * 0.155f
                hangingMarkers.forEach { hm ->
                    val center = squareCenter(hm.square, flipped, sqSize)
                    val mx = (center.x - sqSize * 0.34f).coerceIn(markerR + 2f, size.width - markerR - 2f)
                    val my = (center.y - sqSize * 0.34f).coerceIn(markerR + 2f, size.height - markerR - 2f)
                    val bg = when (hm.state) {
                        PieceSafetyState.HANGING_FRIENDLY -> Color(0xFFEF4444)
                        PieceSafetyState.HANGING_ENEMY -> Color(0xFFF59E0B)
                        PieceSafetyState.WINNING_CAPTURE -> Color(0xFF10B981)
                    }
                    drawCircle(color = Color(0x55000000), radius = markerR + 1.5f, center = Offset(mx, my + 1f))
                    drawCircle(color = bg, radius = markerR, center = Offset(mx, my))
                    drawCircle(color = Color.White.copy(alpha = 0.92f), radius = markerR, center = Offset(mx, my), style = Stroke(width = 1.4f))
                    badgePaint.color = android.graphics.Color.WHITE
                    badgePaint.textSize = sqSize * 0.19f
                    badgePaint.textAlign = android.graphics.Paint.Align.CENTER
                    badgePaint.isFakeBoldText = true
                    drawContext.canvas.nativeCanvas.drawText(
                        hm.label,
                        mx,
                        my + badgePaint.textSize * 0.34f,
                        badgePaint
                    )
                }
            }

            // 5. Move Quality Badge (crisp vector shapes matching Material 3 Review Badges)
            val qBadge = lastMoveQuality ?: if (isEvalFresh) evaluation?.lastMoveQuality else null
            if (showMoveQualityBadges && !ghostMode && lastMove != null && qBadge != null && !isSlidingPiece) {
                val destCenter = squareCenter(lastMove.to, flipped, sqSize)
                val badgeR = sqSize * 0.185f
                val collideWithPv1 = pv1DestSqIndex == lastMove.to.index
                val offsetX = if (collideWithPv1) -sqSize * 0.34f else sqSize * 0.34f
                val bx = (destCenter.x + offsetX).coerceIn(badgeR + 2f, size.width - badgeR - 2f)
                val by = (destCenter.y - sqSize * 0.34f).coerceIn(badgeR + 2f, size.height - badgeR - 2f)
                val badgeBg = qualityColor(qBadge)
                drawCircle(color = Color(0x55000000), radius = badgeR + 2f, center = Offset(bx, by + 1.5f))
                drawCircle(color = badgeBg, radius = badgeR, center = Offset(bx, by))
                drawCircle(color = Color.White.copy(alpha = 0.90f), radius = badgeR, center = Offset(bx, by), style = Stroke(width = 1.6f))
                val iconR = badgeR * 0.54f
                val glyphStroke = Stroke(width = (badgeR * 0.20f).coerceAtLeast(2f), cap = StrokeCap.Round, join = StrokeJoin.Round)
                when (qBadge) {
                    MoveQuality.BEST -> {
                        reusablePath.reset()
                        for (ptIdx in 0 until 10) {
                            val angle = -Math.PI / 2.0 + ptIdx * (Math.PI / 5.0)
                            val rad = if (ptIdx % 2 == 0) iconR * 1.05f else iconR * 0.46f
                            val px = bx + (cos(angle) * rad).toFloat()
                            val py = by + (sin(angle) * rad).toFloat()
                            if (ptIdx == 0) reusablePath.moveTo(px, py) else reusablePath.lineTo(px, py)
                        }
                        reusablePath.close()
                        drawPath(reusablePath, color = Color.White)
                    }
                    MoveQuality.EXCELLENT, MoveQuality.GOOD -> {
                        reusablePath.reset()
                        reusablePath.moveTo(bx - iconR * 0.68f, by + iconR * 0.04f)
                        reusablePath.lineTo(bx - iconR * 0.15f, by + iconR * 0.56f)
                        reusablePath.lineTo(bx + iconR * 0.72f, by - iconR * 0.48f)
                        drawPath(reusablePath, color = Color.White, style = glyphStroke)
                    }
                    MoveQuality.BOOK -> {
                        reusablePath.reset()
                        reusablePath.moveTo(bx - iconR * 0.78f, by - iconR * 0.42f)
                        reusablePath.lineTo(bx - iconR * 0.06f, by - iconR * 0.22f)
                        reusablePath.lineTo(bx - iconR * 0.06f, by + iconR * 0.55f)
                        reusablePath.lineTo(bx - iconR * 0.78f, by + iconR * 0.38f)
                        reusablePath.close()
                        reusablePath.moveTo(bx + iconR * 0.78f, by - iconR * 0.42f)
                        reusablePath.lineTo(bx + iconR * 0.06f, by - iconR * 0.22f)
                        reusablePath.lineTo(bx + iconR * 0.06f, by + iconR * 0.55f)
                        reusablePath.lineTo(bx + iconR * 0.78f, by + iconR * 0.38f)
                        reusablePath.close()
                        drawPath(reusablePath, color = Color.White)
                    }
                    MoveQuality.MISS -> {
                        val d = iconR * 0.58f
                        drawLine(Color.White, Offset(bx - d, by - d), Offset(bx + d, by + d), strokeWidth = glyphStroke.width, cap = StrokeCap.Round)
                        drawLine(Color.White, Offset(bx + d, by - d), Offset(bx - d, by + d), strokeWidth = glyphStroke.width, cap = StrokeCap.Round)
                    }
                    else -> {
                        badgePaint.color = android.graphics.Color.rgb(255, 255, 255)
                        badgePaint.textSize = sqSize * 0.185f
                        drawContext.canvas.nativeCanvas.drawText(
                            qBadge.badge,
                            bx,
                            by + badgePaint.textSize * 0.36f,
                            badgePaint
                        )
                    }
                }
            }

            // 6. Actively Dragged Floating Piece (or Spring Snapback Return) Above Everything
            val dFrom = draggingFrom
            if (dFrom != null) {
                val draggedPiece = position.pieceAt(dFrom)
                if (draggedPiece != null) {
                    drawBoardPiece(
                        piece = draggedPiece,
                        center = dragFingerOffset - Offset(0f, sqSize * 0.15f),
                        sqSize = sqSize,
                        style = pieceStyle,
                        spriteCache = spriteCache,
                        onlineSpritesEnabled = onlineSpritesEnabled,
                        scale = 1.22f,
                        elevatedShadow = true
                    )
                }
            } else {
                val sbSq = snapbackSquare
                val sbPiece = snapbackPiece
                val sbT = snapbackProgress.value.coerceIn(0f, 1f)
                if (sbSq != null && sbPiece != null && sbT < 0.995f) {
                    val targetCenter = squareCenter(sbSq, flipped, sqSize)
                    val curCenter = Offset(
                        snapbackStartOffset.x + (targetCenter.x - snapbackStartOffset.x) * sbT,
                        snapbackStartOffset.y + (targetCenter.y - snapbackStartOffset.y) * sbT
                    )
                    val curScale = 1.22f - 0.22f * sbT
                    drawBoardPiece(
                        piece = sbPiece,
                        center = curCenter,
                        sqSize = sqSize,
                        style = pieceStyle,
                        spriteCache = spriteCache,
                        onlineSpritesEnabled = onlineSpritesEnabled,
                        scale = curScale,
                        elevatedShadow = true
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawBoardPiece(
    piece: Piece,
    center: Offset,
    sqSize: Float,
    style: PieceVisualStyle,
    spriteCache: ChessComPieceSpriteCache?,
    onlineSpritesEnabled: Boolean,
    scale: Float,
    elevatedShadow: Boolean
) {
    val bmp = spriteCache?.getSprite(style, piece, onlineSpritesEnabled)
    if (bmp != null) {
        val unit = (sqSize * 0.90f * scale).coerceAtLeast(1f)
        val dstSize = unit.roundToInt().coerceAtLeast(1)
        val left = (center.x - unit / 2f).roundToInt()
        val top = (center.y - unit / 2f).roundToInt()
        if (elevatedShadow) {
            drawOval(
                color = Color(0x4A000000),
                topLeft = Offset(center.x - unit * 0.36f, top + unit * 0.86f),
                size = Size(unit * 0.72f, unit * 0.13f)
            )
        }
        drawImage(
            image = bmp,
            dstOffset = IntOffset(left, top),
            dstSize = IntSize(dstSize, dstSize),
            filterQuality = FilterQuality.High
        )
    } else {
        with(ChessPieceRenderer) {
            drawChessComPiece(
                piece = piece,
                center = center,
                sqSize = sqSize,
                style = style,
                scale = scale,
                elevatedShadow = elevatedShadow
            )
        }
    }
}

private fun DrawScope.drawColoredSquareHighlight(
    from: Square,
    to: Square,
    flipped: Boolean,
    sqSize: Float,
    color: Color,
    progress: Float
) {
    val start = squareCenter(from, flipped, sqSize)
    val fullEnd = squareCenter(to, flipped, sqSize)
    val fromTL = Offset(start.x - sqSize / 2f, start.y - sqSize / 2f)
    val toTL = Offset(fullEnd.x - sqSize / 2f, fullEnd.y - sqSize / 2f)
    drawRect(
        color = color.copy(alpha = (color.alpha * 0.34f * progress).coerceIn(0f, 0.52f)),
        topLeft = fromTL,
        size = Size(sqSize, sqSize)
    )
    drawRect(
        color = color.copy(alpha = (color.alpha * 0.48f * progress).coerceIn(0f, 0.68f)),
        topLeft = toTL,
        size = Size(sqSize, sqSize)
    )
    val inset = sqSize * 0.06f
    val cornerLen = sqSize * 0.24f
    val frameStroke = (sqSize * 0.065f).coerceAtLeast(3f)
    drawRoundRect(
        color = color.copy(alpha = (color.alpha * progress).coerceIn(0f, 1f)),
        topLeft = toTL + Offset(inset, inset),
        size = Size(sqSize - inset * 2f, sqSize - inset * 2f),
        cornerRadius = CornerRadius(sqSize * 0.12f, sqSize * 0.12f),
        style = Stroke(width = frameStroke)
    )
    val oStroke = color.copy(alpha = (color.alpha * 0.85f * progress).coerceIn(0f, 1f))
    drawLine(oStroke, fromTL + Offset(inset, inset), fromTL + Offset(inset + cornerLen, inset), frameStroke * 0.7f, StrokeCap.Round)
    drawLine(oStroke, fromTL + Offset(inset, inset), fromTL + Offset(inset, inset + cornerLen), frameStroke * 0.7f, StrokeCap.Round)
    drawLine(oStroke, fromTL + Offset(sqSize - inset, sqSize - inset), fromTL + Offset(sqSize - inset - cornerLen, sqSize - inset), frameStroke * 0.7f, StrokeCap.Round)
    drawLine(oStroke, fromTL + Offset(sqSize - inset, sqSize - inset), fromTL + Offset(sqSize - inset, sqSize - inset - cornerLen), frameStroke * 0.7f, StrokeCap.Round)
}

private fun offsetToSquare(offset: Offset, sqSize: Float, flipped: Boolean): Square =
    boardOffsetToSquare(offset.x, offset.y, sqSize, flipped)

/** Gesture bookkeeping that never needs to trigger recomposition or redraw. */
private class BoardDragMemory {
    var downOffset: Offset? = null
    var piece: Piece? = null
    var lastFlipped: Boolean? = null
}

private fun squareCenter(sq: Square, flipped: Boolean, sqSize: Float): Offset {
    val col = if (flipped) 7 - sq.file else sq.file
    val row = if (flipped) sq.rank else 7 - sq.rank
    return Offset(col * sqSize + sqSize / 2f, row * sqSize + sqSize / 2f)
}

private fun DrawScope.drawAcasBoardArrow(
    from: Square,
    to: Square,
    flipped: Boolean,
    sqSize: Float,
    color: Color,
    strokeWidth: Float,
    style: ArrowShapeStyle,
    progress: Float,
    curvedKnight: Boolean,
    dashed: Boolean,
    badgeText: String?,
    path: Path,
    badgePaint: Paint
) {
    val start = squareCenter(from, flipped, sqSize)
    val fullEnd = squareCenter(to, flipped, sqSize)

    if (style == ArrowShapeStyle.COLORED_SQUARES) {
        drawColoredSquareHighlight(from, to, flipped, sqSize, color, progress)
        if (!badgeText.isNullOrBlank() && progress > 0.7f) {
            drawArrowBadgePill(fullEnd, sqSize, badgeText, color, badgePaint)
        }
        return
    }

    val df = abs(from.file - to.file)
    val dr = abs(from.rank - to.rank)
    val isKnight = (df == 1 && dr == 2) || (df == 2 && dr == 1)

    val headWidth = (strokeWidth * 2.25f).coerceIn(sqSize * 0.34f, sqSize * 0.56f)
    val headHalfW = headWidth / 2f
    val headHeight = (strokeWidth * 2.05f).coerceIn(sqSize * 0.30f, sqSize * 0.48f)
    val tailColor = if (style == ArrowShapeStyle.ACAS_GRADIENT) color.copy(alpha = (color.alpha * 0.62f).coerceIn(0.22f, 0.92f)) else color
    val tipColor = color

    if (isKnight && curvedKnight) {
        // Animated 90-degree rounded-elbow Knight L-arrow progressing smoothly from start to tip
        val dxFull = fullEnd.x - start.x
        val dyFull = fullEnd.y - start.y
        val horizFirst = abs(dxFull) > abs(dyFull)
        val elbow = if (horizFirst) Offset(fullEnd.x, start.y) else Offset(start.x, fullEnd.y)

        val leg1Dx = elbow.x - start.x
        val leg1Dy = elbow.y - start.y
        val leg1Len = hypot(leg1Dx, leg1Dy).coerceAtLeast(1f)
        val u1x = leg1Dx / leg1Len
        val u1y = leg1Dy / leg1Len

        val leg2Dx = fullEnd.x - elbow.x
        val leg2Dy = fullEnd.y - elbow.y
        val leg2Len = hypot(leg2Dx, leg2Dy).coerceAtLeast(1f)
        val u2x = leg2Dx / leg2Len
        val u2y = leg2Dy / leg2Len

        val startOff = sqSize * 0.22f
        val tipOff = sqSize * 0.10f
        val pStart = Offset(start.x + u1x * startOff, start.y + u1y * startOff)
        val pTip = Offset(fullEnd.x - u2x * tipOff, fullEnd.y - u2y * tipOff)
        val pNeck = Offset(pTip.x - u2x * (headHeight * 0.94f), pTip.y - u2y * (headHeight * 0.94f))
        val cornerRadius = (sqSize * 0.24f).coerceAtMost(leg1Len * 0.35f)
        val preElbow = Offset(elbow.x - u1x * cornerRadius, elbow.y - u1y * cornerRadius)
        val postElbow = Offset(elbow.x + u2x * cornerRadius, elbow.y + u2y * cornerRadius)

        path.reset()
        path.moveTo(pStart.x, pStart.y)
        if (progress < 0.62f) {
            val leg1Frac = (progress / 0.62f).coerceIn(0.05f, 1f)
            val cur = Offset(
                pStart.x + (preElbow.x - pStart.x) * leg1Frac,
                pStart.y + (preElbow.y - pStart.y) * leg1Frac
            )
            path.lineTo(cur.x, cur.y)
        } else {
            val leg2Frac = ((progress - 0.62f) / 0.38f).coerceIn(0f, 1f)
            val curNeck = Offset(
                postElbow.x + (pNeck.x - postElbow.x) * leg2Frac,
                postElbow.y + (pNeck.y - postElbow.y) * leg2Frac
            )
            path.lineTo(preElbow.x, preElbow.y)
            path.quadraticTo(elbow.x, elbow.y, postElbow.x, postElbow.y)
            path.lineTo(curNeck.x, curNeck.y)
        }

        val dashEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(sqSize * 0.16f, sqSize * 0.11f), 0f) else null
        val brush = Brush.linearGradient(listOf(tailColor, tipColor), start = pStart, end = pTip)

        drawPath(
            path = path,
            color = Color(0x36000000),
            style = Stroke(width = strokeWidth + 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dashEffect)
        )
        if (style == ArrowShapeStyle.MINIMAL_OUTLINE) {
            drawPath(
                path = path,
                color = tipColor,
                style = Stroke(width = (strokeWidth * 0.34f).coerceAtLeast(3.5f), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dashEffect)
            )
        } else {
            drawPath(
                path = path,
                brush = brush,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dashEffect)
            )
        }

        if (progress >= 0.72f) {
            val headScale = ((progress - 0.72f) / 0.28f).coerceIn(0.25f, 1f)
            val px = -u2y
            val py = u2x
            val scaledH = headHeight * headScale
            val scaledHalfW = headHalfW * headScale
            val base = Offset(pTip.x - u2x * scaledH, pTip.y - u2y * scaledH)
            path.reset()
            path.moveTo(pTip.x, pTip.y)
            path.lineTo(base.x + px * scaledHalfW, base.y + py * scaledHalfW)
            path.lineTo(base.x - px * scaledHalfW, base.y - py * scaledHalfW)
            path.close()
            if (style == ArrowShapeStyle.MINIMAL_OUTLINE) {
                drawPath(path = path, color = Color(0x30101014))
                drawPath(path = path, color = tipColor, style = Stroke(width = 3.2f, join = StrokeJoin.Round))
            } else {
                drawPath(path = path, color = tipColor)
            }
        }
    } else if (dashed) {
        val dx = fullEnd.x - start.x
        val dy = fullEnd.y - start.y
        val dist = hypot(dx, dy)
        if (dist < 10f) return
        val ux = dx / dist
        val uy = dy / dist
        val px = -uy
        val py = ux
        val startOff = sqSize * 0.22f
        val tipOff = sqSize * 0.10f
        val effLen = (dist - startOff - tipOff).coerceAtLeast(headHeight * 1.1f) * progress
        if (effLen < headHeight * 0.65f) return

        val pStart = Offset(start.x + ux * startOff, start.y + uy * startOff)
        val pTip = Offset(pStart.x + ux * effLen, pStart.y + uy * effLen)
        val curHeadH = headHeight.coerceAtMost(effLen * 0.72f)
        val pBase = Offset(pTip.x - ux * curHeadH, pTip.y - uy * curHeadH)
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(sqSize * 0.16f, sqSize * 0.11f), 0f)

        path.reset()
        path.moveTo(pStart.x, pStart.y)
        path.lineTo(pBase.x, pBase.y)
        drawPath(
            path = path,
            color = Color(0x36000000),
            style = Stroke(width = strokeWidth + 2.4f, cap = StrokeCap.Round, pathEffect = dashEffect)
        )
        drawPath(
            path = path,
            color = tipColor,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, pathEffect = dashEffect)
        )

        path.reset()
        path.moveTo(pTip.x, pTip.y)
        path.lineTo(pBase.x + px * headHalfW, pBase.y + py * headHalfW)
        path.lineTo(pBase.x - px * headHalfW, pBase.y - py * headHalfW)
        path.close()
        drawPath(path = path, color = tipColor)
    } else {
        val dx = fullEnd.x - start.x
        val dy = fullEnd.y - start.y
        val fullDist = hypot(dx, dy)
        if (fullDist < 10f) return
        val ux = dx / fullDist
        val uy = dy / fullDist
        val px = -uy
        val py = ux

        val startOff = sqSize * 0.22f
        val tipOff = sqSize * 0.10f
        val effectiveLen = (fullDist - startOff - tipOff).coerceAtLeast(headHeight * 1.05f) * progress
        if (effectiveLen < headHeight * 0.65f) return

        val sx = start.x + ux * startOff
        val sy = start.y + uy * startOff
        val tx = sx + ux * effectiveLen
        val ty = sy + uy * effectiveLen

        val curHeadH = headHeight.coerceAtMost(effectiveLen * 0.72f)
        val bx = tx - ux * curHeadH
        val by = ty - uy * curHeadH
        val halfS = strokeWidth / 2f
        val angleDeg = Math.toDegrees(atan2(uy.toDouble(), ux.toDouble())).toFloat()

        path.reset()
        path.arcTo(
            rect = Rect(sx - halfS, sy - halfS, sx + halfS, sy + halfS),
            startAngleDegrees = angleDeg + 90f,
            sweepAngleDegrees = 180f,
            forceMoveTo = false
        )
        path.lineTo(bx - px * halfS, by - py * halfS)
        path.lineTo(bx - px * headHalfW, by - py * headHalfW)
        path.lineTo(tx, ty)
        path.lineTo(bx + px * headHalfW, by + py * headHalfW)
        path.lineTo(bx + px * halfS, by + py * halfS)
        path.close()

        when (style) {
            ArrowShapeStyle.MINIMAL_OUTLINE -> {
                drawPath(path = path, color = Color(0x2E101014))
                drawPath(
                    path = path,
                    color = tipColor,
                    style = Stroke(width = (strokeWidth * 0.24f).coerceAtLeast(3.0f), join = StrokeJoin.Round)
                )
            }
            ArrowShapeStyle.ACAS_FLAT -> {
                drawPath(path = path, color = Color(0x36000000), style = Stroke(width = 3.0f, join = StrokeJoin.Round))
                drawPath(path = path, color = tipColor)
            }
            else -> {
                val arrowBrush = Brush.linearGradient(
                    colors = listOf(tailColor, tipColor),
                    start = Offset(sx, sy),
                    end = Offset(tx, ty)
                )
                drawPath(path = path, color = Color(0x38000000), style = Stroke(width = 3.4f, join = StrokeJoin.Round))
                drawPath(path = path, brush = arrowBrush)
                drawPath(
                    path = path,
                    color = Color.White.copy(alpha = 0.22f),
                    style = Stroke(width = 1.2f, join = StrokeJoin.Round)
                )
            }
        }
    }

    if (!badgeText.isNullOrBlank() && progress > 0.78f) {
        drawArrowBadgePill(fullEnd, sqSize, badgeText, tipColor, badgePaint)
    }
}

private fun DrawScope.drawArrowBadgePill(
    destCenter: Offset,
    sqSize: Float,
    text: String,
    accentColor: Color,
    badgePaint: Paint
) {
    badgePaint.textSize = sqSize * (if (text.length > 2) 0.145f else 0.17f)
    val textW = badgePaint.measureText(text)
    val padH = sqSize * 0.08f
    val pillW = (textW + padH * 2f).coerceAtLeast(sqSize * 0.28f)
    val pillH = sqSize * 0.25f
    val cx = (destCenter.x + sqSize * 0.26f).coerceIn(pillW / 2f + 2f, size.width - pillW / 2f - 2f)
    val cy = (destCenter.y - sqSize * 0.30f).coerceIn(pillH / 2f + 2f, size.height - pillH / 2f - 2f)
    val topLeft = Offset(cx - pillW / 2f, cy - pillH / 2f)
    val cr = CornerRadius(pillH / 2f, pillH / 2f)

    drawRoundRect(
        color = Color(0xE8181614),
        topLeft = topLeft,
        size = Size(pillW, pillH),
        cornerRadius = cr
    )
    drawRoundRect(
        color = accentColor.copy(alpha = 0.95f),
        topLeft = topLeft,
        size = Size(pillW, pillH),
        cornerRadius = cr,
        style = Stroke(width = 2.0f)
    )
    badgePaint.color = android.graphics.Color.rgb(248, 248, 246)
    drawContext.canvas.nativeCanvas.drawText(
        text,
        cx,
        cy + badgePaint.textSize * 0.35f,
        badgePaint
    )
}
