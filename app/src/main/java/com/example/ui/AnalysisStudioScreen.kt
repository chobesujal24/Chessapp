package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import com.example.R
import com.example.chess.BotTimeControl
import com.example.chess.ChessBoardEngine
import com.example.chess.ChessBotRoster
import com.example.chess.ChessVariant
import com.example.chess.EvalBarSource
import com.example.chess.MaiaMoveSampler
import com.example.chess.Piece
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.chess.StudioPlayMode
import com.example.chess.formatMaiaBadge
import com.example.chess.formatMaiaWinProb
import com.example.coach.CoachToolAction
import com.example.ui.ChessPieceRenderer.drawChessComPiece
import com.example.ui.components.FloatingDockReservedHeight
import com.example.ui.components.floatingDockBottomClearance
import com.example.ui.components.PastelBentoCard
import com.example.ui.components.PastelCardTone
import com.example.ui.components.StatusDotPill
import com.example.ui.components.ThemeModeQuickPill
import com.example.ui.debug.recompositionDebugger
import com.example.ui.theme.AcasLocaleBundle
import com.example.ui.theme.LocalAcasTheme
import com.example.ui.theme.PieceVisualStyle
import com.example.viewmodel.AcasMainViewModel
import com.example.viewmodel.BoardWorkspaceMode
import com.example.viewmodel.PendingPromotion

