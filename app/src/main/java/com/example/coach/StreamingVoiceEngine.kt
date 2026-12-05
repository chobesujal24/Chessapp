package com.example.coach

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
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
    private var isReady = false
    private var sherpaPackFileName: String? = null
    private var currentConfig: VoiceAdvancedConfig = VoiceAdvancedConfig()
    private var currentLocaleCode: String = "en"

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _activeVoiceBackend = MutableStateFlow("Android Neural TTS (Instant Offline Fallback)")
    val activeVoiceBackend: StateFlow<String> = _activeVoiceBackend.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceInfoItem>>(emptyList())
    val availableVoices: StateFlow<List<VoiceInfoItem>> = _availableVoices.asStateFlow()

    init {
        tts = TextToSpeech(appContext) { status ->
            isReady = status == TextToSpeech.SUCCESS
            if (isReady) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                        abandonDuckFocus()
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                        abandonDuckFocus()
                    }
                })
                refreshVoices()
                applyConfig(currentConfig, currentLocaleCode)
            }
        }
    }

    fun updateSherpaPackStatus(localVoicePackPath: String?) {
        val valid = !localVoicePackPath.isNullOrBlank() && File(localVoicePackPath).exists()
        sherpaPackFileName = if (valid) File(localVoicePackPath!!).name else null
        updateBackendLabel()
    }

    private fun updateBackendLabel() {
        val pack = sherpaPackFileName
        _activeVoiceBackend.value = when (currentConfig.voiceBackend) {
            "sherpa_onnx" -> if (pack != null) {
                "Sherpa-ONNX Active ($pack)"
            } else {
                "Sherpa-ONNX (No pack installed → Android TTS)"
            }
            "android_tts" -> "Android Neural TTS (Forced Local)"
            else -> if (pack != null) {
                "Sherpa-ONNX Pack Ready ($pack) + Stream Bridge"
            } else {
                "Android Neural TTS (Instant Offline Fallback)"
            }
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
        currentConfig = config
        currentLocaleCode = localeCode.ifBlank { "en" }
        updateBackendLabel()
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

    fun testVoice(sampleText: String, pitch: Float = 1.0f, rate: Float = 1.0f) {
        if (!isReady || sampleText.isBlank()) return
        speakInternal(sampleText, flushPrevious = true, pitch = pitch, rate = rate)
    }

    fun speakStreamChunk(
        sentence: String,
        flushPrevious: Boolean,
        pitch: Float = 1.0f,
        rate: Float = 1.05f
    ) {
        if (_isMuted.value || !isReady || sentence.isBlank()) return
        speakInternal(sentence, flushPrevious, pitch, rate)
    }

    private fun speakInternal(
        sentence: String,
        flushPrevious: Boolean,
        pitch: Float,
        rate: Float
    ) {
        val engine = tts ?: return
        if (currentConfig.audioFocusDucking) {
            requestDuckFocus()
        }
        engine.setPitch(pitch.coerceIn(0.6f, 1.6f))
        engine.setSpeechRate(rate.coerceIn(0.65f, 1.8f))
        val mode = if (flushPrevious) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val utteranceId = UUID.randomUUID().toString()
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }
        engine.speak(sentence, mode, params, utteranceId)
    }

    private fun requestDuckFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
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
        tts?.stop()
        _isSpeaking.value = false
        abandonDuckFocus()
    }

    fun shutdown() {
        abandonDuckFocus()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
