package com.example.coach

import com.example.chess.CoachPayload
import com.example.data.LlmAdvancedConfig
import com.example.net.SharedHttpClients
import com.example.net.readUtf8Limited
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * OpenAI-compatible HTTP client supporting any user-configured local or remote LLM server
 * (Ollama, LM Studio, vLLM, OpenRouter, DeepSeek, Groq, Together, OpenAI, etc.).
 */
class CustomLlmEndpointClient {
    companion object {
        private const val MAX_RESPONSE_BYTES = 2L * 1024 * 1024 // 2 MB
        private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?])\\s+")
    }

    private val client = SharedHttpClients.base.newBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.endsWith("/chat/completions")) {
            trimmed.removeSuffix("/chat/completions")
        } else {
            trimmed
        }
    }

    suspend fun testConnection(
        baseUrl: String,
        modelName: String,
        apiKey: String
    ): Result<String> = withContext(Dispatchers.IO) {
        cancellableResult {
            val base = normalizeBaseUrl(baseUrl)
            customLlmBaseUrlProblem(base)?.let { throw IllegalArgumentException(it) }
            require(modelName.isNotBlank()) { "Enter a model name (e.g. qwen2.5:3b or deepseek-chat)" }

            val payload = JSONObject().apply {
                put("model", modelName.trim())
                put("max_tokens", 16)
                put("temperature", 0.2)
                put(
                    "messages",
                    JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "user")
                            put("content", "Reply with OK.")
                        })
                    }
                )
            }
            val reqBuilder = Request.Builder()
                .url("$base/chat/completions")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .header("Accept", "application/json")
            if (apiKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
            }
            val (code, bodyStr) = executeRequest(reqBuilder.build())
            if (code !in 200..299) throw IllegalStateException("HTTP $code: ${bodyStr.take(120)}")
            val content = extractChoiceText(bodyStr)
            if (content.isBlank()) "Connected to $modelName (HTTP $code)"
            else "Connected to $modelName: \"${content.take(48)}\""

        }
    }

    fun streamTacticalAlert(
        payload: CoachPayload,
        persona: NpcPersona,
        detailLevel: CoachDetailLevel,
        llmConfig: LlmAdvancedConfig
    ): Flow<CoachStreamChunk> = flow {
        val systemPrompt = buildString {
            append(persona.systemPrompt)
            if (llmConfig.customSystemPrompt.isNotBlank()) {
                append(' ').append(llmConfig.customSystemPrompt.trim())
            }
            append(" Respond concisely in plain text without markdown.")
        }
        val maxSentences = when (detailLevel) {
            CoachDetailLevel.CONCISE -> 1
            CoachDetailLevel.BALANCED -> 2
            CoachDetailLevel.DETAILED -> 3
        }
        val userPrompt = buildString {
            append("Explain this chess position in up to $maxSentences clear sentences. ")
            append("Best move: ${payload.bestMoveSan} (${payload.bestMoveSpoken}). ")
            append("Move quality: ${payload.moveQuality}. ")
            append("Eval before/after cp: ${payload.evalBeforeCp} -> ${payload.evalAfterCp}. ")
            if (payload.opponentThreat.isNotBlank()) append("Threat: ${payload.opponentThreat}. ")
            if (payload.pvLineSpoken.isNotEmpty()) {
                append("Main line: ${payload.pvLineSpoken.take(4).joinToString(", ")}.")
            }
        }
        val text = callChatCompletion(
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            llmConfig = llmConfig
        )
        val sentences = text.split(SENTENCE_SPLIT_REGEX)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .ifEmpty { listOf(text) }
        val runtimeLabel = "Custom LLM (${llmConfig.customApiModelName.trim().ifBlank { "API" }})"
        val acc = StringBuilder()
        sentences.forEachIndexed { idx, sentence ->
            if (acc.isNotEmpty()) acc.append(' ')
            acc.append(sentence)
            emit(
                CoachStreamChunk(
                    sentence = sentence,
                    fullTextSoFar = acc.toString(),
                    runtimeSource = runtimeLabel,
                    isFinal = idx == sentences.lastIndex
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    suspend fun answerUserQuestion(
        question: String,
        payload: CoachPayload?,
        persona: NpcPersona,
        detailLevel: CoachDetailLevel,
        llmConfig: LlmAdvancedConfig
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        cancellableResult {
            val systemPrompt = buildString {
                append(persona.systemPrompt)
                if (llmConfig.customSystemPrompt.isNotBlank()) {
                    append(' ').append(llmConfig.customSystemPrompt.trim())
                }
                append(" Keep answers practical, chess-accurate, and free of raw markdown.")
            }
            val contextStr = if (payload != null) {
                "Position context — Best move: ${payload.bestMoveSan}, Quality: ${payload.moveQuality}, " +
                    "Eval: ${payload.evalAfterCp} cp, Threat: ${payload.opponentThreat.ifBlank { "none" }}, " +
                    "PV: ${payload.pvLineSpoken.take(4).joinToString(", ")}. "
            } else ""
            val detailHint = when (detailLevel) {
                CoachDetailLevel.CONCISE -> "Answer in 1–2 short sentences."
                CoachDetailLevel.BALANCED -> "Answer in 2–3 clear sentences."
                CoachDetailLevel.DETAILED -> "Give a thorough 3–4 sentence tactical explanation."
            }
            val text = callChatCompletion(
                systemPrompt = systemPrompt,
                userPrompt = "$contextStr$detailHint User question: $question",
                llmConfig = llmConfig
            )
            val label = "Custom LLM (${llmConfig.customApiModelName.trim().ifBlank { "API" }})"
            text to label
        }
    }

    private suspend fun callChatCompletion(
        systemPrompt: String,
        userPrompt: String,
        llmConfig: LlmAdvancedConfig
    ): String {
        val base = normalizeBaseUrl(llmConfig.customApiBaseUrl)
        val model = llmConfig.customApiModelName.trim()
        customLlmBaseUrlProblem(base)?.let { throw IllegalArgumentException(it) }
        require(model.isNotBlank()) { "Missing custom LLM model name" }

        val body = JSONObject().apply {
            put("model", model)
            put("temperature", llmConfig.temperature.toDouble().coerceIn(0.0, 1.5))
            put("top_p", llmConfig.topP.toDouble().coerceIn(0.1, 1.0))
            put("max_tokens", llmConfig.maxPredictTokens.coerceIn(96, 1024))
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userPrompt)
                    })
                }
            )
        }
        val reqBuilder = Request.Builder()
            .url("$base/chat/completions")
            .post(body.toString().toRequestBody(jsonMediaType))
            .header("Accept", "application/json")
        if (llmConfig.customApiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${llmConfig.customApiKey.trim()}")
        }

        val (code, raw) = executeRequest(reqBuilder.build())
        if (code !in 200..299) throw IllegalStateException("Custom LLM HTTP $code")
        val text = extractChoiceText(raw)
        if (text.isBlank()) throw IllegalStateException("Empty Custom LLM response")
        return text
    }

    private suspend fun executeRequest(request: Request): Pair<Int, String> = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                try {
                    val result = response.use { it.code to (it.body?.readUtf8Limited(MAX_RESPONSE_BYTES).orEmpty()) }
                    if (continuation.isActive) continuation.resume(result)
                } catch (t: Throwable) {
                    if (continuation.isActive) continuation.resumeWithException(t)
                    if (t is Error && t !is OutOfMemoryError) throw t
                }
            }
        })
    }

    private suspend inline fun <T> cancellableResult(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun extractChoiceText(rawJson: String): String {
        return runCatching {
            val root = JSONObject(rawJson)
            val choices = root.optJSONArray("choices") ?: return ""
            if (choices.length() == 0) return ""
            val first = choices.getJSONObject(0)
            val msg = first.optJSONObject("message")
            val content = msg?.optString("content") ?: first.optString("text", "")
            content.trim()
        }.getOrDefault("")
    }
}

/**
 * Validates a custom LLM base URL against `network_security_config.xml`: HTTPS anywhere, cleartext
 * only to loopback/emulator hosts. Returns a user-facing problem, or null when the URL is usable.
 * This also keeps API keys from being sent in cleartext to remote hosts.
 */
internal fun customLlmBaseUrlProblem(base: String): String? = when {
    !(base.startsWith("http://", ignoreCase = true) || base.startsWith("https://", ignoreCase = true)) ->
        "Base URL must start with http:// or https://"
    !SharedHttpClients.isHttpsOrLoopbackUrl(base) ->
        "Use https://, or http:// only for 127.0.0.1, localhost or 10.0.2.2 (Android blocks other cleartext hosts)."
    else -> null
}
