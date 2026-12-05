package com.example.coach

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.example.chess.CoachPayload
import com.example.data.LlmAdvancedConfig
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val APP_CHECK_TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

@Volatile
var isFirebaseAppCheckConfigured: Boolean = false
    private set

/**
 * Mandatory Firebase App Check initializer called in MainActivity.onCreate() before setContent.
 * Persists debug token synchronously with .commit() so DebugAppCheckProviderFactory never races.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val firebaseApp = FirebaseApp.getApps(context).firstOrNull()
            ?: FirebaseApp.initializeApp(context)
        if (firebaseApp == null) {
            isFirebaseAppCheckConfigured = false
            Log.i(APP_CHECK_TAG, "Firebase config not present; running with local offline chess coach.")
            return
        }
        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = firebaseApp.persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(APP_CHECK_TAG, "App Check debug secret configured successfully.")
            } else {
                Log.d(APP_CHECK_TAG, "No debug token found in Intent extra.")
            }
            FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            isFirebaseAppCheckConfigured = true
            Log.d(APP_CHECK_TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    isFirebaseAppCheckConfigured = true
                    Log.d(APP_CHECK_TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.w(APP_CHECK_TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.w(APP_CHECK_TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        isFirebaseAppCheckConfigured = false
        Log.w(APP_CHECK_TAG, "Firebase App Check unavailable; falling back to local coach: ${e.message}")
    }
}

private const val GEMINI_TAG = "GeminiChessCoach"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class GeminiChessCoach {

    private fun resolveThinkingLevel(modelId: String, requested: String): ThinkingLevel {
        return when (modelId) {
            "gemini-3.5-flash-lite" -> when (requested.uppercase()) {
                "LOW" -> ThinkingLevel.LOW
                "MEDIUM" -> ThinkingLevel.MEDIUM
                else -> ThinkingLevel.MINIMAL
            }
            else -> when (requested.uppercase()) {
                // gemini-4-hydrogen & gemini-3.8-flash reject MINIMAL with HTTP 400
                "MEDIUM" -> ThinkingLevel.MEDIUM
                else -> ThinkingLevel.LOW
            }
        }
    }

    private fun buildModel(
        modelName: String,
        level: ThinkingLevel,
        llmConfig: LlmAdvancedConfig,
        systemInstructionText: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            temperature = llmConfig.temperature.coerceIn(0.0f, 1.5f)
            topP = llmConfig.topP.coerceIn(0.1f, 1.0f)
            topK = llmConfig.topK.coerceIn(1, 100)
            maxOutputTokens = llmConfig.maxPredictTokens.coerceIn(256, 4096)
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(systemInstructionText) }
    )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T,
        primaryLabel: String,
        fallbackLabel: String
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, primaryLabel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(GEMINI_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(GEMINI_TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, fallbackLabel) }
    }

    fun streamChessExplanation(
        userPrompt: String,
        fen: String,
        payload: CoachPayload?,
        persona: NpcPersona,
        llmConfig: LlmAdvancedConfig,
        detailLevel: CoachDetailLevel
    ): Flow<CoachStreamChunk> = flow {
        if (!isFirebaseAppCheckConfigured) {
            throw IllegalStateException("Cloud Gemini coach unavailable; using local coach.")
        }
        val lengthGuidance = when (detailLevel) {
            CoachDetailLevel.CONCISE -> "Keep your reply to 1–2 punchy sentences."
            CoachDetailLevel.BALANCED -> "Keep your reply to 2–3 clear sentences."
            CoachDetailLevel.DETAILED -> "Give a crisp 3–4 sentence explanation with the key variation and positional idea."
        }
        val combinedSystem = buildString {
            append(persona.systemPrompt)
            append(" Always ground your advice strictly in the provided FEN and engine JSON evaluation; never invent illegal moves. ")
            append(lengthGuidance)
            if (llmConfig.customSystemPrompt.isNotBlank()) {
                append("\nAdditional user instructions: ").append(llmConfig.customSystemPrompt.trim())
            }
        }

        val groundedPrompt = buildString {
            appendLine("Active FEN: $fen")
            if (payload != null) {
                appendLine("Engine Analysis JSON: ${payload.toCompactJson()}")
            }
            appendLine("Request: $userPrompt")
        }

        val primaryId = llmConfig.geminiModelId.ifBlank { "gemini-4-hydrogen" }
        val primaryLevel = resolveThinkingLevel(primaryId, llmConfig.validatedThinkingLevel())
        val fallbackId = "gemini-3.5-flash-lite"

        val primaryModel by lazy { buildModel(primaryId, primaryLevel, llmConfig, combinedSystem) }
        val fallbackModel by lazy { buildModel(fallbackId, ThinkingLevel.MINIMAL, llmConfig, combinedSystem) }

        val emittedChunks = mutableListOf<CoachStreamChunk>()
        val finalLabel = runWithFallback(
            primary = primaryModel,
            fallback = fallbackModel,
            primaryLabel = "Gemini ($primaryId)",
            fallbackLabel = "Gemini ($fallbackId fallback)",
            block = { model, label ->
                val acc = StringBuilder()
                val sentenceBuf = StringBuilder()
                model.generateContentStream(groundedPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        acc.append(delta)
                        sentenceBuf.append(delta)
                        val pending = sentenceBuf.toString()
                        val endIdx = pending.indexOfAny(charArrayOf('.', '!', '?'))
                        if (endIdx >= 0 && endIdx < pending.length - 1 && pending[endIdx + 1].isWhitespace()) {
                            val finishedSentence = pending.substring(0, endIdx + 1).trim()
                            sentenceBuf.delete(0, endIdx + 1)
                            val item = CoachStreamChunk(
                                sentence = finishedSentence,
                                fullTextSoFar = acc.toString().trim(),
                                runtimeSource = label,
                                isFinal = false
                            )
                            emittedChunks.add(item)
                            emit(item)
                        } else {
                            emit(
                                CoachStreamChunk(
                                    sentence = "",
                                    fullTextSoFar = acc.toString().trim(),
                                    runtimeSource = label,
                                    isFinal = false
                                )
                            )
                        }
                    }
                }
                val tail = sentenceBuf.toString().trim()
                val full = acc.toString().trim()
                if (full.isBlank()) {
                    throw IllegalStateException("Gemini returned an empty coaching response.")
                }
                emit(
                    CoachStreamChunk(
                        sentence = tail,
                        fullTextSoFar = full,
                        runtimeSource = label,
                        isFinal = true
                    )
                )
                label
            }
        )
        Log.d(GEMINI_TAG, "Completed Gemini chess explanation via $finalLabel (${emittedChunks.size} spoken segments)")
    }

    fun streamTacticalAlert(
        payload: CoachPayload,
        persona: NpcPersona,
        detailLevel: CoachDetailLevel,
        llmConfig: LlmAdvancedConfig
    ): Flow<CoachStreamChunk> {
        val prompt = "Explain the best move (${payload.bestMoveSan}) and tactical plan after ${payload.userLastMove} (${payload.moveQuality})."
        return streamChessExplanation(
            userPrompt = prompt,
            fen = "",
            payload = payload,
            persona = persona,
            llmConfig = llmConfig,
            detailLevel = detailLevel
        )
    }

    suspend fun answerUserQuestion(
        question: String,
        payload: CoachPayload?,
        persona: NpcPersona,
        detailLevel: CoachDetailLevel,
        llmConfig: LlmAdvancedConfig
    ): Result<Pair<String, String>> {
        return try {
            var finalText = ""
            var finalSource = "Gemini (${llmConfig.geminiModelId.ifBlank { "gemini-4-hydrogen" }})"
            streamChessExplanation(
                userPrompt = question,
                fen = "",
                payload = payload,
                persona = persona,
                llmConfig = llmConfig,
                detailLevel = detailLevel
            ).collect { chunk ->
                if (chunk.fullTextSoFar.isNotBlank()) {
                    finalText = chunk.fullTextSoFar
                    finalSource = chunk.runtimeSource
                }
            }
            if (finalText.isBlank()) {
                Result.failure(IllegalStateException("Gemini returned empty response"))
            } else {
                Result.success(finalText to finalSource)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(GEMINI_TAG, "Gemini Q&A failed; caller will fall back to offline coach", e)
            Result.failure(e)
        }
    }
}
