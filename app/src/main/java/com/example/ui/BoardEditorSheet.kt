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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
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
import kotlinx.coroutines.delay

private val EDITOR_PIECE_ORDER = listOf(
    PieceType.KING,
    PieceType.QUEEN,
    PieceType.ROOK,
    PieceType.BISHOP,
    PieceType.KNIGHT,
    PieceType.PAWN
)

/** One reversible editor state for the undo stack. */
private data class EditorSnapshot(
    val board: Array<Piece?>,
    val side: PieceColor,
    val castling: String,
    val epFile: Int?,
    val half: Int,
    val full: Int
)

/**
 * Full-screen Material 3 Visual Board Editor for building custom Standard positions
 * with live Stockfish 19 legality diagnostics and one-tap Analyze or Play From Here actions.
 *
 * Craft contract: ≥48dp touch targets, undo history, paste-FEN import, halfmove /
 * fullmove counters, and no nested horizontal scroll traps on compact screens.
 */
@OptIn(ExperimentalLayoutApi::class)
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
    var halfMoveClock by remember { mutableIntStateOf(initialPosition.halfMoveClock) }
    var fullMoveNumber by remember { mutableIntStateOf(initialPosition.fullMoveNumber) }
    var flipped by remember { mutableStateOf(false) }
    // null brush means Erase square
    var selectedBrush by remember { mutableStateOf<Piece?>(Piece(PieceColor.WHITE, PieceType.QUEEN)) }
    var copiedNotice by remember { mutableStateOf(false) }
    var showLoadDialog by remember { mutableStateOf(false) }
    var fenInput by remember { mutableStateOf("") }
    var fenError by remember { mutableStateOf<String?>(null) }
    val undoStack = remember { mutableStateListOf<EditorSnapshot>() }

    fun snapshot(): EditorSnapshot = EditorSnapshot(
        board = boardArray.copyOf(),
        side = sideToMove,
        castling = castlingRaw,
        epFile = enPassantFile,
        half = halfMoveClock,
        full = fullMoveNumber
    )

    fun pushUndo() {
        undoStack.add(snapshot())
        if (undoStack.size > 60) undoStack.removeAt(0)
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val s = undoStack.removeAt(undoStack.lastIndex)
        boardArray = s.board
        sideToMove = s.side
        castlingRaw = s.castling
        enPassantFile = s.epFile
        halfMoveClock = s.half
        fullMoveNumber = s.full
        boardVersion++
        copiedNotice = false
    }

    // "Copied" confirmation reverts on its own so the button label never sticks.
    LaunchedEffect(copiedNotice) {
        if (copiedNotice) {
            delay(1600)
            copiedNotice = false
        }
    }

    val safeCastling = remember(boardVersion, castlingRaw) {
        editorCastlingRights(boardArray, castlingRaw)
    }
    val epSquare = remember(sideToMove, enPassantFile) {
        val f = enPassantFile ?: return@remember null
        val rank = if (sideToMove == PieceColor.WHITE) 5 else 2 // rank 6 or rank 3 (0-indexed)
        Square(f, rank)
    }
    val currentPos = remember(boardVersion, sideToMove, safeCastling, epSquare, halfMoveClock, fullMoveNumber) {
        editorPosition(boardArray, sideToMove, castlingRaw, enPassantFile, halfMoveClock, fullMoveNumber)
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
        pushUndo()
        castlingRaw = if (flag in current) current.replace(flag.toString(), "") else current + flag
    }

    fun applyFenFromInput() {
        val text = fenInput.trim()
        val err = validateEditorFen(text)
        if (err != null) {
            fenError = err
            return
        }
        val pos = checkNotNull(parseEditorFen(text))
        pushUndo()
        boardArray = pos.board.copyOf()
        sideToMove = pos.sideToMove
        castlingRaw = pos.castlingRights
        enPassantFile = pos.enPassantSquare?.file
        halfMoveClock = pos.halfMoveClock
        fullMoveNumber = pos.fullMoveNumber
        boardVersion++
        copiedNotice = false
        fenError = null
        showLoadDialog = false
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
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("board_editor_close")) {
                        Icon(Icons.Filled.Close, contentDescription = "Close Board Editor")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Board Editor",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Standard rules · edits switch the board to Standard",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { undo() },
                        enabled = undoStack.isNotEmpty(),
                        modifier = Modifier.testTag("board_editor_undo")
                    ) {
                        Icon(
                            Icons.Filled.Undo,
                            contentDescription = "Undo",
                            tint = if (undoStack.isNotEmpty()) cs.onSurface else cs.onSurface.copy(alpha = 0.35f)
                        )
                    }
                    IconButton(
                        onClick = { fenInput = currentFen; fenError = null; showLoadDialog = true },
                        modifier = Modifier.testTag("board_editor_load_fen")
                    ) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = "Load FEN")
                    }
                    IconButton(onClick = { flipped = !flipped }, modifier = Modifier.testTag("board_editor_flip")) {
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

                    // Interactive 8x8 Board Canvas with coordinates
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
                                    if (!next.contentEquals(boardArray)) {
                                        pushUndo()
                                        boardArray = next
                                        boardVersion++
                                        copiedNotice = false
                                    }
                                }
                            }
                            .testTag("board_editor_canvas")
                    ) {
                        val coordPaint = remember {
                            android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                isAntiAlias = true
                                typeface = android.graphics.Typeface.DEFAULT_BOLD
                            }
                        }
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
                            // File letters along the bottom, rank numbers along the left,
                            // painted on each square's own colour pair (crisp on both tones).
                            coordPaint.textSize = sqSize * 0.17f
                            for (col in 0..7) {
                                val file = if (flipped) 7 - col else col
                                val rankBottom = if (flipped) 7 else 0
                                val isLightBottom = (file + rankBottom) % 2 == 1
                                coordPaint.color =
                                    (if (isLightBottom) boardColors.darkSquare else boardColors.lightSquare).toArgb()
                                drawContext.canvas.nativeCanvas.drawText(
                                    "${'a' + file}",
                                    col * sqSize + sqSize * 0.80f,
                                    7 * sqSize + sqSize * 0.92f,
                                    coordPaint
                                )
                            }
                            for (row in 0..7) {
                                val rank = if (flipped) row else 7 - row
                                val fileLeft = if (flipped) 7 else 0
                                val isLightLeft = (fileLeft + rank) % 2 == 1
                                coordPaint.color =
                                    (if (isLightLeft) boardColors.darkSquare else boardColors.lightSquare).toArgb()
                                drawContext.canvas.nativeCanvas.drawText(
                                    "${rank + 1}",
                                    sqSize * 0.05f,
                                    row * sqSize + sqSize * 0.22f,
                                    coordPaint
                                )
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
                                pushUndo()
                                val start = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
                                boardArray = start.board.copyOf()
                                sideToMove = PieceColor.WHITE
                                castlingRaw = "KQkq"
                                enPassantFile = null
                                halfMoveClock = 0
                                fullMoveNumber = 1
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
                                pushUndo()
                                val empty = arrayOfNulls<Piece>(64)
                                empty[4] = Piece(PieceColor.WHITE, PieceType.KING)
                                empty[60] = Piece(PieceColor.BLACK, PieceType.KING)
                                boardArray = empty
                                castlingRaw = ""
                                enPassantFile = null
                                halfMoveClock = 0
                                fullMoveNumber = 1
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
                            modifier = Modifier.weight(1f).testTag("board_editor_copy_fen")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (copiedNotice) "Copied" else "FEN", maxLines = 1)
                        }
                    }

                    // Position setup card: turn, castling, en passant, move counters.
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainerLow,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Position setup",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface
                            )

                            // Side to Move
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Turn",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.width(56.dp)
                                )
                                FilterChip(
                                    selected = sideToMove == PieceColor.WHITE,
                                    onClick = { pushUndo(); sideToMove = PieceColor.WHITE; enPassantFile = null },
                                    label = { Text("White to move") },
                                    modifier = Modifier.testTag("board_editor_turn_white")
                                )
                                FilterChip(
                                    selected = sideToMove == PieceColor.BLACK,
                                    onClick = { pushUndo(); sideToMove = PieceColor.BLACK; enPassantFile = null },
                                    label = { Text("Black to move") },
                                    modifier = Modifier.testTag("board_editor_turn_black")
                                )
                            }

                            // Castling Rights
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Castling",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.width(56.dp)
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(
                                        selected = 'K' in safeCastling,
                                        enabled = canCastleWK,
                                        onClick = { toggleCastlingFlag('K') },
                                        label = { Text("White O-O") },
                                        modifier = Modifier.testTag("board_editor_castle_wk")
                                    )
                                    FilterChip(
                                        selected = 'Q' in safeCastling,
                                        enabled = canCastleWQ,
                                        onClick = { toggleCastlingFlag('Q') },
                                        label = { Text("White O-O-O") },
                                        modifier = Modifier.testTag("board_editor_castle_wq")
                                    )
                                    FilterChip(
                                        selected = 'k' in safeCastling,
                                        enabled = canCastleBK,
                                        onClick = { toggleCastlingFlag('k') },
                                        label = { Text("Black O-O") },
                                        modifier = Modifier.testTag("board_editor_castle_bk")
                                    )
                                    FilterChip(
                                        selected = 'q' in safeCastling,
                                        enabled = canCastleBQ,
                                        onClick = { toggleCastlingFlag('q') },
                                        label = { Text("Black O-O-O") },
                                        modifier = Modifier.testTag("board_editor_castle_bq")
                                    )
                                }
                            }

                            // En Passant target file — wraps instead of a nested scroll row.
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val epRankLabel = if (sideToMove == PieceColor.WHITE) "6" else "3"
                                Text(
                                    "En passant",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.width(56.dp)
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilterChip(
                                        selected = enPassantFile == null,
                                        onClick = { pushUndo(); enPassantFile = null },
                                        label = { Text("None") },
                                        modifier = Modifier.testTag("board_editor_ep_none")
                                    )
                                    for (f in 0..7) {
                                        FilterChip(
                                            selected = enPassantFile == f,
                                            onClick = {
                                                pushUndo()
                                                enPassantFile = if (enPassantFile == f) null else f
                                            },
                                            label = { Text("${'a' + f}$epRankLabel") },
                                            modifier = Modifier.testTag("board_editor_ep_${'a' + f}")
                                        )
                                    }
                                }
                            }

                            // Move counters — real values flow into the FEN and 50-move rule.
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Counters",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.width(56.dp)
                                )
                                EditorStepperRow(
                                    label = "Halfmove",
                                    value = halfMoveClock,
                                    range = EDITOR_HALFMOVE_RANGE,
                                    testTagPrefix = "board_editor_halfmove",
                                    onChange = { pushUndo(); halfMoveClock = it }
                                )
                                EditorStepperRow(
                                    label = "Fullmove",
                                    value = fullMoveNumber,
                                    range = EDITOR_FULLMOVE_RANGE,
                                    testTagPrefix = "board_editor_fullmove",
                                    onChange = { pushUndo(); fullMoveNumber = it }
                                )
                            }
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
                                        pushUndo()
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

    if (showLoadDialog) {
        Dialog(onDismissRequest = { showLoadDialog = false }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cs.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("board_editor_load_dialog")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Load FEN",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface
                    )
                    Text(
                        "Paste a FEN string to load it into the editor. Board, turn, castling rights, en passant and counters are imported.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = fenInput,
                        onValueChange = { fenInput = it; fenError = null },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("board_editor_load_fen_input"),
                        placeholder = { Text("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1") },
                        isError = fenError != null,
                        supportingText = fenError?.let { { Text(it) } },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                    ) {
                        TextButton(onClick = { showLoadDialog = false }) { Text("Cancel") }
                        Button(
                            onClick = { applyFenFromInput() },
                            modifier = Modifier.testTag("board_editor_load_fen_apply")
                        ) {
                            Text("Load")
                        }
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
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(piece) }
                    .testTag("board_editor_palette_${color.name.lowercase()}_${type.name.lowercase()}")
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
                    .size(48.dp)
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

internal val EDITOR_HALFMOVE_RANGE = 0..32767
internal val EDITOR_FULLMOVE_RANGE = 1..100000
internal fun stepEditorCounter(value: Int, delta: Int, range: IntRange): Int =
    (value.toLong() + delta).coerceIn(range.first.toLong(), range.last.toLong()).toInt()

/** Compact −/+ stepper with a stable touch target per control. */
@Composable
private fun EditorStepperRow(
    label: String,
    value: Int,
    range: IntRange,
    testTagPrefix: String,
    onChange: (Int) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.testTag(testTagPrefix)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        IconButton(
            onClick = { onChange(stepEditorCounter(value, -1, range)) },
            enabled = value > range.first,
            modifier = Modifier.size(36.dp).testTag("${testTagPrefix}_minus")
        ) {
            Text("−", style = MaterialTheme.typography.titleMedium, color = if (value > range.first) cs.onSurface else cs.onSurface.copy(alpha = 0.35f))
        }
        Text(
            "$value",
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
            fontWeight = FontWeight.Bold,
            color = cs.onSurface,
            modifier = Modifier.widthIn(min = 30.dp),
            maxLines = 1
        )
        IconButton(
            onClick = { onChange(stepEditorCounter(value, 1, range)) },
            enabled = value < range.last,
            modifier = Modifier.size(36.dp).testTag("${testTagPrefix}_plus")
        ) {
            Text("+", style = MaterialTheme.typography.titleMedium, color = if (value < range.last) cs.onSurface else cs.onSurface.copy(alpha = 0.35f))
        }
    }
}

