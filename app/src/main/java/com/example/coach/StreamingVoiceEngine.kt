package com.example.coach

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.VoiceAdvancedConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale
import java.util.UUID

data class VoiceInfoItem(
    val name: String,
    val displayName: String,
    val localeTag: String,
    val isNetworkRequired: Boolean
)

class StreamingVoiceEngine(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var tts: TextToSpeech? = null
    // Written from the TextToSpeech init callback, read from playback call sites possibly on
    // other threads; without @Volatile a reader may never observe the successful init.
    @Volatile
    private var isReady = false
    @Volatile
    private var isShutdown = false
    private var sherpaPackFileName: String? = null
    private var sherpaPackPath: String? = null
    private val neuralVoice = EmbeddedNeuralVoice(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    // Calls and completion handlers run on the main thread; epoch invalidates stale callbacks.
    private var voiceEpoch = 0L
    private var neuralPending = 0
    private val systemUtterances = mutableSetOf<String>()
    private var currentConfig: VoiceAdvancedConfig = VoiceAdvancedConfig()
    private var currentLocaleCode: String = "en"

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _activeVoiceBackend = MutableStateFlow("Android system text-to-speech")
    val activeVoiceBackend: StateFlow<String> = _activeVoiceBackend.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceInfoItem>>(emptyList())
    val availableVoices: StateFlow<List<VoiceInfoItem>> = _availableVoices.asStateFlow()

    init {
        tts = TextToSpeech(appContext) { status ->
            if (isShutdown) return@TextToSpeech
            isReady = status == TextToSpeech.SUCCESS
            if (isReady) {
                tts?.setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { if (utteranceId in systemUtterances) _isSpeaking.value = true }
                    }

                    override fun onDone(utteranceId: String?) = finishSystemUtterance(utteranceId, false)

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = finishSystemUtterance(utteranceId, true)
                })
                refreshVoices()
                applyConfig(currentConfig, currentLocaleCode)
            } else {
                _activeVoiceBackend.value = "Android TTS failed to initialize · check device speech settings"
            }
        }
    }

    fun updateSherpaPackStatus(localVoicePackPath: String?) {
        val valid = !localVoicePackPath.isNullOrBlank() && File(localVoicePackPath).isFile
        val resolved = localVoicePackPath?.takeIf { valid && it.endsWith(".tar.bz2", ignoreCase = true) }
        if (resolved == sherpaPackPath) {
            if (neuralPending == 0 && !_isSpeaking.value) updateBackendLabel()
            return
        }
        if (sherpaPackPath != null) stop()
        sherpaPackPath = resolved
        sherpaPackFileName = resolved?.let { File(it).name }
        updateBackendLabel()
    }

    private fun updateBackendLabel() {
        _activeVoiceBackend.value = when {
            currentConfig.voiceBackend != "android_tts" && sherpaPackPath != null -> "Neural voice selected · ${sherpaPackFileName}"
            currentConfig.voiceBackend == "sherpa_onnx" -> "Android TTS · download a complete neural voice pack"
            else -> "Android system text-to-speech"
        }
    }

    fun refreshVoices() {
        val engine = tts ?: return
        if (!isReady) return
        val items = runCatching {
            engine.voices
                ?.filter { !it.isNetworkConnectionRequired || it.locale != null }
                ?.sortedWith(
                    compareBy<android.speech.tts.Voice>(
                        { it.isNetworkConnectionRequired },
                        { it.locale?.language != currentLocaleCode.take(2) },
                        { it.locale?.toLanguageTag().orEmpty() },
                        { it.name }
                    )
                )
                ?.take(24)
                ?.map { v ->
                    val tag = v.locale?.toLanguageTag().orEmpty()
                    val shortName = v.name
                        .substringAfterLast("#")
                        .replace("-local", "")
                        .replace("-network", " (Net)")
                    VoiceInfoItem(
                        name = v.name,
                        displayName = "${v.locale?.displayLanguage ?: tag} • $shortName",
                        localeTag = tag,
                        isNetworkRequired = v.isNetworkConnectionRequired
                    )
                }
                .orEmpty()
        }.getOrDefault(emptyList())
        _availableVoices.value = items
    }

    fun applyConfig(config: VoiceAdvancedConfig, localeCode: String) {
        if (config.voiceBackend != currentConfig.voiceBackend) stop()
        currentConfig = config
        currentLocaleCode = localeCode.ifBlank { "en" }
        if (neuralPending == 0 && !_isSpeaking.value) updateBackendLabel()
        val engine = tts ?: return
        if (!isReady) return

        val locale = Locale.forLanguageTag(currentLocaleCode)
        runCatching {
            val res = engine.setLanguage(locale)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.language = Locale.US
            }
        }
        if (config.selectedVoiceName.isNotBlank()) {
            runCatching {
                val chosen = engine.voices?.firstOrNull { it.name == config.selectedVoiceName }
                if (chosen != null) engine.voice = chosen
            }
        }
        engine.setPitch(config.pitch.coerceIn(0.6f, 1.6f))
        engine.setSpeechRate(config.speechRate.coerceIn(0.6f, 1.8f))
    }

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
        if (muted) stop()
    }

    fun testVoice(sampleText: String, pitch: Float = 1.0f, rate: Float = 1.0f, speakerId: Int = 0) {
        if (sampleText.isBlank()) return
        speakInternal(sampleText, flushPrevious = true, pitch = pitch, rate = rate, speakerId = speakerId, allowWhenMuted = true)
    }

    fun testSystemVoice(sampleText: String) {
        if (sampleText.isBlank()) return
        stop()
        _activeVoiceBackend.value = "Testing Android system voice · check media volume"
        speakSystem(sampleText, true, 1f, 1f)
    }

    private fun finishSystemUtterance(id: String?, failed: Boolean) {
        mainHandler.post {
            if (id != null && systemUtterances.remove(id)) {
                if (failed) _activeVoiceBackend.value = "Android TTS failed · check device speech settings"
                if (systemUtterances.isEmpty() && neuralPending == 0) {
                    _isSpeaking.value = false
                    abandonDuckFocus()
                }
            }
        }
    }

    fun speakStreamChunk(
        sentence: String,
        flushPrevious: Boolean,
        pitch: Float = 1.0f,
        rate: Float = 1.05f,
        speakerId: Int = 0
    ) {
        if (_isMuted.value || sentence.isBlank()) return
        speakInternal(sentence, flushPrevious, pitch, rate, speakerId)
    }

    private fun speakInternal(
        sentence: String,
        flushPrevious: Boolean,
        pitch: Float,
        rate: Float,
        speakerId: Int,
        allowWhenMuted: Boolean = false
    ) {
        if (isShutdown) return
        val pack = sherpaPackPath
        if (flushPrevious) {
            voiceEpoch++
            neuralPending = 0
            systemUtterances.clear()
            tts?.stop()
            neuralVoice.stop()
        }
        val epoch = voiceEpoch
        if (currentConfig.voiceBackend != "android_tts" && pack != null) {
            if (currentConfig.audioFocusDucking) requestDuckFocus()
            neuralPending++
            _isSpeaking.value = true
            neuralVoice.speak(pack, sentence, rate,
                currentConfig.neuralSpeakerId.takeIf { it >= 0 } ?: speakerId, flushPrevious,
                onStatus = { status -> mainHandler.post {
                    if (epoch == voiceEpoch) _activeVoiceBackend.value = status
                } },
                onResult = { error -> mainHandler.post {
                    if (epoch == voiceEpoch) {
                        neuralPending = (neuralPending - 1).coerceAtLeast(0)
                        if (neuralPending == 0 && systemUtterances.isEmpty()) {
                            _isSpeaking.value = false
                            abandonDuckFocus()
                        }
                        if (error != null && (!_isMuted.value || allowWhenMuted)) {
                            _activeVoiceBackend.value = "Neural voice: $error · trying Android TTS"
                            speakSystem(sentence, flushPrevious, pitch, rate, "Neural voice: $error")
                        } else if (error == null && neuralPending == 0) {
                            _activeVoiceBackend.value = "Neural voice ready · ${sherpaPackFileName}"
                        }
                    }
                } })
            return
        }
        speakSystem(sentence, flushPrevious, pitch, rate)
    }

    private fun speakSystem(sentence: String, flushPrevious: Boolean, pitch: Float, rate: Float, failurePrefix: String? = null) {
        val engine = tts
        if (engine == null || !isReady) {
            _activeVoiceBackend.value = listOfNotNull(failurePrefix, "Android TTS is not ready · check device speech settings and media volume").joinToString(" · ")
            if (voiceQueueIsIdle(systemUtterances.size, neuralPending)) {
                _isSpeaking.value = false
                abandonDuckFocus()
            }
            return
        }
        if (currentConfig.audioFocusDucking) requestDuckFocus()
        engine.setPitch(pitch.coerceIn(0.6f, 1.6f))
        engine.setSpeechRate(rate.coerceIn(0.65f, 1.8f))
        val mode = if (flushPrevious) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val utteranceId = UUID.randomUUID().toString()
        val params = Bundle().apply { putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId) }
        if (flushPrevious) systemUtterances.clear()
        systemUtterances.add(utteranceId)
        if (engine.speak(sentence, mode, params, utteranceId) == TextToSpeech.ERROR) {
            systemUtterances.remove(utteranceId)
            _activeVoiceBackend.value = listOfNotNull(failurePrefix, "Android TTS could not play · check device speech settings").joinToString(" · ")
            if (voiceQueueIsIdle(systemUtterances.size, neuralPending)) {
                _isSpeaking.value = false
                abandonDuckFocus()
            }
        }
    }

    private fun requestDuckFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                    .also { focusRequest = it }
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        }
    }

    private fun abandonDuckFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        }
    }

    fun stop() {
        voiceEpoch++
        neuralPending = 0
        systemUtterances.clear()
        neuralVoice.stop()
        tts?.stop()
        _isSpeaking.value = false
        abandonDuckFocus()
    }

    fun shutdown() {
        isShutdown = true
        isReady = false
        _isSpeaking.value = false
        voiceEpoch++
        neuralPending = 0
        systemUtterances.clear()
        neuralVoice.close()
        abandonDuckFocus()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}

/** Failed queued utterances must not clear focus while other speech is still active. */
internal fun voiceQueueIsIdle(systemUtterances: Int, neuralPending: Int): Boolean =
    systemUtterances <= 0 && neuralPending <= 0
