package com.example.ui

import android.annotation.SuppressLint
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Insights
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.util.Collections
import java.util.WeakHashMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.debug.recompositionDebugger
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.chess.EvalBarSource
import com.example.chess.NeuralMaiaRole
import com.example.chess.formatMaiaBadge
import com.example.chess.formatMaiaWinProb
import com.example.live.AcasWebBridgeScripts
import com.example.live.LiveChessSite
import com.example.live.LiveOriginPolicy
import com.example.service.FloatingHudService
import com.example.ui.components.FloatingDockReservedHeight
import com.example.ui.components.floatingDockBottomClearance
import com.example.ui.components.GlassCard
import com.example.ui.components.NeumorphicButton
import com.example.ui.components.NeumorphicIconButton
import com.example.ui.components.NeumorphicPill
import com.example.ui.components.NeumorphicWell
import com.example.ui.theme.AcasLocaleBundle
import com.example.ui.theme.LocalAcasTheme
import com.example.viewmodel.AcasMainViewModel
import kotlinx.coroutines.delay
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

// Valid 1x1 transparent GIF (43 bytes) so Blink image decoder never enters error/retry loops
private val TRANSPARENT_1X1_GIF = byteArrayOf(
    0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00,
    0x80.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x21,
    0xF9.toByte(), 0x04, 0x01, 0x00, 0x00, 0x00, 0x00, 0x2C, 0x00, 0x00,
    0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x02, 0x02, 0x44,
    0x01, 0x00, 0x3B
)

private fun isBlockedHeavyAsset(url: String, liteShieldEnabled: Boolean): Boolean =
    LiveOriginPolicy.isBlockedHeavyAsset(url, liteShieldEnabled)

private fun blockedEmptyResponse(url: String): WebResourceResponse {
    val lower = url.lowercase().substringBefore('?')
    return when {
        lower.endsWith(".js") || lower.endsWith(".mjs") ->
            WebResourceResponse("application/javascript", "utf-8", ByteArrayInputStream("/* acas-shield */".toByteArray()))
        lower.endsWith(".css") ->
            WebResourceResponse("text/css", "utf-8", ByteArrayInputStream(ByteArray(0)))
        lower.endsWith(".json") ->
            WebResourceResponse("application/json", "utf-8", ByteArrayInputStream("{}".toByteArray()))
        lower.endsWith(".svg") ->
            WebResourceResponse("image/svg+xml", "utf-8", ByteArrayInputStream("<svg xmlns=\"http://www.w3.org/2000/svg\"/>".toByteArray()))
        lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".webp") || lower.endsWith(".gif") ->
            WebResourceResponse("image/gif", null, ByteArrayInputStream(TRANSPARENT_1X1_GIF))
        lower.endsWith(".wasm") ->
            WebResourceResponse("application/wasm", null, ByteArrayInputStream(ByteArray(0)))
        else ->
            WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }
}

