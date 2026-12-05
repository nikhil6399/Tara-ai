package com.example.voice

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.model.TaraVoiceEmotion
import com.example.data.model.TaraVoiceProfile
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

sealed class GeminiTtsResult {
    data class Success(
        val audioBytes: ByteArray,
        val mimeType: String,
        val modelUsed: String,
        val voiceName: String,
        val emotion: TaraVoiceEmotion
    ) : GeminiTtsResult()

    data class Error(
        val userMessage: String,
        val isOffline: Boolean = false,
        val isAuthOrQuota: Boolean = false
    ) : GeminiTtsResult()
}

/**
 * Primary Gemini Text-to-Speech client powered by Firebase AI Logic (`Firebase.ai`) and App Check.
 * Zero secret API keys are stored or embedded in the APK.
 *
 * Uses the current `gemini-3.8-flash-tts` model with a transient
 * `gemini-3.8-flash-lite-tts` fallback. Hindi speech is explicitly localized to hi-IN.
 */
class GeminiTtsService(
    private val context: Context
) {
    companion object {
        private const val TAG = "GeminiTtsService"
        const val PRIMARY_TTS_MODEL = "gemini-3.8-flash-tts"
        const val FALLBACK_TTS_MODEL = "gemini-3.8-flash-lite-tts"
        private const val PRIMARY_TIMEOUT_MS = 20_000L
        private const val FALLBACK_TIMEOUT_MS = 25_000L
    }

    suspend fun synthesizeSpeech(
        spokenText: String,
        profile: TaraVoiceProfile,
        emotion: TaraVoiceEmotion,
        emotionIntensity: Float,
        speechRate: Float,
        languageCode: String
    ): GeminiTtsResult = withContext(Dispatchers.IO) {
        val cleanText = TaraTtsPromptBuilder.sanitizeSpokenText(spokenText)
        if (cleanText.isBlank()) {
            return@withContext GeminiTtsResult.Error("Nothing to speak.")
        }

        val firebaseReady = try {
            FirebaseApp.getApps(context).isNotEmpty()
        } catch (_: Exception) {
            false
        }
        if (!firebaseReady) {
            return@withContext GeminiTtsResult.Error(
                userMessage = "Firebase AI Logic is not initialized. Using offline voice backup.",
                isOffline = true
            )
        }

        if (!isNetworkAvailable()) {
            return@withContext GeminiTtsResult.Error(
                userMessage = "Device is offline. Switched temporarily to offline voice backup.",
                isOffline = true
            )
        }

        val ttsPrompt = TaraTtsPromptBuilder.buildGeminiTtsPrompt(
            spokenText = cleanText,
            emotion = emotion,
            emotionIntensity = emotionIntensity,
            speechRate = speechRate,
            isFemale = profile.isFemale,
            languageCode = languageCode
        )

        // Explicitly pin Hindi to the Indian locale. This is stronger than relying
        // only on prompt wording and prevents Hindi transcripts being treated as English.
        val speechLanguageCode = when {
            languageCode.startsWith("hi", ignoreCase = true) -> "hi-IN"
            languageCode.startsWith("en", ignoreCase = true) -> "en-IN"
            else -> languageCode
        }

        val primaryResult = requestFromModel(
            modelName = PRIMARY_TTS_MODEL,
            timeoutMs = PRIMARY_TIMEOUT_MS,
            prompt = ttsPrompt,
            profile = profile,
            emotion = emotion,
            languageCode = speechLanguageCode
        )

        if (primaryResult is GeminiTtsResult.Success) {
            return@withContext primaryResult
        }

        val primaryErr = primaryResult as GeminiTtsResult.Error
        if (primaryErr.isAuthOrQuota || primaryErr.isOffline) {
            return@withContext primaryErr
        }

        currentCoroutineContext().ensureActive()
        Log.w(TAG, "Primary TTS ($PRIMARY_TTS_MODEL) failed transiently (${primaryErr.userMessage}); trying $FALLBACK_TTS_MODEL")

        requestFromModel(
            modelName = FALLBACK_TTS_MODEL,
            timeoutMs = FALLBACK_TIMEOUT_MS,
            prompt = ttsPrompt,
            profile = profile,
            emotion = emotion,
            languageCode = speechLanguageCode
        )
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun requestFromModel(
        modelName: String,
        timeoutMs: Long,
        prompt: String,
        profile: TaraVoiceProfile,
        emotion: TaraVoiceEmotion,
        languageCode: String
    ): GeminiTtsResult {
        return try {
            val config = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(
                    voice = Voice(profile.geminiVoiceName),
                    languageCode = languageCode
                )
            }
            val model = Firebase.ai.generativeModel(
                modelName = modelName,
                generationConfig = config
            )

            val response = withTimeout(timeoutMs) {
                model.generateContent(prompt)
            }

            val audioPart = response.inlineDataParts.firstOrNull { part ->
                part.inlineData.isNotEmpty() &&
                    (part.mimeType.startsWith("audio/", ignoreCase = true) || part.mimeType.isBlank())
            } ?: response.inlineDataParts.firstOrNull { it.inlineData.isNotEmpty() }

            if (audioPart != null) {
                val resolvedMime = audioPart.mimeType.ifBlank { "audio/L16;codec=pcm;rate=24000" }
                GeminiTtsResult.Success(
                    audioBytes = audioPart.inlineData,
                    mimeType = resolvedMime,
                    modelUsed = modelName,
                    voiceName = profile.geminiVoiceName,
                    emotion = emotion
                )
            } else {
                GeminiTtsResult.Error("Gemini TTS returned empty audio stream.")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (te: TimeoutCancellationException) {
            Log.w(TAG, "$modelName timed out", te)
            GeminiTtsResult.Error("Gemini voice timed out. Please retry.")
        } catch (re: RequestTimeoutException) {
            Log.w(TAG, "$modelName request timeout", re)
            GeminiTtsResult.Error("Gemini voice request timed out.")
        } catch (qe: QuotaExceededException) {
            Log.w(TAG, "$modelName quota exceeded", qe)
            GeminiTtsResult.Error(
                userMessage = "Gemini TTS free-tier rate/quota limit reached right now. Using offline voice backup.",
                isAuthOrQuota = true
            )
        } catch (se: ServerException) {
            Log.w(TAG, "$modelName server error", se)
            val msg = se.message ?: "Gemini TTS service busy"
            val isBadReq = msg.contains("400") || msg.contains("403") || msg.contains("App Check", ignoreCase = true)
            GeminiTtsResult.Error(
                userMessage = if (isBadReq) {
                    "Gemini TTS authorization/configuration error ($msg)."
                } else {
                    "Gemini TTS server is temporarily busy."
                },
                isAuthOrQuota = isBadReq
            )
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "$modelName synthesis failed: ${e.message}", e)
            val raw = e.message ?: "Voice generation error"
            val offlineLike = raw.contains("Unable to resolve host", ignoreCase = true) ||
                raw.contains("network", ignoreCase = true) ||
                raw.contains("Failed to connect", ignoreCase = true)
            val authLike = raw.contains("403") || raw.contains("400") || raw.contains("PERMISSION_DENIED", ignoreCase = true)
            GeminiTtsResult.Error(
                userMessage = if (offlineLike) {
                    "Network unavailable for Gemini voice. Using offline voice backup."
                } else {
                    "Gemini voice unavailable ($raw)."
                },
                isOffline = offlineLike,
                isAuthOrQuota = authLike
            )
        }
    }

    private fun isNetworkAvailable(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }
}
