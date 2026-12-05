package com.example.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

class TaraSpeechRecognizer(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
    private val onWakeWordDetected: (remainingCommand: String) -> Unit,
    private val onFinalSpeechResult: (String) -> Unit,
    private val onPartialSpeechResult: (String) -> Unit = {}
) {
    private var recognizer: SpeechRecognizer? = null
    private var wantAlwaysOn = false
    private var isPausedForTts = false
    private var currentLanguageCode = "hi-IN"
    private var restartJob: Job? = null
    private var consecutiveHardErrors = 0
    private var wakeHandledForCurrentUtterance = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isAlwaysOnActive = MutableStateFlow(false)
    val isAlwaysOnActive: StateFlow<Boolean> = _isAlwaysOnActive.asStateFlow()

    private val _rmsAmplitude = MutableStateFlow(0f)
    val rmsAmplitude: StateFlow<Float> = _rmsAmplitude.asStateFlow()

    private val _lastRecognizedText = MutableStateFlow("")
    val lastRecognizedText: StateFlow<String> = _lastRecognizedText.asStateFlow()

    private val wakeWords = listOf(
        "hey tara", "ok tara", "hello tara", "namaste tara", "sun tara", "suno tara",
        "tara ji", "tara", "hey tarun", "tarun", "hello tarun"
    )

    fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startAlwaysOn(languageCode: String = "hi-IN") {
        currentLanguageCode = languageCode

        // MainActivity calls this from both onCreate and onResume. Do not destroy
        // a healthy recognizer every time the Activity resumes; that caused the
        // microphone indicator/audio capture to repeatedly switch on and off.
        if (wantAlwaysOn && (
                isPausedForTts ||
                _isListening.value ||
                restartJob?.isActive == true ||
                recognizer != null
            )
        ) {
            _isAlwaysOnActive.value = true
            return
        }

        wantAlwaysOn = true
        _isAlwaysOnActive.value = true

        if (!hasMicPermission() || !SpeechRecognizer.isRecognitionAvailable(context)) {
            _isListening.value = false
            _isAlwaysOnActive.value = false
            return
        }

        // Keep the start coroutine in restartJob before yielding. MainActivity,
        // onResume, and the foreground service can all request startup together.
        // Without this guard they created multiple recognizers and repeatedly
        // tore each other down, making the mic indicator flicker.
        restartJob?.cancel()
        restartJob = coroutineScope.launch(Dispatchers.Main) {
            initAndStartRecognizer()
        }
    }

    fun updateLanguage(languageCode: String) {
        currentLanguageCode = languageCode
    }

    fun pauseForSpeech() {
        isPausedForTts = true
        restartJob?.cancel()
        _rmsAmplitude.value = 0f
        _isListening.value = false
        coroutineScope.launch(Dispatchers.Main) {
            destroyRecognizerSafely()
        }
    }

    fun resumeAfterSpeech() {
        isPausedForTts = false
        if (wantAlwaysOn && hasMicPermission()) {
            scheduleRestart(delayMs = 250L)
        }
    }

    private fun initAndStartRecognizer() {
        if (!wantAlwaysOn || isPausedForTts || !hasMicPermission()) return

        destroyRecognizerSafely()
        wakeHandledForCurrentUtterance = false

        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _isListening.value = true
                        consecutiveHardErrors = 0
                    }

                    override fun onBeginningOfSpeech() {
                        _isListening.value = true
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1.0f)
                        _rmsAmplitude.value = normalized
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        _rmsAmplitude.value = 0f
                    }

                    override fun onError(error: Int) {
                        _rmsAmplitude.value = 0f
                        _isListening.value = false
                        handleRecognizerError(error)
                    }

                    override fun onResults(results: Bundle?) {
                        _isListening.value = false
                        _rmsAmplitude.value = 0f
                        consecutiveHardErrors = 0
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim() ?: ""
                        if (text.isNotEmpty()) {
                            _lastRecognizedText.value = text
                            processFinalUtterance(text)
                        } else if (wantAlwaysOn && !isPausedForTts) {
                            scheduleRestart(delayMs = 250L)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val partial = matches?.firstOrNull()?.trim() ?: ""
                        if (partial.isNotEmpty()) {
                            _lastRecognizedText.value = partial
                            onPartialSpeechResult(partial)
                            if (!wakeHandledForCurrentUtterance) {
                                val lower = partial.lowercase()
                                if (wakeWords.any { lower.contains(it) }) {
                                    wakeHandledForCurrentUtterance = true
                                    onWakeWordDetected("")
                                }
                            }
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val locale = if (currentLanguageCode.startsWith("hi")) Locale("hi", "IN") else Locale("en", "IN")
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale.toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }

            recognizer?.startListening(intent)
        } catch (_: Exception) {
            _isListening.value = false
            scheduleRestart(delayMs = 1200L)
        }
    }

    private fun processFinalUtterance(text: String) {
        val lower = text.lowercase()
        val matchedWakeWord = wakeWords.firstOrNull { lower.contains(it) }

        if (matchedWakeWord != null) {
            val remaining = text.replace(Regex(Regex.escape(matchedWakeWord), RegexOption.IGNORE_CASE), "").trim()
            onWakeWordDetected(remaining)
            if (remaining.isNotEmpty()) {
                onFinalSpeechResult(remaining)
            }
        } else {
            onFinalSpeechResult(text)
        }

        if (wantAlwaysOn && !isPausedForTts) {
            scheduleRestart(delayMs = 300L)
        }
    }

    private fun handleRecognizerError(error: Int) {
        if (!wantAlwaysOn || isPausedForTts) return

        when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                wantAlwaysOn = false
                _isAlwaysOnActive.value = false
            }
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                consecutiveHardErrors = 0
                scheduleRestart(delayMs = 250L)
            }
            else -> {
                consecutiveHardErrors++
                val backoff = (800L * consecutiveHardErrors).coerceAtMost(5000L)
                scheduleRestart(delayMs = backoff)
            }
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        restartJob?.cancel()
        restartJob = coroutineScope.launch(Dispatchers.Main) {
            delay(delayMs)
            if (wantAlwaysOn && !isPausedForTts && hasMicPermission()) {
                initAndStartRecognizer()
            }
        }
    }

    private fun destroyRecognizerSafely() {
        try {
            recognizer?.stopListening()
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            recognizer = null
        }
    }

    fun stopAlwaysOn() {
        wantAlwaysOn = false
        isPausedForTts = false
        _isAlwaysOnActive.value = false
        _isListening.value = false
        _rmsAmplitude.value = 0f
        restartJob?.cancel()
        coroutineScope.launch(Dispatchers.Main) {
            destroyRecognizerSafely()
        }
    }
}
