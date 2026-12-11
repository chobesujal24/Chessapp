package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.chess.FusionAlphaOptions
import com.example.chess.EngineKind
import com.example.chess.EngineProfile
import com.example.chess.EvalBarSource
import com.example.chess.NeuralMaiaRole
import com.example.chess.UciWsWireFormat
import com.example.coach.ModelAssetManager
import com.example.coach.ModelCategory
import com.example.maia.MaiaAvailability
import com.example.maia.NeuralMaia
import com.example.maia.NeuralMaiaSelection
import com.example.ui.components.FloatingDockReservedHeight
import com.example.ui.components.floatingDockBottomClearance
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassTextField
import com.example.ui.components.NeumorphicButton
import com.example.ui.components.NeumorphicIconButton
import com.example.ui.components.NeumorphicSliderRow
import com.example.ui.components.NeumorphicToggle
import com.example.ui.components.NeumorphicWell
import com.example.ui.theme.LocalAcasTheme
import com.example.viewmodel.AcasMainViewModel
import kotlin.math.roundToInt

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Surface
import com.example.R
import com.example.ui.components.NeumorphicPill
import com.example.ui.components.PastelBentoCard
import com.example.ui.components.PastelCardTone
import com.example.ui.components.SegmentedTickProgressBar
import com.example.ui.components.StatusDotPill
import com.example.ui.components.Tactile2026Button
import com.example.ui.components.TactileButtonStyle
import com.example.ui.debug.recompositionDebugger

