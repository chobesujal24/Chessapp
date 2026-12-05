package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassTextField
import com.example.ui.components.NeumorphicButton
import com.example.ui.components.NeumorphicIconButton
import com.example.ui.components.NeumorphicPill
import com.example.ui.components.NeumorphicSliderRow
import com.example.ui.components.NeumorphicToggle
import com.example.ui.components.NeumorphicWell
import com.example.ui.components.StudioActionButton
import com.example.ui.theme.LocalAcasTheme
import com.example.viewmodel.AcasMainViewModel
import kotlin.math.roundToInt

/**
 * PocketPal-grade Advanced Settings Hub featuring 5 collapsible cards:
 * 1. AI Coach Backend & Firebase AI Logic Gemini Cloud
 * 2. PocketPal Local LLM Hardware (CPU/GPU/Vulkan/NNAPI, threads, GPU layers, KV quant, RAM meter)
 * 3. LLM Sampling & Custom System Prompting
 * 4. Voice & TTS Studio (Voice enumeration, rate, pitch, audio focus ducking, live test)
 * 5. Engine, Board & In-App Update Controls + Reset All Defaults
 */
@Composable
fun AdvancedSettingsHub(
    viewModel: AcasMainViewModel,
    modifier: Modifier = Modifier
) {
    val theme = LocalAcasTheme.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val voiceBackend by viewModel.voiceBackendLabel.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    val llm = settings.llmAdvanced
    val voice = settings.voiceAdvanced
    val tweaks = settings.engineBoardTweaks
    val upd = settings.updatePrefs

    var openCoachCard by rememberSaveable { mutableStateOf(true) }
    var openHardwareCard by rememberSaveable { mutableStateOf(true) }
    var openSamplingCard by rememberSaveable { mutableStateOf(false) }
    var openVoiceCard by rememberSaveable { mutableStateOf(false) }
    var openEngineUpdateCard by rememberSaveable { mutableStateOf(false) }
    var openDevDiagnosticsCard by rememberSaveable { mutableStateOf(true) }
    var showNotices by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val notices = remember(context) {
        runCatching {
            val thirdParty = context.assets.open("THIRD_PARTY_NOTICES.md").bufferedReader().use { it.readText() }
            val llamaLicense = context.assets.open("LLAMA_CPP_LICENSE.txt").bufferedReader().use { it.readText() }
            "$thirdParty\n\nllama.cpp license:\n$llamaLicense"
        }.getOrDefault("Third-party notices could not be loaded.")
    }
    if (showNotices) {
        AlertDialog(
            onDismissRequest = { showNotices = false },
            title = { Text("Licenses & fair play") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text("Use assistance only where permitted by the rules of your game or platform.")
                    Spacer(Modifier.height(12.dp))
                    Text(notices, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { showNotices = false }) { Text("Close") } }
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // -----------------------------------------------------------------
        // 1. AI Coach Backend & Gemini Cloud
        // -----------------------------------------------------------------
        CollapsibleHubCard(
            title = "AI Coach Backend & Gemini Cloud",
            subtitle = "On-device GGUF, cloud/API, or rule-based fallback",
            icon = Icons.Filled.AutoAwesome,
            accent = theme.accentBright,
            expanded = openCoachCard,
            onToggle = { openCoachCard = !openCoachCard },
            testTag = "adv_card_coach_backend"
        ) {
            Text("Coach Runtime Mode", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "hybrid_auto" to "Hybrid Auto",
                    "local_lfm3" to "On-device GGUF",
                    "gemini_cloud" to "Gemini Cloud"
                ).forEach { (id, label) ->
                    NeumorphicPill(
                        label = label,
                        selected = llm.coachBackendMode == id,
                        onClick = { viewModel.updateLlmAdvancedConfig(llm.copy(coachBackendMode = id)) },
                        modifier = Modifier.testTag("adv_backend_$id")
                    )
                }
            }

            Text(
                "In Hybrid Auto, coach chat tries an installed GGUF first, then cloud if needed. An enabled custom API takes priority; choose On-device GGUF to avoid cloud chat.",
                style = MaterialTheme.typography.bodySmall, color = theme.textSecondary
            )

            Text("Gemini Cloud Model", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "gemini-4-hydrogen" to "Gemini 4 Hydrogen",
                    "gemini-3.8-flash" to "Gemini 3.8 Flash",
                    "gemini-3.5-flash-lite" to "Gemini 3.5 Flash-Lite"
                ).forEach { (id, label) ->
                    NeumorphicPill(
                        label = label,
                        selected = llm.geminiModelId == id,
                        accent = theme.secondary,
                        onClick = {
                            val nextThinking = if (id != "gemini-3.5-flash-lite" && llm.geminiThinkingLevel == "MINIMAL") {
                                "LOW"
                            } else {
                                llm.geminiThinkingLevel
                            }
                            viewModel.updateLlmAdvancedConfig(
                                llm.copy(geminiModelId = id, geminiThinkingLevel = nextThinking)
                            )
                        },
                        modifier = Modifier.testTag("adv_gemini_model_$id")
                    )
                }
            }

            val supportsMinimal = llm.geminiModelId == "gemini-3.5-flash-lite"
            val effectiveThinking = llm.validatedThinkingLevel()
            Text(
                text = if (supportsMinimal) "Gemini Thinking Level" else "Gemini Thinking Level (MINIMAL is Flash-Lite only)",
                style = MaterialTheme.typography.labelMedium,
                color = theme.textSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val levels = if (supportsMinimal) listOf("MINIMAL", "LOW", "MEDIUM") else listOf("LOW", "MEDIUM")
                levels.forEach { lvl ->
                    NeumorphicPill(
                        label = lvl,
                        selected = effectiveThinking == lvl,
                        accent = theme.tertiary,
                        onClick = { viewModel.updateLlmAdvancedConfig(llm.copy(geminiThinkingLevel = lvl)) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("adv_thinking_$lvl")
                    )
                }
            }

            NeumorphicSliderRow(
                label = "Max Predict Tokens",
                valueText = "${llm.maxPredictTokens} tok",
                value = llm.maxPredictTokens.toFloat(),
                range = 128f..2048f,
                steps = 14,
                onValueChange = {
                    val snapped = ((it / 128f).roundToInt() * 128).coerceIn(128, 2048)
                    viewModel.updateLlmAdvancedConfig(llm.copy(maxPredictTokens = snapped))
                }
            )
        }

        // -----------------------------------------------------------------
        // 2. PocketPal Local LLM Hardware
        // -----------------------------------------------------------------
        CollapsibleHubCard(
            title = "On-device model settings",
            subtitle = "CPU inference uses context, threads, temperature, top-p and max tokens; other controls are not yet applied",
            icon = Icons.Filled.Memory,
            accent = theme.secondary,
            expanded = openHardwareCard,
            onToggle = { openHardwareCard = !openHardwareCard },
            testTag = "adv_card_llm_hardware"
        ) {
            val ramMb = llm.estimatedRamMb()
            val ramFrac = (ramMb / 3072f).coerceIn(0.12f, 1f)
            val ramColor = when {
                ramMb >= 2300 -> theme.danger
                ramMb >= 1650 -> theme.tertiary
                else -> theme.accentBright
            }

            NeumorphicWell(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                contentPadding = PaddingValues(10.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Estimated LFM3-1.7B RAM Footprint", style = MaterialTheme.typography.labelSmall, color = theme.textSecondary)
                        Text("~${ramMb} MB", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = ramColor)
                    }
                    LinearProgressIndicator(
                        progress = { ramFrac },
                        color = ramColor,
                        trackColor = theme.surfaceHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                }
            }

            Text("Compute Acceleration Backend", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("CPU", "GPU", "VULKAN", "NNAPI").forEach { backend ->
                    NeumorphicPill(
                        label = backend,
                        selected = llm.hardwareBackend.equals(backend, ignoreCase = true),
                        accent = theme.secondary,
                        onClick = { viewModel.updateLlmAdvancedConfig(llm.copy(hardwareBackend = backend)) }
                    )
                }
            }

            NeumorphicSliderRow(
                label = "CPU Threads",
                valueText = "${llm.threads}",
                value = llm.threads.toFloat(),
                range = 1f..12f,
                steps = 10,
                onValueChange = { viewModel.updateLlmAdvancedConfig(llm.copy(threads = it.roundToInt())) }
            )
            NeumorphicSliderRow(
                label = "GPU Offload Layers",
                valueText = "${llm.gpuLayers}",
                value = llm.gpuLayers.toFloat(),
                range = 0f..40f,
                steps = 19,
                onValueChange = { viewModel.updateLlmAdvancedConfig(llm.copy(gpuLayers = it.roundToInt())) }
            )
            NeumorphicSliderRow(
                label = "Context Window (n_ctx)",
                valueText = "${llm.contextSize} tok",
                value = llm.contextSize.toFloat(),
                range = 512f..8192f,
                steps = 14,
                onValueChange = {
                    val snapped = ((it / 512f).roundToInt() * 512).coerceIn(512, 8192)
                    viewModel.updateLlmAdvancedConfig(llm.copy(contextSize = snapped))
                }
            )
            NeumorphicSliderRow(
                label = "Prompt Batch Size (n_batch)",
                valueText = "${llm.batchSize}",
                value = llm.batchSize.toFloat(),
                range = 64f..1024f,
                steps = 14,
                onValueChange = {
                    val snapped = ((it / 64f).roundToInt() * 64).coerceIn(64, 1024)
                    viewModel.updateLlmAdvancedConfig(llm.copy(batchSize = snapped))
                }
            )

            Text("KV Cache Quantization", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Q8_0", "Q4_0", "F16").forEach { q ->
                    NeumorphicPill(
                        label = q,
                        selected = llm.kvCacheQuant.equals(q, ignoreCase = true),
                        accent = theme.accentBright,
                        onClick = { viewModel.updateLlmAdvancedConfig(llm.copy(kvCacheQuant = q)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            HubToggleRow(
                title = "Memory-Map Weights (mmap)",
                subtitle = "Zero-copy fast load & lower cold-start memory",
                checked = llm.useMmap,
                onCheckedChange = { viewModel.updateLlmAdvancedConfig(llm.copy(useMmap = it)) }
            )
            HubToggleRow(
                title = "Lock Weights in RAM (mlock)",
                subtitle = "Prevents OS swap eviction on high-RAM phones",
                checked = llm.useMlock,
                onCheckedChange = { viewModel.updateLlmAdvancedConfig(llm.copy(useMlock = it)) }
            )
        }

        // -----------------------------------------------------------------
        // 3. LLM Sampling & Prompting
        // -----------------------------------------------------------------
        CollapsibleHubCard(
            title = "LLM Sampling & Prompting",
            subtitle = "Temp ${"%.2f".format(llm.temperature)} • Top-P ${"%.2f".format(llm.topP)} • Top-K ${llm.topK}",
            icon = Icons.Filled.Tune,
            accent = theme.tertiary,
            expanded = openSamplingCard,
            onToggle = { openSamplingCard = !openSamplingCard },
            testTag = "adv_card_llm_sampling"
        ) {
            NeumorphicSliderRow(
                label = "Temperature",
                valueText = "%.2f".format(llm.temperature),
                value = llm.temperature,
                range = 0.0f..1.5f,
                onValueChange = {
                    val v = (it * 20f).roundToInt() / 20f
                    viewModel.updateLlmAdvancedConfig(llm.copy(temperature = v))
                }
            )
            NeumorphicSliderRow(
                label = "Top-P (Nucleus)",
                valueText = "%.2f".format(llm.topP),
                value = llm.topP,
                range = 0.10f..1.0f,
                onValueChange = {
                    val v = (it * 20f).roundToInt() / 20f
                    viewModel.updateLlmAdvancedConfig(llm.copy(topP = v))
                }
            )
            NeumorphicSliderRow(
                label = "Top-K",
                valueText = "${llm.topK}",
                value = llm.topK.toFloat(),
                range = 1f..100f,
                onValueChange = { viewModel.updateLlmAdvancedConfig(llm.copy(topK = it.roundToInt())) }
            )
            NeumorphicSliderRow(
                label = "Min-P Filter",
                valueText = "%.2f".format(llm.minP),
                value = llm.minP,
                range = 0.0f..0.50f,
                onValueChange = {
                    val v = (it * 20f).roundToInt() / 20f
                    viewModel.updateLlmAdvancedConfig(llm.copy(minP = v))
                }
            )
            NeumorphicSliderRow(
                label = "Repeat Penalty",
                valueText = "%.2f".format(llm.repeatPenalty),
                value = llm.repeatPenalty,
                range = 1.0f..1.50f,
                onValueChange = {
                    val v = (it * 20f).roundToInt() / 20f
                    viewModel.updateLlmAdvancedConfig(llm.copy(repeatPenalty = v))
                }
            )

            Text("Custom System Prompt Addendum", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
            GlassTextField(
                value = llm.customSystemPrompt,
                onValueChange = { viewModel.updateLlmAdvancedConfig(llm.copy(customSystemPrompt = it)) },
                placeholder = "e.g. Always highlight pawn breaks and king safety in 2 sentences",
                singleLine = false,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("adv_custom_system_prompt")
            )
        }

        // -----------------------------------------------------------------
        // 4. Voice & TTS Studio
        // -----------------------------------------------------------------
        CollapsibleHubCard(
            title = "Voice & TTS Studio",
            subtitle = voiceBackend,
            icon = Icons.Filled.GraphicEq,
            accent = theme.secondary,
            expanded = openVoiceCard,
            onToggle = { openVoiceCard = !openVoiceCard },
            testTag = "adv_card_voice_studio"
        ) {
            Text("Download a complete neural voice pack in AI Lab, or use Android system TTS. Neural voices use their own voice and do not support pitch adjustment.", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
            Text(voiceBackend, style = MaterialTheme.typography.bodySmall, color = theme.textPrimary)
            Text("Neural playback uses media volume. The first test may take time to unpack and load the voice.", style = MaterialTheme.typography.labelSmall, color = theme.textSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "auto" to "Auto Bridge",
                    "sherpa_onnx" to "On-device neural voice",
                    "android_tts" to "Android TTS"
                ).forEach { (id, label) ->
                    NeumorphicPill(
                        label = label,
                        selected = voice.voiceBackend == id,
                        accent = theme.secondary,
                        onClick = { viewModel.updateVoiceAdvancedConfig(voice.copy(voiceBackend = id)) }
                    )
                }
            }

            Text("Kokoro voice (English pack)", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-1 to "Coach default", 0 to "American F", 1 to "Bella", 2 to "Nicole", 3 to "Sarah", 4 to "Sky", 5 to "Adam", 6 to "Michael", 7 to "Emma", 8 to "Isabella", 9 to "George", 10 to "Lewis").forEach { (id, name) ->
                    NeumorphicPill(label = name, selected = voice.neuralSpeakerId == id, accent = theme.secondary,
                        onClick = { viewModel.updateVoiceAdvancedConfig(voice.copy(neuralSpeakerId = id)) })
                }
            }
            Text("Piper has one voice; device voices below are for Android TTS.", style = MaterialTheme.typography.labelSmall, color = theme.textSecondary)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Device Voices (${availableVoices.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = theme.textSecondary
                )
                NeumorphicIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "Refresh installed voices",
                    onClick = { viewModel.refreshDeviceVoices() },
                    modifier = Modifier.testTag("adv_refresh_voices")
                )
            }

            if (availableVoices.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeumorphicPill(
                        label = "System Default",
                        selected = voice.selectedVoiceName.isBlank(),
                        onClick = { viewModel.updateVoiceAdvancedConfig(voice.copy(selectedVoiceName = "")) }
                    )
                    availableVoices.take(12).forEach { item ->
                        NeumorphicPill(
                            label = item.displayName,
                            selected = voice.selectedVoiceName == item.name,
                            accent = theme.secondary,
                            onClick = { viewModel.updateVoiceAdvancedConfig(voice.copy(selectedVoiceName = item.name)) }
                        )
                    }
                }
            }

            NeumorphicSliderRow(
                label = "Speech Rate",
                valueText = "${"%.2f".format(voice.speechRate)}x",
                value = voice.speechRate,
                range = 0.60f..1.80f,
                onValueChange = {
                    val v = (it * 20f).roundToInt() / 20f
                    viewModel.updateVoiceAdvancedConfig(voice.copy(speechRate = v))
                }
            )
            NeumorphicSliderRow(
                label = "Voice Pitch",
                valueText = "${"%.2f".format(voice.pitch)}x",
                value = voice.pitch,
                range = 0.60f..1.60f,
                onValueChange = {
                    val v = (it * 20f).roundToInt() / 20f
                    viewModel.updateVoiceAdvancedConfig(voice.copy(pitch = v))
                }
            )

            HubToggleRow(
                title = "Audio Focus Ducking",
                subtitle = "Gently lowers music/podcasts while coach speaks",
                checked = voice.audioFocusDucking,
                onCheckedChange = { viewModel.updateVoiceAdvancedConfig(voice.copy(audioFocusDucking = it)) }
            )
            HubToggleRow(
                title = "Auto-Speak Tactical Moves",
                subtitle = "Announce best lines during live games & analysis",
                checked = voice.autoSpeakMove,
                onCheckedChange = { viewModel.updateVoiceAdvancedConfig(voice.copy(autoSpeakMove = it)) }
            )
            HubToggleRow(
                title = "Auto-Speak Blunder Alerts",
                subtitle = "Announce moves classified as blunders in Studio",
                checked = voice.autoSpeakBlunder,
                onCheckedChange = { viewModel.updateVoiceAdvancedConfig(voice.copy(autoSpeakBlunder = it)) }
            )
            HubToggleRow(
                title = "Auto-Speak Premove Queue",
                subtitle = "Read recommended premoves in bullet/blitz play",
                checked = settings.ttsAnnouncePremove || voice.autoSpeakPremove,
                onCheckedChange = {
                    viewModel.setTtsAnnouncePremove(it)
                    viewModel.updateVoiceAdvancedConfig(voice.copy(autoSpeakPremove = it))
                }
            )

            StudioActionButton(
                onClick = { viewModel.testVoiceStudioSample() },
                primary = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("adv_test_voice_button")
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Test Voice Sample", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
            }
            NeumorphicButton(onClick = { viewModel.testSystemVoice() }, modifier = Modifier.fillMaxWidth()) {
                Text("Test Android voice separately", color = theme.textPrimary, style = MaterialTheme.typography.labelMedium)
            }
        }

        // -----------------------------------------------------------------
        // 5. Engine, Board & In-App Updates
        // -----------------------------------------------------------------
        CollapsibleHubCard(
            title = "Engine, Board & In-App Updates",
            subtitle = "Contempt ${tweaks.globalContemptCp}cp • Scale ±${tweaks.evalBarMaxPawns} • ${upd.updateChannel.uppercase()}",
            icon = Icons.Filled.SystemUpdate,
            accent = theme.accentPrimary,
            expanded = openEngineUpdateCard,
            onToggle = { openEngineUpdateCard = !openEngineUpdateCard },
            testTag = "adv_card_engine_updates"
        ) {
            NeumorphicSliderRow(
                label = "Global Contempt",
                valueText = "${tweaks.globalContemptCp} cp",
                value = tweaks.globalContemptCp.toFloat(),
                range = -100f..100f,
                steps = 19,
                onValueChange = {
                    val v = ((it / 10f).roundToInt() * 10).coerceIn(-100, 100)
                    viewModel.updateEngineBoardTweaks(tweaks.copy(globalContemptCp = v))
                }
            )
            NeumorphicSliderRow(
                label = "Move Overhead",
                valueText = "${tweaks.moveOverheadMs} ms",
                value = tweaks.moveOverheadMs.toFloat(),
                range = 0f..250f,
                steps = 24,
                onValueChange = {
                    val v = ((it / 10f).roundToInt() * 10).coerceIn(0, 250)
                    viewModel.updateEngineBoardTweaks(tweaks.copy(moveOverheadMs = v))
                }
            )
            NeumorphicSliderRow(
                label = "Premove Safety Threshold",
                valueText = "${tweaks.premoveSafetyThresholdCp} cp",
                value = tweaks.premoveSafetyThresholdCp.toFloat(),
                range = 20f..250f,
                steps = 22,
                onValueChange = {
                    val v = ((it / 10f).roundToInt() * 10).coerceIn(20, 250)
                    viewModel.updateEngineBoardTweaks(tweaks.copy(premoveSafetyThresholdCp = v))
                }
            )
            NeumorphicSliderRow(
                label = "Eval Bar Max Scale",
                valueText = "±${tweaks.evalBarMaxPawns}.0",
                value = tweaks.evalBarMaxPawns.toFloat(),
                range = 4f..15f,
                steps = 10,
                onValueChange = { viewModel.updateEngineBoardTweaks(tweaks.copy(evalBarMaxPawns = it.roundToInt())) }
            )

            HubToggleRow(
                title = "Auto-Promote Pawns to Queen",
                subtitle = "Skip promotion dialog in Analysis Studio",
                checked = tweaks.autoPromoteQueen,
                onCheckedChange = { viewModel.updateEngineBoardTweaks(tweaks.copy(autoPromoteQueen = it)) }
            )
            HubToggleRow(
                title = "Chess.com HD Online Piece Sprites",
                subtitle = "Caches official 150px PNG pieces locally with vector fallback",
                checked = tweaks.enableOnlineSprites,
                onCheckedChange = { viewModel.updateEngineBoardTweaks(tweaks.copy(enableOnlineSprites = it)) }
            )

            NeumorphicButton(
                onClick = { viewModel.pieceSpriteCache.clearDiskCache() },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("adv_clear_sprite_cache")
            ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = theme.textSecondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Clear Cached Piece Sprites", style = MaterialTheme.typography.labelMedium, color = theme.textPrimary)
            }

            Spacer(Modifier.height(4.dp))
            Text("In-App Update Channel", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("stable" to "Stable", "beta" to "Beta").forEach { (ch, label) ->
                    NeumorphicPill(
                        label = label,
                        selected = upd.updateChannel == ch,
                        onClick = { viewModel.updateUpdatePreferences(upd.copy(updateChannel = ch)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            HubToggleRow(
                title = "Auto-Check Updates on Launch",
                subtitle = "Silently checks for Tier-1 OTA hot-patches & APK releases",
                checked = upd.autoCheckUpdates,
                onCheckedChange = { viewModel.updateUpdatePreferences(upd.copy(autoCheckUpdates = it)) }
            )

            Text("Custom Update Manifest URL (Optional)", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
            GlassTextField(
                value = upd.customManifestUrl,
                onValueChange = { viewModel.updateUpdatePreferences(upd.copy(customManifestUrl = it)) },
                placeholder = "https://your-host/acas-mobile/update_manifest.json",
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("adv_custom_manifest_url")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NeumorphicButton(
                    onClick = {
                        viewModel.openUpdateDialog()
                        viewModel.checkForAppUpdates(silent = false)
                    },
                    isPrimary = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("adv_check_updates_now")
                ) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = theme.onAccent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (updateState.hasUpdateBadge) "Update Ready" else "Check Updates",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = theme.onAccent
                    )
                }

                NeumorphicButton(
                    onClick = { viewModel.resetAllAdvancedDefaults() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("adv_reset_defaults")
                ) {
                    Icon(Icons.Filled.RestartAlt, contentDescription = null, tint = theme.danger, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset Defaults", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = theme.danger)
                }
            }
        }

        // -----------------------------------------------------------------
        // 6. Developer Diagnostics (Compose Recomposition Overlay)
        // -----------------------------------------------------------------
        CollapsibleHubCard(
            title = "Developer Diagnostics",
            subtitle = if (settings.showRecompositionOverlay) "Recomposition overlay ACTIVE" else "Live Compose recomposition profiler",
            icon = Icons.Filled.BugReport,
            accent = theme.accentBright,
            expanded = openDevDiagnosticsCard,
            onToggle = { openDevDiagnosticsCard = !openDevDiagnosticsCard },
            testTag = "adv_card_dev_diagnostics"
        ) {
            HubToggleRow(
                title = "Compose Recomposition Overlay",
                subtitle = "Draws non-reactive heat borders, per-node counts, and a draggable live HUD",
                checked = settings.showRecompositionOverlay,
                onCheckedChange = { viewModel.setShowRecompositionOverlay(it) },
                toggleTestTag = "adv_recomp_overlay_toggle"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendChip(label = "1–2 Cool", color = Color(0xFF10B981), modifier = Modifier.weight(1f))
                LegendChip(label = "3–9 Warm", color = Color(0xFFF59E0B), modifier = Modifier.weight(1f))
                LegendChip(label = "10+ Hot", color = Color(0xFFEF4444), modifier = Modifier.weight(1f))
            }

            if (settings.showRecompositionOverlay) {
                NeumorphicButton(
                    onClick = { viewModel.resetRecompositionCounters() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("adv_recomp_reset_btn")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = theme.accentPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset Recomposition Counters", style = MaterialTheme.typography.labelLarge, color = theme.textPrimary)
                }
            }
        }
        NeumorphicButton(onClick = { showNotices = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Licenses & fair play", color = theme.textPrimary)
        }
    }
}

@Composable
private fun LegendChip(label: String, color: Color, modifier: Modifier = Modifier) {
    val theme = LocalAcasTheme.current
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = if (theme.isDark) 0.16f else 0.11f))
            .border(1.dp, color.copy(alpha = 0.42f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = theme.textPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun CollapsibleHubCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    val theme = LocalAcasTheme.current
    GlassCard(
        cornerRadius = 22.dp,
        accentGlow = if (expanded) accent else null,
        contentPadding = PaddingValues(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = theme.textPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = theme.textSecondary, maxLines = 1)
            }
            NeumorphicIconButton(
                icon = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                onClick = onToggle
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
private fun HubToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    toggleTestTag: String? = null
) {
    val theme = LocalAcasTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = theme.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = theme.textSecondary)
        }
        NeumorphicToggle(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (toggleTestTag != null) Modifier.testTag(toggleTestTag) else Modifier
        )
    }
}
