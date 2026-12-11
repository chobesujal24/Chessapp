package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LastPage
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chess.ChessBoardEngine
import com.example.chess.ChessMove
import com.example.chess.ChessPosition
import com.example.chess.GameReviewAnalyzer
import com.example.chess.GameReviewSpeedPreset
import com.example.chess.PieceColor
import com.example.chess.EngineEvaluation
import com.example.chess.GameReviewSubMode
import com.example.chess.GameReviewUiState
import com.example.chess.MoveQuality
import com.example.chess.PvLine
import com.example.chess.ReviewedMove
import com.example.chess.Square
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.coach.NpcPersona
import com.example.data.AcasSettings
import com.example.ui.components.FloatingDockReservedHeight
import com.example.ui.components.floatingDockBottomClearance
import com.example.ui.components.PastelBentoCard
import com.example.ui.components.PastelCardTone
import com.example.ui.components.SegmentedTickProgressBar
import com.example.ui.components.StatusDotPill
import com.example.ui.components.Tactile2026Button
import com.example.ui.components.TactileButtonStyle
import com.example.ui.theme.LocalAcasTheme
import com.example.ui.debug.recompositionDebugger
import java.util.Locale

/**
 * Modern Material 3 Expressive Game Review workspace.
 * - Summary Overview (landing): Top full-width Advantage Graph -> Aligned Players, Accuracy,
 *   10-Tier Classification rows with vector badges, collapsible Game Rating -> Sticky "Start Review" pill CTA.
 * - Move-by-Move Review: Spring-animated Coach Strip -> Eval Bar -> Interactive Board ->
 *   Move Ribbon -> Docked Playback Bar.
 */
