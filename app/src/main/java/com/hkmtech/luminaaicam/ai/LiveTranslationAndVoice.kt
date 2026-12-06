package com.hkmtech.luminaaicam.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

/**
 * On-device ML Kit Translation engine with LRU text cache for live AR viewfinder translation.
 */
class LiveTranslator {

    private var currentPair: Pair<String, String>? = null
    private var translator: Translator? = null
    private var modelReady = false
    private val cache = ConcurrentHashMap<String, String>()

    suspend fun translateBatch(
        texts: List<String>,
        sourceLang: String,
        targetLang: String
    ): Map<String, String> {
        if (texts.isEmpty() || sourceLang == targetLang) return emptyMap()
        val pair = sourceLang to targetLang
        if (currentPair != pair || translator == null) {
            runCatching { translator?.close() }
            cache.clear()
            modelReady = false
            currentPair = pair
            translator = Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(sourceLang)
                    .setTargetLanguage(targetLang)
                    .build()
            )
        }

        val client = translator ?: return emptyMap()
        if (!modelReady) {
            val ok = runCatching {
                client.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
                true
            }.getOrDefault(false)
            modelReady = ok
            if (!ok) return emptyMap()
        }

        val out = mutableMapOf<String, String>()
        for (txt in texts.take(5)) {
            val cached = cache[txt]
            if (cached != null) {
                out[txt] = cached
            } else {
                val translated = runCatching { client.translate(txt).await() }.getOrNull()
                if (!translated.isNullOrBlank()) {
                    if (cache.size > 120) cache.clear()
                    cache[txt] = translated
                    out[txt] = translated
                }
            }
        }
        return out
    }

    fun close() {
        runCatching { translator?.close() }
        translator = null
    }
}

/**
 * Hands-free Android SpeechRecognizer shutter listener ("cheese", "capture", "snap", "record", "stop").
 */
class VoiceShutterController(
    private val context: Context,
    private val onCommand: (VoiceCommand) -> Unit,
    private val onListeningChanged: (Boolean) -> Unit
) {
    enum class VoiceCommand { CAPTURE, START_VIDEO, STOP }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var enabled = false

    fun setEnabled(enable: Boolean) {
        if (enabled == enable) return
        enabled = enable
        mainHandler.post {
            if (enable) startListeningInternal()
            else stopInternal()
        }
    }

    private fun startListeningInternal() {
        if (!enabled || !SpeechRecognizer.isRecognitionAvailable(context)) {
            onListeningChanged(false)
            return
        }
        runCatching {
            recognizer?.destroy()
            val rec = SpeechRecognizer.createSpeechRecognizer(context)
            rec.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = onListeningChanged(true)
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(partialResults: Bundle?) {
                    handleMatches(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
                }
                override fun onResults(results: Bundle?) {
                    handleMatches(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
                    scheduleRestart(350L)
                }
                override fun onError(error: Int) {
                    onListeningChanged(false)
                    scheduleRestart(900L)
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            recognizer = rec
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            rec.startListening(intent)
        }.onFailure {
            onListeningChanged(false)
        }
    }

    private fun handleMatches(matches: List<String>?) {
        val text = matches?.joinToString(" ")?.lowercase() ?: return
        when {
            "stop" in text -> onCommand(VoiceCommand.STOP)
            "record" in text || "video" in text -> onCommand(VoiceCommand.START_VIDEO)
            "cheese" in text || "snap" in text || "capture" in text || "shoot" in text || "photo" in text ->
                onCommand(VoiceCommand.CAPTURE)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!enabled) return
        mainHandler.postDelayed({
            if (enabled) startListeningInternal()
        }, delayMs)
    }

    private fun stopInternal() {
        onListeningChanged(false)
        runCatching {
            recognizer?.stopListening()
            recognizer?.destroy()
        }
        recognizer = null
    }

    fun release() {
        enabled = false
        mainHandler.post { stopInternal() }
    }
}
