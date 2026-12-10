package com.example.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.chess.FusionAlphaOptions
import com.example.chess.FusionIdentity
import com.example.chess.EngineKind
import com.example.chess.EngineProfile
import com.example.chess.EvalBarSource
import com.example.chess.NeuralMaiaRole
import com.example.chess.UciWsWireFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

// A corrupted preferences file is replaced with empty preferences (defaults) instead of failing
// every read and, worse, every edit() forever.
private val Context.acasDataStore by preferencesDataStore(
    name = "acas_mobile_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

@Immutable
data class LlmAdvancedConfig(
    val coachBackendMode: String = "hybrid_auto", // "hybrid_auto", "local_lfm3", "gemini_cloud"
    val geminiModelId: String = "gemini-4-hydrogen", // "gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite"
    val geminiThinkingLevel: String = "LOW", // "MINIMAL" (only flash-lite), "LOW", "MEDIUM"
    val hardwareBackend: String = "CPU", // "CPU", "GPU", "VULKAN", "NNAPI"
    val threads: Int = 4,
    val gpuLayers: Int = 0,
    val contextSize: Int = 2048,
    val batchSize: Int = 256,
    val kvCacheQuant: String = "Q8_0", // "Q8_0", "Q4_0", "F16"
    val useMmap: Boolean = true,
    val useMlock: Boolean = false,
    val temperature: Float = 0.65f,
    val topP: Float = 0.90f,
    val topK: Int = 40,
    val minP: Float = 0.05f,
    val repeatPenalty: Float = 1.10f,
    val maxPredictTokens: Int = 512,
    val customSystemPrompt: String = "",
    val customApiEnabled: Boolean = false,
    val customApiBaseUrl: String = "",
    val customApiModelName: String = "",
    val customApiKey: String = ""
) {
    fun validatedThinkingLevel(): String {
        val upper = geminiThinkingLevel.uppercase()
        return if (geminiModelId != "gemini-3.5-flash-lite" && upper == "MINIMAL") {
            "LOW"
        } else if (upper in setOf("MINIMAL", "LOW", "MEDIUM")) {
            upper
        } else {
            "LOW"
        }
    }

    fun estimatedRamMb(): Int {
        val baseModelMb = 1050 // LFM3-1.7B Q4_K_M weights footprint
        val kvBytesPerToken = when (kvCacheQuant.uppercase()) {
            "F16" -> 160
            "Q4_0" -> 48
            else -> 88 // Q8_0
        }
        val kvCacheMb = ((contextSize.toLong() * kvBytesPerToken) / 1024L).toInt().coerceAtLeast(32)
        val batchScratchMb = (batchSize / 4).coerceIn(16, 256)
        val mlockOverheadMb = if (useMlock) 120 else 0
        val gpuOffloadSavingMb = if (hardwareBackend != "CPU" && gpuLayers > 0) (gpuLayers * 8).coerceAtMost(240) else 0
        return (baseModelMb + kvCacheMb + batchScratchMb + mlockOverheadMb - gpuOffloadSavingMb).coerceIn(640, 4096)
    }

    fun toJson(includeSecrets: Boolean = true): JSONObject = JSONObject().apply {
        put("coachBackendMode", coachBackendMode)
        put("geminiModelId", geminiModelId)
        put("geminiThinkingLevel", geminiThinkingLevel)
        put("hardwareBackend", hardwareBackend)
        put("threads", threads)
        put("gpuLayers", gpuLayers)
        put("contextSize", contextSize)
        put("batchSize", batchSize)
        put("kvCacheQuant", kvCacheQuant)
        put("useMmap", useMmap)
        put("useMlock", useMlock)
        put("temperature", temperature.toDouble())
        put("topP", topP.toDouble())
        put("topK", topK)
        put("minP", minP.toDouble())
        put("repeatPenalty", repeatPenalty.toDouble())
        put("maxPredictTokens", maxPredictTokens)
        put("customSystemPrompt", customSystemPrompt)
        put("customApiEnabled", customApiEnabled)
        put("customApiBaseUrl", customApiBaseUrl)
        put("customApiModelName", customApiModelName)
        if (includeSecrets) {
            put("customApiKey", customApiKey)
        }
    }

    companion object {
        fun fromJson(raw: String?): LlmAdvancedConfig {
            if (raw.isNullOrBlank()) return LlmAdvancedConfig()
            return try {
                val o = JSONObject(raw)
                LlmAdvancedConfig(
                    coachBackendMode = o.optString("coachBackendMode", "hybrid_auto"),
                    geminiModelId = o.optString("geminiModelId", "gemini-4-hydrogen"),
                    geminiThinkingLevel = o.optString("geminiThinkingLevel", "LOW"),
                    hardwareBackend = o.optString("hardwareBackend", "CPU"),
                    threads = o.optInt("threads", 4).coerceIn(1, 12),
                    gpuLayers = o.optInt("gpuLayers", 0).coerceIn(0, 40),
                    contextSize = o.optInt("contextSize", 2048).coerceIn(512, 8192),
                    batchSize = o.optInt("batchSize", 256).coerceIn(64, 1024),
                    kvCacheQuant = o.optString("kvCacheQuant", "Q8_0"),
                    useMmap = o.optBoolean("useMmap", true),
                    useMlock = o.optBoolean("useMlock", false),
                    temperature = o.optDouble("temperature", 0.65).toFloat().coerceIn(0.0f, 1.5f),
                    topP = o.optDouble("topP", 0.90).toFloat().coerceIn(0.1f, 1.0f),
                    topK = o.optInt("topK", 40).coerceIn(1, 100),
                    minP = o.optDouble("minP", 0.05).toFloat().coerceIn(0.0f, 0.5f),
                    repeatPenalty = o.optDouble("repeatPenalty", 1.10).toFloat().coerceIn(1.0f, 1.5f),
                    maxPredictTokens = o.optInt("maxPredictTokens", 512).coerceIn(128, 2048),
                    customSystemPrompt = o.optString("customSystemPrompt", ""),
                    customApiEnabled = o.optBoolean("customApiEnabled", false),
                    customApiBaseUrl = o.optString("customApiBaseUrl", ""),
                    customApiModelName = o.optString("customApiModelName", ""),
                    customApiKey = o.optString("customApiKey", "")
                )
            } catch (_: Exception) {
                LlmAdvancedConfig()
            }
        }
    }
}

@Immutable
data class VoiceAdvancedConfig(
    val voiceBackend: String = "auto", // "auto", "sherpa_onnx", "android_tts"
    val selectedVoiceName: String = "",
    val neuralSpeakerId: Int = -1,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val audioFocusDucking: Boolean = true,
    val autoSpeakMove: Boolean = true,
    val autoSpeakBlunder: Boolean = true,
    val autoSpeakPremove: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("voiceBackend", voiceBackend)
        put("selectedVoiceName", selectedVoiceName)
        put("neuralSpeakerId", neuralSpeakerId)
        put("speechRate", speechRate.toDouble())
        put("pitch", pitch.toDouble())
        put("audioFocusDucking", audioFocusDucking)
        put("autoSpeakMove", autoSpeakMove)
        put("autoSpeakBlunder", autoSpeakBlunder)
        put("autoSpeakPremove", autoSpeakPremove)
    }

    companion object {
        fun fromJson(raw: String?): VoiceAdvancedConfig {
            if (raw.isNullOrBlank()) return VoiceAdvancedConfig()
            return try {
                val o = JSONObject(raw)
                VoiceAdvancedConfig(
                    voiceBackend = o.optString("voiceBackend", "auto"),
                    selectedVoiceName = o.optString("selectedVoiceName", ""),
                    neuralSpeakerId = o.optInt("neuralSpeakerId", -1).coerceIn(-1, 10),
                    speechRate = o.optDouble("speechRate", 1.0).toFloat().coerceIn(0.6f, 1.8f),
                    pitch = o.optDouble("pitch", 1.0).toFloat().coerceIn(0.6f, 1.6f),
                    audioFocusDucking = o.optBoolean("audioFocusDucking", true),
                    autoSpeakMove = o.optBoolean("autoSpeakMove", true),
                    autoSpeakBlunder = o.optBoolean("autoSpeakBlunder", true),
                    autoSpeakPremove = o.optBoolean("autoSpeakPremove", false)
                )
            } catch (_: Exception) {
                VoiceAdvancedConfig()
            }
        }
    }
}

@Immutable
data class EngineBoardTweaksConfig(
    val globalContemptCp: Int = 0,
    val moveOverheadMs: Int = 40,
    val premoveSafetyThresholdCp: Int = 80,
    val evalBarMaxPawns: Int = 8,
    val autoPromoteQueen: Boolean = false,
    val enableOnlineSprites: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("globalContemptCp", globalContemptCp)
        put("moveOverheadMs", moveOverheadMs)
        put("premoveSafetyThresholdCp", premoveSafetyThresholdCp)
        put("evalBarMaxPawns", evalBarMaxPawns)
        put("autoPromoteQueen", autoPromoteQueen)
        put("enableOnlineSprites", enableOnlineSprites)
    }

    companion object {
        fun fromJson(raw: String?): EngineBoardTweaksConfig {
            if (raw.isNullOrBlank()) return EngineBoardTweaksConfig()
            return try {
                val o = JSONObject(raw)
                EngineBoardTweaksConfig(
                    globalContemptCp = o.optInt("globalContemptCp", 0).coerceIn(-100, 100),
                    moveOverheadMs = o.optInt("moveOverheadMs", 40).coerceIn(0, 250),
                    premoveSafetyThresholdCp = o.optInt("premoveSafetyThresholdCp", 80).coerceIn(20, 250),
                    evalBarMaxPawns = o.optInt("evalBarMaxPawns", 8).coerceIn(4, 15),
                    autoPromoteQueen = o.optBoolean("autoPromoteQueen", false),
                    enableOnlineSprites = o.optBoolean("enableOnlineSprites", true)
                )
            } catch (_: Exception) {
                EngineBoardTweaksConfig()
            }
        }
    }
}

