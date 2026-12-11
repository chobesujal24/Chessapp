package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chess.GameReviewAnalyzer
import com.example.chess.GameReviewSubMode
import com.example.chess.GameReviewUiState
import com.example.chess.MoveQuality
import com.example.chess.ReviewedMove
import com.example.chess.formatMaiaWinProb
import com.example.coach.NpcPersona
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Tactile spring press micro-interaction for modern native Material 3 buttons & cards.
 */
fun Modifier.springPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.96f
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "spring_press_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Clean Pure Material 3 Dynamic Color horizontal evaluation bar with spring-animated balance.
 */
@Composable
fun MaterialEvalBar(
    scoreCpWhite: Int,
    mateIn: Int?,
    isEvalFresh: Boolean = true,
    maxPawnsScale: Int = 8,
    modifier: Modifier = Modifier,
    winProbWhite: Float? = null
) {
    val cs = MaterialTheme.colorScheme
    val isDarkTheme = cs.surface.luminance() < 0.5f
    val whiteSideColor = if (isDarkTheme) cs.inverseSurface else cs.surfaceContainerLowest
    val whiteSideText = if (isDarkTheme) cs.inverseOnSurface else cs.onSurface
    val blackSideColor = if (isDarkTheme) cs.surfaceContainerHighest else cs.inverseSurface
    val blackSideText = if (isDarkTheme) cs.onSurface else cs.inverseOnSurface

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
        label = "m3_eval_bar"
    )
    val label = when {
        !isEvalFresh -> "…"
        clampedWinProb != null -> formatMaiaWinProb(clampedWinProb)
        else -> GameReviewAnalyzer.formatCp(scoreCpWhite, mateIn)
    }
    val whiteAdvantage = when {
        clampedWinProb != null -> clampedWinProb >= 0.5f
        mateIn != null -> GameReviewAnalyzer.mateIsWhiteWin(scoreCpWhite, mateIn)
        else -> scoreCpWhite >= 0
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = blackSideColor,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
            .testTag("m3_eval_bar")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(whiteFraction)
                        .background(whiteSideColor)
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(1f)
                        .background(blackSideColor)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(1.5.dp)
                    .fillMaxHeight()
                    .background(cs.primary.copy(alpha = 0.55f))
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = if (whiteAdvantage) whiteSideText else blackSideText,
                modifier = Modifier
                    .align(if (whiteAdvantage) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 10.dp)
            )
        }
    }
}

/**
 * Crisp 10-tier circular move classification badge using Material Vector Icons for
 * Best (Star), Excellent (ThumbUp), Good (Check), Book (MenuBook), Miss (Close)
 * and crisp bold typography for Brilliant (!!), Great (!), Inaccuracy (?!), Mistake (?), Blunder (??).
 */
@Composable
fun MoveClassificationBadge(
    quality: MoveQuality,
    size: Dp = 26.dp,
    modifier: Modifier = Modifier
) {
    val bg = qualityColor(quality)
    val iconSize = size * 0.60f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
    ) {
        when (quality) {
            MoveQuality.BEST -> Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = quality.label,
                tint = Color.White,
                modifier = Modifier.size(iconSize)
            )
            MoveQuality.EXCELLENT -> Icon(
                imageVector = Icons.Filled.ThumbUp,
                contentDescription = quality.label,
                tint = Color.White,
                modifier = Modifier.size(iconSize * 0.92f)
            )
            MoveQuality.GOOD -> Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = quality.label,
                tint = Color.White,
                modifier = Modifier.size(iconSize)
            )
            MoveQuality.BOOK -> Icon(
                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = quality.label,
                tint = Color.White,
                modifier = Modifier.size(iconSize * 0.92f)
            )
            MoveQuality.MISS -> Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = quality.label,
                tint = Color.White,
                modifier = Modifier.size(iconSize)
            )
            else -> Text(
                text = quality.badge,
                color = Color.White,
                fontSize = (size.value * 0.45f).sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.5).sp,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

/**
 * Modern Material 3 Dynamic Color Interactive Advantage Graph.
 * Supports tap & horizontal drag scrubbing to jump to any ply with colored key-moment dots.
 */
