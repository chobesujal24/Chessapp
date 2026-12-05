package com.example.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.LlmAdvancedConfig
import com.example.ui.components.GlassTextField
import com.example.ui.components.NeumorphicPill

private data class OpenLlmUrlPreset(
    val label: String,
    val displayName: String,
    val url: String
)

private val OPEN_LLM_URL_PRESETS = listOf(
    OpenLlmUrlPreset(
        label = "Qwen2.5 1.5B",
        displayName = "Qwen2.5-1.5B-Instruct-Q4_K_M",
        url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf"
    ),
    OpenLlmUrlPreset(
        label = "SmolLM2 1.7B",
        displayName = "SmolLM2-1.7B-Instruct-Q4_K_M",
        url = "https://huggingface.co/bartowski/SmolLM2-1.7B-Instruct-GGUF/resolve/main/SmolLM2-1.7B-Instruct-Q4_K_M.gguf"
    ),
    OpenLlmUrlPreset(
        label = "Gemma 3 1B",
        displayName = "Gemma-3-1B-IT-Q4_K_M",
        url = "https://huggingface.co/bartowski/google_gemma-3-1b-it-GGUF/resolve/main/google_gemma-3-1b-it-Q4_K_M.gguf"
    ),
    OpenLlmUrlPreset(
        label = "Llama 3.2 1B",
        displayName = "Llama-3.2-1B-Instruct-Q4_K_M",
        url = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf"
    )
)

private data class OpenAiApiPreset(
    val label: String,
    val baseUrl: String,
    val defaultModel: String
)

