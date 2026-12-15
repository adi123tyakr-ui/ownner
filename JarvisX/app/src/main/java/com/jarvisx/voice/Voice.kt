package com.jarvisx.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.jarvisx.core.prefs.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class MicState { OFF, LISTENING, PROCESSING, SPEAKING }
data class Heard(val text: String, val confidence: Float?)

/**
 * Speech in/out using Android's own engines. Recognition prefers on-device models (works offline when the
 * phone's offline speech pack is installed). The microphone is only used while the state shows LISTENING.
 */
@Singleton
class VoiceController @Inject constructor(@ApplicationContext private val ctx: Context, private val settings: Settings) {
    private val _state = MutableStateFlow(MicState.OFF)
    val state: StateFlow<MicState> = _state
    private val _partial = MutableStateFlow("")
    val partial: StateFlow<String> = _partial
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    var onSpeechDone: (() -> Unit)? = null

    fun recognitionAvailable() = SpeechRecognizer.isRecognitionAvailable(ctx)
    fun onDeviceAvailable() = android.os.Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)

    fun initTts(onReady: () -> Unit = {}) {
        if (tts != null) { if (ttsReady) onReady(); return }
        tts = TextToSpeech(ctx) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) { _state.value = MicState.SPEAKING }
                override fun onDone(id: String?) { _state.value = MicState.OFF; onSpeechDone?.invoke() }
                @Deprecated("") override fun onError(id: String?) { _state.value = MicState.OFF }
            })
            onReady()
        }
    }

    fun voices(): List<Voice> = try { tts?.voices?.filter { it.locale.language in setOf("en", "hi") && !it.isNetworkConnectionRequired }?.sortedBy { it.name } ?: emptyList() } catch (e: Exception) { emptyList() }

    suspend fun speak(text: String, lang: String? = null, rate: Float? = null) {
        val t = tts ?: return
        if (!ttsReady) return
        t.setSpeechRate(rate ?: settings.get(Settings.TTS_RATE, 1.0f))
        t.setPitch(settings.get(Settings.TTS_PITCH, 1.0f))
        val vName = settings.get(Settings.TTS_VOICE, "")
        val v = voices().firstOrNull { it.name == vName }
        if (v != null) t.voice = v else t.language = Locale.forLanguageTag(lang ?: settings.get(Settings.SPEECH_LANG, "en-IN"))
        t.speak(text.replace(Regex("[*#`_]"), ""), TextToSpeech.QUEUE_FLUSH, null, "jx" + System.nanoTime())
    }

    fun stopSpeaking() { tts?.stop(); if (_state.value == MicState.SPEAKING) _state.value = MicState.OFF }

    /** Must be called on the main thread. */
    fun listen(lang: String, maxSeconds: Int, onResult: (Heard?) -> Unit, onError: (String) -> Unit) {
        stopSpeaking()
        recognizer?.destroy()
        val r = if (onDeviceAvailable()) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) else SpeechRecognizer.createSpeechRecognizer(ctx)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) { _state.value = MicState.LISTENING; _partial.value = "" }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rms: Float) { _level.value = ((rms + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() { _state.value = MicState.PROCESSING }
            override fun onError(e: Int) {
                _state.value = MicState.OFF
                onError(when (e) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't catch that. Please try again."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is off."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech needs the offline language pack or internet. Install the offline speech pack in phone settings."
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "This language is not available for speech recognition on this phone."
                    else -> "Speech recognition error ($e)."
                })
            }
            override fun onResults(b: Bundle?) {
                _state.value = MicState.OFF
                val list = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val conf = b?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)?.firstOrNull()?.takeIf { it >= 0f }
                onResult(list?.firstOrNull()?.let { Heard(it, conf) })
            }
            override fun onPartialResults(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { _partial.value = it } }
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES, true)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, (maxSeconds * 1000L).coerceAtMost(15000))
        _state.value = MicState.PROCESSING
        r.startListening(i)
    }

    fun stopListening() { recognizer?.stopListening(); recognizer?.cancel(); _state.value = MicState.OFF }

    fun release() { recognizer?.destroy(); recognizer = null; tts?.shutdown(); tts = null; ttsReady = false; _state.value = MicState.OFF }
}
