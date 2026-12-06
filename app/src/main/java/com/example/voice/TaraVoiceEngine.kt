package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.data.model.AvatarGender
import com.example.data.model.TaraVoiceEmotion
import com.example.data.model.TaraVoiceProfile
import com.example.data.model.VoicePlaybackState
import com.example.data.model.VoiceSettings
import com.example.data.model.VoiceStylePreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sin

class TaraVoiceEngine(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
    apiKeyProvider: () -> String
) : TextToSpeech.OnInitListener {

    private val geminiTtsService = GeminiTtsService(context.applicationContext, apiKeyProvider)

    private data class PendingOfflineSpeak(
        val token: Long,
        val text: String,
        val settings: VoiceSettings,
        val emotion: TaraVoiceEmotion,
        val onDone: (() -> Unit)?
    )

    private var tts: TextToSpeech? = null
    private var isOfflineTtsInitialized = false
    private var pendingOfflineSpeak: PendingOfflineSpeak? = null
    private var pendingSettings: VoiceSettings = VoiceSettings()

    private val utteranceSeq = AtomicLong(0L)
    private var activePlaybackJob: Job? = null
    private var lipSyncJob: Job? = null
    private var currentAudioTrack: AudioTrack? = null
    private var currentMediaPlayer: MediaPlayer? = null
    private var currentTempAudioFile: File? = null
    private var onSpeechDoneCallback: (() -> Unit)? = null
    private var activeOfflineUtteranceToken: Long = -1L

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _playbackState = MutableStateFlow(VoicePlaybackState.IDLE)
    val playbackState: StateFlow<VoicePlaybackState> = _playbackState.asStateFlow()

    private val _mouthOpenness = MutableStateFlow(0f)
    val mouthOpenness: StateFlow<Float> = _mouthOpenness.asStateFlow()

    private val _currentPhoneme = MutableStateFlow("IDLE")
    val currentPhoneme: StateFlow<String> = _currentPhoneme.asStateFlow()

    private val _activeVoiceInfo = MutableStateFlow(
        "${GeminiTtsService.PRIMARY_TTS_MODEL} • ${TaraVoiceProfile.TARA_SULAFAT.geminiVoiceName}"
    )
    val activeVoiceInfo: StateFlow<String> = _activeVoiceInfo.asStateFlow()

    private val _ttsErrorMessage = MutableStateFlow<String?>(null)
    val ttsErrorMessage: StateFlow<String?> = _ttsErrorMessage.asStateFlow()

    private val _lastDetectedEmotion = MutableStateFlow(TaraVoiceEmotion.CALM)
    val lastDetectedEmotion: StateFlow<TaraVoiceEmotion> = _lastDetectedEmotion.asStateFlow()

    private val _isPaused = MutableStateFlow(false)

    init {
        try {
            // Prefer Google's installed speech engine when present. It can use
            // the device's downloaded high-quality Hindi voice data without a
            // paid API key; fall back to the system default on other devices.
            val googleEngineAvailable = try {
                context.packageManager.getPackageInfo("com.google.android.tts", 0)
                true
            } catch (_: Exception) {
                false
            }
            tts = if (googleEngineAvailable) {
                TextToSpeech(context.applicationContext, this, "com.google.android.tts")
            } else {
                TextToSpeech(context.applicationContext, this)
            }
        } catch (_: Exception) {
            isOfflineTtsInitialized = false
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isOfflineTtsInitialized = true
            setupVoice(pendingSettings)
            setupUtteranceListener()
            pendingOfflineSpeak?.let { req ->
                pendingOfflineSpeak = null
                if (req.token == utteranceSeq.get()) {
                    speakOfflineInternal(req.token, req.text, req.settings, req.emotion, req.onDone)
                }
            }
        } else {
            val req = pendingOfflineSpeak
            pendingOfflineSpeak = null
            if (req != null && req.token == utteranceSeq.get()) {
                _playbackState.value = VoicePlaybackState.ERROR
                finishSpeaking(req.token)
            }
        }
    }

    private fun setupUtteranceListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val token = utteranceId?.removePrefix("tara_offline_")?.toLongOrNull()
                if (token == utteranceSeq.get()) {
                    _isSpeaking.value = true
                    _playbackState.value = VoicePlaybackState.PLAYING
                    startLipSyncSimulation()
                }
            }

            override fun onDone(utteranceId: String?) {
                val token = utteranceId?.removePrefix("tara_offline_")?.toLongOrNull() ?: activeOfflineUtteranceToken
                finishSpeaking(token)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                val token = utteranceId?.removePrefix("tara_offline_")?.toLongOrNull() ?: activeOfflineUtteranceToken
                finishSpeaking(token)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                val token = utteranceId?.removePrefix("tara_offline_")?.toLongOrNull() ?: activeOfflineUtteranceToken
                finishSpeaking(token)
            }
        })
    }

    private fun finishSpeaking(token: Long, errorState: Boolean = false) {
        if (token != utteranceSeq.get()) return
        stopLipSync()
        releaseAudioHardware()
        _isPaused.value = false
        _isSpeaking.value = false
        _mouthOpenness.value = 0f
        _currentPhoneme.value = "IDLE"
        _playbackState.value = if (errorState) VoicePlaybackState.ERROR else VoicePlaybackState.IDLE
        val cb = onSpeechDoneCallback
        onSpeechDoneCallback = null
        coroutineScope.launch(Dispatchers.Main) {
            cb?.invoke()
        }
    }

    fun speak(
        text: String,
        settings: VoiceSettings,
        speechStyle: String = "warm",
        emotion: String = "calm",
        explicitVoiceEmotion: TaraVoiceEmotion? = null,
        emotionIntensityOverride: Float? = null,
        onDone: (() -> Unit)? = null
    ) {
        val cleanText = TaraTtsPromptBuilder.sanitizeSpokenText(text)
        if (cleanText.isBlank()) {
            onDone?.invoke()
            return
        }

        val token = utteranceSeq.incrementAndGet()
        stopInternalPlaybackOnly()

        pendingSettings = settings
        onSpeechDoneCallback = onDone
        _isPaused.value = false
        _ttsErrorMessage.value = null

        val resolvedEmotion = explicitVoiceEmotion ?: TaraTtsPromptBuilder.classifyVoiceEmotion(
            replyText = cleanText,
            directiveEmotion = emotion,
            speechStyle = speechStyle
        )
        _lastDetectedEmotion.value = resolvedEmotion

        val resolvedProfile = if (settings.avatarGender == AvatarGender.MALE) {
            TaraVoiceProfile.TARUN_PUCK
        } else {
            settings.taraVoiceProfile.takeIf { it.isFemale } ?: TaraVoiceProfile.TARA_SULAFAT
        }

        if (!settings.onlineVoiceMode) { // Use phone TTS only as an explicit/offline fallback.
            _activeVoiceInfo.value = "Offline Voice Mode • ${resolvedEmotion.displayName}"
            speakOfflineInternal(token, cleanText, settings, resolvedEmotion, onDone)
            return
        }

        _playbackState.value = VoicePlaybackState.GENERATING
        _isSpeaking.value = true
        _activeVoiceInfo.value =
            "${GeminiTtsService.PRIMARY_TTS_MODEL} • ${resolvedProfile.geminiVoiceName} • ${resolvedEmotion.displayName}"

        activePlaybackJob = coroutineScope.launch {
            try {
                val result = geminiTtsService.synthesizeSpeech(
                    spokenText = cleanText,
                    profile = resolvedProfile,
                    emotion = resolvedEmotion,
                    emotionIntensity = (emotionIntensityOverride ?: settings.emotionIntensity).coerceIn(0.2f, 1.0f),
                    speechRate = settings.speechRate,
                    languageCode = settings.languageCode
                )

                if (token != utteranceSeq.get() || !isActive) return@launch

                when (result) {
                    is GeminiTtsResult.Success -> {
                        _ttsErrorMessage.value = null
                        _activeVoiceInfo.value =
                            "${result.modelUsed} • ${result.voiceName} • ${resolvedEmotion.displayName}"
                        _playbackState.value = VoicePlaybackState.PLAYING
                        playGeminiAudio(
                            token = token,
                            audioBytes = result.audioBytes,
                            mimeType = result.mimeType,
                            settings = settings
                        )
                        if (token == utteranceSeq.get() && isActive) {
                            finishSpeaking(token)
                        }
                    }

                    is GeminiTtsResult.Error -> {
                        _ttsErrorMessage.value = result.userMessage
                        _activeVoiceInfo.value = "Offline Backup TTS • ${resolvedEmotion.displayName}"
                        speakOfflineInternal(token, cleanText, settings, resolvedEmotion, onDone)
                    }
                }
            } catch (_: CancellationException) {
                // Intentionally interrupted by user speech or newer request
            } catch (e: Exception) {
                if (token == utteranceSeq.get()) {
                    _ttsErrorMessage.value = "Voice playback error: ${e.message ?: "Unknown error"}"
                    _activeVoiceInfo.value = "Offline Backup TTS • ${resolvedEmotion.displayName}"
                    speakOfflineInternal(token, cleanText, settings, resolvedEmotion, onDone)
                }
            }
        }
    }

    private suspend fun playGeminiAudio(
        token: Long,
        audioBytes: ByteArray,
        mimeType: String,
        settings: VoiceSettings
    ) = withContext(Dispatchers.IO) {
        val pcm = PcmAudioUtils.decodeToPcm16(audioBytes, mimeType)
        if (pcm != null) {
            playPcmStream(token, pcm, settings)
        } else {
            playCompressedWithMediaPlayer(token, audioBytes, mimeType, settings)
        }
    }

    private suspend fun playPcmStream(
        token: Long,
        audio: DecodedPcmAudio,
        settings: VoiceSettings
    ) {
        val channelMask = if (audio.channels == 2) {
            AudioFormat.CHANNEL_OUT_STEREO
        } else {
            AudioFormat.CHANNEL_OUT_MONO
        }
        val minBuf = AudioTrack.getMinBufferSize(
            audio.sampleRateHz,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(audio.sampleRateHz)
                    .setChannelMask(channelMask)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        currentAudioTrack = track
        try {
            track.setVolume(settings.volume.coerceIn(0.05f, 1.0f))
        } catch (_: Exception) {
        }
        try {
            track.playbackParams = PlaybackParams().setSpeed(settings.speechRate.coerceIn(0.70f, 1.50f))
        } catch (_: Exception) {
        }

        track.play()

        // ~40ms chunk size aligned to 2-byte frames for smooth RMS lip-sync
        val bytesPerFrame = 2 * audio.channels
        val rawChunkBytes = ((audio.sampleRateHz * bytesPerFrame) / 25).coerceAtLeast(1024)
        val chunkSize = (rawChunkBytes / bytesPerFrame) * bytesPerFrame
        val phonemes = listOf("A", "O", "E", "M", "U", "A")

        var offset = 0
        var step = 0
        val totalBytes = audio.pcmBytes.size

        try {
            while (offset < totalBytes && token == utteranceSeq.get()) {
                if (_isPaused.value) {
                    try {
                        track.pause()
                    } catch (_: Exception) {
                    }
                    _mouthOpenness.value = 0f
                    _currentPhoneme.value = "IDLE"
                    while (_isPaused.value && token == utteranceSeq.get()) {
                        delay(45)
                    }
                    if (token != utteranceSeq.get()) break
                    try {
                        track.play()
                    } catch (_: Exception) {
                    }
                }

                val toWrite = (totalBytes - offset).coerceAtMost(chunkSize)
                val written = track.write(audio.pcmBytes, offset, toWrite)
                if (written <= 0) break

                val rmsOpen = PcmAudioUtils.computeChunkRmsNormalized(audio.pcmBytes, offset, written)
                _mouthOpenness.value = rmsOpen
                _currentPhoneme.value = if (rmsOpen > 0.14f) phonemes[step % phonemes.size] else "M"

                offset += written
                step++
            }

            // Wait briefly for buffered tail samples to drain smoothly unless paused/cancelled
            val totalFrames = totalBytes / bytesPerFrame
            val speed = settings.speechRate.coerceIn(0.70f, 1.50f)
            var waitLoops = 0
            while (token == utteranceSeq.get() && waitLoops < 80) {
                if (_isPaused.value) {
                    delay(45)
                    continue
                }
                val head = try {
                    track.playbackHeadPosition
                } catch (_: Exception) {
                    totalFrames
                }
                if (head >= totalFrames - 256) break
                val remainingMs = (((totalFrames - head).coerceAtLeast(0) * 1000L) / (audio.sampleRateHz * speed)).toLong()
                if (remainingMs <= 20L) break
                delay(remainingMs.coerceAtMost(60L))
                waitLoops++
            }
        } finally {
            try {
                track.pause()
                track.flush()
                track.stop()
                track.release()
            } catch (_: Exception) {
            }
            if (currentAudioTrack === track) {
                currentAudioTrack = null
            }
        }
    }

    private suspend fun playCompressedWithMediaPlayer(
        token: Long,
        audioBytes: ByteArray,
        mimeType: String,
        settings: VoiceSettings
    ) {
        val ext = when {
            mimeType.contains("ogg", ignoreCase = true) -> "ogg"
            mimeType.contains("wav", ignoreCase = true) -> "wav"
            else -> "mp3"
        }
        val tmpFile = File(context.cacheDir, "tara_tts_$token.$ext")
        currentTempAudioFile = tmpFile
        tmpFile.writeBytes(audioBytes)

        val mp = MediaPlayer()
        currentMediaPlayer = mp
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(tmpFile.absolutePath)
            mp.prepare()
            val vol = settings.volume.coerceIn(0.05f, 1.0f)
            mp.setVolume(vol, vol)
            try {
                mp.playbackParams = PlaybackParams().setSpeed(settings.speechRate.coerceIn(0.70f, 1.50f))
            } catch (_: Exception) {
            }
            mp.start()
            startLipSyncSimulation()

            while (token == utteranceSeq.get()) {
                if (_isPaused.value) {
                    if (mp.isPlaying) mp.pause()
                    stopLipSync()
                    _mouthOpenness.value = 0f
                    while (_isPaused.value && token == utteranceSeq.get()) {
                        delay(45)
                    }
                    if (token != utteranceSeq.get()) break
                    mp.start()
                    startLipSyncSimulation()
                }
                if (!mp.isPlaying) break
                delay(55)
            }
        } finally {
            stopLipSync()
            try {
                if (mp.isPlaying) mp.stop()
                mp.release()
            } catch (_: Exception) {
            }
            if (currentMediaPlayer === mp) currentMediaPlayer = null
            try {
                tmpFile.delete()
            } catch (_: Exception) {
            }
            if (currentTempAudioFile === tmpFile) currentTempAudioFile = null
        }
    }

    private fun speakOfflineInternal(
        token: Long,
        cleanText: String,
        settings: VoiceSettings,
        emotion: TaraVoiceEmotion,
        onDone: (() -> Unit)?
    ) {
        if (token != utteranceSeq.get()) return
        if (!isOfflineTtsInitialized) {
            val existingTts = tts
            if (existingTts == null) {
                finishSpeaking(token, errorState = true)
                return
            }
            pendingOfflineSpeak = PendingOfflineSpeak(token, cleanText, settings, emotion, onDone)
            return
        }

        activeOfflineUtteranceToken = token
        val voiceReady = setupVoice(settings, cleanText, emotion.styleCue, emotion.name.lowercase())
        if (!voiceReady) {
            _ttsErrorMessage.value = "Hindi voice data is not installed. Install Hindi (India) voice data in your phone's Text-to-speech settings."
            _activeVoiceInfo.value = "Hindi voice unavailable"
            finishSpeaking(token, errorState = true)
            return
        }
        _isSpeaking.value = true
        _playbackState.value = VoicePlaybackState.PLAYING

        val utteranceId = "tara_offline_$token"
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, settings.volume.coerceIn(0.05f, 1.0f))
        }
        val result = tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        if (result == TextToSpeech.ERROR) {
            finishSpeaking(token, errorState = true)
        }
    }

    fun pause() {
        if (!_isSpeaking.value) return
        _isPaused.value = true
        _playbackState.value = VoicePlaybackState.PAUSED
        try {
            currentAudioTrack?.pause()
        } catch (_: Exception) {
        }
        try {
            if (currentMediaPlayer?.isPlaying == true) currentMediaPlayer?.pause()
        } catch (_: Exception) {
        }
    }

    fun resume() {
        if (!_isPaused.value) return
        _isPaused.value = false
        _playbackState.value = VoicePlaybackState.PLAYING
    }

    fun setLiveVolume(volume: Float) {
        val clamped = volume.coerceIn(0.05f, 1.0f)
        try {
            currentAudioTrack?.setVolume(clamped)
        } catch (_: Exception) {
        }
        try {
            currentMediaPlayer?.setVolume(clamped, clamped)
        } catch (_: Exception) {
        }
    }

    fun stop() {
        utteranceSeq.incrementAndGet()
        pendingOfflineSpeak = null
        onSpeechDoneCallback = null
        stopInternalPlaybackOnly()
        _isPaused.value = false
        _playbackState.value = VoicePlaybackState.IDLE
        _isSpeaking.value = false
        _mouthOpenness.value = 0f
        _currentPhoneme.value = "IDLE"
    }

    private fun stopInternalPlaybackOnly() {
        activePlaybackJob?.cancel()
        activePlaybackJob = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        stopLipSync()
        releaseAudioHardware()
    }

    private fun releaseAudioHardware() {
        try {
            currentAudioTrack?.pause()
            currentAudioTrack?.flush()
            currentAudioTrack?.stop()
            currentAudioTrack?.release()
        } catch (_: Exception) {
        }
        currentAudioTrack = null

        try {
            currentMediaPlayer?.stop()
            currentMediaPlayer?.release()
        } catch (_: Exception) {
        }
        currentMediaPlayer = null

        try {
            currentTempAudioFile?.delete()
        } catch (_: Exception) {
        }
        currentTempAudioFile = null
    }

    fun setupVoice(
        settings: VoiceSettings,
        textHint: String = "",
        speechStyle: String = "warm",
        emotion: String = "calm"
    ): Boolean {
        pendingSettings = settings
        if (!isOfflineTtsInitialized) return false
        val engine = tts ?: return false

        val containsDevanagari = textHint.any { it in '\u0900'..'\u097F' }
        val targetLocale = when {
            containsDevanagari -> Locale("hi", "IN")
            settings.voiceStyle == VoiceStylePreset.DEEPIKA_STYLE -> {
                if (settings.languageCode.startsWith("hi")) Locale("hi", "IN") else Locale("en", "IN")
            }
            settings.voiceStyle == VoiceStylePreset.SIRI_CLASSIC -> Locale.US
            settings.voiceStyle == VoiceStylePreset.EMMA_LIFELIKE -> Locale.US
            settings.voiceStyle == VoiceStylePreset.XANIA_MELODIC -> {
                if (settings.languageCode.startsWith("hi")) Locale("hi", "IN") else Locale.US
            }
            else -> if (settings.languageCode.startsWith("hi")) Locale("hi", "IN") else Locale("en", "IN")
        }

        val available = engine.isLanguageAvailable(targetLocale)
        if (available >= TextToSpeech.LANG_AVAILABLE) {
            engine.language = targetLocale
        } else if (targetLocale.language == "hi") {
            // Never pronounce Hindi text with an English voice; that was a
            // major reason the offline fallback sounded wrong.
            return false
        } else {
            val fallbackLocale = Locale("en", "IN")
            if (engine.isLanguageAvailable(fallbackLocale) >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = fallbackLocale
            } else {
                engine.language = Locale.US
            }
        }

        var rateMult = 1.0f
        var pitchMult = 1.0f
        if (settings.expressiveAnimationsEnabled) {
            val styleLower = speechStyle.lowercase()
            val emoLower = emotion.lowercase()
            when {
                styleLower.contains("enthusiastic") || emoLower == "happy" || emoLower == "excited" -> {
                    rateMult = 1.05f
                    pitchMult = 1.04f
                }
                styleLower.contains("gentle") || emoLower == "empathetic" || emoLower == "caring" || emoLower == "sad" -> {
                    rateMult = 0.90f
                    pitchMult = 0.97f
                }
                emoLower == "surprised" || emoLower == "curious" -> {
                    rateMult = 1.02f
                    pitchMult = 1.05f
                }
                emoLower == "explaining" || styleLower.contains("clear") -> {
                    rateMult = 0.98f
                    pitchMult = 1.01f
                }
                emoLower == "calm" || styleLower.contains("calm") -> {
                    rateMult = 0.94f
                    pitchMult = 1.00f
                }
            }
        }

        engine.setSpeechRate((settings.speechRate * rateMult).coerceIn(0.55f, 1.8f))

        val basePitch = if (settings.avatarGender == AvatarGender.FEMALE) {
            settings.pitch.coerceIn(1.0f, 1.32f)
        } else {
            (settings.pitch * 0.84f).coerceIn(0.75f, 0.96f)
        }
        val minPitch = if (settings.avatarGender == AvatarGender.FEMALE) 0.96f else 0.75f
        val maxPitch = if (settings.avatarGender == AvatarGender.FEMALE) 1.32f else 0.98f
        engine.setPitch((basePitch * pitchMult).coerceIn(minPitch, maxPitch))

        try {
            val voices = engine.voices
            if (voices != null) {
                val bestVoice = selectStyledVoice(voices, targetLocale, settings.avatarGender, settings.voiceStyle)
                if (bestVoice != null) {
                    engine.voice = bestVoice
                    _activeVoiceInfo.value = "Hindi voice • " + bestVoice.name
                } else {
                    _activeVoiceInfo.value = "Hindi voice • system default"
                }
            }
        } catch (_: Exception) {
        }
        return true
    }

    private fun selectStyledVoice(
        voices: Set<Voice>,
        targetLocale: Locale,
        gender: AvatarGender,
        style: VoiceStylePreset
    ): Voice? {
        val styleHints = when {
            gender == AvatarGender.MALE -> listOf("hid", "enc", "tpd", "male", "m0", "man", "b0")
            style == VoiceStylePreset.DEEPIKA_STYLE -> listOf("hia", "hie", "ene", "end", "female", "f0", "woman", "neural")
            style == VoiceStylePreset.SIRI_CLASSIC -> listOf("sfg", "tpf", "iom", "female", "f0", "neural")
            style == VoiceStylePreset.EMMA_LIFELIKE -> listOf("tpc", "iob", "fis", "female", "f0", "neural")
            style == VoiceStylePreset.XANIA_MELODIC -> listOf("iol", "tpf", "hia", "ene", "female", "f0", "neural")
            else -> listOf("hia", "ene", "female", "f0", "neural")
        }

        val matchingLocaleVoices = voices.filter {
            it.locale.language == targetLocale.language && it.locale.country == targetLocale.country
        }.ifEmpty {
            voices.filter { it.locale.language == targetLocale.language }
        }

        return matchingLocaleVoices
            .sortedByDescending { voice ->
                var score = 0
                val name = voice.name.lowercase()
                styleHints.forEachIndexed { idx, hint ->
                    if (name.contains(hint)) score += (15 - idx).coerceAtLeast(3)
                }
                if (voice.quality >= Voice.QUALITY_HIGH) score += 12
                if (name.contains("neural") || name.contains("wavenet") || name.contains("studio")) score += 12
                if (voice.isNetworkConnectionRequired) score += 2
                score
            }
            .firstOrNull()
    }

    private fun startLipSyncSimulation() {
        stopLipSync()
        lipSyncJob = coroutineScope.launch(Dispatchers.Default) {
            var step = 0
            val phonemeList = listOf("A", "O", "E", "M", "A", "E")
            while (isActive && _isSpeaking.value && !_isPaused.value) {
                val naturalWave = (sin(step * 0.45) * 0.5 + 0.5).toFloat()
                val jitter = ((step % 7) / 10f) * 0.3f
                val open = (naturalWave * 0.7f + jitter).coerceIn(0.15f, 0.95f)

                _mouthOpenness.value = open
                _currentPhoneme.value = phonemeList[step % phonemeList.size]

                step++
                delay(75)
            }
        }
    }

    private fun stopLipSync() {
        lipSyncJob?.cancel()
        lipSyncJob = null
    }

    fun shutdown() {
        stop()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        isOfflineTtsInitialized = false
    }
}
