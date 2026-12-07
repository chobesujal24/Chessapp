package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.chess.MoveQuality
import com.example.chess.PgnParser
import com.example.live.ChessComGameSummary
import com.example.live.LichessPerfFilter
import com.example.viewmodel.ChessComSyncUiState
import com.example.viewmodel.LichessSyncUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_PGN_FILE_BYTES = 4 * 1024 * 1024 // 4 MB safety cap

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChessComImportSheet(
    savedUsername: String,
    syncState: ChessComSyncUiState,
    savedLichessUsername: String = "",
    lichessSyncState: LichessSyncUiState = LichessSyncUiState(),
    currentBoardPgn: String,
    currentBoardFen: String,
    hasCurrentBoardMoves: Boolean,
    onDismiss: () -> Unit,
    onFetchGames: (String) -> Unit,
    onForgetUsername: () -> Unit,
    onFetchLichessGames: (String, LichessPerfFilter) -> Unit = { _, _ -> },
    onSelectLichessPerfFilter: (LichessPerfFilter) -> Unit = {},
    onForgetLichessUsername: () -> Unit = {},
    onSelectChessComGame: (ChessComGameSummary) -> Unit,
    onReviewCurrentBoard: () -> Unit,
    onImportPgn: (String) -> Boolean,
    onLoadPgnInStudio: (String) -> Boolean = { false },
    onLoadFen: (String) -> Boolean,
    onOpenBoardEditor: () -> Unit = {}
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
    var autoFetched by remember { mutableStateOf(false) }

    var lichessInput by remember { mutableStateOf(savedLichessUsername.ifBlank { lichessSyncState.username }) }
    var lichessEdited by remember { mutableStateOf(false) }
    var lichessAutoFetched by remember { mutableStateOf(false) }

    var pgnOrFenInput by remember { mutableStateOf("") }
    var fenError by remember { mutableStateOf(false) }
    var pgnFileError by remember { mutableStateOf<String?>(null) }

    val multiPgnGames = remember(pgnOrFenInput) {
        if (pgnOrFenInput.length < 16) emptyList()
        else PgnParser.splitMultiGamePgn(pgnOrFenInput)
    }

    val pgnFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Could not read selected file.")
            stream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(chunk)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_PGN_FILE_BYTES) {
                        error("File is larger than 4 MB. Pick a smaller PGN export.")
                    }
                    out.write(chunk, 0, n)
                }
                out.toString(Charsets.UTF_8.name())
            }
        }.fold(
            onSuccess = { text ->
                pgnOrFenInput = text
                pgnFileError = null
                fenError = false
            },
            onFailure = { err ->
                pgnFileError = err.message ?: "Unable to read PGN file."
            }
        )
    }

    // Settings can arrive after the sheet opens: never replace what the user is typing.
    LaunchedEffect(savedUsername) {
        if (!userEdited && savedUsername.isNotBlank()) {
            usernameInput = savedUsername
            if (!autoFetched && !syncState.isLoading) {
                autoFetched = true
                onFetchGames(savedUsername)
            }
        }
    }
    LaunchedEffect(selectedTab, savedLichessUsername) {
        if (selectedTab == 1 && !lichessEdited && savedLichessUsername.isNotBlank()) {
            lichessInput = savedLichessUsername
            if (!lichessAutoFetched && !lichessSyncState.isLoading && lichessSyncState.games.isEmpty()) {
                lichessAutoFetched = true
                onFetchLichessGames(savedLichessUsername, lichessSyncState.perfFilter)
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
                text = "Import Game or Position",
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
                    text = { Text("Chess.com", maxLines = 1) },
                    modifier = Modifier.testTag("import_tab_chesscom")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Lichess", maxLines = 1) },
                    modifier = Modifier.testTag("import_tab_lichess")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("PGN / FEN", maxLines = 1) },
                    modifier = Modifier.testTag("import_tab_pgn")
                )
            }

            when (selectedTab) {
                0 -> {
                    // Chess.com Sync Tab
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
                                onSearch = {
                                    if (usernameInput.isNotBlank() && !syncState.isLoading) {
                                        autoFetched = true
                                        onFetchGames(usernameInput)
                                    }
                                }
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
                            Text(
                                "Saved locally: $savedUsername",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    usernameInput = ""
                                    userEdited = true
                                    autoFetched = true
                                    onForgetUsername()
                                },
                                enabled = !syncState.isLoading
                            ) { Text("Forget") }
                        }
                    } else {
                        Text(
                            "Enter your username once. After a successful sync it is saved on this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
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
                        SyncErrorBanner(
                            message = syncState.errorMessage,
                            onRetry = { onFetchGames(usernameInput) }
                        )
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
                                .heightIn(max = 340.dp)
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
                        SyncEmptyInfoCard(
                            title = "Sync any finished Chess.com game",
                            body = "Uses the official Chess.com Public API — no login or API key needed. Enter your username to load recent Blitz, Rapid, Bullet, or Daily games."
                        )
                    }
                }

                1 -> {
                    // Lichess Username Sync Tab
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = lichessInput,
                            onValueChange = { lichessInput = it; lichessEdited = true },
                            label = { Text("Lichess username") },
                            placeholder = { Text("e.g. DrNykterstein or your handle") },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (lichessInput.isNotBlank() && !lichessSyncState.isLoading) {
                                        lichessAutoFetched = true
                                        onFetchLichessGames(lichessInput, lichessSyncState.perfFilter)
                                    }
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("lichess_username_input")
                        )
                        Button(
                            onClick = {
                                lichessAutoFetched = true
                                onFetchLichessGames(lichessInput, lichessSyncState.perfFilter)
                            },
                            enabled = lichessInput.isNotBlank() && !lichessSyncState.isLoading,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                            modifier = Modifier.testTag("lichess_sync_button")
                        ) {
                            Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sync")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LichessPerfFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = lichessSyncState.perfFilter == filter,
                                onClick = { onSelectLichessPerfFilter(filter) },
                                label = { Text(filter.label) },
                                modifier = Modifier.testTag("lichess_filter_${filter.id}")
                            )
                        }
                    }

                    if (savedLichessUsername.isNotBlank()) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Saved locally: $savedLichessUsername",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    lichessInput = ""
                                    lichessEdited = true
                                    lichessAutoFetched = true
                                    onForgetLichessUsername()
                                },
                                enabled = !lichessSyncState.isLoading
                            ) { Text("Forget") }
                        }
                    } else {
                        Text(
                            "Fetches up to 25 recent completed games via the public Lichess API; no login required. Older games can be imported as PGN.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }

                    if (lichessSyncState.isLoading) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "Fetching recent games from Lichess.org…",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }

                    if (!lichessSyncState.errorMessage.isNullOrBlank()) {
                        SyncErrorBanner(
                            message = lichessSyncState.errorMessage,
                            onRetry = { onFetchLichessGames(lichessInput, lichessSyncState.perfFilter) }
                        )
                    }

                    if (lichessSyncState.games.isNotEmpty()) {
                        Text(
                            text = "Recent Games (${lichessSyncState.games.size}) · Tap to start Game Review",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .testTag("lichess_games_list")
                        ) {
                            items(lichessSyncState.games, key = { it.url.ifBlank { "li_${it.endTimeEpochSec}_${it.whiteUsername}" } }) { game ->
                                ChessComGameRowCard(
                                    game = game,
                                    highlightUsername = lichessSyncState.username.ifBlank { lichessInput },
                                    onClick = {
                                        onSelectChessComGame(game)
                                        onDismiss()
                                    }
                                )
                            }
                        }
                    } else if (!lichessSyncState.isLoading && lichessSyncState.errorMessage == null) {
                        SyncEmptyInfoCard(
                            title = "Sync any public Lichess game",
                            body = "Filter by Bullet, Blitz, Rapid, or Classical and launch full Stockfish Game Review with opening names automatically included."
                        )
                    }
                }

                else -> {
                    // PGN / FEN + .pgn file picker + Multi-Game PGN selector + Board Editor
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                pgnFileLauncher.launch(arrayOf("application/x-chess-pgn", "application/vnd.chess-pgn", "text/plain", "*/*"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("import_open_pgn_file_button")
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open .pgn", maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = {
                                onDismiss()
                                onOpenBoardEditor()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("import_open_board_editor_button")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Board Editor", maxLines = 1)
                        }
                    }

                    if (!pgnFileError.isNullOrBlank()) {
                        Text(pgnFileError!!, color = cs.error, style = MaterialTheme.typography.bodySmall)
                    }

                    OutlinedTextField(
                        value = pgnOrFenInput,
                        onValueChange = { pgnOrFenInput = it; fenError = false; pgnFileError = null },
                        label = { Text("Paste PGN movetext (1 or many games) or FEN") },
                        placeholder = { Text("1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 ...") },
                        minLines = if (multiPgnGames.size > 1) 2 else 4,
                        maxLines = if (multiPgnGames.size > 1) 3 else 7,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_pgn_fen_input")
                    )

                    if (multiPgnGames.size > 1) {
                        Text(
                            text = "${multiPgnGames.size} games found · Tap to Review or load in Studio",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.primary
                        )
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .testTag("multi_pgn_picker_list")
                        ) {
                            items(multiPgnGames, key = { it.index }) { entry ->
                                OutlinedCard(
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, cs.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (onImportPgn(entry.rawPgn)) onDismiss()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "#${entry.index + 1} · ${entry.whiteName} vs ${entry.blackName}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val meta = listOf(entry.result, entry.opening, entry.date, entry.event)
                                                .filter { it.isNotBlank() }
                                                .joinToString(" · ")
                                            if (meta.isNotBlank()) {
                                                Text(
                                                    text = meta,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = cs.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                if (onLoadPgnInStudio(entry.rawPgn)) onDismiss()
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Search,
                                                contentDescription = "Analyze in Studio",
                                                tint = cs.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        if (fenError) {
                            Text(
                                "Invalid FEN for the selected variant. The board was not changed.",
                                color = cs.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (onImportPgn(pgnOrFenInput)) onDismiss()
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
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun SyncErrorBanner(message: String, onRetry: () -> Unit) {
    val cs = MaterialTheme.colorScheme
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
            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = cs.onErrorContainer)
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onRetry,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Retry")
            }
        }
    }
}

@Composable
private fun SyncEmptyInfoCard(title: String, body: String) {
    val cs = MaterialTheme.colorScheme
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
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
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
                val whiteEloLabel = if (game.whiteRating > 0) " (${game.whiteRating})" else ""
                val blackEloLabel = if (game.blackRating > 0) " (${game.blackRating})" else ""
                Text(
                    text = "${game.whiteUsername}$whiteEloLabel vs ${game.blackUsername}$blackEloLabel",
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
                if (game.openingName.isNotBlank()) {
                    Text(
                        text = game.openingName,
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