@Composable
fun EnginesModelsScreen(
    viewModel: AcasMainViewModel,
    onOpenAdvancedHub: () -> Unit = {},
    onOpenDoppelMaia: () -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    val theme = LocalAcasTheme.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val modelStates by viewModel.modelStates.collectAsStateWithLifecycle()
    val customLlms by viewModel.customLlms.collectAsStateWithLifecycle()
    val maiaSelection by viewModel.neuralMaiaSelection.collectAsStateWithLifecycle()
    val maiaAvailability by viewModel.maiaAvailability.collectAsStateWithLifecycle()
    val maiaStatusLine by viewModel.maiaStatusLine.collectAsStateWithLifecycle()
    val customLlmDownload by viewModel.customLlmDownload.collectAsStateWithLifecycle()
    val voiceBackend by viewModel.voiceBackendLabel.collectAsStateWithLifecycle()

    var expandedProfileId by rememberSaveable { mutableStateOf<String?>("stockfish_arm64") }
    var importCategoryName by rememberSaveable { mutableStateOf(ModelCategory.LLM_CUSTOM.name) }
    var pendingCustomLlmName by rememberSaveable { mutableStateOf("") }
    var showImportAnyLlmSheet by rememberSaveable { mutableStateOf(false) }

    val modelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val guessName = uri.lastPathSegment?.substringAfterLast('/') ?: "local_model.bin"
            val cat = runCatching { ModelCategory.valueOf(importCategoryName) }.getOrDefault(ModelCategory.LLM_CUSTOM)
            viewModel.importLocalModel(uri, guessName, cat, pendingCustomLlmName)
            pendingCustomLlmName = ""
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .recompositionDebugger("AILab"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Section 1: Engine priority and fallback profiles
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_svg_nav_models_filled),
                    contentDescription = "AI Lab",
                    tint = Color.Unspecified,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("AI Lab • Engines & LLMs", style = MaterialTheme.typography.titleLarge, color = theme.textPrimary)
                    Text(
                        "Choose an engine or Neural Maia overlay. Fusion α uses Maia 3 and its own Stockfish 18 Lite WASM; it never falls back to a Stockfish-only suggestion. Eval bars and game review can use Stockfish 19 Full.",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.textSecondary
                    )
                }
            }

            // Explain where the thread/hash defaults came from and let the user go
            // back to the device's own limits after tuning them.
            val budget = settings.engineBudget
            GlassCard(cornerRadius = 18.dp, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Device-tuned engine budget", style = MaterialTheme.typography.labelLarge, color = theme.textPrimary)
                        Text(
                            "Detected: ${budget.stockfishThreads} threads / ${budget.stockfishHashMb} MB for the local Stockfish, " +
                                "${budget.stockfishMoveTimeMs} ms per move. Defaults were set from this phone's RAM, heap and cores.",
                            style = MaterialTheme.typography.bodySmall, color = theme.textSecondary
                        )
                    }
                    androidx.compose.material3.TextButton(
                        onClick = { viewModel.resetEngineBudgetToDevice() },
                        modifier = Modifier.testTag("engine_budget_reset")
                    ) { Text("Re-detect") }
                }
            }

            FusionAlphaEngineCard(
                selected = settings.neuralMaiaRole == NeuralMaiaRole.FUSION,
                hasMaia3 = maiaSelection.isSelected && !maiaSelection.isLegacy,
                expanded = expandedProfileId == "fusion_alpha",
                options = settings.fusionAlpha,
                onToggleExpand = { expandedProfileId = if (expandedProfileId == "fusion_alpha") null else "fusion_alpha" },
                onSelect = { viewModel.setNeuralMaiaRole(if (it) NeuralMaiaRole.FUSION else NeuralMaiaRole.OVERLAY) },
                onUpdate = { viewModel.setFusionAlpha(it) },
                onClearHash = { viewModel.clearFusionHash() }
            )

            NeuralMaiaEngineCard(
                selection = maiaSelection,
                availability = maiaAvailability,
                statusLine = maiaStatusLine,
                role = settings.neuralMaiaRole,
                evalBarSource = settings.evalBarSource,
                expanded = expandedProfileId == "neural_maia",
                onToggleExpand = { expandedProfileId = if (expandedProfileId == "neural_maia") null else "neural_maia" },
                onSelectRole = { viewModel.setNeuralMaiaRole(it) },
                onSelectEvalBarSource = { viewModel.setEvalBarSource(it) },
                onSelectTarget = { viewModel.setNeuralMaiaPredictionTarget(it) },
                onSelectBundledLegacy = { viewModel.selectBundledLegacyMaia(it) },
                onDisable = { viewModel.disableNeuralMaia() },
                onRetry = { viewModel.retryNeuralMaia() },
                onOpenDoppelMaia = onOpenDoppelMaia
            )

            settings.engineProfiles.forEach { profile ->
                val isExpanded = expandedProfileId == profile.id
                EngineProfileCard(
                    profile = profile,
                    neuralMaiaActive = maiaSelection.isSelected,
                    neuralMaiaPrimary = maiaSelection.isSelected && settings.neuralMaiaRole == NeuralMaiaRole.PRIMARY,
                    expanded = isExpanded,
                    onToggleExpand = { expandedProfileId = if (isExpanded) null else profile.id },
                    onUpdate = { viewModel.updateEngineProfile(it) }
                )
            }

            // Section 2: On-Device AI Coach & Hybrid Gemini Routing
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                Icon(Icons.Filled.SmartToy, contentDescription = null, tint = theme.secondary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Chess Coach & Voice", style = MaterialTheme.typography.titleLarge, color = theme.textPrimary)
                    Text(
                        "Use an on-device GGUF model or configure a remote coach",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.textSecondary
                    )
                }
            }

            // Quick shortcut to PocketPal-style Advanced LLM Tuning Hub
            NeumorphicButton(
                onClick = onOpenAdvancedHub,
                isPrimary = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_advanced_llm_hub_button")
            ) {
                Icon(Icons.Filled.Tune, contentDescription = null, tint = theme.onAccent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Advanced LLM, Gemini & Voice Tuning",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = theme.onAccent
                )
            }

            // Active Voice Pipeline Banner (Pastel Periwinkle Bento Card)
            PastelBentoCard(
                tone = PastelCardTone.PERIWINKLE,
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusDotPill(
                        label = "Voice Pipeline",
                        dotColor = cs.secondary
                    )
                    Icon(
                        imageVector = Icons.Filled.RecordVoiceOver,
                        contentDescription = null,
                        tint = cs.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = voiceBackend,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = cs.onSurface
                )
            }

            // Universal Import Any LLM + Voice Import Row (2026 Tactile Pill Buttons)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Tactile2026Button(
                    text = "Import Any LLM",
                    onClick = { showImportAnyLlmSheet = true },
                    style = TactileButtonStyle.PRIMARY_VIOLET,
                    leadingIconRes = R.drawable.ic_svg_cpu_spark,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
                    modifier = Modifier
                        .weight(1.35f)
                        .testTag("import_llm_saf_button")
                )

                Tactile2026Button(
                    text = "Import Voice",
                    onClick = {
                        importCategoryName = ModelCategory.TTS_SHERPA.name
                        pendingCustomLlmName = ""
                        modelPicker.launch(arrayOf("*/*"))
                    },
                    style = TactileButtonStyle.CERAMIC_WHITE,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_onnx_saf_button")
                )
            }

            // Custom OpenAI-Compatible API Status Card (when configured)
            val llmCfg = settings.llmAdvanced
            if (llmCfg.customApiBaseUrl.isNotBlank() && llmCfg.customApiModelName.isNotBlank()) {
                GlassCard(
                    cornerRadius = 20.dp,
                    accentGlow = if (llmCfg.customApiEnabled) cs.primary else null,
                    contentPadding = PaddingValues(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Hub, contentDescription = null, tint = cs.primary, modifier = Modifier.size(22.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Custom API • ${llmCfg.customApiModelName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface
                            )
                            Text(
                                text = llmCfg.customApiBaseUrl,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        NeumorphicToggle(
                            checked = llmCfg.customApiEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.saveCustomLlmApi(
                                    enabled = enabled,
                                    baseUrl = llmCfg.customApiBaseUrl,
                                    modelName = llmCfg.customApiModelName,
                                    apiKey = llmCfg.customApiKey
                                )
                            }
                        )
                    }
                }
            }

            // Active Custom URL Download Progress Card (2026 Peach Bento + Segmented Tick Bar)
            customLlmDownload?.let { dl ->
                PastelBentoCard(
                    tone = PastelCardTone.PEACH,
                    cornerRadius = 24.dp,
                    contentPadding = PaddingValues(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusDotPill(
                            label = if (dl.isDownloading) "Downloading" else "Custom LLM",
                            dotColor = cs.primary
                        )
                        if (dl.isDownloading) {
                            NeumorphicButton(
                                onClick = { viewModel.cancelCustomLlmDownload() },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Cancel", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Text(
                        text = dl.modelId,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface
                    )
                    if (dl.isDownloading) {
                        SegmentedTickProgressBar(
                            progress = dl.progressFraction,
                            label = "${dl.downloadedBytes / (1024 * 1024)} MB / ${(dl.totalBytes / (1024 * 1024)).coerceAtLeast(1)} MB",
                            activeColor = cs.primary,
                            showDividerAbove = true
                        )
                    }
                    if (!dl.errorMessage.isNullOrBlank()) {
                        Text(
                            text = dl.errorMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.error
                        )
                    }
                }
            }

            // Imported & Custom Local LLMs List
            if (customLlms.isNotEmpty()) {
                Text(
                    text = "Imported Custom LLMs (${customLlms.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.primary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                customLlms.forEach { item ->
                    val isActive = settings.activeLfm3ModelPath == item.localPath && !settings.llmAdvanced.customApiEnabled
                    val sizeMb = (item.sizeBytes / (1024L * 1024L)).coerceAtLeast(1L)
                    GlassCard(
                        cornerRadius = 20.dp,
                        accentGlow = if (isActive) cs.primary else null,
                        contentPadding = PaddingValues(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.onSurface
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = cs.primaryContainer,
                                        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            text = item.formatTag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${item.fileName} • ~$sizeMb MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            if (ModelAssetManager.isSupportedLocalLlm(item.fileName)) {
                                NeumorphicPill(
                                    label = if (isActive) "Selected" else "Select file",
                                    selected = isActive,
                                    onClick = { viewModel.selectActiveLocalLlm(item.localPath, item.displayName) }
                                )
                            } else {
                                Text("Unsupported", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                            }
                            NeumorphicIconButton(
                                icon = Icons.Filled.Delete,
                                contentDescription = "Delete Custom LLM",
                                tint = cs.error,
                                size = 48.dp,
                                onClick = { viewModel.deleteCustomLlm(item.localPath) }
                            )
                        }
                    }
                }
            }

            // Frosted Glass Model Catalog Cards
            viewModel.modelManager.catalog.forEach { spec ->
                val dl = modelStates[spec.id]
                GlassCard(
                    cornerRadius = 22.dp,
                    accentGlow = if (dl?.isInstalled == true) theme.accentPrimary else null,
                    contentPadding = PaddingValues(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(spec.title, style = MaterialTheme.typography.titleSmall, color = theme.textPrimary)
                            Text(spec.subtitle, style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                            Text(
                                "${spec.category.label} • ~${spec.approxSizeMb} MB • ${spec.license}",
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.tertiary
                            )
                        }
                        if (dl?.isInstalled == true) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Installed",
                                tint = theme.accentBright,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    if (dl?.isDownloading == true) {
                        SegmentedTickProgressBar(
                            progress = dl.progressFraction,
                            label = "Downloading ${(dl.downloadedBytes / (1024 * 1024))} MB / ${(dl.totalBytes / (1024 * 1024)).coerceAtLeast(1)} MB",
                            activeColor = cs.primary,
                            showDividerAbove = true
                        )
                    }

                    if (!dl?.errorMessage.isNullOrBlank()) {
                        Text(
                            text = dl!!.errorMessage!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.danger
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            dl?.isDownloading == true -> {
                                NeumorphicButton(
                                    onClick = { viewModel.cancelModelDownload(spec.id) },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = null, tint = theme.textSecondary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Cancel", style = MaterialTheme.typography.labelMedium, color = theme.textPrimary)
                                }
                            }
                            dl?.isInstalled == true -> {
                                NeumorphicButton(
                                    onClick = { viewModel.deleteModel(spec.id) },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Icon(Icons.Filled.Delete, contentDescription = null, tint = theme.danger, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Remove", style = MaterialTheme.typography.labelMedium, color = theme.danger)
                                }
                            }
                            else -> {
                                NeumorphicButton(
                                    onClick = { viewModel.downloadModel(spec.id) },
                                    isPrimary = true,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    modifier = Modifier.testTag("download_model_${spec.id}")
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, tint = theme.onAccent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Download (~${spec.approxSizeMb} MB)", color = theme.onAccent, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.floatingDockBottomClearance(32.dp))
        }
    }

    if (showImportAnyLlmSheet) {
        ImportCustomLlmSheet(
            llmConfig = settings.llmAdvanced,
            onDismiss = { showImportAnyLlmSheet = false },
            onPickLocalFile = { customName ->
                importCategoryName = ModelCategory.LLM_CUSTOM.name
                pendingCustomLlmName = customName
                modelPicker.launch(arrayOf("*/*"))
            },
            onDownloadFromUrl = { name, url ->
                viewModel.downloadCustomLlmFromUrl(name, url)
            },
            onSaveCustomApi = { enabled, baseUrl, modelName, apiKey ->
                viewModel.saveCustomLlmApi(enabled, baseUrl, modelName, apiKey)
            },
            onTestCustomApi = { baseUrl, modelName, apiKey, onResult ->
                viewModel.testCustomLlmApi(baseUrl, modelName, apiKey, onResult)
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FusionAlphaEngineCard(
    selected: Boolean,
    hasMaia3: Boolean,
    expanded: Boolean,
    options: FusionAlphaOptions,
    onToggleExpand: () -> Unit,
    onSelect: (Boolean) -> Unit,
    onUpdate: (FusionAlphaOptions) -> Unit,
    onClearHash: () -> Unit
) {
    val theme = LocalAcasTheme.current
    GlassCard(cornerRadius = 22.dp, accentGlow = if (selected) theme.secondary else null,
        contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth().testTag("engine_card_fusion_alpha")) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.weight(1f).clickable(onClick = onToggleExpand)) {
                Text("Fusion α", style = MaterialTheme.typography.titleSmall, color = theme.textPrimary)
                Text(if (!hasMaia3) "Select a Maia 3 model in Neural Maia to enable suggestions"
                    else if (selected) "Active · Maia 3 + Stockfish 18 Lite WASM" else "Maia 3 + Stockfish 18 Lite WASM",
                    style = MaterialTheme.typography.labelSmall, color = theme.textSecondary)
            }
            NeumorphicToggle(checked = selected, onCheckedChange = onSelect,
                modifier = Modifier.testTag("fusion_alpha_toggle"))
            NeumorphicIconButton(icon = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = "Expand Fusion alpha options", tint = theme.textSecondary,
                size = 48.dp, onClick = onToggleExpand)
        }
        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(top = 10.dp)) {
                FusionAlphaSettings(options, onUpdate)
                OutlinedButton(onClick = onClearHash, modifier = Modifier.testTag("fusion_clear_hash")) {
                    Text("Clear Fusion hash")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NeuralMaiaEngineCard(
    selection: NeuralMaiaSelection,
    availability: MaiaAvailability,
    statusLine: String?,
    role: NeuralMaiaRole,
    evalBarSource: EvalBarSource,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onSelectRole: (NeuralMaiaRole) -> Unit,
    onSelectEvalBarSource: (EvalBarSource) -> Unit,
    onSelectTarget: (Boolean) -> Unit,
    onSelectBundledLegacy: (Int) -> Unit,
    onDisable: () -> Unit,
    onRetry: () -> Unit,
    onOpenDoppelMaia: () -> Unit
) {
    val theme = LocalAcasTheme.current
    val statusText = when {
        !selection.isSelected -> "Off · tap to pick a bundled network or open DoppelMaia"
        availability == MaiaAvailability.LOADING -> "${selection.label} · Loading…"
        availability == MaiaAvailability.FAILED -> "${selection.label} · Unavailable"
        else -> "${selection.label} · ${role.label} · Bar: ${evalBarSource.label}"
    }
    GlassCard(
        cornerRadius = 22.dp,
        accentGlow = if (selection.isSelected) theme.secondary else null,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("engine_card_neural_maia")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onToggleExpand),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Filled.Psychology,
                contentDescription = null,
                tint = if (selection.isSelected) theme.secondary else theme.textSecondary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Neural Maia (ONNX / Lc0)",
                    style = MaterialTheme.typography.titleSmall,
                    color = theme.textPrimary
                )
                Text(
                    statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (availability == MaiaAvailability.FAILED && selection.isSelected) theme.danger else theme.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            NeumorphicIconButton(
                icon = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = "Expand Neural Maia options",
                tint = theme.textSecondary,
                size = 48.dp,
                onClick = onToggleExpand
            )
        }

        if (selection.isSelected && !statusLine.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ailab_maia_retry")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "Retry Maia: $statusLine",
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        AnimatedVisibility(visible = expanded || selection.isSelected) {
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selection.isSelected) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Arrow role (standard chess)", style = MaterialTheme.typography.labelMedium, color = theme.textPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            NeuralMaiaRole.entries.forEach { option ->
                                FilterChip(
                                    selected = role == option,
                                    onClick = { onSelectRole(option) },
                                    label = { Text(option.label) },
                                    modifier = Modifier.testTag("maia_role_${option.name.lowercase()}")
                                )
                            }
                        }
                        Text(role.summary, style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Eval bar & move quality", style = MaterialTheme.typography.labelMedium, color = theme.textPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            EvalBarSource.entries.forEach { source ->
                                FilterChip(
                                    selected = evalBarSource == source,
                                    onClick = { onSelectEvalBarSource(source) },
                                    label = { Text(source.label) },
                                    modifier = Modifier.testTag("eval_bar_source_${source.name.lowercase()}")
                                )
                            }
                        }
                        Text(evalBarSource.summary, style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                    }

                    if (role == NeuralMaiaRole.OVERLAY) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Overlay arrow predicts", style = MaterialTheme.typography.labelMedium, color = theme.textPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterChip(
                                    selected = selection.predictsCurrent,
                                    onClick = { onSelectTarget(true) },
                                    label = { Text("Side to move") },
                                    modifier = Modifier.testTag("maia_target_current")
                                )
                                FilterChip(
                                    selected = !selection.predictsCurrent,
                                    onClick = { onSelectTarget(false) },
                                    label = { Text("Opponent reply") },
                                    modifier = Modifier.testTag("maia_target_reply")
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = expanded || !selection.isSelected) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Quick-pick bundled Original Maia (offline)",
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.textPrimary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            NeuralMaia.BUNDLED_LEGACY_RATINGS.forEach { rating ->
                                val id = "legacy-base-$rating"
                                FilterChip(
                                    selected = selection.modelId == id,
                                    onClick = { onSelectBundledLegacy(rating) },
                                    label = { Text("$rating") },
                                    modifier = Modifier.testTag("maia_quick_$rating")
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onOpenDoppelMaia,
                        modifier = Modifier.testTag("open_doppelmaia_button")
                    ) {
                        Text("Maia 3 / Train in DoppelMaia")
                    }
                    if (selection.isSelected) {
                        TextButton(
                            onClick = onDisable,
                            modifier = Modifier.testTag("disable_neural_maia_button")
                        ) {
                            Text("Disable", color = theme.danger)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EngineProfileCard(
    profile: EngineProfile,
    neuralMaiaActive: Boolean = false,
    neuralMaiaPrimary: Boolean = false,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onUpdate: (EngineProfile) -> Unit
) {
    val theme = LocalAcasTheme.current
    var customKey by remember { mutableStateOf("") }
    var customVal by remember { mutableStateOf("") }
    val pausedNote = when {
        profile.kind == EngineKind.MAIA_HUMAN && neuralMaiaActive ->
            " · Paused while Neural Maia is active"
        profile.kind != EngineKind.MAIA_HUMAN && profile.enabled && neuralMaiaPrimary ->
            " · Standby (Maia Primary on standard chess)"
        else -> ""
    }

    GlassCard(
        cornerRadius = 22.dp,
        accentGlow = if (profile.enabled && pausedNote.isEmpty()) theme.accentPrimary else null,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onToggleExpand),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(profile.name, style = MaterialTheme.typography.titleSmall, color = theme.textPrimary)
                Text(
                    "${profile.kind.displayName} • MultiPV ${profile.multiPv} • " +
                        (if (profile.depth <= 0) "Depth uncapped (time-limited)" else "Depth ${profile.depth}") +
                        pausedNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.textSecondary
                )
            }
            NeumorphicToggle(
                checked = profile.enabled,
                onCheckedChange = { onUpdate(profile.copy(enabled = it)) },
                modifier = Modifier.testTag("engine_switch_${profile.id}")
            )
            NeumorphicIconButton(
                icon = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = "Expand UCI Options",
                tint = theme.textSecondary,
                size = 48.dp,
                onClick = onToggleExpand
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    when (profile.kind) {
                        EngineKind.MAIA_HUMAN -> "This switch enables the heuristic prediction overlay; tune its style in DoppelMaia."
                        EngineKind.LICHESS_CLOUD -> "Cloud cache uses MultiPV only; other search options do not control the cache."
                        EngineKind.NATIVE_STOCKFISH_UCI -> "Choose one local Stockfish engine at a time. Lite uses a smaller, weaker neural network; Full uses more memory. Standard chess and Chess960 only. External and cloud sources still take priority."
                        EngineKind.EXTERNAL_WS -> "The external server receives these UCI options."
                        else -> "Kotlin search uses depth (up to 16), time (up to 6 seconds), MultiPV and strength controls; threads, hash and custom UCI options are not used."
                    }, style = MaterialTheme.typography.bodySmall, color = theme.textSecondary
                )
                if (profile.kind == EngineKind.NATIVE_STOCKFISH_UCI) {
                    androidx.compose.material3.TextButton(onClick = {
                        onUpdate(profile.copy(enabled = true, depth = 30, skillLevel = 20,
                            limitStrength = false, multiPv = 1, moveTimeMs = 15_000,
                            threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)))
                    }, modifier = Modifier.testTag("engine_strong_analysis_preset")) {
                        Text("Strong analysis preset")
                    }
                    Text("Requests depth 30 and up to 15 seconds per position, one line, full strength. " +
                        "Depth reached depends on the device; this uses more battery and may feel slower. " +
                        "Enabled external or cloud sources still take priority.",
                        style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                }
                if (profile.kind == EngineKind.LICHESS_CLOUD) {
                    Text(
                        "Optional: sends positions to https://lichess.org/api/cloud-eval. Cached standard positions only; misses use local search.",
                        style = MaterialTheme.typography.bodySmall, color = theme.textSecondary
                    )
                }
                if (profile.kind == EngineKind.EXTERNAL_WS) {
                    Text(
                        "Connects to raw UCI-over-WebSocket or JSON-wrapped UCI ({\"type\":\"uci\",\"data\":\"...\"}) servers. Incoming JSON envelopes are always unwrapped. Not a full upstream A.C.A.S. desktop RPC client. Use wss:// for remote connections.",
                        style = MaterialTheme.typography.bodySmall, color = theme.textSecondary
                    )
                    GlassTextField(
                        value = profile.wsUrl,
                        onValueChange = { onUpdate(profile.copy(wsUrl = it)) },
                        placeholder = "wss://your-uci-server.example/engine",
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Outbound Wire Format",
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.textPrimary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            UciWsWireFormat.entries.forEach { fmt ->
                                FilterChip(
                                    selected = profile.wsWireFormat == fmt,
                                    onClick = { onUpdate(profile.copy(wsWireFormat = fmt)) },
                                    label = { Text(fmt.label) },
                                    modifier = Modifier.testTag("engine_ws_format_${profile.id}_${fmt.id}")
                                )
                            }
                        }
                    }
                }

                if (profile.kind != EngineKind.MAIA_HUMAN) {
                NeumorphicSliderRow(
                    label = "MultiPV Lines",
                    valueText = "${profile.multiPv}",
                    value = profile.multiPv.toFloat(),
                    range = 1f..5f,
                    steps = 3,
                    onValueChange = { onUpdate(profile.copy(multiPv = it.roundToInt())) }
                )
                }
                if (profile.kind != EngineKind.MAIA_HUMAN && profile.kind != EngineKind.LICHESS_CLOUD) {
                if (profile.kind == EngineKind.NATIVE_STOCKFISH_UCI || profile.kind == EngineKind.EXTERNAL_WS) {
                    Row(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("No depth cap (time limit still applies)", style = MaterialTheme.typography.labelMedium,
                            color = theme.textPrimary, modifier = Modifier.weight(1f))
                        NeumorphicToggle(checked = profile.depth <= 0,
                            onCheckedChange = { onUpdate(profile.copy(depth = if (it) 0 else 30)) },
                            modifier = Modifier.testTag("engine_uncapped_depth_${profile.id}"))
                    }
                }
                if (profile.depth > 0 || (profile.kind != EngineKind.NATIVE_STOCKFISH_UCI && profile.kind != EngineKind.EXTERNAL_WS)) {
                    NeumorphicSliderRow(
                        label = "Search Depth",
                        valueText = "${profile.depth}",
                        value = profile.depth.coerceIn(1, if (profile.kind == EngineKind.FAIRY_VARIANT || profile.kind == EngineKind.WASM_FALLBACK) 16 else 128).toFloat(),
                        range = if (profile.kind == EngineKind.FAIRY_VARIANT || profile.kind == EngineKind.WASM_FALLBACK) 1f..16f else 1f..128f,
                        steps = if (profile.kind == EngineKind.FAIRY_VARIANT || profile.kind == EngineKind.WASM_FALLBACK) 14 else 126,
                        onValueChange = { onUpdate(profile.copy(depth = it.roundToInt())) }
                    )
                }
                NeumorphicSliderRow(
                    label = "Skill Level",
                    valueText = "${profile.skillLevel}",
                    value = profile.skillLevel.toFloat(),
                    range = 0f..20f,
                    steps = 19,
                    onValueChange = { onUpdate(profile.copy(skillLevel = it.roundToInt())) }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("UCI_LimitStrength", style = MaterialTheme.typography.labelMedium, color = theme.textPrimary)
                    NeumorphicToggle(
                        checked = profile.limitStrength,
                        onCheckedChange = { onUpdate(profile.copy(limitStrength = it)) }
                    )
                }
                if (profile.limitStrength) {
                    val minElo = if (profile.kind == EngineKind.NATIVE_STOCKFISH_UCI) 1320 else 800
                    val maxElo = if (profile.kind == EngineKind.NATIVE_STOCKFISH_UCI) 3190 else 3200
                    val effectiveElo = profile.uciElo.coerceIn(minElo, maxElo)
                    NeumorphicSliderRow(
                        label = "UCI_Elo",
                        valueText = "$effectiveElo ELO",
                        value = effectiveElo.toFloat(),
                        range = minElo.toFloat()..maxElo.toFloat(),
                        steps = 0,
                        onValueChange = { onUpdate(profile.copy(uciElo = it.roundToInt().coerceIn(minElo, maxElo))) }
                    )
                }
                if (profile.kind == EngineKind.NATIVE_STOCKFISH_UCI || profile.kind == EngineKind.EXTERNAL_WS) {
                NeumorphicSliderRow(
                    label = "Threads",
                    valueText = "${profile.threads}",
                    value = profile.threads.toFloat(),
                    range = 1f..8f,
                    steps = 6,
                    onValueChange = { onUpdate(profile.copy(threads = it.roundToInt())) }
                )
                NeumorphicSliderRow(
                    label = "Hash (MB)",
                    valueText = "${profile.hashMb} MB",
                    value = profile.hashMb.toFloat(),
                    range = 16f..512f,
                    steps = 30,
                    onValueChange = {
                        val snapped = ((it / 16f).roundToInt() * 16).coerceIn(16, 512)
                        onUpdate(profile.copy(hashMb = snapped))
                    }
                )
                }
                NeumorphicSliderRow(
                    label = if (profile.kind == EngineKind.NATIVE_STOCKFISH_UCI || profile.kind == EngineKind.EXTERNAL_WS) "Max Move Time (ms; 0 = no cap)" else "Move Time (ms)",
                    valueText = "${profile.moveTimeMs} ms",
                    value = profile.moveTimeMs.toFloat().coerceAtLeast(if (profile.kind == EngineKind.NATIVE_STOCKFISH_UCI || profile.kind == EngineKind.EXTERNAL_WS) 0f else 150f),
                    range = if (profile.kind == EngineKind.NATIVE_STOCKFISH_UCI || profile.kind == EngineKind.EXTERNAL_WS) 0f..15000f else if (profile.kind == EngineKind.FAIRY_VARIANT || profile.kind == EngineKind.WASM_FALLBACK) 150f..6000f else 150f..15000f,
                    steps = 0,
                    onValueChange = {
                        val uci = profile.kind == EngineKind.NATIVE_STOCKFISH_UCI || profile.kind == EngineKind.EXTERNAL_WS
                        val increment = if (uci) 25f else 100f
                        val snapped = ((it / increment).roundToInt() * increment).roundToInt().coerceIn(if (uci) 0 else 150,
                            if (profile.kind == EngineKind.FAIRY_VARIANT || profile.kind == EngineKind.WASM_FALLBACK) 6000 else 15000)
                        onUpdate(profile.copy(moveTimeMs = snapped))
                    }
                )

                if (profile.kind == EngineKind.NATIVE_STOCKFISH_UCI || profile.kind == EngineKind.EXTERNAL_WS) {
                    var customMs by remember(profile.id) { mutableStateOf(profile.moveTimeMs.toString()) }
                    OutlinedTextField(value = customMs, onValueChange = { text ->
                        if (text.length <= 5 && text.all(Char::isDigit)) {
                            customMs = text
                            text.toIntOrNull()?.takeIf { it in 0..15000 }?.let { onUpdate(profile.copy(moveTimeMs = it)) }
                        }
                    }, label = { Text("Exact max time in ms (0 = no cap)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(0, 25, 50, 100, 300).forEach { ms ->
                            FilterChip(selected = profile.moveTimeMs == ms,
                                onClick = { customMs = ms.toString(); onUpdate(profile.copy(moveTimeMs = ms)) },
                                label = { Text(if (ms == 0) "No time cap" else "$ms ms") })
                        }
                    }
                }
                if (profile.kind == EngineKind.NATIVE_STOCKFISH_UCI || profile.kind == EngineKind.EXTERNAL_WS) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Search Node Cap (go nodes N)",
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.textPrimary
                        )
                        var customNodes by remember(profile.id) { mutableStateOf(profile.searchNodes.toString()) }
                        OutlinedTextField(value = customNodes, onValueChange = { text ->
                            if (text.length <= 8 && text.all(Char::isDigit)) {
                                customNodes = text
                                text.toLongOrNull()?.takeIf { it in 0L..50_000_000L }?.let { onUpdate(profile.copy(searchNodes = it)) }
                            }
                        }, label = { Text("Exact nodes (0 = depth)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(0L to "Auto", 50_000L to "50k", 250_000L to "250k", 1_000_000L to "1M", 5_000_000L to "5M").forEach { (n, lbl) ->
                                FilterChip(
                                    selected = profile.searchNodes == n,
                                    onClick = { customNodes = n.toString(); onUpdate(profile.copy(searchNodes = n)) },
                                    label = { Text(lbl) },
                                    modifier = Modifier.testTag("engine_nodes_${profile.id}_$lbl")
                                )
                            }
                        }
                    }
                }
                }
                if (profile.kind == EngineKind.EXTERNAL_WS || profile.kind == EngineKind.NATIVE_STOCKFISH_UCI) {
                // Custom UCI Options (Stockfish 19 + External WS; validated against control chars / unsafe keys)
                Text("Custom UCI Options (setoption)", style = MaterialTheme.typography.labelMedium, color = theme.secondary)
                Text("Threads, Hash, MultiPV, strength and variant are controlled above, not by custom options.", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                profile.customUciOptions.forEach { (k, v) ->
                    NeumorphicWell(
                        cornerRadius = 12.dp,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "setoption name $k value $v",
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            NeumorphicIconButton(
                                icon = Icons.Filled.Close,
                                contentDescription = "Remove UCI Option",
                                tint = theme.textSecondary,
                                size = 48.dp,
                                onClick = {
                                    val updated = profile.customUciOptions.toMutableMap().apply { remove(k) }
                                    onUpdate(profile.copy(customUciOptions = updated))
                                }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassTextField(
                        value = customKey,
                        onValueChange = { customKey = it },
                        placeholder = "Option name",
                        modifier = Modifier.weight(1f)
                    )
                    GlassTextField(
                        value = customVal,
                        onValueChange = { customVal = it },
                        placeholder = "Value",
                        modifier = Modifier.weight(0.7f)
                    )
                    NeumorphicIconButton(
                        icon = Icons.Filled.Add,
                        contentDescription = "Add Custom UCI Option",
                        active = true,
                        activeAccent = theme.accentPrimary,
                        size = 48.dp,
                        onClick = {
                            val sanitized = com.example.chess.UciSearchSettings.sanitizeCustomOption(customKey, customVal)
                            if (sanitized != null) {
                                val updated = profile.customUciOptions + sanitized
                                onUpdate(profile.copy(customUciOptions = updated))
                                customKey = ""
                                customVal = ""
                            }
                        }
                    )
                }
                }
            }
        }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FusionAlphaSettings(options: FusionAlphaOptions, onUpdate: (FusionAlphaOptions) -> Unit) {
    val theme = LocalAcasTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Fusion α settings", style = MaterialTheme.typography.titleSmall, color = theme.textPrimary)
        Text("Requires Maia 3 and Stockfish 18 Lite WASM. If no evaluated move passes the quality gate, Fusion ranks the plausible Maia policy with personality; no policy means no Fusion suggestion. Elo above 2600 is uncalibrated.",
            style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
        Text("Personality", style = MaterialTheme.typography.labelMedium, color = theme.textPrimary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FusionAlphaOptions.PERSONALITY_NAMES.forEach { name ->
                FilterChip(selected = options.personality == name,
                    onClick = { onUpdate(options.copy(personality = name)) }, label = { Text(name) })
            }
        }
        NeumorphicSliderRow(label = "Stockfish weight", valueText = options.stockfishWeight.toString(),
            value = options.stockfishWeight.toFloat(), range = 0f..95f,
            onValueChange = { onUpdate(options.copy(stockfishWeight = it.roundToInt())) })
        NeumorphicSliderRow(label = "Self Elo", valueText = options.uciElo.toString(),
            value = options.uciElo.toFloat(), range = 600f..3200f,
            onValueChange = { onUpdate(options.copy(uciElo = it.roundToInt())) })
        NeumorphicSliderRow(label = "Opponent Elo", valueText = options.enemyElo.toString(),
            value = options.enemyElo.toFloat(), range = 600f..3200f,
            onValueChange = { onUpdate(options.copy(enemyElo = it.roundToInt())) })
        NeumorphicSliderRow(label = "Output lines", valueText = options.multiPv.toString(),
            value = options.multiPv.toFloat(), range = 1f..256f,
            onValueChange = { onUpdate(options.copy(multiPv = it.roundToInt())) })
        NeumorphicSliderRow(label = "Candidate moves", valueText = options.candidateMoves.toString(),
            value = options.candidateMoves.toFloat(), range = 1f..256f,
            onValueChange = { onUpdate(options.copy(candidateMoves = it.roundToInt())) })
        NeumorphicSliderRow(label = "Maia temperature %", valueText = options.maiaTemperature.toString(),
            value = options.maiaTemperature.toFloat(), range = 25f..300f,
            onValueChange = { onUpdate(options.copy(maiaTemperature = it.roundToInt())) })
        NeumorphicSliderRow(label = "Personality strength %", valueText = options.personalityStrength.toString(),
            value = options.personalityStrength.toFloat(), range = 0f..200f,
            onValueChange = { onUpdate(options.copy(personalityStrength = it.roundToInt())) })
        NeumorphicSliderRow(label = "Human plausibility %", valueText = options.humanPlausibility.toString(),
            value = options.humanPlausibility.toFloat(), range = 1f..100f,
            onValueChange = { onUpdate(options.copy(humanPlausibility = it.roundToInt())) })
        NeumorphicSliderRow(label = "Score window (cp)", valueText = options.scoreWindow.toString(),
            value = options.scoreWindow.toFloat(), range = 10f..1000f,
            onValueChange = { onUpdate(options.copy(scoreWindow = it.roundToInt())) })
        NeumorphicSliderRow(label = "Maximum centipawn loss", valueText = options.maxCentipawnLoss.toString(),
            value = options.maxCentipawnLoss.toFloat(), range = 0f..1000f,
            onValueChange = { onUpdate(options.copy(maxCentipawnLoss = it.roundToInt())) })
        NeumorphicSliderRow(label = "Randomness %", valueText = options.randomness.toString(),
            value = options.randomness.toFloat(), range = 0f..100f,
            onValueChange = { onUpdate(options.copy(randomness = it.roundToInt())) })
        NeumorphicSliderRow(label = "Top P %", valueText = options.topP.toString(),
            value = options.topP.toFloat(), range = 1f..100f,
            onValueChange = { onUpdate(options.copy(topP = it.roundToInt())) })
        NeumorphicSliderRow(label = "Personal variation %", valueText = options.personalVariation.toString(),
            value = options.personalVariation.toFloat(), range = 0f..100f,
            onValueChange = { onUpdate(options.copy(personalVariation = it.roundToInt())) })
        NeumorphicSliderRow(label = "Maia wait (ms)", valueText = options.maiaWaitMs.toString(),
            value = options.maiaWaitMs.toFloat(), range = 1000f..30000f,
            onValueChange = { onUpdate(options.copy(maiaWaitMs = it.roundToInt())) })
        NeumorphicSliderRow(label = "Hash (MB)", valueText = options.hashMb.toString(),
            value = options.hashMb.toFloat(), range = 1f..512f,
            onValueChange = { onUpdate(options.copy(hashMb = it.roundToInt())) })
        NeumorphicSliderRow(label = "Move overhead (ms)", valueText = options.moveOverheadMs.toString(),
            value = options.moveOverheadMs.toFloat(), range = 0f..5000f,
            onValueChange = { onUpdate(options.copy(moveOverheadMs = it.roundToInt())) })
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Show WDL", style = MaterialTheme.typography.labelMedium, color = theme.textPrimary)
            NeumorphicToggle(checked = options.showWdl,
                onCheckedChange = { onUpdate(options.copy(showWdl = it)) })
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Tactical safety", style = MaterialTheme.typography.labelMedium, color = theme.textPrimary)
            NeumorphicToggle(checked = options.tacticalSafety,
                onCheckedChange = { onUpdate(options.copy(tacticalSafety = it)) })
        }
        var seedText by remember(options.randomSeed) { mutableStateOf(options.randomSeed.toString()) }
        OutlinedTextField(value = seedText, onValueChange = { value ->
            if (value.length <= 10 && value.all { it.isDigit() }) {
                seedText = value
                value.toLongOrNull()?.takeIf { it <= Int.MAX_VALUE }?.let {
                    onUpdate(options.copy(randomSeed = it.toInt()))
                }
            }
        }, label = { Text("Random seed (0 = device identity)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("fusion_random_seed"))
    }
}