@Immutable
data class UpdatePreferencesConfig(
    val updateChannel: String = "stable", // "stable", "beta"
    val autoCheckUpdates: Boolean = true,
    val customManifestUrl: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("updateChannel", updateChannel)
        put("autoCheckUpdates", autoCheckUpdates)
        put("customManifestUrl", customManifestUrl)
    }

    companion object {
        fun fromJson(raw: String?): UpdatePreferencesConfig {
            if (raw.isNullOrBlank()) return UpdatePreferencesConfig()
            return try {
                val o = JSONObject(raw)
                UpdatePreferencesConfig(
                    updateChannel = o.optString("updateChannel", "stable"),
                    autoCheckUpdates = o.optBoolean("autoCheckUpdates", true),
                    customManifestUrl = o.optString("customManifestUrl", "")
                )
            } catch (_: Exception) {
                UpdatePreferencesConfig()
            }
        }
    }
}

@Immutable
data class AcasSettings(
    val fairPlayAccepted: Boolean = false,
    val defaultsSeeded: Boolean = false,
    val ghostMode: Boolean = false,
    val autoSpeakCoach: Boolean = true,
    val showSquareHeatmap: Boolean = false,
    val showMaiaArrow: Boolean = true,
    val neuralMaiaRole: NeuralMaiaRole = NeuralMaiaRole.PRIMARY,
    val fusionAlpha: FusionAlphaOptions = FusionAlphaOptions(),
    val fusionIdentitySeed: Int = 0,
    val evalBarSource: EvalBarSource = EvalBarSource.STOCKFISH,
    val gameReviewSpeedPreset: com.example.chess.GameReviewSpeedPreset = com.example.chess.GameReviewSpeedPreset.BALANCED,
    val selectedPersonaId: String = "coach_danny",
    val selectedAppThemeId: String = "soft_pastel_light",
    val selectedBoardThemeId: String = "icy_sea",
    val customBoardFile: String = "",
    val selectedArrowPaletteId: String = "acas_classic",
    val selectedArrowStyleId: String = "acas_gradient",
    val selectedPieceStyleId: String = "neo",
    val selectedMotionSpeedId: String = "smooth",
    val arrowOpacity: Float = 0.90f,
    val arrowThicknessScale: Float = 1.0f,
    val maxPvArrows: Int = 2,
    val curvedKnightArrows: Boolean = true,
    val showArrowRankBadges: Boolean = true,
    val showArrowEvalLabels: Boolean = true,
    val showPremoveArrow: Boolean = true,
    val showOpponentMoveGuess: Boolean = true,
    val renderMoveAsSquare: Boolean = false,
    val onlySuggestPiece: Boolean = false,
    val movesOnDemand: Boolean = false,
    val onlyCalculateOwnTurn: Boolean = false,
    val liveOnlyTopMoves: Boolean = false,
    val liveRenderExternal: Boolean = true,
    val liveFutureMoveCount: Int = 0,
    val liveFutureMovesOnHover: Boolean = false,
    val liveAlwaysMyTurn: Boolean = false,
    val hasCustomBulletPreset: Boolean = false,
    val moveDisplayDelayMs: Int = 0,
    val concealTrigger: com.example.chess.ConcealTrigger = com.example.chess.ConcealTrigger.DOUBLE_TAP,
    val ttsAnnouncePremove: Boolean = false,
    val reverseSideMode: Boolean = false,
    val showBoardCoordinates: Boolean = true,
    val showLegalMoveDots: Boolean = true,
    val showLastMoveHighlight: Boolean = true,
    val showMoveQualityBadges: Boolean = true,
    val showHangingPieces: Boolean = false,
    val showOpeningBookArrows: Boolean = true,
    val bookArrowOpacity: Float = 0.88f,
    val openingBookPath: String = "",
    val coachHideMoves: Boolean = false,
    val showThreatArrow: Boolean = false,
    val selectedSoundPackId: String = "wood_classic",
    val hapticFeedbackEnabled: Boolean = true,
    val coachDetailLevelId: String = "balanced",
    val coachVoiceSpeedMultiplier: Float = 1.0f,
    val selectedFontId: String = "plus_jakarta_sans",
    val selectedLocaleCode: String = "en",
    val selectedSiteId: String = "lichess",
    val selectedVoiceEngine: String = "auto_fallback",
    val activeLfm3ModelPath: String = "",
    val activeSherpaVoicePath: String = "",
    val engineProfiles: List<EngineProfile> = defaultEngineProfiles(),
    /** Detected once at startup from RAM/heap/cores; see [EngineBudget]. */
    val engineBudget: EngineBudget = EngineBudget.compute(
        totalRamMb = 0L,
        memoryClassMb = 192,
        lowRamDevice = false,
        cpuCount = Runtime.getRuntime().availableProcessors()
    ),
    val llmAdvanced: LlmAdvancedConfig = LlmAdvancedConfig(),
    val voiceAdvanced: VoiceAdvancedConfig = VoiceAdvancedConfig(),
    val engineBoardTweaks: EngineBoardTweaksConfig = EngineBoardTweaksConfig(),
    val updatePrefs: UpdatePreferencesConfig = UpdatePreferencesConfig(),
    val chessComUsername: String = "",
    val lichessUsername: String = "",
    val useDynamicColor: Boolean = false,
    val showRecompositionOverlay: Boolean = false,
    val puzzleRating: Int = 1400,
    val puzzleBestStreak: Int = 0
) {
    val fusionMaxCpLoss: Int get() = fusionAlpha.maxCentipawnLoss

    companion object {
        /**
         * CPU-only fallback used where no Context is available (tests, pure defaults).
         * [AcasPreferencesStore] replaces it with [EngineBudget.detect] at startup.
         */
        fun defaultEngineBudget(): EngineBudget =
            EngineBudget.compute(0L, 192, false, Runtime.getRuntime().availableProcessors())

        fun defaultEngineProfiles(budget: EngineBudget = defaultEngineBudget()): List<EngineProfile> = listOf(
            EngineProfile(
                id = "stockfish_arm64",
                name = "Stockfish 19 Full (local)",
                kind = EngineKind.NATIVE_STOCKFISH_UCI,
                enabled = true,
                multiPv = 3,
                depth = 12,
                skillLevel = 20,
                limitStrength = false,
                uciElo = 3600,
                threads = budget.stockfishThreads,
                hashMb = budget.stockfishHashMb,
                moveTimeMs = budget.stockfishMoveTimeMs
            ),
            EngineProfile(
                id = "stockfish_19_lite",
                name = "Stockfish 19 Lite (local)",
                kind = EngineKind.NATIVE_STOCKFISH_UCI,
                enabled = false,
                multiPv = 3,
                depth = 12,
                skillLevel = 20,
                limitStrength = false,
                threads = budget.liteThreads,
                hashMb = budget.liteHashMb,
                moveTimeMs = budget.liteMoveTimeMs
            ),
            EngineProfile(
                id = "maia_human",
                name = "Human-style heuristic predictor",
                kind = EngineKind.MAIA_HUMAN,
                enabled = true,
                multiPv = 1,
                depth = 2,
                skillLevel = 15,
                limitStrength = true,
                uciElo = 1500,
                threads = 2,
                hashMb = 32,
                moveTimeMs = 200
            ),
            EngineProfile(
                id = "fairy_stockfish",
                name = "Kotlin variant search",
                kind = EngineKind.FAIRY_VARIANT,
                enabled = true,
                multiPv = 3,
                depth = 3,
                skillLevel = 20,
                limitStrength = false,
                uciElo = 2200,
                threads = budget.kotlinThreads,
                hashMb = budget.kotlinHashMb,
                moveTimeMs = budget.kotlinMoveTimeMs
            ),
            EngineProfile(
                id = "acas_ws_server",
                name = "External raw UCI server",
                kind = EngineKind.EXTERNAL_WS,
                enabled = false,
                multiPv = 3,
                depth = 16,
                skillLevel = 20,
                limitStrength = false,
                uciElo = 2800,
                threads = budget.stockfishThreads,
                hashMb = budget.stockfishHashMb,
                moveTimeMs = 600,
                wsUrl = ""
            ),
            EngineProfile(
                id = "lichess_cloud_cache",
                name = "Lichess cloud evaluation (cached)",
                kind = EngineKind.LICHESS_CLOUD,
                enabled = false,
                multiPv = 3
            ),
            EngineProfile(
                id = "wasm_lozza",
                name = "Kotlin fallback search",
                kind = EngineKind.WASM_FALLBACK,
                enabled = false,
                multiPv = 2,
                depth = 3,
                skillLevel = 18,
                limitStrength = false,
                uciElo = 1900,
                threads = 1,
                hashMb = budget.liteHashMb,
                moveTimeMs = 350
            )
        )
    }
}