/**
 * Structural FEN validation for the Load dialog. The engine parser is lenient by
 * design, so the editor validates rank counts, piece characters, turn and the
 * optional fields up front and reports a precise error instead of loading garbage.
 */
internal fun validateEditorFen(text: String): String? {
    if (text.isBlank()) return "Paste a FEN string first."
    val parts = text.trim().split(Regex("\\s+"))
    if (parts.size !in 2..6) return "FEN needs a board, turn and at most four optional fields."
    val ranks = parts[0].split('/')
    if (ranks.size != 8) return "Board must have 8 ranks separated by '/'."
    for ((idx, rank) in ranks.withIndex()) {
        var squares = 0
        var previousWasPiece = false
        for (ch in rank) {
            when {
                ch in '1'..'8' -> squares += ch - '0'
                ch in "pnbrqkPNBRQK" -> squares += 1
                // A promoted marker annotates the preceding piece, not another square.
                ch == '~' && previousWasPiece -> Unit
                else -> return "Unexpected character '$ch' in rank ${8 - idx}."
            }
            previousWasPiece = ch in "pnbrqkPNBRQK"
        }
        if (squares != 8) return "Rank ${8 - idx} covers $squares squares, expected 8."
    }
    if (parts[1] !in listOf("w", "b")) return "Turn field must be 'w' or 'b'."
    val castling = parts.getOrNull(2)
    if (castling != null && castling != "-" &&
        (castling.isEmpty() || castling.any { it !in "KQkqABCDEFGHabcdefgh" } || castling.toSet().size != castling.length)) {
        return "Castling rights must use KQkq or Chess960 rook files A-H/a-h without duplicates."
    }
    val ep = parts.getOrNull(3)
    if (ep != null && ep != "-" &&
        (!Regex("^[a-h][36]$").matches(ep) || ep[1] != (if (parts[1] == "w") '6' else '3'))) {
        return "En passant rank must match the side to move."
    }
    val half = parts.getOrNull(4)
    if (half != null && (!half.matches(Regex("[0-9]+")) || half.toIntOrNull()?.let { it in EDITOR_HALFMOVE_RANGE } != true))
        return "Halfmove clock must be an integer from 0 to 32767."
    val full = parts.getOrNull(5)
    if (full != null && (!full.matches(Regex("[0-9]+")) || full.toIntOrNull()?.let { it in EDITOR_FULLMOVE_RANGE } != true))
        return "Fullmove number must be an integer from 1 to 100000."
    val parsed = ChessBoardEngine.fromFen(text, ChessVariant.STANDARD)
    FenValidation.enPassantProblem(parsed)?.let { return it }
    if (castling != null && castling != "-") {
        val supported = editorCastlingRights(parsed.board, castling)
        if (supported.toSet() != castling.toSet()) return "Castling rights require a home-rank king and the corresponding rook."
    }
    return null
}

