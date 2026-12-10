package com.example.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.chess.EngineEvaluation
import com.example.live.replayLiveLine

/** An isolated replay: it never changes the connected site's actual board or starts a search. */
@Composable
internal fun FutureLineDialog(
    fen: String,
    evaluation: EngineEvaluation,
    futureCount: Int,
    orientationWhite: Boolean,
    boardThemeId: String,
    customBoardFile: String,
    pieceStyleId: String,
    onDismiss: () -> Unit
) {
    val lines = evaluation.pvLines.filter { it.movesUci.size > 1 }
    if (lines.isEmpty()) return
    var selected by remember(fen, evaluation) { mutableIntStateOf(0) }
    var index by remember(fen, evaluation, selected) { mutableIntStateOf(0) }
    val line = lines[selected.coerceIn(lines.indices)]
    val frames = remember(fen, line.movesUci, futureCount) { replayLiveLine(fen, line.movesUci, futureCount) }
    val frame = frames.getOrNull(index.coerceIn(0, (frames.size - 1).coerceAtLeast(0)))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Replay future moves") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Analysis preview only — the connected game is unchanged.", style = MaterialTheme.typography.bodySmall)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    lines.forEachIndexed { i, pv ->
                        OutlinedButton(onClick = { selected = i; index = 0 }) { Text("Line ${pv.rank}${if (i == selected) " ✓" else ""}") }
                    }
                }
                if (frame != null) {
                    ChessgroundBoardCanvas(
                        position = frame, evaluation = null, selectedSquare = null, legalTargets = emptyList(),
                        lastMove = null, highlightedThreatSquare = null, flipped = !orientationWhite,
                        ghostMode = true, showHeatmap = false, showMaiaArrow = false,
                        boardThemeId = boardThemeId, customBoardFile = customBoardFile,
                        arrowPaletteId = "acas_classic", pieceStyleId = pieceStyleId,
                        showLegalMoveDots = false, hapticFeedbackEnabled = false, onlineSpritesEnabled = false,
                        onSquareTap = {}, modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)
                    )
                }
                Text(if (index == 0) "Starting position" else "Ply $index: ${line.movesSan.getOrNull(index - 1) ?: line.movesUci[index - 1]}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { index = (index - 1).coerceAtLeast(0) }, enabled = index > 0) { Text("Previous") }
                    Button(onClick = { index++ }, enabled = index < frames.lastIndex) { Text("Next") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