/**
 * Pure Material 3 Dynamic Color Board & Game Review tab.
 * Cleanly separates Analyze, Chess.com Game Review, and Bot/Coach Play with zero glassmorphism.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisStudioScreen(
    viewModel: AcasMainViewModel,
    locale: AcasLocaleBundle
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val studio by viewModel.studioState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val workspaceMode by viewModel.boardWorkspaceMode.collectAsStateWithLifecycle()
    val reviewState by viewModel.gameReviewState.collectAsStateWithLifecycle()
    val puzzleState by viewModel.puzzleState.collectAsStateWithLifecycle()
    val chessComSync by viewModel.chessComSyncState.collectAsStateWithLifecycle()
    val lichessSync by viewModel.lichessSyncState.collectAsStateWithLifecycle()
    val isFullscreen by viewModel.isFullscreen.collectAsStateWithLifecycle()
    val maiaStatusLine by viewModel.maiaStatusLine.collectAsStateWithLifecycle()
    val neuralMaiaSelection by viewModel.neuralMaiaSelection.collectAsStateWithLifecycle()
    val latestCoachAlert by viewModel.latestCoachAlert.collectAsStateWithLifecycle()
    val coachMessages by viewModel.coachMessages.collectAsStateWithLifecycle()
    val coachQuestionStatus by viewModel.coachQuestionStatus.collectAsStateWithLifecycle()
    val coachHighlightSquares by viewModel.coachHighlightSquares.collectAsStateWithLifecycle()
    val assistanceConcealed by viewModel.assistanceConcealed.collectAsStateWithLifecycle()
    val openingBookInfo by viewModel.openingBookInfo.collectAsStateWithLifecycle()
    val studioOverlay = rememberStudioOverlay(viewModel, studio, settings, openingBookInfo, assistanceConcealed)
    val isMuted by viewModel.isVoiceMuted.collectAsStateWithLifecycle()

    var showImportSheet by remember { mutableStateOf(false) }
    val openImportRequested by viewModel.openImportRequested.collectAsStateWithLifecycle()
    LaunchedEffect(openImportRequested) {
        if (openImportRequested) {
            showImportSheet = true
            viewModel.consumeChessComImportRequest()
        }
    }
    var showOverlaysSheet by remember { mutableStateOf(false) }
    var showBoardEditor by remember { mutableStateOf(false) }

    val persona = viewModel.currentPersona()
    val currentFen = remember(studio.position) { studio.position.toFen() }
    val isEvalFresh = studio.evaluation != null && studio.evaluation?.fen == currentFen

    BackHandler(enabled = isFullscreen) {
        viewModel.setFullscreen(false)
    }

    BackHandler(enabled = !isFullscreen && workspaceMode == BoardWorkspaceMode.PUZZLES && puzzleState.pendingPromotion != null) {
        viewModel.cancelPuzzlePromotion()
    }

    BackHandler(enabled = !isFullscreen && workspaceMode == BoardWorkspaceMode.REVIEW && reviewState.isActive) {
        if (reviewState.selectedTabIndex == 0) {
            viewModel.reviewSelectTab(1)
        } else {
            viewModel.exitGameReview()
        }
    }

    val palette = LocalAcasTheme.current
    // Transparent canvas so the 2026 airy pastel gradient backdrop flows smoothly behind Bento cards
    Surface(
        color = Color.Transparent,
        contentColor = cs.onSurface,
        modifier = Modifier
            .fillMaxSize()
            .recompositionDebugger("Studio")
    ) {
        if (isFullscreen) {
            FullscreenStudioBoard(
                viewModel = viewModel,
                studio = studio,
                settings = settings,
                locale = locale,
                isEvalFresh = isEvalFresh,
                latestCoachAlert = latestCoachAlert,
                persona = persona,
                overlay = studioOverlay,
                assistanceConcealed = assistanceConcealed
            )
            PromotionPickerDialogIfNeeded(
                pending = studio.pendingPromotion,
                pieceStyleId = settings.selectedPieceStyleId,
                onSelect = { viewModel.confirmStudioPromotion(it) },
                onDismiss = { viewModel.cancelStudioPromotion() }
            )
            return@Surface
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
            ) {
                // Editorial 2026 Studio Header: Brand + Crisp Quick Actions on Row 1, Spacious Pill Mode Bar on Row 2
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (palette.isDark) palette.surfaceHigh else Color.White,
                                border = BorderStroke(
                                    1.dp,
                                    if (palette.isDark) palette.outlineSubtle else Color(0x180F172A)
                                ),
                                shadowElevation = if (palette.isDark) 0.dp else 2.dp,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_acas_brand_mark),
                                    contentDescription = "Acas",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(3.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = cs.onBackground
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                onClick = { showImportSheet = true },
                                shape = CircleShape,
                                color = if (palette.isDark) palette.surfaceHigh else Color.White,
                                border = BorderStroke(
                                    1.dp,
                                    if (palette.isDark) palette.outlineSubtle else Color(0x140F172A)
                                ),
                                shadowElevation = if (palette.isDark) 0.dp else 1.dp,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("studio_import_chesscom_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudDownload,
                                        contentDescription = "Import Chess.com Game or PGN",
                                        tint = cs.primary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }

                            if (workspaceMode != BoardWorkspaceMode.REVIEW && workspaceMode != BoardWorkspaceMode.PUZZLES) {
                                Surface(
                                    onClick = { showBoardEditor = true },
                                    shape = CircleShape,
                                    color = if (palette.isDark) palette.surfaceHigh else Color.White,
                                    border = BorderStroke(
                                        1.dp,
                                        if (palette.isDark) palette.outlineSubtle else Color(0x140F172A)
                                    ),
                                    shadowElevation = if (palette.isDark) 0.dp else 1.dp,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("studio_board_editor_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = "Visual Board Editor",
                                            tint = cs.onSurface,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Surface(
                                    onClick = { viewModel.setFullscreen(true) },
                                    shape = CircleShape,
                                    color = if (palette.isDark) palette.surfaceHigh else Color.White,
                                    border = BorderStroke(
                                        1.dp,
                                        if (palette.isDark) palette.outlineSubtle else Color(0x140F172A)
                                    ),
                                    shadowElevation = if (palette.isDark) 0.dp else 1.dp,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("studio_fullscreen_toggle")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.Fullscreen,
                                            contentDescription = "Full Screen Board",
                                            tint = cs.onSurface,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                }
                            }

                            ThemeModeQuickPill(
                                isDark = palette.isDark,
                                onToggle = { viewModel.toggleLightDarkTheme() }
                            )
                        }
                    }

                    // Full-width tactile 2026 Pill Workspace Switcher (Analyze • Puzzles • Review • Play)
                    Surface(
                        shape = CircleShape,
                        color = if (palette.isDark) palette.surfaceContainer else Color.White,
                        border = BorderStroke(
                            1.dp,
                            if (palette.isDark) palette.outlineSubtle else Color(0x140F172A)
                        ),
                        shadowElevation = if (palette.isDark) 0.dp else 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BoardWorkspaceMode.entries.forEach { mode ->
                                val selected = workspaceMode == mode
                                val tabBg by animateColorAsState(
                                    targetValue = if (selected) cs.primary else Color.Transparent,
                                    animationSpec = tween(180),
                                    label = "studio_mode_bg_${mode.name}"
                                )
                                val tabFg by animateColorAsState(
                                    targetValue = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                                    animationSpec = tween(180),
                                    label = "studio_mode_fg_${mode.name}"
                                )
                                val shortLabel = when (mode) {
                                    BoardWorkspaceMode.ANALYZE -> "Analyze"
                                    BoardWorkspaceMode.PUZZLES -> "Puzzles"
                                    BoardWorkspaceMode.REVIEW -> "Review"
                                    BoardWorkspaceMode.PLAY -> "Play"
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 44.dp)
                                        .clip(CircleShape)
                                        .background(tabBg)
                                        .clickable { viewModel.setBoardWorkspaceMode(mode) }
                                        .testTag("workspace_mode_${mode.name.lowercase()}")
                                ) {
                                    Text(
                                        text = shortLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = tabFg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedContent(
                    targetState = workspaceMode,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        val enter = fadeIn(tween(180)) + slideInHorizontally(tween(200)) { width ->
                            if (forward) width / 14 else -width / 14
                        }
                        val exit = fadeOut(tween(120)) + slideOutHorizontally(tween(140)) { width ->
                            if (forward) -width / 18 else width / 18
                        }
                        enter togetherWith exit
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    label = "board_workspace_transition"
                ) { activeWorkspace ->
                    when (activeWorkspace) {
                        BoardWorkspaceMode.PUZZLES -> {
                            TacticalPuzzleWorkspace(
                                puzzleState = puzzleState,
                                settings = settings,
                                spriteCache = viewModel.pieceSpriteCache,
                                onSelectSource = { viewModel.selectPuzzleSource(it) },
                                onForceRefresh = { viewModel.loadPuzzleForSource(puzzleState.selectedSource, forceRefresh = true) },
                                onSquareTap = { viewModel.onPuzzleSquareTap(it) },
                                onDragMove = { from, to -> viewModel.onPuzzleDragMove(from, to) },
                                onRequestHint = { viewModel.requestPuzzleHint() },
                                onRetry = { viewModel.retryCurrentPuzzle() },
                                onRevealSolution = { viewModel.revealPuzzleSolution() },
                                onNextPuzzle = { viewModel.nextTrainingPuzzle() },
                                onFlipBoard = { viewModel.flipPuzzleBoard() },
                                onAnalyzeInStudio = { viewModel.analyzePuzzleInStudio() },
                                onSelectOfflineDifficulty = { viewModel.selectOfflinePuzzleDifficulty(it) },
                                onSelectOfflineTheme = { viewModel.selectOfflinePuzzleTheme(it) },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        BoardWorkspaceMode.REVIEW -> {
                            GameReviewWorkspace(
                                reviewState = reviewState,
                                settings = settings,
                                persona = persona,
                                hasCurrentBoardMoves = studio.moveHistory.isNotEmpty(),
                                spriteCache = viewModel.pieceSpriteCache,
                                onOpenImportSheet = { showImportSheet = true },
                                onReviewCurrentBoard = { viewModel.reviewCurrentStudioGame() },
                                onExitReview = { viewModel.exitGameReview() },
                                onSelectTab = { viewModel.reviewSelectTab(it) },
                                onFlipBoard = { viewModel.reviewFlipBoard() },
                                onCancelAnalysis = { viewModel.cancelGameReviewAnalysis() },
                                onJumpToPly = { viewModel.reviewJumpToPly(it) },
                                onStepBack = { viewModel.reviewStepBack() },
                                onStepForward = { viewModel.reviewStepForward() },
                                onJumpStart = { viewModel.reviewJumpStart() },
                                onJumpEnd = { viewModel.reviewJumpEnd() },
                                onNextKeyMoment = { viewModel.reviewJumpToNextKeyMoment() },
                                onToggleShow = { viewModel.reviewToggleShowLine() },
                                onStepShowLine = { viewModel.reviewStepShowLine(it) },
                                onToggleBest = { viewModel.reviewToggleShowBest() },
                                onStartRetry = { viewModel.reviewStartRetry() },
                                onExitSubMode = { viewModel.reviewExitSubMode() },
                                onSubmitRetryMove = { from, to -> viewModel.reviewSubmitRetryMove(from, to) },
                                onPlayExploreMove = { from, to -> viewModel.reviewPlayExploreMove(from, to) },
                                onUndoExploreMove = { viewModel.reviewUndoExploreMove() },
                                onSelectSpeedPreset = { viewModel.setGameReviewSpeedPreset(it) },
                                onReanalyzeWithPreset = { viewModel.reanalyzeCurrentGameReview(it) },
                                onResumeReview = { viewModel.resumeCurrentGameReview() },
                                onPlayFromPosition = { pos ->
                                    viewModel.playFromPosition(
                                        pos = pos,
                                        playerWhite = pos.sideToMove == PieceColor.WHITE,
                                        preferNeuralMaia = neuralMaiaSelection.isSelected
                                    )
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        BoardWorkspaceMode.ANALYZE, BoardWorkspaceMode.PLAY -> {
                            // ANALYZE & PLAY WORKSPACE (Pure Material 3)
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                        // Clean Material 3 Eval Bar + Compact Status
                        val useMaiaBar = neuralMaiaSelection.isSelected &&
                            studio.position.variant == ChessVariant.STANDARD &&
                            settings.evalBarSource == EvalBarSource.MAIA_WIN_PROB
                        val maiaWinProb = if (useMaiaBar && isEvalFresh) studio.evaluation?.maiaWinProbWhite else null
                        val stockfishBarFresh = studio.barEvaluation?.let { it.fen == currentFen && it.variant == studio.position.variant } == true
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.pointerInput(settings.concealTrigger) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (settings.concealTrigger == com.example.chess.ConcealTrigger.DOUBLE_TAP) {
                                            viewModel.toggleConcealAssistance()
                                        }
                                    },
                                    onLongPress = {
                                        if (settings.concealTrigger == com.example.chess.ConcealTrigger.LONG_PRESS) {
                                            viewModel.toggleConcealAssistance()
                                        }
                                    }
                                )
                            }
                        ) {
                            MaterialEvalBar(
                                scoreCpWhite = studio.barEvaluation?.scoreCpWhite ?: 0,
                                mateIn = studio.barEvaluation?.mateIn,
                                isEvalFresh = if (useMaiaBar) maiaWinProb != null else stockfishBarFresh,
                                maxPawnsScale = settings.engineBoardTweaks.evalBarMaxPawns,
                                winProbWhite = maiaWinProb
                            )
                            if (assistanceConcealed) {
                                Surface(
                                    onClick = { viewModel.setAssistanceConcealed(false) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = cs.secondaryContainer,
                                    border = BorderStroke(1.dp, cs.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("studio_reveal_concealed_pill")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.VisibilityOff,
                                                contentDescription = null,
                                                tint = cs.onSecondaryContainer,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "Hints concealed — tap to reveal",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = cs.onSecondaryContainer
                                            )
                                        }
                                        Icon(
                                            Icons.Filled.Visibility,
                                            contentDescription = "Reveal hints",
                                            tint = cs.onSecondaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(20.dp)
                                    .padding(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val delta = studio.capturedDelta
                                val advStr = when {
                                    delta.materialAdvantageWhite > 0 -> "White +${delta.materialAdvantageWhite}"
                                    delta.materialAdvantageWhite < 0 -> "Black +${-delta.materialAdvantageWhite}"
                                    else -> "Even"
                                }
                                Text(
                                    text = "${studio.position.sideToMove.displayName()} to move · $advStr" +
                                        if (studio.variant != ChessVariant.STANDARD) " · ${studio.variant.displayName}" else "",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (studio.variant == ChessVariant.THREE_CHECK) {
                                    Text(
                                        text = "Checks W:${studio.position.whiteChecksGiven}/3 B:${studio.position.blackChecksGiven}/3",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.tertiary,
                                        maxLines = 1
                                    )
                                } else if (studio.isEvaluating) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            strokeWidth = 1.6.dp,
                                            color = cs.primary,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = "Analyzing",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.primary,
                                            maxLines = 1
                                        )
                                    }
                                } else if (isEvalFresh) {
                                    studio.evaluation?.let { freshEval ->
                                        val detailLabel = when {
                                            freshEval.isMaiaPrimary -> "neural policy"
                                            freshEval.isFusionBlended -> "fusion ±${String.format(java.util.Locale.US, "%.2f", settings.fusionMaxCpLoss / 100.0)} · d${freshEval.depth}"
                                            freshEval.depth > 0 -> "depth ${freshEval.depth}"
                                            else -> "neural"
                                        }
                                        Text(
                                            text = "${freshEval.activeEngineNames.joinToString()} · $detailLabel",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = cs.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        // Crazyhouse Pocket Strip
                        if (studio.variant == ChessVariant.CRAZYHOUSE) {
                            val pocket = if (studio.position.sideToMove == PieceColor.WHITE) {
                                studio.position.whitePocket
                            } else {
                                studio.position.blackPocket
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cs.surfaceContainerLow,
                                border = BorderStroke(1.dp, cs.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text("Pocket:", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                                    if (pocket.isEmpty()) {
                                        Text("Capture pieces to drop", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                    } else {
                                        pocket.distinct().forEach { pt ->
                                            val isSel = studio.pendingDropPiece == pt
                                            FilterChip(
                                                selected = isSel,
                                                onClick = { viewModel.selectCrazyhouseDrop(if (isSel) null else pt) },
                                                label = { Text(Piece(studio.position.sideToMove, pt).unicodeGlyph()) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val displayedEval = studioOverlay.evaluation
                        val studioBookMoves = studioOverlay.bookMoves
                        val studioHangingMarkers = studioOverlay.hangingMarkers

                        // Chessboard Canvas
                        ChessgroundBoardCanvas(
                            position = studio.position,
                            evaluation = displayedEval,
                            selectedSquare = studio.selectedSquare,
                            legalTargets = studio.legalTargetsForSelected,
                            lastMove = studio.lastMove,
                            highlightedThreatSquare = if (assistanceConcealed) null else studio.highlightedThreatSquare,
                            flipped = studio.boardFlipped,
                            ghostMode = settings.ghostMode || assistanceConcealed,
                            showHeatmap = settings.showSquareHeatmap,
                            showMaiaArrow = settings.showMaiaArrow,
                            boardThemeId = settings.selectedBoardThemeId,
                            customBoardFile = settings.customBoardFile,
                            arrowPaletteId = settings.selectedArrowPaletteId,
                            arrowStyleId = settings.selectedArrowStyleId,
                            pieceStyleId = settings.selectedPieceStyleId,
                            motionSpeedId = settings.selectedMotionSpeedId,
                            arrowOpacity = settings.arrowOpacity,
                            arrowThicknessScale = settings.arrowThicknessScale,
                            maxPvArrows = settings.maxPvArrows,
                            curvedKnightArrows = settings.curvedKnightArrows,
                            showArrowRankBadges = settings.showArrowRankBadges,
                            showArrowEvalLabels = settings.showArrowEvalLabels,
                            showPremoveArrow = settings.showPremoveArrow,
                            showOpponentMoveGuess = settings.showOpponentMoveGuess,
                            renderMoveAsSquare = settings.renderMoveAsSquare,
                            onlySuggestPiece = settings.onlySuggestPiece,
                            bookMoves = studioBookMoves,
                            bookArrowOpacity = settings.bookArrowOpacity,
                            hangingMarkers = studioHangingMarkers,
                            coachHighlightSquares = if (assistanceConcealed || settings.coachHideMoves) emptyList() else coachHighlightSquares,
                            queuedPremove = studio.queuedPremove,
                            showBoardCoordinates = settings.showBoardCoordinates,
                            showLegalMoveDots = settings.showLegalMoveDots,
                            showLastMoveHighlight = settings.showLastMoveHighlight,
                            showMoveQualityBadges = settings.showMoveQualityBadges,
                            lastMoveQuality = studio.moveHistory.lastOrNull()?.takeIf { it.qualityConfirmed }?.quality,
                            opponentThreatMove = studio.opponentThreatMove,
                            showThreatArrow = settings.showThreatArrow,
                            hapticFeedbackEnabled = settings.hapticFeedbackEnabled,
                            moveHistoryCount = studio.moveHistory.size,
                            canPremoveColor = if (studio.playMode != StudioPlayMode.ANALYZE) {
                                if (studio.playerColorWhite) PieceColor.WHITE else PieceColor.BLACK
                            } else null,
                            spriteCache = viewModel.pieceSpriteCache,
                            onlineSpritesEnabled = settings.engineBoardTweaks.enableOnlineSprites,
                            onSquareTap = { viewModel.onStudioSquareTapped(it) },
                            onDragMove = { from, to -> viewModel.tryMoveStudio(from, to) }
                        )

                        // Clean 4-Action Material 3 Quick Toolbar with spring tactile buttons
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val undoInteraction = remember { MutableInteractionSource() }
                                OutlinedButton(
                                    onClick = { viewModel.undoStudioMove() },
                                    interactionSource = undoInteraction,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .springPressScale(undoInteraction)
                                        .testTag("studio_undo")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Undo", maxLines = 1)
                                }
                                val flipInteraction = remember { MutableInteractionSource() }
                                OutlinedButton(
                                    onClick = { viewModel.flipStudioBoard() },
                                    interactionSource = flipInteraction,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .springPressScale(flipInteraction)
                                        .testTag("studio_flip")
                                ) {
                                    Icon(Icons.Filled.FlipCameraAndroid, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Flip", maxLines = 1)
                                }
                                val toolsInteraction = remember { MutableInteractionSource() }
                                FilledTonalButton(
                                    onClick = { showOverlaysSheet = true },
                                    interactionSource = toolsInteraction,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .springPressScale(toolsInteraction)
                                        .testTag("studio_overlays_button")
                                ) {
                                    Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Tools", maxLines = 1)
                                }
                                val reviewInteraction = remember { MutableInteractionSource() }
                                Button(
                                    onClick = {
                                        if (studio.moveHistory.isNotEmpty()) {
                                            viewModel.reviewCurrentStudioGame()
                                        } else {
                                            showImportSheet = true
                                        }
                                    },
                                    interactionSource = reviewInteraction,
                                    shape = RoundedCornerShape(14.dp),
                                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .springPressScale(reviewInteraction)
                                        .testTag("studio_review_cta")
                                ) {
                                    Icon(Icons.Filled.Insights, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Review", maxLines = 1)
                                }
                            }
                        }

                        // Match controls follow the board directly so transient premove/thinking
                        // rows cannot move it: every conditional row belongs BELOW the card.
                        if (activeWorkspace == BoardWorkspaceMode.PLAY) {
                            PlayMatchControlCard(
                                studio = studio,
                                persona = persona,
                                neuralMaiaLabel = if (neuralMaiaSelection.isSelected) neuralMaiaSelection.label else "Neural Maia",
                                neuralMaiaSelected = neuralMaiaSelection.isSelected,
                                onSelectPlayMode = { viewModel.setStudioPlayMode(it) },
                                onSelectBot = { viewModel.selectStudioBot(it) },
                                onSelectColorWhite = { viewModel.setStudioPlayerColor(it) },
                                onSelectTimeControl = { viewModel.setBotTimeControl(it) },
                                onSelectMaiaVariety = { temp, topP -> viewModel.setMaiaBotVariety(temp, topP) },
                                onToggleMaiaOpeningVariety = { viewModel.setMaiaOpeningVariety(!studio.maiaOpeningVariety) },
                                onToggleMaiaHumanPauses = { viewModel.setMaiaHumanPauses(!studio.maiaHumanPauses) },
                                onRequestHint = { viewModel.requestCoachHint() },
                                onDismissRetry = { viewModel.dismissCoachRetryAndContinue() },
                                onRetryBlunder = { viewModel.retryLastBlunder() },
                                onRematch = { viewModel.resetStudioBoard() },
                                onReviewMatch = { viewModel.reviewCurrentStudioGame() }
                            )

                            studio.queuedPremove?.let { premove ->
                                QueuedPremoveControl(premove.uci) { viewModel.clearQueuedPremove() }
                            }
                        }

                        // Premove Intelligence Strip (only when active)
                        val freshEval = if (isEvalFresh) studioOverlay.evaluation else null
                        val premoveSan = freshEval?.premoveSan
                        if (settings.showPremoveArrow && !premoveSan.isNullOrBlank()) {
                            val bestSan = freshEval.pvLines.firstOrNull()?.movesSan?.firstOrNull()
                            val oppSan = freshEval.opponentReplySan
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cs.tertiaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_premove_card")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Filled.Bolt, contentDescription = null, tint = cs.onTertiaryContainer, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = buildString {
                                            if (!bestSan.isNullOrBlank()) append("$bestSan → ")
                                            if (!oppSan.isNullOrBlank()) append("Opp $oppSan → ")
                                            append("Premove $premoveSan")
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.onTertiaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = if (freshEval.premoveIsSafe) "Premove safe" else "Premove risky",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onTertiaryContainer
                                    )
                                }
                            }
                        }

                        // Multi-PV Engine Evaluation Bento Card
                        PastelBentoCard(
                            tone = PastelCardTone.CERAMIC,
                            cornerRadius = 24.dp,
                            contentPadding = PaddingValues(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val cardEval = if (!settings.onlySuggestPiece) freshEval else null
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val isMaiaPrimary = cardEval?.isMaiaPrimary == true
                                    val isFusionBlended = cardEval?.isFusionBlended == true
                                    Text(
                                        text = when {
                                            isMaiaPrimary -> "Maia Policy Moves"
                                            isFusionBlended -> "Fusion Lines (Maia × SF)"
                                            else -> "Engine Lines"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .widthIn(max = 200.dp)
                                            .horizontalScroll(rememberScrollState())
                                    ) {
                                        val maiaWin = if (!assistanceConcealed && !studioOverlay.delayPending && isEvalFresh) {
                                            studio.evaluation?.maiaWinProbWhite
                                        } else null
                                        if (maiaWin != null && settings.evalBarSource != EvalBarSource.MAIA_WIN_PROB) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = cs.tertiaryContainer
                                            ) {
                                                Text(
                                                    text = formatMaiaWinProb(maiaWin),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = cs.onTertiaryContainer,
                                                    maxLines = 1,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        val maiaSan = if (cardEval != null && !isMaiaPrimary && settings.showMaiaArrow) {
                                            cardEval.maiaPredictionSan
                                        } else null
                                        if (!maiaSan.isNullOrBlank()) {
                                            val confText = formatMaiaBadge(cardEval?.maiaConfidence ?: 0f)
                                            val prefix = if (cardEval?.maiaPredictsCurrent == true) "Maia" else "Maia opp"
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = cs.secondaryContainer
                                            ) {
                                                Text(
                                                    text = "$prefix: $maiaSan ($confText)",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = cs.onSecondaryContainer,
                                                    maxLines = 1,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        } else {
                                            val oppSan = if (cardEval != null && settings.showOpponentMoveGuess) {
                                                cardEval.opponentReplySan
                                            } else null
                                            if (!oppSan.isNullOrBlank()) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = cs.secondaryContainer
                                                ) {
                                                    Text(
                                                        text = "Opp Guess: $oppSan",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = cs.onSecondaryContainer,
                                                        maxLines = 1,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                val lines = cardEval?.pvLines.orEmpty()
                                if (lines.isNotEmpty()) {
                                    Text(
                                        text = "Analysis: ${cardEval?.activeEngineNames?.joinToString().orEmpty()} · " +
                                            when {
                                                cardEval?.isMaiaPrimary == true -> "neural policy"
                                                cardEval?.isFusionBlended == true -> "fusion (±${String.format(java.util.Locale.US, "%.2f", settings.fusionMaxCpLoss / 100.0)}) · depth ${cardEval.depth}"
                                                else -> "depth ${cardEval?.depth}"
                                            } +
                                            if (!studio.position.externalStateComplete) " · incomplete variant state" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                                if (lines.isEmpty()) {
                                    val gameResult = studio.gameResultText
                                    val maiaErr = studio.maiaStatusLine
                                    val emptyText = when {
                                        assistanceConcealed -> "Hints concealed — tap Reveal above to show lines"
                                        studioOverlay.delayPending -> "Delaying hint reveal…"
                                        settings.onlySuggestPiece -> "Piece-only hints active (full lines hidden)"
                                        settings.movesOnDemand && studio.selectedSquare == null -> "Tap a piece on the board to view its lines"
                                        settings.onlyCalculateOwnTurn && isEvalFresh && freshEval == null -> "Hints paused on opponent's turn"
                                        !gameResult.isNullOrBlank() -> gameResult
                                        studio.isEvaluating -> "Calculating lines…"
                                        !maiaErr.isNullOrBlank() -> maiaErr
                                        else -> "No engine lines yet"
                                    }
                                    Text(
                                        text = emptyText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (!studio.isEvaluating && !maiaErr.isNullOrBlank()) cs.error else cs.onSurfaceVariant
                                    )
                                } else {
                                    lines.forEach { pv ->
                                        val firstUci = pv.movesUci.firstOrNull()
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = cs.surfaceContainerLow,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable(enabled = !firstUci.isNullOrBlank()) {
                                                    if (!firstUci.isNullOrBlank()) viewModel.playUciInStudio(firstUci)
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = if (pv.rank == 1) cs.primary else cs.surfaceContainerHigh
                                                ) {
                                                    Text(
                                                        text = pv.formattedScore,
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontWeight = FontWeight.Bold,
                                                            fontFeatureSettings = "tnum"
                                                        ),
                                                        color = if (pv.rank == 1) cs.onPrimary else cs.onSurface,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                    )
                                                }
                                                Text(
                                                    text = pv.movesSan.joinToString(" "),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = cs.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                IconButton(onClick = {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    val text = "FEN: $currentFen\n${pv.formattedScore} · ${pv.movesSan.joinToString(" ")}"
                                                    clipboard.setPrimaryClip(ClipData.newPlainText("Chess analysis line", text))
                                                    Toast.makeText(context, "Analysis line copied", Toast.LENGTH_SHORT).show()
                                                }, modifier = Modifier.size(36.dp)) {
                                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy analysis line", modifier = Modifier.size(18.dp), tint = cs.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }

                                // Move History Ticker
                                if (studio.moveHistory.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        studio.moveHistory.takeLast(14).forEach { rec ->
                                            val qColor = if (rec.qualityConfirmed) qualityColor(rec.quality) else cs.outlineVariant
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = cs.surfaceContainerLow,
                                                border = BorderStroke(1.dp, qColor.copy(alpha = 0.4f))
                                            ) {
                                                Text(
                                                    text = "${rec.ply}. ${rec.san}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = cs.onSurface,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Opening Explorer Soft Periwinkle Bento Card
                        val opening = studio.opening
                        if (studio.variant == ChessVariant.STANDARD && opening != null) {
                            PastelBentoCard(
                                tone = PastelCardTone.PERIWINKLE,
                                cornerRadius = 24.dp,
                                contentPadding = PaddingValues(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "${opening.eco} · ${opening.name}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (opening.continuations.isNotEmpty()) {
                                        Text("Curated offline continuations", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                    }
                                    opening.continuations.forEach { cont ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = cs.surfaceContainerLow,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { viewModel.playUciInStudio(cont.uci) }
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Text(
                                                    text = cont.san,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = cs.primary,
                                                    modifier = Modifier.width(40.dp)
                                                )
                                                Text(
                                                    text = cont.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = cs.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Coach & Ask Soft Lavender Bento Card
                        PastelBentoCard(
                            tone = PastelCardTone.LAVENDER,
                            cornerRadius = 24.dp,
                            contentPadding = PaddingValues(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${persona.titleBadge} ${persona.name} (${persona.rating})",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = cs.onSurface
                                        )
                                        Text(
                                            text = persona.playStyle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.triggerCoachAlert(forceSpeak = true) },
                                        modifier = Modifier.testTag("studio_speak_coach")
                                    ) {
                                        Icon(Icons.Filled.RecordVoiceOver, contentDescription = "Speak Coach Commentary", tint = cs.primary)
                                    }
                                    IconButton(onClick = { viewModel.toggleVoiceMute() }) {
                                        Icon(
                                            if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = "Toggle Coach Voice Mute",
                                            tint = if (isMuted) cs.error else cs.onSurfaceVariant
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    viewModel.coachEngine.personas.forEach { npc ->
                                        FilterChip(
                                            selected = npc.id == persona.id,
                                            onClick = { viewModel.selectPersona(npc.id) },
                                            label = { Text(npc.name) },
                                            modifier = Modifier.testTag("persona_chip_${npc.id}")
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Image(
                                        painter = painterResource(id = persona.avatarRes),
                                        contentDescription = persona.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(width = 84.dp, height = 90.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 2.dp),
                                        color = cs.surfaceContainerLowest,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = if (assistanceConcealed) "Hints hidden" else latestCoachAlert,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = cs.onSurface,
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CoachToolAction.entries.forEach { tool ->
                                        FilterChip(
                                            selected = false,
                                            onClick = { viewModel.executeCoachTool(tool) },
                                            label = { Text(tool.label) },
                                            modifier = Modifier.testTag("coach_tool_${tool.id}")
                                        )
                                    }
                                    FilterChip(
                                        selected = settings.coachHideMoves,
                                        onClick = { viewModel.setCoachHideMoves(!settings.coachHideMoves) },
                                        label = { Text(if (settings.coachHideMoves) "Moves Hidden" else "Hide Moves") },
                                        modifier = Modifier.testTag("coach_hide_moves_chip")
                                    )
                                    if (coachMessages.isNotEmpty()) {
                                        FilterChip(
                                            selected = false,
                                            onClick = { viewModel.clearCoachConversation() },
                                            label = { Text("Clear") },
                                            modifier = Modifier.testTag("coach_clear_chat_chip")
                                        )
                                    }
                                }

                                StudioCoachQuestionBar(
                                    personaName = persona.name,
                                    onSend = { viewModel.askCoachQuestion(it) }
                                )

                                coachQuestionStatus?.let { status ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                            .testTag("coach_question_status")
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        Text(status, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                                    }
                                }

                                if (coachMessages.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        coachMessages.takeLast(3).forEach { msg ->
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (msg.isUserQuery) cs.secondaryContainer else cs.surfaceContainerLow,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = if (msg.isUserQuery) "You"
                                                        else buildString {
                                                            append(msg.personaName.ifBlank { persona.name })
                                                            if (msg.movesHidden) append(" · Hint-Only")
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (msg.isUserQuery) cs.onSecondaryContainer else cs.primary
                                                    )
                                                    Text(
                                                        text = msg.text,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = if (msg.isUserQuery) cs.onSecondaryContainer else cs.onSurface
                                                    )
                                                    if (!msg.isUserQuery && (msg.concepts.isNotEmpty() || msg.highlightedSquares.isNotEmpty())) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .horizontalScroll(rememberScrollState()),
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            if (msg.highlightedSquares.isNotEmpty()) {
                                                                val isHighlighted = coachHighlightSquares.map { it.algebraic } == msg.highlightedSquares
                                                                FilterChip(
                                                                    selected = isHighlighted,
                                                                    onClick = { viewModel.selectCoachHighlightSquares(msg.highlightedSquares) },
                                                                    label = {
                                                                        Text(
                                                                            "Squares: ${msg.highlightedSquares.take(4).joinToString(",")}",
                                                                            style = MaterialTheme.typography.labelSmall
                                                                        )
                                                                    }
                                                                )
                                                            }
                                                            msg.concepts.forEach { concept ->
                                                                Surface(
                                                                    shape = RoundedCornerShape(6.dp),
                                                                    color = cs.primaryContainer
                                                                ) {
                                                                    Text(
                                                                        text = concept,
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = cs.onPrimaryContainer,
                                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                    if (!msg.isUserQuery && !msg.factCheckWarning.isNullOrBlank()) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = cs.errorContainer
                                                        ) {
                                                            Text(
                                                                text = "Check: ${msg.factCheckWarning}",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = cs.onErrorContainer,
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                            )
                                                        }
                                                    }
                                                    if (!msg.isUserQuery && msg.runtimeSource.isNotBlank()) {
                                                        Text(msg.runtimeSource, style = MaterialTheme.typography.labelSmall,
                                                            color = cs.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.floatingDockBottomClearance(28.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportSheet) {
        val currentPgn = remember(studio.moveHistory, studio.variant, studio.pgnResult, studio.startPosition) {
            ChessBoardEngine.buildPgn(studio.moveHistory, studio.variant, studio.pgnResult, startPosition = studio.startPosition)
        }
        ChessComImportSheet(
            savedUsername = settings.chessComUsername,
            syncState = chessComSync,
            savedLichessUsername = settings.lichessUsername,
            lichessSyncState = lichessSync,
            currentBoardPgn = currentPgn,
            currentBoardFen = currentFen,
            hasCurrentBoardMoves = studio.moveHistory.isNotEmpty(),
            onDismiss = { showImportSheet = false },
            onFetchGames = { viewModel.fetchChessComRecentGames(it) },
            onForgetUsername = { viewModel.forgetChessComUsername() },
            onFetchLichessGames = { user, filter -> viewModel.fetchLichessRecentGames(user, filter) },
            onSelectLichessPerfFilter = { viewModel.setLichessPerfFilter(it) },
            onForgetLichessUsername = { viewModel.forgetLichessUsername() },
            onSelectChessComGame = { viewModel.importChessComGameForReview(it) },
            onReviewCurrentBoard = { viewModel.reviewCurrentStudioGame() },
            onImportPgn = { viewModel.importRawPgnForReview(it) },
            onLoadPgnInStudio = { viewModel.importRawPgnIntoStudio(it) },
            onLoadFen = { viewModel.loadFenIntoStudio(it) },
            onOpenBoardEditor = { showBoardEditor = true }
        )
    }

    if (showBoardEditor) {
        BoardEditorDialog(
            initialPosition = studio.position,
            boardThemeId = settings.selectedBoardThemeId,
            pieceStyleId = settings.selectedPieceStyleId,
            onDismiss = { showBoardEditor = false },
            onAnalyzePosition = { pos ->
                if (studio.variant != ChessVariant.STANDARD) viewModel.selectVariant(ChessVariant.STANDARD)
                viewModel.setBoardWorkspaceMode(BoardWorkspaceMode.ANALYZE)
                viewModel.loadFenIntoStudio(pos.toFen())
            },
            onPlayFromPosition = { pos ->
                viewModel.playFromPosition(
                    pos = pos,
                    playerWhite = pos.sideToMove == PieceColor.WHITE,
                    preferNeuralMaia = neuralMaiaSelection.isSelected
                )
            }
        )
    }

    if (showOverlaysSheet) {
        BoardOverlaysSheet(
            settings = settings,
            selectedVariant = studio.variant,
            onDismiss = { showOverlaysSheet = false },
            onSelectVariant = { viewModel.selectVariant(it) },
            onTogglePremove = { viewModel.setShowPremoveArrow(!settings.showPremoveArrow) },
            onToggleOppGuess = { viewModel.setShowOpponentMoveGuess(!settings.showOpponentMoveGuess) },
            onToggleHuman = { viewModel.toggleShowMaiaArrow() },
            neuralMaiaSelection = neuralMaiaSelection,
            onSelectMaiaRole = { viewModel.setNeuralMaiaRole(it) },
            onSelectFusionMaxCpLoss = { viewModel.setFusionMaxCpLoss(it) },
            onSelectEvalBarSource = { viewModel.setEvalBarSource(it) },
            maiaStatusLine = maiaStatusLine,
            onRetryMaia = { viewModel.retryNeuralMaia() },
            onToggleThreat = { viewModel.toggleShowThreatArrow() },
            onToggleHeatmap = { viewModel.toggleShowHeatmap() },
            onToggleHangingPieces = { viewModel.setShowHangingPieces(!settings.showHangingPieces) },
            onToggleSquares = { viewModel.setRenderMoveAsSquare(!settings.renderMoveAsSquare) },
            onToggleOnlySuggestPiece = { viewModel.setOnlySuggestPiece(!settings.onlySuggestPiece) },
            onToggleMovesOnDemand = { viewModel.setMovesOnDemand(!settings.movesOnDemand) },
            onToggleOnlyOwnTurn = { viewModel.setOnlyCalculateOwnTurn(!settings.onlyCalculateOwnTurn) },
            onToggleReverseSide = { viewModel.setReverseSideMode(!settings.reverseSideMode) },
            onSelectMoveDelayMs = { viewModel.setMoveDisplayDelayMs(it) },
            onSelectConcealTrigger = { viewModel.setConcealTrigger(it) },
            assistanceConcealed = assistanceConcealed,
            onToggleConcealAssistance = { viewModel.toggleConcealAssistance() },
            openingBookInfo = openingBookInfo,
            onToggleBookArrows = { viewModel.setShowOpeningBookArrows(!settings.showOpeningBookArrows) },
            onChangeBookArrowOpacity = { viewModel.setBookArrowOpacity(it) },
            onImportOpeningBook = { name, bytes -> viewModel.importOpeningBookBytes(name, bytes) },
            onClearOpeningBook = { viewModel.clearOpeningBook() },
            onToggleGhostMode = { viewModel.toggleGhostMode() },
            onToggleDynamicColor = { viewModel.setUseDynamicColor(it) },
            onOpenImportPgnFen = { showImportSheet = true },
            onOpenBoardEditor = { showBoardEditor = true },
            onPlayFromHere = {
                viewModel.playFromPosition(
                    pos = studio.position,
                    playerWhite = studio.position.sideToMove == PieceColor.WHITE,
                    preferNeuralMaia = neuralMaiaSelection.isSelected
                )
            },
            onSaveGame = { viewModel.saveStudioGameToArchive() },
            onResetBoard = { viewModel.resetStudioBoard() }
        )
    }

    PromotionPickerDialogIfNeeded(
        pending = studio.pendingPromotion,
        pieceStyleId = settings.selectedPieceStyleId,
        onSelect = { viewModel.confirmStudioPromotion(it) },
        onDismiss = { viewModel.cancelStudioPromotion() }
    )

    val puzzlePendingPromo = puzzleState.pendingPromotion?.let { (from, to) ->
        PendingPromotion(from = from, to = to, color = puzzleState.position.sideToMove)
    }
    PromotionPickerDialogIfNeeded(
        pending = puzzlePendingPromo,
        pieceStyleId = settings.selectedPieceStyleId,
        onSelect = { viewModel.confirmPuzzlePromotion(it) },
        onDismiss = { viewModel.cancelPuzzlePromotion() }
    )
}

/** Kept below the board so queuing or cancelling a premove cannot shift its position. */
@Composable
internal fun QueuedPremoveControl(uci: String, onCancel: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = cs.tertiaryContainer,
        modifier = Modifier.fillMaxWidth().testTag("queued_premove_control")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Premove Armed: ${uci.uppercase()}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = cs.onTertiaryContainer
            )
            IconButton(onClick = onCancel) {
                Icon(Icons.Filled.Close, contentDescription = "Cancel Premove", tint = cs.onTertiaryContainer)
            }
        }
    }
}

