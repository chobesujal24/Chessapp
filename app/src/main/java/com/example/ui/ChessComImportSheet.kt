package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.chess.MoveQuality
import com.example.live.ChessComGameSummary
import com.example.viewmodel.ChessComSyncUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChessComImportSheet(
    savedUsername: String,
    syncState: ChessComSyncUiState,
    currentBoardPgn: String,
    currentBoardFen: String,
    hasCurrentBoardMoves: Boolean,
    onDismiss: () -> Unit,
    onFetchGames: (String) -> Unit,
    onForgetUsername: () -> Unit,
    onSelectChessComGame: (ChessComGameSummary) -> Unit,
    onReviewCurrentBoard: () -> Unit,
    onImportPgn: (String) -> Boolean,
    onLoadFen: (String) -> Boolean
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val clipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var usernameInput by remember { mutableStateOf(savedUsername.ifBlank { syncState.username }) }
    var userEdited by remember { mutableStateOf(false) }
    var pgnOrFenInput by remember { mutableStateOf("") }
    var fenError by remember { mutableStateOf(false) }

    // Settings can arrive after the sheet opens: never replace what the user is typing.
    var autoFetched by remember { mutableStateOf(false) }
    LaunchedEffect(savedUsername) {
        if (!userEdited && savedUsername.isNotBlank()) {
            usernameInput = savedUsername
            if (!autoFetched && !syncState.isLoading) {
                autoFetched = true
                onFetchGames(savedUsername)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow,
        contentColor = cs.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Import Game for Review",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface
            )

            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = cs.surfaceContainerLow
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Chess.com Sync") },
                    modifier = Modifier.testTag("import_tab_chesscom")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("PGN / FEN") },
                    modifier = Modifier.testTag("import_tab_pgn")
                )
            }

            if (selectedTab == 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it; userEdited = true },
                        label = { Text("Chess.com username") },
                        placeholder = { Text("e.g. Hikaru or your handle") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { if (usernameInput.isNotBlank() && !syncState.isLoading) { autoFetched = true; onFetchGames(usernameInput) } }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chesscom_username_input")
                    )
                    Button(
                        onClick = { autoFetched = true; onFetchGames(usernameInput) },
                        enabled = usernameInput.isNotBlank() && !syncState.isLoading,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        modifier = Modifier.testTag("chesscom_sync_button")
                    ) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sync")
                    }
                }

                if (savedUsername.isNotBlank()) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Saved locally: $savedUsername", style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                        androidx.compose.material3.TextButton(onClick = {
                            usernameInput = ""
                            userEdited = true
                            autoFetched = true
                            onForgetUsername()
                        }, enabled = !syncState.isLoading) { Text("Forget") }
                    }
                } else {
                    Text("Enter your username once. After a successful sync it is saved on this device.",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }

                if (syncState.isLoading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Fetching latest finished games from Chess.com…",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }

                if (!syncState.errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = cs.onErrorContainer
                            )
                            Text(
                                text = syncState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { onFetchGames(usernameInput) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Retry")
                            }
                        }
                    }
                }

                if (syncState.games.isNotEmpty()) {
                    Text(
                        text = "Recent Games (${syncState.games.size}) · Tap to start Game Review",
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant
                    )
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .testTag("chesscom_games_list")
                    ) {
                        items(syncState.games, key = { it.url.ifBlank { "${it.endTimeEpochSec}_${it.whiteUsername}" } }) { game ->
                            ChessComGameRowCard(
                                game = game,
                                highlightUsername = syncState.username.ifBlank { usernameInput },
                                onClick = {
                                    onSelectChessComGame(game)
                                    onDismiss()
                                }
                            )
                        }
                    }
                } else if (!syncState.isLoading && syncState.errorMessage == null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Sync any finished Chess.com game",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface
                            )
                            Text(
                                text = "Uses the official Chess.com Public API — no login or API key needed. Enter your username to load recent Blitz, Rapid, Bullet, or Daily games.",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                // PGN / FEN Manual Import Tab
                OutlinedTextField(
                    value = pgnOrFenInput,
                    onValueChange = { pgnOrFenInput = it; fenError = false },
                    label = { Text("Paste PGN movetext or FEN string") },
                    placeholder = { Text("1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 ...") },
                    minLines = 4,
                    maxLines = 7,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_pgn_fen_input")
                )

                if (fenError) Text("Invalid FEN for the selected variant. The board was not changed.", color = cs.error,
                    style = MaterialTheme.typography.bodySmall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (onImportPgn(pgnOrFenInput)) {
                                onDismiss()
                            }
                        },
                        enabled = pgnOrFenInput.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_review_pgn_button")
                    ) {
                        Icon(Icons.Filled.Insights, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Review PGN")
                    }
                    FilledTonalButton(
                        onClick = {
                            if (onLoadFen(pgnOrFenInput)) onDismiss() else fenError = true
                        },
                        enabled = pgnOrFenInput.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Load FEN")
                    }
                }

                if (hasCurrentBoardMoves) {
                    OutlinedButton(
                        onClick = {
                            onReviewCurrentBoard()
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Insights, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Review Current Board Game")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setPrimaryClip(ClipData.newPlainText("Chess PGN", currentBoardPgn))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy PGN")
                    }
                    OutlinedButton(
                        onClick = {
                            clipboard.setPrimaryClip(ClipData.newPlainText("Chess FEN", currentBoardFen))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy FEN")
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun ChessComGameRowCard(
    game: ChessComGameSummary,
    highlightUsername: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val outcome = game.outcomeFor(highlightUsername)
    val outcomeColor = when (outcome) {
        "Win" -> qualityColor(MoveQuality.BEST)
        "Loss" -> qualityColor(MoveQuality.BLUNDER)
        else -> cs.onSurfaceVariant
    }
    val dateLabel = remember(game.endTimeEpochSec) {
        if (game.endTimeEpochSec <= 0L) ""
        else SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(game.endTimeEpochSec * 1000L))
    }

    OutlinedCard(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "${game.whiteUsername} (${game.whiteRating}) vs ${game.blackUsername} (${game.blackRating})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(game.timeClass.replaceFirstChar { it.uppercase() })
                        if (game.timeControlDisplay.isNotBlank()) append(" ${game.timeControlDisplay}")
                        if (dateLabel.isNotBlank()) append(" · $dateLabel")
                        if (game.whiteAccuracy != null && game.blackAccuracy != null) {
                            append(" · Acc ${game.whiteAccuracy.toInt()}%/${game.blackAccuracy.toInt()}%")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = outcomeColor.copy(alpha = 0.16f)
            ) {
                Text(
                    text = "$outcome ${game.resultScore}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = outcomeColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