@Composable
fun GameReviewWorkspace(
    reviewState: GameReviewUiState,
    settings: AcasSettings,
    persona: NpcPersona,
    hasCurrentBoardMoves: Boolean,
    spriteCache: ChessComPieceSpriteCache,
    onOpenImportSheet: () -> Unit,
    onReviewCurrentBoard: () -> Unit,
    onExitReview: () -> Unit,
    onSelectTab: (Int) -> Unit,
    onFlipBoard: () -> Unit,
    onCancelAnalysis: () -> Unit,
    onJumpToPly: (Int) -> Unit,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit,
    onJumpStart: () -> Unit,
    onJumpEnd: () -> Unit,
    onNextKeyMoment: () -> Unit,
    onToggleShow: () -> Unit,
    onStepShowLine: (Int) -> Unit,
    onToggleBest: () -> Unit,
    onStartRetry: () -> Unit,
    onExitSubMode: () -> Unit,
    onSubmitRetryMove: (Square, Square) -> Unit,
    onPlayExploreMove: (Square, Square) -> Unit,
    onUndoExploreMove: () -> Unit,
    onSelectSpeedPreset: (GameReviewSpeedPreset) -> Unit = {},
    onReanalyzeWithPreset: (GameReviewSpeedPreset) -> Unit = {},
    onResumeReview: () -> Unit = {},
    onPlayFromPosition: (ChessPosition) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme

    if (!reviewState.isActive) {
        GameReviewEmptyState(
            savedUsername = settings.chessComUsername,
            savedLichessUsername = settings.lichessUsername,
            selectedPreset = settings.gameReviewSpeedPreset,
            hasCurrentBoardMoves = hasCurrentBoardMoves,
            onSelectSpeedPreset = onSelectSpeedPreset,
            onOpenImportSheet = onOpenImportSheet,
            onReviewCurrentBoard = onReviewCurrentBoard,
            modifier = modifier
        )
        return
    }

    var selectedReviewSquare by remember(
        reviewState.currentPlyIndex,
        reviewState.subMode,
        reviewState.variationPositions.size
    ) {
        mutableStateOf<Square?>(null)
    }

    val currentMove = reviewState.currentReviewedMove

    val displayedPosition = remember(
        reviewState.currentPlyIndex,
        reviewState.subMode,
        reviewState.showLineStep,
        reviewState.positions,
        reviewState.variationPositions
    ) {
        when (reviewState.subMode) {
            GameReviewSubMode.EXPLORING_VARIATION -> {
                reviewState.variationPositions.lastOrNull() ?: reviewState.currentPosition
            }
            GameReviewSubMode.SHOWING_BEST, GameReviewSubMode.RETRY_ATTEMPT -> {
                if (currentMove != null) ChessBoardEngine.fromFen(currentMove.fenBefore, reviewState.variant)
                else reviewState.currentPosition
            }
            GameReviewSubMode.SHOWING_LINE -> {
                if (currentMove != null) {
                    var pos = ChessBoardEngine.fromFen(currentMove.fenBefore, reviewState.variant)
                    val steps = reviewState.showLineStep.coerceIn(0, currentMove.bestLineUci.size)
                    for (i in 0 until steps) {
                        val mv = ChessMove.fromUci(currentMove.bestLineUci[i])
                        val legal = ChessBoardEngine.generateLegalMoves(pos)
                        val resolved = mv?.let { cand -> legal.firstOrNull { it.uci == cand.uci } }
                        if (resolved != null) {
                            pos = ChessBoardEngine.applyMoveUnchecked(pos, resolved)
                        }
                    }
                    pos
                } else reviewState.currentPosition
            }
            GameReviewSubMode.NORMAL -> reviewState.currentPosition
        }
    }

    val displayedLastMove = remember(
        reviewState.currentPlyIndex,
        reviewState.subMode,
        reviewState.showLineStep,
        reviewState.variationLastMove
    ) {
        when (reviewState.subMode) {
            GameReviewSubMode.EXPLORING_VARIATION -> reviewState.variationLastMove
            GameReviewSubMode.NORMAL -> currentMove?.move
            GameReviewSubMode.SHOWING_LINE -> {
                val uci = currentMove?.bestLineUci?.getOrNull((reviewState.showLineStep - 1).coerceAtLeast(0))
                uci?.let { ChessMove.fromUci(it) }
            }
            else -> null
        }
    }

    val displayedEvalForBoard = remember(
        currentMove,
        reviewState.subMode,
        displayedPosition,
        reviewState.variationEvaluation
    ) {
        when {
            reviewState.subMode == GameReviewSubMode.EXPLORING_VARIATION -> reviewState.variationEvaluation
            reviewState.subMode == GameReviewSubMode.SHOWING_BEST && currentMove != null -> {
                EngineEvaluation(
                    fen = displayedPosition.toFen(),
                    variant = reviewState.variant,
                    depth = 2,
                    nodesEvaluated = 1,
                    scoreCpWhite = currentMove.evalBeforeCpWhite,
                    mateIn = currentMove.mateBefore,
                    pvLines = listOf(
                        PvLine(
                            rank = 1,
                            scoreCp = currentMove.evalBeforeCpWhite,
                            mateIn = currentMove.mateBefore,
                            movesUci = listOf(currentMove.bestMoveUci),
                            movesSan = listOf(currentMove.bestMoveSan),
                            bestMoveSpoken = currentMove.bestMoveSan,
                            pvSpoken = listOf(currentMove.bestMoveSan)
                        )
                    )
                )
            }
            else -> null
        }
    }

    val activeLegalTargets = remember(selectedReviewSquare, displayedPosition) {
        val sel = selectedReviewSquare ?: return@remember emptyList()
        ChessBoardEngine.generateLegalMoves(displayedPosition)
            .filter { it.from == sel }
            .map { it.to }
            .distinct()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .recompositionDebugger("Review"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Modern Material 3 Review Top Bar (matches clean reference header structure)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (reviewState.selectedTabIndex == 0) {
                        onSelectTab(1)
                    } else {
                        onExitReview()
                    }
                },
                modifier = Modifier.testTag("review_header_back")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = if (reviewState.selectedTabIndex == 0) "Back to Summary" else "Exit Game Review",
                    tint = cs.onSurface
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "Game Review",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (reviewState.selectedTabIndex == 0 && reviewState.reviewedMoves.isNotEmpty()) {
                    val moveNo = ((reviewState.currentPlyIndex + 1) / 2).coerceAtLeast(1)
                    Text(
                        text = if (reviewState.currentPlyIndex == 0) "Starting Position"
                        else "Move $moveNo · ${currentMove?.san.orEmpty()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            IconButton(
                onClick = onOpenImportSheet,
                modifier = Modifier.testTag("review_open_import_sheet")
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Find or Import Game",
                    tint = cs.onSurfaceVariant
                )
            }

            if (reviewState.selectedTabIndex == 0) {
                IconButton(
                    onClick = { onPlayFromPosition(displayedPosition) },
                    modifier = Modifier.testTag("review_play_from_here")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayCircle,
                        contentDescription = "Play Against Bot From This Position",
                        tint = cs.primary
                    )
                }
                IconButton(
                    onClick = onFlipBoard,
                    modifier = Modifier.testTag("review_flip_board")
                ) {
                    Icon(
                        imageVector = Icons.Filled.FlipCameraAndroid,
                        contentDescription = "Flip Review Board",
                        tint = cs.onSurfaceVariant
                    )
                }
            } else {
                IconButton(
                    onClick = { onSelectTab(0) },
                    modifier = Modifier.testTag("review_subtab_moves")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Insights,
                        contentDescription = "Open Move-by-Move Board",
                        tint = cs.primary
                    )
                }
            }
        }

        // Smooth 2026 Soft Bento segmented tick analysis progress strip
        AnimatedVisibility(
            visible = reviewState.isAnalyzing,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            PastelBentoCard(
                tone = PastelCardTone.PEACH,
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val etaLabel = GameReviewAnalyzer.formatEta(reviewState.estimatedRemainingSec)
                    StatusDotPill(
                        label = buildString {
                            append("${reviewState.speedPreset.label} · ${reviewState.analyzedPlies}/${reviewState.totalPlies}")
                            if (etaLabel.isNotBlank()) append(" · $etaLabel")
                        },
                        dotColor = cs.secondary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (reviewState.selectedTabIndex == 1 && reviewState.reviewedMoves.isNotEmpty()) {
                            TextButton(
                                onClick = { onSelectTab(0) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.testTag("review_inspect_live")
                            ) {
                                Text("Inspect", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        TextButton(
                            onClick = onCancelAnalysis,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("Stop", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                SegmentedTickProgressBar(
                    progress = reviewState.progressFraction,
                    label = "Stockfish 19 Full · ${reviewState.speedPreset.detail}",
                    activeColor = cs.primary
                )
            }
        }

        // Smooth spring AnimatedContent transition between Summary Overview (1) and Move-by-Move Review (0)
        AnimatedContent(
            targetState = reviewState.selectedTabIndex,
            transitionSpec = {
                if (targetState == 0) {
                    (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it / 3 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally { -it / 4 } + fadeOut(tween(150)))
                } else {
                    (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it / 3 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally { it / 4 } + fadeOut(tween(150)))
                }
            },
            label = "review_summary_transition",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { tabIdx ->
            if (tabIdx == 1) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Depth:",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                        GameReviewSpeedPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = reviewState.speedPreset == preset,
                                onClick = {
                                    if (reviewState.speedPreset != preset || !reviewState.isAnalyzing) {
                                        onReanalyzeWithPreset(preset)
                                    }
                                },
                                label = { Text("${preset.label} (${preset.detail})") },
                                modifier = Modifier.testTag("review_preset_bar_${preset.name.lowercase()}")
                            )
                        }
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        GameReviewSummaryOverview(
                            reviewState = reviewState,
                            onJumpToPly = onJumpToPly,
                            onResumeReview = onResumeReview,
                            onRestartReview = { onReanalyzeWithPreset(reviewState.speedPreset) },
                            onStartReview = {
                                if (reviewState.keyMomentPlies.isNotEmpty() && reviewState.currentPlyIndex <= 1) {
                                    onJumpToPly(reviewState.keyMomentPlies.first())
                                } else {
                                    onSelectTab(0)
                                }
                            }
                        )
                    }
                }
            } else {
                // MOVE-BY-MOVE REVIEW VIEW
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GameReviewCoachBar(
                            persona = persona,
                            reviewState = reviewState,
                            onToggleShow = onToggleShow,
                            onStepShowLine = onStepShowLine,
                            onToggleBest = onToggleBest,
                            onStartRetry = onStartRetry,
                            onExitSubMode = onExitSubMode,
                            onNextMove = onStepForward
                        )

                        // Interactive Variation Explorer Banner when moving pieces freely in Review
                        AnimatedVisibility(visible = reviewState.isExploringVariation) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cs.primaryContainer,
                                border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("review_variation_banner")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        val bestReply = reviewState.variationEvaluation?.pvLines?.firstOrNull()?.movesSan?.firstOrNull()
                                        Text(
                                            text = "Exploring Line · ${reviewState.variationMovesSan.takeLast(6).joinToString(" ")}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = cs.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = when {
                                                reviewState.isEvaluatingVariation -> "Calculating engine line…"
                                                !bestReply.isNullOrBlank() -> "Best reply: $bestReply (Depth ${reviewState.variationEvaluation?.depth ?: 0})"
                                                else -> "Tap or drag pieces freely to test ideas"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onPrimaryContainer.copy(alpha = 0.82f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(
                                        onClick = onUndoExploreMove,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("review_variation_undo")
                                    ) {
                                        Text("Undo", fontWeight = FontWeight.SemiBold, color = cs.onPrimaryContainer)
                                    }
                                    FilledTonalButton(
                                        onClick = onExitSubMode,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.testTag("review_variation_return")
                                    ) {
                                        Text("Back to Game", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        val barScore = when (reviewState.subMode) {
                            GameReviewSubMode.EXPLORING_VARIATION ->
                                reviewState.variationEvaluation?.scoreCpWhite ?: (currentMove?.evalAfterCpWhite ?: 0)
                            GameReviewSubMode.SHOWING_BEST, GameReviewSubMode.RETRY_ATTEMPT -> currentMove?.evalBeforeCpWhite ?: 0
                            else -> currentMove?.evalAfterCpWhite ?: 0
                        }
                        val barMate = when (reviewState.subMode) {
                            GameReviewSubMode.EXPLORING_VARIATION -> reviewState.variationEvaluation?.mateIn
                            GameReviewSubMode.SHOWING_BEST, GameReviewSubMode.RETRY_ATTEMPT -> currentMove?.mateBefore
                            else -> currentMove?.mateAfter
                        }
                        MaterialEvalBar(
                            scoreCpWhite = barScore,
                            mateIn = barMate,
                            isEvalFresh = !reviewState.isEvaluatingVariation,
                            maxPawnsScale = settings.engineBoardTweaks.evalBarMaxPawns
                        )

                        ChessgroundBoardCanvas(
                            position = displayedPosition,
                            evaluation = displayedEvalForBoard,
                            selectedSquare = selectedReviewSquare,
                            legalTargets = activeLegalTargets,
                            lastMove = displayedLastMove,
                            highlightedThreatSquare = null,
                            flipped = reviewState.boardFlipped,
                            ghostMode = false,
                            showHeatmap = false,
                            showMaiaArrow = false,
                            boardThemeId = settings.selectedBoardThemeId,
                            customBoardFile = settings.customBoardFile,
                            arrowPaletteId = settings.selectedArrowPaletteId,
                            arrowStyleId = settings.selectedArrowStyleId,
                            pieceStyleId = settings.selectedPieceStyleId,
                            motionSpeedId = settings.selectedMotionSpeedId,
                            arrowOpacity = settings.arrowOpacity,
                            arrowThicknessScale = settings.arrowThicknessScale,
                            maxPvArrows = if (reviewState.isExploringVariation) settings.maxPvArrows.coerceAtMost(2) else 1,
                            curvedKnightArrows = settings.curvedKnightArrows,
                            showArrowRankBadges = false,
                            showArrowEvalLabels = reviewState.isExploringVariation && settings.showArrowEvalLabels,
                            showPremoveArrow = false,
                            showOpponentMoveGuess = false,
                            renderMoveAsSquare = false,
                            showBoardCoordinates = settings.showBoardCoordinates,
                            showLegalMoveDots = settings.showLegalMoveDots,
                            showLastMoveHighlight = true,
                            showMoveQualityBadges = reviewState.subMode == GameReviewSubMode.NORMAL,
                            lastMoveQuality = if (reviewState.subMode == GameReviewSubMode.NORMAL) currentMove?.quality else null,
                            showThreatArrow = false,
                            hapticFeedbackEnabled = settings.hapticFeedbackEnabled,
                            moveHistoryCount = reviewState.currentPlyIndex + reviewState.variationPositions.size,
                            spriteCache = spriteCache,
                            onlineSpritesEnabled = settings.engineBoardTweaks.enableOnlineSprites,
                            onSquareTap = { sq ->
                                val prevSel = selectedReviewSquare
                                if (prevSel != null && sq in activeLegalTargets) {
                                    selectedReviewSquare = null
                                    if (reviewState.subMode == GameReviewSubMode.RETRY_ATTEMPT) {
                                        onSubmitRetryMove(prevSel, sq)
                                    } else {
                                        onPlayExploreMove(prevSel, sq)
                                    }
                                } else {
                                    val piece = displayedPosition.pieceAt(sq)
                                    selectedReviewSquare = if (piece != null && piece.color == displayedPosition.sideToMove) sq else null
                                }
                            },
                            onDragMove = { from, to ->
                                selectedReviewSquare = null
                                if (reviewState.subMode == GameReviewSubMode.RETRY_ATTEMPT) {
                                    onSubmitRetryMove(from, to)
                                } else {
                                    onPlayExploreMove(from, to)
                                }
                                true
                            }
                        )

                        ReviewMoveRibbon(
                            reviewedMoves = reviewState.reviewedMoves,
                            currentPlyIndex = reviewState.currentPlyIndex,
                            onJumpToPly = onJumpToPly
                        )

                        if (reviewState.reviewedMoves.size >= 2) {
                            InteractiveAdvantageGraph(
                                reviewedMoves = reviewState.reviewedMoves,
                                currentPlyIndex = reviewState.currentPlyIndex,
                                onJumpToPly = onJumpToPly,
                                height = 74.dp
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }

                    // Docked 2026 Ceramic Move Playback Bar (bottom dock auto-hides during active review)
                    val palette = LocalAcasTheme.current
                    Surface(
                        color = palette.cardCeramic,
                        tonalElevation = 0.dp,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            IconButton(
                                onClick = onJumpStart,
                                enabled = reviewState.currentPlyIndex > 0,
                                modifier = Modifier.testTag("review_nav_start")
                            ) {
                                Icon(Icons.Filled.FirstPage, contentDescription = "Start of Game")
                            }
                            IconButton(
                                onClick = onStepBack,
                                enabled = reviewState.currentPlyIndex > 0,
                                modifier = Modifier.testTag("review_nav_back")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Move")
                            }
                            IconButton(
                                onClick = onStepForward,
                                enabled = reviewState.currentPlyIndex < reviewState.positions.lastIndex,
                                modifier = Modifier.testTag("review_nav_forward")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Move")
                            }
                            IconButton(
                                onClick = onJumpEnd,
                                enabled = reviewState.currentPlyIndex < reviewState.positions.lastIndex,
                                modifier = Modifier.testTag("review_nav_end")
                            ) {
                                Icon(Icons.Filled.LastPage, contentDescription = "End of Game")
                            }
                            FilledTonalIconButton(
                                onClick = { onSelectTab(1) },
                                modifier = Modifier.testTag("review_subtab_summary")
                            ) {
                                Icon(Icons.Filled.Assessment, contentDescription = "View Review Summary")
                            }
                            Spacer(Modifier.width(4.dp))
                            val hasMoreKeyMoments = reviewState.keyMomentPlies.any { it > reviewState.currentPlyIndex }
                            val nextMomentInteraction = remember { MutableInteractionSource() }
                            Button(
                                onClick = onNextKeyMoment,
                                interactionSource = nextMomentInteraction,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .springPressScale(nextMomentInteraction)
                                    .testTag("review_next_key_moment")
                            ) {
                                Text(
                                    text = if (hasMoreKeyMoments) "Key Moment" else "Summary",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Reference-aligned Summary Overview in Pure Material 3 Dynamic Color:
 * Top full-width Advantage Graph -> Players & Avatars -> Animated Accuracy pills ->
 * 10-tier aligned classification table with centered circular vector badges ->
 * Collapsible Game Rating section -> Sticky expressive "Start Review" CTA.
 */
@Composable
private fun GameReviewSummaryOverview(
    reviewState: GameReviewUiState,
    onJumpToPly: (Int) -> Unit,
    onResumeReview: () -> Unit,
    onRestartReview: () -> Unit,
    onStartReview: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var showGameRating by remember { mutableStateOf(true) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (showGameRating) 0f else 180f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "rating_chevron_rotation"
    )

    val animatedWhiteAcc by animateFloatAsState(
        targetValue = reviewState.whiteAccuracy.toFloat(),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "white_acc_anim"
    )
    val animatedBlackAcc by animateFloatAsState(
        targetValue = reviewState.blackAccuracy.toFloat(),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "black_acc_anim"
    )
    val hasWhite = reviewState.reviewedMoves.any { it.mover == PieceColor.WHITE }
    val hasBlack = reviewState.reviewedMoves.any { it.mover == PieceColor.BLACK }
    var showMethod by remember { mutableStateOf(false) }

    val whiteWon = reviewState.result == "1-0"
    val blackWon = reviewState.result == "0-1"

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Full-width Interactive Advantage Graph right at the top
            InteractiveAdvantageGraph(
                reviewedMoves = reviewState.reviewedMoves,
                currentPlyIndex = reviewState.currentPlyIndex,
                onJumpToPly = onJumpToPly,
                height = 88.dp
            )

            // 2. Unified Modern Material 3 Summary Surface
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("review_accuracy_summary_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Players Row (Left Label | White Avatar & Name | Spacer | Black Avatar & Name)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Players",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.weight(1.1f)
                        )
                        PlayerAvatarColumn(
                            name = reviewState.whiteName,
                            isWhite = true,
                            isWinner = whiteWon,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(28.dp))
                        PlayerAvatarColumn(
                            name = reviewState.blackName,
                            isWhite = false,
                            isWinner = blackWon,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Accuracy Row (Left Label | White Pill | Spacer | Black Pill)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Local accuracy",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.weight(1.1f)
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.primaryContainer,
                                border = if (whiteWon) BorderStroke(1.5.dp, cs.primary) else null
                            ) {
                                Text(
                                    text = if (hasWhite) String.format(Locale.US, "%.1f", animatedWhiteAcc) else "—",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = cs.onPrimaryContainer,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(28.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerHighest,
                                border = if (blackWon) BorderStroke(1.5.dp, cs.primary) else BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = if (hasBlack) String.format(Locale.US, "%.1f", animatedBlackAcc) else "—",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = cs.onSurface,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    SegmentedTickProgressBar(
                        progress = (animatedWhiteAcc / 100f).coerceIn(0f, 1f),
                        label = "${reviewState.whiteName} Accuracy",
                        activeColor = cs.primary,
                        valueTextOverride = if (hasWhite) String.format(Locale.US, "%.1f%%", animatedWhiteAcc) else "—",
                        showDividerAbove = true
                    )
                    SegmentedTickProgressBar(
                        progress = (animatedBlackAcc / 100f).coerceIn(0f, 1f),
                        label = "${reviewState.blackName} Accuracy",
                        activeColor = LocalAcasTheme.current.tickActiveWarm,
                        valueTextOverride = if (hasBlack) String.format(Locale.US, "%.1f%%", animatedBlackAcc) else "—"
                    )

                    if (reviewState.sourceWhiteAccuracy != null || reviewState.sourceBlackAccuracy != null) {
                        val whiteSource = reviewState.sourceWhiteAccuracy?.let { String.format(Locale.US, "%.1f%%", it) } ?: "—"
                        val blackSource = reviewState.sourceBlackAccuracy?.let { String.format(Locale.US, "%.1f%%", it) } ?: "—"
                        Text("Chess.com reported: $whiteSource / $blackSource (White / Black)",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                            modifier = Modifier.testTag("review_source_accuracy"))
                    }
                    val partial = reviewState.isAnalyzing || reviewState.analysisCancelled || reviewState.analysisError != null
                    Text(if (partial) "Partial review · ${reviewState.analyzedPlies}/${reviewState.totalPlies} plies analyzed" else "Complete local review · ${reviewState.analyzedPlies} plies",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    val totalBookMoves = (reviewState.whiteCounts[MoveQuality.BOOK] ?: 0) +
                        (reviewState.blackCounts[MoveQuality.BOOK] ?: 0)
                    if (reviewState.openingName.isNotBlank() &&
                        reviewState.openingName != "Custom / Middlegame" &&
                        reviewState.openingName != "Starting Position"
                    ) {
                        val openingLabel = buildString {
                            if (reviewState.eco.isNotBlank() && reviewState.eco != "—") {
                                append(reviewState.eco)
                                append(" · ")
                            }
                            append(reviewState.openingName)
                            if (totalBookMoves > 0) {
                                append(" · ")
                                append(totalBookMoves)
                                append(if (totalBookMoves == 1) " book move" else " book moves")
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = qualityColor(MoveQuality.BOOK).copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, qualityColor(MoveQuality.BOOK).copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("review_opening_book_pill")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                MoveClassificationBadge(quality = MoveQuality.BOOK, size = 20.dp)
                                Text(
                                    text = openingLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (reviewState.analysisError != null) {
                        Text("Review stopped: ${reviewState.analysisError}", color = cs.error,
                            style = MaterialTheme.typography.bodySmall)
                    } else if (reviewState.analysisCancelled) {
                        Text("Analysis stopped. Counts and scores are for the analyzed moves only.",
                            color = cs.error, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!reviewState.isAnalyzing && (reviewState.analysisError != null || reviewState.analysisCancelled)) {
                        val remaining = (reviewState.totalPlies - reviewState.analyzedPlies).coerceAtLeast(0)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (reviewState.analyzedPlies > 0 && remaining > 0) {
                                FilledTonalButton(
                                    onClick = onResumeReview,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("review_resume_button")
                                ) {
                                    Text("Resume ($remaining left)")
                                }
                                TextButton(
                                    onClick = onRestartReview,
                                    modifier = Modifier.testTag("review_restart_button")
                                ) {
                                    Text("Restart")
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = onRestartReview,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("review_retry_button")
                                ) {
                                    Text("Retry Review")
                                }
                            }
                        }
                    }
                    TextButton(onClick = { showMethod = !showMethod }, modifier = Modifier.testTag("review_method_button")) {
                        Text(if (showMethod) "Hide calculation details" else "Why do scores differ?")
                    }
                    if (showMethod) {
                        val source = reviewState.analysisSources.joinToString().ifBlank { "Waiting for engine" }
                        val depth = if (reviewState.minAnalysisDepth == null) "—" else
                            "${reviewState.minAnalysisDepth}–${reviewState.maxAnalysisDepth}"
                        val whiteLoss = GameReviewAnalyzer.averageCentipawnLoss(reviewState.reviewedMoves, PieceColor.WHITE)
                        val blackLoss = GameReviewAnalyzer.averageCentipawnLoss(reviewState.reviewedMoves, PieceColor.BLACK)
                        fun loss(value: Double?) = value?.let { String.format(Locale.US, "%.0f cp", it) } ?: "—"
                        Text("Engine: $source · completed depth $depth · ${reviewState.speedPreset.label} (${reviewState.speedPreset.detail}). Uses multi-threaded search with a warm transposition table, skips redundant single-legal-move searches, and verifies a second principal variation on candidate Great moves. " +
                            "Local accuracy uses a Lichess-inspired win-chance and weighted/harmonic formula; book moves count. " +
                            "Move labels are local approximations. Chess.com uses a different private model and may use a different engine or depth. " +
                            "Game rating is not supplied by the public API and is not inferred from accuracy.",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        Text("Average centipawn loss (capped at 1000 per move): ${loss(whiteLoss)} / ${loss(blackLoss)} (White / Black)",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                            modifier = Modifier.testTag("review_average_loss"))
                        if (reviewState.analysisSources.size > 1) Text("Warning: engine backend changed during this review; comparisons may be less reliable.",
                            style = MaterialTheme.typography.bodySmall, color = cs.error)
                    }

                    HorizontalDivider(
                        color = cs.outlineVariant.copy(alpha = 0.55f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )

                    // All 10 Move Classification Rows (Label | White Count | Center Vector Badge | Black Count)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("review_classification_table")
                    ) {
                        MoveQuality.entries.forEach { quality ->
                            val wCount = reviewState.whiteCounts[quality] ?: 0
                            val bCount = reviewState.blackCounts[quality] ?: 0
                            val animW by animateIntAsState(
                                targetValue = wCount,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                label = "w_${quality.name}"
                            )
                            val animB by animateIntAsState(
                                targetValue = bCount,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                label = "b_${quality.name}"
                            )
                            val accent = qualityColor(quality)
                            val firstWhitePly = remember(reviewState.reviewedMoves, quality) {
                                reviewState.reviewedMoves.firstOrNull { it.quality == quality && it.mover == PieceColor.WHITE }?.plyIndex
                            }
                            val firstBlackPly = remember(reviewState.reviewedMoves, quality) {
                                reviewState.reviewedMoves.firstOrNull { it.quality == quality && it.mover == PieceColor.BLACK }?.plyIndex
                            }
                            val firstMatchingPly = remember(reviewState.reviewedMoves, quality) {
                                reviewState.reviewedMoves.firstOrNull { it.quality == quality }?.plyIndex
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = firstMatchingPly != null) {
                                        if (firstMatchingPly != null) onJumpToPly(firstMatchingPly)
                                    }
                                    .padding(vertical = 7.dp)
                            ) {
                                Text(
                                    text = quality.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                    modifier = Modifier.weight(1.1f)
                                )
                                Text(
                                    text = "$animW",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = if (wCount > 0) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = if (wCount > 0) accent else cs.onSurfaceVariant.copy(alpha = 0.42f),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f).clickable(enabled = firstWhitePly != null) {
                                        firstWhitePly?.let(onJumpToPly)
                                    }.testTag("review_white_${quality.name}")
                                )
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.width(28.dp)
                                ) {
                                    MoveClassificationBadge(quality = quality, size = 25.dp)
                                }
                                Text(
                                    text = "$animB",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = if (bCount > 0) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = if (bCount > 0) accent else cs.onSurfaceVariant.copy(alpha = 0.42f),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f).clickable(enabled = firstBlackPly != null) {
                                        firstBlackPly?.let(onJumpToPly)
                                    }.testTag("review_black_${quality.name}")
                                )
                            }
                        }
                    }

                    // Expand/Collapse Chevron for Game Rating section
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                        Surface(
                            shape = CircleShape,
                            color = cs.surfaceContainerHigh,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { showGameRating = !showGameRating }
                                .testTag("review_toggle_game_rating")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowUp,
                                contentDescription = if (showGameRating) "Collapse Game Rating" else "Expand Game Rating",
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(horizontal = 14.dp, vertical = 4.dp)
                                    .size(20.dp)
                                    .rotate(chevronRotation)
                            )
                        }
                    }

                    // Collapsible Game Rating Row (aligned with Accuracy pills)
                    AnimatedVisibility(
                        visible = showGameRating,
                        enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Player rating (PGN)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.weight(1.1f)
                                )
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = cs.secondaryContainer
                                    ) {
                                        Text(
                                            text = reviewState.whiteElo?.toString() ?: "—",
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.ExtraBold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = cs.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(28.dp))
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = cs.surfaceContainerHighest
                                    ) {
                                        Text(
                                            text = reviewState.blackElo?.toString() ?: "—",
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.ExtraBold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = cs.onSurface,
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                            }

                            Text("Ratings shown here are the players' imported ratings, not game-performance ratings.",
                                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            // Subtle Game Metadata Caption (Opening · Result · Time Control)
                            val metaLine = buildString {
                                if (reviewState.eco.isNotBlank()) append("${reviewState.eco} · ")
                                if (reviewState.openingName.isNotBlank()) append(reviewState.openingName)
                                if (reviewState.result != "*") {
                                    if (isNotEmpty()) append(" · ")
                                    append(reviewState.result)
                                }
                                if (reviewState.timeControl.isNotBlank()) {
                                    if (isNotEmpty()) append(" · ")
                                    append(reviewState.timeControl)
                                }
                            }
                            if (metaLine.isNotBlank()) {
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
            // Bottom clearance so the opening card can scroll fully clear above the sticky CTA.
            Spacer(Modifier.height(40.dp))
        }

        // Sticky 2026 Tactile Pill CTA ("Start Review") positioned cleanly above the floating dock
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp)
        ) {
            Tactile2026Button(
                text = "Start Review",
                onClick = onStartReview,
                style = TactileButtonStyle.PRIMARY_VIOLET,
                trailingIconRes = R.drawable.ic_svg_arrow_right,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("review_summary_start_button")
            )
        }
    }
}

@Composable
private fun PlayerAvatarColumn(
    name: String,
    isWhite: Boolean,
    isWinner: Boolean,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: if (isWhite) "W" else "B"
    val avatarShape = RoundedCornerShape(16.dp)
    val avatarBrush = if (isWhite) {
        Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer))
    } else {
        Brush.linearGradient(listOf(cs.surfaceContainerHighest, cs.secondaryContainer))
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Surface(
            shape = avatarShape,
            border = BorderStroke(
                width = if (isWinner) 2.5.dp else 1.dp,
                color = if (isWinner) cs.primary else cs.outlineVariant
            ),
            modifier = Modifier.size(56.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(avatarBrush)
            ) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isWhite) cs.onPrimaryContainer else cs.onSurface
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(cs.surface.copy(alpha = 0.88f))
                ) {
                    Text(
                        text = if (isWhite) "♔" else "♚",
                        fontSize = 11.sp,
                        color = cs.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun ReviewMoveRibbon(
    reviewedMoves: List<ReviewedMove>,
    currentPlyIndex: Int,
    onJumpToPly: (Int) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val listState = rememberLazyListState()

    LaunchedEffect(currentPlyIndex) {
        if (currentPlyIndex in 1..reviewedMoves.size) {
            listState.animateScrollToItem((currentPlyIndex - 1).coerceAtLeast(0))
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (reviewedMoves.isEmpty()) {
            Text(
                text = "Analyzing moves…",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        } else {
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(reviewedMoves, key = { it.plyIndex }) { mv ->
                    val isSelected = mv.plyIndex == currentPlyIndex
                    val moveNum = (mv.plyIndex + 1) / 2
                    val prefix = if (mv.plyIndex % 2 == 1) "$moveNum." else "$moveNum…"
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) cs.primaryContainer else cs.surfaceContainer,
                        border = if (isSelected) BorderStroke(1.dp, cs.primary.copy(alpha = 0.55f)) else null,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onJumpToPly(mv.plyIndex) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            if (mv.quality == MoveQuality.BOOK || mv.quality.isKeyMoment) {
                                MoveClassificationBadge(quality = mv.quality, size = 15.dp)
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(qualityColor(mv.quality))
                                )
                            }
                            Text(
                                text = "$prefix${mv.san}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) cs.onPrimaryContainer else cs.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameReviewEmptyState(
    savedUsername: String,
    savedLichessUsername: String,
    selectedPreset: GameReviewSpeedPreset,
    hasCurrentBoardMoves: Boolean,
    onSelectSpeedPreset: (GameReviewSpeedPreset) -> Unit,
    onOpenImportSheet: () -> Unit,
    onReviewCurrentBoard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val palette = LocalAcasTheme.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PastelBentoCard(
            tone = PastelCardTone.LAVENDER,
            contentPadding = PaddingValues(22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusDotPill(
                    label = "AI Coach & Review",
                    dotColor = cs.primary
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8))
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(15.dp))
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_svg_nav_sparkle),
                        contentDescription = "AI Coach Hub",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Game Review & AI Coach",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface
                )
                Text(
                    text = "Review games with local accuracy estimates, move classifications, an advantage graph, and Coach Show / Best / Retry.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
            }

            SegmentedTickProgressBar(
                progress = if (hasCurrentBoardMoves) 0.72f else 0f,
                label = if (hasCurrentBoardMoves) "Current Board Ready" else "Import a Game to Begin",
                activeColor = cs.primary,
                valueTextOverride = if (hasCurrentBoardMoves) "Ready" else "Idle",
                showDividerAbove = true
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Analysis Depth · Stockfish 19 Full Strength",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GameReviewSpeedPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedPreset == preset,
                            onClick = { onSelectSpeedPreset(preset) },
                            label = { Text("${preset.label} · ${preset.detail}") },
                            modifier = Modifier.testTag("empty_review_preset_${preset.name.lowercase()}")
                        )
                    }
                }
            }

            Tactile2026Button(
                text = when {
                    savedUsername.isNotBlank() && savedLichessUsername.isNotBlank() ->
                        "Sync Chess.com / Lichess"
                    savedUsername.isNotBlank() -> "Sync Chess.com ($savedUsername)"
                    savedLichessUsername.isNotBlank() -> "Sync Lichess ($savedLichessUsername)"
                    else -> "Sync Chess.com or Lichess"
                },
                onClick = onOpenImportSheet,
                style = TactileButtonStyle.PRIMARY_VIOLET,
                trailingIconRes = R.drawable.ic_svg_arrow_right,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("empty_sync_chesscom_button")
            )

            if (hasCurrentBoardMoves) {
                Tactile2026Button(
                    text = "Review Current Board Game",
                    onClick = onReviewCurrentBoard,
                    style = TactileButtonStyle.CERAMIC_WHITE,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("empty_review_current_board_button")
                )
            }

            Tactile2026Button(
                text = "Paste PGN Game",
                onClick = onOpenImportSheet,
                style = TactileButtonStyle.CERAMIC_WHITE,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.floatingDockBottomClearance(28.dp))
    }
}