@Composable
private fun PlayMatchControlCard(
    studio: com.example.viewmodel.StudioUiState,
    persona: com.example.coach.NpcPersona,
    neuralMaiaLabel: String,
    neuralMaiaSelected: Boolean,
    onSelectPlayMode: (StudioPlayMode) -> Unit,
    onSelectBot: (String) -> Unit,
    onSelectColorWhite: (Boolean) -> Unit,
    onSelectTimeControl: (BotTimeControl) -> Unit,
    onSelectMaiaVariety: (Float, Float) -> Unit,
    onToggleMaiaOpeningVariety: () -> Unit,
    onToggleMaiaHumanPauses: () -> Unit,
    onRequestHint: () -> Unit,
    onDismissRetry: () -> Unit,
    onRetryBlunder: () -> Unit,
    onRematch: () -> Unit,
    onReviewMatch: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isNeuralMaiaBot = studio.selectedBotId == MaiaMoveSampler.NEURAL_MAIA_BOT_ID
    val activeBot = remember(studio.selectedBotId) { ChessBotRoster.byId(studio.selectedBotId) }

    PastelBentoCard(
        tone = PastelCardTone.PEACH,
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = studio.playMode == StudioPlayMode.PLAY_BOT,
                    onClick = { onSelectPlayMode(StudioPlayMode.PLAY_BOT) },
                    label = { Text("Bot Match") },
                    leadingIcon = { Icon(Icons.Filled.SmartToy, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("studio_mode_bot")
                )
                FilterChip(
                    selected = studio.playMode == StudioPlayMode.PLAY_COACH,
                    onClick = { onSelectPlayMode(StudioPlayMode.PLAY_COACH) },
                    label = { Text("Coach Match") },
                    leadingIcon = { Icon(Icons.Filled.School, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("studio_mode_coach")
                )
                Spacer(Modifier.weight(1f))
                FilledTonalButton(
                    onClick = onRequestHint,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("studio_coach_hint_button")
                ) {
                    Icon(Icons.Filled.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Hint")
                }
            }

            if (studio.playMode == StudioPlayMode.PLAY_BOT) {
                // Bring the selected bot into view when the selection changes.
                val botScrollState = rememberScrollState()
                var botRowRootX by remember { mutableStateOf(0f) }
                val botPositions = remember { mutableStateMapOf<String, Float>() }
                LaunchedEffect(studio.selectedBotId) {
                    // Wait for this card's own layout, never reuse another selection's coordinate.
                    val target = snapshotFlow { botPositions[studio.selectedBotId] }.filterNotNull().first()
                    botScrollState.animateScrollTo((target - 12f).coerceAtLeast(0f).toInt())
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { botRowRootX = it.positionInWindow().x }
                        .horizontalScroll(botScrollState),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // First-class offline Neural Maia / DoppelMaia opponent card
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isNeuralMaiaBot) cs.tertiaryContainer else cs.surfaceContainerLow,
                        border = BorderStroke(
                            width = if (isNeuralMaiaBot) 1.5.dp else 1.dp,
                            color = if (isNeuralMaiaBot) cs.tertiary else cs.outlineVariant
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectBot(MaiaMoveSampler.NEURAL_MAIA_BOT_ID) }
                            .onGloballyPositioned { c ->
                                botPositions[MaiaMoveSampler.NEURAL_MAIA_BOT_ID] =
                                    c.positionInWindow().x - botRowRootX + botScrollState.value
                            }
                            .testTag("studio_bot_neural_maia")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(cs.tertiary.copy(alpha = 0.18f))
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Psychology,
                                    contentDescription = neuralMaiaLabel,
                                    tint = cs.tertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = neuralMaiaLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isNeuralMaiaBot) cs.onTertiaryContainer else cs.onSurface,
                                    maxLines = 1
                                )
                                Text(
                                    text = if (neuralMaiaSelected) "Human neural" else "Enable in Engines",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isNeuralMaiaBot) cs.onTertiaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    ChessBotRoster.bots.forEach { bot ->
                        val isSel = bot.id == studio.selectedBotId
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSel) cs.primaryContainer else cs.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (isSel) 1.6.dp else 1.dp,
                                color = if (isSel) cs.primary else cs.outlineVariant
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onSelectBot(bot.id) }
                                .onGloballyPositioned { c ->
                                    botPositions[bot.id] =
                                        c.positionInWindow().x - botRowRootX + botScrollState.value
                                }
                                .testTag("studio_bot_${bot.id}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = bot.avatarRes),
                                    contentDescription = bot.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(
                                            width = if (isSel) 1.5.dp else 0.8.dp,
                                            color = if (isSel) cs.primary else cs.outlineVariant,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                )
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = bot.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSel) cs.onPrimaryContainer else cs.onSurface
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isSel) cs.primary.copy(alpha = 0.18f) else cs.secondaryContainer,
                                        ) {
                                            Text(
                                                text = bot.badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isSel) cs.primary else cs.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = bot.tier,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSel) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // Selected-opponent blurb, mirroring chess.com's bot detail line.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        painter = painterResource(id = activeBot.avatarRes),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeBot.name,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                            maxLines = 1
                        )
                        Text(
                            text = activeBot.description,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = studio.playerColorWhite,
                    onClick = { onSelectColorWhite(true) },
                    label = { Text("Play White") },
                    modifier = Modifier.testTag("studio_play_white")
                )
                FilterChip(
                    selected = !studio.playerColorWhite,
                    onClick = { onSelectColorWhite(false) },
                    label = { Text("Play Black") },
                    modifier = Modifier.testTag("studio_play_black")
                )
            }

            // Optional Neural Maia humanization controls (Temperature / Top-P, Opening Variety, Human Pauses)
            if (studio.playMode == StudioPlayMode.PLAY_BOT && isNeuralMaiaBot) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Style:", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    listOf(
                        Triple("Sharp", 0.35f, 0.70f),
                        Triple("Balanced", 0.85f, 0.90f),
                        Triple("Creative", 1.25f, 0.96f)
                    ).forEach { (lbl, temp, topP) ->
                        val selected = kotlin.math.abs(studio.maiaTemperature - temp) < 0.08f
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectMaiaVariety(temp, topP) },
                            label = { Text(lbl) },
                            modifier = Modifier.testTag("maia_temp_${lbl.lowercase()}")
                        )
                    }
                    FilterChip(
                        selected = studio.maiaOpeningVariety,
                        onClick = onToggleMaiaOpeningVariety,
                        label = { Text("5-move variety") },
                        modifier = Modifier.testTag("maia_opening_variety")
                    )
                    FilterChip(
                        selected = studio.maiaHumanPauses,
                        onClick = onToggleMaiaHumanPauses,
                        label = { Text("Human pauses") },
                        modifier = Modifier.testTag("maia_human_pauses")
                    )
                }
            }

            // Optional Offline Match Clocks
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Clock:", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                BotTimeControl.entries.forEach { tc ->
                    FilterChip(
                        selected = studio.botTimeControl == tc,
                        onClick = { onSelectTimeControl(tc) },
                        label = { Text(tc.label) },
                        modifier = Modifier.testTag("studio_clock_${tc.name.lowercase()}")
                    )
                }
            }

            if (studio.botTimeControl != BotTimeControl.UNLIMITED &&
                studio.whiteClockMs != null &&
                studio.blackClockMs != null
            ) {
                val whiteActive = !studio.gameStatus.isOver && studio.position.sideToMove == PieceColor.WHITE
                val blackActive = !studio.gameStatus.isOver && studio.position.sideToMove == PieceColor.BLACK
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val whiteLow = studio.whiteClockMs < 10_000L
                    val blackLow = studio.blackClockMs < 10_000L
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            whiteLow -> cs.errorContainer
                            whiteActive -> cs.primaryContainer
                            else -> cs.surfaceContainerLow
                        },
                        border = BorderStroke(
                            if (whiteActive) 1.5.dp else 1.dp,
                            if (whiteLow) cs.error else if (whiteActive) cs.primary else cs.outlineVariant
                        ),
                        modifier = Modifier.weight(1f).testTag("studio_clock_white_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("White", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                            Text(
                                text = MaiaMoveSampler.formatClockMs(studio.whiteClockMs),
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = if (whiteLow) cs.onErrorContainer else cs.onSurface
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = when {
                            blackLow -> cs.errorContainer
                            blackActive -> cs.primaryContainer
                            else -> cs.surfaceContainerLow
                        },
                        border = BorderStroke(
                            if (blackActive) 1.5.dp else 1.dp,
                            if (blackLow) cs.error else if (blackActive) cs.primary else cs.outlineVariant
                        ),
                        modifier = Modifier.weight(1f).testTag("studio_clock_black_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Black", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                            Text(
                                text = MaiaMoveSampler.formatClockMs(studio.blackClockMs),
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = if (blackLow) cs.onErrorContainer else cs.onSurface
                            )
                        }
                    }
                }
            }

            if (studio.botStatusLine.isNotBlank() || studio.isBotThinking) {
                val oppAvatar = if (studio.playMode == StudioPlayMode.PLAY_COACH) persona.avatarRes else activeBot.avatarRes
                val oppName = if (studio.playMode == StudioPlayMode.PLAY_COACH) persona.name else activeBot.name
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Image(
                        painter = painterResource(id = oppAvatar),
                        contentDescription = oppName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, cs.outlineVariant, RoundedCornerShape(10.dp))
                    )
                    Surface(
                        shape = RoundedCornerShape(topStart = 4.dp, topEnd = 14.dp, bottomStart = 14.dp, bottomEnd = 14.dp),
                        color = cs.surfaceContainerLow,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = oppName,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.primary,
                                maxLines = 1
                            )
                            Text(
                                text = if (studio.isBotThinking) {
                                    "$oppName is thinking…"
                                } else studio.botStatusLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurface
                            )
                        }
                    }
                }
            }

            if (!studio.coachRetryPrompt.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(studio.coachRetryPrompt, style = MaterialTheme.typography.bodySmall, color = cs.onErrorContainer)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                        ) {
                            OutlinedButton(onClick = onDismissRetry) { Text("Continue") }
                            Button(onClick = onRetryBlunder) {
                                Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Retry")
                            }
                        }
                    }
                }
            }

            if (!studio.gameResultText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = studio.gameResultText,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(onClick = onReviewMatch) { Text("Review") }
                        Button(onClick = onRematch, modifier = Modifier.testTag("studio_bot_rematch")) {
                            Text("Rematch")
                        }
                    }
                }
            }
        }
    }
}

