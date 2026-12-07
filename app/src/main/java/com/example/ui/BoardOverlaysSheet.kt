package com.example.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.chess.ChessVariant
import com.example.chess.EvalBarSource
import com.example.chess.NeuralMaiaRole
import com.example.data.AcasSettings
import com.example.maia.NeuralMaiaSelection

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
    onToggleSquares: () -> Unit,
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
        contentColor = cs.onSurface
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
            Text(
                text = "Board Overlays & Options",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface
            )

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

            // Dynamic Color toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Filled.Palette, contentDescription = null, tint = cs.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Android Dynamic Color",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface
                    )
                    Text(
                        text = "Adapt Material 3 tones from system wallpaper (Android 12+)",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.useDynamicColor,
                    onCheckedChange = onToggleDynamicColor,
                    modifier = Modifier.testTag("studio_dynamic_color_switch")
                )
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
                    modifier = Modifier
                        .weight(1f)
                        .testTag("studio_fen_pgn")
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PGN / FEN", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        onSaveGame()
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("studio_save_game")
                ) {
                    Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save")
                }
                OutlinedButton(
                    onClick = {
                        onResetBoard()
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("studio_reset")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset")
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