/** Preserve valid Shredder-FEN rook-file rights as well as orthodox KQkq rights. */
private fun editorCastlingRights(board: Array<Piece?>, requested: String): String {
    val standard = FenValidation.sanitizeCastlingRights(board, requested)
    if (requested.none { it in "ABCDEFGHabcdefgh" }) return standard
    val rights = requested.filter { flag ->
        if (flag in "KQkq") return@filter flag in standard
        if (flag !in "ABCDEFGHabcdefgh") return@filter false
        val color = if (flag.isUpperCase()) PieceColor.WHITE else PieceColor.BLACK
        val rank = if (color == PieceColor.WHITE) 0 else 7
        val file = flag.lowercaseChar() - 'a'
        board[rank * 8 + file] == Piece(color, PieceType.ROOK) &&
            (0..7).any { board[rank * 8 + it] == Piece(color, PieceType.KING) }
    }.toSet().joinToString("")
    return rights.ifEmpty { "-" }
}

/** Reconstruct exactly as the editor does after loading, including normalized rights and EP rank. */
internal fun editorPosition(
    board: Array<Piece?>, side: PieceColor, castling: String, epFile: Int?, half: Int, full: Int
): ChessPosition = ChessPosition(
    board = board.copyOf(), sideToMove = side,
    castlingRights = editorCastlingRights(board, castling),
    enPassantSquare = epFile?.let { Square(it, if (side == PieceColor.WHITE) 5 else 2) },
    halfMoveClock = half, fullMoveNumber = full,
    variant = if (castling.any { it in "ABCDEFGHabcdefgh" }) ChessVariant.CHESS960 else ChessVariant.STANDARD
)

internal fun parseEditorFen(text: String): ChessPosition? {
    if (validateEditorFen(text) != null) return null
    val parsed = ChessBoardEngine.fromFen(text, ChessVariant.STANDARD)
    return editorPosition(parsed.board, parsed.sideToMove, parsed.castlingRights,
        parsed.enPassantSquare?.file, parsed.halfMoveClock, parsed.fullMoveNumber)
}