private data class StudioOverlay(
    val evaluation: com.example.chess.EngineEvaluation?,
    val bookMoves: List<com.example.chess.BookMoveEntry>,
    val hangingMarkers: List<com.example.chess.HangingPieceMarker>,
    val delayPending: Boolean = false
)

/** Shared overlay state prevents fullscreen and normal Studio from diverging. */
@Composable
private fun rememberStudioOverlay(
    viewModel: AcasMainViewModel,
    studio: com.example.viewmodel.StudioUiState,
    settings: com.example.data.AcasSettings,
    openingBookInfo: com.example.viewmodel.OpeningBookUiInfo?,
    concealed: Boolean
): StudioOverlay {
    val delayState = remember(studio.position, settings.moveDisplayDelayMs) {
        mutableStateOf(settings.moveDisplayDelayMs > 0)
    }
    LaunchedEffect(delayState) {
        if (delayState.value) {
            kotlinx.coroutines.delay(settings.moveDisplayDelayMs.toLong())
            delayState.value = false
        }
    }
    val pending = delayState.value
    val baseColor = if (studio.playMode != StudioPlayMode.ANALYZE) {
        if (studio.playerColorWhite) PieceColor.WHITE else PieceColor.BLACK
    } else if (studio.boardFlipped) PieceColor.BLACK else PieceColor.WHITE
    val playerColor = if (settings.reverseSideMode) baseColor.opposite() else baseColor
    val filtered = com.example.chess.HintFilters.filterForDisplay(
        studio.evaluation, studio.position.sideToMove, playerColor, settings.onlyCalculateOwnTurn,
        settings.movesOnDemand, studio.selectedSquare, concealed, pending
    )
    var loadedBookMoves by remember(studio.position, openingBookInfo, settings.showOpeningBookArrows) {
        mutableStateOf<List<com.example.chess.BookMoveEntry>>(emptyList())
    }
    LaunchedEffect(studio.position, openingBookInfo, settings.showOpeningBookArrows) {
        if (settings.showOpeningBookArrows) {
            loadedBookMoves = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                viewModel.lookupStudioOpeningBook(studio.position)
            }
        }
    }
    val bookMoves = remember(loadedBookMoves, studio.position, settings.showOpeningBookArrows, settings.onlyCalculateOwnTurn,
        settings.movesOnDemand, studio.selectedSquare, playerColor, concealed, pending) {
        val hidden = concealed || pending || !settings.showOpeningBookArrows ||
            (settings.onlyCalculateOwnTurn && studio.position.sideToMove != playerColor)
        if (hidden) emptyList() else loadedBookMoves.filter { move ->
            !settings.movesOnDemand || (studio.selectedSquare != null &&
                move.uci.startsWith(studio.selectedSquare!!.algebraic, ignoreCase = true))
        }
    }
    val hangingMarkers = remember(studio.position, playerColor, settings.showHangingPieces, concealed) {
        if (concealed || !settings.showHangingPieces) emptyList()
        else com.example.chess.BoardTacticalAnalyzer.findHangingPieces(studio.position, playerColor)
    }
    return StudioOverlay(filtered, bookMoves, hangingMarkers, pending)
}

