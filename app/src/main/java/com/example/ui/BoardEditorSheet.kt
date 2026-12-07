package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.chess.ChessBoardEngine
import com.example.chess.ChessPosition
import com.example.chess.ChessVariant
import com.example.chess.FenValidation
import com.example.chess.Piece
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.chess.Square
import com.example.ui.ChessPieceRenderer.drawChessComPiece
import com.example.ui.theme.AcasBoardThemes
import com.example.ui.theme.PieceVisualStyle

private val EDITOR_PIECE_ORDER = listOf(
    PieceType.KING,
    PieceType.QUEEN,
    PieceType.ROOK,
    PieceType.BISHOP,
    PieceType.KNIGHT,
    PieceType.PAWN
)

/**
 * Full-screen Material 3 Visual Board Editor for building custom Standard positions
 * with live Stockfish 19 legality diagnostics and one-tap Analyze or Play From Here actions.
 */
@Composable
fun BoardEditorDialog(
    initialPosition: ChessPosition,
    boardThemeId: String,
    pieceStyleId: String,
    onDismiss: () -> Unit,
    onAnalyzePosition: (ChessPosition) -> Unit,
    onPlayFromPosition: (ChessPosition) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val clipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }
    val boardColors = remember(boardThemeId) {
        AcasBoardThemes.firstOrNull { it.id == boardThemeId } ?: AcasBoardThemes.first()
    }
    val pieceStyle = remember(pieceStyleId) { PieceVisualStyle.fromId(pieceStyleId) }

    var boardArray by remember { mutableStateOf(initialPosition.board.copyOf()) }
    var boardVersion by remember { mutableIntStateOf(0) }
    var sideToMove by remember { mutableStateOf(initialPosition.sideToMove) }
    var castlingRaw by remember { mutableStateOf(initialPosition.castlingRights) }
    var enPassantFile by remember { mutableStateOf(initialPosition.enPassantSquare?.file) }
    var flipped by remember { mutableStateOf(false) }
    // null brush means Erase square
    var selectedBrush by remember { mutableStateOf<Piece?>(Piece(PieceColor.WHITE, PieceType.QUEEN)) }
    var copiedNotice by remember { mutableStateOf(false) }

    val safeCastling = remember(boardVersion, castlingRaw) {
        FenValidation.sanitizeCastlingRights(boardArray, castlingRaw)
    }
    val epSquare = remember(sideToMove, enPassantFile) {
        val f = enPassantFile ?: return@remember null
        val rank = if (sideToMove == PieceColor.WHITE) 5 else 2 // rank 6 or rank 3 (0-indexed)
        Square(f, rank)
    }
    val currentPos = remember(boardVersion, sideToMove, safeCastling, epSquare) {
        ChessPosition(
            board = boardArray.copyOf(),
            sideToMove = sideToMove,
            castlingRights = safeCastling,
            enPassantSquare = epSquare,
            halfMoveClock = 0,
            fullMoveNumber = 1,
            variant = ChessVariant.STANDARD
        )
    }
    val currentFen = remember(currentPos) { currentPos.toFen() }
    val diagnostic = remember(currentPos) { FenValidation.diagnoseForStockfish(currentPos) }
    val isValid = diagnostic == null
    val canFixByFlippingTurn = remember(currentPos, diagnostic) {
        diagnostic != null &&
            FenValidation.diagnoseForStockfish(
                currentPos.copy(sideToMove = currentPos.sideToMove.opposite(), enPassantSquare = null)
            ) == null
    }

    val wKingHome = boardArray[4] == Piece(PieceColor.WHITE, PieceType.KING)
    val bKingHome = boardArray[60] == Piece(PieceColor.BLACK, PieceType.KING)
    val canCastleWK = wKingHome && boardArray[7] == Piece(PieceColor.WHITE, PieceType.ROOK)
    val canCastleWQ = wKingHome && boardArray[0] == Piece(PieceColor.WHITE, PieceType.ROOK)
    val canCastleBK = bKingHome && boardArray[63] == Piece(PieceColor.BLACK, PieceType.ROOK)
    val canCastleBQ = bKingHome && boardArray[56] == Piece(PieceColor.BLACK, PieceType.ROOK)

    fun toggleCastlingFlag(flag: Char) {
        val current = safeCastling.replace("-", "")
        castlingRaw = if (flag in current) current.replace(flag.toString(), "") else current + flag
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = cs.surface,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("board_editor_dialog")
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("board_editor_close")) {
                        Icon(Icons.Filled.Close, contentDescription = "Close Board Editor")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Visual Board Editor (Standard)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Standard rules; using this position switches the board to Standard.",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { flipped = !flipped }) {
                        Icon(Icons.Filled.FlipCameraAndroid, contentDescription = "Flip Board")
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Black Piece Palette (top)
                    EditorPiecePaletteRow(
                        color = PieceColor.BLACK,
                        selectedBrush = selectedBrush,
                        pieceStyle = pieceStyle,
                        onSelect = { selectedBrush = it }
                    )

                    // Interactive 8x8 Board Canvas
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.5.dp, cs.outlineVariant, RoundedCornerShape(14.dp))
                            .pointerInput(flipped, selectedBrush, boardVersion) {
                                detectTapGestures { offset ->
                                    val sqPx = size.width / 8f
                                    if (sqPx <= 0f) return@detectTapGestures
                                    val col = (offset.x / sqPx).toInt().coerceIn(0, 7)
                                    val row = (offset.y / sqPx).toInt().coerceIn(0, 7)
                                    val file = if (flipped) 7 - col else col
                                    val rank = if (flipped) row else 7 - row
                                    val idx = rank * 8 + file
                                    val brush = selectedBrush
                                    // Prevent placing pawns on rank 1 or rank 8 directly
                                    if (brush?.type == PieceType.PAWN && (rank == 0 || rank == 7)) {
                                        return@detectTapGestures
                                    }
                                    val next = boardArray.copyOf()
                                    if (brush == null) {
                                        next[idx] = null
                                    } else if (next[idx] == brush) {
                                        next[idx] = null
                                    } else {
                                        // Move unique king instead of duplicating when placing a King
                                        if (brush.type == PieceType.KING) {
                                            for (k in 0 until 64) {
                                                if (next[k] == brush) next[k] = null
                                            }
                                        }
                                        next[idx] = brush
                                    }
                                    boardArray = next
                                    boardVersion++
                                    copiedNotice = false
                                }
                            }
                            .testTag("board_editor_canvas")
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val sqSize = size.width / 8f
                            for (row in 0..7) {
                                for (col in 0..7) {
                                    val file = if (flipped) 7 - col else col
                                    val rank = if (flipped) row else 7 - row
                                    val isLight = (file + rank) % 2 == 1
                                    drawRect(
                                        color = if (isLight) boardColors.lightSquare else boardColors.darkSquare,
                                        topLeft = Offset(col * sqSize, row * sqSize),
                                        size = Size(sqSize, sqSize)
                                    )
                                    val piece = boardArray[rank * 8 + file]
                                    if (piece != null) {
                                        drawChessComPiece(
                                            piece = piece,
                                            center = Offset((col + 0.5f) * sqSize, (row + 0.5f) * sqSize),
                                            sqSize = sqSize,
                                            style = pieceStyle
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // White Piece Palette (bottom) + Erase toggle
                    EditorPiecePaletteRow(
                        color = PieceColor.WHITE,
                        selectedBrush = selectedBrush,
                        pieceStyle = pieceStyle,
                        includeEraser = true,
                        onSelect = { selectedBrush = it }
                    )

                    // Quick Board Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val start = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
                                boardArray = start.board.copyOf()
                                sideToMove = PieceColor.WHITE
                                castlingRaw = "KQkq"
                                enPassantFile = null
                                boardVersion++
                                copiedNotice = false
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f).testTag("board_editor_startpos")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Start", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val empty = arrayOfNulls<Piece>(64)
                                empty[4] = Piece(PieceColor.WHITE, PieceType.KING)
                                empty[60] = Piece(PieceColor.BLACK, PieceType.KING)
                                boardArray = empty
                                castlingRaw = ""
                                enPassantFile = null
                                boardVersion++
                                copiedNotice = false
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f).testTag("board_editor_kings_only")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.setPrimaryClip(ClipData.newPlainText("Chess FEN", currentFen))
                                copiedNotice = true
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (copiedNotice) "Copied" else "FEN", maxLines = 1)
                        }
                    }

                    // Side to Move
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Turn:", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                        FilterChip(
                            selected = sideToMove == PieceColor.WHITE,
                            onClick = { sideToMove = PieceColor.WHITE; enPassantFile = null },
                            label = { Text("White to move") },
                            modifier = Modifier.testTag("board_editor_turn_white")
                        )
                        FilterChip(
                            selected = sideToMove == PieceColor.BLACK,
                            onClick = { sideToMove = PieceColor.BLACK; enPassantFile = null },
                            label = { Text("Black to move") },
                            modifier = Modifier.testTag("board_editor_turn_black")
                        )
                    }

                    // Castling Rights
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Castling:", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                        FilterChip(
                            selected = 'K' in safeCastling,
                            enabled = canCastleWK,
                            onClick = { toggleCastlingFlag('K') },
                            label = { Text("W O-O") }
                        )
                        FilterChip(
                            selected = 'Q' in safeCastling,
                            enabled = canCastleWQ,
                            onClick = { toggleCastlingFlag('Q') },
                            label = { Text("W O-O-O") }
                        )
                        FilterChip(
                            selected = 'k' in safeCastling,
                            enabled = canCastleBK,
                            onClick = { toggleCastlingFlag('k') },
                            label = { Text("B O-O") }
                        )
                        FilterChip(
                            selected = 'q' in safeCastling,
                            enabled = canCastleBQ,
                            onClick = { toggleCastlingFlag('q') },
                            label = { Text("B O-O-O") }
                        )
                    }

                    // En Passant target file
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val epRankLabel = if (sideToMove == PieceColor.WHITE) "6" else "3"
                        Text("En passant:", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                        FilterChip(
                            selected = enPassantFile == null,
                            onClick = { enPassantFile = null },
                            label = { Text("None") }
                        )
                        for (f in 0..7) {
                            FilterChip(
                                selected = enPassantFile == f,
                                onClick = { enPassantFile = if (enPassantFile == f) null else f },
                                label = { Text("${'a' + f}$epRankLabel") }
                            )
                        }
                    }

                    // Live Stockfish 19 Legality Banner
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isValid) cs.secondaryContainer else cs.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("board_editor_status")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isValid) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = if (isValid) cs.onSecondaryContainer else cs.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = diagnostic ?: "Valid position · ready for Stockfish & Maia",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isValid) cs.onSecondaryContainer else cs.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            if (canFixByFlippingTurn) {
                                TextButton(
                                    onClick = {
                                        sideToMove = sideToMove.opposite()
                                        enPassantFile = null
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text("Flip Turn", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Live FEN Preview
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cs.surfaceContainerLow,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = currentFen,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(4.dp))
                }

                // Bottom CTAs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(cs.surfaceContainerLow)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            onPlayFromPosition(currentPos)
                            onDismiss()
                        },
                        enabled = isValid,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("board_editor_play_cta")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Play From Here")
                    }
                    Button(
                        onClick = {
                            onAnalyzePosition(currentPos)
                            onDismiss()
                        },
                        enabled = isValid,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("board_editor_analyze_cta")
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Analyze")
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorPiecePaletteRow(
    color: PieceColor,
    selectedBrush: Piece?,
    pieceStyle: PieceVisualStyle,
    includeEraser: Boolean = false,
    onSelect: (Piece?) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EDITOR_PIECE_ORDER.forEach { type ->
            val piece = Piece(color, type)
            val selected = selectedBrush == piece
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh,
                border = BorderStroke(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) cs.primary else cs.outlineVariant
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(piece) }
            ) {
                Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
                    val side = minOf(size.width, size.height)
                    drawChessComPiece(
                        piece = piece,
                        center = Offset(size.width / 2f, size.height / 2f),
                        sqSize = side,
                        style = pieceStyle
                    )
                }
            }
        }
        if (includeEraser) {
            val selected = selectedBrush == null
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) cs.errorContainer else cs.surfaceContainerHigh,
                border = BorderStroke(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) cs.error else cs.outlineVariant
                ),
                modifier = Modifier
                    .width(46.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(null) }
                    .testTag("board_editor_eraser")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Backspace,
                        contentDescription = "Erase square",
                        tint = if (selected) cs.onErrorContainer else cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