class AcasPreferencesStore(private val context: Context) {
    private object Keys {
        val FAIR_PLAY = booleanPreferencesKey("fair_play_accepted")
        val DEFAULTS_SEEDED = booleanPreferencesKey("defaults_seeded")
        val GHOST_MODE = booleanPreferencesKey("ghost_mode")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak_coach")
        val SHOW_HEATMAP = booleanPreferencesKey("show_square_heatmap")
        val SHOW_MAIA = booleanPreferencesKey("show_maia_arrow")
        val NEURAL_MAIA_ROLE = stringPreferencesKey("neural_maia_role")
        val FUSION_MAX_CP_LOSS = intPreferencesKey("fusion_max_cp_loss")
        val FUSION_ALPHA = stringPreferencesKey("fusion_alpha_json")
        val FUSION_IDENTITY_SEED = intPreferencesKey("fusion_identity_seed")
        val EVAL_BAR_SOURCE = stringPreferencesKey("eval_bar_source")
        val GAME_REVIEW_SPEED = stringPreferencesKey("game_review_speed_preset")
        val PERSONA_ID = stringPreferencesKey("persona_id")
        val APP_THEME = stringPreferencesKey("app_theme_id")
        val BOARD_THEME = stringPreferencesKey("board_theme")
        val CUSTOM_BOARD_FILE = stringPreferencesKey("custom_board_file")
        val ARROW_PALETTE = stringPreferencesKey("arrow_palette")
        val ARROW_STYLE = stringPreferencesKey("arrow_style_id")
        val PIECE_STYLE = stringPreferencesKey("piece_style_id")
        val MOTION_SPEED = stringPreferencesKey("motion_speed_id")
        val ARROW_OPACITY = floatPreferencesKey("arrow_opacity")
        val ARROW_THICKNESS = floatPreferencesKey("arrow_thickness_scale")
        val MAX_PV_ARROWS = intPreferencesKey("max_pv_arrows")
        val CURVED_KNIGHT = booleanPreferencesKey("curved_knight_arrows")
        val ARROW_BADGES = booleanPreferencesKey("show_arrow_rank_badges")
        val ARROW_EVAL_LABELS = booleanPreferencesKey("show_arrow_eval_labels")
        val SHOW_PREMOVE = booleanPreferencesKey("show_premove_arrow")
        val SHOW_OPP_GUESS = booleanPreferencesKey("show_opponent_move_guess")
        val RENDER_AS_SQUARE = booleanPreferencesKey("render_move_as_square")
        val ONLY_SUGGEST_PIECE = booleanPreferencesKey("only_suggest_piece")
        val MOVES_ON_DEMAND = booleanPreferencesKey("moves_on_demand")
        val ONLY_OWN_TURN = booleanPreferencesKey("only_calculate_own_turn")
        val LIVE_ONLY_TOP_MOVES = booleanPreferencesKey("live_only_top_moves")
        val LIVE_RENDER_EXTERNAL = booleanPreferencesKey("live_render_external")
        val LIVE_FUTURE_MOVE_COUNT = intPreferencesKey("live_future_move_count")
        val LIVE_FUTURE_ON_HOVER = booleanPreferencesKey("live_future_on_hover")
        val LIVE_ALWAYS_MY_TURN = booleanPreferencesKey("live_always_my_turn")
        val CUSTOM_BULLET_PRESET = stringPreferencesKey("custom_bullet_preset")
        val MOVE_DISPLAY_DELAY = intPreferencesKey("move_display_delay_ms")
        val CONCEAL_TRIGGER = stringPreferencesKey("conceal_trigger")
        val TTS_PREMOVE = booleanPreferencesKey("tts_announce_premove")
        val REVERSE_SIDE = booleanPreferencesKey("reverse_side_mode")
        val BOARD_COORDS = booleanPreferencesKey("show_board_coordinates")
        val LEGAL_DOTS = booleanPreferencesKey("show_legal_move_dots")
        val LAST_MOVE_HL = booleanPreferencesKey("show_last_move_highlight")
        val QUALITY_BADGES = booleanPreferencesKey("show_move_quality_badges")
        val SHOW_HANGING_PIECES = booleanPreferencesKey("show_hanging_pieces")
        val SHOW_BOOK_ARROWS = booleanPreferencesKey("show_opening_book_arrows")
        val BOOK_ARROW_OPACITY = floatPreferencesKey("book_arrow_opacity")
        val OPENING_BOOK_PATH = stringPreferencesKey("opening_book_path")
        val COACH_HIDE_MOVES = booleanPreferencesKey("coach_hide_moves")
        val THREAT_ARROW = booleanPreferencesKey("show_threat_arrow")
        val SOUND_PACK = stringPreferencesKey("sound_pack_id")
        val HAPTICS = booleanPreferencesKey("haptic_feedback_enabled")
        val COACH_DETAIL = stringPreferencesKey("coach_detail_level")
        val COACH_SPEED = floatPreferencesKey("coach_voice_speed")
        val FONT_ID = stringPreferencesKey("font_id")
        val LOCALE = stringPreferencesKey("locale_code")
        val SITE_ID = stringPreferencesKey("site_id")
        val VOICE_ENGINE = stringPreferencesKey("voice_engine")
        val LFM3_PATH = stringPreferencesKey("lfm3_model_path")
        val SHERPA_PATH = stringPreferencesKey("sherpa_voice_path")
        val ENGINE_PROFILES_JSON = stringPreferencesKey("engine_profiles_json")
        val ENGINE_BUDGET_JSON = stringPreferencesKey("engine_budget_json")
        val BUDGET_ADOPTED = booleanPreferencesKey("engine_budget_adopted")
        val LLM_ADVANCED_JSON = stringPreferencesKey("llm_advanced_json")
        val VOICE_ADVANCED_JSON = stringPreferencesKey("voice_advanced_json")
        val ENGINE_BOARD_TWEAKS_JSON = stringPreferencesKey("engine_board_tweaks_json")
        val UPDATE_PREFS_JSON = stringPreferencesKey("update_prefs_json")
        val CHESSCOM_USERNAME = stringPreferencesKey("chesscom_username")
        val LICHESS_USERNAME = stringPreferencesKey("lichess_username")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val SHOW_RECOMPOSITION_OVERLAY = booleanPreferencesKey("show_recomposition_overlay")
        val PUZZLE_RATING = intPreferencesKey("puzzle_rating")
        val PUZZLE_BEST_STREAK = intPreferencesKey("puzzle_best_streak")
    }

    val settingsFlow: Flow<AcasSettings> = context.acasDataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { p ->
        // Parsed once per emission: both the budget field and the profile fallbacks use it.
        val storedBudget = parseEngineBudget(p[Keys.ENGINE_BUDGET_JSON])
        AcasSettings(
            fairPlayAccepted = p[Keys.FAIR_PLAY] ?: false,
            defaultsSeeded = p[Keys.DEFAULTS_SEEDED] ?: false,
            ghostMode = p[Keys.GHOST_MODE] ?: false,
            autoSpeakCoach = p[Keys.AUTO_SPEAK] ?: true,
            showSquareHeatmap = p[Keys.SHOW_HEATMAP] ?: false,
            showMaiaArrow = p[Keys.SHOW_MAIA] ?: true,
            neuralMaiaRole = NeuralMaiaRole.fromStored(p[Keys.NEURAL_MAIA_ROLE]),
            fusionAlpha = parseFusionAlpha(p[Keys.FUSION_ALPHA], p[Keys.FUSION_MAX_CP_LOSS]),
            fusionIdentitySeed = (p[Keys.FUSION_IDENTITY_SEED] ?: 0).coerceAtLeast(0),
            evalBarSource = EvalBarSource.fromStored(p[Keys.EVAL_BAR_SOURCE]),
            gameReviewSpeedPreset = com.example.chess.GameReviewSpeedPreset.fromStored(p[Keys.GAME_REVIEW_SPEED]),
            selectedPersonaId = p[Keys.PERSONA_ID] ?: "coach_danny",
            selectedAppThemeId = p[Keys.APP_THEME] ?: "soft_pastel_light",
            selectedBoardThemeId = (p[Keys.BOARD_THEME] ?: "icy_sea").let {
                if (it == "chesscom_green") "icy_sea" else it
            },
            customBoardFile = p[Keys.CUSTOM_BOARD_FILE] ?: "",
            selectedArrowPaletteId = p[Keys.ARROW_PALETTE] ?: "acas_classic",
            selectedArrowStyleId = p[Keys.ARROW_STYLE] ?: "acas_gradient",
            selectedPieceStyleId = p[Keys.PIECE_STYLE] ?: "neo",
            selectedMotionSpeedId = p[Keys.MOTION_SPEED] ?: "smooth",
            arrowOpacity = (p[Keys.ARROW_OPACITY] ?: 0.90f).coerceIn(0.35f, 1.0f),
            arrowThicknessScale = (p[Keys.ARROW_THICKNESS] ?: 1.0f).coerceIn(0.65f, 1.45f),
            maxPvArrows = (p[Keys.MAX_PV_ARROWS] ?: 2).coerceIn(1, 3),
            curvedKnightArrows = p[Keys.CURVED_KNIGHT] ?: true,
            showArrowRankBadges = p[Keys.ARROW_BADGES] ?: true,
            showArrowEvalLabels = p[Keys.ARROW_EVAL_LABELS] ?: true,
            showPremoveArrow = p[Keys.SHOW_PREMOVE] ?: true,
            showOpponentMoveGuess = p[Keys.SHOW_OPP_GUESS] ?: true,
            renderMoveAsSquare = p[Keys.RENDER_AS_SQUARE] ?: false,
            onlySuggestPiece = p[Keys.ONLY_SUGGEST_PIECE] ?: false,
            movesOnDemand = p[Keys.MOVES_ON_DEMAND] ?: false,
            onlyCalculateOwnTurn = p[Keys.ONLY_OWN_TURN] ?: false,
            liveOnlyTopMoves = p[Keys.LIVE_ONLY_TOP_MOVES] ?: false,
            liveRenderExternal = p[Keys.LIVE_RENDER_EXTERNAL] ?: true,
            liveFutureMoveCount = (p[Keys.LIVE_FUTURE_MOVE_COUNT] ?: 0).coerceIn(0, 100),
            liveFutureMovesOnHover = p[Keys.LIVE_FUTURE_ON_HOVER] ?: false,
            liveAlwaysMyTurn = p[Keys.LIVE_ALWAYS_MY_TURN] ?: false,
            hasCustomBulletPreset = !p[Keys.CUSTOM_BULLET_PRESET].isNullOrBlank(),
            moveDisplayDelayMs = (p[Keys.MOVE_DISPLAY_DELAY] ?: 0).coerceIn(0, 3000),
            concealTrigger = com.example.chess.ConcealTrigger.fromId(p[Keys.CONCEAL_TRIGGER]),
            ttsAnnouncePremove = p[Keys.TTS_PREMOVE] ?: false,
            reverseSideMode = p[Keys.REVERSE_SIDE] ?: false,
            showBoardCoordinates = p[Keys.BOARD_COORDS] ?: true,
            showLegalMoveDots = p[Keys.LEGAL_DOTS] ?: true,
            showLastMoveHighlight = p[Keys.LAST_MOVE_HL] ?: true,
            showMoveQualityBadges = p[Keys.QUALITY_BADGES] ?: true,
            showHangingPieces = p[Keys.SHOW_HANGING_PIECES] ?: false,
            showOpeningBookArrows = p[Keys.SHOW_BOOK_ARROWS] ?: true,
            bookArrowOpacity = (p[Keys.BOOK_ARROW_OPACITY] ?: 0.88f).coerceIn(0.25f, 1.0f),
            openingBookPath = p[Keys.OPENING_BOOK_PATH] ?: "",
            coachHideMoves = p[Keys.COACH_HIDE_MOVES] ?: false,
            showThreatArrow = p[Keys.THREAT_ARROW] ?: false,
            selectedSoundPackId = p[Keys.SOUND_PACK] ?: "wood_classic",
            hapticFeedbackEnabled = p[Keys.HAPTICS] ?: true,
            coachDetailLevelId = p[Keys.COACH_DETAIL] ?: "balanced",
            coachVoiceSpeedMultiplier = (p[Keys.COACH_SPEED] ?: 1.0f).coerceIn(0.75f, 1.45f),
            selectedFontId = p[Keys.FONT_ID] ?: "plus_jakarta_sans",
            selectedLocaleCode = p[Keys.LOCALE] ?: "en",
            selectedSiteId = p[Keys.SITE_ID] ?: "lichess",
            selectedVoiceEngine = p[Keys.VOICE_ENGINE] ?: "auto_fallback",
            activeLfm3ModelPath = p[Keys.LFM3_PATH] ?: "",
            activeSherpaVoicePath = p[Keys.SHERPA_PATH] ?: "",
            engineBudget = storedBudget,
            engineProfiles = parseEngineProfiles(p[Keys.ENGINE_PROFILES_JSON], storedBudget),
            llmAdvanced = LlmAdvancedConfig.fromJson(p[Keys.LLM_ADVANCED_JSON]),
            voiceAdvanced = VoiceAdvancedConfig.fromJson(p[Keys.VOICE_ADVANCED_JSON]),
            engineBoardTweaks = EngineBoardTweaksConfig.fromJson(p[Keys.ENGINE_BOARD_TWEAKS_JSON]),
            updatePrefs = UpdatePreferencesConfig.fromJson(p[Keys.UPDATE_PREFS_JSON]),
            chessComUsername = p[Keys.CHESSCOM_USERNAME] ?: "",
            lichessUsername = p[Keys.LICHESS_USERNAME] ?: "",
            useDynamicColor = p[Keys.USE_DYNAMIC_COLOR] ?: false,
            showRecompositionOverlay = p[Keys.SHOW_RECOMPOSITION_OVERLAY] ?: false,
            puzzleRating = (p[Keys.PUZZLE_RATING] ?: 1400).coerceIn(400, 3200),
            puzzleBestStreak = (p[Keys.PUZZLE_BEST_STREAK] ?: 0).coerceAtLeast(0)
        )
    }

