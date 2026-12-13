package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chess.ChessVariant
import com.example.chess.ConcealTrigger
import com.example.chess.EvalBarSource
import com.example.chess.HintFilters
import com.example.chess.NeuralMaiaRole
import com.example.chess.PolyglotOpeningBook
import com.example.data.AcasSettings
import com.example.maia.NeuralMaiaSelection
import com.example.viewmodel.OpeningBookUiInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BoardOverlaysSheet(
    settings: AcasSettings,
    selectedVariant: ChessVariant,
    onDismiss: () -> Unit,
    onSelectVariant: (ChessVariant) -> Unit,
    onTogglePremove: () -> Unit,
    onToggleOppGuess: () -> Unit,
    onToggleHuman: () -> Unit,
    neuralMaiaSelection: NeuralMaiaSelection = NeuralMaiaSelection(),
    onSelectMaiaRole: (NeuralMaiaRole) -> Unit = {},
    onSelectFusionMaxCpLoss: (Int) -> Unit = {},
    onSelectEvalBarSource: (EvalBarSource) -> Unit = {},
    /** Why the neural helper is unavailable, or null when it is fine/idle. */
    maiaStatusLine: String? = null,
    onRetryMaia: () -> Unit = {},
    onToggleThreat: () -> Unit,
    onToggleHeatmap: () -> Unit,
    onToggleHangingPieces: () -> Unit = {},
    onToggleSquares: () -> Unit,
    onToggleOnlySuggestPiece: () -> Unit = {},
    onToggleMovesOnDemand: () -> Unit = {},
    onToggleOnlyOwnTurn: () -> Unit = {},
    onToggleReverseSide: () -> Unit = {},
    onSelectMoveDelayMs: (Int) -> Unit = {},
    onSelectConcealTrigger: (ConcealTrigger) -> Unit = {},
    assistanceConcealed: Boolean = false,
    onToggleConcealAssistance: () -> Unit = {},
    openingBookInfo: OpeningBookUiInfo? = null,
    onToggleBookArrows: () -> Unit = {},
    onChangeBookArrowOpacity: (Float) -> Unit = {},
    onImportOpeningBook: (String, ByteArray) -> Result<String> = { _, _ -> Result.failure(UnsupportedOperationException()) },
    onClearOpeningBook: () -> Unit = {},
    onToggleGhostMode: () -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onOpenImportPgnFen: () -> Unit,
    onOpenBoardEditor: () -> Unit = {},
    onPlayFromHere: () -> Unit = {},
    onSaveGame: () -> Unit,
    onResetBoard: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow,
        contentColor = cs.onSurface,
        dragHandle = {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                HorizontalDivider(
                    modifier = Modifier.width(36.dp),
                    thickness = 4.dp,
                    color = cs.outlineVariant
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Board Overlays & Options",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(40.dp).testTag("overlay_close_button")
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close Board Overlays & Options",
                        tint = cs.onSurfaceVariant
                    )
                }
            }

            // Overlays section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Tactical Overlays",
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = settings.showPremoveArrow,
                        onClick = onTogglePremove,
                        label = { Text("Premove") },
                        leadingIcon = { Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("studio_premove_toggle")
                    )
                    FilterChip(
                        selected = settings.showOpponentMoveGuess,
                        onClick = onToggleOppGuess,
                        label = { Text("Opp Guess") },
                        leadingIcon = { Icon(Icons.Filled.Psychology, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("studio_maia_toggle")
                    )
                    FilterChip(
                        selected = settings.showMaiaArrow,
                        onClick = onToggleHuman,
                        label = { Text("Human prediction") },
                        modifier = Modifier.testTag("studio_human_prediction_toggle")
                    )
                    if (!maiaStatusLine.isNullOrBlank()) {
                        // The neural helper is selected but could not load: say why and
                        // let the user retry instead of silently showing no arrow.
                        OutlinedButton(
                            onClick = onRetryMaia,
                            modifier = Modifier.testTag("studio_maia_retry")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Retry Maia: $maiaStatusLine",
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    FilterChip(
                        selected = settings.showThreatArrow,
                        onClick = onToggleThreat,
                        label = { Text("Threat") },
                        leadingIcon = { Icon(Icons.Filled.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("studio_threat_toggle")
                    )
                    FilterChip(
                        selected = settings.showSquareHeatmap,
                        onClick = onToggleHeatmap,
                        label = { Text("Heatmap") },
                        leadingIcon = { Icon(Icons.Filled.GridOn, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("studio_heatmap_toggle")
                    )
                    FilterChip(
                        selected = settings.renderMoveAsSquare,
                        onClick = onToggleSquares,
                        label = { Text("Squares") },
                        leadingIcon = { Icon(Icons.Filled.GridOn, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("studio_squares_toggle")
                    )
                    FilterChip(
                        selected = settings.ghostMode,
                        onClick = onToggleGhostMode,
                        label = { Text("Ghost Mode") },
                        leadingIcon = {
                            Icon(
                                if (settings.ghostMode) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("studio_ghost_toggle")
                    )
                }
            }

            if (neuralMaiaSelection.isSelected) {
                HorizontalDivider(color = cs.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Neural Maia · ${neuralMaiaSelection.label}",
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        NeuralMaiaRole.entries.forEach { role ->
                            FilterChip(
                                selected = settings.neuralMaiaRole == role,
                                onClick = { onSelectMaiaRole(role) },
                                label = { Text(role.label) },
                                modifier = Modifier.testTag("sheet_maia_role_${role.name.lowercase()}")
                            )
                        }
                    }
                    if (settings.neuralMaiaRole == NeuralMaiaRole.FUSION) {
                        Text(
                            text = "Fusion max eval loss",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            listOf(25 to "±0.25", 50 to "±0.50", 100 to "±1.00", 150 to "±1.50").forEach { (cp, lbl) ->
                                FilterChip(
                                    selected = settings.fusionMaxCpLoss == cp,
                                    onClick = { onSelectFusionMaxCpLoss(cp) },
                                    label = { Text(lbl) },
                                    modifier = Modifier.testTag("sheet_fusion_cp_$cp")
                                )
                            }
                        }
                    }
                    Text(
                        text = "Eval Bar Source",
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        EvalBarSource.entries.forEach { source ->
                            FilterChip(
                                selected = settings.evalBarSource == source,
                                onClick = { onSelectEvalBarSource(source) },
                                label = { Text(source.label) },
                                modifier = Modifier.testTag("sheet_eval_bar_${source.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = cs.outlineVariant)

            // Tier 2 (#6 & #7): Hint Filters, Concealment & Hanging Piece Markers
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Hint Filters & Tactical Markers",
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = settings.showHangingPieces,
                        onClick = onToggleHangingPieces,
                        label = { Text("Hanging Pieces (heuristic)") },
                        leadingIcon = { Icon(Icons.Filled.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("overlay_hanging_pieces")
                    )
                    FilterChip(
                        selected = settings.onlySuggestPiece,
                        onClick = onToggleOnlySuggestPiece,
                        label = { Text("Piece Only") },
                        modifier = Modifier.testTag("overlay_only_suggest_piece")
                    )
                    FilterChip(
                        selected = settings.movesOnDemand,
                        onClick = onToggleMovesOnDemand,
                        label = { Text("Moves On Demand (Studio)") },
                        leadingIcon = { Icon(Icons.Filled.TouchApp, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("overlay_moves_on_demand")
                    )
                    FilterChip(
                        selected = settings.onlyCalculateOwnTurn,
                        onClick = onToggleOnlyOwnTurn,
                        label = { Text("Own Turn Only") },
                        modifier = Modifier.testTag("overlay_only_own_turn")
                    )
                    FilterChip(
                        selected = settings.reverseSideMode,
                        onClick = onToggleReverseSide,
                        label = { Text("Reverse Side") },
                        leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("overlay_reverse_side")
                    )
                }

                Text(
                    text = "Move Hint Delay",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HintFilters.MOVE_DELAY_PRESETS_MS.forEach { (ms, label) ->
                        FilterChip(
                            selected = settings.moveDisplayDelayMs == ms,
                            onClick = { onSelectMoveDelayMs(ms) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("overlay_delay_$ms")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Conceal Assistance Gesture",
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant
                    )
                    FilterChip(
                        selected = assistanceConcealed,
                        onClick = onToggleConcealAssistance,
                        label = { Text(if (assistanceConcealed) "Reveal Hints" else "Conceal Now") },
                        leadingIcon = {
                            Icon(
                                if (assistanceConcealed) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier.testTag("overlay_conceal_now")
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ConcealTrigger.entries.forEach { trig ->
                        FilterChip(
                            selected = settings.concealTrigger == trig,
                            onClick = { onSelectConcealTrigger(trig) },
                            label = { Text(trig.label) },
                            modifier = Modifier.testTag("overlay_conceal_${trig.id}")
                        )
                    }
                }
            }

            HorizontalDivider(color = cs.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Filled.Palette, contentDescription = null, tint = cs.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Android Dynamic Color", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Adapt Material 3 tones from system wallpaper (Android 12+)",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.useDynamicColor,
                    onCheckedChange = onToggleDynamicColor,
                    modifier = Modifier.testTag("overlay_dynamic_color")
                )
            }

            HorizontalDivider(color = cs.outlineVariant)

            // Tier 2 (#8): External Polyglot (.bin) / Annotated (.epd) Opening Book
            val ctx = LocalContext.current
            var bookError by remember { mutableStateOf<String?>(null) }
            var bookImporting by remember { mutableStateOf(false) }
            var bookImportJob by remember { mutableStateOf<Job?>(null) }
            val bookScope = rememberCoroutineScope()
            val bookLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                bookImportJob?.cancel()
                bookImportJob = bookScope.launch {
                    bookImporting = true
                    bookError = null
                    try {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                ensureActive()
                                var displayName = "opening_book.bin"
                                ctx.contentResolver.query(
                                    uri,
                                    arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                                    null,
                                    null,
                                    null
                                )?.use { c ->
                                    if (c.moveToFirst()) {
                                        val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                                        if (idx >= 0) displayName = c.getString(idx) ?: displayName
                                    }
                                }
                                val stream = ctx.contentResolver.openInputStream(uri) ?: error("Unable to open book file.")
                                val bytes = stream.use { input ->
                                    val out = java.io.ByteArrayOutputStream()
                                    val buf = ByteArray(16 * 1024)
                                    var total = 0
                                    while (true) {
                                        ensureActive()
                                        val n = input.read(buf)
                                        if (n <= 0) break
                                        total += n
                                        if (total > PolyglotOpeningBook.MAX_BOOK_BYTES) {
                                            error("Opening book exceeds 32 MB limit.")
                                        }
                                        out.write(buf, 0, n)
                                    }
                                    out.toByteArray()
                                }
                                ensureActive()
                                onImportOpeningBook(displayName, bytes).getOrThrow()
                            }
                        }
                        val err = result.exceptionOrNull()
                        if (err is CancellationException) throw err
                        result.fold(
                            onSuccess = { bookError = null },
                            onFailure = { bookError = it.message ?: "Invalid .bin / .epd file." }
                        )
                    } catch (_: CancellationException) {
                        bookError = "Opening book import cancelled."
                    } finally {
                        bookImporting = false
                        bookImportJob = null
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (bookImporting) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Loading & indexing opening book…",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                            TextButton(
                                onClick = { bookImportJob?.cancel() },
                                modifier = Modifier.testTag("overlay_cancel_book_import")
                            ) {
                                Text("Cancel")
                            }
                        }
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.MenuBook, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Opening Book (.bin / .epd)",
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onSurfaceVariant
                        )
                    }
                    FilterChip(
                        selected = settings.showOpeningBookArrows,
                        onClick = onToggleBookArrows,
                        label = { Text("White Arrows") },
                        modifier = Modifier.testTag("overlay_book_arrows")
                    )
                }
                if (openingBookInfo != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = openingBookInfo.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${openingBookInfo.formatLabel} · ${openingBookInfo.entryCount} entries",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onClearOpeningBook, enabled = !bookImporting, modifier = Modifier.testTag("overlay_clear_book")) {
                            Icon(Icons.Filled.Close, contentDescription = "Unload Opening Book")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Opacity ${(settings.bookArrowOpacity * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                        Slider(
                            value = settings.bookArrowOpacity,
                            onValueChange = onChangeBookArrowOpacity,
                            valueRange = 0.25f..1.0f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                OutlinedButton(
                    onClick = { bookLauncher.launch(arrayOf("*/*")) },
                    enabled = !bookImporting,
                    modifier = Modifier.fillMaxWidth().testTag("overlay_import_book")
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (openingBookInfo == null) "Load Polyglot .bin or .epd Book" else "Replace Opening Book")
                }
                if (!bookError.isNullOrBlank()) {
                    Text(bookError!!, style = MaterialTheme.typography.bodySmall, color = cs.error)
                }
            }

            HorizontalDivider(color = cs.outlineVariant)

            // Chess Variant Picker
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Chess Variant",
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ChessVariant.entries.forEach { variant ->
                        FilterChip(
                            selected = selectedVariant == variant,
                            onClick = { onSelectVariant(variant) },
                            label = { Text(variant.displayName) },
                            modifier = Modifier.testTag("variant_chip_${variant.id}")
                        )
                    }
                }
            }

            HorizontalDivider(color = cs.outlineVariant)

            // Board Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onOpenBoardEditor()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("studio_open_board_editor")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Board Editor", maxLines = 1)
                }
                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onPlayFromHere()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("studio_play_from_here")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Play Here", maxLines = 1)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenImportPgnFen()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("studio_fen_pgn")
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("PGN / FEN", maxLines = 1, fontSize = 13.5.sp, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        onSaveGame()
                        onDismiss()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("studio_save_game")
                ) {
                    Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Save", maxLines = 1, fontSize = 13.5.sp, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        onResetBoard()
                        onDismiss()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("studio_reset")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Reset", maxLines = 1, fontSize = 13.5.sp, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
