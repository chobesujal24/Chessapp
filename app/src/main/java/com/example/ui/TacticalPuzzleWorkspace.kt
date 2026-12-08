package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.chess.OfflinePuzzleDifficulty
import com.example.chess.OfflinePuzzleTheme
import com.example.chess.PieceColor
import com.example.chess.PuzzleSolveStatus
import com.example.chess.PuzzleSource
import com.example.chess.Square
import com.example.chess.TacticalPuzzleUiState
import com.example.data.AcasSettings
import com.example.ui.components.PastelBentoCard
import com.example.ui.components.PastelCardTone
import com.example.ui.components.SegmentedTickProgressBar
import com.example.ui.components.StatusDotPill
import com.example.ui.components.Tactile2026Button
import com.example.ui.components.TactileButtonStyle
import com.example.ui.debug.recompositionDebugger
import com.example.ui.theme.LocalAcasTheme

/**
 * Daily Tactical Puzzle training workspace inside the Board tab.
 * Fetches live tactics from Lichess Daily, Chess.com Daily, and Chess.com Random with an offline
 * verified pack fallback, and verifies every move with the on-device Stockfish-class engine
 * (supporting alternative winning lines, exact refutation arrows, and 2-tier progressive hints).
 */
@Composable
fun TacticalPuzzleWorkspace(
    puzzleState: TacticalPuzzleUiState,
    settings: AcasSettings,
    spriteCache: ChessComPieceSpriteCache,
    onSelectSource: (PuzzleSource) -> Unit,
    onForceRefresh: () -> Unit,
    onSquareTap: (Square) -> Unit,
    onDragMove: (Square, Square) -> Boolean,
    onRequestHint: () -> Unit,
    onRetry: () -> Unit,
    onRevealSolution: () -> Unit,
    onNextPuzzle: () -> Unit,
    onFlipBoard: () -> Unit,
    onAnalyzeInStudio: () -> Unit,
    onSelectOfflineDifficulty: (OfflinePuzzleDifficulty) -> Unit = {},
    onSelectOfflineTheme: (OfflinePuzzleTheme) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val palette = LocalAcasTheme.current
    val activePuzzle = puzzleState.activePuzzle

    Column(
        modifier = modifier
            .fillMaxWidth()
            .recompositionDebugger("Puzzles")
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Source selector strip (Lichess Daily • Chess.com Daily • Random • Offline) + Refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PuzzleSource.entries.forEach { source ->
                    val selected = puzzleState.selectedSource == source
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) cs.primary else if (palette.isDark) palette.surfaceHigh else Color.White,
                        animationSpec = tween(180),
                        label = "puzzle_src_bg_${source.id}"
                    )
                    val pillFg by animateColorAsState(
                        targetValue = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                        animationSpec = tween(180),
                        label = "puzzle_src_fg_${source.id}"
                    )
                    Surface(
                        onClick = { onSelectSource(source) },
                        shape = CircleShape,
                        color = pillBg,
                        border = BorderStroke(
                            1.dp,
                            if (selected) Color.Transparent
                            else if (palette.isDark) palette.outlineSubtle
                            else Color(0x140F172A)
                        ),
                        shadowElevation = if (selected || palette.isDark) 0.dp else 1.dp,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("puzzle_source_${source.id}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = source.shortLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = pillFg,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Surface(
                onClick = onForceRefresh,
                shape = CircleShape,
                color = if (palette.isDark) palette.surfaceHigh else Color.White,
                border = BorderStroke(
                    1.dp,
                    if (palette.isDark) palette.outlineSubtle else Color(0x140F172A)
                ),
                shadowElevation = if (palette.isDark) 0.dp else 1.dp,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("puzzle_refresh_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Fetch fresh puzzle",
                        tint = cs.primary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }

        // 1b. Offline Bank filters (adaptive rating / Elo bands + tactical motif chips)
        AnimatedVisibility(visible = puzzleState.selectedSource == PuzzleSource.OFFLINE_PACK) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("puzzle_offline_filters"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val totalFormatted = String.format(java.util.Locale.US, "%,d", puzzleState.offlineTotalCount)
                val matchingFormatted = String.format(java.util.Locale.US, "%,d", puzzleState.offlineMatchingCount)
                val solvedText = if (puzzleState.offlineSolvedCount > 0) {
                    " • ${String.format(java.util.Locale.US, "%,d", puzzleState.offlineSolvedCount)} solved"
                } else {
                    ""
                }
                Text(
                    text = "$totalFormatted verified offline tactics • $matchingFormatted in filter$solvedText",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OfflinePuzzleDifficulty.entries.forEach { diff ->
                        val selected = puzzleState.offlineDifficulty == diff
                        Surface(
                            onClick = { onSelectOfflineDifficulty(diff) },
                            shape = CircleShape,
                            color = if (selected) cs.secondaryContainer else if (palette.isDark) palette.surfaceHigh else Color.White,
                            border = BorderStroke(
                                1.dp,
                                if (selected) cs.secondary.copy(alpha = 0.55f)
                                else if (palette.isDark) palette.outlineSubtle
                                else Color(0x140F172A)
                            ),
                            modifier = Modifier.testTag("puzzle_diff_${diff.id}")
                        ) {
                            Text(
                                text = diff.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OfflinePuzzleTheme.entries.forEach { motif ->
                        val selected = puzzleState.offlineTheme == motif
                        Surface(
                            onClick = { onSelectOfflineTheme(motif) },
                            shape = CircleShape,
                            color = if (selected) cs.tertiaryContainer else if (palette.isDark) palette.surfaceHigh else Color.White,
                            border = BorderStroke(
                                1.dp,
                                if (selected) cs.tertiary.copy(alpha = 0.55f)
                                else if (palette.isDark) palette.outlineSubtle
                                else Color(0x140F172A)
                            ),
                            modifier = Modifier.testTag("puzzle_theme_${motif.id}")
                        ) {
                            Text(
                                text = motif.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) cs.onTertiaryContainer else cs.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. Compact Editorial Header Bento Card (Source badge, Rating, Streak, Motifs, Progress)
        PastelBentoCard(
            tone = when (puzzleState.status) {
                PuzzleSolveStatus.SOLVED -> PastelCardTone.PERIWINKLE
                PuzzleSolveStatus.WRONG_RETRY -> PastelCardTone.PEACH
                else -> PastelCardTone.CERAMIC
            },
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (statusLabel, statusDot) = when (puzzleState.status) {
                    PuzzleSolveStatus.LOADING -> "Fetching..." to cs.primary
                    PuzzleSolveStatus.CHECKING_ENGINE -> "Engine Checking" to palette.tertiary
                    PuzzleSolveStatus.SOLVED -> if (puzzleState.isAltWinAccepted) "Alt-Win Verified" to palette.qualityBest else "Solved" to palette.qualityBest
                    PuzzleSolveStatus.WRONG_RETRY -> "Refuted" to palette.danger
                    PuzzleSolveStatus.FAILED_REVEALED -> "Revealed" to cs.tertiary
                    PuzzleSolveStatus.OPPONENT_REPLY -> "Opponent Move" to cs.primary
                    PuzzleSolveStatus.PLAYER_TURN -> (activePuzzle?.source?.badgeLabel ?: "Daily Tactic") to cs.primary
                }

                StatusDotPill(
                    label = statusLabel,
                    dotColor = statusDot
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Streak chip
                    Surface(
                        shape = CircleShape,
                        color = if (palette.isDark) palette.surfaceHigh else Color.White,
                        border = BorderStroke(
                            1.dp,
                            if (palette.isDark) palette.outlineSubtle else Color(0x12000000)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocalFireDepartment,
                                contentDescription = "Daily puzzle streak",
                                tint = palette.tertiary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "${puzzleState.currentStreak}d",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface
                            )
                        }
                    }

                    // User tactical Elo chip with animated delta
                    Surface(
                        shape = CircleShape,
                        color = cs.primaryContainer,
                        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Elo ${puzzleState.puzzleRating}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = cs.onPrimaryContainer
                            )
                            val delta = puzzleState.lastRatingDelta
                            if (delta != null) {
                                Text(
                                    text = if (delta >= 0) "+$delta" else "$delta",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (delta >= 0) palette.qualityBest else palette.danger
                                )
                            }
                        }
                    }
                }
            }

            if (activePuzzle != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = activePuzzle.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Side to move indicator disc
                            val whiteTurn = activePuzzle.solverColor == PieceColor.WHITE
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(if (whiteTurn) Color(0xFFF8FAFC) else Color(0xFF1E293B))
                                    .border(1.dp, cs.outline, CircleShape)
                            )
                            Text(
                                text = "${activePuzzle.solverColor.displayName()} to move • Puzzle ${activePuzzle.rating} Elo",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Theme pills
                if (activePuzzle.themes.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        activePuzzle.themes.forEach { theme ->
                            Surface(
                                shape = CircleShape,
                                color = if (palette.isDark) palette.surfaceHigh else cs.surfaceContainerLow,
                                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.65f))
                            ) {
                                Text(
                                    text = theme,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Multi-move progress tick bar
                SegmentedTickProgressBar(
                    progress = puzzleState.progressFraction,
                    totalTicks = 20,
                    activeColor = when (puzzleState.status) {
                        PuzzleSolveStatus.SOLVED -> palette.qualityBest
                        PuzzleSolveStatus.WRONG_RETRY -> palette.danger
                        else -> cs.primary
                    },
                    valueTextOverride = "${puzzleState.playerMovesCompleted}/${activePuzzle.playerMoveCount} moves"
                )
            }
        }

        // 3. Interactive Tactical Board Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("puzzle_board_container")
        ) {
            ChessgroundBoardCanvas(
                position = puzzleState.position,
                evaluation = puzzleState.hintArrowEval,
                selectedSquare = puzzleState.selectedSquare,
                legalTargets = puzzleState.legalTargets,
                lastMove = puzzleState.lastMove,
                highlightedThreatSquare = null,
                flipped = puzzleState.boardFlipped,
                ghostMode = false,
                showHeatmap = false,
                showMaiaArrow = false,
                boardThemeId = settings.selectedBoardThemeId,
                arrowPaletteId = settings.selectedArrowPaletteId,
                arrowStyleId = settings.selectedArrowStyleId,
                pieceStyleId = settings.selectedPieceStyleId,
                motionSpeedId = settings.selectedMotionSpeedId,
                arrowOpacity = settings.arrowOpacity,
                arrowThicknessScale = settings.arrowThicknessScale,
                maxPvArrows = if (puzzleState.hintArrowEval != null) 1 else 0,
                curvedKnightArrows = settings.curvedKnightArrows,
                showArrowRankBadges = false,
                showArrowEvalLabels = false,
                showPremoveArrow = false,
                showOpponentMoveGuess = false,
                renderMoveAsSquare = false,
                showBoardCoordinates = settings.showBoardCoordinates,
                showLegalMoveDots = settings.showLegalMoveDots,
                showLastMoveHighlight = settings.showLastMoveHighlight,
                showMoveQualityBadges = true,
                lastMoveQuality = puzzleState.lastMoveQuality,
                opponentThreatMove = puzzleState.refutationMove,
                showThreatArrow = puzzleState.refutationMove != null,
                hapticFeedbackEnabled = settings.hapticFeedbackEnabled,
                moveHistoryCount = puzzleState.moveCount,
                spriteCache = spriteCache,
                onlineSpritesEnabled = settings.engineBoardTweaks.enableOnlineSprites,
                hintHighlightSquare = puzzleState.hintOriginSquare,
                onSquareTap = onSquareTap,
                onDragMove = onDragMove,
                modifier = Modifier.fillMaxWidth()
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = puzzleState.status == PuzzleSolveStatus.LOADING,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.matchParentSize()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cs.scrim.copy(alpha = 0.28f))
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (palette.isDark) palette.surfaceHigh else Color.White,
                        shadowElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                color = cs.primary
                            )
                            Text(
                                text = "Loading tactic...",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface
                            )
                        }
                    }
                }
            }
        }

        // 4. Instant On-Device Engine Feedback Card (Animated transitions)
        AnimatedContent(
            targetState = Triple(puzzleState.status, puzzleState.feedbackHeadline, puzzleState.feedbackDetail),
            transitionSpec = {
                (fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 6 })
                    .togetherWith(fadeOut(tween(120)) + slideOutVertically(tween(140)) { -it / 6 })
            },
            label = "puzzle_feedback_card_anim"
        ) { (status, headline, detail) ->
            val cardTone = when (status) {
                PuzzleSolveStatus.SOLVED -> PastelCardTone.PERIWINKLE
                PuzzleSolveStatus.WRONG_RETRY -> PastelCardTone.PEACH
                PuzzleSolveStatus.FAILED_REVEALED -> PastelCardTone.LAVENDER
                else -> PastelCardTone.CERAMIC
            }
            PastelBentoCard(
                tone = cardTone,
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("puzzle_feedback_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (status) {
                        PuzzleSolveStatus.CHECKING_ENGINE, PuzzleSolveStatus.LOADING -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp,
                                color = cs.primary
                            )
                        }
                        PuzzleSolveStatus.SOLVED -> {
                            Icon(
                                imageVector = if (puzzleState.isAltWinAccepted) Icons.Filled.AutoAwesome else Icons.Filled.CheckCircle,
                                contentDescription = "Puzzle solved",
                                tint = palette.qualityBest,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        PuzzleSolveStatus.WRONG_RETRY -> {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = "Move refuted",
                                tint = palette.danger,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = Icons.Filled.Lightbulb,
                                contentDescription = "Engine trainer",
                                tint = cs.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface
                        )
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }

                    if (status == PuzzleSolveStatus.WRONG_RETRY) {
                        Tactile2026Button(
                            text = "Try Again",
                            onClick = onRetry,
                            style = TactileButtonStyle.PRIMARY_VIOLET,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("puzzle_inline_retry_button")
                        )
                    }
                }

                AnimatedVisibility(visible = !puzzleState.offlineFallbackNotice.isNullOrBlank()) {
                    Text(
                        text = puzzleState.offlineFallbackNotice.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant.copy(alpha = 0.85f),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }

        // 5. Action Controls Row (Hint • Retry • Solution • Flip • Analyze)
        val canHint = (puzzleState.status == PuzzleSolveStatus.PLAYER_TURN || puzzleState.status == PuzzleSolveStatus.WRONG_RETRY) &&
            puzzleState.hintTier < 2
        val canReveal = puzzleState.status == PuzzleSolveStatus.PLAYER_TURN || puzzleState.status == PuzzleSolveStatus.WRONG_RETRY
        val hintLabel = when (puzzleState.hintTier) {
            0 -> "Hint"
            1 -> "Arrow Hint"
            else -> "Shown"
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PuzzleToolPillButton(
                label = hintLabel,
                icon = Icons.Filled.Lightbulb,
                enabled = canHint,
                highlight = canHint && puzzleState.hintTier == 1,
                onClick = onRequestHint,
                modifier = Modifier
                    .weight(1f)
                    .testTag("puzzle_hint_button")
            )
            PuzzleToolPillButton(
                label = "Retry",
                icon = Icons.Filled.Replay,
                enabled = activePuzzle != null && puzzleState.status != PuzzleSolveStatus.LOADING,
                highlight = puzzleState.status == PuzzleSolveStatus.WRONG_RETRY,
                onClick = onRetry,
                modifier = Modifier
                    .weight(1f)
                    .testTag("puzzle_retry_button")
            )
            PuzzleToolPillButton(
                label = "Solution",
                icon = Icons.Filled.Visibility,
                enabled = canReveal,
                highlight = false,
                onClick = onRevealSolution,
                modifier = Modifier
                    .weight(1f)
                    .testTag("puzzle_solution_button")
            )
        }

        // 6. Bottom Primary CTA + Flip / Open in Studio
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onFlipBoard,
                shape = CircleShape,
                color = if (palette.isDark) palette.surfaceHigh else Color.White,
                border = BorderStroke(
                    1.dp,
                    if (palette.isDark) palette.outlineSubtle else Color(0x140F172A)
                ),
                shadowElevation = if (palette.isDark) 0.dp else 1.dp,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("puzzle_flip_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.FlipCameraAndroid,
                        contentDescription = "Flip puzzle board",
                        tint = cs.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Surface(
                onClick = onAnalyzeInStudio,
                shape = CircleShape,
                color = if (palette.isDark) palette.surfaceHigh else Color.White,
                border = BorderStroke(
                    1.dp,
                    if (palette.isDark) palette.outlineSubtle else Color(0x140F172A)
                ),
                shadowElevation = if (palette.isDark) 0.dp else 1.dp,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("puzzle_analyze_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Insights,
                        contentDescription = "Analyze puzzle in Studio",
                        tint = cs.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Analyze",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface
                    )
                }
            }

            Tactile2026Button(
                text = if (puzzleState.status == PuzzleSolveStatus.SOLVED) "Next Puzzle" else "Next Tactic",
                onClick = onNextPuzzle,
                style = if (puzzleState.status == PuzzleSolveStatus.SOLVED || puzzleState.status == PuzzleSolveStatus.FAILED_REVEALED) {
                    TactileButtonStyle.PRIMARY_VIOLET
                } else {
                    TactileButtonStyle.SOFT_TONAL
                },
                trailingIconRes = R.drawable.ic_svg_arrow_right,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 13.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("puzzle_next_button")
            )
        }

        // Solved lifetime stats footer strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Solved: ${puzzleState.totalSolved} • Best Streak: ${puzzleState.bestStreak}d",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = cs.onSurfaceVariant
            )
            Text(
                text = "On-device Stockfish Verifier",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(112.dp).navigationBarsPadding())
    }
}

@Composable
private fun PuzzleToolPillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    highlight: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val palette = LocalAcasTheme.current
    val bg = when {
        !enabled -> cs.surfaceContainerHighest.copy(alpha = 0.55f)
        highlight -> cs.primaryContainer
        palette.isDark -> palette.surfaceHigh
        else -> Color.White
    }
    val fg = when {
        !enabled -> cs.onSurfaceVariant.copy(alpha = 0.45f)
        highlight -> cs.onPrimaryContainer
        else -> cs.onSurface
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = bg,
        border = BorderStroke(
            1.dp,
            if (highlight) cs.primary.copy(alpha = 0.35f)
            else if (palette.isDark) palette.outlineSubtle
            else Color(0x140F172A)
        ),
        shadowElevation = if (!enabled || palette.isDark) 0.dp else 1.dp,
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