@Composable
fun InteractiveAdvantageGraph(
    reviewedMoves: List<ReviewedMove>,
    currentPlyIndex: Int,
    onJumpToPly: (Int) -> Unit,
    height: Dp = 88.dp,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val isDarkTheme = cs.surface.luminance() < 0.5f
    val graphTrackBg = if (isDarkTheme) cs.surfaceContainerHighest else cs.surfaceContainerHigh
    val whiteRegionTop = if (isDarkTheme) cs.inverseSurface.copy(alpha = 0.92f) else cs.surfaceContainerLowest
    val whiteRegionBottom = if (isDarkTheme) cs.primaryContainer.copy(alpha = 0.78f) else cs.primaryContainer.copy(alpha = 0.60f)
    val curveStrokeColor = cs.primary
    val midLineColor = cs.outline.copy(alpha = 0.48f)
    val dotHaloColor = cs.surface

    // Chart context: title + honest readout of what the curve shows.
    val balancedGame = reviewedMoves.size >= 4 && run {
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        reviewedMoves.forEach { mv ->
            val w = mv.winPctAfterWhite.toFloat()
            if (w < lo) lo = w
            if (w > hi) hi = w
        }
        (hi - lo) < 12f
    }
    val graphContext = when {
        reviewedMoves.isEmpty() -> "No game loaded"
        balancedGame -> "Balanced game \u00b7 eval stayed level"
        else -> "Tap or drag to jump to a move"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = graphTrackBg,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .testTag("review_advantage_graph")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Advantage",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = graphContext,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(reviewedMoves.size) {
                    if (reviewedMoves.isEmpty()) return@pointerInput
                    detectTapGestures { offset ->
                        val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val ply = if (reviewedMoves.size <= 1) 1 else (1 + (ratio * (reviewedMoves.size - 1)).roundToInt()).coerceIn(1, reviewedMoves.size)
                        onJumpToPly(ply)
                    }
                }
                .pointerInput(reviewedMoves.size) {
                    if (reviewedMoves.isEmpty()) return@pointerInput
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val ratio = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val ply = if (reviewedMoves.size <= 1) 1 else (1 + (ratio * (reviewedMoves.size - 1)).roundToInt()).coerceIn(1, reviewedMoves.size)
                        onJumpToPly(ply)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val midY = size.height / 2f
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

                if (reviewedMoves.isEmpty()) {
                    drawLine(
                        color = midLineColor,
                        start = Offset(0f, midY),
                        end = Offset(size.width, midY),
                        strokeWidth = 1.5f,
                        pathEffect = dashEffect
                    )
                    return@Canvas
                }

                val count = reviewedMoves.size
                val stepX = if (count <= 1) size.width else size.width / (count - 1).toFloat()

                val points = reviewedMoves.mapIndexed { idx, mv ->
                    val winFrac = (mv.winPctAfterWhite / 100.0).toFloat().coerceIn(0.04f, 0.96f)
                    val x = if (count == 1) size.width else idx * stepX
                    val y = size.height * (1f - winFrac)
                    Offset(x, y)
                }

                val curve = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 1 until points.size) {
                        val prev = points[i - 1]
                        val curr = points[i]
                        val midX = (prev.x + curr.x) / 2f
                        cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                    }
                }

                val whiteFill = Path().apply {
                    addPath(curve)
                    lineTo(points.last().x, size.height)
                    lineTo(points.first().x, size.height)
                    close()
                }

                // Tonal Material 3 White-advantage fill below curve
                drawPath(
                    path = whiteFill,
                    brush = Brush.verticalGradient(
                        colors = listOf(whiteRegionTop, whiteRegionBottom),
                        startY = 0f,
                        endY = size.height
                    )
                )

                // Equality midline
                drawLine(
                    color = midLineColor,
                    start = Offset(0f, midY),
                    end = Offset(size.width, midY),
                    strokeWidth = 1.4f,
                    pathEffect = dashEffect
                )

                // Smooth primary curve stroke
                drawPath(
                    path = curve,
                    color = curveStrokeColor,
                    style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // Colored dots for key moments along the advantage curve (matching reference clarity)
                reviewedMoves.forEachIndexed { idx, mv ->
                    if (mv.quality.isKeyMoment) {
                        val pt = points[idx]
                        drawCircle(color = dotHaloColor, radius = 5.4f, center = pt)
                        drawCircle(color = qualityColor(mv.quality), radius = 3.9f, center = pt)
                    }
                }

                // Active ply vertical cursor line & glowing marker
                if (currentPlyIndex in 1..count) {
                    val activeIdx = currentPlyIndex - 1
                    val activePt = points[activeIdx]
                    drawLine(
                        color = curveStrokeColor.copy(alpha = 0.72f),
                        start = Offset(activePt.x, 0f),
                        end = Offset(activePt.x, size.height),
                        strokeWidth = 2.2f
                    )
                    drawCircle(color = curveStrokeColor, radius = 6.2f, center = activePt)
                    drawCircle(color = dotHaloColor, radius = 2.8f, center = activePt)
                }
            }
            // Eval axis labels: White advantage on top, equality mid, Black below.
            Text(
                text = "+",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.align(Alignment.TopStart).padding(start = 7.dp, top = 1.dp)
            )
            Text(
                text = "0",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 7.dp)
            )
            Text(
                text = "\u2212",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 7.dp, bottom = 1.dp)
            )
        }
        }
    }
}

/**
 * Animated Material 3 Coach commentary bar directly above the board in Move-by-Move Review.
 * Supports Show (PV line), Best (best-move highlight), and Retry (interactive takeback).
 */
