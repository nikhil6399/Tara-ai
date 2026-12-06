package com.example.voice

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Base64
import android.util.Log
import com.example.data.model.TaraVoiceEmotion
import com.example.data.model.TaraVoiceProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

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
 * Gemini Text-to-Speech through the user's Google AI Studio key.
 * The key is supplied by the app's private preferences and is never logged.
 * Android's installed TTS engine remains the offline fallback in TaraVoiceEngine.
 */
class GeminiTtsService(
    private val context: Context,
    private val apiKeyProvider: () -> String
) {
    companion object {
        private const val TAG = "GeminiTtsService"
        const val PRIMARY_TTS_MODEL = "gemini-3.8-flash-tts"
        const val FALLBACK_TTS_MODEL = "gemini-3.8-flash-lite-tts"
        private const val PRIMARY_TIMEOUT_MS = 20_000L
        private const val FALLBACK_TIMEOUT_MS = 25_000L
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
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
            return@withContext GeminiTtsResult.Error("Bolne ke liye text khaali hai.")
        }

        val apiKey = apiKeyProvider().trim()
        if (apiKey.isBlank()) {
            return@withContext GeminiTtsResult.Error(
                userMessage = "Profile ke API page mein apni Gemini API key save karein. Abhi phone ki offline voice chalegi.",
                isAuthOrQuota = true
            )
        }

        if (!isNetworkAvailable()) {
            return@withContext GeminiTtsResult.Error(
                userMessage = "Internet connection nahi hai. Phone ki offline voice use ho rahi hai.",
                isOffline = true
            )
        }

        val prompt = TaraTtsPromptBuilder.buildGeminiTtsPrompt(
            spokenText = cleanText,
            emotion = emotion,
            emotionIntensity = emotionIntensity,
            speechRate = speechRate,
            isFemale = profile.isFemale,
            languageCode = languageCode
        )

        val primary = requestFromModel(
            apiKey = apiKey,
            modelName = PRIMARY_TTS_MODEL,
            timeoutMs = PRIMARY_TIMEOUT_MS,
            prompt = prompt,
            profile = profile,
            emotion = emotion
        )
        if (primary is GeminiTtsResult.Success) return@withContext primary

        val primaryError = primary as GeminiTtsResult.Error
        if (primaryError.isAuthOrQuota || primaryError.isOffline) return@withContext primaryError

        currentCoroutineContext().ensureActive()
        Log.w(TAG, "Primary TTS failed; trying the supported fallback model.")
        requestFromModel(
            apiKey = apiKey,
            modelName = FALLBACK_TTS_MODEL,
            timeoutMs = FALLBACK_TIMEOUT_MS,
            prompt = prompt,
            profile = profile,
            emotion = emotion
        )
    }

    private suspend fun requestFromModel(
        apiKey: String,
        modelName: String,
        timeoutMs: Long,
        prompt: String,
        profile: TaraVoiceProfile,
        emotion: TaraVoiceEmotion
    ): GeminiTtsResult {
        return try {
            val speechConfig = JSONObject()
                .put("voiceConfig", JSONObject()
                    .put("prebuiltVoiceConfig", JSONObject()
                        .put("voiceName", profile.geminiVoiceName)))
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .put("generationConfig", JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put("speechConfig", speechConfig))

            val responseText = withTimeout(timeoutMs) {
                withContext(Dispatchers.IO) {
                    val request = Request.Builder()
                        .url("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent")
                        .header("x-goog-api-key", apiKey)
                        .header("Content-Type", "application/json")
                        .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                        .build()
                    httpClient.newCall(request).execute().use { response ->
                        val raw = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            val detail = try {
                                JSONObject(raw).optJSONObject("error")?.optString("message")
                            } catch (_: Exception) { null }
                            throw IOException(
                                "Gemini TTS HTTP ${response.code}: ${detail?.takeIf { it.isNotBlank() } ?: response.message}"
                            )
                        }
                        raw
                    }
                }
            }

            val candidates = JSONObject(responseText).optJSONArray("candidates")
                ?: throw IOException("Gemini TTS ne audio response nahi diya.")
            val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                ?: throw IOException("Gemini TTS response khaali hai.")
            val audioPart = (0 until parts.length())
                .mapNotNull { parts.optJSONObject(it)?.optJSONObject("inlineData") }
                .firstOrNull { it.optString("data").isNotBlank() }
                ?: throw IOException("Gemini TTS response mein audio nahi mila.")

            val audioBytes = Base64.decode(audioPart.getString("data"), Base64.DEFAULT)
            if (audioBytes.isEmpty()) throw IOException("Gemini TTS audio khaali hai.")
            GeminiTtsResult.Success(
                audioBytes = audioBytes,
                mimeType = audioPart.optString("mimeType").ifBlank { "audio/wav" },
                modelUsed = modelName,
                voiceName = profile.geminiVoiceName,
                emotion = emotion
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (timeout: TimeoutCancellationException) {
            Log.w(TAG, "$modelName timed out")
            GeminiTtsResult.Error("Gemini voice ka response der se aa raha hai.")
        } catch (timeout: SocketTimeoutException) {
            Log.w(TAG, "$modelName network timeout")
            GeminiTtsResult.Error("Gemini voice connection timeout hua.")
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            val raw = error.message.orEmpty()
            val offline = raw.contains("Unable to resolve host", true) ||
                raw.contains("Failed to connect", true) ||
                raw.contains("network", true)
            val authOrQuota = raw.contains("HTTP 400") ||
                raw.contains("HTTP 401") ||
                raw.contains("HTTP 403") ||
                raw.contains("HTTP 429") ||
                raw.contains("quota", true) ||
                raw.contains("API key", true)
            Log.w(TAG, "$modelName request failed: ${raw.take(240)}")
            GeminiTtsResult.Error(
                userMessage = when {
                    offline -> "Internet nahi mil raha. Phone ki offline voice use hogi."
                    authOrQuota -> "Gemini API key, model access ya quota mein dikkat hai. API page par connection test karein."
                    else -> "Gemini voice abhi available nahi hai. Phone ki offline voice use hogi."
                },
                isOffline = offline,
                isAuthOrQuota = authOrQuota
            )
        }
    }

    private fun isNetworkAvailable(): Boolean {
        return try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = manager.activeNetwork ?: return false
            val capabilities = manager.getNetworkCapabilities(network) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }
}