private val OPENAI_API_PRESETS = listOf(
    OpenAiApiPreset("Ollama (Local)", "http://127.0.0.1:11434/v1", "qwen2.5:3b"),
    OpenAiApiPreset("LM Studio", "http://127.0.0.1:1234/v1", "local-model"),
    OpenAiApiPreset("OpenRouter", "https://openrouter.ai/api/v1", "deepseek/deepseek-chat"),
    OpenAiApiPreset("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
    OpenAiApiPreset("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile")
)

/**
 * Universal "Import Any LLM" Material 3 Expressive bottom sheet supporting:
 * 1. Local file import (any format: .gguf, .litertlm, .task, .bin, .onnx, .tflite, .pte, etc.)
 * 2. Direct HuggingFace / HTTP(S) model weight URL download
 * 3. Any OpenAI-compatible external or local API server (Ollama, LM Studio, OpenRouter, DeepSeek, Groq, vLLM)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportCustomLlmSheet(
    llmConfig: LlmAdvancedConfig,
    onDismiss: () -> Unit,
    onPickLocalFile: (customDisplayName: String) -> Unit,
    onDownloadFromUrl: (displayName: String, url: String) -> Unit,
    onSaveCustomApi: (enabled: Boolean, baseUrl: String, modelName: String, apiKey: String) -> Unit,
    onTestCustomApi: (baseUrl: String, modelName: String, apiKey: String, onResult: (Boolean, String) -> Unit) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Local File, 1 = Direct URL, 2 = Custom API

    var localDisplayName by remember { mutableStateOf("") }
    var urlDisplayName by remember { mutableStateOf("") }
    var modelUrl by remember { mutableStateOf("") }

    var apiEnabled by remember(llmConfig) { mutableStateOf(llmConfig.customApiEnabled) }
    var apiBaseUrl by remember(llmConfig) { mutableStateOf(llmConfig.customApiBaseUrl) }
    var apiModelName by remember(llmConfig) { mutableStateOf(llmConfig.customApiModelName) }
    var apiKey by remember(llmConfig) { mutableStateOf(llmConfig.customApiKey) }
    var isTestingApi by remember { mutableStateOf(false) }
    var apiTestStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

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
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.primaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.SmartToy,
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Import Any LLM",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface
                    )
                    Text(
                        text = "Add any local weights (.gguf, .litertlm, .task, .onnx, .bin) or OpenAI-compatible API",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }

            // 3 Source Mode Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NeumorphicPill(
                    label = "Local File",
                    selected = activeTab == 0,
                    leadingIcon = Icons.Filled.FolderOpen,
                    onClick = { activeTab = 0 },
                    modifier = Modifier.testTag("import_llm_tab_file")
                )
                NeumorphicPill(
                    label = "Direct URL",
                    selected = activeTab == 1,
                    leadingIcon = Icons.Filled.CloudDownload,
                    onClick = { activeTab = 1 },
                    modifier = Modifier.testTag("import_llm_tab_url")
                )
                NeumorphicPill(
                    label = "Custom API",
                    selected = activeTab == 2,
                    leadingIcon = Icons.Filled.Hub,
                    onClick = { activeTab = 2 },
                    modifier = Modifier.testTag("import_llm_tab_api")
                )
            }

            when (activeTab) {
                0 -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cs.surfaceContainer,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Supported Offline Formats",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface
                            )
                            Text(
                                text = "GGUF (llama.cpp), LiteRT-LM (.litertlm), MediaPipe (.task), ONNX (.onnx), TFLite (.tflite), ExecuTorch (.pte), MLC, or any raw weights file (.bin).",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }

                    GlassTextField(
                        value = localDisplayName,
                        onValueChange = { localDisplayName = it },
                        placeholder = "Optional custom model name (auto-detected if blank)",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_llm_file_name_input")
                    )

                    Button(
                        onClick = {
                            onDismiss()
                            onPickLocalFile(localDisplayName.trim())
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("import_llm_pick_file_button")
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Browse Device Storage & Import", fontWeight = FontWeight.Bold)
                    }
                }

                1 -> {
                    Text(
                        text = "Quick Open-Weights Presets",
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OPEN_LLM_URL_PRESETS.forEach { preset ->
                            NeumorphicPill(
                                label = preset.label,
                                selected = modelUrl == preset.url,
                                onClick = {
                                    urlDisplayName = preset.displayName
                                    modelUrl = preset.url
                                }
                            )
                        }
                    }

                    GlassTextField(
                        value = urlDisplayName,
                        onValueChange = { urlDisplayName = it },
                        placeholder = "Model display name (e.g. Qwen2.5-1.5B-Q4)",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_llm_url_name_input")
                    )

                    GlassTextField(
                        value = modelUrl,
                        onValueChange = { modelUrl = it },
                        placeholder = "https://huggingface.co/.../model.gguf",
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_llm_url_input")
                    )

                    Button(
                        onClick = {
                            onDownloadFromUrl(urlDisplayName.trim(), modelUrl.trim())
                            onDismiss()
                        },
                        enabled = modelUrl.trim().startsWith("http://") || modelUrl.trim().startsWith("https://"),
                        shape = CircleShape,
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("import_llm_start_url_download")
                    ) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Download & Register Model", fontWeight = FontWeight.Bold)
                    }
                }

                2 -> {
                    Text(
                        text = "Server Presets (OpenAI-Compatible)",
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OPENAI_API_PRESETS.forEach { preset ->
                            NeumorphicPill(
                                label = preset.label,
                                selected = apiBaseUrl.trim().equals(preset.baseUrl, ignoreCase = true),
                                onClick = {
                                    apiBaseUrl = preset.baseUrl
                                    if (apiModelName.isBlank()) apiModelName = preset.defaultModel
                                    apiEnabled = true
                                }
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cs.surfaceContainer,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Use Custom LLM API for Coach",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface
                                )
                                Text(
                                    text = "Routes coach alerts & chat to your server first",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = apiEnabled,
                                onCheckedChange = { apiEnabled = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = cs.onPrimary,
                                    checkedTrackColor = cs.primary
                                ),
                                modifier = Modifier.testTag("custom_api_enabled_switch")
                            )
                        }
                    }

                    GlassTextField(
                        value = apiBaseUrl,
                        onValueChange = { apiBaseUrl = it },
                        placeholder = "Base URL (e.g. http://127.0.0.1:11434/v1)",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_api_base_url_input")
                    )

                    GlassTextField(
                        value = apiModelName,
                        onValueChange = { apiModelName = it },
                        placeholder = "Model ID (e.g. qwen2.5:3b, deepseek-chat, llama-3.3-70b)",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_api_model_input")
                    )

                    GlassTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        placeholder = "Optional API Key (leave blank for local Ollama / LM Studio)",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_api_key_input")
                    )

                    apiTestStatus?.let { (ok, msg) ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (ok) cs.primaryContainer else cs.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (ok) cs.onPrimaryContainer else cs.onErrorContainer,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                isTestingApi = true
                                apiTestStatus = null
                                onTestCustomApi(apiBaseUrl.trim(), apiModelName.trim(), apiKey.trim()) { ok, msg ->
                                    isTestingApi = false
                                    apiTestStatus = ok to msg
                                }
                            },
                            enabled = !isTestingApi && apiBaseUrl.isNotBlank() && apiModelName.isNotBlank(),
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("custom_api_test_button")
                        ) {
                            if (isTestingApi) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("Test")
                        }

                        Button(
                            onClick = {
                                onSaveCustomApi(apiEnabled, apiBaseUrl.trim(), apiModelName.trim(), apiKey.trim())
                                onDismiss()
                            },
                            enabled = !apiEnabled || (apiBaseUrl.isNotBlank() && apiModelName.isNotBlank()),
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1.4f)
                                .heightIn(min = 48.dp)
                                .testTag("custom_api_save_button")
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Endpoint", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
