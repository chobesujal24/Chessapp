package com.example.viewmodel

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.chess.BotTimeControl
import com.example.chess.CapturedDelta
import com.example.chess.ChessBoardEngine
import com.example.chess.FenValidation
import com.example.chess.BoardTacticalAnalyzer
import com.example.chess.BookMoveEntry
import com.example.chess.ConcealTrigger
import com.example.chess.FusionBlender
import com.example.chess.FusionAlphaOptions
import com.example.chess.FusionMoveFeatures
import com.example.chess.FusionMoveFeaturesCalc
import com.example.chess.HangingPieceMarker
import com.example.chess.HintFilters
import com.example.chess.LiveMoveFeedback
import com.example.chess.PolyglotOpeningBook
import com.example.coach.CoachIntelligence
import com.example.chess.ChessBotProfile
import com.example.chess.ChessBotRoster
import com.example.chess.ChessMove
import com.example.chess.ChessPosition
import com.example.chess.ChessSoundEngine
import com.example.chess.ChessSoundEvent
import com.example.chess.ChessVariant
import com.example.chess.CoachPayload
import com.example.chess.EngineEvaluation
import com.example.chess.EngineKind
import com.example.chess.EngineProfile
import com.example.chess.EvalBarSource
import com.example.chess.formatMaiaWinProb
import com.example.chess.GameReviewAnalyzer
import com.example.chess.GameReviewSpeedPreset
import com.example.chess.GameReviewSubMode
import com.example.chess.GameReviewUiState
import com.example.chess.ReviewedMove
import com.example.chess.GameStatus
import com.example.chess.GameTermination
import com.example.chess.MatchSelectionGuards
import com.example.chess.MaiaMoveSampler
import com.example.chess.MaiaPersonalityConfig
import com.example.chess.MoveQuality
import com.example.chess.NeuralMaiaRole
import com.example.chess.StockfishProfiles
import com.example.chess.StudioMoveAnalysis
import com.example.chess.MoveRecord
import com.example.chess.MultiEngineCoordinator
import com.example.chess.NativeStockfishClient
import com.example.chess.OfflinePuzzleBank
import com.example.chess.OfflinePuzzleDifficulty
import com.example.chess.OfflinePuzzleTheme
import com.example.chess.OpeningExplorer
import com.example.chess.OpeningRecognition
import com.example.chess.ParsedPgnGame
import com.example.chess.PgnParser
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.chess.PuzzleSolveStatus
import com.example.chess.PuzzleSource
import com.example.chess.PvLine
import com.example.chess.resolveQueuedPremove
import com.example.chess.shouldQueuePremoveOnTap
import com.example.chess.Square
import com.example.chess.StudioPlayMode
import com.example.chess.TacticalPuzzle
import com.example.chess.TacticalPuzzleClient
import com.example.chess.TacticalPuzzleUiState
import com.example.coach.CoachDetailLevel
import com.example.coach.CoachMessage
import com.example.coach.CoachToolAction
import com.example.coach.CustomImportedLlm
import com.example.coach.CustomLlmEndpointClient
import com.example.coach.GeminiChessCoach
import com.example.coach.Lfm3ChessCoach
import com.example.coach.LocalGgufCoach
import com.example.coach.LocalGgufPhase
import com.example.coach.shouldUseLocalForCoachQuestion
import com.example.coach.localCoachContext
import com.example.coach.ModelAssetManager
import com.example.coach.ModelCategory
import com.example.coach.ModelDownloadState
import com.example.coach.NpcPersona
import com.example.coach.StreamingVoiceEngine
import com.example.coach.VoiceInfoItem
import com.example.data.AcasDatabase
import com.example.data.AcasLocalRepository
import com.example.data.AcasLocalRepository.Companion.toMaiaConfig
import com.example.data.AcasPreferencesStore
import com.example.data.AcasSettings
import com.example.data.ArchivedGameEntity
import com.example.data.BookSmithEntryEntity
import com.example.data.DoppelMaiaProfileEntity
import com.example.data.EloEyeSessionEntity
import com.example.data.EngineBoardTweaksConfig
import com.example.data.LlmAdvancedConfig
import com.example.data.UpdatePreferencesConfig
import com.example.data.VoiceAdvancedConfig
import com.example.live.ChessComGameSummary
import com.example.live.ChessComPubApiClient
import com.example.live.LichessPerfFilter
import com.example.live.LichessSyncClient
import com.example.live.LiveChessSite
import com.example.live.LiveOriginPolicy
import com.example.maia.MaiaAvailability
import com.example.maia.MaiaPrediction
import com.example.maia.NeuralMaia
import com.example.maia.NeuralMaiaSelection
import com.example.service.LiveHudTelemetryBus
import com.example.ui.ChessComPieceSpriteCache
import com.example.ui.debug.RecompositionDebugRegistry
import com.example.ui.theme.PieceVisualStyle
import com.example.update.AppUpdateManager
import com.example.update.UpdateUiState
import org.json.JSONObject
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

@Immutable
data class PendingPromotion(
    val from: Square,
    val to: Square,
    val color: PieceColor
)

@Immutable
data class StudioUiState(
    val variant: ChessVariant = ChessVariant.STANDARD,
    val position: ChessPosition = ChessBoardEngine.initialPosition(ChessVariant.STANDARD),
    val evaluation: EngineEvaluation? = null,
    val barEvaluation: EngineEvaluation? = null,
    val selectedSquare: Square? = null,
    val legalTargetsForSelected: List<Square> = emptyList(),
    val lastMove: ChessMove? = null,
    val highlightedThreatSquare: Square? = null,
    val opponentThreatMove: ChessMove? = null,
    val opening: OpeningRecognition? = OpeningExplorer.recognize(emptyList(), ChessBoardEngine.initialPosition()),
    val boardFlipped: Boolean = false,
    val pendingDropPiece: PieceType? = null,
    val pendingPromotion: PendingPromotion? = null,
    val moveHistory: List<MoveRecord> = emptyList(),
    val positionHistory: List<ChessPosition> = emptyList(),
    val capturedDelta: CapturedDelta = CapturedDelta(),
    val isEvaluating: Boolean = false,
    val playMode: StudioPlayMode = StudioPlayMode.ANALYZE,
    val selectedBotId: String = "bot_nelson",
    val playerColorWhite: Boolean = true,
    val isBotThinking: Boolean = false,
    val botStatusLine: String = "",
    val queuedPremove: ChessMove? = null,
    val coachRetryPrompt: String? = null,
    val gameStatus: GameStatus = GameStatus(),
    // Preserve a PGN result (e.g. resignation) while the imported line is unchanged.
    val importedPgnResult: String? = null,
    val gameResultText: String? = null,
    val botTimeControl: BotTimeControl = BotTimeControl.UNLIMITED,
    val whiteClockMs: Long = 0L,
    val blackClockMs: Long = 0L,
    val maiaTemperature: Float = 0.85f,
    val maiaTopP: Float = 0.90f,
    val maiaOpeningVariety: Boolean = true,
    val maiaHumanPauses: Boolean = true,
    /** Why the neural helper has no arrow for this position, or null when it is fine. */
    val maiaStatusLine: String? = null
) {
    val pgnResult: String get() = if (gameStatus.isOver) gameStatus.pgnResult else importedPgnResult ?: "*"
    val startPosition: ChessPosition get() = positionHistory.firstOrNull() ?: position
}

@Immutable
data class OpeningBookUiInfo(
    val name: String,
    val formatLabel: String,
    val entryCount: Int,
    val path: String
)

@Immutable
data class LiveArenaUiState(
    val activeSite: LiveChessSite = LiveChessSite.LICHESS,
    val currentUrl: String = LiveChessSite.LICHESS.playUrl,
    val boardDetected: Boolean = false,
    val detectedHost: String = "lichess.org",
    val detectedFen: String = ChessBoardEngine.STANDARD_START_FEN,
    val orientationWhite: Boolean = true,
    /** Decoupled true player color (Lichess/PlayStrategy/Pychess round color survives flipping the board). */
    val playerColorWhite: Boolean? = null,
    val evaluation: EngineEvaluation? = null,
    val barEvaluation: EngineEvaluation? = null,
    val isEvaluating: Boolean = false,
    val isHudExpanded: Boolean = true,
    /** Why the neural helper has no arrow for this board, or null when it is fine. */
    val maiaStatusLine: String? = null,
    val liveMoveFeedback: LiveMoveFeedback? = null,
    val liveOpeningLabel: String = "",
    val bookMoves: List<BookMoveEntry> = emptyList(),
    val hangingMarkers: List<HangingPieceMarker> = emptyList(),
    val demandSquare: Square? = null,
    val demandSequence: Long = 0L
)

/** Preserve board tracking but remove every position-dependent analysis result. */
internal fun LiveArenaUiState.clearedForAnalysisPause(): LiveArenaUiState = copy(
    evaluation = null, barEvaluation = null, bookMoves = emptyList(), hangingMarkers = emptyList(),
    liveMoveFeedback = null, liveOpeningLabel = "", maiaStatusLine = null, isEvaluating = false,
    demandSquare = null
)

/** Drop stale analysis when the live board disappears or its WebView disconnects. */
internal fun LiveArenaUiState.clearedForDisconnect(): LiveArenaUiState = copy(
    boardDetected = false,
    detectedFen = "",
    playerColorWhite = null,
    evaluation = null,
    barEvaluation = null,
    bookMoves = emptyList(),
    hangingMarkers = emptyList(),
    liveOpeningLabel = "",
    liveMoveFeedback = null,
    isEvaluating = false,
    demandSquare = null
)

@Immutable
data class EloEyeRunState(
    val isRunning: Boolean = false,
    val progressMoves: Int = 0,
    val totalMoves: Int = 8,
    val liveEstimatedElo: Int = 1520,
    val hasResult: Boolean = false,
    val statusLine: String = "Ready for a heuristic sparring benchmark."
)

enum class BoardWorkspaceMode(val label: String) {
    ANALYZE("Analyze"),
    PUZZLES("Puzzles"),
    REVIEW("Game Review"),
    PLAY("Play")
}

@Immutable
data class LiveFinishedGameBanner(
    val result: String,
    val reason: String,
    val site: String,
    val url: String,
    val whiteName: String,
    val blackName: String,
    val movesSan: List<String>,
    val detectedAtMs: Long = System.currentTimeMillis()
)

@Immutable
data class ChessComSyncUiState(
    val username: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val games: List<ChessComGameSummary> = emptyList(),
    val lastSyncedEpochMs: Long = 0L
)

@Immutable
data class LichessSyncUiState(
    val username: String = "",
    val perfFilter: LichessPerfFilter = LichessPerfFilter.ALL,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val games: List<ChessComGameSummary> = emptyList(),
    val lastSyncedEpochMs: Long = 0L
)

class AcasMainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsStore = AcasPreferencesStore(application)
    private val repository = AcasLocalRepository(AcasDatabase.getInstance(application).acasDao())
    private val engineCoordinator = MultiEngineCoordinator(application)
    private val neuralMaia = NeuralMaia(application)
    private var neuralStudioJob: kotlinx.coroutines.Job? = null
    private var neuralLiveJob: kotlinx.coroutines.Job? = null
    /**
     * Last neural result keyed by model + analysed position. Re-running Maia for a
     * position that already has an answer (every streaming eval tick does this) was
     * the main source of dropped predictions and wasted battery.
     */
    private var neuralMaiaPredictionCache: NeuralPredictionCache? = null
    /** FEN and reply-mode best-move anchor the current neural job was started for. */
    private var neuralPredictionRequestedFen: String? = null
    private var neuralStudioRequestedAnchor: String? = null
    private var neuralLivePredictionFen: String? = null
    private var neuralLiveRequestedAnchor: String? = null
    private val chessComApi = ChessComPubApiClient()
    private val lichessApi = LichessSyncClient()
    private val puzzleClient = TacticalPuzzleClient()
    private val soundEngine = ChessSoundEngine(application)
    val coachEngine = Lfm3ChessCoach()
    private val localGgufCoach = LocalGgufCoach()
    private val geminiCoach = GeminiChessCoach()
    private val customLlmClient = CustomLlmEndpointClient()
    private val downloadRuntime = com.example.download.DownloadRuntime.get(application)
    val modelManager = downloadRuntime.models
    val pieceSpriteCache = ChessComPieceSpriteCache(application)
    val updateManager = downloadRuntime.updates
    private val voiceEngine = StreamingVoiceEngine(application)

    val settings: StateFlow<AcasSettings> = prefsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AcasSettings()
    )

    val archivedGames: StateFlow<List<ArchivedGameEntity>> = repository.archivedGames.stateIn(
        viewModelScope, SharingStarted.Lazily, emptyList()
    )
    val eloEyeSessions: StateFlow<List<EloEyeSessionEntity>> = repository.eloEyeSessions.stateIn(
        viewModelScope, SharingStarted.Lazily, emptyList()
    )
    val doppelMaiaProfiles: StateFlow<List<DoppelMaiaProfileEntity>> = repository.doppelMaiaProfiles.stateIn(
        viewModelScope, SharingStarted.Eagerly, emptyList()
    )
    val bookSmithEntries: StateFlow<List<BookSmithEntryEntity>> = repository.bookSmithEntries.stateIn(
        viewModelScope, SharingStarted.Lazily, emptyList()
    )

    val modelStates: StateFlow<Map<String, ModelDownloadState>> = modelManager.states
    val customLlms: StateFlow<List<CustomImportedLlm>> = modelManager.customLlms
    val customLlmDownload: StateFlow<ModelDownloadState?> = modelManager.customDownloadState
    val isVoiceSpeaking: StateFlow<Boolean> = voiceEngine.isSpeaking
    val isVoiceMuted: StateFlow<Boolean> = voiceEngine.isMuted
    val voiceBackendLabel: StateFlow<String> = voiceEngine.activeVoiceBackend
    val availableVoices: StateFlow<List<VoiceInfoItem>> = voiceEngine.availableVoices
    val overlayHudSnapshot = LiveHudTelemetryBus.snapshot
    val updateState: StateFlow<UpdateUiState> = updateManager.state

    private val _studioState = MutableStateFlow(StudioUiState())
    val studioState: StateFlow<StudioUiState> = _studioState.asStateFlow()

    private val _liveState = MutableStateFlow(LiveArenaUiState())
    val liveState: StateFlow<LiveArenaUiState> = _liveState.asStateFlow()

    // Tier 2: quick temporary assistance conceal state (independent of saved Ghost Mode)
    private val _assistanceConcealed = MutableStateFlow(false)
    val assistanceConcealed: StateFlow<Boolean> = _assistanceConcealed.asStateFlow()

    // Tier 2: loaded Polyglot (.bin) or annotated (.epd) external opening book
    @Volatile
    private var activeOpeningBook: PolyglotOpeningBook? = null
    private val openingBookGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    private val _openingBookInfo = MutableStateFlow<OpeningBookUiInfo?>(null)
    val openingBookInfo: StateFlow<OpeningBookUiInfo?> = _openingBookInfo.asStateFlow()

    // Tier 2: Pena-style contextual board square highlights from active AI Coach message
    private val _coachHighlightSquares = MutableStateFlow<List<Square>>(emptyList())
    val coachHighlightSquares: StateFlow<List<Square>> = _coachHighlightSquares.asStateFlow()

    // Track previous live position/eval for instant Live Move Feedback badges
    private var lastLiveEvaluatedPos: ChessPosition? = null
    private var lastLiveEvaluatedEval: EngineEvaluation? = null

    private val _eloEyeState = MutableStateFlow(EloEyeRunState())
    val eloEyeState: StateFlow<EloEyeRunState> = _eloEyeState.asStateFlow()

    private val _latestCoachAlert = MutableStateFlow(
        "Coach Dani online. Start a bot match in Live Arena or make a move in the Analysis Studio."
    )
    val latestCoachAlert: StateFlow<String> = _latestCoachAlert.asStateFlow()

    private val _coachMessages = MutableStateFlow<List<CoachMessage>>(emptyList())
    val coachMessages: StateFlow<List<CoachMessage>> = _coachMessages.asStateFlow()
    private val _coachQuestionStatus = MutableStateFlow<String?>(null)
    val coachQuestionStatus: StateFlow<String?> = _coachQuestionStatus.asStateFlow()

    private val _latestPayload = MutableStateFlow<CoachPayload?>(null)
    val latestPayload: StateFlow<CoachPayload?> = _latestPayload.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isFullscreen = MutableStateFlow(false)
    val isFullscreen: StateFlow<Boolean> = _isFullscreen.asStateFlow()

    private val _isLiveMatchActive = MutableStateFlow(false)
    val isLiveMatchActive: StateFlow<Boolean> = _isLiveMatchActive.asStateFlow()

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    private val _pendingToolsSubTab = MutableStateFlow<String?>(null)
    val pendingToolsSubTab: StateFlow<String?> = _pendingToolsSubTab.asStateFlow()

    private val _boardWorkspaceMode = MutableStateFlow(BoardWorkspaceMode.ANALYZE)
    val boardWorkspaceMode: StateFlow<BoardWorkspaceMode> = _boardWorkspaceMode.asStateFlow()

    private val _gameReviewState = MutableStateFlow(GameReviewUiState())
    val gameReviewState: StateFlow<GameReviewUiState> = _gameReviewState.asStateFlow()

    private val _chessComSyncState = MutableStateFlow(ChessComSyncUiState())
    val chessComSyncState: StateFlow<ChessComSyncUiState> = _chessComSyncState.asStateFlow()

    private val _lichessSyncState = MutableStateFlow(LichessSyncUiState())
    val lichessSyncState: StateFlow<LichessSyncUiState> = _lichessSyncState.asStateFlow()

    private val _liveFinishedGame = MutableStateFlow<LiveFinishedGameBanner?>(null)
    val liveFinishedGame: StateFlow<LiveFinishedGameBanner?> = _liveFinishedGame.asStateFlow()

    // Session-only: unlike concealment, pause cancels live analysis while board tracking continues.
    private val _liveAnalysisPaused = MutableStateFlow(false)
    val liveAnalysisPaused: StateFlow<Boolean> = _liveAnalysisPaused.asStateFlow()
    private var liveManuallyPaused = false
    private var liveHostActive = true
    private var liveGameFinished = false

    private val _puzzleState = MutableStateFlow(TacticalPuzzleUiState())
    val puzzleState: StateFlow<TacticalPuzzleUiState> = _puzzleState.asStateFlow()
    private val recentOfflinePuzzleIds = ArrayDeque<String>()
    private var cachedSolvedPuzzleIds: MutableSet<String>? = null

    private var studioBarJob: Job? = null
    private var liveBarJob: Job? = null
    private var studioBarTarget: Pair<String, ChessVariant>? = null
    private var liveBarTarget: String? = null
    private var studioBarSharedToken: Any? = null
    private var studioEvalJob: Job? = null
    private var studioThreatJob: Job? = null
    private var studioBotJob: Job? = null
    private var studioClockJob: Job? = null
    private var studioClockLastTickMs: Long = 0L
    private var liveEvalJob: Job? = null
    private var coachStreamJob: Job? = null
    private val coachQuestionMutex = Mutex()
    private val coachConversationGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    private val openingBookFileLock = Any()
    private var latestStudioCoachPayload: CoachPayload? = null
    private var latestStudioCoachFen: String? = null
    private var eloEyeJob: Job? = null
    private var gameReviewJob: Job? = null
    private var lastReviewedGame: ParsedPgnGame? = null
    private var lastReviewedFlip: Boolean = false
    private var reviewVariationEvalJob: Job? = null
    private var chessComFetchJob: Job? = null
    private var lichessFetchJob: Job? = null
    private var puzzleEvalJob: Job? = null
    private var puzzleTransitionJob: Job? = null
    private var puzzleAttemptSnapshotPos: ChessPosition? = null
    private var puzzleAttemptSnapshotLastMove: ChessMove? = null
    private val livePositionHistory = ArrayDeque<ChessPosition>()
    private val livePlayedUcis = mutableListOf<String>()
    private var lastLiveRecognizedOpening: String = ""
    private var activeLiveGameKey: String? = null
    private var liveSessionGeneration = 0L
    private var liveDemandSettingsGeneration = 0L
    private var liveAnalysisGeneration = 0L
    private val memoryCallbacks = object : ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) {
            if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) onLowMemoryPressure()
        }
        override fun onConfigurationChanged(newConfig: Configuration) = Unit
        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = onLowMemoryPressure()
    }

    init {
        application.registerComponentCallbacks(memoryCallbacks)
        val restoreBookGeneration = openingBookGeneration.get()
        viewModelScope.launch {
            // Ask the device how much engine it can afford before anything loads a profile.
            prefsStore.adoptDeviceBudgetOnce()
            val initialSettings = prefsStore.settingsFlow.first()
            repository.ensureDefaultsSeeded(
                alreadySeeded = initialSettings.defaultsSeeded,
                onSeeded = { prefsStore.markDefaultsSeeded() }
            )
            voiceEngine.applyConfig(initialSettings.voiceAdvanced, initialSettings.selectedLocaleCode)
            voiceEngine.updateSherpaPackStatus(initialSettings.activeSherpaVoicePath.takeIf { it.endsWith(".tar.bz2", true) && java.io.File(it).isFile } ?: modelManager.findBestInstalledSherpaVoicePath())
            launch(Dispatchers.IO) {
                OpeningExplorer.ensureBundledLoaded(getApplication())
            }
            if (initialSettings.updatePrefs.autoCheckUpdates) {
                updateManager.checkForUpdates(
                    manifestUrl = initialSettings.updatePrefs.customManifestUrl,
                    channel = initialSettings.updatePrefs.updateChannel,
                    silent = true
                )
            }
            delay(320L)
            if (neuralMaia.selected()) {
                neuralMaia.warmUp(force = false) { status ->
                    maiaAvailability.value = status.availability
                }
            }
            if (initialSettings.openingBookPath.isNotBlank()) {
                val bookFile = java.io.File(initialSettings.openingBookPath)
                val loadedBook = withContext(Dispatchers.IO) {
                    if (bookFile.isFile) PolyglotOpeningBook.loadFile(bookFile) else null
                }
                loadedBook?.onSuccess { book ->
                    if (restoreBookGeneration != openingBookGeneration.get()) return@onSuccess
                    activeOpeningBook = book
                    _openingBookInfo.value = OpeningBookUiInfo(
                        name = book.name,
                        formatLabel = book.format.label,
                        entryCount = book.entryCount,
                        path = bookFile.absolutePath
                    )
                }
            }
            evaluateStudioPosition(speakAlert = false)
            updateThreatAsync(_studioState.value.position)
            delay(650L)
            pieceSpriteCache.prefetchStyle(
                PieceVisualStyle.fromId(initialSettings.selectedPieceStyleId),
                initialSettings.engineBoardTweaks.enableOnlineSprites
            )
        }

        // Re-evaluate the current boards after persisted engine or active style
        // changes. Delay coalesces slider updates; do not interrupt a coach-match
        // evaluation that is responsible for starting the bot's turn.
        viewModelScope.launch {
            combine(
                settings.map { Triple(it.engineProfiles, it.neuralMaiaRole, it.evalBarSource) },
                doppelMaiaProfiles.map { profiles ->
                    profiles.firstOrNull { it.isActive }?.toMaiaConfig()
                }
            ) { enginePrefs, humanStyle -> enginePrefs to humanStyle }
                .distinctUntilChanged()
                .drop(1)
                .collectLatest {
                    delay(350)
                    val studio = _studioState.value
                    if (isPlayersTurnInStudio(studio)) {
                        _studioState.update { it.copy(evaluation = null) }
                        evaluateStudioPosition(speakAlert = false)
                    }
                    val live = _liveState.value
                    if (live.boardDetected && live.detectedFen.isNotBlank()) {
                        _liveState.update { it.copy(evaluation = null) }
                        evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
                    }
                }
        }

        // Downloads can finish after the initiating Activity has gone away.
        viewModelScope.launch {
            settings.map { it.activeSherpaVoicePath }.distinctUntilChanged().collectLatest { path ->
                voiceEngine.updateSherpaPackStatus(path.takeIf { it.endsWith(".tar.bz2", true) && java.io.File(it).isFile }
                    ?: modelManager.findBestInstalledSherpaVoicePath())
            }
        }

        // Keep voice engine, sound packs, and sprite cache synced only when their specific settings change
        viewModelScope.launch {
            settings.map { it.voiceAdvanced to it.selectedLocaleCode }
                .distinctUntilChanged()
                .collectLatest { (voiceCfg, localeCode) ->
                    voiceEngine.applyConfig(voiceCfg, localeCode)
                }
        }
        viewModelScope.launch {
            settings.map { it.selectedSoundPackId }
                .distinctUntilChanged()
                .collectLatest { packId ->
                    soundEngine.preloadPack(packId)
                }
        }
        viewModelScope.launch {
            settings.map { it.selectedPieceStyleId to it.engineBoardTweaks.enableOnlineSprites }
                .distinctUntilChanged()
                .collectLatest { (styleId, onlineSprites) ->
                    pieceSpriteCache.prefetchStyle(PieceVisualStyle.fromId(styleId), onlineSprites)
                }
        }
    }

    fun setFullscreen(enabled: Boolean) {
        _isFullscreen.value = enabled
    }

    fun toggleFullscreen() {
        _isFullscreen.update { !it }
    }

    fun setLiveMatchActive(active: Boolean) {
        _isLiveMatchActive.value = active
    }

    fun openUpdateDialog() {
        _showUpdateDialog.value = true
    }

    fun dismissUpdateDialog() {
        _showUpdateDialog.value = false
    }

    fun requestToolsSubTab(tabKey: String) {
        _pendingToolsSubTab.value = tabKey
    }

    fun consumePendingToolsSubTab() {
        _pendingToolsSubTab.value = null
    }

    override fun onCleared() {
        getApplication<Application>().unregisterComponentCallbacks(memoryCallbacks)
        studioBarJob?.cancel()
        liveBarJob?.cancel()
        studioEvalJob?.cancel()
        studioBotJob?.cancel()
        studioClockJob?.cancel()
        liveEvalJob?.cancel()
        coachStreamJob?.cancel()
        eloEyeJob?.cancel()
        gameReviewJob?.cancel()
        reviewVariationEvalJob?.cancel()
        chessComFetchJob?.cancel()
        lichessFetchJob?.cancel()
        puzzleEvalJob?.cancel()
        puzzleTransitionJob?.cancel()
        neuralStudioJob?.cancel()
        neuralLiveJob?.cancel()
        neuralMaia.close()
        engineCoordinator.close()
        localGgufCoach.close()
        voiceEngine.shutdown()
        soundEngine.shutdown()
        super.onCleared()
    }

    fun postStatusMessage(message: String) {
        _statusBanner.value = message
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun acceptFairPlay() {
        viewModelScope.launch { prefsStore.acceptFairPlay() }
    }

    fun currentPersona(): NpcPersona = coachEngine.personaById(settings.value.selectedPersonaId)

    fun prepareNeuralMaiaTraining() {
        neuralStudioJob?.cancel()
        neuralLiveJob?.cancel()
        // Free the whole inference WebView (session and renderer) before the
        // memory-heavy trainer starts; it is recreated on the next selection change.
        neuralMaia.close()
        maiaAvailability.value = MaiaAvailability.IDLE
        clearMaiaStatusLines()
    }

    /** Current lifecycle state of the neural helper; drives UI hints. */
    val maiaAvailability = MutableStateFlow(MaiaAvailability.IDLE)

    private val _neuralMaiaSelection = MutableStateFlow(neuralMaia.selectionSnapshot())

    /** Active neural model id, friendly name, prediction target, and Elo settings for UI. */
    val neuralMaiaSelection: StateFlow<NeuralMaiaSelection> = _neuralMaiaSelection.asStateFlow()

    private val _maiaStatusLine = MutableStateFlow<String?>(null)

    /** One-line reason shown next to the Maia arrow toggle ("Failed: wasm missing"). */
    val maiaStatusLine: StateFlow<String?> = _maiaStatusLine.asStateFlow()

    private fun isMaiaPrimaryFor(variant: ChessVariant, s: AcasSettings = settings.value): Boolean =
        variant == ChessVariant.STANDARD && neuralMaia.selected() && s.neuralMaiaRole == NeuralMaiaRole.PRIMARY

    private fun isMaiaFusionFor(variant: ChessVariant, s: AcasSettings = settings.value): Boolean =
        variant == ChessVariant.STANDARD && s.neuralMaiaRole == NeuralMaiaRole.FUSION

    private fun usesMaiaEvalBarFor(variant: ChessVariant, s: AcasSettings = settings.value): Boolean =
        variant == ChessVariant.STANDARD && neuralMaia.selected() && s.evalBarSource == EvalBarSource.MAIA_WIN_PROB

    private fun clearMaiaStatusLines() {
        _maiaStatusLine.value = null
        _studioState.update { if (it.maiaStatusLine != null) it.copy(maiaStatusLine = null) else it }
        _liveState.update { if (it.maiaStatusLine != null) it.copy(maiaStatusLine = null) else it }
    }

    fun refreshNeuralMaiaSelection(forceReload: Boolean = false) {
        neuralStudioJob?.cancel()
        neuralLiveJob?.cancel()
        neuralMaiaPredictionCache = null
        neuralPredictionRequestedFen = null
        neuralStudioRequestedAnchor = null
        neuralLivePredictionFen = null
        neuralLiveRequestedAnchor = null
        _neuralMaiaSelection.value = neuralMaia.selectionSnapshot()
        viewModelScope.launch {
            if (neuralMaia.selected()) {
                prefsStore.setShowMaiaArrow(true)
                clearMaiaStatusLines()
                // Load the network now so the first arrow on the board is not late,
                // and mirror the page's own state into the UI.
                neuralMaia.warmUp(force = forceReload) { status ->
                    maiaAvailability.value = status.availability
                    if (status.availability == MaiaAvailability.FAILED) {
                        onNeuralMaiaUnavailable(status.message)
                    } else {
                        clearMaiaStatusLines()
                    }
                }
            } else {
                neuralMaia.unload()
                maiaAvailability.value = MaiaAvailability.IDLE
                clearMaiaStatusLines()
            }
            evaluateStudioPosition(speakAlert = false)
            val live = _liveState.value
            if (live.boardDetected && live.detectedFen.isNotBlank())
                evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
        }
    }

    /** Retry a model that previously failed; exposed for the board overlay, AI Lab, and live menu. */
    fun retryNeuralMaia() = refreshNeuralMaiaSelection(forceReload = true)

    fun setNeuralMaiaRole(role: NeuralMaiaRole) {
        if (settings.value.neuralMaiaRole == role) return
        if (role == NeuralMaiaRole.FUSION) {
            // Do not leave the previous engine's arrows visible during the
            // preference collector's debounce when switching into Fusion.
            if (isPlayersTurnInStudio(_studioState.value)) studioEvalJob?.cancel()
            liveEvalJob?.cancel()
            neuralStudioJob?.cancel()
            neuralLiveJob?.cancel()
            _studioState.update { it.copy(evaluation = null) }
            _liveState.update { it.copy(evaluation = null) }
        }
        viewModelScope.launch { prefsStore.setNeuralMaiaRole(role) }
    }

    fun setFusionMaxCpLoss(cpLoss: Int) {
        val clamped = cpLoss.coerceIn(0, 1000)
        viewModelScope.launch {
            prefsStore.setFusionMaxCpLoss(clamped)
            if (isMaiaFusionFor(_studioState.value.position.variant) && isPlayersTurnInStudio(_studioState.value)) {
                evaluateStudioPosition(speakAlert = false)
            }
            val live = _liveState.value
            if (live.boardDetected && isMaiaFusionFor(ChessVariant.STANDARD)) {
                evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
            }
        }
    }

    fun clearFusionHash() {
        val studioFusion = isMaiaFusionFor(_studioState.value.position.variant)
        val live = _liveState.value
        val liveFusion = live.boardDetected && isMaiaFusionFor(ChessVariant.STANDARD)
        val canRestartStudio = studioFusion && isPlayersTurnInStudio(_studioState.value)
        if (canRestartStudio) studioEvalJob?.cancel()
        if (liveFusion) liveEvalJob?.cancel()
        engineCoordinator.clearFusionHash()
        if (canRestartStudio) evaluateStudioPosition(speakAlert = false)
        if (liveFusion) evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
    }

    private var fusionSettingsJob: Job? = null

    fun setFusionAlpha(options: FusionAlphaOptions) {
        viewModelScope.launch { prefsStore.setFusionAlpha(options) }
        fusionSettingsJob?.cancel()
        fusionSettingsJob = viewModelScope.launch {
            delay(400)
            neuralMaiaPredictionCache = null
            if (isMaiaFusionFor(_studioState.value.position.variant) && isPlayersTurnInStudio(_studioState.value))
                evaluateStudioPosition(speakAlert = false)
            val live = _liveState.value
            if (live.boardDetected && isMaiaFusionFor(ChessVariant.STANDARD)) {
                evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
            }
        }
    }

    fun setGameReviewSpeedPreset(preset: GameReviewSpeedPreset) {
        viewModelScope.launch { prefsStore.setGameReviewSpeedPreset(preset) }
    }

    fun reanalyzeCurrentGameReview(preset: GameReviewSpeedPreset = settings.value.gameReviewSpeedPreset) {
        val game = lastReviewedGame ?: return
        viewModelScope.launch { prefsStore.setGameReviewSpeedPreset(preset) }
        startGameReview(game, flipForBlack = lastReviewedFlip, preset = preset)
    }

    fun resumeCurrentGameReview() {
        val game = lastReviewedGame ?: return
        val current = _gameReviewState.value
        if (current.isAnalyzing) return
        if (current.reviewedMoves.isNotEmpty() && current.reviewedMoves.size < game.plies.size) {
            startGameReview(
                game = game,
                flipForBlack = current.boardFlipped,
                preset = current.speedPreset,
                resumeFrom = current.reviewedMoves,
                initialSources = current.analysisSources,
                initialMinDepth = current.minAnalysisDepth,
                initialMaxDepth = current.maxAnalysisDepth
            )
        } else {
            startGameReview(game, flipForBlack = current.boardFlipped, preset = current.speedPreset)
        }
    }

    private fun reviewThreads(): Int =
        GameReviewAnalyzer.reviewThreadsFor(settings.value.engineBudget.stockfishThreads)

    private fun reviewHashMb(): Int =
        GameReviewAnalyzer.reviewHashMbFor(settings.value.engineBudget.stockfishHashMb)

    fun setEvalBarSource(source: EvalBarSource) {
        viewModelScope.launch { prefsStore.setEvalBarSource(source) }
    }

    fun setNeuralMaiaPredictionTarget(currentPosition: Boolean) {
        neuralMaia.setPredictionTarget(currentPosition)
        refreshNeuralMaiaSelection(forceReload = false)
    }

    fun selectBundledLegacyMaia(rating: Int) {
        neuralMaia.selectBundledLegacyModel(rating)
        refreshNeuralMaiaSelection(forceReload = false)
    }

    fun disableNeuralMaia() {
        neuralMaia.clearSelectedModel()
        refreshNeuralMaiaSelection(forceReload = false)
    }

    private fun neuralAnchorBestMoveUci(
        pos: ChessPosition,
        evaluation: EngineEvaluation?,
        perspective: PieceColor
    ): String? =
        if (!isMaiaFusionFor(pos.variant) && !neuralMaia.predictsCurrentPosition() && pos.sideToMove == perspective) {
            evaluation?.pvLines?.firstOrNull()?.movesUci?.firstOrNull()
        } else null

    private suspend fun neuralPrediction(
        pos: ChessPosition,
        evaluation: EngineEvaluation?,
        perspective: PieceColor,
        history: List<ChessPosition>,
        forceCurrent: Boolean = false
    ): ResolvedNeuralPrediction? {
        if (!neuralMaia.selected()) return null
        if (pos.variant != ChessVariant.STANDARD) {
            _statusBanner.value = "Neural Maia supports standard chess only."
            return null
        }
        val fusionMode = isMaiaFusionFor(pos.variant)
        if (fusionMode && _neuralMaiaSelection.value.isLegacy) {
            onNeuralMaiaUnavailable("Fusion α requires a Maia 3 model; select Maia 3 in the engine settings.")
            return null
        }
        val fusionOptions = settings.value.fusionAlpha.clamped()
        val identitySeed = if (fusionMode) {
            if (fusionOptions.randomSeed > 0) fusionOptions.randomSeed else prefsStore.ensureFusionIdentitySeed()
        } else 0
        val sourceFen = pos.toFen()
        val predictsCurrent = forceCurrent || isMaiaFusionFor(pos.variant) || neuralMaia.predictsCurrentPosition()
        // Without an engine line (or in primary/current mode) predict the side to move directly.
        val best = if (!predictsCurrent && pos.sideToMove == perspective) {
            evaluation?.pvLines?.firstOrNull()?.movesUci?.firstOrNull()?.let { uci ->
                ChessBoardEngine.generateLegalMoves(pos).firstOrNull { it.uci == uci }
            }
        } else null
        val predictingReply = !predictsCurrent && pos.sideToMove == perspective && best != null
        val anchorBestMoveUci = if (predictingReply) best?.uci else null
        val target = if (predictingReply) ChessBoardEngine.applyMoveUnchecked(pos, best!!) else pos
        val targetLegal = ChessBoardEngine.generateLegalMoves(target)
        // Terminal boards (checkmate / stalemate, including mate-in-1 replies) have no
        // legal move for Maia to predict and must not be reported as model failures.
        if (targetLegal.isEmpty()) return null
        val targetFen = target.toFen()
        val previous = history.asReversed().map { it.toFen() }.let { frames ->
            if (frames.firstOrNull() == sourceFen) frames.drop(1) else frames
        }
        val frames = (listOf(targetFen) + (if (targetFen != sourceFen) listOf(sourceFen) else emptyList()) + previous).take(8)
        val model = neuralMaia.selectedModel()
        val isTargetCurrentBoard = !predictingReply
        // Reuse a verified prediction for this exact analysed position and history.
        neuralMaiaPredictionCache?.let { cached ->
            if (cached.matches(model, targetFen, frames) && (!fusionMode || FusionBlender.fusionCacheMatches(fusionOptions, cached.fusionElo, cached.fusionEnemyElo))) {
                val updatedPrediction = cached.prediction.copy(predictsCurrent = isTargetCurrentBoard)
                neuralMaiaPredictionCache = cached.copy(
                    sourceFen = sourceFen,
                    sourceSideToMove = pos.sideToMove,
                    perspective = perspective,
                    predictsCurrent = isTargetCurrentBoard,
                    anchorBestMoveUci = anchorBestMoveUci,
                    prediction = updatedPrediction
                )
                return updatedPrediction
            }
        }
        return try {
            when (val prediction = neuralMaia.predict(targetFen, frames,
                selfElo = if (fusionMode) fusionOptions.uciElo else null,
                enemyElo = if (fusionMode) fusionOptions.enemyElo else null, fusion = fusionMode)) {
                is MaiaPrediction.Ready -> {
                    val legalByUci = targetLegal.associateBy { it.uci }
                    val policyMoves = if (fusionMode) prediction.fusionPolicy(legalByUci.keys) else prediction.topMoves
                    if (fusionMode && policyMoves.isEmpty()) {
                        onNeuralMaiaUnavailable("Fusion α requires a legal Maia policy; none was returned.")
                        return null
                    }
                    val resolvedMoves = withContext(Dispatchers.Default) { buildList {
                        val seen = HashSet<String>()
                        for (candidate in policyMoves) {
                            val move = legalByUci[candidate.uci] ?: continue
                            if (seen.add(move.uci)) {
                                add(
                                    ResolvedMaiaMove(
                                        move = move,
                                        san = ChessBoardEngine.moveToSan(target, move),
                                        confidence = candidate.confidence.coerceIn(0f, 1f)
                                    )
                                )
                            }
                        }
                        if (isEmpty() && !fusionMode) {
                            val fallback = legalByUci[prediction.uci]
                                ?: error("Maia returned an illegal move.")
                            add(
                                ResolvedMaiaMove(
                                    move = fallback,
                                    san = ChessBoardEngine.moveToSan(target, fallback),
                                    confidence = prediction.confidence.coerceIn(0f, 1f)
                                )
                            )
                        }
                    } }
                    if (resolvedMoves.isEmpty()) {
                        onNeuralMaiaUnavailable("Fusion α received no legal Maia policy moves.")
                        return null
                    }
                    val fusionFeatures = if (fusionMode) withContext(Dispatchers.Default) {
                        FusionMoveFeaturesCalc.moveFeatures(targetFen, resolvedMoves.map { it.move })
                    } else emptyMap()
                    val result = ResolvedNeuralPrediction(
                        topMoves = resolvedMoves,
                        fusionFeatures = fusionFeatures,
                        winProbWhite = prediction.winProbWhite?.coerceIn(0f, 1f),
                        predictsCurrent = isTargetCurrentBoard,
                        identitySeed = identitySeed
                    )
                    neuralMaiaPredictionCache = NeuralPredictionCache(
                        model = model,
                        fusionElo = if (fusionMode) fusionOptions.uciElo else null,
                        fusionEnemyElo = if (fusionMode) fusionOptions.enemyElo else null,
                        sourceFen = sourceFen,
                        sourceSideToMove = pos.sideToMove,
                        perspective = perspective,
                        predictsCurrent = isTargetCurrentBoard,
                        anchorBestMoveUci = anchorBestMoveUci,
                        fen = targetFen,
                        frames = frames,
                        prediction = result
                    )
                    maiaAvailability.value = MaiaAvailability.READY
                    clearMaiaStatusLines()
                    result
                }
                is MaiaPrediction.Cancelled -> null
                is MaiaPrediction.Unavailable -> {
                    // Keep the per-position requested FEN set so later streaming depths
                    // for this same search do not hammer the bridge; inference.js enforces
                    // the 60 s failure cooldown, and Retry / new positions re-query cleanly.
                    onNeuralMaiaUnavailable(prediction.reason)
                    null
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            onNeuralMaiaUnavailable(e.message ?: "unknown error")
            null
        }
    }

    private fun winProbToApproxCp(winProbWhite: Float?): Int {
        val wp = winProbWhite?.coerceIn(0.01f, 0.99f) ?: return 0
        // Logistic inverse (~174 cp per logit unit) for rough ordering when no Stockfish cp exists.
        return (174.0 * kotlin.math.ln(wp.toDouble() / (1.0 - wp.toDouble()))).toInt().coerceIn(-2500, 2500)
    }

    private fun buildMaiaPrimaryEvaluation(
        pos: ChessPosition,
        perspective: PieceColor,
        predicted: ResolvedNeuralPrediction,
        bookHitUci: String?,
        barEval: EngineEvaluation?
    ): EngineEvaluation {
        val modelLabel = _neuralMaiaSelection.value.label
        val approxCp = barEval?.scoreCpWhite ?: winProbToApproxCp(predicted.winProbWhite)
        val pvLines = predicted.topMoves.take(3).mapIndexed { idx, item ->
            val spoken = ChessBoardEngine.sanToSpoken(item.san, pos.variant)
            PvLine(
                rank = idx + 1,
                scoreCp = approxCp,
                mateIn = barEval?.mateIn,
                movesUci = listOf(item.move.uci),
                movesSan = listOf(item.san),
                bestMoveSpoken = spoken,
                pvSpoken = listOf(spoken),
                sourceEngine = modelLabel,
                policyProbability = item.confidence
            )
        }
        val top = predicted.primary
        return EngineEvaluation(
            fen = pos.toFen(),
            variant = pos.variant,
            depth = 1,
            nodesEvaluated = 1L,
            scoreCpWhite = approxCp,
            mateIn = barEval?.mateIn,
            pvLines = pvLines,
            maiaPredictionUci = top.move.uci,
            maiaPredictionSan = top.san,
            maiaPredictionSpoken = ChessBoardEngine.sanToSpoken(top.san, pos.variant),
            maiaConfidence = top.confidence,
            maiaWinProbWhite = predicted.winProbWhite,
            maiaPredictsCurrent = true,
            squareControl = ChessBoardEngine.computeSquareControlHeatmap(pos, perspective),
            activeEngineNames = listOf(modelLabel),
            bookHitMoveUci = bookHitUci
        )
    }

    private fun EngineEvaluation.withNeuralMerged(
        sideToMove: PieceColor,
        predicted: ResolvedNeuralPrediction,
        applyFusion: Boolean,
        sampleFusion: Boolean = true,
        allowedMoves: Set<String>? = null
    ): EngineEvaluation {
        val top = predicted.primary
        val baseLines = if (applyFusion) fusionObjectiveLines else pvLines
        val blendedLines = if (applyFusion && predicted.predictsCurrent) {
            runCatching {
                val position = ChessBoardEngine.fromFen(fen)
                val legal = ChessBoardEngine.generateLegalMoves(position)
                val policy = predicted.topMoves.associate { it.move.uci.lowercase() to it.confidence }
                val features = predicted.fusionFeatures
                val opts = settings.value.fusionAlpha.clamped()
                val result = FusionBlender.blendAlpha(
                    options = opts,
                    legalUci = legal.map { it.uci.lowercase() }.filter { allowedMoves == null || it in allowedMoves }.toSet(),
                    policy = if (allowedMoves == null) policy else policy.filterKeys { it in allowedMoves },
                    candidates = FusionBlender.fusionCandidates(baseLines, sideToMove, depth),
                    features = features,
                    identitySeed = if (opts.randomSeed > 0) opts.randomSeed else predicted.identitySeed,
                    fen = fen,
                    sample = sampleFusion
                )
                FusionBlender.fusionPvLines(result.copy(ranked = result.ranked.take(opts.multiPv)), baseLines, fen, variant = variant)
            }.getOrElse { emptyList() }
        } else if (applyFusion) emptyList() else pvLines
        if (applyFusion && blendedLines.isEmpty()) return copy(
            pvLines = emptyList(), maiaPredictionUci = null, maiaPredictionSan = null,
            maiaPredictionSpoken = null, maiaConfidence = 0f, maiaPredictsCurrent = false
        )
        val topLine = blendedLines.firstOrNull()
        val didBlend = blendedLines.any { it.isFusionLine }
        val activeNames = if (didBlend) {
            (activeEngineNames + _neuralMaiaSelection.value.label).distinct()
        } else activeEngineNames
        return copy(
            pvLines = blendedLines,
            activeEngineNames = activeNames,
            opponentReplyUci = if (didBlend) topLine?.movesUci?.getOrNull(1) else opponentReplyUci,
            opponentReplySan = if (didBlend) topLine?.movesSan?.getOrNull(1) else opponentReplySan,
            maiaPredictionUci = top.move.uci,
            maiaPredictionSan = top.san,
            maiaPredictionSpoken = ChessBoardEngine.sanToSpoken(top.san, variant),
            maiaConfidence = top.confidence,
            maiaWinProbWhite = predicted.winProbWhite,
            maiaPredictsCurrent = predicted.predictsCurrent
        )
    }

    /**
     * Every streaming eval update replaces the whole evaluation object. Re-applying the
     * cached neural arrow (and Fusion ranking when active) keeps human guidance visible
     * while the engine keeps deepening, instead of it flickering away on the next partial update.
     */
    private fun EngineEvaluation.withCachedNeuralArrow(
        pos: ChessPosition,
        perspective: PieceColor,
        sampleFusion: Boolean = true
    ): EngineEvaluation {
        val fusion = isMaiaFusionFor(pos.variant)
        // A mode change can happen while a coach-match evaluation is finishing.
        // Never expose its former engine's raw arrows under the new Fusion role.
        val sanitized = FusionBlender.suppressForeignFusionLines(this, fusion)
        if (sanitized !== this) return sanitized
        val cached = neuralMaiaPredictionCache ?: return this
        // Only merge into the exact board, model, mode, perspective, and (in reply mode)
        // leading engine move that this arrow was computed for.
        if (cached.sourceFen != fen) return this
        if (cached.model != neuralMaia.selectedModel()) return this
        if (fusion && !FusionBlender.fusionCacheMatches(settings.value.fusionAlpha, cached.fusionElo, cached.fusionEnemyElo)) return this
        val expectedPredictsCurrent = fusion || neuralMaia.predictsCurrentPosition() || pos.sideToMove != perspective
        if (cached.predictsCurrent != expectedPredictsCurrent) return this
        if (cached.perspective != perspective) return this
        val expectedAnchor = if (!expectedPredictsCurrent) {
            pvLines.firstOrNull()?.movesUci?.firstOrNull()
        } else null
        if (cached.anchorBestMoveUci != expectedAnchor) return this
        return withNeuralMerged(pos.sideToMove, cached.prediction, applyFusion = fusion, sampleFusion = sampleFusion)
    }

    /** Merges a neural arrow (and Fusion ranking when active) into the studio evaluation. */
    private fun attachStudioNeuralPrediction(
        targetFen: String,
        anchorBestMoveUci: String?,
        predicted: ResolvedNeuralPrediction
    ) {
        _studioState.update { current ->
            val curEval = current.evaluation
            if (current.position.toFen() != targetFen || curEval?.fen != targetFen) return@update current
            if (anchorBestMoveUci != null && curEval.pvLines.firstOrNull()?.movesUci?.firstOrNull() != anchorBestMoveUci) {
                return@update current
            }
            val fusion = isMaiaFusionFor(current.position.variant)
            current.copy(
                maiaStatusLine = null,
                evaluation = curEval.withNeuralMerged(current.position.sideToMove, predicted, applyFusion = fusion, sampleFusion = !current.isEvaluating)
            )
        }
    }

    /**
     * Merges a neural arrow (and Fusion ranking when active) into the live evaluation of one
     * exact observed FEN. When [allowStandalone] is true (opponent's turn with
     * `onlyCalculateOwnTurn`), creates a depth-0 container so the arrow renders standalone.
     */
    private fun attachLiveNeuralPrediction(
        fen: String,
        anchorBestMoveUci: String?,
        predicted: ResolvedNeuralPrediction,
        allowStandalone: Boolean = false
    ) {
        val top = predicted.primary
        val sideToMove = if (fen.split(' ').getOrNull(1) == "b") PieceColor.BLACK else PieceColor.WHITE
        val fusion = isMaiaFusionFor(ChessVariant.STANDARD)
        _liveState.update { current ->
            if (_liveAnalysisPaused.value || current.detectedFen != fen) return@update current
            val curEval = current.evaluation
            if (curEval?.fen == fen) {
                if (anchorBestMoveUci != null && curEval.pvLines.firstOrNull()?.movesUci?.firstOrNull() != anchorBestMoveUci) {
                    return@update current
                }
                current.copy(
                    maiaStatusLine = null,
                    evaluation = curEval.withNeuralMerged(sideToMove, predicted, applyFusion = fusion, sampleFusion = !current.isEvaluating)
                )
            } else if (allowStandalone) {
                val bar = current.barEvaluation?.takeIf { it.fen == fen }
                current.copy(
                    maiaStatusLine = null,
                    evaluation = EngineEvaluation(
                        fen = fen,
                        variant = ChessVariant.STANDARD,
                        depth = 0,
                        nodesEvaluated = 0L,
                        scoreCpWhite = bar?.scoreCpWhite ?: winProbToApproxCp(predicted.winProbWhite),
                        mateIn = bar?.mateIn,
                        maiaPredictionUci = top.move.uci,
                        maiaPredictionSan = top.san,
                        maiaPredictionSpoken = ChessBoardEngine.sanToSpoken(top.san, ChessVariant.STANDARD),
                        maiaConfidence = top.confidence,
                        maiaWinProbWhite = predicted.winProbWhite,
                        maiaPredictsCurrent = predicted.predictsCurrent,
                        activeEngineNames = listOf(_neuralMaiaSelection.value.label)
                    ).let { standalone ->
                        if (fusion) standalone.withNeuralMerged(sideToMove, predicted, applyFusion = true)
                        else standalone
                    }
                )
            } else current
        }
    }

    /**
     * Shows the failure once per cause instead of once per evaluation tick, and keeps
     * the reason where the board overlay and live HUD can read it.
     */
    private fun onNeuralMaiaUnavailable(reason: String) {
        maiaAvailability.value = MaiaAvailability.FAILED
        _maiaStatusLine.value = reason
        _studioState.update { it.copy(maiaStatusLine = reason) }
        _liveState.update { if (it.boardDetected) it.copy(maiaStatusLine = reason) else it }
        val message = "Neural Maia unavailable: $reason"
        if (_statusBanner.value != message) _statusBanner.value = message
    }

    private data class ResolvedMaiaMove(val move: ChessMove, val san: String, val confidence: Float)

    private data class ResolvedNeuralPrediction(
        val topMoves: List<ResolvedMaiaMove>,
        val winProbWhite: Float?,
        val predictsCurrent: Boolean,
        val fusionFeatures: Map<String, FusionMoveFeatures> = emptyMap(),
        val identitySeed: Int = 0
    ) {
        val primary: ResolvedMaiaMove get() = topMoves.first()
    }

    private data class NeuralPredictionCache(
        val model: String?,
        val fusionElo: Int?,
        val fusionEnemyElo: Int?,
        /** Board shown on screen when the prediction was requested. */
        val sourceFen: String,
        val sourceSideToMove: PieceColor,
        val perspective: PieceColor,
        val predictsCurrent: Boolean,
        /** Best move applied when predicting an opponent reply on our turn, or null. */
        val anchorBestMoveUci: String?,
        /** Board Maia analysed (equal to [sourceFen] unless it predicts the reply). */
        val fen: String,
        val frames: List<String>,
        val prediction: ResolvedNeuralPrediction
    ) {
        fun matches(model: String?, fen: String, frames: List<String>) =
            this.model == model && this.fen == fen && this.frames == frames
    }

    // The native engines share one single-threaded UCI session. Align bar, main, bot,
    // and puzzle searches to one bounded (threads, hashMb) pair so alternating calls do
    // not destroy and reallocate threads, SharedHistories, and the TT on every move.
    private val barProfile = EngineProfile(
        id = StockfishProfiles.FULL_ID, name = StockfishProfiles.FULL_NAME,
        kind = EngineKind.NATIVE_STOCKFISH_UCI, multiPv = 1, depth = 0,
        skillLevel = 20, limitStrength = false,
        threads = 1, hashMb = AcasSettings.defaultEngineBudget().stockfishHashMb.coerceAtMost(64),
        moveTimeMs = 2000
    )

    private fun interactiveBudget(conserveMemory: Boolean): Pair<Int, Int> {
        val s = settings.value
        return NativeStockfishClient.interactiveSessionBudget(
            profiles = s.engineProfiles,
            budgetThreads = s.engineBudget.stockfishThreads,
            budgetHashMb = s.engineBudget.stockfishHashMb,
            conserveMemory = conserveMemory
        )
    }

    private fun barProfileFor(conserveMemory: Boolean): EngineProfile {
        val (threads, hashMb) = interactiveBudget(conserveMemory)
        return barProfile.copy(threads = threads, hashMb = hashMb)
    }

    private fun shouldConserveStudioMemory(playMode: StudioPlayMode = _studioState.value.playMode): Boolean =
        playMode != StudioPlayMode.ANALYZE || _isLiveMatchActive.value || neuralMaia.selected()

    /** Releases cached native engine, GGUF and full-board texture allocations under critical Android memory pressure. */
    fun onLowMemoryPressure() {
        localGgufCoach.close()
        com.example.ui.BoardTextureAtlas.evictFullBoardCaches()
        if (!_gameReviewState.value.isAnalyzing) {
            engineCoordinator.releaseNativeEngine()
        }
    }

    private fun evaluateStudioBar(pos: ChessPosition, history: List<ChessPosition>) {
        if (usesMaiaEvalBarFor(pos.variant)) {
            studioBarJob?.cancel()
            studioBarTarget = null
            _studioState.update { if (it.barEvaluation != null) it.copy(barEvaluation = null) else it }
            return
        }
        val target = pos.toFen() to pos.variant
        if (studioBarTarget == target && (studioBarJob?.isActive == true || _studioState.value.barEvaluation?.let { it.fen == target.first && it.variant == target.second } == true)) return
        studioBarJob?.cancel()
        studioBarTarget = target
        _studioState.update { it.copy(barEvaluation = null) }
        if (pos.variant !in setOf(ChessVariant.STANDARD, ChessVariant.CHESS960)) return
        val alignedBar = barProfileFor(shouldConserveStudioMemory())
        studioBarJob = viewModelScope.launch {
            engineCoordinator.evaluatePositionStream(pos, listOf(alignedBar), bookHitUci = repository.lookupBookMoveUci(pos.toFen()), positionHistory = history).collect { update ->
                val eval = update.evaluation
                // Only accept a completed evaluation: a depth-0 snapshot means no
                // legal line was produced and must not replace the bar.
                if (eval.depth > 0 && eval.activeEngineNames.any {
                        it == StockfishProfiles.FULL_NAME || it == "Local Kotlin search" || it == "Local rules"
                    }) {
                    _studioState.update { current ->
                        if (current.position.toFen() != target.first || current.position.variant != target.second) current
                        else current.copy(barEvaluation = eval)
                    }
                }
            }
        }
    }

    /**
     * The main Studio search already runs Stockfish 19 Full at full strength, so it doubles as
     * the eval bar instead of a second search contending for the single native session.
     * The returned token marks the bar as pending until the shared search's final snapshot.
     */
    private fun shareStudioBarWithMainSearch(pos: ChessPosition): Any {
        val target = pos.toFen() to pos.variant
        studioBarJob?.cancel()
        studioBarJob = null
        studioBarTarget = target
        _studioState.update { current ->
            val bar = current.barEvaluation
            if (bar != null && (bar.fen != target.first || bar.variant != target.second)) current.copy(barEvaluation = null) else current
        }
        return Any().also { studioBarSharedToken = it }
    }

    /** Live counterpart of [shareStudioBarWithMainSearch]. */
    private fun shareLiveBarWithMainSearch(fen: String) {
        liveBarJob?.cancel()
        liveBarJob = null
        liveBarTarget = fen
        _liveState.update { current ->
            val bar = current.barEvaluation
            if (bar != null && bar.fen != fen) current.copy(barEvaluation = null) else current
        }
    }

    private fun activeMaiaConfig(): MaiaPersonalityConfig {
        val active = doppelMaiaProfiles.value.firstOrNull { it.isActive }
        return active?.toMaiaConfig() ?: MaiaPersonalityConfig()
    }

    private fun effectivePitchFor(persona: NpcPersona): Float {
        val v = settings.value.voiceAdvanced
        return (persona.voicePitch * v.pitch).coerceIn(0.5f, 1.8f)
    }

    private fun effectiveRateFor(persona: NpcPersona): Float {
        val v = settings.value.voiceAdvanced
        val speedMul = settings.value.coachVoiceSpeedMultiplier
        return (persona.voiceRate * v.speechRate * speedMul).coerceIn(0.5f, 2.0f)
    }

    // =========================================================================
    // LIVE ARENA (WEBVIEW + COMMLINK + FLOATING HUD)
    // =========================================================================

    /**
     * Cancels every live analysis job (main search, eval bar, neural helper) and forgets
     * their anchors so a stale in-flight result can never publish over a newer decision.
     * Every toggle that changes live search policy must call this before restarting.
     */
    private fun cancelLiveAnalysisJobs() {
        liveAnalysisGeneration++
        liveEvalJob?.cancel()
        liveBarJob?.cancel()
        neuralLiveJob?.cancel()
        liveBarTarget = null
        neuralLivePredictionFen = null
        neuralLiveRequestedAnchor = null
    }

    fun selectLiveSite(site: LiveChessSite, botPractice: Boolean = false) {
        liveSessionGeneration++
        cancelLiveAnalysisJobs()
        lastLiveEvaluatedPos = null
        lastLiveEvaluatedEval = null
        livePositionHistory.clear()
        livePlayedUcis.clear()
        lastLiveRecognizedOpening = ""
        val targetUrl = if (botPractice) site.botPracticeUrl else site.playUrl
        activeLiveGameKey = LiveOriginPolicy.extractLiveGameKey(targetUrl)
        clearCoachConversation()
        _liveState.update {
            it.copy(
                activeSite = site,
                currentUrl = targetUrl,
                boardDetected = false,
                playerColorWhite = null,
                demandSquare = null,
                detectedHost = site.displayName,
                evaluation = null,
                barEvaluation = null,
                bookMoves = emptyList(),
                hangingMarkers = emptyList(),
                liveOpeningLabel = "",
                liveMoveFeedback = null,
                isEvaluating = false
            )
        }
        liveGameFinished = false
        updateLiveAnalysisPause()
        viewModelScope.launch { prefsStore.setSite(site.id) }
    }

    /**
     * Tracks full-page and SPA URL transitions inside the Live Arena WebView so switching
     * between live games isolates Coach chat history, live opening state, and move feedback.
     */
    fun onWebViewUrlChanged(url: String?): Boolean {
        val nextKey = LiveOriginPolicy.extractLiveGameKey(url) ?: return false
        val prevKey = activeLiveGameKey
        if (nextKey == prevKey) return false
        liveSessionGeneration++
        activeLiveGameKey = nextKey
        if (prevKey == null) return false
        cancelLiveAnalysisJobs()
        lastLiveEvaluatedPos = null
        lastLiveEvaluatedEval = null
        livePositionHistory.clear()
        livePlayedUcis.clear()
        lastLiveRecognizedOpening = ""
        clearCoachConversation()
        _liveState.update {
            it.copy(
                boardDetected = false,
                detectedFen = "",
                playerColorWhite = null,
                demandSquare = null,
                evaluation = null,
                barEvaluation = null,
                bookMoves = emptyList(),
                hangingMarkers = emptyList(),
                liveOpeningLabel = "",
                liveMoveFeedback = null,
                isEvaluating = false
            )
        }
        liveGameFinished = false
        updateLiveAnalysisPause()
        return true
    }

    fun setLiveHudExpanded(expanded: Boolean) {
        _liveState.update { it.copy(isHudExpanded = expanded) }
    }

    fun setLiveAnalysisPaused(paused: Boolean) {
        liveManuallyPaused = paused
        updateLiveAnalysisPause()
    }

    fun setLiveHostActive(active: Boolean) {
        liveHostActive = active
        updateLiveAnalysisPause()
    }

    private fun updateLiveAnalysisPause() {
        val paused = com.example.live.shouldPauseLive(liveManuallyPaused, liveHostActive, liveGameFinished)
        if (_liveAnalysisPaused.value == paused) return
        _liveAnalysisPaused.value = paused
        if (paused) {
            liveSessionGeneration++
            cancelLiveAnalysisJobs()
            coachStreamJob?.cancel()
            voiceEngine.stop()
            _latestPayload.value = null
            _latestCoachAlert.value = "Live analysis paused."
            lastLiveEvaluatedPos = null
            lastLiveEvaluatedEval = null
            livePositionHistory.clear()
            livePlayedUcis.clear()
            lastLiveRecognizedOpening = ""
            _liveState.update { it.clearedForAnalysisPause() }
        } else {
            val live = _liveState.value
            if (live.boardDetected && live.detectedFen.isNotBlank()) {
                evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
            }
        }
    }

    fun onWebViewBoardStatus(detected: Boolean, host: String, orientationChar: String) {
        if (!detected && _liveState.value.boardDetected) disconnectLiveSession()
        val safeHost = host.take(120)
        _liveState.update {
            val resolvedOrient = when (orientationChar) {
                "b" -> false
                "w" -> true
                else -> it.orientationWhite
            }
            it.copy(
                boardDetected = detected,
                // A visible board may be reported before its pieces can be parsed. Force the
                // first valid FEN through even if it matches a prior/default position.
                detectedFen = if (detected && !it.boardDetected) "" else it.detectedFen,
                detectedHost = safeHost.ifBlank { it.activeSite.displayName },
                orientationWhite = resolvedOrient
            )
        }
    }

    fun disconnectLiveSession() {
        liveSessionGeneration++
        cancelLiveAnalysisJobs()
        _liveState.update { it.clearedForDisconnect() }
    }

    fun onWebViewPlayerColor(colorChar: String) {
        val isWhite = when (colorChar.lowercase()) {
            "w" -> true
            "b" -> false
            else -> return
        }
        if (_liveState.value.playerColorWhite != isWhite) {
            _liveState.update { it.copy(playerColorWhite = isWhite) }
        }
    }

    fun onWebViewBoardState(fen: String, orientationChar: String, host: String) {
        // Everything here originates in third-party site JavaScript: validate strictly
        // with the shared FenValidation parser, reconcile side-to-move if a check frame
        // was misread, reject impossible piece counts, and normalize to canonical FEN
        // before it reaches the in-process native engine or arrow overlay matcher.
        val trimmed = fen.trim()
        if (trimmed.length !in 10..512) return
        val parsed = FenValidation.parse(trimmed, ChessVariant.STANDARD) ?: return
        val reconciled = FenValidation.reconcileObservedPosition(parsed) ?: return
        val canonicalFen = reconciled.toFen()
        val orientWhite = orientationChar != "b"
        if (liveGameFinished && canonicalFen.substringBefore(' ') == ChessBoardEngine.STANDARD_START_FEN.substringBefore(' ') &&
            _liveState.value.detectedFen.substringBefore(' ') != canonicalFen.substringBefore(' ')) {
            // Some sites start a rematch without changing the URL.
            _liveState.update { it.copy(boardDetected = false) }
            liveGameFinished = false
            updateLiveAnalysisPause()
        }
        val prev = _liveState.value
        if (canonicalFen == prev.detectedFen && prev.boardDetected) {
            // Decouple visual board flip from match restart / engine search cancellation (A.C.A.S. PR #136)
            if (prev.orientationWhite != orientWhite) {
                _liveState.update { it.copy(orientationWhite = orientWhite) }
            }
            return
        }
        evaluateLiveFen(canonicalFen, orientWhite, host.take(120), speakAlert = settings.value.autoSpeakCoach)
    }

    fun onWebViewBoardPress(square: String, fen: String) {
        val live = _liveState.value
        if (!settings.value.movesOnDemand || _liveAnalysisPaused.value || !live.boardDetected) return
        val parsed = FenValidation.parse(fen.trim(), ChessVariant.STANDARD) ?: return
        val observed = FenValidation.reconcileObservedPosition(parsed) ?: return
        if (observed.toFen() != live.detectedFen) return
        val selected = Square.fromAlgebraic(square) ?: return
        val pos = com.example.live.liveSearchPosition(observed, selected, false, observed.sideToMove)
        if (pos == null || ChessBoardEngine.generateLegalMoves(pos).none { it.from == selected }) {
            cancelLiveAnalysisJobs()
            _liveState.update { it.copy(demandSquare = null, evaluation = null, barEvaluation = null, bookMoves = emptyList(), isEvaluating = false) }
            return
        }
        _liveState.update { it.copy(demandSquare = selected, demandSequence = it.demandSequence + 1,
            evaluation = null, barEvaluation = null, bookMoves = emptyList()) }
        evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
    }

    fun evaluateLiveFen(
        fen: String,
        orientationWhite: Boolean,
        host: String,
        speakAlert: Boolean,
        forceUnrestricted: Boolean = false
    ) {
        if (_liveAnalysisPaused.value) {
            // Keep the current position for resume without starting any engine work.
            _liveState.update { it.clearedForAnalysisPause().copy(boardDetected = true, detectedFen = fen,
                orientationWhite = orientationWhite, detectedHost = host.ifBlank { it.activeSite.displayName }) }
            return
        }
        val prevState = _liveState.value
        val prevEvalCpWhite = prevState.barEvaluation?.scoreCpWhite ?: 0
        val parsedImmediate = runCatching { ChessBoardEngine.fromFen(fen, ChessVariant.STANDARD) }.getOrNull()
        val isNewStartPos = fen.startsWith("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR")
        if (isNewStartPos && !prevState.detectedFen.startsWith("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR")) {
            // Per-match Pena-style coach isolation + reset live move feedback on fresh match
            lastLiveEvaluatedPos = null
            lastLiveEvaluatedEval = null
            livePositionHistory.clear()
            livePlayedUcis.clear()
            lastLiveRecognizedOpening = ""
            clearCoachConversation()
        } else if (isNewStartPos) {
            livePlayedUcis.clear()
            lastLiveRecognizedOpening = ""
        } else if (parsedImmediate != null) {
            val targetBoard = fen.substringBefore(' ')
            val prevPos = livePositionHistory.lastOrNull() ?: lastLiveEvaluatedPos
            if (prevPos != null && prevPos.toFen().substringBefore(' ') != targetBoard) {
                val stepped = ChessBoardEngine.generateLegalMoves(prevPos).firstOrNull { mv ->
                    ChessBoardEngine.applyMove(prevPos, mv)?.toFen()?.substringBefore(' ') == targetBoard
                }
                if (stepped != null) {
                    if (livePlayedUcis.size < 300) livePlayedUcis.add(stepped.uci)
                } else {
                    val backIdx = livePositionHistory.indexOfLast { it.toFen().substringBefore(' ') == targetBoard }
                    if (backIdx >= 0) {
                        while (livePlayedUcis.size > backIdx) livePlayedUcis.removeAt(livePlayedUcis.lastIndex)
                    } else {
                        // Jumped to an unrelated position (e.g. puzzle or new live board)
                        livePlayedUcis.clear()
                        lastLiveRecognizedOpening = ""
                    }
                }
            }
        }
        val currentSettings = settings.value
        val effectivePlayerWhite = prevState.playerColorWhite ?: orientationWhite
        val baseViewerColor = if (effectivePlayerWhite) PieceColor.WHITE else PieceColor.BLACK
        val viewerColor = if (currentSettings.reverseSideMode) baseViewerColor.opposite() else baseViewerColor
        val immediateHanging = if (parsedImmediate != null && currentSettings.showHangingPieces) {
            BoardTacticalAnalyzer.findHangingPieces(parsedImmediate, viewerColor)
        } else emptyList()
        val immediateOpening = if (parsedImmediate != null) {
            val rec = OpeningExplorer.recognize(livePlayedUcis, parsedImmediate)
            when {
                isNewStartPos && rec != null -> "${rec.eco} · ${rec.name}"
                rec != null && rec.eco != "—" -> "${rec.eco} · ${rec.name}".also { lastLiveRecognizedOpening = it }
                lastLiveRecognizedOpening.isNotEmpty() -> lastLiveRecognizedOpening
                else -> ""
            }
        } else if (isNewStartPos) "" else lastLiveRecognizedOpening

        _liveState.update {
            it.copy(
                boardDetected = true,
                detectedFen = fen,
                orientationWhite = orientationWhite,
                detectedHost = host.ifBlank { it.activeSite.displayName },
                isEvaluating = true,
                // On a same-FEN mode change do not leave a previous Stockfish-only
                // suggestion visible while Fusion waits for a fresh Maia policy.
                evaluation = if (forceUnrestricted || it.detectedFen != fen || isMaiaFusionFor(ChessVariant.STANDARD, currentSettings)) null else it.evaluation,
                barEvaluation = if (forceUnrestricted || it.detectedFen != fen) null else it.barEvaluation,
                bookMoves = emptyList(),
                hangingMarkers = immediateHanging,
                liveOpeningLabel = immediateOpening,
                liveMoveFeedback = null,
                demandSquare = if (it.detectedFen == fen) it.demandSquare else null
            )
        }

        // A new observed board is a new question for the neural helper.
        cancelLiveAnalysisJobs()
        val analysisGeneration = liveAnalysisGeneration
        liveEvalJob = viewModelScope.launch {
            val liveSettings = settings.value
            val s = if (forceUnrestricted) liveSettings.copy(movesOnDemand = false) else liveSettings
            val observed = ChessBoardEngine.fromFen(fen, ChessVariant.STANDARD)
            val demandSelection = _liveState.value.demandSquare
            val demandSequence = _liveState.value.demandSequence
            val basePerspective = if (_liveState.value.playerColorWhite ?: orientationWhite) PieceColor.WHITE else PieceColor.BLACK
            val perspective = if (s.reverseSideMode) basePerspective.opposite() else basePerspective
            if (!s.movesOnDemand && !com.example.live.shouldSearchLiveTurn(
                    s.onlyCalculateOwnTurn, observed.sideToMove == perspective, s.showPremoveArrow, s.showOpponentMoveGuess)) {
                if (livePositionHistory.lastOrNull()?.toFen() != fen) {
                    livePositionHistory.addLast(observed)
                    while (livePositionHistory.size > 80) livePositionHistory.removeFirst()
                }
                _liveState.update { if (it.detectedFen == fen) it.copy(evaluation = null, barEvaluation = null,
                    bookMoves = emptyList(), isEvaluating = false) else it }
                return@launch
            }
            val pos = com.example.live.liveSearchPosition(observed, if (s.movesOnDemand) demandSelection else null,
                s.liveAlwaysMyTurn && !s.movesOnDemand, perspective)
            if (pos == null || (s.movesOnDemand && demandSelection == null)) {
                _liveState.update { if (it.detectedFen == fen) it.copy(evaluation = null, barEvaluation = null,
                    bookMoves = emptyList(), isEvaluating = false) else it }
                return@launch
            }
            val hypothetical = pos.sideToMove != observed.sideToMove
            val demandMoves = if (s.movesOnDemand) {
                val selected = demandSelection
                val moves = ChessBoardEngine.generateLegalMoves(pos).filter { it.from == selected }.map { it.uci }
                val uciAvailable = s.engineProfiles.any { it.enabled && (it.kind == EngineKind.NATIVE_STOCKFISH_UCI ||
                    (it.kind == EngineKind.EXTERNAL_WS && (it.wsUrl.startsWith("ws://") || it.wsUrl.startsWith("wss://")))) }
                val unsupported = !uciAvailable && !isMaiaFusionFor(ChessVariant.STANDARD, s) && !isMaiaPrimaryFor(ChessVariant.STANDARD, s)
                if (moves.isEmpty() || unsupported) {
                    _liveState.update { if (it.detectedFen == fen) it.copy(evaluation = null, barEvaluation = null,
                        bookMoves = emptyList(), isEvaluating = false,
                        maiaStatusLine = if (selected != null && unsupported)
                            "Moves on demand requires an enabled UCI engine, Maia primary, or Fusion." else null) else it }
                    return@launch
                }
                moves
            } else emptyList()

            // Infer last played move between prior live position and current position for Live Move Feedback
            val inferredMove = lastLiveEvaluatedPos?.let { prevPos ->
                if (prevPos.toFen() != fen) {
                    ChessBoardEngine.generateLegalMoves(prevPos).firstOrNull { mv ->
                        ChessBoardEngine.applyMove(prevPos, mv)?.toFen()?.substringBefore(' ') == fen.substringBefore(' ')
                    }?.let { mv ->
                        Triple(prevPos.sideToMove, mv, ChessBoardEngine.moveToSan(prevPos, mv))
                    }
                } else null
            }
            val priorEvalSnapshot = lastLiveEvaluatedEval

            // Start evaluation immediately; moveDisplayDelayMs holds visual reveal in LiveArenaScreen.
            val book = activeOpeningBook
            val immediateBook = if (!s.movesOnDemand && !hypothetical && book != null && s.showOpeningBookArrows) {
                withContext(Dispatchers.Default) { book.lookup(pos) }
            } else emptyList()
            if (_liveState.value.detectedFen != fen) return@launch
            if (book === activeOpeningBook && settings.value.showOpeningBookArrows) {
                _liveState.update { if (it.detectedFen == fen) it.copy(bookMoves = immediateBook) else it }
            }
            val bookHit = immediateBook.firstOrNull()?.uci ?: repository.lookupBookMoveUci(fen)
            if (isNewStartPos) {
                livePositionHistory.clear()
            }
            // A repeated analysis of the same observed FEN must not count the current
            // position again as a previous occurrence.
            val historySnapshot = livePositionHistory.toList().let {
                if (it.lastOrNull()?.toFen() == fen) it.dropLast(1) else it
            }
            if (livePositionHistory.lastOrNull()?.toFen() != fen) {
                livePositionHistory.addLast(observed)
                while (livePositionHistory.size > 80) livePositionHistory.removeFirst()
            }

            val useMaiaPrimary = isMaiaPrimaryFor(ChessVariant.STANDARD, s)
            val useMaiaBar = usesMaiaEvalBarFor(ChessVariant.STANDARD, s)
            // Live uses the active analysis score for the bar: never start a competing
            // Full Stockfish search for a different engine or a rapid board update.
            if (!useMaiaBar) shareLiveBarWithMainSearch(fen)
            else _liveState.update { it.copy(barEvaluation = null) }

            if (useMaiaPrimary) {
                // Primary engine role: Maia draws ranked solid arrows (#1–#3) directly
                // without waiting on or running Stockfish for main arrow analysis.
                neuralLivePredictionFen = fen
                neuralLiveRequestedAnchor = null
                val rawPrediction = neuralPrediction(pos, evaluation = null, perspective,
                    if (hypothetical) emptyList() else historySnapshot, forceCurrent = true)
                if (_liveState.value.detectedFen != fen || (s.movesOnDemand &&
                        (_liveState.value.demandSquare != demandSelection || _liveState.value.demandSequence != demandSequence))) return@launch
                val predicted = if (s.movesOnDemand) rawPrediction?.let { raw ->
                    val matching = raw.topMoves.filter { it.move.uci in demandMoves }
                    if (matching.isEmpty()) null else raw.copy(topMoves = matching)
                } else rawPrediction
                val currentBar = if (hypothetical || s.movesOnDemand) null else _liveState.value.barEvaluation?.takeIf { it.fen == fen }
                val primaryEval = if (predicted != null) {
                    buildMaiaPrimaryEvaluation(pos, perspective, predicted, if (s.movesOnDemand || hypothetical) null else bookHit, currentBar)
                        .let { if (s.movesOnDemand || hypothetical) it.copy(fen = fen, maiaWinProbWhite = null) else it.copy(fen = fen) }
                } else {
                    EngineEvaluation(
                        fen = fen,
                        variant = ChessVariant.STANDARD,
                        depth = 0,
                        nodesEvaluated = 0L,
                        scoreCpWhite = currentBar?.scoreCpWhite ?: 0,
                        mateIn = currentBar?.mateIn,
                        activeEngineNames = listOf(_neuralMaiaSelection.value.label),
                        bookHitMoveUci = bookHit
                    )
                }
                _liveState.update {
                    if (it.detectedFen != fen) it
                    else it.copy(
                        evaluation = primaryEval,
                        barEvaluation = if (!hypothetical && !s.movesOnDemand && !useMaiaBar && predicted != null) primaryEval else null,
                        isEvaluating = false,
                        maiaStatusLine = if (predicted != null) null else it.maiaStatusLine
                    )
                }
                if (hypothetical || s.movesOnDemand) return@launch
                val coachEval = if (useMaiaBar) {
                    primaryEval
                } else {
                    liveBarJob?.join()
                    if (_liveState.value.detectedFen != fen) return@launch
                    _liveState.value.barEvaluation?.takeIf { it.fen == fen } ?: primaryEval
                }
                val payload = buildCoachPayload(
                    pos = pos,
                    eval = coachEval,
                    prevEvalCpWhite = prevEvalCpWhite,
                    lastMoveSan = "Live board move",
                    moveQuality = if (bookHit != null) MoveQuality.BOOK else MoveQuality.GOOD
                )
                _latestPayload.value = payload
                streamCoachFromPayload(
                    payload = payload,
                    forceSpeak = speakAlert && s.voiceAdvanced.autoSpeakMove,
                    siteLabel = host.ifBlank { _liveState.value.activeSite.displayName },
                    sourceEval = coachEval
                )
                return@launch
            }

            // In companion overlay or Fusion mode, when predicting the current side to move,
            // launch Maia immediately in parallel instead of waiting for Stockfish's first PV line.
            val useLiveFusion = isMaiaFusionFor(ChessVariant.STANDARD, s)
            if (useLiveFusion && !neuralMaia.selected()) onNeuralMaiaUnavailable("Fusion α requires a selected Maia 3 model.")
            // A restricted or hypothetical Fusion search must blend the matching Maia policy;
            // never expose the underlying Stockfish-only lines if policy is unavailable.
            val specialFusionPrediction = if (useLiveFusion && (s.movesOnDemand || hypothetical)) {
                val raw = neuralPrediction(pos, evaluation = null, perspective,
                    if (hypothetical) emptyList() else historySnapshot, forceCurrent = true)
                val moves = if (s.movesOnDemand) raw?.topMoves?.filter { it.move.uci in demandMoves } else raw?.topMoves
                if (raw == null || moves.isNullOrEmpty()) {
                    _liveState.update { if (it.detectedFen == fen) it.copy(evaluation = null, isEvaluating = false) else it }
                    return@launch
                }
                raw.copy(topMoves = moves)
            } else null
            if (!s.movesOnDemand && !hypothetical && neuralMaia.selected() && (useLiveFusion || neuralMaia.predictsCurrentPosition() || pos.sideToMove != perspective)) {
                neuralLivePredictionFen = fen
                neuralLiveRequestedAnchor = null
                neuralLiveJob = viewModelScope.launch {
                    val predicted = neuralPrediction(pos, evaluation = null, perspective, historySnapshot, forceCurrent = useLiveFusion)
                        ?: return@launch
                    attachLiveNeuralPrediction(fen, anchorBestMoveUci = null, predicted)
                }
            }

            var finalEval: EngineEvaluation? = null
            var searchFailure: String? = null
            // Keep live native Stockfish threads (<=2) and hash (<=64 MB) aligned with
            // barProfile while Chromium WebView(s) are live so alternating bar/main searches
            // do not free & reallocate ThreadPool/SharedHistories/TT mid-game.
            // In Fusion mode request the configured number of candidate PV lines.
            val (liveThreadCap, liveHashCap) = interactiveBudget(conserveMemory = true)
            val liveProfiles = (if (neuralMaia.selected()) s.engineProfiles.filterNot {
                it.kind == EngineKind.MAIA_HUMAN || (useLiveFusion && it.kind in setOf(EngineKind.EXTERNAL_WS, EngineKind.LICHESS_CLOUD))
            } else s.engineProfiles).map { profile ->
                    var adjusted = if (profile.kind == EngineKind.NATIVE_STOCKFISH_UCI &&
                        (profile.threads > liveThreadCap || profile.hashMb > liveHashCap)
                    ) {
                        profile.copy(
                            threads = profile.threads.coerceAtMost(liveThreadCap),
                            hashMb = profile.hashMb.coerceAtMost(liveHashCap)
                        )
                    } else profile
                    if (useLiveFusion && adjusted.enabled && adjusted.kind == EngineKind.NATIVE_STOCKFISH_UCI) {
                        adjusted = FusionBlender.fusionSearchProfile(adjusted, s.fusionAlpha, ChessBoardEngine.generateLegalMoves(pos).size)
                    }
                    if (s.movesOnDemand) adjusted = if (adjusted.kind == EngineKind.NATIVE_STOCKFISH_UCI || adjusted.kind == EngineKind.EXTERNAL_WS)
                        adjusted.copy(searchMoves = demandMoves) else adjusted.copy(enabled = false)
                    adjusted
                }
            engineCoordinator.evaluatePositionStream(
                pos = pos,
                // Keep heuristic MAIA_HUMAN available when no neural model is selected;
                // exclude it while neural Maia is active so the two do not compete.
                profiles = liveProfiles,
                maiaConfig = activeMaiaConfig(),
                bookHitUci = if (s.movesOnDemand || hypothetical) null else bookHit,
                perspective = perspective,
                globalContemptCp = s.engineBoardTweaks.globalContemptCp,
                moveOverheadMs = s.engineBoardTweaks.moveOverheadMs,
                premoveSafetyThresholdCp = s.engineBoardTweaks.premoveSafetyThresholdCp,
                positionHistory = if (hypothetical) emptyList() else historySnapshot,
                fusionStockfish = if (useLiveFusion) s.fusionAlpha else null,
                restrictedMoves = demandMoves
            ).collect { update ->
                if (_liveAnalysisPaused.value || _liveState.value.detectedFen != fen ||
                    (s.movesOnDemand && (_liveState.value.demandSquare != demandSelection ||
                        _liveState.value.demandSequence != demandSequence))) return@collect
                if (update.failureReason != null) {
                    searchFailure = update.failureReason
                    return@collect
                }
                // Keep overlay identity tied to the observed board while the engine searches
                // a hypothetical side-to-move; never treat that score as the real-position bar.
                val blended = if (specialFusionPrediction != null) update.evaluation.withNeuralMerged(
                    pos.sideToMove, specialFusionPrediction, applyFusion = true, sampleFusion = update.isFinal,
                    allowedMoves = if (s.movesOnDemand) demandMoves.toSet() else null
                ) else update.evaluation
                val eval = if (hypothetical) blended.copy(fen = fen) else blended
                // Reply mode on our own turn needs the engine's leading move first.
                // A Maia failure must never abort the engine stream below.
                if (!s.movesOnDemand && !hypothetical && neuralMaia.selected() && neuralLiveJob?.isActive != true && neuralLivePredictionFen != fen &&
                    eval.pvLines.isNotEmpty()
                ) {
                    val anchor = neuralAnchorBestMoveUci(pos, eval, perspective)
                    neuralLivePredictionFen = fen
                    neuralLiveRequestedAnchor = anchor
                    neuralLiveJob = viewModelScope.launch {
                        val predicted = neuralPrediction(pos, eval, perspective, historySnapshot)
                            ?: return@launch
                        attachLiveNeuralPrediction(fen, anchor, predicted)
                    }
                }
                _liveState.update {
                    if (it.detectedFen != fen) it
                    else it.copy(
                        evaluation = if (com.example.live.shouldPublishLiveEngineUpdate(s.liveOnlyTopMoves, update.isFinal))
                            if (specialFusionPrediction != null) eval else eval.withCachedNeuralArrow(pos, perspective, sampleFusion = update.isFinal) else null,
                        isEvaluating = !update.isFinal,
                        barEvaluation = if (hypothetical || s.movesOnDemand) null else if (!useMaiaBar && eval.depth > 0) eval else it.barEvaluation
                    )
                }
                if (update.isFinal) {
                    finalEval = eval
                    if (useLiveFusion) {
                        val pending = neuralLiveJob
                        // This is an untimed analysis request. The Stockfish profile's
                        // movetime is its internal search budget, not a Fusion go deadline.
                        val wait = FusionBlender.maiaWaitForAnalysis(s.fusionAlpha.maiaWaitMs)
                        if (pending?.isActive == true) {
                            if (wait == 0L) {
                                pending.cancel()
                                onNeuralMaiaUnavailable("Fusion α: Maia did not respond within the wait limit.")
                            } else viewModelScope.launch {
                                delay(wait)
                                if (neuralLiveJob === pending && pending.isActive && _liveState.value.detectedFen == fen) {
                                    pending.cancel()
                                    onNeuralMaiaUnavailable("Fusion α: Maia did not respond within the wait limit.")
                                }
                            }
                        }
                    }
                }
            }

            val eval = finalEval ?: run {
                // An interim PV is not a completed answer. A superseded search must not
                // erase a newer same-FEN request (or another demand-square selection).
                currentCoroutineContext().ensureActive()
                if (analysisGeneration == liveAnalysisGeneration) {
                    _liveState.update { it.clearIncompleteSearch(fen, if (s.movesOnDemand) demandSequence else null) }
                    _statusBanner.value = searchFailure ?: "Analysis did not complete. Please retry."
                }
                return@launch
            }
            if (_liveState.value.detectedFen != fen) return@launch
            // Restricted or hypothetical lines are not evaluations of the played position.
            if (hypothetical || s.movesOnDemand) return@launch
            // Compute instant Live Move Feedback badge (A.C.A.S. v2.6)
            val computedFeedback = if (s.showMoveQualityBadges && inferredMove != null && priorEvalSnapshot != null) {
                val (mover, mv, san) = inferredMove
                BoardTacticalAnalyzer.classifyLiveMove(mover, priorEvalSnapshot, eval, mv.uci)?.let { (q, loss) ->
                    LiveMoveFeedback(
                        moveUci = mv.uci,
                        moveSan = san,
                        targetSquare = mv.to,
                        quality = q,
                        cpLoss = loss
                    )
                }
            } else null
            if (!eval.isMaiaPrimary && eval.depth > 0) {
                lastLiveEvaluatedPos = pos
                lastLiveEvaluatedEval = eval
            }
            if (computedFeedback != null) {
                _liveState.update {
                    if (it.detectedFen != fen) it else it.copy(liveMoveFeedback = computedFeedback)
                }
            }
            if (neuralMaia.selected() && eval.pvLines.isNotEmpty()) {
                val finalAnchor = neuralAnchorBestMoveUci(pos, eval, perspective)
                if (neuralLivePredictionFen != fen || neuralLiveRequestedAnchor != finalAnchor) {
                    neuralLivePredictionFen = fen
                    neuralLiveRequestedAnchor = finalAnchor
                    neuralLiveJob?.cancel()
                    neuralLiveJob = viewModelScope.launch {
                        val predicted = neuralPrediction(pos, eval, perspective, historySnapshot) ?: return@launch
                        attachLiveNeuralPrediction(fen, finalAnchor, predicted)
                    }
                }
            }

            val coachEval = if (useMaiaBar) {
                eval.withCachedNeuralArrow(pos, perspective)
            } else {
                liveBarJob?.join()
                if (_liveState.value.detectedFen != fen) return@launch
                _liveState.value.barEvaluation?.takeIf { it.fen == fen } ?: eval
            }
            if (_liveState.value.detectedFen != fen) return@launch
            val payload = buildCoachPayload(
                pos = pos,
                eval = coachEval,
                prevEvalCpWhite = prevEvalCpWhite,
                lastMoveSan = "Live board move",
                moveQuality = if (bookHit != null) MoveQuality.BOOK else MoveQuality.GOOD
            )
            _latestPayload.value = payload

            if ((s.ttsAnnouncePremove || s.voiceAdvanced.autoSpeakPremove) && !coachEval.premoveSpoken.isNullOrBlank() && speakAlert && !voiceEngine.isMuted.value) {
                val topSpoken = coachEval.pvLines.firstOrNull()?.bestMoveSpoken ?: "best move"
                val persona = currentPersona()
                voiceEngine.speakStreamChunk(
                    sentence = "$topSpoken. Premove ${coachEval.premoveSpoken}.",
                    flushPrevious = true,
                    pitch = effectivePitchFor(persona),
                    rate = effectiveRateFor(persona),
                    speakerId = persona.neuralSpeakerId
                )
            } else {
                streamCoachFromPayload(
                    payload = payload,
                    forceSpeak = speakAlert && s.voiceAdvanced.autoSpeakMove,
                    siteLabel = host.ifBlank { _liveState.value.activeSite.displayName },
                    sourceEval = coachEval
                )
            }
        }
    }

    fun syncLiveBoardToStudio() {
        val fen = _liveState.value.detectedFen
        if (loadFenIntoStudio(fen)) _statusBanner.value = "Loaded live position into Analysis Studio"
    }

    // =========================================================================
    // ANALYSIS STUDIO (CHESSGROUNDX + 9 VARIANTS)
    // =========================================================================

    fun currentStudioBot(): ChessBotProfile = ChessBotRoster.byId(_studioState.value.selectedBotId)

    private fun greetingForBot(botId: String): String {
        if (botId == MaiaMoveSampler.NEURAL_MAIA_BOT_ID) {
            val sel = _neuralMaiaSelection.value
            return if (sel.isSelected) {
                "${sel.label}: Ready for a human-like game! Good luck."
            } else {
                "Select a Maia 3, DoppelMaia, or bundled Maia model in AI Lab to play offline."
            }
        }
        return ChessBotRoster.byId(botId).greeting
    }

    private fun botDisplayTitle(botId: String): String {
        if (botId == MaiaMoveSampler.NEURAL_MAIA_BOT_ID) {
            val sel = _neuralMaiaSelection.value
            return if (sel.isSelected) sel.label else "Neural Maia"
        }
        val bot = ChessBotRoster.byId(botId)
        return "${bot.name} (${bot.rating})"
    }

    // Called on the main dispatcher both by the ticker and immediately before a move,
    // so the time since the last tick is charged to the player who actually used it.
    private fun settleStudioClock(): Boolean {
        val cur = _studioState.value
        if (cur.playMode == StudioPlayMode.ANALYZE || !cur.botTimeControl.isTimed ||
            cur.gameResultText != null || studioClockJob?.isActive != true) return cur.gameResultText == null
        val now = android.os.SystemClock.elapsedRealtime()
        val delta = (now - studioClockLastTickMs).coerceAtLeast(0L)
        studioClockLastTickMs = now
        val whiteTurn = cur.position.sideToMove == PieceColor.WHITE
        val nextWhite = if (whiteTurn) (cur.whiteClockMs - delta).coerceAtLeast(0L) else cur.whiteClockMs
        val nextBlack = if (!whiteTurn) (cur.blackClockMs - delta).coerceAtLeast(0L) else cur.blackClockMs
        if ((whiteTurn && nextWhite == 0L) || (!whiteTurn && nextBlack == 0L)) {
            val winner = if (whiteTurn) PieceColor.BLACK else PieceColor.WHITE
            val res = if (winner == PieceColor.WHITE) "1-0" else "0-1"
            val msg = "${winner.displayName()} wins on time!"
            studioBotJob?.cancel()
            _studioState.update {
                it.copy(whiteClockMs = nextWhite, blackClockMs = nextBlack,
                    isBotThinking = false, queuedPremove = null,
                    gameStatus = GameStatus(GameTermination.TIMEOUT, winner, msg, res),
                    gameResultText = msg, botStatusLine = msg)
            }
            return false
        }
        _studioState.update { it.copy(whiteClockMs = nextWhite, blackClockMs = nextBlack) }
        return true
    }

    private fun restartStudioClockIfNeeded() {
        studioClockJob?.cancel()
        val snap = _studioState.value
        if (snap.playMode == StudioPlayMode.ANALYZE || !snap.botTimeControl.isTimed || snap.gameResultText != null) return
        studioClockLastTickMs = android.os.SystemClock.elapsedRealtime()
        studioClockJob = viewModelScope.launch {
            while (true) {
                delay(200L)
                if (!settleStudioClock()) break
            }
        }
    }

    fun setStudioPlayMode(mode: StudioPlayMode) {
        if (!MatchSelectionGuards.modeChanges(_studioState.value.playMode, mode)) return
        studioBotJob?.cancel()
        studioClockJob?.cancel()
        val prev = _studioState.value
        val startPos = ChessBoardEngine.initialPosition(prev.variant)
        val greeting = when (mode) {
            StudioPlayMode.ANALYZE -> ""
            StudioPlayMode.PLAY_BOT -> greetingForBot(prev.selectedBotId)
            StudioPlayMode.PLAY_COACH -> "${currentPersona().name}: Let's spar vs ${botDisplayTitle(prev.selectedBotId)}! I'll coach every move and flag blunders."
        }
        val initialClock = prev.botTimeControl.initialMs
        clearCoachConversation()
        _studioState.value = StudioUiState(
            variant = prev.variant,
            position = startPos,
            boardFlipped = if (mode == StudioPlayMode.ANALYZE) false else !prev.playerColorWhite,
            opening = OpeningExplorer.recognize(emptyList(), startPos),
            capturedDelta = ChessBoardEngine.computeCapturedDelta(startPos),
            playMode = mode,
            selectedBotId = prev.selectedBotId,
            playerColorWhite = prev.playerColorWhite,
            botTimeControl = prev.botTimeControl,
            whiteClockMs = initialClock,
            blackClockMs = initialClock,
            maiaTemperature = prev.maiaTemperature,
            maiaTopP = prev.maiaTopP,
            maiaOpeningVariety = prev.maiaOpeningVariety,
            maiaHumanPauses = prev.maiaHumanPauses,
            botStatusLine = greeting
        )
        evaluateStudioPosition(speakAlert = false)
        triggerBotTurnIfNeeded()
    }

    fun selectStudioBot(botId: String) {
        val prev = _studioState.value
        val isNeural = botId == MaiaMoveSampler.NEURAL_MAIA_BOT_ID
        val resolvedId = if (isNeural) MaiaMoveSampler.NEURAL_MAIA_BOT_ID else ChessBotRoster.byId(botId).id
        val nextVariant = if (isNeural && prev.variant != ChessVariant.STANDARD) ChessVariant.STANDARD else prev.variant
        val nextMode = if (prev.playMode == StudioPlayMode.ANALYZE) StudioPlayMode.PLAY_BOT else prev.playMode
        if (!MatchSelectionGuards.botChanges(prev.selectedBotId, resolvedId, prev.playMode, nextVariant != prev.variant)) return
        studioBotJob?.cancel()
        studioClockJob?.cancel()
        val startPos = ChessBoardEngine.initialPosition(nextVariant)
        val initialClock = prev.botTimeControl.initialMs
        clearCoachConversation()
        _studioState.value = StudioUiState(
            variant = nextVariant,
            position = startPos,
            boardFlipped = !prev.playerColorWhite,
            opening = OpeningExplorer.recognize(emptyList(), startPos),
            capturedDelta = ChessBoardEngine.computeCapturedDelta(startPos),
            playMode = nextMode,
            selectedBotId = resolvedId,
            playerColorWhite = prev.playerColorWhite,
            botTimeControl = prev.botTimeControl,
            whiteClockMs = initialClock,
            blackClockMs = initialClock,
            maiaTemperature = prev.maiaTemperature,
            maiaTopP = prev.maiaTopP,
            maiaOpeningVariety = prev.maiaOpeningVariety,
            maiaHumanPauses = prev.maiaHumanPauses,
            botStatusLine = greetingForBot(resolvedId)
        )
        _statusBanner.value = "Match vs ${botDisplayTitle(resolvedId)} started"
        evaluateStudioPosition(speakAlert = false)
        triggerBotTurnIfNeeded()
    }

    fun setStudioPlayerColor(playWhite: Boolean) {
        val prev = _studioState.value
        if (!MatchSelectionGuards.colorChanges(prev.playerColorWhite, playWhite)) return
        studioBotJob?.cancel()
        studioClockJob?.cancel()
        val startPos = ChessBoardEngine.initialPosition(prev.variant)
        val initialClock = prev.botTimeControl.initialMs
        clearCoachConversation()
        _studioState.value = StudioUiState(
            variant = prev.variant,
            position = startPos,
            boardFlipped = !playWhite,
            opening = OpeningExplorer.recognize(emptyList(), startPos),
            capturedDelta = ChessBoardEngine.computeCapturedDelta(startPos),
            playMode = prev.playMode,
            selectedBotId = prev.selectedBotId,
            playerColorWhite = playWhite,
            botTimeControl = prev.botTimeControl,
            whiteClockMs = initialClock,
            blackClockMs = initialClock,
            maiaTemperature = prev.maiaTemperature,
            maiaTopP = prev.maiaTopP,
            maiaOpeningVariety = prev.maiaOpeningVariety,
            maiaHumanPauses = prev.maiaHumanPauses,
            botStatusLine = if (prev.playMode == StudioPlayMode.ANALYZE) "" else greetingForBot(prev.selectedBotId)
        )
        evaluateStudioPosition(speakAlert = false)
        triggerBotTurnIfNeeded()
    }

    fun setBotTimeControl(tc: BotTimeControl) {
        if (!MatchSelectionGuards.timeControlChanges(_studioState.value.botTimeControl, tc)) return
        studioClockJob?.cancel()
        _studioState.update { st ->
            st.copy(
                botTimeControl = tc,
                whiteClockMs = tc.initialMs,
                blackClockMs = tc.initialMs
            )
        }
        restartStudioClockIfNeeded()
    }

    fun setMaiaBotVariety(temperature: Float, topP: Float = _studioState.value.maiaTopP) {
        _studioState.update {
            it.copy(
                maiaTemperature = temperature.coerceIn(0f, 2.0f),
                maiaTopP = topP.coerceIn(0.1f, 1.0f)
            )
        }
    }

    fun setMaiaOpeningVariety(enabled: Boolean) {
        _studioState.update { it.copy(maiaOpeningVariety = enabled) }
    }

    fun setMaiaHumanPauses(enabled: Boolean) {
        _studioState.update { it.copy(maiaHumanPauses = enabled) }
    }

    /**
     * Jumps straight into an offline Bot/Maia match starting from [pos] (used by Analysis Studio,
     * Visual Board Editor, and Game Review "Play From Here").
     */
    fun playFromPosition(
        pos: ChessPosition,
        playerWhite: Boolean = pos.sideToMove == PieceColor.WHITE,
        preferNeuralMaia: Boolean = false
    ) {
        studioBotJob?.cancel()
        studioClockJob?.cancel()
        val prev = _studioState.value
        val botId = if (preferNeuralMaia && pos.variant == ChessVariant.STANDARD && neuralMaia.selected()) {
            MaiaMoveSampler.NEURAL_MAIA_BOT_ID
        } else if (prev.selectedBotId == MaiaMoveSampler.NEURAL_MAIA_BOT_ID && pos.variant != ChessVariant.STANDARD) {
            "bot_nelson"
        } else {
            prev.selectedBotId
        }
        val status = ChessBoardEngine.evaluateGameStatus(pos, emptyList())
        val initialClock = prev.botTimeControl.initialMs
        clearCoachConversation()
        _boardWorkspaceMode.value = BoardWorkspaceMode.PLAY
        _studioState.value = StudioUiState(
            variant = pos.variant,
            position = pos,
            boardFlipped = !playerWhite,
            opening = OpeningExplorer.recognize(emptyList(), pos),
            capturedDelta = ChessBoardEngine.computeCapturedDelta(pos),
            playMode = StudioPlayMode.PLAY_BOT,
            selectedBotId = botId,
            playerColorWhite = playerWhite,
            botTimeControl = prev.botTimeControl,
            whiteClockMs = initialClock,
            blackClockMs = initialClock,
            maiaTemperature = prev.maiaTemperature,
            maiaTopP = prev.maiaTopP,
            maiaOpeningVariety = prev.maiaOpeningVariety,
            maiaHumanPauses = prev.maiaHumanPauses,
            gameStatus = status,
            gameResultText = if (status.isOver) status.message else null,
            botStatusLine = "Playing from custom position vs ${botDisplayTitle(botId)}"
        )
        _statusBanner.value = "Playing from position vs ${botDisplayTitle(botId)}"
        evaluateStudioPosition(speakAlert = false)
        triggerBotTurnIfNeeded()
    }

    fun queueRecommendedPremoveInStudio() {
        val st = _studioState.value
        if (st.playMode == StudioPlayMode.ANALYZE || isPlayersTurnInStudio(st)) {
            _statusBanner.value = "Premoves can only be queued on the opponent's turn"
            return
        }
        val pmUci = st.evaluation?.premoveUci ?: return
        val pmMove = ChessMove.fromUci(pmUci) ?: return
        _studioState.update { it.copy(queuedPremove = pmMove) }
        _statusBanner.value = "Queued premove ${st.evaluation.premoveSan ?: pmUci}"
    }

    fun clearQueuedPremove() {
        _studioState.update { it.copy(queuedPremove = null) }
    }

    fun requestCoachHint() {
        val st = _studioState.value
        val eval = st.evaluation ?: return
        if (eval.fen != st.position.toFen()) return
        val top = eval.pvLines.firstOrNull() ?: return
        val moveUci = top.movesUci.firstOrNull() ?: return
        val move = ChessMove.fromUci(moveUci) ?: return
        val persona = currentPersona()
        val hintMsg = "${persona.name} Hint: Try ${top.movesSan.firstOrNull() ?: moveUci} (${top.formattedScore})."
        _studioState.update {
            it.copy(
                selectedSquare = move.from,
                legalTargetsForSelected = listOf(move.to),
                botStatusLine = hintMsg
            )
        }
        _latestCoachAlert.value = hintMsg
        if (!voiceEngine.isMuted.value) {
            voiceEngine.speakStreamChunk(
                sentence = "Hint: play ${top.bestMoveSpoken}.",
                flushPrevious = true,
                pitch = effectivePitchFor(persona),
                rate = effectiveRateFor(persona),
                speakerId = persona.neuralSpeakerId
            )
        }
    }

    fun retryLastBlunder() {
        settleStudioClock()
        studioBotJob?.cancel()
        val st = _studioState.value
        val isBotMatch = st.playMode != StudioPlayMode.ANALYZE
        val playerColor = if (st.playerColorWhite) PieceColor.WHITE else PieceColor.BLACK
        var posHist = st.positionHistory
        var moveHist = st.moveHistory
        var curPos = st.position
        var steps = 0
        while (posHist.isNotEmpty() && steps < 2) {
            curPos = posHist.last()
            posHist = posHist.dropLast(1)
            moveHist = moveHist.dropLast(1)
            steps++
            if (!isBotMatch || curPos.sideToMove == playerColor) break
        }
        val restoredLast = moveHist.lastOrNull()?.uci?.let { ChessMove.fromUci(it) }
        _studioState.update {
            it.copy(
                position = curPos,
                positionHistory = posHist,
                moveHistory = moveHist,
                lastMove = restoredLast,
                selectedSquare = null,
                legalTargetsForSelected = emptyList(),
                pendingPromotion = null,
                isBotThinking = false,
                queuedPremove = null,
                coachRetryPrompt = null,
                gameStatus = GameStatus(),
                importedPgnResult = null,
                gameResultText = null,
                botStatusLine = "${currentPersona().name}: Good call taking that back—find the stronger move!",
                opening = OpeningExplorer.recognize(moveHist.map { m -> m.uci }, curPos),
                capturedDelta = ChessBoardEngine.computeCapturedDelta(curPos)
            )
        }
        soundEngine.play(ChessSoundEvent.MOVE, settings.value.selectedSoundPackId)
        restartStudioClockIfNeeded()
        evaluateStudioPosition(speakAlert = false)
        triggerBotTurnIfNeeded()
    }

    fun selectVariant(variant: ChessVariant) {
        studioBotJob?.cancel()
        studioClockJob?.cancel()
        val prev = _studioState.value
        val resolvedBot = if (prev.selectedBotId == MaiaMoveSampler.NEURAL_MAIA_BOT_ID && variant != ChessVariant.STANDARD) {
            "bot_nelson"
        } else prev.selectedBotId
        val startPos = ChessBoardEngine.initialPosition(variant)
        val initialClock = prev.botTimeControl.initialMs
        clearCoachConversation()
        _studioState.value = StudioUiState(
            variant = variant,
            position = startPos,
            boardFlipped = if (prev.playMode == StudioPlayMode.ANALYZE) false else !prev.playerColorWhite,
            opening = OpeningExplorer.recognize(emptyList(), startPos),
            capturedDelta = ChessBoardEngine.computeCapturedDelta(startPos),
            playMode = prev.playMode,
            selectedBotId = resolvedBot,
            playerColorWhite = prev.playerColorWhite,
            botTimeControl = prev.botTimeControl,
            whiteClockMs = initialClock,
            blackClockMs = initialClock,
            maiaTemperature = prev.maiaTemperature,
            maiaTopP = prev.maiaTopP,
            maiaOpeningVariety = prev.maiaOpeningVariety,
            maiaHumanPauses = prev.maiaHumanPauses,
            botStatusLine = if (prev.playMode == StudioPlayMode.ANALYZE) "" else greetingForBot(resolvedBot)
        )
        evaluateStudioPosition(speakAlert = false)
        triggerBotTurnIfNeeded()
    }

    fun resetStudioBoard() {
        clearCoachConversation()
        selectVariant(_studioState.value.variant)
    }

    fun flipStudioBoard() {
        _studioState.update { it.copy(boardFlipped = !it.boardFlipped) }
    }

    fun selectCrazyhouseDrop(pieceType: PieceType?) {
        _studioState.update {
            it.copy(
                pendingDropPiece = pieceType,
                pendingPromotion = null,
                selectedSquare = null,
                legalTargetsForSelected = emptyList()
            )
        }
    }

    fun loadFenIntoStudio(fen: String): Boolean {
        val trimmed = fen.trim()
        val variant = _studioState.value.variant
        val parsed = FenValidation.parsePlayable(trimmed, variant) ?: run {
            _statusBanner.value = "Invalid FEN for the selected variant. The current board was not changed."
            return false
        }
        studioBotJob?.cancel()
        studioClockJob?.cancel()
        clearCoachConversation()
        val status = ChessBoardEngine.evaluateGameStatus(parsed, emptyList())
        _studioState.update {
            it.copy(
                position = parsed,
                positionHistory = emptyList(),
                moveHistory = emptyList(),
                selectedSquare = null,
                legalTargetsForSelected = emptyList(),
                pendingPromotion = null,
                lastMove = null,
                highlightedThreatSquare = null,
                queuedPremove = null,
                coachRetryPrompt = null,
                gameStatus = status,
                importedPgnResult = null,
                gameResultText = if (status.isOver) status.message else null,
                isBotThinking = false,
                opening = OpeningExplorer.recognize(emptyList(), parsed),
                capturedDelta = ChessBoardEngine.computeCapturedDelta(parsed)
            )
        }
        evaluateStudioPosition(speakAlert = false)
        triggerBotTurnIfNeeded()
        return true
    }

    private fun isPlayersTurnInStudio(st: StudioUiState): Boolean {
        if (st.playMode == StudioPlayMode.ANALYZE) return true
        val playerColor = if (st.playerColorWhite) PieceColor.WHITE else PieceColor.BLACK
        return st.position.sideToMove == playerColor
    }

    fun confirmStudioPromotion(pieceType: PieceType) {
        val st = _studioState.value
        val pending = st.pendingPromotion ?: return
        val legal = ChessBoardEngine.generateLegalMoves(st.position)
        val chosen = legal.firstOrNull {
            it.from == pending.from && it.to == pending.to && it.promotion == pieceType
        } ?: legal.firstOrNull {
            it.from == pending.from && it.to == pending.to
        }
        _studioState.update { it.copy(pendingPromotion = null) }
        if (chosen != null) {
            executeStudioMove(chosen)
        }
    }

    fun cancelStudioPromotion() {
        _studioState.update { it.copy(pendingPromotion = null, selectedSquare = null, legalTargetsForSelected = emptyList()) }
    }

    fun onStudioSquareTapped(square: Square) {
        val st = _studioState.value
        if (st.gameResultText != null || st.pendingPromotion != null) return
        val pos = st.position

        // Interactive Premove Queueing while Bot is thinking!
        if (!isPlayersTurnInStudio(st)) {
            val playerColor = if (st.playerColorWhite) PieceColor.WHITE else PieceColor.BLACK
            val sel = st.selectedSquare
            val tapped = pos.pieceAt(square)
            if (sel != null && shouldQueuePremoveOnTap(pos, sel, square, playerColor)) {
                _studioState.update {
                    it.copy(
                        queuedPremove = ChessMove(sel, square),
                        selectedSquare = null,
                        legalTargetsForSelected = emptyList()
                    )
                }
                return
            }
            if (tapped != null && tapped.color == playerColor) {
                _studioState.update {
                    it.copy(selectedSquare = if (sel == square) null else square, legalTargetsForSelected = emptyList())
                }
            } else {
                _studioState.update { it.copy(selectedSquare = null, queuedPremove = null) }
            }
            return
        }

        val legal = ChessBoardEngine.generateLegalMoves(pos)

        if (st.variant == ChessVariant.CRAZYHOUSE && st.pendingDropPiece != null) {
            val dropMove = legal.firstOrNull { it.dropPiece == st.pendingDropPiece && it.to == square }
            if (dropMove != null) {
                executeStudioMove(dropMove)
                return
            } else {
                _studioState.update { it.copy(pendingDropPiece = null) }
            }
        }

        val selected = st.selectedSquare
        if (selected != null) {
            val matching = legal.filter {
                it.from == selected && it.dropPiece == null &&
                    (it.to == square || (it.chess960Castle && it.castleRookFromFile == square.file && it.from.rank == square.rank))
            }
            if (matching.isNotEmpty()) {
                val hasPromoChoice = matching.size > 1 && matching.any { it.promotion != null }
                if (hasPromoChoice && !settings.value.engineBoardTweaks.autoPromoteQueen) {
                    _studioState.update {
                        it.copy(
                            pendingPromotion = PendingPromotion(selected, square, pos.sideToMove),
                            selectedSquare = null,
                            legalTargetsForSelected = emptyList()
                        )
                    }
                    return
                }
                val chosen = matching.firstOrNull { it.promotion == PieceType.QUEEN } ?: matching.first()
                executeStudioMove(chosen)
                return
            }
        }

        val piece = pos.pieceAt(square)
        if (piece != null && piece.color == pos.sideToMove) {
            val targets = legal.filter { it.from == square && it.dropPiece == null }.flatMap {
                if (it.chess960Castle && it.castleRookFromFile != null) listOf(it.to, Square(it.castleRookFromFile, it.from.rank)) else listOf(it.to)
            }.distinct()
            _studioState.update {
                it.copy(selectedSquare = square, legalTargetsForSelected = targets, highlightedThreatSquare = null)
            }
        } else {
            _studioState.update { it.copy(selectedSquare = null, legalTargetsForSelected = emptyList()) }
        }
    }

    fun tryMoveStudio(from: Square, to: Square): Boolean {
        val st = _studioState.value
        if (st.gameResultText != null || st.pendingPromotion != null) return false
        if (!isPlayersTurnInStudio(st)) {
            val playerColor = if (st.playerColorWhite) PieceColor.WHITE else PieceColor.BLACK
            if (st.position.pieceAt(from)?.color == playerColor && from != to) {
                _studioState.update { it.copy(queuedPremove = ChessMove(from, to), selectedSquare = null) }
                return true
            }
            return false
        }
        val legal = ChessBoardEngine.generateLegalMoves(st.position)
        val matching = legal.filter {
            it.from == from && it.dropPiece == null &&
                (it.to == to || (it.chess960Castle && it.castleRookFromFile == to.file && it.from.rank == to.rank))
        }
        if (matching.isEmpty()) return false
        val hasPromoChoice = matching.size > 1 && matching.any { it.promotion != null }
        if (hasPromoChoice && !settings.value.engineBoardTweaks.autoPromoteQueen) {
            _studioState.update {
                it.copy(
                    pendingPromotion = PendingPromotion(from, to, st.position.sideToMove),
                    selectedSquare = null,
                    legalTargetsForSelected = emptyList()
                )
            }
            return true
        }
        val chosen = matching.firstOrNull { it.promotion == PieceType.QUEEN } ?: matching.first()
        executeStudioMove(chosen)
        return true
    }

    fun playUciInStudio(uci: String) {
        val st = _studioState.value
        if (st.gameResultText != null || !isPlayersTurnInStudio(st)) return
        val legal = ChessBoardEngine.generateLegalMoves(st.position)
        val matched = legal.firstOrNull { it.uci == uci } ?: return
        executeStudioMove(matched)
    }

    fun playRecommendedTopMove() {
        val st = _studioState.value
        if (st.gameResultText != null || !isPlayersTurnInStudio(st)) return
        val eval = st.evaluation ?: return
        if (eval.fen != st.position.toFen()) return
        val topUci = eval.pvLines.firstOrNull()?.movesUci?.firstOrNull() ?: return
        val legal = ChessBoardEngine.generateLegalMoves(st.position)
        val matched = legal.firstOrNull { it.uci == topUci } ?: return
        executeStudioMove(matched)
    }

    fun undoStudioMove() {
        settleStudioClock()
        studioBotJob?.cancel()
        val st = _studioState.value
        if (st.positionHistory.isEmpty()) return
        val isBotMode = st.playMode != StudioPlayMode.ANALYZE
        val playerColor = if (st.playerColorWhite) PieceColor.WHITE else PieceColor.BLACK
        var posHist = st.positionHistory
        var moveHist = st.moveHistory
        var previous = posHist.last()
        posHist = posHist.dropLast(1)
        moveHist = moveHist.dropLast(1)
        if (isBotMode && previous.sideToMove != playerColor && posHist.isNotEmpty()) {
            previous = posHist.last()
            posHist = posHist.dropLast(1)
            moveHist = moveHist.dropLast(1)
        }
        val restoredLastMove = moveHist.lastOrNull()?.uci?.let { ChessMove.fromUci(it) }
        val openingRec = OpeningExplorer.recognize(moveHist.map { it.uci }, previous)
        _studioState.update {
            it.copy(
                position = previous,
                positionHistory = posHist,
                moveHistory = moveHist,
                selectedSquare = null,
                legalTargetsForSelected = emptyList(),
                pendingPromotion = null,
                lastMove = restoredLastMove,
                highlightedThreatSquare = null,
                queuedPremove = null,
                coachRetryPrompt = null,
                gameStatus = GameStatus(),
                importedPgnResult = null,
                gameResultText = null,
                isBotThinking = false,
                opening = openingRec,
                capturedDelta = ChessBoardEngine.computeCapturedDelta(previous)
            )
        }
        _coachHighlightSquares.value = emptyList()
        soundEngine.play(ChessSoundEvent.MOVE, settings.value.selectedSoundPackId)
        updateThreatAsync(previous)
        restartStudioClockIfNeeded()
        evaluateStudioPosition(speakAlert = false)
        triggerBotTurnIfNeeded()
    }

    private fun updateThreatAsync(pos: ChessPosition) {
        val targetFen = pos.toFen()
        val targetVariant = pos.variant
        studioThreatJob?.cancel()
        studioThreatJob = viewModelScope.launch(Dispatchers.Default) {
            val threat = computeOpponentThreatMove(pos)
            _studioState.update { current ->
                if (current.position.toFen() == targetFen && current.position.variant == targetVariant) {
                    current.copy(opponentThreatMove = threat)
                } else current
            }
        }
    }

    private fun computeOpponentThreatMove(pos: ChessPosition): ChessMove? {
        val oppPos = pos.copy(sideToMove = pos.sideToMove.opposite(), enPassantSquare = null)
        val oppMoves = ChessBoardEngine.generateLegalMoves(oppPos)
        if (oppMoves.isEmpty()) return null
        var bestThreat: ChessMove? = null
        var bestScore = Int.MIN_VALUE
        for (m in oppMoves) {
            val victim = oppPos.pieceAt(m.to)
            val mover = oppPos.pieceAt(m.from)
            var score = (victim?.type?.valueCp ?: 0) * 2 - (mover?.type?.valueCp ?: 0) / 4
            if (m.promotion != null) score += 450
            val after = ChessBoardEngine.applyMoveUnchecked(oppPos, m)
            if (ChessBoardEngine.isKingInCheck(after, pos.sideToMove)) score += 260
            // Reward central control / forward pressure in quiet positions so Threat arrow is always informative
            if (m.to.file in 2..5 && m.to.rank in 2..5) score += 25
            if (score > bestScore) {
                bestScore = score
                bestThreat = m
            }
        }
        return bestThreat
    }

    private fun executeStudioMove(move: ChessMove, fromBot: Boolean = false) {
        if (!settleStudioClock()) return
        val st = _studioState.value
        val prevPos = st.position
        val prevEval = st.barEvaluation?.takeIf {
            studioBarJob?.isActive != true && studioBarSharedToken == null && it.fen == prevPos.toFen() && it.variant == prevPos.variant
        }
        val mover = prevPos.sideToMove
        val san = ChessBoardEngine.moveToSan(prevPos, move)
        val isCapture = prevPos.pieceAt(move.to) != null || move.isEnPassant
        val prevEvalCpWhite = prevEval?.scoreCpWhite ?: 0

        val nextPos = ChessBoardEngine.applyMoveUnchecked(prevPos, move)
        val gaveCheck = ChessBoardEngine.isKingInCheck(nextPos, nextPos.sideToMove)
        val updatedPosHist = st.positionHistory + prevPos
        val gameStatus = ChessBoardEngine.evaluateGameStatus(nextPos, updatedPosHist)
        val gameResult = if (gameStatus.isOver) gameStatus.message else null

        val delta = ChessBoardEngine.computeCapturedDelta(nextPos)
        val soundEvent = when {
            gameStatus.isOver -> ChessSoundEvent.GAME_END
            gaveCheck -> ChessSoundEvent.CHECK
            move.promotion != null -> ChessSoundEvent.PROMOTION
            move.isCastle -> ChessSoundEvent.CASTLE
            isCapture -> ChessSoundEvent.CAPTURE
            else -> ChessSoundEvent.MOVE
        }
        soundEngine.play(soundEvent, settings.value.selectedSoundPackId)

        val provisionalRecord = MoveRecord(
            ply = st.moveHistory.size + 1,
            uci = move.uci,
            san = san,
            fenAfter = nextPos.toFen(),
            evalAfterCp = prevEvalCpWhite,
            quality = MoveQuality.GOOD,
            qualityConfirmed = false
        )
        val updatedMoves = st.moveHistory + provisionalRecord
        val openingRec = OpeningExplorer.recognize(updatedMoves.map { it.uci }, nextPos)
        val bot = ChessBotRoster.byId(st.selectedBotId)
        val isNeuralBot = st.selectedBotId == MaiaMoveSampler.NEURAL_MAIA_BOT_ID
        val botLine = when {
            gameResult != null -> gameResult
            fromBot && isNeuralBot -> st.botStatusLine.ifBlank { "${botDisplayTitle(st.selectedBotId)} played $san" }
            fromBot -> ChessBotRoster.banterForMove(bot, san, isCapture, gaveCheck, updatedMoves.size)
            else -> st.botStatusLine
        }
        val incMs = if (st.playMode != StudioPlayMode.ANALYZE && st.botTimeControl.isTimed) {
            st.botTimeControl.incrementMs
        } else 0L
        val moverWasWhite = st.position.sideToMove == PieceColor.WHITE
        val nextWhiteClock = if (moverWasWhite) st.whiteClockMs + incMs else st.whiteClockMs
        val nextBlackClock = if (!moverWasWhite) st.blackClockMs + incMs else st.blackClockMs

        _coachHighlightSquares.value = emptyList()
        _studioState.update {
            it.copy(
                position = nextPos,
                positionHistory = updatedPosHist,
                moveHistory = updatedMoves,
                selectedSquare = null,
                legalTargetsForSelected = emptyList(),
                lastMove = move,
                pendingDropPiece = null,
                pendingPromotion = null,
                highlightedThreatSquare = null,
                opening = openingRec,
                capturedDelta = delta,
                isBotThinking = false,
                botStatusLine = botLine,
                coachRetryPrompt = if (fromBot) it.coachRetryPrompt else null,
                gameStatus = gameStatus,
                importedPgnResult = null,
                gameResultText = gameResult,
                whiteClockMs = nextWhiteClock,
                blackClockMs = nextBlackClock,
                queuedPremove = if (fromBot && gameResult != null) null else it.queuedPremove
            )
        }
        if (gameResult != null) studioClockJob?.cancel() else restartStudioClockIfNeeded()
        updateThreatAsync(nextPos)

        // If Bot just moved and user had queued a Premove, execute it immediately if legal!
        if (fromBot && gameResult == null) {
            val queued = _studioState.value.queuedPremove
            if (queued != null) {
                val nextLegal = ChessBoardEngine.generateLegalMoves(nextPos)
                val matchedPm = resolveQueuedPremove(queued, nextLegal)
                _studioState.update { it.copy(queuedPremove = null) }
                if (matchedPm != null) {
                    executeStudioMove(matchedPm, fromBot = false)
                    return
                }
                _statusBanner.value = "Premove canceled: the position changed."
            }
        }

        val waitForCoachBeforeBot = st.playMode == StudioPlayMode.PLAY_COACH && !fromBot && gameResult == null
        evaluateStudioPosition(
            speakAlert = settings.value.autoSpeakCoach && (!fromBot || st.playMode == StudioPlayMode.PLAY_COACH),
            lastMoveSan = san,
            moverColor = mover,
            beforePosition = prevPos,
            beforeHistory = st.positionHistory,
            beforeEvaluation = prevEval,
            playedMoveUci = move.uci,
            fromBot = fromBot,
            triggerBotAfterEvalIfClean = waitForCoachBeforeBot
        )

        if (gameResult == null && !fromBot && !waitForCoachBeforeBot) {
            triggerBotTurnIfNeeded()
        }
    }

    private fun triggerBotTurnIfNeeded() {
        val st = _studioState.value
        if (st.playMode == StudioPlayMode.ANALYZE || st.gameResultText != null) return
        if (studioClockJob?.isActive != true) restartStudioClockIfNeeded()
        val playerColor = if (st.playerColorWhite) PieceColor.WHITE else PieceColor.BLACK
        if (st.position.sideToMove == playerColor) return

        studioBotJob?.cancel()
        studioBotJob = viewModelScope.launch {
            if (st.selectedBotId == MaiaMoveSampler.NEURAL_MAIA_BOT_ID) {
                if (st.position.variant != ChessVariant.STANDARD) {
                    _studioState.update {
                        it.copy(isBotThinking = false, botStatusLine = "Neural Maia supports Standard chess only.")
                    }
                    return@launch
                }
                if (!neuralMaia.selected()) {
                    _studioState.update {
                        it.copy(isBotThinking = false, botStatusLine = "No Neural Maia model selected. Pick Maia 3, DoppelMaia, or a bundled net in AI Lab.")
                    }
                    return@launch
                }
                val label = _neuralMaiaSelection.value.label
                _studioState.update {
                    it.copy(isBotThinking = true, botStatusLine = "$label is thinking...")
                }
                val startedAt = System.currentTimeMillis()
                val predicted = neuralPrediction(
                    pos = st.position,
                    evaluation = null,
                    perspective = st.position.sideToMove,
                    history = st.positionHistory,
                    forceCurrent = true
                )
                val cur = _studioState.value
                if (cur.playMode == StudioPlayMode.ANALYZE || cur.gameResultText != null || cur.position.sideToMove == playerColor ||
                    cur.position != st.position || cur.selectedBotId != st.selectedBotId || cur.playerColorWhite != st.playerColorWhite) {
                    return@launch
                }
                if (predicted == null || predicted.topMoves.isEmpty()) {
                    _studioState.update {
                        it.copy(
                            isBotThinking = false,
                            botStatusLine = _maiaStatusLine.value ?: "$label could not produce a move. Check AI Lab or pick another bot."
                        )
                    }
                    return@launch
                }
                val sampled = MaiaMoveSampler.sample(
                    candidates = predicted.topMoves.map { it.move to it.confidence },
                    temperature = cur.maiaTemperature,
                    topP = cur.maiaTopP,
                    plyCount = cur.moveHistory.size,
                    openingVariety = cur.maiaOpeningVariety
                ) ?: predicted.primary.move
                val chosenEntry = predicted.topMoves.firstOrNull { it.move.uci == sampled.uci } ?: predicted.primary
                val targetDelay = MaiaMoveSampler.computeHumanThinkDelayMs(
                    plyCount = cur.moveHistory.size,
                    topConfidence = predicted.primary.confidence,
                    enabled = cur.maiaHumanPauses
                )
                val remaining = targetDelay - (System.currentTimeMillis() - startedAt)
                if (remaining > 0L) delay(remaining)
                val stillValid = _studioState.value
                if (stillValid.playMode == StudioPlayMode.ANALYZE || stillValid.gameResultText != null || stillValid.position.sideToMove == playerColor ||
                    stillValid.position != st.position || stillValid.selectedBotId != st.selectedBotId || stillValid.playerColorWhite != st.playerColorWhite) {
                    return@launch
                }
                val pct = (chosenEntry.confidence.coerceIn(0f, 1f) * 100f).roundToInt()
                _studioState.update {
                    it.copy(botStatusLine = "$label played ${chosenEntry.san} ($pct% human likelihood)")
                }
                executeStudioMove(sampled, fromBot = true)
                return@launch
            }

            val bot = ChessBotRoster.byId(st.selectedBotId)
            _studioState.update {
                it.copy(
                    isBotThinking = true,
                    botStatusLine = "${bot.name} (${bot.rating}) is thinking..."
                )
            }
            delay(if (bot.rating <= 800) 420L else 560L)

            val cur = _studioState.value
            if (cur.playMode == StudioPlayMode.ANALYZE || cur.gameResultText != null ||
                cur.position.sideToMove == playerColor || cur.position != st.position ||
                cur.selectedBotId != st.selectedBotId || cur.playerColorWhite != st.playerColorWhite) return@launch

            var strongEngineUnavailable = false
            val chosenMove: ChessMove? = withContext(Dispatchers.Default) {
                val legal = ChessBoardEngine.generateLegalMoves(cur.position)
                if (legal.isEmpty()) return@withContext null

                if (bot.rating >= 1800) {
                    val (botThreads, botHashMb) = interactiveBudget(conserveMemory = true)
                    val useLiteBot = bot.rating < 2300 &&
                        NativeStockfishClient.prefersLiteOnly(settings.value.engineProfiles)
                    val botProfile = EngineProfile(
                        id = if (useLiteBot) StockfishProfiles.LITE_ID else StockfishProfiles.FULL_ID,
                        name = bot.name,
                        kind = EngineKind.NATIVE_STOCKFISH_UCI,
                        enabled = true,
                        multiPv = 1,
                        depth = if (bot.rating >= 2300) 20 else bot.searchDepth.coerceAtLeast(8),
                        skillLevel = if (bot.rating >= 2300) 20 else 17,
                        threads = botThreads,
                        hashMb = botHashMb,
                        moveTimeMs = if (bot.rating >= 2300) 1800 else 700
                    )
                    val eval = engineCoordinator.evaluatePosition(
                        pos = cur.position,
                        profiles = listOf(botProfile),
                        maiaConfig = bot.toMaiaConfig(),
                        perspective = cur.position.sideToMove,
                        positionHistory = cur.positionHistory
                    )
                    if (bot.rating >= 2300 && eval.activeEngineNames.none { it.startsWith("Stockfish 19 ") }) {
                        strongEngineUnavailable = true
                        return@withContext null
                    }
                    val uci = eval.pvLines.firstOrNull()?.movesUci?.firstOrNull()
                    legal.firstOrNull { it.uci == uci }
                } else {
                    engineCoordinator.predictMaiaHumanMove(cur.position, bot.toMaiaConfig())?.first ?: legal.first()
                }
            }

            val afterSearch = _studioState.value
            if (afterSearch.playMode == StudioPlayMode.ANALYZE || afterSearch.gameResultText != null ||
                afterSearch.position != cur.position || afterSearch.selectedBotId != st.selectedBotId ||
                afterSearch.playerColorWhite != st.playerColorWhite || afterSearch.position.sideToMove == playerColor) return@launch
            if (chosenMove == null) {
                _studioState.update {
                    it.copy(isBotThinking = false, botStatusLine = if (strongEngineUnavailable)
                        "Stockfish unavailable; strongest bot cannot move. Check device support or use another bot."
                        else "No legal engine move available.")
                }
                return@launch
            }

            executeStudioMove(chosenMove, fromBot = true)
        }
    }

    private fun evaluateStudioPosition(
        speakAlert: Boolean,
        lastMoveSan: String = "",
        moverColor: PieceColor? = null,
        beforePosition: ChessPosition? = null,
        beforeHistory: List<ChessPosition> = emptyList(),
        beforeEvaluation: EngineEvaluation? = null,
        playedMoveUci: String? = null,
        fromBot: Boolean = false,
        triggerBotAfterEvalIfClean: Boolean = false
    ) {
        studioEvalJob?.cancel()
        neuralStudioJob?.cancel()
        neuralPredictionRequestedFen = null
        neuralStudioRequestedAnchor = null
        _studioState.update {
            it.copy(isEvaluating = true,
                evaluation = if (isMaiaFusionFor(it.position.variant)) null else it.evaluation)
        }

        studioEvalJob = viewModelScope.launch {
            val stSnapshot = _studioState.value
            val pos = stSnapshot.position
            val targetFen = pos.toFen()
            val s = settings.value
            val bookHit = repository.lookupBookMoveUci(targetFen)
            val basePerspective = when {
                stSnapshot.playMode != StudioPlayMode.ANALYZE -> if (stSnapshot.playerColorWhite) PieceColor.WHITE else PieceColor.BLACK
                stSnapshot.boardFlipped -> PieceColor.BLACK
                else -> PieceColor.WHITE
            }
            val perspective = if (s.reverseSideMode) basePerspective.opposite() else basePerspective
            val useMaiaPrimary = isMaiaPrimaryFor(pos.variant, s)
            val useMaiaBar = usesMaiaEvalBarFor(pos.variant, s)
            val studioBarToken = if (NativeStockfishClient.mainSearchProvidesFullBar(
                    s.engineProfiles, pos.variant, useMaiaPrimary, useMaiaBar, isMaiaFusionFor(pos.variant, s)
                )
            ) {
                shareStudioBarWithMainSearch(pos)
            } else {
                studioBarSharedToken = null
                evaluateStudioBar(pos, stSnapshot.positionHistory)
                null
            }

            if (useMaiaPrimary) {
                // Primary engine role: Maia draws ranked solid arrows (#1–#3) with move
                // probability badges immediately without waiting on Stockfish.
                neuralPredictionRequestedFen = targetFen
                neuralStudioRequestedAnchor = null
                val predicted = neuralPrediction(pos, evaluation = null, perspective, stSnapshot.positionHistory, forceCurrent = true)
                if (_studioState.value.position.toFen() != targetFen) return@launch
                val currentBar = _studioState.value.barEvaluation?.takeIf { it.fen == targetFen && it.variant == pos.variant }
                val primaryEval = if (predicted != null) {
                    buildMaiaPrimaryEvaluation(pos, perspective, predicted, bookHit, currentBar)
                } else {
                    EngineEvaluation(
                        fen = targetFen,
                        variant = pos.variant,
                        depth = 0,
                        nodesEvaluated = 0L,
                        scoreCpWhite = currentBar?.scoreCpWhite ?: 0,
                        mateIn = currentBar?.mateIn,
                        activeEngineNames = listOf(_neuralMaiaSelection.value.label),
                        bookHitMoveUci = bookHit
                    )
                }
                // Publish Maia's arrows right away even if Stockfish is still computing the bar.
                _studioState.update { current ->
                    if (current.position.toFen() != targetFen) return@update current
                    current.copy(
                        evaluation = primaryEval,
                        isEvaluating = !useMaiaBar && studioBarJob?.isActive == true,
                        maiaStatusLine = if (predicted != null) null else current.maiaStatusLine
                    )
                }

                if (useMaiaBar) {
                    // Pure Maia mode (zero Stockfish): leave move quality unconfirmed rather
                    // than fabricating Stockfish blunder/best labels from human probabilities.
                    _studioState.update { current ->
                        if (current.position.toFen() != targetFen) return@update current
                        current.copy(isEvaluating = false)
                    }
                    if (triggerBotAfterEvalIfClean) {
                        triggerBotTurnIfNeeded()
                    }
                    val payload = buildCoachPayload(
                        pos = pos,
                        eval = primaryEval,
                        prevEvalCpWhite = beforeEvaluation?.scoreCpWhite ?: primaryEval.scoreCpWhite,
                        lastMoveSan = lastMoveSan.ifBlank { "Starting position" },
                        moveQuality = if (bookHit != null) MoveQuality.BOOK else MoveQuality.GOOD
                    )
                    _latestPayload.value = payload
                    latestStudioCoachPayload = payload
                    latestStudioCoachFen = pos.toFen()
                    streamCoachFromPayload(
                        payload = payload,
                        forceSpeak = speakAlert && s.voiceAdvanced.autoSpeakMove,
                        siteLabel = "Studio (${pos.variant.displayName})",
                        sourceEval = primaryEval
                    )
                    return@launch
                }

                // Hybrid Primary + Stockfish eval bar: wait for the independent Stockfish 19 Full
                // bar job to confirm objective move quality (Best / Mistake / Blunder) & Coach.
                val hybridBar = barProfileFor(shouldConserveStudioMemory(stSnapshot.playMode))
                val before = if (moverColor != null && beforePosition != null) {
                    beforeEvaluation ?: engineCoordinator.evaluatePosition(
                        pos = beforePosition, profiles = listOf(hybridBar),
                        bookHitUci = repository.lookupBookMoveUci(beforePosition.toFen()),
                        perspective = perspective, positionHistory = beforeHistory
                    )
                } else null
                studioBarJob?.join()
                if (_studioState.value.position.toFen() != targetFen) return@launch
                val coachEval = _studioState.value.barEvaluation?.takeIf { it.fen == targetFen && it.variant == pos.variant }
                    ?: engineCoordinator.evaluatePosition(pos = pos, profiles = listOf(hybridBar),
                        bookHitUci = bookHit, perspective = perspective, positionHistory = stSnapshot.positionHistory)
                if (_studioState.value.position.toFen() != targetFen) return@launch
                val quality = if (moverColor != null && playedMoveUci != null) {
                    StudioMoveAnalysis.classify(before, coachEval, moverColor, playedMoveUci)
                } else null
                val prevEvalCpWhite = before?.scoreCpWhite ?: coachEval.scoreCpWhite
                val retryMsg = if (
                    stSnapshot.playMode == StudioPlayMode.PLAY_COACH &&
                    !fromBot &&
                    moverColor != null &&
                    (quality == MoveQuality.BLUNDER || quality == MoveQuality.MISTAKE)
                ) {
                    val persona = currentPersona()
                    "${persona.name}: $lastMoveSan was a ${quality?.label} (${quality?.badge}). Want to retry that move?"
                } else null
                _studioState.update { current ->
                    if (current.position.toFen() != targetFen) return@update current
                    val updatedHistory = if (current.moveHistory.isNotEmpty() && moverColor != null) {
                        val last = current.moveHistory.last().copy(
                            evalAfterCp = coachEval.scoreCpWhite,
                            quality = quality ?: current.moveHistory.last().quality,
                            qualityConfirmed = quality != null
                        )
                        current.moveHistory.dropLast(1) + last
                    } else current.moveHistory
                    current.copy(
                        evaluation = primaryEval.copy(
                            scoreCpWhite = coachEval.scoreCpWhite,
                            mateIn = coachEval.mateIn,
                            lastMoveQuality = quality
                        ),
                        moveHistory = updatedHistory,
                        isEvaluating = false,
                        coachRetryPrompt = retryMsg ?: current.coachRetryPrompt
                    )
                }
                if (triggerBotAfterEvalIfClean && retryMsg == null) {
                    triggerBotTurnIfNeeded()
                }
                val payload = buildCoachPayload(
                    pos = pos,
                    eval = coachEval,
                    prevEvalCpWhite = prevEvalCpWhite,
                    lastMoveSan = lastMoveSan.ifBlank { "Starting position" },
                    moveQuality = quality ?: MoveQuality.GOOD
                )
                _latestPayload.value = payload
                latestStudioCoachPayload = payload
                latestStudioCoachFen = pos.toFen()
                streamCoachFromPayload(
                    payload = payload,
                    forceSpeak = speakAlert && if (quality == MoveQuality.BLUNDER) s.voiceAdvanced.autoSpeakBlunder else s.voiceAdvanced.autoSpeakMove,
                    siteLabel = "Studio (${pos.variant.displayName})",
                    sourceEval = coachEval
                )
                return@launch
            }

            val useStudioFusion = isMaiaFusionFor(pos.variant, s)
            if (useStudioFusion && !neuralMaia.selected()) onNeuralMaiaUnavailable("Fusion α requires a selected Maia 3 model.")
            val conserveStudioMem = shouldConserveStudioMemory(stSnapshot.playMode)
            val (studioThreadCap, studioHashCap) = interactiveBudget(conserveStudioMem)
            val studioBar = barProfile.copy(threads = studioThreadCap, hashMb = studioHashCap)
            // Keep heuristic MAIA_HUMAN available when no neural model is active for
            // this variant; exclude it while neural Maia is active so they don't compete.
            // Align native Stockfish threads/hash with studioBar to avoid per-move native
            // pool & TT reallocations (especially during bot play and while WebViews run).
            // In Fusion mode request the configured number of candidate PV lines.
            val profiles = (if (pos.variant == ChessVariant.STANDARD && neuralMaia.selected()) {
                s.engineProfiles.filterNot {
                    it.kind == EngineKind.MAIA_HUMAN || (useStudioFusion && it.kind in setOf(EngineKind.EXTERNAL_WS, EngineKind.LICHESS_CLOUD))
                }
            } else s.engineProfiles).map { p ->
                var adjusted = if (p.kind == EngineKind.NATIVE_STOCKFISH_UCI &&
                    (p.threads > studioThreadCap || p.hashMb > studioHashCap)
                ) {
                    p.copy(
                        threads = p.threads.coerceAtMost(studioThreadCap),
                        hashMb = p.hashMb.coerceAtMost(studioHashCap)
                    )
                } else p
                if (useStudioFusion && adjusted.enabled && adjusted.kind == EngineKind.NATIVE_STOCKFISH_UCI) {
                    adjusted = FusionBlender.fusionSearchProfile(adjusted, s.fusionAlpha, ChessBoardEngine.generateLegalMoves(pos).size)
                }
                adjusted
            }
            // A fast move may arrive while the previous position is still being searched.
            // Obtain a completed before-evaluation instead of inventing a zero baseline
            // (skipped when Stockfish bar is intentionally paused for Maia win %).
            val before = if (!useMaiaBar && moverColor != null && beforePosition != null) {
                beforeEvaluation ?: engineCoordinator.evaluatePosition(
                    pos = beforePosition, profiles = listOf(studioBar),
                    bookHitUci = repository.lookupBookMoveUci(beforePosition.toFen()),
                    perspective = perspective, positionHistory = beforeHistory
                )
            } else null

            // In companion overlay or Fusion mode, launch Maia immediately alongside Stockfish when
            // predicting the current board (Fusion, explicit current mode, or opponent's turn).
            if (pos.variant == ChessVariant.STANDARD && neuralMaia.selected() &&
                (useStudioFusion || neuralMaia.predictsCurrentPosition() || pos.sideToMove != perspective)
            ) {
                neuralPredictionRequestedFen = targetFen
                neuralStudioRequestedAnchor = null
                neuralStudioJob = viewModelScope.launch {
                    val predicted = neuralPrediction(pos, evaluation = null, perspective, stSnapshot.positionHistory, forceCurrent = useStudioFusion)
                        ?: return@launch
                    attachStudioNeuralPrediction(targetFen, anchorBestMoveUci = null, predicted)
                }
            }

            var finalEval: EngineEvaluation? = null
            var studioSearchFailure: String? = null
            engineCoordinator.evaluatePositionStream(
                pos = pos,
                profiles = profiles,
                maiaConfig = activeMaiaConfig(),
                bookHitUci = bookHit,
                perspective = perspective,
                globalContemptCp = s.engineBoardTweaks.globalContemptCp,
                moveOverheadMs = s.engineBoardTweaks.moveOverheadMs,
                premoveSafetyThresholdCp = s.engineBoardTweaks.premoveSafetyThresholdCp,
                positionHistory = stSnapshot.positionHistory,
                fusionStockfish = if (useStudioFusion) s.fusionAlpha else null
            ).collect { update ->
                if (_studioState.value.position.toFen() != targetFen) return@collect
                if (update.failureReason != null) {
                    studioSearchFailure = update.failureReason
                    return@collect
                }
                // Reply mode on our turn asks Maia as soon as the engine has one line.
                if (pos.variant == ChessVariant.STANDARD && neuralMaia.selected() && neuralStudioJob?.isActive != true &&
                    update.evaluation.pvLines.isNotEmpty() && neuralPredictionRequestedFen != targetFen
                ) {
                    val anchor = neuralAnchorBestMoveUci(pos, update.evaluation, perspective)
                    neuralPredictionRequestedFen = targetFen
                    neuralStudioRequestedAnchor = anchor
                    neuralStudioJob = viewModelScope.launch {
                        val predicted = neuralPrediction(pos, update.evaluation, perspective, stSnapshot.positionHistory)
                            ?: return@launch
                        attachStudioNeuralPrediction(targetFen, anchor, predicted)
                    }
                }
                val mirrorBar = studioBarToken != null && studioBarSharedToken === studioBarToken &&
                    NativeStockfishClient.isFullBarSnapshot(update.evaluation)
                if (!update.isFinal) {
                    _studioState.update { current ->
                        if (current.position.toFen() != targetFen) current
                        else current.copy(
                            evaluation = update.evaluation.withCachedNeuralArrow(pos, perspective, sampleFusion = false),
                            barEvaluation = if (mirrorBar && current.position.variant == pos.variant) update.evaluation else current.barEvaluation
                        )
                    }
                } else {
                    finalEval = update.evaluation
                    if (useStudioFusion) {
                        val pending = neuralStudioJob
                        // Studio analysis is untimed even when the internal Stockfish
                        // profile uses movetime to bound its own search.
                        val wait = FusionBlender.maiaWaitForAnalysis(s.fusionAlpha.maiaWaitMs)
                        if (pending?.isActive == true) {
                            if (wait == 0L) {
                                pending.cancel()
                                onNeuralMaiaUnavailable("Fusion α: Maia did not respond within the wait limit.")
                            } else viewModelScope.launch {
                                delay(wait)
                                if (neuralStudioJob === pending && pending.isActive && _studioState.value.position.toFen() == targetFen) {
                                    pending.cancel()
                                    onNeuralMaiaUnavailable("Fusion α: Maia did not respond within the wait limit.")
                                }
                            }
                        }
                    }
                    if (mirrorBar) {
                        _studioState.update { current ->
                            if (current.position.toFen() != targetFen || current.position.variant != pos.variant) current
                            else current.copy(barEvaluation = update.evaluation)
                        }
                        studioBarSharedToken = null
                    }
                }
            }

            if (studioBarToken != null && studioBarSharedToken === studioBarToken) {
                // The shared search ended without a Stockfish 19 Full result: settle the bar independently.
                studioBarSharedToken = null
                if (_studioState.value.position.toFen() == targetFen) {
                    studioBarTarget = null
                    evaluateStudioBar(pos, stSnapshot.positionHistory)
                }
            }
            val eval = finalEval ?: run {
                currentCoroutineContext().ensureActive()
                if (studioSearchFailure != null && _studioState.value.position.toFen() == targetFen) {
                    _studioState.update {
                        if (it.position.toFen() == targetFen) it.copy(evaluation = null, isEvaluating = false) else it
                    }
                    _statusBanner.value = studioSearchFailure
                }
                return@launch
            }
            // Guard against stale async result overwriting a newer position
            if (_studioState.value.position.toFen() != targetFen) return@launch

            // Coach and move labels use the independent strong profile when Stockfish bar
            // is enabled; when paused for Maia win %, reuse the stream evaluation cleanly.
            val coachEval = if (useMaiaBar) {
                eval.withCachedNeuralArrow(pos, perspective)
            } else {
                studioBarJob?.join()
                if (_studioState.value.position.toFen() != targetFen) return@launch
                _studioState.value.barEvaluation?.takeIf { it.fen == targetFen && it.variant == pos.variant }
                    ?: engineCoordinator.evaluatePosition(pos = pos, profiles = listOf(studioBar),
                        bookHitUci = bookHit, perspective = perspective, positionHistory = stSnapshot.positionHistory)
            }
            if (_studioState.value.position.toFen() != targetFen) return@launch
            val quality = if (!useMaiaBar && moverColor != null && playedMoveUci != null) {
                StudioMoveAnalysis.classify(before, coachEval, moverColor, playedMoveUci)
            } else null
            val prevEvalCpWhite = before?.scoreCpWhite ?: coachEval.scoreCpWhite

            val retryMsg = if (
                stSnapshot.playMode == StudioPlayMode.PLAY_COACH &&
                !fromBot &&
                moverColor != null &&
                (quality == MoveQuality.BLUNDER || quality == MoveQuality.MISTAKE)
            ) {
                val persona = currentPersona()
                "${persona.name}: $lastMoveSan was a ${quality?.label} (${quality?.badge}). Want to retry that move?"
            } else null

            _studioState.update { current ->
                if (current.position.toFen() != targetFen) return@update current
                val updatedHistory = if (current.moveHistory.isNotEmpty() && moverColor != null) {
                    val last = current.moveHistory.last().copy(
                        evalAfterCp = coachEval.scoreCpWhite,
                        quality = quality ?: current.moveHistory.last().quality,
                        qualityConfirmed = quality != null
                    )
                    current.moveHistory.dropLast(1) + last
                } else current.moveHistory

                current.copy(
                    // Re-merge the cached neural arrow so a prediction finishing before
                    // the final search depth is never wiped when analysis completes.
                    evaluation = eval.withCachedNeuralArrow(pos, perspective).copy(lastMoveQuality = quality),
                    moveHistory = updatedHistory,
                    isEvaluating = false,
                    coachRetryPrompt = retryMsg ?: current.coachRetryPrompt
                )
            }

            // If reply-mode analysis started on a shallower PV move and the engine
            // switched its best move at the final depth, refresh the reply prediction.
            if (pos.variant == ChessVariant.STANDARD && neuralMaia.selected() && eval.pvLines.isNotEmpty()) {
                val finalAnchor = neuralAnchorBestMoveUci(pos, eval, perspective)
                if (neuralPredictionRequestedFen != targetFen || neuralStudioRequestedAnchor != finalAnchor) {
                    neuralPredictionRequestedFen = targetFen
                    neuralStudioRequestedAnchor = finalAnchor
                    neuralStudioJob?.cancel()
                    neuralStudioJob = viewModelScope.launch {
                        val predicted = neuralPrediction(pos, eval, perspective, stSnapshot.positionHistory)
                            ?: return@launch
                        attachStudioNeuralPrediction(targetFen, finalAnchor, predicted)
                    }
                }
            }

            // In Coach Match, hold the bot turn if we flagged a blunder/mistake so the user can tap Retry!
            if (triggerBotAfterEvalIfClean && retryMsg == null) {
                triggerBotTurnIfNeeded()
            }

            val payload = buildCoachPayload(
                pos = pos,
                eval = coachEval,
                prevEvalCpWhite = prevEvalCpWhite,
                lastMoveSan = lastMoveSan.ifBlank { "Starting position" },
                moveQuality = quality ?: MoveQuality.GOOD
            )
            _latestPayload.value = payload
            latestStudioCoachPayload = payload
            latestStudioCoachFen = pos.toFen()
            streamCoachFromPayload(
                payload = payload,
                forceSpeak = speakAlert && if (quality == MoveQuality.BLUNDER) s.voiceAdvanced.autoSpeakBlunder else s.voiceAdvanced.autoSpeakMove,
                siteLabel = "Studio (${pos.variant.displayName})",
                sourceEval = coachEval
            )
        }
    }

    fun dismissCoachRetryAndContinue() {
        _studioState.update { it.copy(coachRetryPrompt = null) }
        triggerBotTurnIfNeeded()
    }

    fun saveStudioGameToArchive() {
        val st = _studioState.value
        val resultTag = st.pgnResult
        val pgn = ChessBoardEngine.buildPgn(st.moveHistory, st.variant, resultTag, startPosition = st.startPosition)
        val scoredMoves = st.moveHistory.filter { it.qualityConfirmed }
        val goodMoves = scoredMoves.count {
            it.quality in setOf(MoveQuality.BRILLIANT, MoveQuality.GREAT, MoveQuality.BEST,
                MoveQuality.EXCELLENT, MoveQuality.BOOK, MoveQuality.GOOD)
        }
        // This historical archive field is a simple label percentage, not game accuracy.
        val accuracy = if (scoredMoves.isEmpty()) -1 else (goodMoves * 100) / scoredMoves.size
        viewModelScope.launch {
            repository.saveGame(
                ArchivedGameEntity(
                    title = "${st.variant.displayName} Study (${st.moveHistory.size} plies)",
                    source = "Analysis Studio",
                    variantId = st.variant.id,
                    result = resultTag,
                    accuracyPct = accuracy,
                    pgn = pgn,
                    finalFen = st.position.toFen()
                )
            )
            _statusBanner.value = "Match archived locally ($resultTag)"
        }
    }

    fun deleteArchivedGame(id: Long) {
        viewModelScope.launch { repository.deleteGame(id) }
    }

    // =========================================================================
    // HYBRID COACH RUNTIME (LOCAL LFM3 + FIREBASE AI LOGIC GEMINI + VOICE)
    // =========================================================================

    private fun buildCoachPayload(
        pos: ChessPosition,
        eval: EngineEvaluation,
        prevEvalCpWhite: Int,
        lastMoveSan: String,
        moveQuality: MoveQuality
    ): CoachPayload {
        val top = eval.pvLines.firstOrNull()
        return CoachPayload(
            sideToMove = pos.sideToMove.displayName(),
            userLastMove = lastMoveSan,
            moveQuality = moveQuality.label,
            evalBeforeCp = prevEvalCpWhite,
            evalAfterCp = eval.scoreCpWhite,
            bestMoveSan = top?.movesSan?.firstOrNull() ?: "—",
            bestMoveSpoken = top?.bestMoveSpoken ?: "best developing move",
            pvLineSpoken = top?.pvSpoken ?: emptyList(),
            tacticalMotifs = eval.tacticalMotifs,
            opponentThreat = eval.opponentThreatSpoken,
            maiaHumanPrediction = eval.maiaPredictionSpoken ?: ""
        )
    }

    private fun streamCoachFromPayload(
        payload: CoachPayload,
        forceSpeak: Boolean,
        siteLabel: String,
        sourceEval: EngineEvaluation? = null
    ) {
        coachStreamJob?.cancel()
        val persona = currentPersona()
        val s = settings.value
        if (s.coachHideMoves) {
            // Streaming chunks can reveal a move before a later redaction is possible.
            _latestCoachAlert.value = "Move-hiding is on. Ask the coach for a hint."
            return
        }
        val detail = CoachDetailLevel.fromId(s.coachDetailLevelId)
        val llmConfig = s.llmAdvanced
        val pitch = effectivePitchFor(persona)
        val rate = effectiveRateFor(persona)

        coachStreamJob = viewModelScope.launch {
            val installedLlm = modelManager.findBestInstalledLlmPath(s.activeLfm3ModelPath)
            val useCustomApi = llmConfig.coachBackendMode != "local_lfm3" && llmConfig.customApiEnabled &&
                llmConfig.customApiBaseUrl.isNotBlank() &&
                llmConfig.customApiModelName.isNotBlank()
            val useCloudGemini = !useCustomApi && (
                llmConfig.coachBackendMode == "gemini_cloud" ||
                    llmConfig.coachBackendMode == "hybrid_auto"
                )

            var streamedAny = false
            var isFirst = true

            if (useCustomApi) {
                try {
                    customLlmClient.streamTacticalAlert(payload, persona, detail, llmConfig).collect { chunk ->
                        streamedAny = true
                        _latestCoachAlert.value = chunk.fullTextSoFar
                        if (forceSpeak && !voiceEngine.isMuted.value) {
                            voiceEngine.speakStreamChunk(
                                sentence = chunk.sentence,
                                flushPrevious = isFirst,
                                pitch = pitch,
                                rate = rate,
                                speakerId = persona.neuralSpeakerId
                            )
                        }
                        isFirst = false
                        if (chunk.isFinal) {
                            publishHudTelemetry(payload, chunk.fullTextSoFar, persona, siteLabel, sourceEval)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    streamedAny = false
                }
            }

            if (!streamedAny && useCloudGemini) {
                try {
                    geminiCoach.streamTacticalAlert(payload, persona, detail, llmConfig).collect { chunk ->
                        streamedAny = true
                        _latestCoachAlert.value = chunk.fullTextSoFar
                        if (forceSpeak && !voiceEngine.isMuted.value) {
                            voiceEngine.speakStreamChunk(
                                sentence = chunk.sentence,
                                flushPrevious = isFirst,
                                pitch = pitch,
                                rate = rate,
                                speakerId = persona.neuralSpeakerId
                            )
                        }
                        isFirst = false
                        if (chunk.isFinal) {
                            publishHudTelemetry(payload, chunk.fullTextSoFar, persona, siteLabel, sourceEval)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Automatically fall back to offline tactical synthesizer if offline or App Check unavailable
                    streamedAny = false
                }
            }

            // Avoid silently auto-loading a multi-GB GGUF model alongside Stockfish + WebView(s)
            // during Live Arena, active Studio bot play, or Neural Maia unless explicitly selected.
            val allowAutoLocalLlm = llmConfig.coachBackendMode == "local_lfm3" ||
                (!_isLiveMatchActive.value &&
                    _studioState.value.playMode == StudioPlayMode.ANALYZE &&
                    !neuralMaia.selected())
            if (!streamedAny && !useCustomApi && llmConfig.coachBackendMode != "gemini_cloud" && installedLlm != null && allowAutoLocalLlm) {
                try {
                    val text = localGgufCoach.answer(installedLlm, persona,
                        localCoachContext(payload) + "Explain the best move in a few clear sentences.", llmConfig)
                    currentCoroutineContext().ensureActive()
                    streamedAny = true
                    _latestCoachAlert.value = text
                    if (forceSpeak && !voiceEngine.isMuted.value) voiceEngine.speakStreamChunk(text, true, pitch, rate, persona.neuralSpeakerId)
                    publishHudTelemetry(payload, text, persona, siteLabel, sourceEval)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    _statusBanner.value = "Local model unavailable: ${e.message}. Using rule-based coach."
                }
            }

            if (!streamedAny && !useCustomApi && llmConfig.coachBackendMode == "local_lfm3" && installedLlm == null) {
                _statusBanner.value = "Select a GGUF model in AI Lab; using the rule-based coach."
            }

            if (!streamedAny) {
                isFirst = true
                coachEngine.streamTacticalAlert(payload, persona, installedLlm, detail, llmConfig).collect { chunk ->
                    _latestCoachAlert.value = chunk.fullTextSoFar
                    if (forceSpeak && !voiceEngine.isMuted.value) {
                        voiceEngine.speakStreamChunk(
                            sentence = chunk.sentence,
                            flushPrevious = isFirst,
                            pitch = pitch,
                            rate = rate,
                            speakerId = persona.neuralSpeakerId
                        )
                    }
                    isFirst = false
                    if (chunk.isFinal) {
                        publishHudTelemetry(payload, chunk.fullTextSoFar, persona, siteLabel, sourceEval)
                    }
                }
            }
        }
    }

    private fun publishHudTelemetry(
        payload: CoachPayload,
        alertText: String,
        persona: NpcPersona,
        siteLabel: String,
        sourceEval: EngineEvaluation?
    ) {
        val evalObj = sourceEval ?: _studioState.value.evaluation ?: _liveState.value.evaluation
        val matchingBar = when (evalObj?.fen) {
            null -> null
            _liveState.value.barEvaluation?.fen -> _liveState.value.barEvaluation
            _studioState.value.barEvaluation?.fen -> _studioState.value.barEvaluation
            else -> null
        }
        val hudEvalText = when {
            evalObj == null -> "+0.00"
            settings.value.evalBarSource == EvalBarSource.MAIA_WIN_PROB && evalObj.maiaWinProbWhite != null ->
                formatMaiaWinProb(evalObj.maiaWinProbWhite)
            evalObj.isMaiaPrimary ->
                matchingBar?.pvLines?.firstOrNull()?.formattedScore
                    ?: evalObj.maiaWinProbWhite?.let { formatMaiaWinProb(it) }
                    ?: evalObj.pvLines.firstOrNull()?.formattedScore
                    ?: "+0.00"
            else ->
                evalObj.pvLines.firstOrNull()?.formattedScore
                    ?: matchingBar?.pvLines?.firstOrNull()?.formattedScore
                    ?: evalObj.maiaWinProbWhite?.let { formatMaiaWinProb(it) }
                    ?: "+0.00"
        }
        LiveHudTelemetryBus.update { hud ->
            hud.copy(
                evalText = hudEvalText,
                bestMoveSan = payload.bestMoveSan,
                bestMoveSpoken = payload.bestMoveSpoken,
                maiaReplySan = evalObj?.maiaPredictionSan ?: "",
                coachAlert = alertText,
                personaName = persona.name,
                siteName = siteLabel,
                ghostMode = settings.value.ghostMode
            )
        }
    }

    fun triggerCoachAlert(forceSpeak: Boolean = true) {
        val payload = _latestPayload.value ?: return
        streamCoachFromPayload(payload, forceSpeak = forceSpeak, siteLabel = _liveState.value.activeSite.displayName)
    }

    fun askCoachQuestion(question: String) {
        val clean = question.trim()
        if (clean.isBlank()) return
        val persona = currentPersona()
        val s = settings.value
        val questionPosition = _studioState.value.position
        val questionFen = questionPosition.toFen()
        val payload = latestStudioCoachPayload.takeIf { latestStudioCoachFen == questionFen }
        val questionEval = _studioState.value.evaluation?.takeIf { it.fen == questionFen }
        val questionGeneration = coachConversationGeneration.get()
        val detail = CoachDetailLevel.fromId(s.coachDetailLevelId)
        val llmConfig = s.llmAdvanced

        _coachMessages.update { msgs ->
            (msgs + CoachMessage(
                personaId = persona.id,
                personaName = "You",
                text = clean,
                runtimeSource = "User",
                isUserQuery = true
            )).takeLast(16)
        }

        if (_coachQuestionStatus.value == null) _coachQuestionStatus.value = "Waiting for coach…"
        viewModelScope.launch {
          coachQuestionMutex.withLock {
           try {
            if (questionGeneration != coachConversationGeneration.get()) return@withLock
            _coachQuestionStatus.value = "Thinking…"
            val installedLlm = modelManager.findBestInstalledLlmPath(s.activeLfm3ModelPath)
            val useCustomApi = llmConfig.coachBackendMode != "local_lfm3" && llmConfig.customApiEnabled &&
                llmConfig.customApiBaseUrl.isNotBlank() &&
                llmConfig.customApiModelName.isNotBlank()
            val useCloudGemini = !useCustomApi && (
                llmConfig.coachBackendMode == "gemini_cloud" ||
                    llmConfig.coachBackendMode == "hybrid_auto"
                )

            var replyText: String? = null
            var runtimeSource = "Offline rule-based coach"
            var suggestedTools: List<CoachToolAction> = listOf(CoachToolAction.HIGHLIGHT_BEST_ARROW)
            val promptQuestion = if (s.coachHideMoves) {
                CoachIntelligence.MOVE_HIDING_PROMPT_PREFIX + clean
            } else clean

            if (useCustomApi) {
                _coachQuestionStatus.value = "Contacting custom coach…"
                val customResult = customLlmClient.answerUserQuestion(promptQuestion, payload, persona, detail, llmConfig)
                if (customResult.isSuccess) {
                    val (apiText, apiLabel) = customResult.getOrThrow()
                    replyText = apiText
                    runtimeSource = apiLabel
                    suggestedTools = inferToolsForQuestion(clean)
                }
            }

            if (replyText.isNullOrBlank() && shouldUseLocalForCoachQuestion(llmConfig.coachBackendMode, useCustomApi, installedLlm != null) && installedLlm != null) {
                try {
                    _coachQuestionStatus.value = "Waiting for on-device model…"
                    replyText = localGgufCoach.answer(installedLlm, persona,
                        localCoachContext(payload) + "User question: $promptQuestion", llmConfig) { phase ->
                        _coachQuestionStatus.value = when (phase) {
                            LocalGgufPhase.LOADING -> "Loading on-device model…"
                            LocalGgufPhase.GENERATING -> "Coach is thinking on-device…"
                        }
                    }
                    runtimeSource = "On-device GGUF (${java.io.File(installedLlm).name})"
                    suggestedTools = inferToolsForQuestion(clean)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    val fallback = if (useCloudGemini) "Trying cloud coach." else "Using rule-based coach."
                    _statusBanner.value = "Local model unavailable: ${e.message}. $fallback"
                }
            }

            if (replyText.isNullOrBlank() && useCloudGemini) {
                _coachQuestionStatus.value = "Contacting cloud coach…"
                val cloudResult = geminiCoach.answerUserQuestion(promptQuestion, payload, persona, detail, llmConfig)
                if (cloudResult.isSuccess) {
                    val (cloudText, cloudLabel) = cloudResult.getOrThrow()
                    replyText = cloudText
                    runtimeSource = cloudLabel
                    suggestedTools = inferToolsForQuestion(clean)
                }
            }

            if (replyText.isNullOrBlank() && !useCustomApi && llmConfig.coachBackendMode == "local_lfm3" && installedLlm == null) {
                _statusBanner.value = "Select a GGUF model in AI Lab; using the rule-based coach."
            }

            if (replyText.isNullOrBlank()) {
                val (localReply, localTools) = coachEngine.answerUserQuestion(
                    question = clean,
                    payload = payload,
                    persona = persona,
                    installedModelPath = installedLlm,
                    detailLevel = detail,
                    llmConfig = llmConfig
                )
                replyText = localReply
                suggestedTools = localTools
            }

            currentCoroutineContext().ensureActive()
            if (questionGeneration != coachConversationGeneration.get() || _studioState.value.position.toFen() != questionFen) return@withLock
            val rawReply = replyText
            var hideMoves = s.coachHideMoves || settings.value.coachHideMoves
            val topPv = questionEval?.pvLines?.firstOrNull()
            val factWarning = if (hideMoves) null else withContext(Dispatchers.Default) {
                CoachIntelligence.factCheckCoachReply(rawReply, questionPosition, questionEval)
            }
            if (questionGeneration != coachConversationGeneration.get() || _studioState.value.position.toFen() != questionFen) return@withLock
            hideMoves = hideMoves || settings.value.coachHideMoves
            val concepts = CoachIntelligence.extractConceptCitations(rawReply)
            val finalReply = if (hideMoves) {
                CoachIntelligence.redactExactMoves(
                    text = rawReply,
                    bestMoveSan = topPv?.movesSan?.firstOrNull() ?: payload?.bestMoveSan,
                    bestMoveUci = topPv?.movesUci?.firstOrNull()
                )
            } else rawReply
            val citedSquares = if (hideMoves) emptyList() else CoachIntelligence.extractHighlightedSquares(finalReply)
            _coachHighlightSquares.value = CoachIntelligence.squaresFromLabels(citedSquares)
            _coachMessages.update { msgs ->
                (msgs + CoachMessage(
                    personaId = persona.id,
                    personaName = persona.name,
                    text = finalReply,
                    runtimeSource = runtimeSource,
                    payloadJson = if (hideMoves) null else payload?.toCompactJson(),
                    isUserQuery = false,
                    suggestedTools = if (hideMoves) emptyList() else suggestedTools,
                    highlightedSquares = citedSquares,
                    concepts = concepts,
                    factCheckWarning = if (hideMoves) null else factWarning,
                    movesHidden = hideMoves
                )).takeLast(16)
            }
            _latestCoachAlert.value = finalReply
            if (!voiceEngine.isMuted.value) {
                voiceEngine.speakStreamChunk(
                    sentence = finalReply,
                    flushPrevious = true,
                    pitch = effectivePitchFor(persona),
                    rate = effectiveRateFor(persona),
                    speakerId = persona.neuralSpeakerId
                )
            }
            suggestedTools.firstOrNull()?.let { if (!hideMoves) executeCoachTool(it, silent = true) }
           } finally {
            _coachQuestionStatus.value = null
           }
          }
        }
    }

    private fun inferToolsForQuestion(question: String): List<CoachToolAction> {
        val q = question.lowercase()
        return when {
            q.contains("ghost") || q.contains("hide") -> listOf(CoachToolAction.TOGGLE_GHOST)
            q.contains("threat") || q.contains("danger") -> listOf(CoachToolAction.SHOW_THREAT, CoachToolAction.HIGHLIGHT_BEST_ARROW)
            q.contains("maia") || q.contains("reply") || q.contains("opponent") -> listOf(CoachToolAction.SHOW_MAIA_REPLY)
            else -> listOf(CoachToolAction.HIGHLIGHT_BEST_ARROW, CoachToolAction.EXPLAIN_PV)
        }
    }

    fun executeCoachTool(action: CoachToolAction, silent: Boolean = false) {
        when (action) {
            CoachToolAction.HIGHLIGHT_BEST_ARROW -> {
                if (settings.value.ghostMode) toggleGhostMode()
                val bestUci = _studioState.value.evaluation?.pvLines?.firstOrNull()?.movesUci?.firstOrNull()
                val sq = bestUci?.takeIf { it.length >= 4 && it[1] != '@' }?.substring(2, 4)?.let { Square.fromAlgebraic(it) }
                _studioState.update { it.copy(highlightedThreatSquare = sq) }
                if (!silent) _statusBanner.value = "Highlighted best target square ${sq?.algebraic ?: ""}"
            }
            CoachToolAction.SHOW_THREAT -> {
                val pos = _studioState.value.position
                viewModelScope.launch(Dispatchers.Default) {
                    val oppPos = pos.copy(sideToMove = pos.sideToMove.opposite(), enPassantSquare = null)
                    val oppMoves = ChessBoardEngine.generateLegalMoves(oppPos)
                    val threatTarget = oppMoves.maxByOrNull { oppPos.pieceAt(it.to)?.type?.valueCp ?: 0 }?.to
                    _studioState.update { it.copy(highlightedThreatSquare = threatTarget) }
                    if (!silent) {
                        val text = _latestPayload.value?.opponentThreat?.ifBlank {
                            "Threat zone highlighted on ${threatTarget?.algebraic ?: "center"}"
                        } ?: "Threat zone highlighted."
                        _latestCoachAlert.value = text
                    }
                }
            }
            CoachToolAction.EXPLAIN_PV -> {
                val pv = _latestPayload.value?.pvLineSpoken?.joinToString(", then ").orEmpty()
                val explanation = if (pv.isNotBlank()) "Main Stockfish PV: $pv." else "No continuation calculated yet."
                _latestCoachAlert.value = explanation
                if (!silent && !voiceEngine.isMuted.value) {
                    val p = currentPersona()
                    voiceEngine.speakStreamChunk(explanation, true, effectivePitchFor(p), effectiveRateFor(p), p.neuralSpeakerId)
                }
            }
            CoachToolAction.SHOW_MAIA_REPLY -> {
                viewModelScope.launch { prefsStore.setShowMaiaArrow(true) }
                val maia = _studioState.value.evaluation?.maiaPredictionSpoken
                    ?: _liveState.value.evaluation?.maiaPredictionSpoken
                    ?: "natural developing move"
                _latestCoachAlert.value = "Human-style heuristic prediction: $maia."
            }
            CoachToolAction.TOGGLE_GHOST -> toggleGhostMode()
        }
    }

    fun toggleVoiceMute() {
        voiceEngine.setMuted(!voiceEngine.isMuted.value)
    }

    fun previewCoachVoice(persona: NpcPersona) {
        _latestCoachAlert.value = "${persona.name}: ${persona.sampleQuote}"
        voiceEngine.testVoice(persona.sampleQuote, effectivePitchFor(persona), effectiveRateFor(persona), persona.neuralSpeakerId)
    }

    fun testVoiceStudioSample() {
        val persona = currentPersona()
        voiceEngine.testVoice(
            sampleText = "${persona.name} ready. Knight to f 3 controls the center and prepares castling.",
            pitch = effectivePitchFor(persona),
            rate = effectiveRateFor(persona),
            speakerId = persona.neuralSpeakerId
        )
    }

    fun testSystemVoice() {
        voiceEngine.testSystemVoice("Hello, this is your Android system voice. Check your media volume if you cannot hear me.")
    }

    fun refreshDeviceVoices() {
        voiceEngine.refreshVoices()
    }

    fun selectPersona(personaId: String) {
        viewModelScope.launch {
            prefsStore.setPersona(personaId)
            val p = coachEngine.personaById(personaId)
            _latestCoachAlert.value = "${p.name} (${p.titleBadge} ${p.rating}): ${p.sampleQuote}"
            _statusBanner.value = "Active Coach: ${p.name} (${p.titleBadge})"
        }
    }

    // =========================================================================
    // ENGINES, MODELS, ADVANCED HUB & IN-APP UPDATES
    // =========================================================================

    fun updateEngineProfile(updated: EngineProfile) {
        viewModelScope.launch { prefsStore.updateEngineProfile(updated) }
    }

    /** Re-reads this phone's RAM/heap/cores and re-applies it to every profile. */
    fun resetEngineBudgetToDevice() {
        viewModelScope.launch {
            prefsStore.resetEngineBudgetToDevice()
            _statusBanner.value = "Engine budget reset to this device's limits."
        }
    }

    fun updateLlmAdvancedConfig(config: LlmAdvancedConfig) {
        viewModelScope.launch { prefsStore.setLlmAdvancedConfig(config) }
    }

    fun updateVoiceAdvancedConfig(config: VoiceAdvancedConfig) {
        viewModelScope.launch {
            prefsStore.setVoiceAdvancedConfig(config)
            voiceEngine.applyConfig(config, settings.value.selectedLocaleCode)
        }
    }

    fun updateEngineBoardTweaks(config: EngineBoardTweaksConfig) {
        viewModelScope.launch {
            prefsStore.setEngineBoardTweaksConfig(config)
            evaluateStudioPosition(speakAlert = false)
        }
    }

    fun updateUpdatePreferences(config: UpdatePreferencesConfig) {
        viewModelScope.launch { prefsStore.setUpdatePreferencesConfig(config) }
    }

    fun resetAllAdvancedDefaults() {
        viewModelScope.launch {
            prefsStore.resetAdvancedDefaults()
            _statusBanner.value = "All Advanced Hub & LLM defaults restored"
        }
    }

    fun checkForAppUpdates(silent: Boolean = false) {
        if (!silent) requestNotificationPermission()
        val prefs = settings.value.updatePrefs
        updateManager.checkForUpdates(
            manifestUrl = prefs.customManifestUrl,
            channel = prefs.updateChannel,
            silent = silent
        )
    }

    fun applyOtaHotPatch() {
        startBackgroundDownload(com.example.download.DownloadService.OTA)
    }

    fun downloadApkUpdate() {
        startBackgroundDownload(com.example.download.DownloadService.APK)
    }

    fun cancelUpdateDownload() {
        updateManager.cancelDownload()
    }

    fun buildApkInstallIntent(): Intent? = updateManager.createInstallIntent()

    fun buildUnknownSourcesSettingsIntent(): Intent = updateManager.createUnknownSourcesSettingsIntent()

    fun canInstallApkPackages(): Boolean = updateManager.canInstallPackages()

    private val _notificationPermissionRequest = kotlinx.coroutines.flow.MutableStateFlow(0)
    val notificationPermissionRequest = _notificationPermissionRequest.asStateFlow()

    private fun requestNotificationPermission() { _notificationPermissionRequest.value += 1 }

    private fun startBackgroundDownload(action: String, id: String = "", url: String = "") {
        requestNotificationPermission()
        try {
            com.example.download.DownloadService.start(getApplication(), action, id, url)
        } catch (e: Exception) {
            _statusBanner.value = "Couldn't start background download: ${e.localizedMessage}"
        }
    }

    fun downloadModel(modelId: String) {
        startBackgroundDownload(com.example.download.DownloadService.MODEL, modelId)
    }

    fun cancelModelDownload(modelId: String) {
        modelManager.cancelDownload(modelId)
    }

    fun deleteModel(modelId: String) {
        viewModelScope.launch {
            modelManager.deleteModel(modelId)
            voiceEngine.updateSherpaPackStatus(modelManager.findBestInstalledSherpaVoicePath())
            _statusBanner.value = "Local model weights removed"
        }
    }

    fun importLocalModel(
        uri: Uri,
        displayName: String,
        category: ModelCategory,
        customDisplayName: String = ""
    ) {
        viewModelScope.launch {
            val result = modelManager.importLocalModelFromUri(uri, displayName, category, customDisplayName)
            result.onSuccess { path ->
                val finalName = java.io.File(path).name
                if (category == ModelCategory.TTS_SHERPA) {
                    prefsStore.setSherpaVoicePath(path)
                    voiceEngine.updateSherpaPackStatus(path)
                    _statusBanner.value = if (finalName.endsWith(".tar.bz2", true)) "Voice pack saved: $finalName. Select neural voice in settings." else "A full Sherpa .tar.bz2 voice pack is required; a single file cannot run."
                } else {
                    prefsStore.setLfm3ModelPath(path)
                    _statusBanner.value = if (finalName.endsWith(".gguf", true)) "Model saved: $finalName. Choose on-device GGUF in settings." else "Model saved: $finalName. Only GGUF runs locally."
                }
            }.onFailure { err ->
                _statusBanner.value = "Import failed: ${err.message}"
            }
        }
    }

    fun downloadCustomLlmFromUrl(displayName: String, url: String) {
        startBackgroundDownload(com.example.download.DownloadService.CUSTOM, displayName, url)
    }

    fun cancelCustomLlmDownload() {
        modelManager.cancelCustomUrlDownload()
    }

    fun selectActiveLocalLlm(localPath: String, displayName: String) {
        if (!ModelAssetManager.isSupportedLocalLlm(localPath)) {
            _statusBanner.value = "Only GGUF models can run locally."
            return
        }
        viewModelScope.launch {
            prefsStore.setLfm3ModelPath(localPath)
            _statusBanner.value = "Selected $displayName. Choose on-device GGUF in settings."
        }
    }

    fun deleteCustomLlm(localPath: String) {
        viewModelScope.launch {
            modelManager.deleteCustomLlm(localPath)
            if (settings.value.activeLfm3ModelPath == localPath) {
                prefsStore.setLfm3ModelPath(modelManager.findBestInstalledLlmPath() ?: "")
            }
            _statusBanner.value = "Removed custom LLM model"
        }
    }

    fun saveCustomLlmApi(enabled: Boolean, baseUrl: String, modelName: String, apiKey: String) {
        viewModelScope.launch {
            val updated = settings.value.llmAdvanced.copy(
                customApiEnabled = enabled,
                customApiBaseUrl = baseUrl,
                customApiModelName = modelName,
                customApiKey = apiKey
            )
            prefsStore.setLlmAdvancedConfig(updated)
            _statusBanner.value = if (enabled) {
                "Custom LLM API active: $modelName"
            } else {
                "Custom LLM API saved (disabled)"
            }
        }
    }

    fun testCustomLlmApi(
        baseUrl: String,
        modelName: String,
        apiKey: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val res = customLlmClient.testConnection(baseUrl, modelName, apiKey)
            res.onSuccess { msg -> onResult(true, msg) }
                .onFailure { err -> onResult(false, err.message ?: "Connection failed") }
        }
    }

    fun toggleGhostMode() {
        val next = !settings.value.ghostMode
        viewModelScope.launch {
            prefsStore.setGhostMode(next)
            LiveHudTelemetryBus.update { it.copy(ghostMode = next) }
        }
    }

    fun toggleShowHeatmap() {
        viewModelScope.launch { prefsStore.setShowHeatmap(!settings.value.showSquareHeatmap) }
    }

    fun toggleShowMaiaArrow() {
        viewModelScope.launch { prefsStore.setShowMaiaArrow(!settings.value.showMaiaArrow) }
    }

    fun toggleAutoSpeakCoach() {
        viewModelScope.launch { prefsStore.setAutoSpeak(!settings.value.autoSpeakCoach) }
    }

    fun selectAppTheme(id: String) {
        viewModelScope.launch { prefsStore.setAppTheme(id) }
    }

    fun toggleLightDarkTheme() {
        val current = com.example.ui.theme.appThemeById(settings.value.selectedAppThemeId)
        val nextId = if (current.isDark) "soft_pastel_light" else "deep_tide"
        viewModelScope.launch {
            prefsStore.setUseDynamicColor(false)
            prefsStore.setAppTheme(nextId)
        }
    }

    fun selectBoardTheme(id: String) {
        viewModelScope.launch { prefsStore.setBoardTheme(id) }
    }

    private val customBoardMutex = Mutex()

    fun importCustomBoardImage(uri: Uri) {
        viewModelScope.launch {
            customBoardMutex.withLock {
                val app = getApplication<Application>()
                val directory = java.io.File(app.filesDir, "custom_board")
                val result = withContext(Dispatchers.IO) {
                    runCatching { CustomBoardImageImporter.copyToPrivateWebp(app, uri, directory) }
                }
                result.fold(onSuccess = { name ->
                    prefsStore.setCustomBoardFile(name)
                    withContext(Dispatchers.IO) {
                        directory.listFiles()?.filter { it.name.startsWith("board_") && it.name != name }?.forEach { it.delete() }
                    }
                    _statusBanner.value = "Custom board image selected."
                }, onFailure = { error -> _statusBanner.value = "Could not import board: ${error.message}" })
            }
        }
    }

    fun resetCustomBoardImage() {
        viewModelScope.launch {
            customBoardMutex.withLock {
                prefsStore.setCustomBoardFile("")
                withContext(Dispatchers.IO) {
                    java.io.File(getApplication<Application>().filesDir, "custom_board").listFiles()
                        ?.filter { it.name.startsWith("board_") }?.forEach { it.delete() }
                }
                _statusBanner.value = "Custom board image removed."
            }
        }
    }

    fun selectArrowPalette(id: String) {
        viewModelScope.launch { prefsStore.setArrowPalette(id) }
    }

    fun selectArrowStyle(id: String) {
        viewModelScope.launch { prefsStore.setArrowStyle(id) }
    }

    fun selectPieceStyle(id: String) {
        viewModelScope.launch {
            prefsStore.setPieceStyle(id)
            pieceSpriteCache.prefetchStyle(
                PieceVisualStyle.fromId(id),
                settings.value.engineBoardTweaks.enableOnlineSprites
            )
        }
    }

    fun selectMotionSpeed(id: String) {
        viewModelScope.launch { prefsStore.setMotionSpeed(id) }
    }

    fun setArrowOpacity(value: Float) {
        viewModelScope.launch { prefsStore.setArrowOpacity(value) }
    }

    fun setArrowThickness(value: Float) {
        viewModelScope.launch { prefsStore.setArrowThickness(value) }
    }

    fun setMaxPvArrows(count: Int) {
        viewModelScope.launch { prefsStore.setMaxPvArrows(count) }
    }

    fun toggleCurvedKnightArrows() {
        viewModelScope.launch { prefsStore.setCurvedKnightArrows(!settings.value.curvedKnightArrows) }
    }

    fun toggleShowArrowRankBadges() {
        viewModelScope.launch { prefsStore.setShowArrowRankBadges(!settings.value.showArrowRankBadges) }
    }

    fun toggleShowBoardCoordinates() {
        viewModelScope.launch { prefsStore.setShowBoardCoordinates(!settings.value.showBoardCoordinates) }
    }

    fun toggleShowLegalMoveDots() {
        viewModelScope.launch { prefsStore.setShowLegalMoveDots(!settings.value.showLegalMoveDots) }
    }

    fun toggleShowLastMoveHighlight() {
        viewModelScope.launch { prefsStore.setShowLastMoveHighlight(!settings.value.showLastMoveHighlight) }
    }

    fun toggleHapticFeedback() {
        viewModelScope.launch { prefsStore.setHapticFeedback(!settings.value.hapticFeedbackEnabled) }
    }

    fun toggleShowMoveQualityBadges() {
        viewModelScope.launch { prefsStore.setShowMoveQualityBadges(!settings.value.showMoveQualityBadges) }
    }

    fun toggleShowThreatArrow() {
        val next = !settings.value.showThreatArrow
        viewModelScope.launch { prefsStore.setShowThreatArrow(next) }
        if (next) {
            updateThreatAsync(_studioState.value.position)
        }
    }

    fun selectSoundPack(id: String) {
        viewModelScope.launch {
            prefsStore.setSoundPack(id)
            soundEngine.preloadPack(id)
            soundEngine.play(ChessSoundEvent.MOVE, id)
        }
    }

    fun selectCoachDetailLevel(id: String) {
        viewModelScope.launch { prefsStore.setCoachDetailLevel(id) }
    }

    fun setCoachVoiceSpeed(speed: Float) {
        viewModelScope.launch { prefsStore.setCoachVoiceSpeed(speed) }
    }

    fun setShowArrowEvalLabels(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setShowArrowEvalLabels(enabled) }
    }

    fun setShowPremoveArrow(enabled: Boolean) {
        // Premove arrows gate off-turn live searches (LiveSearchPolicy.shouldSearchLiveTurn),
        // so the live policy must be re-run: cancel stale jobs first, then restart without
        // wiping the current overlay (evaluateLiveFen keeps a same-FEN evaluation while
        // re-searching, and clears it itself when the new policy needs no search).
        cancelLiveAnalysisJobs()
        viewModelScope.launch {
            prefsStore.setShowPremoveArrow(enabled)
            kotlinx.coroutines.withTimeoutOrNull(1_000) { settings.first { it.showPremoveArrow == enabled } }
            val live = _liveState.value
            if (live.boardDetected && live.detectedFen.isNotBlank() && !_liveAnalysisPaused.value)
                evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
        }
    }

    fun setShowOpponentMoveGuess(enabled: Boolean) {
        // Same policy gate as the premove arrow (opponent-guess also allows off-turn search).
        cancelLiveAnalysisJobs()
        viewModelScope.launch {
            prefsStore.setShowOpponentMoveGuess(enabled)
            prefsStore.setShowMaiaArrow(enabled)
            kotlinx.coroutines.withTimeoutOrNull(1_000) {
                settings.first { it.showOpponentMoveGuess == enabled && it.showMaiaArrow == enabled }
            }
            val live = _liveState.value
            if (live.boardDetected && live.detectedFen.isNotBlank() && !_liveAnalysisPaused.value)
                evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
        }
    }

    fun setRenderMoveAsSquare(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setRenderMoveAsSquare(enabled) }
    }

    fun setOnlySuggestPiece(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setOnlySuggestPiece(enabled) }
    }

    fun setMovesOnDemand(enabled: Boolean) {
        cancelLiveAnalysisJobs()
        val session = liveSessionGeneration
        val demandRequest = ++liveDemandSettingsGeneration
        // Turning demand mode off must not blank a working same-board overlay while the
        // preference flow catches up. Enabling it invalidates unrestricted results.
        _liveState.update {
            if (enabled) it.copy(demandSquare = null, evaluation = null, barEvaluation = null,
                bookMoves = emptyList(), isEvaluating = false)
            else it.copy(demandSquare = null, isEvaluating = false)
        }
        viewModelScope.launch {
            prefsStore.setMovesOnDemand(enabled)
            if (!enabled) {
                val settingsReady = kotlinx.coroutines.withTimeoutOrNull(1_000) {
                    settings.first { !it.movesOnDemand }
                    true
                } ?: false
                if (settingsReady) restartCurrentLiveSession(
                    session = session,
                    awaitSettings = { true },
                    currentSession = { liveSessionGeneration },
                    currentState = {
                        _liveState.value.takeIf { live ->
                            live.boardDetected && live.detectedFen.isNotBlank() &&
                                !_liveAnalysisPaused.value && !settings.value.movesOnDemand &&
                                demandRequest == liveDemandSettingsGeneration
                        }
                    },
                    restart = { live ->
                        evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
                    }
                ) else {
                    // Bounded fallback: if the preference emission is delayed or lost,
                    // start one unrestricted search explicitly instead of leaving Live Arena blank.
                    if (liveSessionGeneration == session && demandRequest == liveDemandSettingsGeneration) {
                        val live = _liveState.value
                        if (live.boardDetected && live.detectedFen.isNotBlank() && !_liveAnalysisPaused.value) {
                            evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost,
                                speakAlert = false, forceUnrestricted = true)
                        }
                    }
                }
            }
        }
    }

    fun setConcealTrigger(trigger: ConcealTrigger) {
        viewModelScope.launch { prefsStore.setConcealTrigger(trigger) }
    }

    fun toggleConcealAssistance() {
        _assistanceConcealed.update { !it }
    }

    fun setAssistanceConcealed(concealed: Boolean) {
        _assistanceConcealed.value = concealed
    }

    fun setShowHangingPieces(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setShowHangingPieces(enabled) }
        val live = _liveState.value
        if (live.boardDetected) {
            val pos = runCatching { ChessBoardEngine.fromFen(live.detectedFen, ChessVariant.STANDARD) }.getOrNull()
            val baseViewer = if (live.playerColorWhite ?: live.orientationWhite) PieceColor.WHITE else PieceColor.BLACK
            val viewer = if (settings.value.reverseSideMode) baseViewer.opposite() else baseViewer
            _liveState.update {
                it.copy(
                    hangingMarkers = if (enabled && pos != null) BoardTacticalAnalyzer.findHangingPieces(pos, viewer) else emptyList()
                )
            }
        }
    }

    fun setShowOpeningBookArrows(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setShowOpeningBookArrows(enabled)
            val live = _liveState.value
            val book = activeOpeningBook
            if (!enabled) {
                _liveState.update { it.copy(bookMoves = emptyList()) }
            } else if (live.boardDetected && book != null) {
                val pos = runCatching { ChessBoardEngine.fromFen(live.detectedFen, ChessVariant.STANDARD) }.getOrNull()
                val moves = if (pos != null) withContext(Dispatchers.Default) { book.lookup(pos) } else emptyList()
                _liveState.update {
                    if (it.detectedFen == live.detectedFen && book === activeOpeningBook && settings.value.showOpeningBookArrows)
                        it.copy(bookMoves = moves) else it
                }
            }
        }
    }

    fun setBookArrowOpacity(v: Float) {
        viewModelScope.launch { prefsStore.setBookArrowOpacity(v) }
    }

    fun setCoachHideMoves(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setCoachHideMoves(enabled) }
        if (enabled) {
            coachStreamJob?.cancel()
            voiceEngine.stop()
            _latestCoachAlert.value = "Move-hiding is on. Ask the coach for a hint."
            _coachHighlightSquares.value = emptyList()
        }
    }

    fun selectCoachHighlightSquares(labels: List<String>) {
        val next = CoachIntelligence.squaresFromLabels(labels)
        _coachHighlightSquares.update { cur -> if (cur == next) emptyList() else next }
    }

    fun clearCoachConversation() {
        coachConversationGeneration.incrementAndGet()
        coachStreamJob?.cancel()
        _coachQuestionStatus.value = null
        _coachMessages.value = emptyList()
        _coachHighlightSquares.value = emptyList()
    }

    fun lookupStudioOpeningBook(pos: ChessPosition): List<BookMoveEntry> {
        if (!settings.value.showOpeningBookArrows) return emptyList()
        return activeOpeningBook?.lookup(pos).orEmpty()
    }

    fun importOpeningBookBytes(rawName: String, bytes: ByteArray): Result<String> {
        val importGeneration = openingBookGeneration.incrementAndGet()
        val cleanName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "opening_book.bin" }
        if (bytes.size > PolyglotOpeningBook.MAX_BOOK_BYTES) {
            return Result.failure(IllegalArgumentException("Opening book exceeds 32 MB limit."))
        }
        val isEpd = cleanName.endsWith(".epd", ignoreCase = true)
        val parsed = if (isEpd) {
            PolyglotOpeningBook.fromEpdText(cleanName, bytes.toString(Charsets.UTF_8))
        } else {
            PolyglotOpeningBook.fromBinBytes(cleanName, bytes)
        }
        return parsed.mapCatching { book ->
            val dir = java.io.File(getApplication<Application>().filesDir, "opening_books").apply { mkdirs() }
            val dest = java.io.File(dir, cleanName)
            val temporary = java.io.File.createTempFile("book-", ".part", dir)
            try {
                temporary.writeBytes(bytes)
                synchronized(openingBookFileLock) {
                    check(importGeneration == openingBookGeneration.get()) { "Opening book import was superseded." }
                    val renamed = temporary.renameTo(dest) || (dest.delete() && temporary.renameTo(dest))
                    check(renamed) { "Could not save opening book." }
                    // Prune previous book files so replacing with a different filename never leaks storage.
                    dir.listFiles()?.forEach { existing ->
                        if (existing.isFile && existing.name != dest.name && !existing.name.endsWith(".part")) {
                            runCatching { existing.delete() }
                        }
                    }
                    activeOpeningBook = book
                    _openingBookInfo.value = OpeningBookUiInfo(
                        name = book.name,
                        formatLabel = book.format.label,
                        entryCount = book.entryCount,
                        path = dest.absolutePath
                    )
                }
            } finally {
                temporary.delete()
            }
            viewModelScope.launch {
                if (importGeneration == openingBookGeneration.get()) {
                    prefsStore.setOpeningBookPath(dest.absolutePath)
                }
            }
            val live = _liveState.value
            if (live.boardDetected && settings.value.showOpeningBookArrows && importGeneration == openingBookGeneration.get()) {
                val pos = runCatching { ChessBoardEngine.fromFen(live.detectedFen, ChessVariant.STANDARD) }.getOrNull()
                if (pos != null) {
                    val lookedUp = book.lookup(pos)
                    _liveState.update {
                        if (it.detectedFen == live.detectedFen && importGeneration == openingBookGeneration.get()) {
                            it.copy(bookMoves = lookedUp)
                        } else it
                    }
                }
            }
            _statusBanner.value = "Loaded ${book.format.label}: ${book.name} (${book.entryCount} entries)"
            book.name
        }
    }

    fun clearOpeningBook() {
        val clearGeneration = openingBookGeneration.incrementAndGet()
        val oldPath = synchronized(openingBookFileLock) {
            val p = _openingBookInfo.value?.path.orEmpty()
            activeOpeningBook = null
            _openingBookInfo.value = null
            p
        }
        _liveState.update { it.copy(bookMoves = emptyList()) }
        viewModelScope.launch {
            prefsStore.setOpeningBookPath("")
            withContext(Dispatchers.IO) {
                synchronized(openingBookFileLock) {
                    if (clearGeneration != openingBookGeneration.get()) return@synchronized
                    if (oldPath.isNotBlank()) runCatching { java.io.File(oldPath).delete() }
                    val dir = java.io.File(getApplication<Application>().filesDir, "opening_books")
                    dir.listFiles()?.forEach { existing ->
                        if (existing.isFile && !existing.name.endsWith(".part")) {
                            runCatching { existing.delete() }
                        }
                    }
                }
            }
        }
        _statusBanner.value = "Opening book cleared."
    }

    fun setOnlyCalculateOwnTurn(enabled: Boolean) {
        cancelLiveAnalysisJobs()
        _liveState.update { it.copy(evaluation = null, barEvaluation = null, bookMoves = emptyList(), isEvaluating = false) }
        viewModelScope.launch {
            prefsStore.setOnlyCalculateOwnTurn(enabled)
            kotlinx.coroutines.withTimeoutOrNull(1_000) { settings.first { it.onlyCalculateOwnTurn == enabled } }
            val live = _liveState.value
            if (live.boardDetected && !_liveAnalysisPaused.value)
                evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
        }
    }

    fun setLiveAlwaysMyTurn(enabled: Boolean) {
        cancelLiveAnalysisJobs()
        _liveState.update { it.copy(evaluation = null, barEvaluation = null, bookMoves = emptyList(), isEvaluating = false) }
        viewModelScope.launch {
            prefsStore.setLiveAlwaysMyTurn(enabled)
            kotlinx.coroutines.withTimeoutOrNull(1_000) { settings.first { it.liveAlwaysMyTurn == enabled } }
            val live = _liveState.value
            if (live.boardDetected && !_liveAnalysisPaused.value)
                evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
        }
    }

    fun setMoveDisplayDelayMs(delayMs: Int) {
        viewModelScope.launch { prefsStore.setMoveDisplayDelayMs(delayMs) }
    }

    fun saveBulletPreset() {
        viewModelScope.launch {
            prefsStore.saveBulletPreset(settings.value)
            _statusBanner.value = "Current engine and live controls saved as Bullet preset."
        }
    }

    fun resetBulletPreset() { viewModelScope.launch { prefsStore.resetBulletPreset() } }

    fun applyLowLatencyPreset() {
        cancelLiveAnalysisJobs()
        _liveState.update { it.copy(evaluation = null, barEvaluation = null, demandSquare = null, bookMoves = emptyList(), isEvaluating = false) }
        viewModelScope.launch {
            prefsStore.applyLowLatencyPreset()
            val applied = prefsStore.settingsFlow.first()
            kotlinx.coroutines.withTimeoutOrNull(1_000) { settings.first { it == applied } }
            val live = _liveState.value
            if (live.boardDetected && live.detectedFen.isNotBlank() && !_liveAnalysisPaused.value) {
                _liveState.update { it.copy(evaluation = null) }
                evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
            }
        }
    }

    fun setLiveFutureMovesOnHover(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setLiveFutureMovesOnHover(enabled) }
    }

    fun setLiveFutureMoveCount(count: Int) {
        viewModelScope.launch { prefsStore.setLiveFutureMoveCount(count) }
    }

    fun setLiveRenderExternal(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setLiveRenderExternal(enabled) }
    }

    fun setLiveOnlyTopMoves(enabled: Boolean) {
        cancelLiveAnalysisJobs()
        _liveState.update { it.copy(evaluation = null, barEvaluation = null, isEvaluating = false) }
        viewModelScope.launch {
            prefsStore.setLiveOnlyTopMoves(enabled)
            // Bounded wait for the persisted value. Even on timeout or a racing write the
            // analysis must restart: evaluateLiveFen reads the settings current at launch,
            // and bailing out here would strand a cleared overlay with no evaluation.
            kotlinx.coroutines.withTimeoutOrNull(1_000) { settings.first { it.liveOnlyTopMoves == enabled } }
            val live = _liveState.value
            if (live.boardDetected && live.detectedFen.isNotBlank() && !_liveAnalysisPaused.value) {
                _liveState.update { it.copy(evaluation = null) }
                evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
            }
        }
    }

    fun setTtsAnnouncePremove(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setTtsAnnouncePremove(enabled) }
    }

    fun setReverseSideMode(enabled: Boolean) {
        cancelLiveAnalysisJobs()
        _liveState.update { it.copy(evaluation = null, barEvaluation = null, bookMoves = emptyList(), isEvaluating = false) }
        viewModelScope.launch {
            prefsStore.setReverseSideMode(enabled)
            kotlinx.coroutines.withTimeoutOrNull(1_000) { settings.first { it.reverseSideMode == enabled } }
            val live = _liveState.value
            if (live.boardDetected && live.detectedFen.isNotBlank()) {
                val pos = runCatching { ChessBoardEngine.fromFen(live.detectedFen, ChessVariant.STANDARD) }.getOrNull()
                val baseViewer = if (live.playerColorWhite ?: live.orientationWhite) PieceColor.WHITE else PieceColor.BLACK
                val viewer = if (enabled) baseViewer.opposite() else baseViewer
                if (pos != null && settings.value.showHangingPieces) {
                    _liveState.update {
                        if (it.detectedFen == live.detectedFen) {
                            it.copy(hangingMarkers = BoardTacticalAnalyzer.findHangingPieces(pos, viewer))
                        } else it
                    }
                }
                if (!_liveAnalysisPaused.value)
                    evaluateLiveFen(live.detectedFen, live.orientationWhite, live.detectedHost, speakAlert = false)
            }
        }
    }

    fun selectFont(id: String) {
        viewModelScope.launch { prefsStore.setFont(id) }
    }

    fun selectLocale(code: String) {
        viewModelScope.launch { prefsStore.setLocale(code) }
    }

    suspend fun exportConfigJson(): String {
        val json = prefsStore.exportConfigJson()
        _statusBanner.value = "Config JSON exported & copied to clipboard"
        return json
    }

    fun importConfigJson(jsonText: String) {
        viewModelScope.launch {
            val ok = prefsStore.importConfigJson(jsonText)
            _statusBanner.value = if (ok) "A.C.A.S config restored" else "Invalid JSON backup format"
        }
    }

    // =========================================================================
    // A.C.A.S TOOLS: ELOEYE, DOPPELMAIA, BOOKSMITH
    // =========================================================================

    fun runEloEyeBenchmark(tierElo: Int) {
        if (_eloEyeState.value.isRunning) return
        eloEyeJob?.cancel()
        eloEyeJob = viewModelScope.launch {
            val totalPlies = 8
            _eloEyeState.value = EloEyeRunState(
                isRunning = true,
                progressMoves = 0,
                totalMoves = totalPlies,
                liveEstimatedElo = tierElo,
                statusLine = "Running heuristic benchmark at tier $tierElo..."
            )

            var pos = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
            val maiaCfg = MaiaPersonalityConfig(targetElo = tierElo)
            var totalLossCp = 0
            var blunders = 0
            var brilliants = 0
            var completedPlies = 0

            for (ply in 1..totalPlies) {
                if (!isActive) break
                val eval = engineCoordinator.evaluatePosition(
                    pos = pos,
                    profiles = listOf(barProfileFor(conserveMemory = true)),
                    maiaConfig = maiaCfg
                )
                val bestUci = eval.pvLines.firstOrNull()?.movesUci?.firstOrNull()
                val legal = ChessBoardEngine.generateLegalMoves(pos)
                if (legal.isEmpty()) break

                val playedMove = withContext(Dispatchers.Default) {
                    if (ply % 2 == 1) {
                        legal.firstOrNull { it.uci == bestUci } ?: legal.first()
                    } else {
                        engineCoordinator.predictMaiaHumanMove(pos, maiaCfg)?.first ?: legal.first()
                    }
                }
                val san = ChessBoardEngine.moveToSan(pos, playedMove)
                val nextPos = ChessBoardEngine.applyMoveUnchecked(pos, playedMove)
                // Compare both scores in White POV consistently
                val beforeWhite = if (pos.sideToMove == PieceColor.WHITE) {
                    engineCoordinator.staticEvaluate(pos)
                } else {
                    -engineCoordinator.staticEvaluate(pos)
                }
                val afterWhite = if (nextPos.sideToMove == PieceColor.WHITE) {
                    engineCoordinator.staticEvaluate(nextPos)
                } else {
                    -engineCoordinator.staticEvaluate(nextPos)
                }
                val evalDelta = abs(afterWhite - beforeWhite)
                if (evalDelta > 220) blunders++ else if (evalDelta < 35) brilliants++
                totalLossCp += (evalDelta / 6).coerceAtMost(95)
                completedPlies = ply

                val runningAcc = (100 - (totalLossCp / ply).coerceAtMost(55)).coerceIn(45, 99)
                val liveElo = (tierElo + (runningAcc - 72) * 9 - blunders * 40).coerceIn(900, 2650)

                _eloEyeState.value = EloEyeRunState(
                    isRunning = true,
                    progressMoves = ply,
                    totalMoves = totalPlies,
                    liveEstimatedElo = liveElo,
                    statusLine = "Ply $ply/$totalPlies: $san • simulation score $liveElo"
                )
                pos = nextPos
                delay(110L)
            }

            val denom = completedPlies.coerceAtLeast(1)
            val finalAccuracy = (100 - (totalLossCp / denom).coerceAtMost(55)).coerceIn(48, 99)
            val finalElo = (tierElo + (finalAccuracy - 72) * 10 - blunders * 35).coerceIn(950, 2700)

            repository.recordEloEyeSession(
                EloEyeSessionEntity(
                    estimatedElo = finalElo,
                    benchmarkTierElo = tierElo,
                    accuracyPct = finalAccuracy,
                    movesTested = completedPlies,
                    brilliantCount = brilliants,
                    blunderCount = blunders
                )
            )

            _eloEyeState.value = EloEyeRunState(
                isRunning = false,
                progressMoves = completedPlies,
                totalMoves = totalPlies,
                liveEstimatedElo = finalElo,
                hasResult = true,
                statusLine = "Simulation complete: score $finalElo (heuristic tier $tierElo; not a player rating)."
            )
            _statusBanner.value = "EloEye simulation logged: score $finalElo (not a player rating)"
        }
    }

    fun cancelEloEyeBenchmark() {
        eloEyeJob?.cancel()
        _eloEyeState.update { it.copy(isRunning = false, statusLine = "Benchmark cancelled.") }
    }

    fun saveDoppelMaiaProfile(
        name: String,
        targetElo: Int,
        aggression: Float,
        sharpness: Float,
        risk: Float,
        blunderRealism: Float,
        openingStyle: String
    ) {
        val cleanName = name.trim().ifBlank { "Maia-$targetElo Custom" }
        viewModelScope.launch {
            repository.saveDoppelMaia(
                DoppelMaiaProfileEntity(
                    name = cleanName,
                    targetElo = targetElo,
                    aggression = aggression,
                    tacticalSharpness = sharpness,
                    riskAppetite = risk,
                    blunderRealism = blunderRealism,
                    openingStyle = openingStyle,
                    isActive = true
                )
            )
            _statusBanner.value = "Activated DoppelMaia profile: $cleanName"
        }
    }

    fun activateDoppelMaia(id: Long) {
        viewModelScope.launch {
            repository.activateDoppelMaia(id)
            _statusBanner.value = "Switched human-style prediction profile"
        }
    }

    fun deleteDoppelMaia(id: Long) {
        viewModelScope.launch { repository.deleteDoppelMaia(id) }
    }

    fun addBookSmithEntry(bookName: String, uciMove: String, weight: Int, commentary: String) {
        val pos = _studioState.value.position
        val cleanUci = uciMove.trim().lowercase()
        val parsed = ChessMove.fromUci(cleanUci)
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        val matched = parsed?.let { p -> legal.firstOrNull { it.uci == p.uci } }
        if (matched == null) {
            _statusBanner.value = "Move '$cleanUci' is not legal in the active position"
            return
        }
        val san = ChessBoardEngine.moveToSan(pos, matched)
        val fenKey = AcasLocalRepository.fenKeyOf(pos.toFen())

        viewModelScope.launch {
            repository.saveBookEntry(
                BookSmithEntryEntity(
                    bookName = bookName.trim().ifBlank { "Custom Book" },
                    fenKey = fenKey,
                    uciMove = matched.uci,
                    sanMove = san,
                    weight = weight.coerceIn(1, 100),
                    commentary = commentary.trim()
                )
            )
            _statusBanner.value = "BookSmith bound $san to active position"
            evaluateStudioPosition(speakAlert = false)
        }
    }

    fun deleteBookSmithEntry(id: Long) {
        viewModelScope.launch { repository.deleteBookEntry(id) }
    }

    // =========================================================================
    // CHESS.COM GAME REVIEW, PUB-API SYNC & PASSIVE LIVE POST-GAME TRIGGER
    // =========================================================================

    fun setBoardWorkspaceMode(mode: BoardWorkspaceMode) {
        _boardWorkspaceMode.value = mode
        when (mode) {
            BoardWorkspaceMode.ANALYZE -> {
                if (_studioState.value.playMode != StudioPlayMode.ANALYZE) {
                    setStudioPlayMode(StudioPlayMode.ANALYZE)
                }
            }
            BoardWorkspaceMode.PUZZLES -> {
                ensureDailyPuzzleLoaded()
            }
            BoardWorkspaceMode.PLAY -> {
                if (_studioState.value.playMode == StudioPlayMode.ANALYZE) {
                    setStudioPlayMode(StudioPlayMode.PLAY_BOT)
                }
            }
            BoardWorkspaceMode.REVIEW -> Unit
        }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setUseDynamicColor(enabled) }
    }

    fun setShowRecompositionOverlay(enabled: Boolean) {
        if (enabled) {
            RecompositionDebugRegistry.reset()
        }
        viewModelScope.launch { prefsStore.setShowRecompositionOverlay(enabled) }
    }

    fun resetRecompositionCounters() {
        RecompositionDebugRegistry.reset()
    }

    fun onWebViewGameFinished(payloadJson: String) {
        // Page-provided JSON: bound payload, move list, and free-text fields before parsing.
        if (payloadJson.length !in 2..200_000) return
        val parsed = runCatching {
            val obj = JSONObject(payloadJson)
            val arr = obj.optJSONArray("moves")
            val moves = mutableListOf<String>()
            if (arr != null) {
                for (i in 0 until minOf(arr.length(), 1000)) {
                    val m = arr.optString(i).trim().take(12)
                    if (m.isNotEmpty()) moves.add(m)
                }
            }
            if (moves.size < 2) return@runCatching null
            LiveFinishedGameBanner(
                result = obj.optString("result", "*").ifBlank { "*" }.take(8),
                reason = obj.optString("reason", "").take(80),
                site = obj.optString("site", "chess.com").take(40),
                url = obj.optString("url", "").take(300),
                whiteName = obj.optString("white", "White").ifBlank { "White" }.take(48),
                blackName = obj.optString("black", "Black").ifBlank { "Black" }.take(48),
                movesSan = moves
            )
        }.getOrNull() ?: return

        _liveFinishedGame.value = parsed
        liveGameFinished = true
        updateLiveAnalysisPause()
    }

    fun dismissLiveFinishedGameBanner() {
        _liveFinishedGame.value = null
    }

    fun openLiveFinishedGameInReview(): Boolean {
        val finished = _liveFinishedGame.value ?: return false
        val parsed = PgnParser.parseSanMoveList(
            movesSan = finished.movesSan,
            whiteName = finished.whiteName,
            blackName = finished.blackName,
            result = finished.result,
            site = finished.site
        )
        _liveFinishedGame.value = null
        if (parsed == null) {
            _statusBanner.value = "Could not parse live move list — sync your Chess.com username instead."
            _boardWorkspaceMode.value = BoardWorkspaceMode.REVIEW
            return false
        }
        _boardWorkspaceMode.value = BoardWorkspaceMode.REVIEW
        startGameReview(parsed, flipForBlack = !_liveState.value.orientationWhite)
        return true
    }

    fun reviewCurrentStudioGame() {
        val studio = _studioState.value
        val parsed = PgnParser.fromMoveHistory(
            moveHistory = studio.moveHistory,
            positionHistory = studio.positionHistory,
            currentPosition = studio.position,
            variant = studio.variant,
            result = studio.pgnResult,
            whiteName = if (studio.playMode != StudioPlayMode.ANALYZE && !studio.playerColorWhite) {
                if (studio.playMode == StudioPlayMode.PLAY_COACH) currentPersona().name else currentStudioBot().name
            } else "White",
            blackName = if (studio.playMode != StudioPlayMode.ANALYZE && studio.playerColorWhite) {
                if (studio.playMode == StudioPlayMode.PLAY_COACH) currentPersona().name else currentStudioBot().name
            } else "Black"
        )
        if (parsed == null) {
            _statusBanner.value = "Make at least 1 move on the board or import a Chess.com game first."
            return
        }
        _boardWorkspaceMode.value = BoardWorkspaceMode.REVIEW
        startGameReview(parsed, flipForBlack = studio.boardFlipped)
    }

    private val _openImportRequested = MutableStateFlow(false)
    val openImportRequested = _openImportRequested.asStateFlow()
    fun requestChessComImport() { _openImportRequested.value = true }
    fun consumeChessComImportRequest() { _openImportRequested.value = false }

    fun fetchChessComRecentGames(rawUsername: String) {
        requestNotificationPermission()
        val clean = rawUsername.trim()
        chessComFetchJob?.cancel()
        _chessComSyncState.update {
            it.copy(username = clean, isLoading = true, errorMessage = null, games = emptyList())
        }
        chessComFetchJob = viewModelScope.launch {
            val result = chessComApi.fetchRecentGames(clean)
            currentCoroutineContext().ensureActive()
            result.fold(
                onSuccess = { list ->
                    // Persist only after a valid, successful account lookup, including empty accounts.
                    prefsStore.setChessComUsername(clean)
                    _chessComSyncState.update {
                        it.copy(username = clean, isLoading = false,
                            errorMessage = if (list.isEmpty()) "No recent supported games found for $clean." else null,
                            games = list, lastSyncedEpochMs = System.currentTimeMillis())
                    }
                    com.example.notifications.AppNotifications.syncResult(getApplication(), list.size)
                },
                onFailure = { err ->
                    _chessComSyncState.update {
                        it.copy(username = clean, isLoading = false,
                            errorMessage = err.message ?: "Unable to fetch games from Chess.com.", games = emptyList())
                    }
                    com.example.notifications.AppNotifications.syncResult(getApplication(), null)
                }
            )
        }
    }

    fun forgetChessComUsername() {
        chessComFetchJob?.cancel()
        _chessComSyncState.value = ChessComSyncUiState()
        viewModelScope.launch { prefsStore.setChessComUsername("") }
    }

    fun setLichessPerfFilter(filter: LichessPerfFilter) {
        _lichessSyncState.update { it.copy(perfFilter = filter) }
        val user = _lichessSyncState.value.username.ifBlank { settings.value.lichessUsername }
        if (user.isNotBlank() && _lichessSyncState.value.lastSyncedEpochMs > 0L) {
            fetchLichessRecentGames(user, filter)
        }
    }

    fun fetchLichessRecentGames(
        rawUsername: String,
        perfFilter: LichessPerfFilter = _lichessSyncState.value.perfFilter
    ) {
        requestNotificationPermission()
        val clean = rawUsername.trim()
        lichessFetchJob?.cancel()
        _lichessSyncState.update {
            it.copy(username = clean, perfFilter = perfFilter, isLoading = true, errorMessage = null, games = emptyList())
        }
        lichessFetchJob = viewModelScope.launch {
            val result = lichessApi.fetchRecentGames(clean, maxGames = 25, perfFilter = perfFilter)
            currentCoroutineContext().ensureActive()
            result.fold(
                onSuccess = { list ->
                    prefsStore.setLichessUsername(clean)
                    _lichessSyncState.update {
                        it.copy(
                            username = clean,
                            perfFilter = perfFilter,
                            isLoading = false,
                            errorMessage = if (list.isEmpty()) "No recent supported Lichess games found for $clean." else null,
                            games = list,
                            lastSyncedEpochMs = System.currentTimeMillis()
                        )
                    }
                    com.example.notifications.AppNotifications.syncResult(getApplication(), list.size)
                },
                onFailure = { err ->
                    _lichessSyncState.update {
                        it.copy(
                            username = clean,
                            perfFilter = perfFilter,
                            isLoading = false,
                            errorMessage = err.message ?: "Unable to fetch games from Lichess.",
                            games = emptyList()
                        )
                    }
                    com.example.notifications.AppNotifications.syncResult(getApplication(), null)
                }
            )
        }
    }

    fun forgetLichessUsername() {
        lichessFetchJob?.cancel()
        _lichessSyncState.value = LichessSyncUiState()
        viewModelScope.launch { prefsStore.setLichessUsername("") }
    }

    fun importChessComGameForReview(summary: ChessComGameSummary) {
        val parsed = PgnParser.parsePgn(summary.pgn, summary.url, strict = true)
        if (parsed == null || parsed.plies.isEmpty()) {
            _statusBanner.value = "Could not parse PGN for this ${summary.site} game."
            return
        }
        if (summary.rules == "chess960" && (parsed.variant != ChessVariant.CHESS960 ||
                !Regex("""(?im)^\s*\[FEN\s+"[^"]+"\s*]""").containsMatchIn(summary.pgn))) {
            _statusBanner.value = "Chess960 game is missing its starting-position metadata; cannot safely review it."
            return
        }
        val activeUser = if (summary.site.equals("Lichess", ignoreCase = true)) {
            _lichessSyncState.value.username.ifBlank { settings.value.lichessUsername }
        } else {
            _chessComSyncState.value.username.ifBlank { settings.value.chessComUsername }
        }
        val flip = activeUser.isNotBlank() && summary.blackUsername.equals(activeUser, ignoreCase = true)
        val enriched = parsed.copy(
            whiteName = summary.whiteUsername.ifBlank { parsed.whiteName },
            blackName = summary.blackUsername.ifBlank { parsed.blackName },
            whiteElo = summary.whiteRating.takeIf { it > 0 } ?: parsed.whiteElo,
            blackElo = summary.blackRating.takeIf { it > 0 } ?: parsed.blackElo,
            timeControl = summary.timeControlDisplay.ifBlank { parsed.timeControl },
            openingName = summary.openingName.ifBlank { parsed.openingName },
            sourceWhiteAccuracy = summary.whiteAccuracy?.takeIf { it.isFinite() && it in 0.0..100.0 },
            sourceBlackAccuracy = summary.blackAccuracy?.takeIf { it.isFinite() && it in 0.0..100.0 },
            site = summary.site.ifBlank { "Chess.com" }
        )
        _boardWorkspaceMode.value = BoardWorkspaceMode.REVIEW
        startGameReview(enriched, flipForBlack = flip)
    }

    fun importRawPgnIntoStudio(rawPgn: String): Boolean {
        val parsed = PgnParser.parsePgn(rawPgn, strict = true)
        if (parsed == null || parsed.plies.isEmpty()) {
            _statusBanner.value = "Invalid PGN — paste standard moves (e.g. 1. e4 e5 2. Nf3 Nc6)."
            return false
        }
        studioBotJob?.cancel()
        studioClockJob?.cancel()
        val endPos = parsed.positions.last()
        val moveRecords = parsed.plies.map { ply ->
            MoveRecord(
                ply = ply.plyIndex,
                uci = ply.uci,
                san = ply.san,
                fenAfter = ply.fenAfter,
                evalAfterCp = 0,
                quality = MoveQuality.GOOD,
                qualityConfirmed = false
            )
        }
        val status = ChessBoardEngine.evaluateGameStatus(endPos, parsed.positions.dropLast(1))
        clearCoachConversation()
        _boardWorkspaceMode.value = BoardWorkspaceMode.ANALYZE
        _studioState.value = StudioUiState(
            variant = parsed.variant,
            position = endPos,
            positionHistory = parsed.positions.dropLast(1),
            moveHistory = moveRecords,
            lastMove = parsed.plies.last().move,
            opening = OpeningExplorer.recognize(moveRecords.map { it.uci }, endPos),
            capturedDelta = ChessBoardEngine.computeCapturedDelta(endPos),
            playMode = StudioPlayMode.ANALYZE,
            selectedBotId = _studioState.value.selectedBotId,
            playerColorWhite = _studioState.value.playerColorWhite,
            gameStatus = status,
            importedPgnResult = parsed.result.takeIf { it != "*" },
            gameResultText = if (status.isOver) status.message else null
        )
        evaluateStudioPosition(speakAlert = false)
        _statusBanner.value = "Loaded ${parsed.whiteName} vs ${parsed.blackName} into Studio"
        return true
    }

    fun importRawPgnForReview(rawPgn: String): Boolean {
        val parsed = PgnParser.parsePgn(rawPgn, strict = true)
        if (parsed == null || parsed.plies.isEmpty()) {
            _statusBanner.value = "Invalid PGN — paste standard moves (e.g. 1. e4 e5 2. Nf3 Nc6)."
            return false
        }
        _boardWorkspaceMode.value = BoardWorkspaceMode.REVIEW
        startGameReview(parsed, flipForBlack = false)
        return true
    }

    fun startGameReview(
        game: ParsedPgnGame,
        flipForBlack: Boolean = false,
        preset: GameReviewSpeedPreset = settings.value.gameReviewSpeedPreset,
        resumeFrom: List<ReviewedMove> = emptyList(),
        initialSources: Set<String> = emptySet(),
        initialMinDepth: Int? = null,
        initialMaxDepth: Int? = null
    ) {
        requestNotificationPermission()
        gameReviewJob?.cancel()
        // Pause competing engine searches so Stockfish keeps a dedicated hot transposition table
        // and does not stall reconfiguring Threads/Hash between plies.
        studioEvalJob?.cancel()
        studioBarJob?.cancel()
        studioThreatJob?.cancel()
        studioBotJob?.cancel()
        liveEvalJob?.cancel()
        liveBarJob?.cancel()
        puzzleEvalJob?.cancel()
        eloEyeJob?.cancel()
        reviewVariationEvalJob?.cancel()
        if (resumeFrom.isEmpty()) clearCoachConversation()
        lastReviewedGame = game
        lastReviewedFlip = flipForBlack
        val threads = reviewThreads()
        val hashMb = reviewHashMb()
        val sessionId = System.nanoTime()
        val remainingPlies = (game.plies.size - resumeFrom.size).coerceAtLeast(0)
        val initialEta = GameReviewAnalyzer.estimateInitialEtaSec(remainingPlies, preset)
        _gameReviewState.update { prev ->
            if (resumeFrom.isNotEmpty() && prev.isActive && prev.totalPlies == game.plies.size) {
                prev.copy(
                    sessionId = sessionId,
                    isAnalyzing = true,
                    analysisCancelled = false,
                    analysisError = null,
                    speedPreset = preset,
                    estimatedRemainingSec = initialEta,
                    boardFlipped = flipForBlack
                )
            } else {
                GameReviewUiState(
                    sessionId = sessionId, isActive = true, isAnalyzing = true,
                    speedPreset = preset,
                    estimatedRemainingSec = initialEta,
                    totalPlies = game.plies.size,
                    positions = game.positions, boardFlipped = flipForBlack, selectedTabIndex = 1,
                    whiteName = game.whiteName, blackName = game.blackName, whiteElo = game.whiteElo,
                    blackElo = game.blackElo, result = game.result, variant = game.variant,
                    sourceWhiteAccuracy = game.sourceWhiteAccuracy, sourceBlackAccuracy = game.sourceBlackAccuracy
                )
            }
        }
        gameReviewJob = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    OpeningExplorer.ensureBundledLoaded(getApplication())
                }
                GameReviewAnalyzer.analyzeGame(
                    game = game,
                    coordinator = engineCoordinator,
                    sessionId = sessionId,
                    preset = preset,
                    threads = threads,
                    hashMb = hashMb,
                    resumeFrom = resumeFrom,
                    initialSources = initialSources,
                    initialMinDepth = initialMinDepth,
                    initialMaxDepth = initialMaxDepth,
                    customBook = activeOpeningBook,
                    onProgress = { progressState ->
                        _gameReviewState.update { prev ->
                            if (prev.sessionId != sessionId || !prev.isActive || prev.analysisCancelled) return@update prev
                            val keepPly = if (prev.currentPlyIndex > 0) {
                                prev.currentPlyIndex.coerceIn(0, progressState.positions.lastIndex.coerceAtLeast(0))
                            } else progressState.currentPlyIndex
                            progressState.copy(
                                currentPlyIndex = keepPly,
                                boardFlipped = if (prev.positions.isNotEmpty()) prev.boardFlipped else flipForBlack,
                                selectedTabIndex = prev.selectedTabIndex,
                                subMode = prev.subMode,
                                showLineStep = prev.showLineStep,
                                retryFeedback = prev.retryFeedback
                            )
                        }
                    }
                )
                currentCoroutineContext().ensureActive()
                val review = _gameReviewState.value
                if (review.sessionId == sessionId && review.isActive && !review.analysisCancelled) {
                    com.example.notifications.AppNotifications.reviewResult(getApplication(), true)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                _gameReviewState.update { prev ->
                    if (prev.sessionId != sessionId || !prev.isActive || prev.analysisCancelled) prev else prev.copy(
                        isAnalyzing = false, analysisError = e.message ?: "Game review failed.")
                }
                val review = _gameReviewState.value
                if (review.sessionId == sessionId && review.isActive && !review.analysisCancelled) {
                    com.example.notifications.AppNotifications.reviewResult(getApplication(), false)
                }
            }
        }
    }

    fun exitGameReview() {
        gameReviewJob?.cancel()
        reviewVariationEvalJob?.cancel()
        _gameReviewState.value = GameReviewUiState()
    }

    fun cancelGameReviewAnalysis() {
        gameReviewJob?.cancel()
        _gameReviewState.update { if (it.isAnalyzing) it.copy(isAnalyzing = false, analysisCancelled = true) else it }
    }

    fun reviewSelectTab(index: Int) {
        _gameReviewState.update { it.copy(selectedTabIndex = index.coerceIn(0, 1)) }
    }

    fun reviewFlipBoard() {
        _gameReviewState.update { it.copy(boardFlipped = !it.boardFlipped) }
    }

    fun reviewJumpToPly(plyIndex: Int) {
        reviewVariationEvalJob?.cancel()
        _gameReviewState.update { st ->
            val maxIdx = (st.positions.size - 1).coerceAtLeast(0)
            st.copy(
                currentPlyIndex = plyIndex.coerceIn(0, maxIdx),
                subMode = GameReviewSubMode.NORMAL,
                showLineStep = 0,
                retryFeedback = null,
                selectedTabIndex = 0,
                variationPositions = emptyList(),
                variationMovesSan = emptyList(),
                variationLastMove = null,
                variationEvaluation = null,
                isEvaluatingVariation = false
            )
        }
    }

    fun reviewStepBack() {
        val st = _gameReviewState.value
        if (st.isExploringVariation) {
            reviewUndoExploreMove()
            return
        }
        val cur = st.currentPlyIndex
        if (cur > 0) reviewJumpToPly(cur - 1)
    }

    fun reviewStepForward() {
        val st = _gameReviewState.value
        val maxIdx = (st.positions.size - 1).coerceAtLeast(0)
        if (st.currentPlyIndex < maxIdx) reviewJumpToPly(st.currentPlyIndex + 1)
    }

    fun reviewJumpStart() = reviewJumpToPly(0)

    fun reviewJumpEnd() {
        val maxIdx = (_gameReviewState.value.positions.size - 1).coerceAtLeast(0)
        reviewJumpToPly(maxIdx)
    }

    fun reviewJumpToNextKeyMoment() {
        val st = _gameReviewState.value
        if (st.keyMomentPlies.isEmpty()) {
            reviewSelectTab(1)
            return
        }
        val next = st.keyMomentPlies.firstOrNull { it > st.currentPlyIndex }
        if (next != null) {
            reviewJumpToPly(next)
        } else {
            // Reached the end of key moments — show Summary overview
            reviewSelectTab(1)
        }
    }

    fun reviewToggleShowBest() {
        reviewVariationEvalJob?.cancel()
        _gameReviewState.update { st ->
            val nextMode = if (st.subMode == GameReviewSubMode.SHOWING_BEST) {
                GameReviewSubMode.NORMAL
            } else {
                GameReviewSubMode.SHOWING_BEST
            }
            st.copy(
                subMode = nextMode,
                showLineStep = 0,
                retryFeedback = null,
                variationPositions = emptyList(),
                variationMovesSan = emptyList(),
                variationLastMove = null,
                variationEvaluation = null,
                isEvaluatingVariation = false
            )
        }
    }

    fun reviewToggleShowLine() {
        reviewVariationEvalJob?.cancel()
        _gameReviewState.update { st ->
            if (st.subMode == GameReviewSubMode.SHOWING_LINE) {
                st.copy(
                    subMode = GameReviewSubMode.NORMAL,
                    showLineStep = 0,
                    variationPositions = emptyList(),
                    variationMovesSan = emptyList(),
                    variationLastMove = null,
                    variationEvaluation = null,
                    isEvaluatingVariation = false
                )
            } else {
                val maxSteps = st.currentReviewedMove?.bestLineUci?.size ?: 0
                if (maxSteps == 0) st
                else st.copy(
                    subMode = GameReviewSubMode.SHOWING_LINE,
                    showLineStep = 1,
                    retryFeedback = null,
                    variationPositions = emptyList(),
                    variationMovesSan = emptyList(),
                    variationLastMove = null,
                    variationEvaluation = null,
                    isEvaluatingVariation = false
                )
            }
        }
    }

    fun reviewStepShowLine(delta: Int) {
        _gameReviewState.update { st ->
            val maxSteps = st.currentReviewedMove?.bestLineUci?.size ?: 0
            if (maxSteps == 0) return@update st.copy(subMode = GameReviewSubMode.NORMAL, showLineStep = 0)
            val next = (st.showLineStep + delta).coerceIn(1, maxSteps)
            st.copy(subMode = GameReviewSubMode.SHOWING_LINE, showLineStep = next)
        }
    }

    fun reviewStartRetry() {
        val cur = _gameReviewState.value.currentReviewedMove ?: return
        if (!cur.quality.isRetryable) return
        reviewVariationEvalJob?.cancel()
        _gameReviewState.update {
            it.copy(
                subMode = GameReviewSubMode.RETRY_ATTEMPT,
                showLineStep = 0,
                retryFeedback = null,
                variationPositions = emptyList(),
                variationMovesSan = emptyList(),
                variationLastMove = null,
                variationEvaluation = null,
                isEvaluatingVariation = false
            )
        }
    }

    fun reviewExitSubMode() {
        reviewVariationEvalJob?.cancel()
        _gameReviewState.update {
            it.copy(
                subMode = GameReviewSubMode.NORMAL,
                showLineStep = 0,
                retryFeedback = null,
                variationPositions = emptyList(),
                variationMovesSan = emptyList(),
                variationLastMove = null,
                variationEvaluation = null,
                isEvaluatingVariation = false
            )
        }
    }

    /**
     * Allows freely moving pieces on the board at ANY point during Game Review to explore
     * custom "what-if" variations with live engine evaluation and arrow suggestions.
     */
    fun reviewPlayExploreMove(from: Square, to: Square) {
        val st = _gameReviewState.value
        if (!st.isActive) return
        val basePos = when {
            st.isExploringVariation -> st.variationPositions.last()
            st.subMode == GameReviewSubMode.SHOWING_BEST && st.currentReviewedMove != null ->
                ChessBoardEngine.fromFen(st.currentReviewedMove!!.fenBefore, st.variant)
            else -> st.currentPosition
        }
        val legal = ChessBoardEngine.generateLegalMoves(basePos)
        val chosen = legal.firstOrNull {
            it.from == from && it.to == to && (it.promotion == null || it.promotion == PieceType.QUEEN)
        } ?: return

        val san = ChessBoardEngine.moveToSan(basePos, chosen)
        val nextPos = ChessBoardEngine.applyMoveUnchecked(basePos, chosen)
        val isCapture = basePos.pieceAt(chosen.to) != null || chosen.isEnPassant
        val isCheck = ChessBoardEngine.isKingInCheck(nextPos, nextPos.sideToMove)
        val soundEvent = when {
            isCheck -> ChessSoundEvent.CHECK
            chosen.promotion != null -> ChessSoundEvent.PROMOTION
            chosen.isCastle -> ChessSoundEvent.CASTLE
            isCapture -> ChessSoundEvent.CAPTURE
            else -> ChessSoundEvent.MOVE
        }
        soundEngine.play(soundEvent, settings.value.selectedSoundPackId)

        val newPositions = if (st.isExploringVariation) st.variationPositions + nextPos else listOf(nextPos)
        val newSans = if (st.isExploringVariation) st.variationMovesSan + san else listOf(san)

        _gameReviewState.update {
            it.copy(
                subMode = GameReviewSubMode.EXPLORING_VARIATION,
                showLineStep = 0,
                retryFeedback = null,
                variationPositions = newPositions,
                variationMovesSan = newSans,
                variationLastMove = chosen,
                isEvaluatingVariation = true
            )
        }
        evaluateReviewVariationPosition(nextPos, st.sessionId)
    }

    fun reviewUndoExploreMove() {
        val st = _gameReviewState.value
        if (!st.isExploringVariation) return
        if (st.variationPositions.size <= 1) {
            reviewExitSubMode()
            return
        }
        val trimmedPositions = st.variationPositions.dropLast(1)
        val trimmedSans = st.variationMovesSan.dropLast(1)
        val prevPos = trimmedPositions.last()
        _gameReviewState.update {
            it.copy(
                variationPositions = trimmedPositions,
                variationMovesSan = trimmedSans,
                variationLastMove = null,
                isEvaluatingVariation = true
            )
        }
        evaluateReviewVariationPosition(prevPos, st.sessionId)
    }

    private fun evaluateReviewVariationPosition(pos: ChessPosition, targetSessionId: Long) {
        reviewVariationEvalJob?.cancel()
        val targetFen = pos.toFen()
        reviewVariationEvalJob = viewModelScope.launch {
            val eval = try {
                GameReviewAnalyzer.evaluateReviewPosition(
                    pos,
                    engineCoordinator,
                    preset = _gameReviewState.value.speedPreset,
                    threads = reviewThreads(),
                    hashMb = reviewHashMb()
                )
            }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                _gameReviewState.update { current ->
                    if (current.sessionId == targetSessionId) current.copy(isEvaluatingVariation = false) else current
                }
                _statusBanner.value = e.message ?: "Variation evaluation failed."
                return@launch
            }
            _gameReviewState.update { cur ->
                if (cur.sessionId == targetSessionId &&
                    cur.isExploringVariation &&
                    cur.variationPositions.lastOrNull()?.toFen() == targetFen
                ) {
                    cur.copy(variationEvaluation = eval, isEvaluatingVariation = false)
                } else {
                    cur
                }
            }
        }
    }

    fun reviewSubmitRetryMove(from: Square, to: Square) {
        val st = _gameReviewState.value
        if (st.subMode != GameReviewSubMode.RETRY_ATTEMPT) return
        val reviewed = st.currentReviewedMove ?: return
        val posBefore = ChessBoardEngine.fromFen(reviewed.fenBefore, st.variant)
        val legal = ChessBoardEngine.generateLegalMoves(posBefore)
        val candidate = legal.firstOrNull { it.from == from && it.to == to && (it.promotion == null || it.promotion == PieceType.QUEEN) }
            ?: return

        val targetSessionId = st.sessionId
        val targetPlyIndex = st.currentPlyIndex
        viewModelScope.launch {
            val feedback = try { GameReviewAnalyzer.evaluateRetryAttempt(
                reviewedMove = reviewed,
                attemptedMove = candidate,
                variant = st.variant,
                coordinator = engineCoordinator,
                preset = st.speedPreset,
                threads = reviewThreads(),
                hashMb = reviewHashMb()
            ) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                _statusBanner.value = e.message ?: "Retry evaluation failed."
                return@launch
            }
            soundEngine.play(
                if (feedback.succeeded) ChessSoundEvent.MOVE else ChessSoundEvent.CHECK,
                settings.value.selectedSoundPackId
            )
            _gameReviewState.update { cur ->
                if (cur.sessionId == targetSessionId &&
                    cur.currentPlyIndex == targetPlyIndex &&
                    cur.subMode == GameReviewSubMode.RETRY_ATTEMPT
                ) {
                    cur.copy(retryFeedback = feedback)
                } else cur
            }
        }
    }

    // =========================================================================
    // DAILY TACTICAL PUZZLE MODULE (LICHESS + CHESS.COM + OFFLINE + ENGINE CHECK)
    // =========================================================================

    fun ensureDailyPuzzleLoaded() {
        val current = _puzzleState.value
        if (current.activePuzzle == null) {
            loadPuzzleForSource(current.selectedSource, forceRefresh = false)
        } else {
            refreshPuzzleStats()
        }
    }

    fun selectOfflinePuzzleDifficulty(difficulty: OfflinePuzzleDifficulty) {
        if (_puzzleState.value.offlineDifficulty == difficulty && _puzzleState.value.selectedSource == PuzzleSource.OFFLINE_PACK) return
        _puzzleState.update { it.copy(offlineDifficulty = difficulty) }
        loadPuzzleForSource(PuzzleSource.OFFLINE_PACK, forceRefresh = true)
    }

    fun selectOfflinePuzzleTheme(theme: OfflinePuzzleTheme) {
        if (_puzzleState.value.offlineTheme == theme && _puzzleState.value.selectedSource == PuzzleSource.OFFLINE_PACK) return
        _puzzleState.update { it.copy(offlineTheme = theme) }
        loadPuzzleForSource(PuzzleSource.OFFLINE_PACK, forceRefresh = true)
    }

    private suspend fun ensureSolvedPuzzleIds(): MutableSet<String> {
        cachedSolvedPuzzleIds?.let { return it }
        val loaded = repository.getSolvedPuzzleIds().toMutableSet()
        cachedSolvedPuzzleIds = loaded
        return loaded
    }

    private fun rememberRecentOfflinePuzzle(id: String) {
        recentOfflinePuzzleIds.addLast(id)
        while (recentOfflinePuzzleIds.size > 200) {
            recentOfflinePuzzleIds.removeFirst()
        }
    }

    private suspend fun pickVerifiedOfflinePuzzle(
        difficulty: OfflinePuzzleDifficulty,
        theme: OfflinePuzzleTheme
    ): TacticalPuzzle {
        withContext(Dispatchers.IO) {
            OfflinePuzzleBank.ensureLoaded(getApplication())
        }
        val solvedIds = ensureSolvedPuzzleIds()
        val userRating = settings.value.puzzleRating
        val recentSnapshot = recentOfflinePuzzleIds.toHashSet()
        val picked = withContext(Dispatchers.Default) {
            OfflinePuzzleBank.pickNextPuzzle(
                userRating = userRating,
                difficulty = difficulty,
                theme = theme,
                solvedIds = solvedIds,
                recentIds = recentSnapshot
            )
        }
        rememberRecentOfflinePuzzle(picked.id)
        val total = OfflinePuzzleBank.totalAvailableCount
        val matching = OfflinePuzzleBank.countMatching(difficulty, theme)
        val offlineSolved = solvedIds.count { it.startsWith("offline_") }
        _puzzleState.update {
            it.copy(
                offlineTotalCount = total,
                offlineMatchingCount = matching,
                offlineSolvedCount = offlineSolved
            )
        }
        return picked
    }

    fun selectPuzzleSource(source: PuzzleSource) {
        loadPuzzleForSource(source, forceRefresh = false)
    }

    fun loadPuzzleForSource(source: PuzzleSource, forceRefresh: Boolean = false) {
        puzzleEvalJob?.cancel()
        puzzleTransitionJob?.cancel()
        puzzleAttemptSnapshotPos = null
        puzzleAttemptSnapshotLastMove = null

        val s = settings.value
        _puzzleState.update {
            it.copy(
                selectedSource = source,
                status = PuzzleSolveStatus.LOADING,
                feedbackHeadline = "Loading ${source.badgeLabel}...",
                feedbackDetail = if (source == PuzzleSource.OFFLINE_PACK) {
                    "Preparing curated offline tactical training."
                } else {
                    "Fetching live tactics & syncing local engine trainer."
                },
                selectedSquare = null,
                legalTargets = emptyList(),
                pendingPromotion = null,
                lastMoveQuality = null,
                isAltWinAccepted = false,
                refutationMove = null,
                hintTier = 0,
                hintOriginSquare = null,
                hintArrowEval = null,
                lastRatingDelta = null,
                offlineFallbackNotice = null,
                errorMessage = null,
                puzzleRating = s.puzzleRating,
                bestStreak = s.puzzleBestStreak
            )
        }

        puzzleTransitionJob = viewModelScope.launch {
            refreshPuzzleStatsSync()
            val today = TacticalPuzzleClient.todayDateKey()

            if (source == PuzzleSource.OFFLINE_PACK) {
                val stNow = _puzzleState.value
                val puzzle = pickVerifiedOfflinePuzzle(stNow.offlineDifficulty, stNow.offlineTheme)
                val cached = repository.findPuzzleById(puzzle.id)
                presentPuzzle(puzzle, fallbackNotice = null, alreadySolved = cached?.solved == true)
                return@launch
            }

            // Check Room cache first for Daily puzzles unless forceRefresh is requested
            if (!forceRefresh && (source == PuzzleSource.LICHESS_DAILY || source == PuzzleSource.CHESSCOM_DAILY)) {
                val cached = repository.findCachedDailyPuzzle(today, source.id)
                val restored = cached?.let { TacticalPuzzle.fromRecordEntity(it) }
                if (restored != null) {
                    presentPuzzle(restored, fallbackNotice = null, alreadySolved = cached.solved)
                    return@launch
                }
            }

            val result = when (source) {
                PuzzleSource.LICHESS_DAILY -> puzzleClient.fetchLichessDaily()
                PuzzleSource.CHESSCOM_DAILY -> puzzleClient.fetchChessComDaily()
                PuzzleSource.CHESSCOM_RANDOM -> puzzleClient.fetchChessComRandom()
                PuzzleSource.OFFLINE_PACK -> Result.success(
                    pickVerifiedOfflinePuzzle(_puzzleState.value.offlineDifficulty, _puzzleState.value.offlineTheme)
                )
            }

            result.fold(
                onSuccess = { fetched ->
                    val existing = repository.findPuzzleById(fetched.id)
                    if (existing == null) {
                        repository.upsertPuzzleRecord(fetched.toRecordEntity())
                    }
                    presentPuzzle(
                        puzzle = fetched,
                        fallbackNotice = null,
                        alreadySolved = existing?.solved == true
                    )
                },
                onFailure = { err ->
                    // Graceful offline fallback drawing from the full verified offline puzzle bank
                    val stNow = _puzzleState.value
                    val fallback = pickVerifiedOfflinePuzzle(stNow.offlineDifficulty, stNow.offlineTheme)
                    val bankSize = OfflinePuzzleBank.totalAvailableCount
                    val notice = "Offline mode (${err.message?.take(42) ?: "network unavailable"}) — loaded from ${"%,d".format(java.util.Locale.US, bankSize)} verified offline tactics."
                    presentPuzzle(puzzle = fallback, fallbackNotice = notice, alreadySolved = false)
                }
            )
        }
    }

    fun nextTrainingPuzzle() {
        val current = _puzzleState.value
        val packSize = OfflinePuzzleBank.totalAvailableCount.coerceAtLeast(1)
        when (current.selectedSource) {
            PuzzleSource.OFFLINE_PACK -> {
                _puzzleState.update { it.copy(offlinePackIndex = (it.offlinePackIndex + 1) % packSize) }
                loadPuzzleForSource(PuzzleSource.OFFLINE_PACK, forceRefresh = true)
            }
            PuzzleSource.CHESSCOM_RANDOM -> {
                _puzzleState.update { it.copy(offlinePackIndex = (it.offlinePackIndex + 1) % packSize) }
                loadPuzzleForSource(PuzzleSource.CHESSCOM_RANDOM, forceRefresh = true)
            }
            PuzzleSource.LICHESS_DAILY -> {
                loadPuzzleForSource(PuzzleSource.CHESSCOM_DAILY, forceRefresh = false)
            }
            PuzzleSource.CHESSCOM_DAILY -> {
                loadPuzzleForSource(PuzzleSource.CHESSCOM_RANDOM, forceRefresh = true)
            }
        }
    }

    fun retryCurrentPuzzle() {
        val st = _puzzleState.value
        val active = st.activePuzzle ?: return
        if (st.status == PuzzleSolveStatus.WRONG_RETRY && puzzleAttemptSnapshotPos != null) {
            val restorePos = puzzleAttemptSnapshotPos!!
            val restoreMove = puzzleAttemptSnapshotLastMove
            puzzleAttemptSnapshotPos = null
            puzzleAttemptSnapshotLastMove = null
            _puzzleState.update {
                it.copy(
                    position = restorePos,
                    lastMove = restoreMove,
                    selectedSquare = null,
                    legalTargets = emptyList(),
                    pendingPromotion = null,
                    status = PuzzleSolveStatus.PLAYER_TURN,
                    lastMoveQuality = null,
                    refutationMove = null,
                    feedbackHeadline = "Your turn — find the best move for ${active.solverColor.displayName()}",
                    feedbackDetail = "Engine trainer ready. Play the strongest tactical continuation."
                )
            }
            return
        }
        puzzleTransitionJob?.cancel()
        puzzleTransitionJob = viewModelScope.launch {
            presentPuzzle(active, fallbackNotice = st.offlineFallbackNotice, alreadySolved = false)
        }
    }

    fun flipPuzzleBoard() {
        _puzzleState.update { it.copy(boardFlipped = !it.boardFlipped) }
    }

    fun analyzePuzzleInStudio() {
        val pos = _puzzleState.value.position
        val flipped = _puzzleState.value.boardFlipped
        loadFenIntoStudio(pos.toFen())
        _studioState.update { it.copy(boardFlipped = flipped) }
        setBoardWorkspaceMode(BoardWorkspaceMode.ANALYZE)
        _statusBanner.value = "Loaded puzzle position into Analysis Studio"
    }

    fun onPuzzleSquareTap(sq: Square) {
        val st = _puzzleState.value
        if (st.status != PuzzleSolveStatus.PLAYER_TURN) return
        val pos = st.position
        val selected = st.selectedSquare

        if (selected != null && sq in st.legalTargets) {
            attemptPuzzleMove(selected, sq)
            return
        }

        val piece = pos.pieceAt(sq)
        if (piece != null && piece.color == pos.sideToMove) {
            val legal = ChessBoardEngine.generateLegalMoves(pos)
                .filter { it.from == sq }
                .map { it.to }
                .distinct()
            _puzzleState.update {
                it.copy(selectedSquare = sq, legalTargets = legal)
            }
        } else {
            _puzzleState.update {
                it.copy(selectedSquare = null, legalTargets = emptyList())
            }
        }
    }

    fun onPuzzleDragMove(from: Square, to: Square): Boolean {
        val st = _puzzleState.value
        if (st.status != PuzzleSolveStatus.PLAYER_TURN) return false
        return attemptPuzzleMove(from, to)
    }

    private fun attemptPuzzleMove(from: Square, to: Square): Boolean {
        val st = _puzzleState.value
        if (st.status != PuzzleSolveStatus.PLAYER_TURN) return false
        val pos = st.position
        val legal = ChessBoardEngine.generateLegalMoves(pos).filter { it.from == from && it.to == to }
        if (legal.isEmpty()) {
            _puzzleState.update { it.copy(selectedSquare = null, legalTargets = emptyList()) }
            return false
        }

        val hasPromotionChoices = legal.any { it.promotion != null }
        if (hasPromotionChoices) {
            val autoQueen = settings.value.engineBoardTweaks.autoPromoteQueen
            // If puzzle specifically requires underpromotion, let user pick unless autoPromoteQueen is explicitly on
            val expectedUci = st.activePuzzle?.solutionUci?.getOrNull(st.solutionStepIndex).orEmpty()
            val needsUnderpromotion = expectedUci.length == 5 && expectedUci.last() != 'q'
            if (autoQueen && !needsUnderpromotion) {
                val queenMove = legal.firstOrNull { it.promotion == PieceType.QUEEN } ?: legal.first()
                submitPuzzleMove(queenMove)
            } else {
                _puzzleState.update {
                    it.copy(
                        selectedSquare = null,
                        legalTargets = emptyList(),
                        pendingPromotion = from to to
                    )
                }
            }
            return true
        }

        submitPuzzleMove(legal.first())
        return true
    }

    fun confirmPuzzlePromotion(pieceType: PieceType) {
        val st = _puzzleState.value
        val pending = st.pendingPromotion ?: return
        val legal = ChessBoardEngine.generateLegalMoves(st.position)
        val chosen = legal.firstOrNull {
            it.from == pending.first && it.to == pending.second && it.promotion == pieceType
        }
        _puzzleState.update { it.copy(pendingPromotion = null) }
        if (chosen != null) submitPuzzleMove(chosen)
    }

    fun cancelPuzzlePromotion() {
        _puzzleState.update { it.copy(pendingPromotion = null) }
    }

    private fun submitPuzzleMove(move: ChessMove) {
        val st = _puzzleState.value
        val puzzle = st.activePuzzle ?: return
        val posBefore = st.position
        val step = st.solutionStepIndex
        val expectedUci = puzzle.solutionUci.getOrNull(step) ?: return
        val sanPlayed = ChessBoardEngine.moveToSan(posBefore, move)
        val afterMovePos = ChessBoardEngine.applyMoveUnchecked(posBefore, move)

        playMoveSoundForTransition(posBefore, afterMovePos, move)

        // 1. Exact mainline solution match
        if (move.uci.equals(expectedUci, ignoreCase = true)) {
            val nextStep = step + 1
            val afterStatus = ChessBoardEngine.evaluateGameStatus(afterMovePos, emptyList())
            if (nextStep >= puzzle.solutionUci.size || afterStatus.termination == GameTermination.CHECKMATE) {
                completePuzzleSolved(
                    puzzle = puzzle,
                    finalPos = afterMovePos,
                    lastMove = move,
                    isAltWin = false,
                    headline = if (afterStatus.termination == GameTermination.CHECKMATE) {
                        "Checkmate! ($sanPlayed)"
                    } else {
                        "Puzzle Solved! ($sanPlayed)"
                    },
                    detail = "Exact mainline tactic completed cleanly."
                )
            } else {
                _puzzleState.update {
                    it.copy(
                        position = afterMovePos,
                        lastMove = move,
                        moveCount = it.moveCount + 1,
                        selectedSquare = null,
                        legalTargets = emptyList(),
                        solutionStepIndex = nextStep,
                        status = PuzzleSolveStatus.OPPONENT_REPLY,
                        lastMoveQuality = MoveQuality.BEST,
                        refutationMove = null,
                        hintTier = 0,
                        hintOriginSquare = null,
                        hintArrowEval = null,
                        feedbackHeadline = "Great move! $sanPlayed",
                        feedbackDetail = "Keep going — opponent is responding..."
                    )
                }
                scheduleOpponentReply(puzzle, afterMovePos, nextStep)
            }
            return
        }

        // 2. Immediate alternative checkmate check (zero latency!)
        val afterStatus = ChessBoardEngine.evaluateGameStatus(afterMovePos, emptyList())
        if (afterStatus.termination == GameTermination.CHECKMATE) {
            completePuzzleSolved(
                puzzle = puzzle,
                finalPos = afterMovePos,
                lastMove = move,
                isAltWin = true,
                headline = "Brilliant Alt-Mate! ($sanPlayed#)",
                detail = "Engine verified immediate checkmate — full credit awarded!"
            )
            return
        }

        // 3. On-device engine verification for alternative wins & sharp refutations
        puzzleAttemptSnapshotPos = posBefore
        puzzleAttemptSnapshotLastMove = st.lastMove
        _puzzleState.update {
            it.copy(
                position = afterMovePos,
                lastMove = move,
                moveCount = it.moveCount + 1,
                selectedSquare = null,
                legalTargets = emptyList(),
                status = PuzzleSolveStatus.CHECKING_ENGINE,
                lastMoveQuality = null,
                refutationMove = null,
                feedbackHeadline = "Checking $sanPlayed with engine...",
                feedbackDetail = "Evaluating alternative win lines and opponent refutations."
            )
        }

        puzzleEvalJob?.cancel()
        puzzleEvalJob = viewModelScope.launch(Dispatchers.Default) {
            val solverColor = puzzle.solverColor
            val expectedMove = ChessBoardEngine.generateLegalMoves(posBefore)
                .firstOrNull { it.uci.equals(expectedUci, ignoreCase = true) }
            val expectedAfterPos = expectedMove?.let { ChessBoardEngine.applyMoveUnchecked(posBefore, it) }

            val (puzzleThreads, puzzleHashMb) = interactiveBudget(conserveMemory = true)
            val puzzleUseLite = NativeStockfishClient.prefersLiteOnly(settings.value.engineProfiles)
            val tacticalProfile = listOf(
                EngineProfile(
                    id = if (puzzleUseLite) StockfishProfiles.LITE_ID else StockfishProfiles.FULL_ID,
                    name = "Stockfish Tactical Verifier",
                    kind = EngineKind.NATIVE_STOCKFISH_UCI,
                    enabled = true,
                    multiPv = 1,
                    depth = 3,
                    skillLevel = 20,
                    threads = puzzleThreads,
                    hashMb = puzzleHashMb,
                    moveTimeMs = 340
                )
            )

            val userEval = engineCoordinator.evaluatePosition(
                pos = afterMovePos,
                profiles = tacticalProfile,
                perspective = solverColor
            )
            val expectedEval = expectedAfterPos?.let {
                engineCoordinator.evaluatePosition(
                    pos = it,
                    profiles = tacticalProfile,
                    perspective = solverColor
                )
            }

            val userSolverCp = if (solverColor == PieceColor.WHITE) userEval.scoreCpWhite else -userEval.scoreCpWhite
            val userSolverMate = userEval.mateIn?.let { if (solverColor == PieceColor.WHITE) it else -it }
            val expectedSolverCp = expectedEval?.let {
                if (solverColor == PieceColor.WHITE) it.scoreCpWhite else -it.scoreCpWhite
            } ?: 300
            val expectedSolverMate = expectedEval?.mateIn?.let {
                if (solverColor == PieceColor.WHITE) it else -it
            }

            val isAltForcedMate = userSolverMate != null && userSolverMate > 0
            val expectedHasMate = expectedSolverMate != null && expectedSolverMate > 0
            val isAltDecisiveWin = !expectedHasMate &&
                userSolverCp >= 320 &&
                (expectedSolverCp - userSolverCp) <= 140

            if (isAltForcedMate || isAltDecisiveWin) {
                val evalTag = if (isAltForcedMate) "Mate in $userSolverMate" else formatSolverCp(userSolverCp)
                withContext(Dispatchers.Main) {
                    completePuzzleSolved(
                        puzzle = puzzle,
                        finalPos = afterMovePos,
                        lastMove = move,
                        isAltWin = true,
                        headline = "Brilliant Alt-Win! $sanPlayed ($evalTag)",
                        detail = "On-device engine verified your move is also completely winning!"
                    )
                }
            } else {
                val oppReplyUci = userEval.pvLines.firstOrNull()?.movesUci?.firstOrNull()
                val oppLegal = ChessBoardEngine.generateLegalMoves(afterMovePos)
                val refutationMv = oppReplyUci?.let { uci ->
                    oppLegal.firstOrNull { it.uci.equals(uci, ignoreCase = true) }
                }
                val refutationSan = refutationMv?.let { ChessBoardEngine.moveToSan(afterMovePos, it) }
                val scoreLabel = if (userSolverMate != null) {
                    if (userSolverMate > 0) "+M$userSolverMate" else "-M${abs(userSolverMate)}"
                } else {
                    formatSolverCp(userSolverCp)
                }
                val detailMsg = if (refutationSan != null) {
                    "${afterMovePos.sideToMove.displayName()} refutes with $refutationSan ($scoreLabel). Tap Try Again!"
                } else {
                    "Misses the tactic ($scoreLabel). Tap Try Again or request an engine hint."
                }
                withContext(Dispatchers.Main) {
                    soundEngine.play(ChessSoundEvent.CHECK, settings.value.selectedSoundPackId)
                    _puzzleState.update {
                        it.copy(
                            status = PuzzleSolveStatus.WRONG_RETRY,
                            lastMoveQuality = MoveQuality.BLUNDER,
                            refutationMove = refutationMv,
                            attemptsOnCurrent = it.attemptsOnCurrent + 1,
                            feedbackHeadline = "Not quite — $sanPlayed lets them escape",
                            feedbackDetail = detailMsg
                        )
                    }
                }
            }
        }
    }

    private fun scheduleOpponentReply(puzzle: TacticalPuzzle, posAfterPlayer: ChessPosition, replyStep: Int) {
        val replyUci = puzzle.solutionUci.getOrNull(replyStep) ?: return
        puzzleTransitionJob?.cancel()
        puzzleTransitionJob = viewModelScope.launch {
            delay(360L)
            val legal = ChessBoardEngine.generateLegalMoves(posAfterPlayer)
            val replyMove = legal.firstOrNull { it.uci.equals(replyUci, ignoreCase = true) }
            if (replyMove == null) {
                completePuzzleSolved(
                    puzzle = puzzle,
                    finalPos = posAfterPlayer,
                    lastMove = _puzzleState.value.lastMove,
                    isAltWin = false,
                    headline = "Puzzle Solved!",
                    detail = "All tactical moves completed."
                )
                return@launch
            }
            val replySan = ChessBoardEngine.moveToSan(posAfterPlayer, replyMove)
            val nextPos = ChessBoardEngine.applyMoveUnchecked(posAfterPlayer, replyMove)
            playMoveSoundForTransition(posAfterPlayer, nextPos, replyMove)

            val nextStep = replyStep + 1
            if (nextStep >= puzzle.solutionUci.size) {
                completePuzzleSolved(
                    puzzle = puzzle,
                    finalPos = nextPos,
                    lastMove = replyMove,
                    isAltWin = false,
                    headline = "Puzzle Solved!",
                    detail = "Tactical sequence finished cleanly."
                )
            } else {
                _puzzleState.update {
                    it.copy(
                        position = nextPos,
                        lastMove = replyMove,
                        moveCount = it.moveCount + 1,
                        solutionStepIndex = nextStep,
                        status = PuzzleSolveStatus.PLAYER_TURN,
                        lastMoveQuality = null,
                        feedbackHeadline = "Opponent played $replySan — find the follow-up!",
                        feedbackDetail = "Move ${(nextStep / 2) + 1} of ${puzzle.playerMoveCount}"
                    )
                }
            }
        }
    }

    fun requestPuzzleHint() {
        val st = _puzzleState.value
        val puzzle = st.activePuzzle ?: return
        if (st.status != PuzzleSolveStatus.PLAYER_TURN && st.status != PuzzleSolveStatus.WRONG_RETRY) return

        // If user was on WRONG_RETRY, snap back cleanly before displaying hint
        if (st.status == PuzzleSolveStatus.WRONG_RETRY) {
            retryCurrentPuzzle()
        }

        val current = _puzzleState.value
        val expectedUci = puzzle.solutionUci.getOrNull(current.solutionStepIndex) ?: return
        val expectedMove = ChessBoardEngine.generateLegalMoves(current.position)
            .firstOrNull { it.uci.equals(expectedUci, ignoreCase = true) } ?: return
        val pieceName = current.position.pieceAt(expectedMove.from)?.type?.spokenName ?: "Piece"

        val nextTier = (current.hintTier + 1).coerceAtMost(2)
        val newHintsUsed = maxOf(current.hintsUsedOnCurrent, nextTier)

        if (nextTier == 1) {
            val primaryMotif = puzzle.themes.firstOrNull() ?: "tactical strike"
            _puzzleState.update {
                it.copy(
                    hintTier = 1,
                    hintsUsedOnCurrent = newHintsUsed,
                    hintOriginSquare = expectedMove.from,
                    hintArrowEval = null,
                    feedbackHeadline = "Hint 1/2: Look at your $pieceName on ${expectedMove.from.algebraic}",
                    feedbackDetail = "Theme cue: $primaryMotif. Tap Hint again to draw the engine arrow."
                )
            }
        } else {
            val expectedSan = ChessBoardEngine.moveToSan(current.position, expectedMove)
            val hintEval = EngineEvaluation(
                fen = current.position.toFen(),
                variant = ChessVariant.STANDARD,
                depth = 12,
                nodesEvaluated = 1L,
                scoreCpWhite = if (puzzle.solverColor == PieceColor.WHITE) 450 else -450,
                pvLines = listOf(
                    PvLine(
                        rank = 1,
                        scoreCp = 450,
                        movesUci = listOf(expectedMove.uci),
                        movesSan = listOf(expectedSan),
                        bestMoveSpoken = expectedSan,
                        pvSpoken = listOf(expectedSan),
                        sourceEngine = "Tactical Hint"
                    )
                )
            )
            _puzzleState.update {
                it.copy(
                    hintTier = 2,
                    hintsUsedOnCurrent = newHintsUsed,
                    hintOriginSquare = expectedMove.from,
                    hintArrowEval = hintEval,
                    feedbackHeadline = "Hint 2/2: Play $expectedSan",
                    feedbackDetail = "Engine arrow drawn from ${expectedMove.from.algebraic} to ${expectedMove.to.algebraic}."
                )
            }
        }
    }

    fun revealPuzzleSolution() {
        val st = _puzzleState.value
        val puzzle = st.activePuzzle ?: return
        if (st.status == PuzzleSolveStatus.SOLVED || st.status == PuzzleSolveStatus.FAILED_REVEALED) return

        puzzleEvalJob?.cancel()
        puzzleTransitionJob?.cancel()

        // Snap back if currently showing a wrong move
        val startPos = if (st.status == PuzzleSolveStatus.WRONG_RETRY && puzzleAttemptSnapshotPos != null) {
            puzzleAttemptSnapshotPos!!
        } else {
            st.position
        }
        puzzleAttemptSnapshotPos = null
        puzzleAttemptSnapshotLastMove = null

        val remainingUci = puzzle.solutionUci.drop(st.solutionStepIndex)
        val delta = -10
        val newRating = (settings.value.puzzleRating + delta).coerceIn(600, 3000)

        _puzzleState.update {
            it.copy(
                position = startPos,
                selectedSquare = null,
                legalTargets = emptyList(),
                pendingPromotion = null,
                refutationMove = null,
                hintOriginSquare = null,
                hintArrowEval = null,
                status = PuzzleSolveStatus.FAILED_REVEALED,
                lastMoveQuality = MoveQuality.MISS,
                lastRatingDelta = delta,
                puzzleRating = newRating,
                feedbackHeadline = "Solution Revealed",
                feedbackDetail = "Playing out the winning tactical line..."
            )
        }

        puzzleTransitionJob = viewModelScope.launch {
            prefsStore.setPuzzleRatingAndStreak(newRating, maxOf(settings.value.puzzleBestStreak, _puzzleState.value.currentStreak))
            repository.upsertPuzzleRecord(
                puzzle.toRecordEntity(
                    solved = false,
                    failed = true,
                    hintsUsed = _puzzleState.value.hintsUsedOnCurrent,
                    attempts = _puzzleState.value.attemptsOnCurrent + 1,
                    solvedAtMs = 0L
                )
            )
            var cursor = startPos
            val playedSans = mutableListOf<String>()
            for (uci in remainingUci) {
                delay(480L)
                val mv = ChessBoardEngine.generateLegalMoves(cursor)
                    .firstOrNull { it.uci.equals(uci, ignoreCase = true) } ?: break
                val san = ChessBoardEngine.moveToSan(cursor, mv)
                playedSans.add(san)
                val nextPos = ChessBoardEngine.applyMoveUnchecked(cursor, mv)
                playMoveSoundForTransition(cursor, nextPos, mv)
                cursor = nextPos
                _puzzleState.update {
                    it.copy(
                        position = nextPos,
                        lastMove = mv,
                        moveCount = it.moveCount + 1,
                        solutionStepIndex = (it.solutionStepIndex + 1).coerceAtMost(puzzle.solutionUci.size),
                        feedbackDetail = "Mainline: ${playedSans.joinToString(" ")}"
                    )
                }
            }
        }
    }

    private fun completePuzzleSolved(
        puzzle: TacticalPuzzle,
        finalPos: ChessPosition,
        lastMove: ChessMove?,
        isAltWin: Boolean,
        headline: String,
        detail: String
    ) {
        val current = _puzzleState.value
        val cleanSolve = current.attemptsOnCurrent == 0 && current.hintsUsedOnCurrent == 0
        val ratingDiff = (puzzle.rating - settings.value.puzzleRating).coerceIn(-300, 300)
        val delta = when {
            cleanSolve -> (14 + ratingDiff / 50).coerceIn(10, 24)
            current.hintsUsedOnCurrent == 0 -> 8
            else -> 4
        }
        val newRating = (settings.value.puzzleRating + delta).coerceIn(600, 3000)

        _puzzleState.update {
            it.copy(
                position = finalPos,
                lastMove = lastMove,
                moveCount = it.moveCount + 1,
                selectedSquare = null,
                legalTargets = emptyList(),
                pendingPromotion = null,
                solutionStepIndex = puzzle.solutionUci.size,
                status = PuzzleSolveStatus.SOLVED,
                lastMoveQuality = if (isAltWin) MoveQuality.BRILLIANT else MoveQuality.GREAT,
                isAltWinAccepted = isAltWin,
                refutationMove = null,
                hintOriginSquare = null,
                hintArrowEval = null,
                lastRatingDelta = delta,
                puzzleRating = newRating,
                feedbackHeadline = headline,
                feedbackDetail = detail
            )
        }

        viewModelScope.launch {
            val today = TacticalPuzzleClient.todayDateKey()
            repository.upsertPuzzleRecord(
                puzzle.copy(dateKey = if (puzzle.dateKey == "offline") today else puzzle.dateKey).toRecordEntity(
                    solved = true,
                    failed = false,
                    hintsUsed = current.hintsUsedOnCurrent,
                    attempts = current.attemptsOnCurrent + 1,
                    solvedAtMs = System.currentTimeMillis()
                )
            )
            ensureSolvedPuzzleIds().add(puzzle.id)
            val offlineSolved = cachedSolvedPuzzleIds?.count { it.startsWith("offline_") } ?: 0
            val solvedCount = repository.countSolvedPuzzles()
            val streak = computeDailyStreak(repository.getSolvedDateKeys())
            val bestStreak = maxOf(settings.value.puzzleBestStreak, streak)
            prefsStore.setPuzzleRatingAndStreak(newRating, bestStreak)
            _puzzleState.update {
                it.copy(
                    totalSolved = solvedCount,
                    offlineSolvedCount = offlineSolved,
                    currentStreak = streak,
                    bestStreak = bestStreak,
                    puzzleRating = newRating
                )
            }
        }
    }

    private suspend fun presentPuzzle(
        puzzle: TacticalPuzzle,
        fallbackNotice: String?,
        alreadySolved: Boolean
    ) {
        val solverColor = puzzle.solverColor
        val flipped = solverColor == PieceColor.BLACK
        val prePos = ChessBoardEngine.fromFen(puzzle.preSetupFen, ChessVariant.STANDARD)
        val startPos = ChessBoardEngine.fromFen(puzzle.puzzleStartFen, ChessVariant.STANDARD)
        val setupMove = if (puzzle.setupMoveUci.isNotBlank()) {
            ChessBoardEngine.generateLegalMoves(prePos)
                .firstOrNull { it.uci.equals(puzzle.setupMoveUci, ignoreCase = true) }
        } else null

        val promptHeadline = if (alreadySolved) {
            "Already Solved Today • Replay for ${solverColor.displayName()}"
        } else {
            "${solverColor.displayName()} to move — find the winning tactic"
        }
        val motifSummary = puzzle.themes.take(3).joinToString(" • ").ifBlank { "Tactical Motif" }

        if (setupMove != null) {
            // Show pre-setup board briefly, then slide the opponent's blunder smoothly onto the board
            _puzzleState.update {
                it.copy(
                    activePuzzle = puzzle,
                    position = prePos,
                    boardFlipped = flipped,
                    lastMove = null,
                    moveCount = 0,
                    selectedSquare = null,
                    legalTargets = emptyList(),
                    pendingPromotion = null,
                    solutionStepIndex = 0,
                    status = PuzzleSolveStatus.OPPONENT_REPLY,
                    lastMoveQuality = null,
                    isAltWinAccepted = false,
                    refutationMove = null,
                    hintTier = 0,
                    hintOriginSquare = null,
                    hintArrowEval = null,
                    attemptsOnCurrent = 0,
                    hintsUsedOnCurrent = 0,
                    lastRatingDelta = null,
                    offlineFallbackNotice = fallbackNotice,
                    errorMessage = null,
                    feedbackHeadline = "Watch opponent's last move...",
                    feedbackDetail = motifSummary
                )
            }
            delay(280L)
            val setupSan = ChessBoardEngine.moveToSan(prePos, setupMove)
            playMoveSoundForTransition(prePos, startPos, setupMove)
            _puzzleState.update {
                it.copy(
                    position = startPos,
                    lastMove = setupMove,
                    moveCount = 1,
                    status = PuzzleSolveStatus.PLAYER_TURN,
                    feedbackHeadline = promptHeadline,
                    feedbackDetail = "Opponent played $setupSan • $motifSummary"
                )
            }
        } else {
            _puzzleState.update {
                it.copy(
                    activePuzzle = puzzle,
                    position = startPos,
                    boardFlipped = flipped,
                    lastMove = null,
                    moveCount = 0,
                    selectedSquare = null,
                    legalTargets = emptyList(),
                    pendingPromotion = null,
                    solutionStepIndex = 0,
                    status = PuzzleSolveStatus.PLAYER_TURN,
                    lastMoveQuality = null,
                    isAltWinAccepted = false,
                    refutationMove = null,
                    hintTier = 0,
                    hintOriginSquare = null,
                    hintArrowEval = null,
                    attemptsOnCurrent = 0,
                    hintsUsedOnCurrent = 0,
                    lastRatingDelta = null,
                    offlineFallbackNotice = fallbackNotice,
                    errorMessage = null,
                    feedbackHeadline = promptHeadline,
                    feedbackDetail = "$motifSummary • ${puzzle.playerMoveCount} move${if (puzzle.playerMoveCount > 1) "s" else ""} to win"
                )
            }
        }
    }

    private fun refreshPuzzleStats() {
        viewModelScope.launch { refreshPuzzleStatsSync() }
    }

    private suspend fun refreshPuzzleStatsSync() {
        val solvedCount = repository.countSolvedPuzzles()
        val streak = computeDailyStreak(repository.getSolvedDateKeys())
        val s = settings.value
        val bestStreak = maxOf(s.puzzleBestStreak, streak)
        _puzzleState.update {
            it.copy(
                totalSolved = solvedCount,
                currentStreak = streak,
                bestStreak = bestStreak,
                puzzleRating = s.puzzleRating
            )
        }
    }

    private fun computeDailyStreak(dateKeys: List<String>): Int {
        val validDates = dateKeys.filter { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }.toSet()
        if (validDates.isEmpty()) return 0
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val todayStr = fmt.format(cal.time)
        // Allow streak to stay alive if user solved yesterday even if not yet today
        if (todayStr !in validDates) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
            if (fmt.format(cal.time) !in validDates) return 0
        }
        var streak = 0
        while (fmt.format(cal.time) in validDates) {
            streak++
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return streak
    }

    private fun playMoveSoundForTransition(before: ChessPosition, after: ChessPosition, move: ChessMove) {
        val isCapture = before.pieceAt(move.to) != null || move.isEnPassant
        val isCheck = ChessBoardEngine.isKingInCheck(after, after.sideToMove)
        val soundEvent = when {
            isCheck -> ChessSoundEvent.CHECK
            move.promotion != null -> ChessSoundEvent.PROMOTION
            move.isCastle -> ChessSoundEvent.CASTLE
            isCapture -> ChessSoundEvent.CAPTURE
            else -> ChessSoundEvent.MOVE
        }
        soundEngine.play(soundEvent, settings.value.selectedSoundPackId)
    }

    private fun formatSolverCp(cp: Int): String =
        if (cp >= 0) "+${String.format(Locale.US, "%.1f", cp / 100.0)}"
        else String.format(Locale.US, "%.1f", cp / 100.0)
}