    suspend fun acceptFairPlay() { context.acasDataStore.edit { it[Keys.FAIR_PLAY] = true } }
    suspend fun markDefaultsSeeded() { context.acasDataStore.edit { it[Keys.DEFAULTS_SEEDED] = true } }

    suspend fun setGhostMode(enabled: Boolean) { context.acasDataStore.edit { it[Keys.GHOST_MODE] = enabled } }
    suspend fun setAutoSpeak(enabled: Boolean) { context.acasDataStore.edit { it[Keys.AUTO_SPEAK] = enabled } }
    suspend fun setShowHeatmap(enabled: Boolean) { context.acasDataStore.edit { it[Keys.SHOW_HEATMAP] = enabled } }
    suspend fun setShowMaiaArrow(enabled: Boolean) { context.acasDataStore.edit { it[Keys.SHOW_MAIA] = enabled } }
    suspend fun setNeuralMaiaRole(role: NeuralMaiaRole) { context.acasDataStore.edit { it[Keys.NEURAL_MAIA_ROLE] = role.name } }
    suspend fun setFusionMaxCpLoss(cpLoss: Int) { context.acasDataStore.edit {
        val current = parseFusionAlpha(it[Keys.FUSION_ALPHA], it[Keys.FUSION_MAX_CP_LOSS])
        val updated = current.copy(maxCentipawnLoss = cpLoss).clamped()
        it[Keys.FUSION_ALPHA] = fusionAlphaJson(updated).toString()
        it[Keys.FUSION_MAX_CP_LOSS] = updated.maxCentipawnLoss
    } }
    suspend fun setFusionAlpha(options: FusionAlphaOptions) { context.acasDataStore.edit {
        val updated = options.clamped()
        it[Keys.FUSION_ALPHA] = fusionAlphaJson(updated).toString()
        it[Keys.FUSION_MAX_CP_LOSS] = updated.maxCentipawnLoss
    } }
    suspend fun ensureFusionIdentitySeed(): Int {
        var seed = 0
        context.acasDataStore.edit {
            seed = it[Keys.FUSION_IDENTITY_SEED] ?: 0
            if (!FusionIdentity.isValidSeed(seed)) {
                seed = FusionIdentity.createSeed()
                it[Keys.FUSION_IDENTITY_SEED] = seed
            }
        }
        return seed
    }
    suspend fun setEvalBarSource(source: EvalBarSource) { context.acasDataStore.edit { it[Keys.EVAL_BAR_SOURCE] = source.name } }
    suspend fun setGameReviewSpeedPreset(preset: com.example.chess.GameReviewSpeedPreset) { context.acasDataStore.edit { it[Keys.GAME_REVIEW_SPEED] = preset.name } }
    suspend fun setPersona(id: String) { context.acasDataStore.edit { it[Keys.PERSONA_ID] = id } }
    suspend fun setAppTheme(id: String) { context.acasDataStore.edit { it[Keys.APP_THEME] = id } }
    suspend fun setBoardTheme(id: String) { context.acasDataStore.edit { it[Keys.BOARD_THEME] = id } }
    suspend fun setCustomBoardFile(name: String) {
        context.acasDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_BOARD_FILE] = name
            if (name.isNotBlank()) prefs[Keys.BOARD_THEME] = "custom_image"
            else if (prefs[Keys.BOARD_THEME] == "custom_image") prefs[Keys.BOARD_THEME] = "icy_sea"
        }
    }
    suspend fun setArrowPalette(id: String) { context.acasDataStore.edit { it[Keys.ARROW_PALETTE] = id } }
    suspend fun setArrowStyle(id: String) { context.acasDataStore.edit { it[Keys.ARROW_STYLE] = id } }
    suspend fun setPieceStyle(id: String) { context.acasDataStore.edit { it[Keys.PIECE_STYLE] = id } }
    suspend fun setMotionSpeed(id: String) { context.acasDataStore.edit { it[Keys.MOTION_SPEED] = id } }
    suspend fun setArrowOpacity(v: Float) { context.acasDataStore.edit { it[Keys.ARROW_OPACITY] = v.coerceIn(0.35f, 1f) } }
    suspend fun setArrowThickness(v: Float) { context.acasDataStore.edit { it[Keys.ARROW_THICKNESS] = v.coerceIn(0.65f, 1.45f) } }
    suspend fun setMaxPvArrows(count: Int) { context.acasDataStore.edit { it[Keys.MAX_PV_ARROWS] = count.coerceIn(1, 3) } }
    suspend fun setCurvedKnightArrows(enabled: Boolean) { context.acasDataStore.edit { it[Keys.CURVED_KNIGHT] = enabled } }
    suspend fun setShowArrowRankBadges(enabled: Boolean) { context.acasDataStore.edit { it[Keys.ARROW_BADGES] = enabled } }
    suspend fun setShowArrowEvalLabels(enabled: Boolean) { context.acasDataStore.edit { it[Keys.ARROW_EVAL_LABELS] = enabled } }
    suspend fun setShowPremoveArrow(enabled: Boolean) { context.acasDataStore.edit { it[Keys.SHOW_PREMOVE] = enabled } }
    suspend fun setShowOpponentMoveGuess(enabled: Boolean) { context.acasDataStore.edit { it[Keys.SHOW_OPP_GUESS] = enabled } }
    suspend fun setRenderMoveAsSquare(enabled: Boolean) { context.acasDataStore.edit { it[Keys.RENDER_AS_SQUARE] = enabled } }
    suspend fun setOnlySuggestPiece(enabled: Boolean) { context.acasDataStore.edit { it[Keys.ONLY_SUGGEST_PIECE] = enabled } }
    suspend fun setMovesOnDemand(enabled: Boolean) { context.acasDataStore.edit { it[Keys.MOVES_ON_DEMAND] = enabled } }
    suspend fun setOnlyCalculateOwnTurn(enabled: Boolean) { context.acasDataStore.edit { it[Keys.ONLY_OWN_TURN] = enabled } }
    suspend fun setLiveOnlyTopMoves(enabled: Boolean) { context.acasDataStore.edit { it[Keys.LIVE_ONLY_TOP_MOVES] = enabled } }
    suspend fun setLiveRenderExternal(enabled: Boolean) { context.acasDataStore.edit { it[Keys.LIVE_RENDER_EXTERNAL] = enabled } }
    suspend fun setLiveFutureMoveCount(count: Int) { context.acasDataStore.edit { it[Keys.LIVE_FUTURE_MOVE_COUNT] = count.coerceIn(0, 100) } }
    suspend fun setLiveFutureMovesOnHover(enabled: Boolean) { context.acasDataStore.edit { it[Keys.LIVE_FUTURE_ON_HOVER] = enabled } }
    suspend fun setLiveAlwaysMyTurn(enabled: Boolean) { context.acasDataStore.edit { it[Keys.LIVE_ALWAYS_MY_TURN] = enabled } }

    /** Capture the user's current engine and live controls for the one-tap preset. */
    suspend fun saveBulletPreset(s: AcasSettings) {
        val saved = JSONObject().apply {
            put("profiles", serializeEngineProfiles(s.engineProfiles))
            put("delay", s.moveDisplayDelayMs)
            put("arrows", s.maxPvArrows)
            put("own", s.onlyCalculateOwnTurn)
            put("premove", s.showPremoveArrow)
            put("opponent", s.showOpponentMoveGuess)
            put("finalOnly", s.liveOnlyTopMoves)
            put("demand", s.movesOnDemand)
            put("alwaysTurn", s.liveAlwaysMyTurn)
            put("reverse", s.reverseSideMode)
            put("future", s.liveFutureMoveCount)
            put("futureHover", s.liveFutureMovesOnHover)
            put("external", s.liveRenderExternal)
            put("squares", s.renderMoveAsSquare)
            put("pieceOnly", s.onlySuggestPiece)
            put("opacity", s.arrowOpacity.toDouble())
            put("maia", s.showMaiaArrow)
        }
        context.acasDataStore.edit { it[Keys.CUSTOM_BULLET_PRESET] = saved.toString() }
    }

    suspend fun resetBulletPreset() { context.acasDataStore.edit { it.remove(Keys.CUSTOM_BULLET_PRESET) } }

    /** Applies saved controls, or the default Lite preset, atomically. Profiles also affect Studio. */
    suspend fun applyLowLatencyPreset() {
        context.acasDataStore.edit { prefs ->
            val custom = prefs[Keys.CUSTOM_BULLET_PRESET]?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (custom != null && custom.has("profiles")) {
                prefs[Keys.ENGINE_PROFILES_JSON] = serializeEngineProfiles(parseEngineProfiles(custom.optString("profiles")))
                prefs[Keys.MOVE_DISPLAY_DELAY] = custom.optInt("delay", 0).coerceIn(0, 3000)
                prefs[Keys.MAX_PV_ARROWS] = custom.optInt("arrows", 1).coerceIn(1, 3)
                prefs[Keys.ONLY_OWN_TURN] = custom.optBoolean("own", true)
                prefs[Keys.SHOW_PREMOVE] = custom.optBoolean("premove", false)
                prefs[Keys.SHOW_OPP_GUESS] = custom.optBoolean("opponent", false)
                prefs[Keys.LIVE_ONLY_TOP_MOVES] = custom.optBoolean("finalOnly", false)
                prefs[Keys.MOVES_ON_DEMAND] = custom.optBoolean("demand", false)
                prefs[Keys.LIVE_ALWAYS_MY_TURN] = custom.optBoolean("alwaysTurn", false)
                prefs[Keys.REVERSE_SIDE] = custom.optBoolean("reverse", false)
                prefs[Keys.LIVE_FUTURE_MOVE_COUNT] = custom.optInt("future", 0).coerceIn(0, 100)
                prefs[Keys.LIVE_FUTURE_ON_HOVER] = custom.optBoolean("futureHover", false)
                prefs[Keys.LIVE_RENDER_EXTERNAL] = custom.optBoolean("external", true)
                prefs[Keys.RENDER_AS_SQUARE] = custom.optBoolean("squares", false)
                prefs[Keys.ONLY_SUGGEST_PIECE] = custom.optBoolean("pieceOnly", false)
                prefs[Keys.ARROW_OPACITY] = custom.optDouble("opacity", 0.9).toFloat().coerceIn(0.35f, 1f)
                prefs[Keys.SHOW_MAIA] = custom.optBoolean("maia", true)
                return@edit
            }
            val profiles = parseEngineProfiles(prefs[Keys.ENGINE_PROFILES_JSON])
            prefs[Keys.ENGINE_PROFILES_JSON] = serializeEngineProfiles(com.example.live.lowLatencyProfiles(profiles))
            prefs[Keys.MOVE_DISPLAY_DELAY] = 0
            prefs[Keys.MAX_PV_ARROWS] = 1
            prefs[Keys.ONLY_OWN_TURN] = true
            prefs[Keys.SHOW_PREMOVE] = false
            prefs[Keys.SHOW_OPP_GUESS] = false
            prefs[Keys.LIVE_ONLY_TOP_MOVES] = false
            prefs[Keys.MOVES_ON_DEMAND] = false
            prefs[Keys.LIVE_ALWAYS_MY_TURN] = false
            prefs[Keys.LIVE_FUTURE_MOVE_COUNT] = 0
        }
    }
    suspend fun setMoveDisplayDelayMs(delayMs: Int) { context.acasDataStore.edit { it[Keys.MOVE_DISPLAY_DELAY] = delayMs.coerceIn(0, 3000) } }
    suspend fun setConcealTrigger(trigger: com.example.chess.ConcealTrigger) { context.acasDataStore.edit { it[Keys.CONCEAL_TRIGGER] = trigger.id } }
    suspend fun setShowHangingPieces(enabled: Boolean) { context.acasDataStore.edit { it[Keys.SHOW_HANGING_PIECES] = enabled } }
    suspend fun setShowOpeningBookArrows(enabled: Boolean) { context.acasDataStore.edit { it[Keys.SHOW_BOOK_ARROWS] = enabled } }
    suspend fun setBookArrowOpacity(v: Float) { context.acasDataStore.edit { it[Keys.BOOK_ARROW_OPACITY] = v.coerceIn(0.25f, 1.0f) } }
    suspend fun setOpeningBookPath(path: String) { context.acasDataStore.edit { it[Keys.OPENING_BOOK_PATH] = path.trim() } }
    suspend fun setCoachHideMoves(enabled: Boolean) { context.acasDataStore.edit { it[Keys.COACH_HIDE_MOVES] = enabled } }
    suspend fun setTtsAnnouncePremove(enabled: Boolean) { context.acasDataStore.edit { it[Keys.TTS_PREMOVE] = enabled } }
    suspend fun setReverseSideMode(enabled: Boolean) { context.acasDataStore.edit { it[Keys.REVERSE_SIDE] = enabled } }
    suspend fun setShowBoardCoordinates(enabled: Boolean) { context.acasDataStore.edit { it[Keys.BOARD_COORDS] = enabled } }
    suspend fun setShowLegalMoveDots(enabled: Boolean) { context.acasDataStore.edit { it[Keys.LEGAL_DOTS] = enabled } }
    suspend fun setShowLastMoveHighlight(enabled: Boolean) { context.acasDataStore.edit { it[Keys.LAST_MOVE_HL] = enabled } }
    suspend fun setShowMoveQualityBadges(enabled: Boolean) { context.acasDataStore.edit { it[Keys.QUALITY_BADGES] = enabled } }
    suspend fun setShowThreatArrow(enabled: Boolean) { context.acasDataStore.edit { it[Keys.THREAT_ARROW] = enabled } }
    suspend fun setSoundPack(id: String) { context.acasDataStore.edit { it[Keys.SOUND_PACK] = id } }
    suspend fun setHapticFeedback(enabled: Boolean) { context.acasDataStore.edit { it[Keys.HAPTICS] = enabled } }
    suspend fun setCoachDetailLevel(id: String) { context.acasDataStore.edit { it[Keys.COACH_DETAIL] = id } }
    suspend fun setCoachVoiceSpeed(speed: Float) { context.acasDataStore.edit { it[Keys.COACH_SPEED] = speed.coerceIn(0.75f, 1.45f) } }
    suspend fun setFont(id: String) { context.acasDataStore.edit { it[Keys.FONT_ID] = id } }
    suspend fun setLocale(code: String) { context.acasDataStore.edit { it[Keys.LOCALE] = code } }
    suspend fun setSite(siteId: String) { context.acasDataStore.edit { it[Keys.SITE_ID] = siteId } }
    suspend fun setLfm3ModelPath(path: String) { context.acasDataStore.edit { it[Keys.LFM3_PATH] = path } }
    suspend fun setSherpaVoicePath(path: String) { context.acasDataStore.edit { it[Keys.SHERPA_PATH] = path } }
    suspend fun saveEngineProfiles(profiles: List<EngineProfile>) {
        context.acasDataStore.edit { it[Keys.ENGINE_PROFILES_JSON] = serializeEngineProfiles(profiles) }
    }

    // Update one profile inside a single DataStore transaction so rapid slider or
    // switch changes to different engines cannot overwrite one another.
    suspend fun updateEngineProfile(profile: EngineProfile) {
        context.acasDataStore.edit { prefs ->
            val current = parseEngineProfiles(prefs[Keys.ENGINE_PROFILES_JSON])
            prefs[Keys.ENGINE_PROFILES_JSON] = serializeEngineProfiles(
                current.map {
                    when {
                        it.id == profile.id -> profile
                        profile.enabled && profile.kind == EngineKind.NATIVE_STOCKFISH_UCI &&
                            it.kind == EngineKind.NATIVE_STOCKFISH_UCI -> it.copy(enabled = false)
                        else -> it
                    }
                }
            )
        }
    }

    suspend fun setLlmAdvancedConfig(config: LlmAdvancedConfig) {
        context.acasDataStore.edit { it[Keys.LLM_ADVANCED_JSON] = config.toJson().toString() }
    }

    suspend fun setVoiceAdvancedConfig(config: VoiceAdvancedConfig) {
        context.acasDataStore.edit { it[Keys.VOICE_ADVANCED_JSON] = config.toJson().toString() }
    }

    suspend fun setEngineBoardTweaksConfig(config: EngineBoardTweaksConfig) {
        context.acasDataStore.edit { it[Keys.ENGINE_BOARD_TWEAKS_JSON] = config.toJson().toString() }
    }

    suspend fun setUpdatePreferencesConfig(config: UpdatePreferencesConfig) {
        context.acasDataStore.edit { it[Keys.UPDATE_PREFS_JSON] = config.toJson().toString() }
    }

    suspend fun setChessComUsername(username: String) {
        context.acasDataStore.edit { it[Keys.CHESSCOM_USERNAME] = username.trim() }
    }

    suspend fun setLichessUsername(username: String) {
        context.acasDataStore.edit { it[Keys.LICHESS_USERNAME] = username.trim() }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.acasDataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setShowRecompositionOverlay(enabled: Boolean) {
        context.acasDataStore.edit { it[Keys.SHOW_RECOMPOSITION_OVERLAY] = enabled }
    }

    suspend fun resetAdvancedDefaults() {
        context.acasDataStore.edit { prefs ->
            prefs[Keys.LLM_ADVANCED_JSON] = LlmAdvancedConfig().toJson().toString()
            prefs[Keys.VOICE_ADVANCED_JSON] = VoiceAdvancedConfig().toJson().toString()
            prefs[Keys.ENGINE_BOARD_TWEAKS_JSON] = EngineBoardTweaksConfig().toJson().toString()
            prefs[Keys.UPDATE_PREFS_JSON] = UpdatePreferencesConfig().toJson().toString()
        }
    }

    suspend fun setPuzzleRatingAndStreak(rating: Int, bestStreak: Int) {
        context.acasDataStore.edit { prefs ->
            prefs[Keys.PUZZLE_RATING] = rating.coerceIn(400, 3200)
            prefs[Keys.PUZZLE_BEST_STREAK] = bestStreak.coerceAtLeast(0)
        }
    }

    suspend fun exportConfigJson(): String {
        val s = settingsFlow.first()
        val obj = JSONObject()
        obj.put("ghostMode", s.ghostMode)
        obj.put("autoSpeakCoach", s.autoSpeakCoach)
        obj.put("showSquareHeatmap", s.showSquareHeatmap)
        obj.put("showMaiaArrow", s.showMaiaArrow)
        obj.put("neuralMaiaRole", s.neuralMaiaRole.name)
        obj.put("fusionMaxCpLoss", s.fusionMaxCpLoss)
        obj.put("fusionAlpha", fusionAlphaJson(s.fusionAlpha))
        obj.put("fusionIdentitySeed", s.fusionIdentitySeed)
        obj.put("evalBarSource", s.evalBarSource.name)
        obj.put("gameReviewSpeedPreset", s.gameReviewSpeedPreset.name)
        obj.put("showOpponentMoveGuess", s.showOpponentMoveGuess)
        obj.put("selectedPersonaId", s.selectedPersonaId)
        obj.put("selectedAppThemeId", s.selectedAppThemeId)
        obj.put("selectedBoardThemeId", s.selectedBoardThemeId)
        obj.put("selectedArrowPaletteId", s.selectedArrowPaletteId)
        obj.put("selectedArrowStyleId", s.selectedArrowStyleId)
        obj.put("selectedPieceStyleId", s.selectedPieceStyleId)
        obj.put("selectedMotionSpeedId", s.selectedMotionSpeedId)
        obj.put("arrowOpacity", s.arrowOpacity.toDouble())
        obj.put("arrowThicknessScale", s.arrowThicknessScale.toDouble())
        obj.put("maxPvArrows", s.maxPvArrows)
        obj.put("curvedKnightArrows", s.curvedKnightArrows)
        obj.put("showArrowRankBadges", s.showArrowRankBadges)
        obj.put("showArrowEvalLabels", s.showArrowEvalLabels)
        obj.put("showPremoveArrow", s.showPremoveArrow)
        obj.put("renderMoveAsSquare", s.renderMoveAsSquare)
        obj.put("onlySuggestPiece", s.onlySuggestPiece)
        obj.put("movesOnDemand", s.movesOnDemand)
        obj.put("onlyCalculateOwnTurn", s.onlyCalculateOwnTurn)
        obj.put("liveOnlyTopMoves", s.liveOnlyTopMoves)
        obj.put("liveRenderExternal", s.liveRenderExternal)
        obj.put("liveFutureMoveCount", s.liveFutureMoveCount)
        obj.put("liveFutureMovesOnHover", s.liveFutureMovesOnHover)
        obj.put("liveAlwaysMyTurn", s.liveAlwaysMyTurn)
        obj.put("moveDisplayDelayMs", s.moveDisplayDelayMs)
        obj.put("concealTrigger", s.concealTrigger.id)
        obj.put("showHangingPieces", s.showHangingPieces)
        obj.put("showOpeningBookArrows", s.showOpeningBookArrows)
        obj.put("bookArrowOpacity", s.bookArrowOpacity.toDouble())
        obj.put("coachHideMoves", s.coachHideMoves)
        obj.put("ttsAnnouncePremove", s.ttsAnnouncePremove)
        obj.put("reverseSideMode", s.reverseSideMode)
        obj.put("showBoardCoordinates", s.showBoardCoordinates)
        obj.put("showLegalMoveDots", s.showLegalMoveDots)
        obj.put("showLastMoveHighlight", s.showLastMoveHighlight)
        obj.put("showMoveQualityBadges", s.showMoveQualityBadges)
        obj.put("showThreatArrow", s.showThreatArrow)
        obj.put("selectedSoundPackId", s.selectedSoundPackId)
        obj.put("hapticFeedbackEnabled", s.hapticFeedbackEnabled)
        obj.put("coachDetailLevelId", s.coachDetailLevelId)
        obj.put("coachVoiceSpeedMultiplier", s.coachVoiceSpeedMultiplier.toDouble())
        obj.put("selectedFontId", s.selectedFontId)
        obj.put("selectedLocaleCode", s.selectedLocaleCode)
        obj.put("selectedSiteId", s.selectedSiteId)
        obj.put("selectedVoiceEngine", s.selectedVoiceEngine)
        obj.put("chessComUsername", s.chessComUsername)
        obj.put("useDynamicColor", s.useDynamicColor)
        obj.put("showRecompositionOverlay", s.showRecompositionOverlay)
        obj.put("puzzleRating", s.puzzleRating)
        obj.put("puzzleBestStreak", s.puzzleBestStreak)
        obj.put("engineProfiles", JSONArray(serializeEngineProfiles(s.engineProfiles)))
        // Never leak plaintext custom LLM API keys in clipboard/JSON exports.
        obj.put("llmAdvanced", s.llmAdvanced.toJson(includeSecrets = false))
        obj.put("voiceAdvanced", s.voiceAdvanced.toJson())
        obj.put("engineBoardTweaks", s.engineBoardTweaks.toJson())
        obj.put("updatePrefs", s.updatePrefs.toJson())
        return obj.toString(2)
    }

    suspend fun importConfigJson(jsonText: String): Boolean {
        return try {
            val obj = JSONObject(jsonText)
            context.acasDataStore.edit { prefs ->
                if (obj.has("ghostMode")) prefs[Keys.GHOST_MODE] = obj.optBoolean("ghostMode", false)
                if (obj.has("autoSpeakCoach")) prefs[Keys.AUTO_SPEAK] = obj.optBoolean("autoSpeakCoach", true)
                if (obj.has("showSquareHeatmap")) prefs[Keys.SHOW_HEATMAP] = obj.optBoolean("showSquareHeatmap", false)
                if (obj.has("showMaiaArrow")) prefs[Keys.SHOW_MAIA] = obj.optBoolean("showMaiaArrow", true)
                if (obj.has("neuralMaiaRole")) prefs[Keys.NEURAL_MAIA_ROLE] = NeuralMaiaRole.fromStored(obj.optString("neuralMaiaRole")).name
                if (obj.has("fusionMaxCpLoss")) prefs[Keys.FUSION_MAX_CP_LOSS] = obj.optInt("fusionMaxCpLoss", 50).coerceIn(0, 1000)
                obj.optJSONObject("fusionAlpha")?.let { prefs[Keys.FUSION_ALPHA] = fusionAlphaJson(parseFusionAlpha(it.toString(), null)).toString() }
                if (!obj.has("fusionAlpha") && obj.has("fusionMaxCpLoss")) prefs.remove(Keys.FUSION_ALPHA)
                if (obj.has("fusionIdentitySeed")) prefs[Keys.FUSION_IDENTITY_SEED] = obj.optInt("fusionIdentitySeed", 0).coerceAtLeast(0)
                if (obj.has("evalBarSource")) prefs[Keys.EVAL_BAR_SOURCE] = EvalBarSource.fromStored(obj.optString("evalBarSource")).name
                if (obj.has("gameReviewSpeedPreset")) prefs[Keys.GAME_REVIEW_SPEED] = com.example.chess.GameReviewSpeedPreset.fromStored(obj.optString("gameReviewSpeedPreset")).name
                if (obj.has("showOpponentMoveGuess")) prefs[Keys.SHOW_OPP_GUESS] = obj.optBoolean("showOpponentMoveGuess", true)
                if (obj.has("selectedPersonaId")) prefs[Keys.PERSONA_ID] = obj.optString("selectedPersonaId", "coach_danny")
                if (obj.has("selectedAppThemeId")) prefs[Keys.APP_THEME] = obj.optString("selectedAppThemeId", "soft_pastel_light")
                if (obj.has("selectedBoardThemeId")) prefs[Keys.BOARD_THEME] = obj.optString("selectedBoardThemeId", "icy_sea")
                if (obj.has("selectedArrowPaletteId")) prefs[Keys.ARROW_PALETTE] = obj.optString("selectedArrowPaletteId", "acas_classic")
                if (obj.has("selectedArrowStyleId")) prefs[Keys.ARROW_STYLE] = obj.optString("selectedArrowStyleId", "acas_gradient")
                if (obj.has("selectedPieceStyleId")) prefs[Keys.PIECE_STYLE] = obj.optString("selectedPieceStyleId", "neo")
                if (obj.has("selectedMotionSpeedId")) prefs[Keys.MOTION_SPEED] = obj.optString("selectedMotionSpeedId", "smooth")
                if (obj.has("arrowOpacity")) prefs[Keys.ARROW_OPACITY] = obj.optDouble("arrowOpacity", 0.90).toFloat().coerceIn(0.35f, 1.0f)
                if (obj.has("arrowThicknessScale")) prefs[Keys.ARROW_THICKNESS] = obj.optDouble("arrowThicknessScale", 1.0).toFloat().coerceIn(0.65f, 1.45f)
                if (obj.has("maxPvArrows")) prefs[Keys.MAX_PV_ARROWS] = obj.optInt("maxPvArrows", 2).coerceIn(1, 3)
                if (obj.has("curvedKnightArrows")) prefs[Keys.CURVED_KNIGHT] = obj.optBoolean("curvedKnightArrows", true)
                if (obj.has("showArrowRankBadges")) prefs[Keys.ARROW_BADGES] = obj.optBoolean("showArrowRankBadges", true)
                if (obj.has("showArrowEvalLabels")) prefs[Keys.ARROW_EVAL_LABELS] = obj.optBoolean("showArrowEvalLabels", true)
                if (obj.has("showPremoveArrow")) prefs[Keys.SHOW_PREMOVE] = obj.optBoolean("showPremoveArrow", true)
                if (obj.has("renderMoveAsSquare")) prefs[Keys.RENDER_AS_SQUARE] = obj.optBoolean("renderMoveAsSquare", false)
                if (obj.has("onlySuggestPiece")) prefs[Keys.ONLY_SUGGEST_PIECE] = obj.optBoolean("onlySuggestPiece", false)
                if (obj.has("movesOnDemand")) prefs[Keys.MOVES_ON_DEMAND] = obj.optBoolean("movesOnDemand", false)
                if (obj.has("onlyCalculateOwnTurn")) prefs[Keys.ONLY_OWN_TURN] = obj.optBoolean("onlyCalculateOwnTurn", false)
                if (obj.has("liveOnlyTopMoves")) prefs[Keys.LIVE_ONLY_TOP_MOVES] = obj.optBoolean("liveOnlyTopMoves", false)
                if (obj.has("liveRenderExternal")) prefs[Keys.LIVE_RENDER_EXTERNAL] = obj.optBoolean("liveRenderExternal", true)
                if (obj.has("liveFutureMoveCount")) prefs[Keys.LIVE_FUTURE_MOVE_COUNT] = obj.optInt("liveFutureMoveCount", 0).coerceIn(0, 100)
                if (obj.has("liveFutureMovesOnHover")) prefs[Keys.LIVE_FUTURE_ON_HOVER] = obj.optBoolean("liveFutureMovesOnHover", false)
                if (obj.has("liveAlwaysMyTurn")) prefs[Keys.LIVE_ALWAYS_MY_TURN] = obj.optBoolean("liveAlwaysMyTurn", false)
                if (obj.has("moveDisplayDelayMs")) prefs[Keys.MOVE_DISPLAY_DELAY] = obj.optInt("moveDisplayDelayMs", 0).coerceIn(0, 3000)
                if (obj.has("concealTrigger")) prefs[Keys.CONCEAL_TRIGGER] = com.example.chess.ConcealTrigger.fromId(obj.optString("concealTrigger")).id
                if (obj.has("showHangingPieces")) prefs[Keys.SHOW_HANGING_PIECES] = obj.optBoolean("showHangingPieces", false)
                if (obj.has("showOpeningBookArrows")) prefs[Keys.SHOW_BOOK_ARROWS] = obj.optBoolean("showOpeningBookArrows", true)
                if (obj.has("bookArrowOpacity")) prefs[Keys.BOOK_ARROW_OPACITY] = obj.optDouble("bookArrowOpacity", 0.88).toFloat().coerceIn(0.25f, 1.0f)
                if (obj.has("coachHideMoves")) prefs[Keys.COACH_HIDE_MOVES] = obj.optBoolean("coachHideMoves", false)
                if (obj.has("ttsAnnouncePremove")) prefs[Keys.TTS_PREMOVE] = obj.optBoolean("ttsAnnouncePremove", false)
                if (obj.has("reverseSideMode")) prefs[Keys.REVERSE_SIDE] = obj.optBoolean("reverseSideMode", false)
                if (obj.has("showBoardCoordinates")) prefs[Keys.BOARD_COORDS] = obj.optBoolean("showBoardCoordinates", true)
                if (obj.has("showLegalMoveDots")) prefs[Keys.LEGAL_DOTS] = obj.optBoolean("showLegalMoveDots", true)
                if (obj.has("showLastMoveHighlight")) prefs[Keys.LAST_MOVE_HL] = obj.optBoolean("showLastMoveHighlight", true)
                if (obj.has("showMoveQualityBadges")) prefs[Keys.QUALITY_BADGES] = obj.optBoolean("showMoveQualityBadges", true)
                if (obj.has("showThreatArrow")) prefs[Keys.THREAT_ARROW] = obj.optBoolean("showThreatArrow", false)
                if (obj.has("selectedSoundPackId")) prefs[Keys.SOUND_PACK] = obj.optString("selectedSoundPackId", "wood_classic")
                if (obj.has("hapticFeedbackEnabled")) prefs[Keys.HAPTICS] = obj.optBoolean("hapticFeedbackEnabled", true)
                if (obj.has("coachDetailLevelId")) prefs[Keys.COACH_DETAIL] = obj.optString("coachDetailLevelId", "balanced")
                if (obj.has("coachVoiceSpeedMultiplier")) prefs[Keys.COACH_SPEED] = obj.optDouble("coachVoiceSpeedMultiplier", 1.0).toFloat().coerceIn(0.75f, 1.45f)
                if (obj.has("selectedFontId")) prefs[Keys.FONT_ID] = obj.optString("selectedFontId", "plus_jakarta_sans")
                if (obj.has("selectedLocaleCode")) prefs[Keys.LOCALE] = obj.optString("selectedLocaleCode", "en")
                if (obj.has("selectedSiteId")) prefs[Keys.SITE_ID] = obj.optString("selectedSiteId", "lichess")
                if (obj.has("selectedVoiceEngine")) prefs[Keys.VOICE_ENGINE] = obj.optString("selectedVoiceEngine", "auto_fallback")
                if (obj.has("chessComUsername")) prefs[Keys.CHESSCOM_USERNAME] = obj.optString("chessComUsername", "")
                if (obj.has("useDynamicColor")) prefs[Keys.USE_DYNAMIC_COLOR] = obj.optBoolean("useDynamicColor", false)
                if (obj.has("showRecompositionOverlay")) prefs[Keys.SHOW_RECOMPOSITION_OVERLAY] = obj.optBoolean("showRecompositionOverlay", false)
                if (obj.has("puzzleRating")) prefs[Keys.PUZZLE_RATING] = obj.optInt("puzzleRating", 1400).coerceIn(400, 3200)
                if (obj.has("puzzleBestStreak")) prefs[Keys.PUZZLE_BEST_STREAK] = obj.optInt("puzzleBestStreak", 0).coerceAtLeast(0)
                obj.optJSONArray("engineProfiles")?.let { arr ->
                    val validated = parseEngineProfiles(arr.toString())
                    prefs[Keys.ENGINE_PROFILES_JSON] = serializeEngineProfiles(validated)
                }
                obj.optJSONObject("llmAdvanced")?.let { nested ->
                    val existing = LlmAdvancedConfig.fromJson(prefs[Keys.LLM_ADVANCED_JSON])
                    val imported = LlmAdvancedConfig.fromJson(nested.toString())
                    // Preserve existing secret key unless explicitly entered in Settings; do not
                    // let a redacted backup wipe the key or an untrusted JSON swap the key silently.
                    val merged = imported.copy(customApiKey = existing.customApiKey)
                    prefs[Keys.LLM_ADVANCED_JSON] = merged.toJson(includeSecrets = true).toString()
                }
                obj.optJSONObject("voiceAdvanced")?.let { nested ->
                    prefs[Keys.VOICE_ADVANCED_JSON] = VoiceAdvancedConfig.fromJson(nested.toString()).toJson().toString()
                }
                obj.optJSONObject("engineBoardTweaks")?.let { nested ->
                    prefs[Keys.ENGINE_BOARD_TWEAKS_JSON] = EngineBoardTweaksConfig.fromJson(nested.toString()).toJson().toString()
                }
                obj.optJSONObject("updatePrefs")?.let { nested ->
                    val existing = UpdatePreferencesConfig.fromJson(prefs[Keys.UPDATE_PREFS_JSON])
                    val imported = UpdatePreferencesConfig.fromJson(nested.toString())
                    // Never let an imported config JSON repoint the OTA/APK manifest URL.
                    val safe = imported.copy(customManifestUrl = existing.customManifestUrl)
                    prefs[Keys.UPDATE_PREFS_JSON] = safe.toJson().toString()
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun serializeEngineBudget(budget: EngineBudget): String = JSONObject().apply {
        put("stockfishThreads", budget.stockfishThreads); put("stockfishHashMb", budget.stockfishHashMb)
        put("stockfishMoveTimeMs", budget.stockfishMoveTimeMs)
        put("liteThreads", budget.liteThreads); put("liteHashMb", budget.liteHashMb)
        put("liteMoveTimeMs", budget.liteMoveTimeMs)
        put("kotlinThreads", budget.kotlinThreads); put("kotlinHashMb", budget.kotlinHashMb)
        put("kotlinMoveTimeMs", budget.kotlinMoveTimeMs)
    }.toString()

    internal fun serializeEngineProfiles(profiles: List<EngineProfile>): String {
        val arr = JSONArray()
        for (p in profiles) {
            val o = JSONObject()
            o.put("id", p.id)
            o.put("name", p.name)
            o.put("kind", p.kind.name)
            o.put("enabled", p.enabled)
            o.put("multiPv", p.multiPv)
            o.put("depth", p.depth)
            o.put("skillLevel", p.skillLevel)
            o.put("limitStrength", p.limitStrength)
            o.put("uciElo", p.uciElo)
            o.put("threads", p.threads)
            o.put("hashMb", p.hashMb)
            o.put("moveTimeMs", p.moveTimeMs)
            o.put("searchNodes", p.searchNodes)
            o.put("wsUrl", p.wsUrl)
            o.put("wsWireFormat", p.wsWireFormat.id)
            val custom = JSONObject()
            p.customUciOptions.forEach { (k, v) -> custom.put(k, v) }
            o.put("customUciOptions", custom)
            arr.put(o)
        }
        return arr.toString()
    }

    private val detectedDeviceBudget: EngineBudget by lazy { EngineBudget.detect(context) }

    /** The budget the profiles were written with; falls back to this device's own limits. */
    private fun parseEngineBudget(json: String?): EngineBudget {
        val fresh = detectedDeviceBudget
        if (json.isNullOrBlank()) return fresh
        return try {
            val o = JSONObject(json)
            EngineBudget(
                stockfishThreads = o.optInt("stockfishThreads", fresh.stockfishThreads).coerceIn(EngineBudget.MIN_THREADS, EngineBudget.MAX_THREADS),
                stockfishHashMb = o.optInt("stockfishHashMb", fresh.stockfishHashMb).coerceIn(8, 512),
                stockfishMoveTimeMs = o.optInt("stockfishMoveTimeMs", fresh.stockfishMoveTimeMs).coerceIn(150, 15_000),
                liteThreads = o.optInt("liteThreads", fresh.liteThreads).coerceIn(EngineBudget.MIN_THREADS, EngineBudget.MAX_THREADS),
                liteHashMb = o.optInt("liteHashMb", fresh.liteHashMb).coerceIn(8, 512),
                liteMoveTimeMs = o.optInt("liteMoveTimeMs", fresh.liteMoveTimeMs).coerceIn(150, 15_000),
                kotlinThreads = o.optInt("kotlinThreads", fresh.kotlinThreads).coerceIn(EngineBudget.MIN_THREADS, EngineBudget.MAX_THREADS),
                kotlinHashMb = o.optInt("kotlinHashMb", fresh.kotlinHashMb).coerceIn(8, 512),
                kotlinMoveTimeMs = o.optInt("kotlinMoveTimeMs", fresh.kotlinMoveTimeMs).coerceIn(150, 15_000)
            )
        } catch (_: Exception) {
            fresh
        }
    }

    /**
     * Adopts the device's auto budget once. Existing installs kept the old fixed
     * 4-thread / 256 MB defaults because they were only ever stored as profiles, so
     * those exact values are treated as "still on the old default" and replaced.
     */
    suspend fun adoptDeviceBudgetOnce(budget: EngineBudget = EngineBudget.detect(context)) {
        val seeded = context.acasDataStore.data.catch { emit(emptyPreferences()) }.first()[Keys.BUDGET_ADOPTED] ?: false
        if (seeded) return
        context.acasDataStore.edit { prefs ->
            val existing = parseEngineProfiles(prefs[Keys.ENGINE_PROFILES_JSON], budget)
            if (existing.isNotEmpty()) {
                prefs[Keys.ENGINE_PROFILES_JSON] = serializeEngineProfiles(budget.rebase(existing))
            }
            prefs[Keys.ENGINE_BUDGET_JSON] = serializeEngineBudget(budget)
            prefs[Keys.BUDGET_ADOPTED] = true
        }
    }

    suspend fun resetEngineBudgetToDevice() {
        val budget = EngineBudget.detect(context)
        context.acasDataStore.edit { prefs ->
            val existing = parseEngineProfiles(prefs[Keys.ENGINE_PROFILES_JSON], budget)
            prefs[Keys.ENGINE_PROFILES_JSON] = serializeEngineProfiles(budget.rebase(existing, force = true))
            prefs[Keys.ENGINE_BUDGET_JSON] = serializeEngineBudget(budget)
            prefs[Keys.BUDGET_ADOPTED] = true
        }
    }

    internal fun parseEngineProfiles(json: String?, budget: EngineBudget = EngineBudget.detect(context)): List<EngineProfile> {
        if (json.isNullOrBlank()) return AcasSettings.defaultEngineProfiles(budget)
        return try {
            val arr = JSONArray(json)
            val list = mutableListOf<EngineProfile>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val kind = runCatching { EngineKind.valueOf(o.getString("kind")) }
                    .getOrDefault(EngineKind.NATIVE_STOCKFISH_UCI)
                val customMap = mutableMapOf<String, String>()
                if (o.has("customUciOptions")) {
                    val co = o.getJSONObject("customUciOptions")
                    val keys = co.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        customMap[k] = co.optString(k)
                    }
                }
                list.add(
                    EngineProfile(
                        id = o.getString("id"),
                        name = if (o.optString("id") == "stockfish_arm64") "Stockfish 19 Full (local)"
                        else if (o.optString("id") == "stockfish_19_lite") "Stockfish 19 Lite (local)"
                        else if (o.optString("id") == "maia_human" && o.optString("name") == "Maia Human Predictor (1100–1900)") "Human-style heuristic predictor"
                        else if (o.optString("id") == "fairy_stockfish" && o.optString("name") == "Fairy-Stockfish Variants") "Kotlin variant search"
                        else if (o.optString("id") == "wasm_lozza" && o.optString("name") == "WASM Fallback (ZeroFish/Lozza)") "Kotlin fallback search"
                        else if (o.optString("id") == "acas_ws_server" && o.optString("name") == "External A.C.A.S Server (ws://)")
                            "External raw UCI server" else o.getString("name"),
                        kind = kind,
                        enabled = o.optBoolean("enabled", true),
                        multiPv = o.optInt("multiPv", 3),
                        depth = o.optInt("depth", 4),
                        skillLevel = o.optInt("skillLevel", 20),
                        limitStrength = o.optBoolean("limitStrength", false),
                        uciElo = o.optInt("uciElo", 1800),
                        threads = o.optInt("threads", 2),
                        hashMb = o.optInt("hashMb", 64),
                        moveTimeMs = o.optInt("moveTimeMs", 550),
                        searchNodes = o.optLong("searchNodes", 0L).coerceAtLeast(0L),
                        wsUrl = o.optString("wsUrl", ""),
                        customUciOptions = customMap,
                        wsWireFormat = UciWsWireFormat.fromId(o.optString("wsWireFormat", ""))
                    )
                )
            }
            if (list.isEmpty()) return AcasSettings.defaultEngineProfiles(budget)
            // Add Lite to existing installations without changing their enabled engine.
            if (list.none { it.id == "stockfish_19_lite" }) {
                list.add(AcasSettings.defaultEngineProfiles(budget).first { it.id == "stockfish_19_lite" })
            }
            // Existing installs predate the optional cloud profile.
            if (list.none { it.kind == EngineKind.LICHESS_CLOUD }) {
                list.add(AcasSettings.defaultEngineProfiles(budget).first { it.kind == EngineKind.LICHESS_CLOUD })
            }
            list
        } catch (_: Exception) {
            AcasSettings.defaultEngineProfiles(budget)
        }
    }
}

/** Versioned Fusion α settings; legacy cp-loss survives upgrades. */
internal fun fusionAlphaJson(options: FusionAlphaOptions): JSONObject = JSONObject().apply {
    put("version", 1)
    put("personality", options.personality)
    put("stockfishWeight", options.stockfishWeight)
    put("uciElo", options.uciElo)
    put("enemyElo", options.enemyElo)
    put("multiPv", options.multiPv)
    put("candidateMoves", options.candidateMoves)
    put("maiaTemperature", options.maiaTemperature)
    put("personalityStrength", options.personalityStrength)
    put("humanPlausibility", options.humanPlausibility)
    put("scoreWindow", options.scoreWindow)
    put("tacticalSafety", options.tacticalSafety)
    put("maxCentipawnLoss", options.maxCentipawnLoss)
    put("randomness", options.randomness)
    put("topP", options.topP)
    put("randomSeed", options.randomSeed)
    put("personalVariation", options.personalVariation)
    put("maiaWaitMs", options.maiaWaitMs)
    put("hashMb", options.hashMb)
    put("moveOverheadMs", options.moveOverheadMs)
    put("showWdl", options.showWdl)
}

internal fun parseFusionAlpha(raw: String?, legacyCpLoss: Int?): FusionAlphaOptions {
    val defaults = FusionAlphaOptions(maxCentipawnLoss = legacyCpLoss ?: 50)
    if (raw.isNullOrBlank()) return defaults.clamped()
    return try {
        val json = JSONObject(raw)
        FusionAlphaOptions(
            personality = json.optString("personality", defaults.personality),
            stockfishWeight = json.optInt("stockfishWeight", defaults.stockfishWeight),
            uciElo = json.optInt("uciElo", defaults.uciElo),
            enemyElo = json.optInt("enemyElo", defaults.enemyElo),
            multiPv = json.optInt("multiPv", defaults.multiPv),
            candidateMoves = json.optInt("candidateMoves", defaults.candidateMoves),
            maiaTemperature = json.optInt("maiaTemperature", defaults.maiaTemperature),
            personalityStrength = json.optInt("personalityStrength", defaults.personalityStrength),
            humanPlausibility = json.optInt("humanPlausibility", defaults.humanPlausibility),
            scoreWindow = json.optInt("scoreWindow", defaults.scoreWindow),
            tacticalSafety = json.optBoolean("tacticalSafety", defaults.tacticalSafety),
            maxCentipawnLoss = json.optInt("maxCentipawnLoss", defaults.maxCentipawnLoss),
            randomness = json.optInt("randomness", defaults.randomness),
            topP = json.optInt("topP", defaults.topP),
            randomSeed = json.optInt("randomSeed", defaults.randomSeed),
            personalVariation = json.optInt("personalVariation", defaults.personalVariation),
            maiaWaitMs = json.optInt("maiaWaitMs", defaults.maiaWaitMs),
            hashMb = json.optInt("hashMb", defaults.hashMb),
            moveOverheadMs = json.optInt("moveOverheadMs", defaults.moveOverheadMs),
            showWdl = json.optBoolean("showWdl", defaults.showWdl)
        ).clamped()
    } catch (_: Exception) { defaults.clamped() }
}