private class AcasCommLinkJsBridge(
    private val mainHandler: Handler,
    private val isTrustedOrigin: () -> Boolean,
    private val onState: (fen: String, orientation: String, host: String) -> Unit,
    private val onStatus: (detected: Boolean, host: String, orientation: String) -> Unit,
    private val onFinished: (payloadJson: String) -> Unit,
    private val onPlayerColorDetected: (color: String) -> Unit,
    private val onPress: (square: String, fen: String) -> Unit
) {
    @JavascriptInterface
    fun onBoardPress(square: String, fen: String) {
        if (square.length != 2 || fen.length > 256) return
        mainHandler.post { if (isTrustedOrigin()) onPress(square, fen) }
    }

    @JavascriptInterface
    fun onBoardState(fen: String, orientation: String, host: String) {
        if (fen.length > 256 || orientation.length > 8 || host.length > 256) return
        mainHandler.post { if (isTrustedOrigin()) onState(fen, orientation, host) }
    }

    @JavascriptInterface
    fun onBoardStatus(detected: Boolean, host: String, orientation: String) {
        if (host.length > 256 || orientation.length > 8) return
        mainHandler.post { if (isTrustedOrigin()) onStatus(detected, host, orientation) }
    }

    @JavascriptInterface
    fun onGameFinished(payloadJson: String) {
        if (payloadJson.length > 200_000) return
        mainHandler.post { if (isTrustedOrigin()) onFinished(payloadJson) }
    }

    @JavascriptInterface
    fun onPlayerColor(color: String) {
        if (color.length > 8) return
        mainHandler.post { if (isTrustedOrigin()) onPlayerColorDetected(color) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveArenaScreen(
    viewModel: AcasMainViewModel,
    locale: AcasLocaleBundle,
    onOpenInStudio: () -> Unit
) {
    val context = LocalContext.current
    val live by viewModel.liveState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isFullscreen by viewModel.isFullscreen.collectAsStateWithLifecycle()
    val isLiveMatchActive by viewModel.isLiveMatchActive.collectAsStateWithLifecycle()
    val coachAlert by viewModel.latestCoachAlert.collectAsStateWithLifecycle()
    val isMuted by viewModel.isVoiceMuted.collectAsStateWithLifecycle()
    val overlaySnap by viewModel.overlayHudSnapshot.collectAsStateWithLifecycle()
    val liveFinishedGame by viewModel.liveFinishedGame.collectAsStateWithLifecycle()
    val neuralMaiaSelection by viewModel.neuralMaiaSelection.collectAsStateWithLifecycle()
    val assistanceConcealed by viewModel.assistanceConcealed.collectAsStateWithLifecycle()
    val liveAnalysisPaused by viewModel.liveAnalysisPaused.collectAsStateWithLifecycle()
    val displayedPlayerWhite = (live.playerColorWhite ?: live.orientationWhite) != settings.reverseSideMode
    val liveOwnTurnVisible = settings.movesOnDemand || !settings.onlyCalculateOwnTurn ||
        live.detectedFen.split(' ').getOrNull(1) == if (displayedPlayerWhite) "w" else "b"
    // Stockfish/Maia start evaluating immediately; moveDisplayDelayMs holds visual reveal.
    // Initialize synchronously for each position: waiting until LaunchedEffect runs can
    // expose the previous position's hints for a frame on a newly detected board.
    var liveDelayPending by remember(live.detectedFen, live.demandSequence, settings.moveDisplayDelayMs, live.boardDetected, liveAnalysisPaused) {
        mutableStateOf(!liveAnalysisPaused && live.boardDetected && live.detectedFen.isNotBlank() && settings.moveDisplayDelayMs > 0)
    }
    LaunchedEffect(live.detectedFen, live.demandSequence, settings.moveDisplayDelayMs, live.boardDetected, liveAnalysisPaused) {
        if (liveDelayPending) {
            delay(settings.moveDisplayDelayMs.toLong())
            liveDelayPending = false
        }
    }
    val liveHintsVisible = !liveAnalysisPaused && !assistanceConcealed && liveOwnTurnVisible && !settings.onlySuggestPiece && !liveDelayPending
    var replayEvaluation by remember { mutableStateOf<com.example.chess.EngineEvaluation?>(null) }
    LaunchedEffect(live.detectedFen, live.demandSequence, liveAnalysisPaused, assistanceConcealed, live.boardDetected) {
        replayEvaluation = null
    }
    replayEvaluation?.let { snapshot ->
        if (snapshot.fen == live.detectedFen && liveHintsVisible && live.boardDetected) {
            FutureLineDialog(fen = live.detectedFen, evaluation = snapshot, futureCount = settings.liveFutureMoveCount,
                orientationWhite = live.orientationWhite, boardThemeId = settings.selectedBoardThemeId,
                customBoardFile = settings.customBoardFile, pieceStyleId = settings.selectedPieceStyleId,
                onDismiss = { replayEvaluation = null })
        }
    }
    val cs = MaterialTheme.colorScheme
    val theme = LocalAcasTheme.current
    val persona = viewModel.currentPersona()

    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val destroyedWebViews = remember { Collections.newSetFromMap(WeakHashMap<WebView, Boolean>()) }
    var isLiveSessionConnected by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var webViewGeneration by remember { mutableIntStateOf(0) }
    var rendererCrashed by remember { mutableStateOf(false) }
    var rendererDidCrash by remember { mutableStateOf(false) }
    var liteShieldEnabled by remember { mutableStateOf(false) }
    val liteShieldAtomic = remember { AtomicBoolean(false) }
    var showLiveEvalBar by remember { mutableStateOf(true) }
    var lastLoadedUrl by remember { mutableStateOf("") }
    var loadTrigger by remember { mutableIntStateOf(0) }
    var pageLoadError by remember { mutableStateOf<String?>(null) }
    var pageLoaded by remember { mutableStateOf(false) }
    var pageProgress by remember { mutableIntStateOf(0) }
    var pillOffsetX by remember { mutableFloatStateOf(16f) }
    var pillOffsetY by remember { mutableFloatStateOf(14f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var pillSize by remember { mutableStateOf(IntSize.Zero) }
    val webViewBgArgb = cs.surfaceContainerLowest.toArgb()

    var showLiveMenu by remember { mutableStateOf(false) }

    LaunchedEffect(liteShieldEnabled) {
        liteShieldAtomic.set(liteShieldEnabled)
    }

    // Automatically hide the bottom navigation dock while inside an active live match
    LaunchedEffect(isLiveSessionConnected) {
        viewModel.setLiveMatchActive(isLiveSessionConnected)
        if (!isLiveSessionConnected) {
            viewModel.disconnectLiveSession()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            viewModel.setLiveMatchActive(false)
            viewModel.disconnectLiveSession()
        }
    }

    BackHandler(enabled = isFullscreen) {
        viewModel.setFullscreen(false)
    }

    BackHandler(enabled = !isFullscreen && isLiveSessionConnected) {
        rendererCrashed = false
        pageLoaded = false
        lastLoadedUrl = ""
        isLiveSessionConnected = false
    }

    // Suspend live searches when the host is backgrounded or this tab leaves composition.
    // Manual pause is tracked separately so returning never overrides the user's choice.
    DisposableEffect(lifecycleOwner) {
        viewModel.setLiveHostActive(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.setLiveHostActive(false)
                    webViewRef?.let { wv -> runCatching { wv.onPause() } }
                }
                Lifecycle.Event.ON_RESUME -> {
                    webViewRef?.let { wv -> runCatching { wv.onResume() } }
                    viewModel.setLiveHostActive(true)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setLiveHostActive(false)
        }
    }

    // Proactively release WebView RAM cache under memory pressure before Android LMK kills renderer (code -1)
    DisposableEffect(context) {
        val memCallback = object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
                    mainHandler.post {
                        val wv = webViewRef
                        if (wv != null && wv !in destroyedWebViews) {
                            runCatching { wv.clearCache(false) }
                        }
                    }
                }
                if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
                    viewModel.onLowMemoryPressure()
                }
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {
                mainHandler.post {
                    val wv = webViewRef
                    if (wv != null && wv !in destroyedWebViews) {
                        runCatching { wv.clearCache(false) }
                    }
                }
                viewModel.onLowMemoryPressure()
            }
        }
        context.applicationContext.registerComponentCallbacks(memCallback)
        onDispose {
            runCatching { context.applicationContext.unregisterComponentCallbacks(memCallback) }
        }
    }

    LaunchedEffect(
        live.evaluation,
        live.detectedFen,
        live.orientationWhite,
        live.playerColorWhite,
        live.boardDetected,
        live.bookMoves,
        live.hangingMarkers,
        live.liveMoveFeedback,
        assistanceConcealed,
        liveAnalysisPaused,
        liveDelayPending,
        settings.ghostMode,
        settings.liveRenderExternal,
        settings.showSquareHeatmap,
        settings.showMaiaArrow,
        settings.showPremoveArrow,
        settings.showOpponentMoveGuess,
        settings.liveFutureMoveCount,
        settings.liveFutureMovesOnHover,
        settings.renderMoveAsSquare,
        settings.onlySuggestPiece,
        settings.movesOnDemand,
        live.demandSquare,
        settings.onlyCalculateOwnTurn,
        settings.reverseSideMode,
        settings.showHangingPieces,
        settings.showOpeningBookArrows,
        settings.bookArrowOpacity,
        settings.showMoveQualityBadges,
        settings.showArrowEvalLabels,
        settings.selectedArrowPaletteId,
        settings.selectedArrowStyleId,
        settings.arrowOpacity,
        settings.arrowThicknessScale,
        settings.maxPvArrows,
        settings.curvedKnightArrows,
        settings.showArrowRankBadges,
        rendererCrashed,
        pageLoaded,
        isLiveSessionConnected
    ) {
        if (!isLiveSessionConnected || rendererCrashed || !pageLoaded) return@LaunchedEffect
        val livePos = runCatching {
            com.example.chess.ChessBoardEngine.fromFen(live.detectedFen, com.example.chess.ChessVariant.STANDARD)
        }.getOrNull()
        val effectivePlayerColor = if (live.playerColorWhite ?: live.orientationWhite) {
            com.example.chess.PieceColor.WHITE
        } else {
            com.example.chess.PieceColor.BLACK
        }
        val displayPlayerColor = if (settings.reverseSideMode) effectivePlayerColor.opposite() else effectivePlayerColor
        val predictionsOnly = livePos != null && settings.onlyCalculateOwnTurn && !settings.movesOnDemand &&
            livePos.sideToMove != displayPlayerColor
        val filteredEval = if (predictionsOnly) {
            if (assistanceConcealed || liveAnalysisPaused || liveDelayPending) null
            else com.example.live.offTurnPredictions(live.evaluation, settings.showPremoveArrow, settings.showOpponentMoveGuess)
        } else if (livePos != null) {
            com.example.chess.HintFilters.filterForDisplay(
                evaluation = live.evaluation,
                sideToMove = livePos.sideToMove,
                playerColor = displayPlayerColor,
                onlyOwnTurn = settings.onlyCalculateOwnTurn && !settings.movesOnDemand,
                movesOnDemand = settings.movesOnDemand,
                selectedSquare = live.demandSquare,
                concealed = assistanceConcealed || liveAnalysisPaused,
                delayPending = liveDelayPending
            )
        } else {
            if (assistanceConcealed || liveAnalysisPaused || liveDelayPending) null else live.evaluation
        }
        val js = AcasWebBridgeScripts.buildRenderJsCall(
            evaluation = filteredEval,
            expectedFen = live.detectedFen,
            orientationWhite = live.orientationWhite,
            ghostMode = settings.ghostMode || assistanceConcealed || liveAnalysisPaused || !settings.liveRenderExternal,
            showHeatmap = settings.showSquareHeatmap,
            showMaiaArrow = settings.showMaiaArrow,
            showPremoveArrow = settings.showPremoveArrow,
            showOpponentMoveGuess = settings.showOpponentMoveGuess,
            futureMoveCount = settings.liveFutureMoveCount,
            futureMovesOnHover = settings.liveFutureMovesOnHover,
            renderMoveAsSquare = settings.renderMoveAsSquare,
            showArrowEvalLabels = settings.showArrowEvalLabels,
            arrowPaletteId = settings.selectedArrowPaletteId,
            arrowStyleId = settings.selectedArrowStyleId,
            arrowOpacity = settings.arrowOpacity,
            arrowThicknessScale = settings.arrowThicknessScale,
            maxPvArrows = settings.maxPvArrows,
            curvedKnightArrows = settings.curvedKnightArrows,
            showArrowRankBadges = settings.showArrowRankBadges,
            onlySuggestPiece = settings.onlySuggestPiece,
            bookMoves = if (settings.showOpeningBookArrows && !assistanceConcealed && !liveAnalysisPaused && !liveDelayPending &&
                (!settings.onlyCalculateOwnTurn || livePos?.sideToMove == displayPlayerColor)) live.bookMoves else emptyList(),
            bookArrowOpacity = settings.bookArrowOpacity,
            hangingMarkers = if (settings.showHangingPieces && !assistanceConcealed && !liveAnalysisPaused) live.hangingMarkers else emptyList(),
            liveMoveFeedback = if (settings.showMoveQualityBadges && !assistanceConcealed && !liveAnalysisPaused) live.liveMoveFeedback else null
        )
        val wv = webViewRef
        if (wv != null && wv !in destroyedWebViews && LiveOriginPolicy.isTrustedBridgeUrl(wv.url)) {
            runCatching { wv.evaluateJavascript(js, null) }
        }
    }

    // Single source of truth for URL loading when connected
    LaunchedEffect(isLiveSessionConnected, webViewRef, live.currentUrl, rendererCrashed, loadTrigger) {
        if (!isLiveSessionConnected || rendererCrashed) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (live.currentUrl != lastLoadedUrl) {
            if (lastLoadedUrl.isEmpty()) {
                delay(250L)
            }
            lastLoadedUrl = live.currentUrl
            pageLoaded = false
            pageLoadError = null
            runCatching { wv.loadUrl(live.currentUrl) }
        }
    }

    if (!isLiveSessionConnected) {
        LiveArenaLauncherCard(
            activeSite = live.activeSite,
            liteShieldEnabled = liteShieldEnabled,
            onSelectSite = { viewModel.selectLiveSite(it) },
            onToggleLiteShield = { liteShieldEnabled = it },
            onConnect = {
                rendererCrashed = false
                pageLoaded = false
                lastLoadedUrl = ""
                webViewGeneration++
                isLiveSessionConnected = true
            },
            onOpenOfflineBoard = {
                viewModel.setFullscreen(false)
                onOpenInStudio()
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .recompositionDebugger("LiveArena")
            .navigationBarsPadding()
            .then(
                if (isFullscreen) {
                    Modifier
                } else {
                    Modifier.padding(vertical = 4.dp)
                }
            ),
        verticalArrangement = Arrangement.spacedBy(if (isFullscreen) 0.dp else 4.dp)
    ) {
        // Compact, Uncluttered Live Match Header Strip (auto-hidden in Full-Screen Mode)
        if (!isFullscreen) {
            GlassCard(
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Clean Exit Match button on the left (returns to launcher & restores bottom navbar)
                    NeumorphicIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Exit Live Match",
                        tint = cs.error,
                        size = 42.dp,
                        onClick = {
                            viewModel.setFullscreen(false)
                            rendererCrashed = false
                            pageLoaded = false
                            lastLoadedUrl = ""
                            isLiveSessionConnected = false
                        },
                        modifier = Modifier.testTag("live_disconnect_button")
                    )

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LiveChessSite.entries.forEach { site ->
                            val selected = live.activeSite == site
                            NeumorphicPill(
                                label = site.displayName,
                                selected = selected,
                                onClick = {
                                    lastLoadedUrl = ""
                                    pageLoaded = false
                                    pageLoadError = null
                                    loadTrigger++
                                    if (rendererCrashed) {
                                        rendererCrashed = false
                                        webViewGeneration++
                                    }
                                    viewModel.selectLiveSite(site)
                                },
                                accent = cs.primary,
                                modifier = Modifier.testTag("live_site_chip_${site.id}")
                            )
                        }
                    }

                    NeumorphicIconButton(
                        icon = Icons.Filled.Fullscreen,
                        contentDescription = "Full Screen Live Board",
                        tint = cs.onSurface,
                        size = 42.dp,
                        onClick = { viewModel.setFullscreen(true) },
                        modifier = Modifier.testTag("live_fullscreen_button")
                    )

                    Box {
                        NeumorphicIconButton(
                            icon = Icons.Filled.MoreVert,
                            contentDescription = "Live Match Controls",
                            tint = cs.onSurface,
                            size = 42.dp,
                            onClick = { showLiveMenu = true },
                            modifier = Modifier.testTag("live_more_controls_button")
                        )

                        DropdownMenu(
                            expanded = showLiveMenu,
                            onDismissRequest = { showLiveMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (showLiveEvalBar) "Hide Live Eval Bar" else "Show Live Eval Bar") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.BarChart,
                                        contentDescription = null,
                                        tint = if (showLiveEvalBar) cs.primary else cs.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    showLiveEvalBar = !showLiveEvalBar
                                    showLiveMenu = false
                                },
                                modifier = Modifier.testTag("live_eval_bar_toggle")
                            )
                            DropdownMenuItem(
                                text = { Text(if (liteShieldEnabled) "Memory Shield: ON" else "Memory Shield: OFF") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Shield,
                                        contentDescription = null,
                                        tint = if (liteShieldEnabled) cs.primary else cs.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    liteShieldEnabled = !liteShieldEnabled
                                    showLiveMenu = false
                                    if (!rendererCrashed) {
                                        pageLoaded = false
                                        webViewRef?.reload()
                                    }
                                },
                                modifier = Modifier.testTag("live_memory_shield_toggle")
                            )
                            DropdownMenuItem(
                                text = { Text(if (overlaySnap.isRunning) "Stop ${locale.floatingHud}" else "Start ${locale.floatingHud}") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Layers,
                                        contentDescription = null,
                                        tint = if (overlaySnap.isRunning) cs.primary else cs.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    showLiveMenu = false
                                    if (overlaySnap.isRunning) {
                                        FloatingHudService.stop(context)
                                    } else if (Settings.canDrawOverlays(context)) {
                                        FloatingHudService.start(context)
                                    } else {
                                        val intent = Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                        context.startActivity(intent)
                                    }
                                },
                                modifier = Modifier.testTag("live_overlay_service_toggle")
                            )
                            if (neuralMaiaSelection.isSelected) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            when (settings.neuralMaiaRole) {
                                                NeuralMaiaRole.PRIMARY -> "Maia: Primary → Switch to Fusion"
                                                NeuralMaiaRole.FUSION -> "Maia: Fusion → Switch to Overlay"
                                                NeuralMaiaRole.OVERLAY -> "Maia: Overlay → Switch to Primary"
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Filled.Psychology, contentDescription = null) },
                                    onClick = {
                                        showLiveMenu = false
                                        val next = when (settings.neuralMaiaRole) {
                                            NeuralMaiaRole.PRIMARY -> NeuralMaiaRole.FUSION
                                            NeuralMaiaRole.FUSION -> NeuralMaiaRole.OVERLAY
                                            NeuralMaiaRole.OVERLAY -> NeuralMaiaRole.PRIMARY
                                        }
                                        viewModel.setNeuralMaiaRole(next)
                                    },
                                    modifier = Modifier.testTag("live_maia_role_toggle")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (settings.evalBarSource == EvalBarSource.MAIA_WIN_PROB)
                                                "Eval bar: Maia % → Switch to Stockfish"
                                            else
                                                "Eval bar: Stockfish → Switch to Maia %",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Filled.BarChart, contentDescription = null) },
                                    onClick = {
                                        showLiveMenu = false
                                        val next = if (settings.evalBarSource == EvalBarSource.MAIA_WIN_PROB)
                                            EvalBarSource.STOCKFISH else EvalBarSource.MAIA_WIN_PROB
                                        viewModel.setEvalBarSource(next)
                                    },
                                    modifier = Modifier.testTag("live_eval_bar_source_toggle")
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Replay future moves") },
                                enabled = liveHintsVisible && live.boardDetected && settings.liveFutureMoveCount > 0 &&
                                    live.evaluation?.fen == live.detectedFen && live.evaluation?.pvLines?.any { it.movesUci.size > 1 } == true,
                                onClick = { replayEvaluation = live.evaluation; showLiveMenu = false },
                                modifier = Modifier.testTag("live_future_replay")
                            )
                            DropdownMenuItem(
                                text = { Text(if (liveAnalysisPaused) "Resume live analysis" else "Pause live analysis") },
                                leadingIcon = { Icon(Icons.Filled.PowerSettingsNew, contentDescription = null) },
                                onClick = {
                                    showLiveMenu = false
                                    viewModel.setLiveAnalysisPaused(!liveAnalysisPaused)
                                },
                                modifier = Modifier.testTag("live_analysis_pause_toggle")
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (assistanceConcealed) "Reveal Hints (Concealed)" else "Conceal Hints",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        if (assistanceConcealed) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showLiveMenu = false
                                    viewModel.toggleConcealAssistance()
                                },
                                modifier = Modifier.testTag("live_conceal_toggle")
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (settings.onlySuggestPiece) "Hints: Piece Only → Full Arrow"
                                        else "Hints: Full Arrow → Piece Only",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = { Icon(Icons.Filled.Visibility, contentDescription = null) },
                                onClick = {
                                    showLiveMenu = false
                                    viewModel.setOnlySuggestPiece(!settings.onlySuggestPiece)
                                },
                                modifier = Modifier.testTag("live_piece_only_toggle")
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (settings.showHangingPieces) "Hide Hanging Piece Badges"
                                        else "Show Hanging Piece Badges",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = { Icon(Icons.Filled.BarChart, contentDescription = null) },
                                onClick = {
                                    showLiveMenu = false
                                    viewModel.setShowHangingPieces(!settings.showHangingPieces)
                                },
                                modifier = Modifier.testTag("live_hanging_toggle")
                            )
                            if (live.liveOpeningLabel.isNotBlank()) {
                                DropdownMenuItem(
                                    text = { Text(live.liveOpeningLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    enabled = false,
                                    onClick = {}
                                )
                            }
                            if (!live.maiaStatusLine.isNullOrBlank()) {
                                DropdownMenuItem(
                                    text = { Text("Retry Neural Maia", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.Refresh,
                                            contentDescription = null,
                                            tint = theme.danger
                                        )
                                    },
                                    onClick = {
                                        showLiveMenu = false
                                        viewModel.retryNeuralMaia()
                                    },
                                    modifier = Modifier.testTag("live_maia_retry")
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Reload ${live.activeSite.displayName}") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Refresh,
                                        contentDescription = null,
                                        tint = cs.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    showLiveMenu = false
                                    if (rendererCrashed) {
                                        rendererCrashed = false
                                        lastLoadedUrl = ""
                                        webViewGeneration++
                                    } else {
                                        pageLoaded = false
                                        webViewRef?.reload()
                                    }
                                },
                                modifier = Modifier.testTag("live_webview_reload")
                            )
                        }
                    }
                }

                if (pageProgress in 1..99 && !rendererCrashed) {
                    LinearProgressIndicator(
                        progress = { pageProgress / 100f },
                        color = cs.primary,
                        trackColor = cs.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                    )
                }
            }
        }

        // WebView Viewport + Responsive Live Eval Bar
        // On compact phones (<600dp wide), render a slim top HorizontalEvalBar so the live board
        // receives 100% of the physical screen width (matching a normal mobile browser).
        // On wider/landscape screens, place VerticalEvalBar beside the board.
        val isCompactPortraitViewport = LocalConfiguration.current.screenWidthDp < 600
        val viewportContent: @Composable () -> Unit = {
            val useMaiaBar = neuralMaiaSelection.isSelected && settings.evalBarSource == EvalBarSource.MAIA_WIN_PROB
            val liveMaiaWin = if (useMaiaBar && live.evaluation?.fen == live.detectedFen) live.evaluation?.maiaWinProbWhite else null
            val isFreshEvalForBar = if (useMaiaBar) liveMaiaWin != null else (live.barEvaluation != null && live.barEvaluation?.fen == live.detectedFen)
            val barScoreCp = if (isFreshEvalForBar) (live.barEvaluation?.scoreCpWhite ?: 0) else 0
            val barMateIn = if (isFreshEvalForBar) live.barEvaluation?.mateIn else null
            val barVisible = showLiveEvalBar && !rendererCrashed
            Column(modifier = Modifier.fillMaxSize()) {
                if (barVisible && isCompactPortraitViewport && !isFullscreen) {
                    HorizontalEvalBar(
                        scoreCpWhite = barScoreCp,
                        mateIn = barMateIn,
                        isEvalFresh = live.boardDetected && isFreshEvalForBar,
                        maxPawnsScale = settings.engineBoardTweaks.evalBarMaxPawns,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .padding(horizontal = 8.dp),
                        winProbWhite = liveMaiaWin
                    )
                    Spacer(Modifier.height(3.dp))
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (barVisible && (!isCompactPortraitViewport || isFullscreen)) {
                        VerticalEvalBar(
                            scoreCpWhite = barScoreCp,
                            mateIn = barMateIn,
                            orientationWhite = live.orientationWhite,
                            isLiveActive = live.boardDetected && isFreshEvalForBar,
                            maxPawnsScale = settings.engineBoardTweaks.evalBarMaxPawns,
                            modifier = Modifier.padding(end = 3.dp, top = 2.dp, bottom = 2.dp),
                            winProbWhite = liveMaiaWin
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onSizeChanged { viewportSize = it }
                    ) {
                if (rendererCrashed) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        GlassCard(
                            cornerRadius = 24.dp,
                            contentPadding = PaddingValues(20.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = "Crash Shield Active",
                                    tint = theme.tertiary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Text(
                                    text = "WebView Renderer Shielded",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = theme.textPrimary
                                )
                            }
                            Text(
                                text = if (rendererDidCrash) "The browser renderer for ${live.activeSite.displayName} crashed. Reload to try again."
                                    else "The browser renderer for ${live.activeSite.displayName} was stopped by Android, possibly due to memory pressure. Reload to try again.",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.textSecondary
                            )
                            NeumorphicButton(
                                onClick = {
                                    rendererCrashed = false
                                    pageLoaded = false
                                    lastLoadedUrl = ""
                                    liteShieldEnabled = true
                                    webViewGeneration++
                                },
                                isPrimary = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("webview_recover_reload")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = theme.onAccent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Reload ${live.activeSite.displayName}", color = theme.onAccent, fontWeight = FontWeight.Bold)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                NeumorphicButton(
                                    onClick = {
                                        rendererCrashed = false
                                        pageLoaded = false
                                        lastLoadedUrl = ""
                                        viewModel.selectLiveSite(LiveChessSite.LICHESS)
                                        webViewGeneration++
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Try Lichess", style = MaterialTheme.typography.labelMedium, color = theme.secondary)
                                }
                                NeumorphicButton(
                                    onClick = {
                                        viewModel.setFullscreen(false)
                                        viewModel.syncLiveBoardToStudio()
                                        onOpenInStudio()
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.GridView, contentDescription = null, tint = theme.accentBright, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Offline Board", style = MaterialTheme.typography.labelMedium, color = theme.accentBright)
                                }
                            }
                        }
                    }
                } else {
                    key(webViewGeneration) {
                        AndroidView(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("live_arena_webview"),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    setBackgroundColor(webViewBgArgb)
                                    // Keep renderer IMPORTANT while visible, but waive when covered so LMKD
                                    // targets the background WebView rather than killing the entire app process.
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
                                    }
                                    runCatching {
                                        val cm = CookieManager.getInstance()
                                        cm.setAcceptCookie(true)
                                        cm.setAcceptThirdPartyCookies(this, true)
                                    }
                                    this.settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        databaseEnabled = true
                                        setGeolocationEnabled(false)
                                        useWideViewPort = true
                                        loadWithOverviewMode = false
                                        mediaPlaybackRequiresUserGesture = false
                                        allowFileAccess = false
                                        allowContentAccess = false
                                        setSupportZoom(false)
                                        builtInZoomControls = false
                                        displayZoomControls = false
                                        setSupportMultipleWindows(false)
                                        javaScriptCanOpenWindowsAutomatically = false
                                        cacheMode = WebSettings.LOAD_DEFAULT
                                        // All 8 supported chess sites are HTTPS and network_security_config
                                        // already forbids non-loopback cleartext traffic.
                                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                        userAgentString = userAgentString.replace("; wv", "")
                                    }

                                    // Prefer AndroidX WebViewCompat.addWebMessageListener over addJavascriptInterface:
                                    // enforces per-origin allowlist rules natively in Chromium and verifies isMainFrame
                                    // so third-party ad/widget iframes cannot reach native callbacks or exploit webView.url TOCTOU.
                                    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                                        WebViewCompat.addWebMessageListener(
                                            this,
                                            "AcasCommLinkChannel",
                                            LiveOriginPolicy.ALLOWED_WEB_MESSAGE_ORIGIN_RULES
                                        ) { msgView, message, sourceOrigin, isMainFrame, _ ->
                                            if (!isMainFrame || msgView in destroyedWebViews) return@addWebMessageListener
                                            if (!LiveOriginPolicy.isTrustedBridgeUrl(sourceOrigin.toString())) return@addWebMessageListener
                                            val raw = message.data ?: return@addWebMessageListener
                                            if (raw.length > 210_000) return@addWebMessageListener
                                            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return@addWebMessageListener
                                            when (obj.optString("type")) {
                                                "boardState" -> {
                                                    val fen = obj.optString("fen")
                                                    val orient = obj.optString("orientation")
                                                    val host = obj.optString("host")
                                                    if (fen.length <= 256 && orient.length <= 8 && host.length <= 256) {
                                                        viewModel.onWebViewBoardState(fen, orient, host)
                                                    }
                                                }
                                                "boardStatus" -> {
                                                    val detected = obj.optBoolean("detected", false)
                                                    val host = obj.optString("host")
                                                    val orient = obj.optString("orientation")
                                                    if (host.length <= 256 && orient.length <= 8) {
                                                        viewModel.onWebViewBoardStatus(detected, host, orient)
                                                    }
                                                }
                                                "gameFinished" -> {
                                                    val payload = obj.optString("payload")
                                                    if (payload.isNotEmpty() && payload.length <= 200_000) {
                                                        viewModel.onWebViewGameFinished(payload)
                                                    }
                                                }
                                                "boardPress" -> {
                                                    val square = obj.optString("square")
                                                    val fen = obj.optString("fen")
                                                    if (square.length == 2 && fen.length <= 256) viewModel.onWebViewBoardPress(square, fen)
                                                }
                                                "playerColor" -> {
                                                    val color = obj.optString("color")
                                                    if (color.length <= 8) {
                                                        viewModel.onWebViewPlayerColor(color)
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        addJavascriptInterface(
                                            AcasCommLinkJsBridge(
                                                mainHandler = mainHandler,
                                                isTrustedOrigin = {
                                                    this@apply !in destroyedWebViews &&
                                                        LiveOriginPolicy.isTrustedBridgeUrl(this@apply.url)
                                                },
                                                onState = { fen, orient, host ->
                                                    viewModel.onWebViewBoardState(fen, orient, host)
                                                },
                                                onStatus = { detected, host, orient ->
                                                    viewModel.onWebViewBoardStatus(detected, host, orient)
                                                },
                                                onFinished = { payload ->
                                                    viewModel.onWebViewGameFinished(payload)
                                                },
                                                onPlayerColorDetected = { color ->
                                                    viewModel.onWebViewPlayerColor(color)
                                                },
                                                onPress = { square, fen -> viewModel.onWebViewBoardPress(square, fen) }
                                            ),
                                            "AcasCommLink"
                                        )
                                    }

                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            pageProgress = newProgress
                                        }
                                    }

                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val target = request?.url?.toString()
                                            return !LiveOriginPolicy.isAllowedNavigationUrl(target)
                                        }

                                        override fun shouldInterceptRequest(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): WebResourceResponse? {
                                            val reqUrl = request?.url?.toString() ?: return null
                                            if (isBlockedHeavyAsset(reqUrl, liteShieldAtomic.get())) {
                                                return blockedEmptyResponse(reqUrl)
                                            }
                                            return super.shouldInterceptRequest(view, request)
                                        }

                                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                            super.onPageStarted(view, url, favicon)
                                            pageLoadError = null
                                            val candidate = url ?: view?.url
                                            if (LiveOriginPolicy.isTrustedBridgeUrl(candidate)) {
                                                runCatching {
                                                    view?.evaluateJavascript(AcasWebBridgeScripts.RENDERER_STABILITY_SHIM, null)
                                                }
                                            }
                                        }

                                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                                            super.onPageCommitVisible(view, url)
                                            val candidate = url ?: view?.url
                                            if (LiveOriginPolicy.isTrustedBridgeUrl(candidate)) {
                                                runCatching {
                                                    view?.evaluateJavascript(AcasWebBridgeScripts.RENDERER_STABILITY_SHIM, null)
                                                }
                                            }
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            pageLoaded = true
                                            val candidate = url ?: view?.url
                                            if (LiveOriginPolicy.isTrustedBridgeUrl(candidate)) {
                                                viewModel.onWebViewUrlChanged(candidate)
                                                runCatching {
                                                    view?.evaluateJavascript(AcasWebBridgeScripts.RENDERER_STABILITY_SHIM, null)
                                                    view?.evaluateJavascript(AcasWebBridgeScripts.effectiveInjectionScript(), null)
                                                }
                                            }
                                        }

                                        override fun doUpdateVisitedHistory(
                                            view: WebView?,
                                            url: String?,
                                            isReload: Boolean
                                        ) {
                                            super.doUpdateVisitedHistory(view, url, isReload)
                                            val candidate = url ?: view?.url
                                            if (LiveOriginPolicy.isTrustedBridgeUrl(candidate)) {
                                                val gameChanged = viewModel.onWebViewUrlChanged(candidate)
                                                runCatching {
                                                    view?.evaluateJavascript(AcasWebBridgeScripts.RENDERER_STABILITY_SHIM, null)
                                                    if (gameChanged) view?.evaluateJavascript(AcasWebBridgeScripts.effectiveInjectionScript(), null)
                                                }
                                            }
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?
                                        ) {
                                            super.onReceivedError(view, request, error)
                                            if (request?.isForMainFrame != true) return
                                            val desc = error?.description?.toString()?.takeIf { it.isNotBlank() }
                                            val host = request.url?.host ?: "chess site"
                                            pageLoadError = desc?.let { "Could not load $host: $it" }
                                                ?: "Could not load $host. Check your connection and retry."
                                            pageLoaded = true
                                        }

                                        override fun onReceivedHttpError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            errorResponse: WebResourceResponse?
                                        ) {
                                            super.onReceivedHttpError(view, request, errorResponse)
                                            if (request?.isForMainFrame != true) return
                                            val status = errorResponse?.statusCode ?: return
                                            if (status >= 400) {
                                                val host = request.url?.host ?: "site"
                                                pageLoadError = "$host returned HTTP $status. Reload or tap the site tab."
                                            }
                                        }

                                        override fun onReceivedSslError(
                                            view: WebView?,
                                            handler: SslErrorHandler?,
                                            error: SslError?
                                        ) {
                                            handler?.cancel()
                                            pageLoadError = "Secure (TLS) connection failed. Check device date/time or network."
                                            pageLoaded = true
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?
                                        ): Boolean {
                                            // Detach and destroy synchronously on the UI thread (required by
                                            // Android WebView) and record it so AndroidView.onRelease never
                                            // invokes pause/clearCache/destroy a second time on a dead renderer.
                                            if (view != null && destroyedWebViews.add(view)) {
                                                if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                                                    runCatching { WebViewCompat.removeWebMessageListener(view, "AcasCommLinkChannel") }
                                                }
                                                runCatching { view.removeJavascriptInterface("AcasCommLink") }
                                                runCatching { (view.parent as? ViewGroup)?.removeView(view) }
                                                runCatching { view.destroy() }
                                            }
                                            if (webViewRef == view) webViewRef = null
                                            pageLoaded = false
                                            pageLoadError = null
                                            lastLoadedUrl = ""
                                            // Never auto-reload in a loop; show a recovery card instead.
                                            rendererDidCrash = detail?.didCrash() == true
                                            rendererCrashed = true
                                            return true
                                        }
                                    }

                                    webViewRef = this
                                }
                            },
                            onRelease = { wv ->
                                if (destroyedWebViews.add(wv)) {
                                    runCatching { wv.onPause() }
                                    runCatching { wv.stopLoading() }
                                    runCatching { wv.clearCache(false) }
                                    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                                        runCatching { WebViewCompat.removeWebMessageListener(wv, "AcasCommLinkChannel") }
                                    }
                                    runCatching { wv.removeJavascriptInterface("AcasCommLink") }
                                    runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
                                    runCatching { wv.removeAllViews() }
                                    runCatching { wv.destroy() }
                                }
                                if (webViewRef == wv) {
                                    webViewRef = null
                                }
                                lastLoadedUrl = ""
                            }
                        )
                    }

                    val loadErr = pageLoadError
                    if (loadErr != null && !rendererCrashed) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = cs.errorContainer.copy(alpha = 0.96f),
                            border = BorderStroke(1.dp, cs.error.copy(alpha = 0.45f)),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("webview_load_error_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = loadErr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onErrorContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                FilledTonalButton(
                                    onClick = {
                                        pageLoadError = null
                                        pageLoaded = false
                                        val wv = webViewRef
                                        if (wv != null && wv !in destroyedWebViews) {
                                            runCatching { wv.reload() }
                                        } else {
                                            lastLoadedUrl = ""
                                            loadTrigger++
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("Reload", style = MaterialTheme.typography.labelSmall)
                                }
                                IconButton(
                                    onClick = { pageLoadError = null },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Dismiss error",
                                        tint = cs.onErrorContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Draggable Modern M3 Floating Tactical Pill (strictly verified against fresh FEN)
                    val isFreshLiveEval = liveHintsVisible && live.evaluation != null && live.evaluation?.fen == live.detectedFen
                    val liveEvalObj = if (isFreshLiveEval) live.evaluation else null
                    val liveBarObj = live.barEvaluation?.takeIf { it.fen == live.detectedFen }
                    val topPv = liveEvalObj?.pvLines?.firstOrNull()
                    val isPillMaiaPrimary = liveEvalObj?.isMaiaPrimary == true
                    val pillMaiaWin = liveEvalObj?.maiaWinProbWhite?.let { formatMaiaWinProb(it) }
                    val pillGhostScore = when {
                        settings.evalBarSource == EvalBarSource.MAIA_WIN_PROB && pillMaiaWin != null -> pillMaiaWin
                        liveBarObj != null -> liveBarObj.pvLines.firstOrNull()?.formattedScore ?: "+0.00"
                        isPillMaiaPrimary -> pillMaiaWin ?: "—"
                        else -> topPv?.formattedScore ?: "+0.00"
                    }
                    val livePremoveSan = if (isFreshLiveEval && settings.showPremoveArrow) liveEvalObj?.premoveSan else null
                    val currentViewportSize by rememberUpdatedState(viewportSize)
                    val currentPillSize by rememberUpdatedState(pillSize)
                    LaunchedEffect(viewportSize, pillSize) {
                        if (viewportSize.width > 0 && viewportSize.height > 0 && pillSize.width > 0 && pillSize.height > 0) {
                            val maxX = (viewportSize.width - pillSize.width).coerceAtLeast(0).toFloat()
                            val maxY = (viewportSize.height - pillSize.height).coerceAtLeast(0).toFloat()
                            pillOffsetX = pillOffsetX.coerceIn(0f, maxX)
                            pillOffsetY = pillOffsetY.coerceIn(0f, maxY)
                        }
                    }
                    // Show draggable floating tactical pill in Fullscreen Mode (when the bottom HUD card
                    // is hidden) so it does not cover Chess.com/Lichess top-left navigation menus otherwise.
                    if (isFullscreen) {
                    Surface(
                        shape = CircleShape,
                        color = cs.surfaceContainerHigh.copy(alpha = if (settings.ghostMode) 0.55f else 0.94f),
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.85f)),
                        shadowElevation = 3.dp,
                        modifier = Modifier
                            .offset { IntOffset(pillOffsetX.roundToInt(), pillOffsetY.roundToInt()) }
                            .onSizeChanged { pillSize = it }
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
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val vp = currentViewportSize
                                    val ps = currentPillSize
                                    val maxX = (vp.width - ps.width).coerceAtLeast(0).toFloat()
                                    val maxY = (vp.height - ps.height).coerceAtLeast(0).toFloat()
                                    pillOffsetX = (pillOffsetX + dragAmount.x).coerceIn(0f, maxX)
                                    pillOffsetY = (pillOffsetY + dragAmount.y).coerceIn(0f, maxY)
                                }
                            }
                            .testTag("live_floating_hud_pill")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            assistanceConcealed -> cs.outline
                                            live.boardDetected && isFreshLiveEval -> cs.primary
                                            else -> cs.tertiary
                                        }
                                    )
                            )
                            Text(
                                text = when {
                                    liveAnalysisPaused -> "Analysis paused"
                                    assistanceConcealed -> "Concealed"
                                    !live.boardDetected -> "Waiting for board..."
                                    settings.onlySuggestPiece -> "Piece-only hints"
                                    !liveOwnTurnVisible -> "Hints paused"
                                    liveDelayPending -> "Delaying hints..."
                                    live.isEvaluating || !isFreshLiveEval -> "Analyzing..."
                                    settings.ghostMode -> "${locale.ghostMode} • $pillGhostScore"
                                    isPillMaiaPrimary -> "Maia • ${topPv?.movesSan?.firstOrNull() ?: "—"} (${topPv?.formattedScore ?: "—"})"
                                    liveEvalObj?.isFusionBlended == true -> "Fusion • ${topPv?.movesSan?.firstOrNull() ?: "—"} (${topPv?.formattedScore ?: "—"})"
                                    topPv != null -> "${topPv.formattedScore} • ${topPv.movesSan.firstOrNull() ?: "—"}"
                                    !liveEvalObj?.maiaPredictionSan.isNullOrBlank() ->
                                        "Maia • ${liveEvalObj?.maiaPredictionSan} (${formatMaiaBadge(liveEvalObj?.maiaConfidence ?: 0f)})"
                                    !live.maiaStatusLine.isNullOrBlank() -> "Maia unavailable"
                                    else -> "+0.00 • —"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface
                            )
                            if (!assistanceConcealed && settings.showMoveQualityBadges) {
                                live.liveMoveFeedback?.let { fb ->
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(fb.quality.colorHex).copy(alpha = 0.22f),
                                        border = BorderStroke(0.7.dp, Color(fb.quality.colorHex).copy(alpha = 0.75f))
                                    ) {
                                        Text(
                                            text = "${fb.moveSan} ${fb.quality.badge}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = cs.onSurface,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            if (!assistanceConcealed && !settings.ghostMode && !livePremoveSan.isNullOrBlank()) {
                                Surface(
                                    shape = CircleShape,
                                    color = theme.premoveContainer,
                                    border = BorderStroke(0.7.dp, theme.premoveAccent.copy(alpha = 0.70f))
                                ) {
                                    Text(
                                        text = "⚡ $livePremoveSan",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = theme.onPremoveContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                    }

                    // Exit Fullscreen Floating Glass Button when in Fullscreen Mode
                    if (isFullscreen) {
                        NeumorphicIconButton(
                            icon = Icons.Filled.FullscreenExit,
                            contentDescription = "Exit Full Screen",
                            tint = theme.textPrimary,
                            size = 48.dp,
                            onClick = { viewModel.setFullscreen(false) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                                .testTag("live_exit_fullscreen_button")
                        )
                    }
                }
                }
            }
            }
        }

        // Single stable edge-to-edge Box prevents WebView destruction/reload when toggling Fullscreen Mode
        // and gives the chess site the full physical screen width (no side borders/gutters).
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(cs.surfaceContainerLowest)
        ) {
            viewportContent()
        }

        // Passive Post-Game Review Banner — appears ONLY after a live match finishes
        AnimatedVisibility(visible = liveFinishedGame != null && !isFullscreen) {
            val finished = liveFinishedGame
            if (finished != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .testTag("live_post_game_review_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Insights,
                            contentDescription = "Game Finished",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Game Finished (${finished.result})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${finished.movesSan.size} plies captured • Ready for Game Review",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                viewModel.openLiveFinishedGameInReview()
                                onOpenInStudio()
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("live_review_finished_game_button")
                        ) {
                            Text("Review", style = MaterialTheme.typography.labelLarge)
                        }
                        IconButton(
                            onClick = { viewModel.dismissLiveFinishedGameBanner() },
                            modifier = Modifier.testTag("live_dismiss_review_banner")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Dismiss post-game review",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }
        }

        if (!isFullscreen) {

            // Collapsible Smoked Glass Tactical HUD & LFM3 Coach Drawer
            GlassCard(
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val isFresh = liveHintsVisible && live.evaluation != null && live.evaluation?.fen == live.detectedFen
                        val isMaiaPrimary = isFresh && live.evaluation?.isMaiaPrimary == true
                        val isFusion = isFresh && live.evaluation?.isFusionBlended == true
                        val hasEngineLine = isFresh && (live.evaluation?.depth ?: 0) > 0
                        val top = if (hasEngineLine) live.evaluation?.pvLines?.firstOrNull() else null
                        val maiaWinText = if (isFresh) live.evaluation?.maiaWinProbWhite?.let { formatMaiaWinProb(it) } else null
                        val hudBarScore = live.barEvaluation?.takeIf { it.fen == live.detectedFen }?.pvLines?.firstOrNull()?.formattedScore
                        val hudGhostScore = when {
                            settings.evalBarSource == EvalBarSource.MAIA_WIN_PROB && maiaWinText != null -> maiaWinText
                            hudBarScore != null -> hudBarScore
                            isMaiaPrimary -> maiaWinText ?: "—"
                            else -> top?.formattedScore ?: "+0.00"
                        }
                        Text(
                            text = when {
                                liveAnalysisPaused -> "Live analysis paused"
                                !live.boardDetected -> "Ad-Shielded • ${live.activeSite.displayName}"
                                assistanceConcealed -> "Assistance concealed"
                                settings.onlySuggestPiece -> "Piece-only hints"
                                !liveOwnTurnVisible -> "Hints paused"
                                liveDelayPending -> "Delaying hints..."
                                settings.ghostMode -> "${locale.ghostMode} • $hudGhostScore"
                                isMaiaPrimary -> "Maia: ${top?.movesSan?.firstOrNull() ?: "—"} (${top?.formattedScore ?: "—"})"
                                isFusion -> "Fusion: ${top?.movesSan?.firstOrNull() ?: "—"} (${top?.formattedScore ?: "—"})"
                                hasEngineLine -> "${locale.bestMove}: ${top?.movesSan?.firstOrNull() ?: "—"} (${top?.formattedScore ?: "+0.00"})"
                                isFresh && !live.evaluation?.maiaPredictionSan.isNullOrBlank() ->
                                    "Maia: ${live.evaluation?.maiaPredictionSan} (${formatMaiaBadge(live.evaluation?.maiaConfidence ?: 0f)})"
                                !live.isEvaluating && !live.maiaStatusLine.isNullOrBlank() -> "Neural Maia unavailable"
                                else -> "Syncing live position..."
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (live.boardDetected && isFresh) theme.accentBright else theme.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val overlayMaiaSan = if (isFresh && !isMaiaPrimary && settings.showMaiaArrow) {
                            live.evaluation?.maiaPredictionSan
                        } else null
                        val maiaLabel = if (!overlayMaiaSan.isNullOrBlank()) {
                            val prefix = if (live.evaluation?.maiaPredictsCurrent == true) "Maia" else "Maia opp"
                            "$prefix: $overlayMaiaSan (${formatMaiaBadge(live.evaluation?.maiaConfidence ?: 0f)})"
                        } else null
                        val oppSan = if (isFresh && settings.showOpponentMoveGuess) live.evaluation?.opponentReplySan else null
                        val premoveSan = if (isFresh && settings.showPremoveArrow) live.evaluation?.premoveSan else null
                        val premoveSafeTag = if (live.evaluation?.premoveIsSafe == true) "Safe" else "Spec"
                        val secondaryReply = maiaLabel ?: oppSan?.let { "Opp: $it" }
                        val showingMaiaError = premoveSan.isNullOrBlank() && secondaryReply.isNullOrBlank() &&
                            !live.maiaStatusLine.isNullOrBlank()
                        Text(
                            text = when {
                                assistanceConcealed || settings.onlySuggestPiece || !liveOwnTurnVisible || liveDelayPending ->
                                    "${persona.name} (${persona.titleBadge})"
                                settings.ghostMode ->
                                    "Audio alerts only  •  ${persona.name} (${persona.titleBadge})"
                                !premoveSan.isNullOrBlank() && !secondaryReply.isNullOrBlank() ->
                                    "$secondaryReply  •  ⚡ Premove: $premoveSan ($premoveSafeTag)"
                                !premoveSan.isNullOrBlank() ->
                                    "⚡ Premove: $premoveSan ($premoveSafeTag)  •  ${persona.name}"
                                !secondaryReply.isNullOrBlank() ->
                                    "$secondaryReply  •  ${persona.name} (${persona.titleBadge})"
                                showingMaiaError ->
                                    "Neural Maia unavailable — retry in menu"
                                isMaiaPrimary && maiaWinText != null ->
                                    "$maiaWinText  •  ${neuralMaiaSelection.label}"
                                else ->
                                    "${persona.name} (${persona.titleBadge} ${persona.rating})"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                settings.ghostMode -> theme.textSecondary
                                !premoveSan.isNullOrBlank() -> theme.premoveAccent
                                showingMaiaError -> theme.danger
                                else -> theme.textSecondary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    NeumorphicIconButton(
                        icon = if (settings.ghostMode) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = locale.ghostMode,
                        active = settings.ghostMode,
                        activeAccent = theme.tertiary,
                        tint = theme.textSecondary,
                        size = 48.dp,
                        onClick = { viewModel.toggleGhostMode() },
                        modifier = Modifier.testTag("live_ghost_mode_button")
                    )

                    NeumorphicIconButton(
                        icon = Icons.Filled.RecordVoiceOver,
                        contentDescription = "Speak Coach Alert",
                        tint = theme.accentBright,
                        size = 48.dp,
                        onClick = { viewModel.triggerCoachAlert(forceSpeak = true) },
                        modifier = Modifier.testTag("live_speak_coach_button")
                    )

                    NeumorphicIconButton(
                        icon = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Mute Voice",
                        active = isMuted,
                        activeAccent = theme.danger,
                        tint = theme.textSecondary,
                        size = 48.dp,
                        onClick = { viewModel.toggleVoiceMute() }
                    )

                    NeumorphicIconButton(
                        icon = if (live.isHudExpanded) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                        contentDescription = "Toggle HUD",
                        tint = theme.textPrimary,
                        size = 48.dp,
                        onClick = { viewModel.setLiveHudExpanded(!live.isHudExpanded) },
                        modifier = Modifier.testTag("live_hud_collapse_button")
                    )
                }

                AnimatedVisibility(visible = live.isHudExpanded) {
                    val drawerUseMaiaBar = neuralMaiaSelection.isSelected && settings.evalBarSource == EvalBarSource.MAIA_WIN_PROB
                    val drawerMaiaWin = if (drawerUseMaiaBar && live.evaluation?.fen == live.detectedFen) {
                        live.evaluation?.maiaWinProbWhite
                    } else null
                    val drawerEval = live.barEvaluation?.takeIf { it.fen == live.detectedFen }
                    val isFreshDrawerEval = if (drawerUseMaiaBar) drawerMaiaWin != null else drawerEval != null
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HorizontalEvalBar(
                            scoreCpWhite = drawerEval?.scoreCpWhite ?: 0,
                            mateIn = drawerEval?.mateIn,
                            isEvalFresh = isFreshDrawerEval,
                            maxPawnsScale = settings.engineBoardTweaks.evalBarMaxPawns,
                            winProbWhite = drawerMaiaWin
                        )

                        NeumorphicWell(
                            cornerRadius = 16.dp,
                            contentPadding = PaddingValues(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Image(
                                    painter = painterResource(id = persona.avatarRes),
                                    contentDescription = persona.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, cs.outlineVariant, RoundedCornerShape(8.dp))
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = if (liveHintsVisible) coachAlert else "Hints hidden",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                NeumorphicPill(
                                    label = "Studio",
                                    selected = false,
                                    leadingIcon = Icons.Filled.OpenInNew,
                                    accent = theme.secondary,
                                    onClick = {
                                        viewModel.syncLiveBoardToStudio()
                                        onOpenInStudio()
                                    },
                                    modifier = Modifier.testTag("live_open_in_studio_button")
                                )
                            }
                        }
                    }
                }
            }
        }
        // Keep the tactical HUD drawer clear of the floating dock — same
        // reservation contract as the other screens (FloatingDockReservedHeight).
        if (!isFullscreen && !isLiveMatchActive) {
            Spacer(Modifier.floatingDockBottomClearance(8.dp))
        }
    }
}