@Composable
fun GameReviewCoachBar(
    persona: NpcPersona,
    reviewState: GameReviewUiState,
    onToggleShow: () -> Unit,
    onStepShowLine: (Int) -> Unit,
    onToggleBest: () -> Unit,
    onStartRetry: () -> Unit,
    onExitSubMode: () -> Unit,
    onNextMove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val move: ReviewedMove? = reviewState.currentReviewedMove

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.75f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("review_coach_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, cs.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Image(
                        painter = painterResource(id = persona.avatarRes),
                        contentDescription = persona.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                AnimatedContent(
                    targetState = Triple(reviewState.currentPlyIndex, reviewState.subMode, reviewState.retryFeedback),
                    transitionSpec = {
                        (fadeIn(tween(180)) + slideInVertically(
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                        ) { it / 6 }) togetherWith
                            (fadeOut(tween(120)) + slideOutVertically { -it / 8 })
                    },
                    label = "coach_ply_transition",
                    modifier = Modifier.weight(1f)
                ) { (_, subMode, fb) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (move == null) {
                            Text(
                                text = "${reviewState.whiteName} vs ${reviewState.blackName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    if (reviewState.openingName.isNotBlank()) append("${reviewState.openingName} · ")
                                    append("Step through moves or tap Key Moment to jump to turning points.")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (subMode == GameReviewSubMode.RETRY_ATTEMPT) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (fb?.succeeded == true) Icons.Filled.CheckCircle else Icons.Filled.Replay,
                                    contentDescription = null,
                                    tint = if (fb?.succeeded == true) qualityColor(MoveQuality.BEST) else cs.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = when {
                                        fb == null -> "Retry: Beat ${move.san}"
                                        fb.succeeded -> "Solved with ${fb.attemptedSan}!"
                                        else -> "Try Again (${fb.attemptedSan})"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = fb?.message
                                    ?: "Play a stronger move on the board for ${move.mover.displayName()}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MoveClassificationBadge(quality = move.quality, size = 24.dp)
                                Text(
                                    text = move.coachHeadline,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = cs.secondaryContainer
                                ) {
                                    Text(
                                        text = GameReviewAnalyzer.formatCp(move.evalAfterCpWhite, move.mateAfter),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = cs.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            val subCaption = when (subMode) {
                                GameReviewSubMode.SHOWING_BEST ->
                                    "Best move was ${move.bestMoveSan}. Arrow highlights the strongest option."
                                GameReviewSubMode.SHOWING_LINE -> {
                                    val lineStr = move.bestLineSan.take(4).joinToString(" ")
                                    "Best line (${reviewState.showLineStep}/${move.bestLineUci.size}): $lineStr"
                                }
                                else -> move.coachExplanation
                            }
                            Text(
                                text = subCaption,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Contextual Coach Action Pills: Show | Best | Retry
            if (move != null) {
                when (reviewState.subMode) {
                    GameReviewSubMode.SHOWING_LINE -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { onStepShowLine(-1) },
                                enabled = reviewState.showLineStep > 1,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("review_line_prev")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous line move", modifier = Modifier.size(18.dp))
                                Text("Prev")
                            }
                            FilledTonalButton(
                                onClick = { onStepShowLine(1) },
                                enabled = reviewState.showLineStep < move.bestLineUci.size,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("review_line_next")
                            ) {
                                Text("Next")
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next line move", modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.weight(1f))
                            OutlinedButton(
                                onClick = onExitSubMode,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("review_line_exit")
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Exit")
                            }
                        }
                    }

                    GameReviewSubMode.RETRY_ATTEMPT -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onToggleBest,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("review_retry_reveal_best")
                            ) {
                                Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Show Best")
                            }
                            Spacer(Modifier.weight(1f))
                            if (reviewState.retryFeedback?.succeeded == true) {
                                val contInteraction = remember { MutableInteractionSource() }
                                Button(
                                    onClick = onNextMove,
                                    interactionSource = contInteraction,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .springPressScale(contInteraction)
                                        .testTag("review_retry_continue")
                                ) {
                                    Text("Next Move")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onExitSubMode,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("review_retry_cancel")
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }

                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val showBestActive = reviewState.subMode == GameReviewSubMode.SHOWING_BEST
                            if (move.bestLineUci.isNotEmpty()) {
                                val showInteraction = remember { MutableInteractionSource() }
                                FilledTonalButton(
                                    onClick = onToggleShow,
                                    interactionSource = showInteraction,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .springPressScale(showInteraction)
                                        .testTag("review_coach_show")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Show", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            val bestInteraction = remember { MutableInteractionSource() }
                            if (showBestActive) {
                                Button(
                                    onClick = onToggleBest,
                                    interactionSource = bestInteraction,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .springPressScale(bestInteraction)
                                        .testTag("review_coach_best")
                                ) {
                                    Icon(Icons.Filled.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Best: ${move.bestMoveSan}", style = MaterialTheme.typography.labelLarge)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onToggleBest,
                                    interactionSource = bestInteraction,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .springPressScale(bestInteraction)
                                        .testTag("review_coach_best")
                                ) {
                                    Icon(Icons.Filled.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Best", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            if (move.quality.isRetryable) {
                                Spacer(Modifier.weight(1f))
                                val retryInteraction = remember { MutableInteractionSource() }
                                Button(
                                    onClick = onStartRetry,
                                    interactionSource = retryInteraction,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = cs.primary,
                                        contentColor = cs.onPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .springPressScale(retryInteraction)
                                        .testTag("review_coach_retry")
                                ) {
                                    Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Retry", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