@Composable
private fun FullscreenStudioBoard(
    viewModel: AcasMainViewModel,
    studio: com.example.viewmodel.StudioUiState,
    settings: com.example.data.AcasSettings,
    locale: AcasLocaleBundle,
    isEvalFresh: Boolean,
    latestCoachAlert: String,
    persona: com.example.coach.NpcPersona,
    overlay: StudioOverlay,
    assistanceConcealed: Boolean
) {
    val cs = MaterialTheme.colorScheme
    // Streaming snapshots recompose this board often; build the FEN once per position.
    val fsCurrentFen = remember(studio.position) { studio.position.toFen() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(settings.concealTrigger) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (settings.concealTrigger == com.example.chess.ConcealTrigger.DOUBLE_TAP) {
                                    viewModel.toggleConcealAssistance()
                                }
                            },
                            onLongPress = {
                                if (settings.concealTrigger == com.example.chess.ConcealTrigger.LONG_PRESS) {
                                    viewModel.toggleConcealAssistance()
                                }
                            }
                        )
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val freshEval = if (isEvalFresh) overlay.evaluation else null
                        val topPv = freshEval?.pvLines?.firstOrNull()
                        val isFsMaiaPrimary = freshEval?.isMaiaPrimary == true
                        val fsWinText = freshEval?.maiaWinProbWhite?.let { formatMaiaWinProb(it) }
                        val fsBarScore = studio.barEvaluation
                            ?.takeIf { it.fen == fsCurrentFen && it.variant == studio.position.variant }
                            ?.pvLines?.firstOrNull()?.formattedScore
                        val fsTitleScore = when {
                            settings.evalBarSource == EvalBarSource.MAIA_WIN_PROB && fsWinText != null -> fsWinText
                            fsBarScore != null -> fsBarScore
                            isFsMaiaPrimary -> fsWinText ?: topPv?.formattedScore ?: "…"
                            else -> topPv?.formattedScore ?: "…"
                        }
                        val fsSubtitleMove = when {
                            assistanceConcealed -> "Assistance concealed"
                            overlay.delayPending -> "Delaying hints…"
                            settings.ghostMode -> "${locale.ghostMode} active"
                            settings.onlySuggestPiece -> "Piece-only hints"
                            isFsMaiaPrimary && topPv != null ->
                                "Maia ${topPv.movesSan.firstOrNull() ?: "—"} (${topPv.formattedScore})"
                            freshEval?.isFusionBlended == true && topPv != null ->
                                "Fusion ${topPv.movesSan.firstOrNull() ?: "—"} (${topPv.formattedScore})"
                            topPv != null -> "Best ${topPv.movesSan.firstOrNull() ?: "—"}"
                            !freshEval?.maiaPredictionSan.isNullOrBlank() ->
                                "Maia ${freshEval?.maiaPredictionSan} (${formatMaiaBadge(freshEval?.maiaConfidence ?: 0f)})"
                            else -> "Best —"
                        }
                        Text(
                            text = "${studio.opening?.name ?: studio.variant.displayName} · $fsTitleScore",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${studio.position.sideToMove.displayName()} to move · $fsSubtitleMove",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (assistanceConcealed) {
                        IconButton(
                            onClick = { viewModel.setAssistanceConcealed(false) },
                            modifier = Modifier.size(38.dp).testTag("studio_fullscreen_reveal_concealed")
                        ) {
                            Icon(Icons.Filled.Visibility, contentDescription = "Reveal Concealed Hints", tint = cs.primary, modifier = Modifier.size(20.dp))
                        }
                    }
                    IconButton(onClick = { viewModel.playRecommendedTopMove() }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Play Best Move", tint = cs.primary, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { viewModel.undoStudioMove() }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { viewModel.flipStudioBoard() }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Filled.FlipCameraAndroid, contentDescription = "Flip", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { viewModel.toggleGhostMode() }, modifier = Modifier.size(38.dp)) {
                        Icon(
                            if (settings.ghostMode) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = locale.ghostMode,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.setFullscreen(false) },
                        modifier = Modifier.size(38.dp).testTag("studio_exit_fullscreen")
                    ) {
                        Icon(Icons.Filled.FullscreenExit, contentDescription = "Exit Fullscreen", modifier = Modifier.size(20.dp))
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val fsMaiaSelection by viewModel.neuralMaiaSelection.collectAsStateWithLifecycle()
                val fsUseMaiaBar = fsMaiaSelection.isSelected &&
                    studio.position.variant == ChessVariant.STANDARD &&
                    settings.evalBarSource == EvalBarSource.MAIA_WIN_PROB
                val fsMaiaWin = if (fsUseMaiaBar && isEvalFresh) studio.evaluation?.maiaWinProbWhite else null
                val fsStockfishFresh = studio.barEvaluation?.let { it.fen == fsCurrentFen && it.variant == studio.position.variant } == true
                MaterialEvalBar(
                    scoreCpWhite = studio.barEvaluation?.scoreCpWhite ?: 0,
                    mateIn = studio.barEvaluation?.mateIn,
                    isEvalFresh = if (fsUseMaiaBar) fsMaiaWin != null else fsStockfishFresh,
                    maxPawnsScale = settings.engineBoardTweaks.evalBarMaxPawns,
                    winProbWhite = fsMaiaWin
                )
                ChessgroundBoardCanvas(
                    position = studio.position,
                    evaluation = overlay.evaluation,
                    selectedSquare = studio.selectedSquare,
                    legalTargets = studio.legalTargetsForSelected,
                    lastMove = studio.lastMove,
                    highlightedThreatSquare = if (assistanceConcealed) null else studio.highlightedThreatSquare,
                    flipped = studio.boardFlipped,
                    ghostMode = settings.ghostMode || assistanceConcealed,
                    showHeatmap = settings.showSquareHeatmap,
                    showMaiaArrow = settings.showMaiaArrow,
                    boardThemeId = settings.selectedBoardThemeId,
                    customBoardFile = settings.customBoardFile,
                    arrowPaletteId = settings.selectedArrowPaletteId,
                    arrowStyleId = settings.selectedArrowStyleId,
                    pieceStyleId = settings.selectedPieceStyleId,
                    motionSpeedId = settings.selectedMotionSpeedId,
                    arrowOpacity = settings.arrowOpacity,
                    arrowThicknessScale = settings.arrowThicknessScale,
                    maxPvArrows = settings.maxPvArrows,
                    curvedKnightArrows = settings.curvedKnightArrows,
                    showArrowRankBadges = settings.showArrowRankBadges,
                    showArrowEvalLabels = settings.showArrowEvalLabels,
                    showPremoveArrow = settings.showPremoveArrow,
                    showOpponentMoveGuess = settings.showOpponentMoveGuess,
                    renderMoveAsSquare = settings.renderMoveAsSquare,
                    onlySuggestPiece = settings.onlySuggestPiece,
                    bookMoves = overlay.bookMoves,
                    bookArrowOpacity = settings.bookArrowOpacity,
                    hangingMarkers = overlay.hangingMarkers,
                    queuedPremove = studio.queuedPremove,
                    showBoardCoordinates = settings.showBoardCoordinates,
                    showLegalMoveDots = settings.showLegalMoveDots,
                    showLastMoveHighlight = settings.showLastMoveHighlight,
                    showMoveQualityBadges = settings.showMoveQualityBadges,
                    lastMoveQuality = studio.moveHistory.lastOrNull()?.takeIf { it.qualityConfirmed }?.quality,
                    opponentThreatMove = studio.opponentThreatMove,
                    showThreatArrow = settings.showThreatArrow,
                    hapticFeedbackEnabled = settings.hapticFeedbackEnabled,
                    moveHistoryCount = studio.moveHistory.size,
                    canPremoveColor = if (studio.playMode != StudioPlayMode.ANALYZE) {
                        if (studio.playerColorWhite) PieceColor.WHITE else PieceColor.BLACK
                    } else null,
                    spriteCache = viewModel.pieceSpriteCache,
                    onlineSpritesEnabled = settings.engineBoardTweaks.enableOnlineSprites,
                    onSquareTap = { viewModel.onStudioSquareTapped(it) },
                    onDragMove = { from, to -> viewModel.tryMoveStudio(from, to) }
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(id = persona.avatarRes),
                        contentDescription = persona.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(6.dp))
                    )
                    Text(
                        text = if (assistanceConcealed) "Hints hidden" else latestCoachAlert,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.triggerCoachAlert(forceSpeak = true) }) {
                        Icon(Icons.Filled.RecordVoiceOver, contentDescription = "Speak", tint = cs.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun PromotionPickerDialogIfNeeded(
    pending: com.example.viewmodel.PendingPromotion?,
    pieceStyleId: String,
    onSelect: (PieceType) -> Unit,
    onDismiss: () -> Unit
) {
    if (pending == null) return
    val cs = MaterialTheme.colorScheme
    val style = remember(pieceStyleId) { PieceVisualStyle.fromId(pieceStyleId) }
    val choices = listOf(
        PieceType.QUEEN to "Queen",
        PieceType.ROOK to "Rook",
        PieceType.BISHOP to "Bishop",
        PieceType.KNIGHT to "Knight"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Promote Pawn") },
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                choices.forEach { (pt, label) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainerHigh,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(pt) }
                            .testTag("promote_${pt.name.lowercase()}")
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Canvas(modifier = Modifier.size(42.dp)) {
                                drawChessComPiece(
                                    piece = Piece(pending.color, pt),
                                    center = Offset(size.width / 2f, size.height / 2f),
                                    sqSize = size.minDimension,
                                    style = style
                                )
                            }
                            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Isolated text input composable so typing questions for the AI Coach never triggers
 * recompositions on the parent AnalysisStudioScreen or ChessgroundBoardCanvas.
 */
@Composable
private fun StudioCoachQuestionBar(
    personaName: String,
    onSend: (String) -> Unit
) {
    var question by remember { mutableStateOf("") }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .recompositionDebugger("CoachInput", showBadge = false),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            placeholder = { Text("Ask $personaName about this position…") },
            singleLine = true,
            modifier = Modifier
                .weight(1f)
                .testTag("coach_question_input")
        )
        FilledTonalIconButton(
            onClick = {
                val trimmed = question.trim()
                if (trimmed.isNotEmpty()) {
                    onSend(trimmed)
                    question = ""
                }
            },
            modifier = Modifier.testTag("coach_send_button")
        ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Ask Coach")
        }
    }
}

