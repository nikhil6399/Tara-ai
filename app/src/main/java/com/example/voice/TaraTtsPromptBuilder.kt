package com.example.voice

import com.example.data.model.TaraVoiceEmotion
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

data class DecodedPcmAudio(
    val pcmBytes: ByteArray,
    val sampleRateHz: Int,
    val channels: Int
)

/**
 * Pure Kotlin helper for TARA AI's custom Gemini Text-to-Speech personality,
 * automatic 10-emotion classification, Hindi/Hinglish/English style prompting,
 * and PCM/WAV audio decoding & RMS amplitude extraction.
 */
object TaraTtsPromptBuilder {

    const val HINDI_QUALITY_TEST_SENTENCE =
        "नमस्ते! आज मैं आपके साथ हूँ, बताइए आपका दिन कैसा रहा और मैं आपकी कैसे मदद कर सकती हूँ?"

    fun sanitizeSpokenText(raw: String): String {
        return raw
            .replace(Regex("[\\p{So}\\p{Cn}]"), " ")
            .replace("*", "")
            .replace("#", "")
            .replace("`", "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Automatically selects the best of TARA's 10 voice emotions from the AI response meaning,
     * directive emotion, and speech style without modifying the AI brain.
     */
    fun classifyVoiceEmotion(
        replyText: String,
        directiveEmotion: String = "calm",
        speechStyle: String = "warm"
    ): TaraVoiceEmotion {
        val text = replyText.lowercase()
        val emo = directiveEmotion.trim().lowercase()
        val style = speechStyle.trim().lowercase()

        // The Gemini emotion directive is authoritative: do not let reply wording or
        // a generic style cue silently change the voice to a different emotion.
        when (emo) {
            "happy", "gentle_smile" -> return TaraVoiceEmotion.HAPPY
            "excited" -> return TaraVoiceEmotion.EXCITED
            "laughing" -> return TaraVoiceEmotion.PLAYFUL
            "playful" -> return TaraVoiceEmotion.PLAYFUL
            "sad" -> return TaraVoiceEmotion.SAD
            "surprised" -> return TaraVoiceEmotion.SURPRISED
            "curious" -> return TaraVoiceEmotion.CURIOUS
            "thinking", "confused" -> return TaraVoiceEmotion.THINKING
            "explaining", "serious", "confident" -> return TaraVoiceEmotion.EXPLAINING
            "empathetic", "warm_affection", "worried", "shy", "grateful" -> return TaraVoiceEmotion.CARING
            "angry", "annoyed", "frustrated" -> return TaraVoiceEmotion.CALM
            "neutral", "calm", "sleepy" -> return TaraVoiceEmotion.CALM
        }

        return when {
            style.contains("playful") || text.contains("hehe") || text.contains("haha") ||
                text.contains("cute") || text.contains("aww") -> TaraVoiceEmotion.PLAYFUL
            style.contains("excited") || style.contains("enthusiastic") -> TaraVoiceEmotion.EXCITED
            style.contains("gentle") || text.contains("udaas mat") || text.contains("main hoon na") ||
                text.contains("dil ki") || text.contains("parwah") -> TaraVoiceEmotion.CARING
            text.contains("soch") || text.contains("hmm") || text.contains("...") -> TaraVoiceEmotion.THINKING
            text.endsWith("?") && (text.contains("batao") || text.contains("kya") || text.contains("kaise") || text.contains("how")) -> TaraVoiceEmotion.CURIOUS
            style.contains("clear") -> TaraVoiceEmotion.EXPLAINING
            else -> TaraVoiceEmotion.CALM
        }
    }

    /**
     * Builds the Director/Style Prompt for Gemini TTS (`gemini-3.1-flash-tts-preview`),
     * maintaining TARA's consistent sweet Indian female speaker identity across all 10 emotions.
     */
    fun buildGeminiTtsPrompt(
        spokenText: String,
        emotion: TaraVoiceEmotion,
        emotionIntensity: Float,
        speechRate: Float,
        isFemale: Boolean,
        languageCode: String
    ): String {
        val cleanText = sanitizeSpokenText(spokenText)
        val intensityLabel = when {
            emotionIntensity >= 0.78f -> "vividly expressive"
            emotionIntensity >= 0.48f -> "naturally expressive"
            else -> "subtle and gentle"
        }
        val paceNote = when {
            speechRate >= 1.15f -> "slightly brisk conversational pace"
            speechRate <= 0.85f -> "unhurried, soft, relaxed pace with warm breathing pauses"
            else -> "natural balanced conversational pace with realistic human pauses"
        }
        val persona = if (isFemale) {
            "Adult Indian female AI voice named TARA with a pleasant, warm, clear and naturally expressive speaking style, authentic Indian Hindi accent, accurate Devanagari/Hindi and Indian English pronunciation, smooth everyday Hinglish flow, never robotic, exaggerated or monotonous"
        } else {
            "Warm, friendly Indian male AI companion named TARUN with clear natural Hindi and English pronunciation"
        }

        val langFocus = if (languageCode.startsWith("hi")) {
            "Clear standard Indian Hindi first, with natural everyday Hinglish only for English terms. Pronounce every Devanagari word accurately with crisp consonants, complete syllables and natural Indian Hindi intonation."
        } else {
            "Clear Indian English and Hindi with natural conversational pronunciation and warmth."
        }

        val taggedScript = if (emotionIntensity >= 0.35f) {
            "${emotion.audioTag} $cleanText"
        } else {
            cleanText
        }

        return """
            # AUDIO PROFILE: ${if (isFemale) "TARA (Original Indian Female AI Companion)" else "TARUN"}
            Voice Identity: $persona.
            Language & Accent: $langFocus. Maintain exact consistent speaker identity.
            Hindi clarity: When the transcript is in Hindi, speak it as written in fluent everyday Indian Hindi. Do not guess, translate, rewrite, omit or add words. Do not read Hindi as English or use an artificial foreign accent.
            Voice quality: Sound like a relaxed, friendly everyday conversation. Keep vowels steady, consonants crisp, pauses natural and volume even. Use subtle warmth and lively expression without exaggerated sweetness, breathiness, dramatic pitch changes or drawn-out syllables. Preserve natural Indian Hindi rhythm.
            Emotion Mode: ${emotion.displayName} — ${emotion.styleCue} ($intensityLabel).
            Delivery & Pacing: $paceNote. Follow natural question rises and gentle emphasis. Do not add, repeat, or skip words.

            #### TRANSCRIPT
            $taggedScript
        """.trimIndent()
    }
}

object PcmAudioUtils {

    private val RATE_REGEX = Regex("rate=(\\d+)", RegexOption.IGNORE_CASE)
    private val CHANNELS_REGEX = Regex("channels=(\\d+)", RegexOption.IGNORE_CASE)

    fun parseSampleRateFromMimeType(mimeType: String): Int {
        return RATE_REGEX.find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.takeIf { it in 8000..96000 }
            ?: 24000
    }

    fun parseChannelsFromMimeType(mimeType: String): Int {
        return CHANNELS_REGEX.find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.takeIf { it in 1..2 }
            ?: 1
    }

    /**
     * Decodes Gemini TTS InlineDataPart audio bytes (either RIFF WAV container or headerless audio/L16 PCM)
     * into raw 16-bit signed little-endian PCM + sampleRate + channels.
     */
    fun decodeToPcm16(audioBytes: ByteArray, mimeType: String): DecodedPcmAudio? {
        if (audioBytes.isEmpty()) return null

        val isWavHeader = audioBytes.size >= 44 &&
            audioBytes[0] == 'R'.code.toByte() &&
            audioBytes[1] == 'I'.code.toByte() &&
            audioBytes[2] == 'F'.code.toByte() &&
            audioBytes[3] == 'F'.code.toByte() &&
            audioBytes[8] == 'W'.code.toByte() &&
            audioBytes[9] == 'A'.code.toByte() &&
            audioBytes[10] == 'V'.code.toByte() &&
            audioBytes[11] == 'E'.code.toByte()

        if (isWavHeader) {
            return parseWavPcm(audioBytes)
        }

        val lowerMime = mimeType.lowercase()
        if (lowerMime.contains("l16") || lowerMime.contains("pcm") || lowerMime.contains("audio/raw") || lowerMime.isBlank()) {
            val rate = parseSampleRateFromMimeType(mimeType)
            val channels = parseChannelsFromMimeType(mimeType)
            return DecodedPcmAudio(audioBytes, rate, channels)
        }

        return null
    }

    private fun parseWavPcm(wavBytes: ByteArray): DecodedPcmAudio? {
        val bb = ByteBuffer.wrap(wavBytes).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        var channels = 1
        var sampleRate = 24000
        var bitsPerSample = 16

        while (offset + 8 <= wavBytes.size) {
            val chunkId = String(wavBytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = bb.getInt(offset + 4)
            val bodyStart = offset + 8

            if (chunkId == "fmt " && chunkSize >= 16 && bodyStart + 16 <= wavBytes.size) {
                val audioFormat = bb.getShort(bodyStart).toInt() and 0xFFFF
                if (audioFormat != 1) return null // Not uncompressed PCM
                channels = (bb.getShort(bodyStart + 2).toInt() and 0xFFFF).coerceIn(1, 2)
                sampleRate = bb.getInt(bodyStart + 4).coerceIn(8000, 96000)
                bitsPerSample = bb.getShort(bodyStart + 14).toInt() and 0xFFFF
            } else if (chunkId == "data" && bodyStart <= wavBytes.size) {
                if (bitsPerSample != 16) return null
                val dataLen = chunkSize.coerceIn(0, wavBytes.size - bodyStart)
                if (dataLen <= 0) return null
                val pcm = wavBytes.copyOfRange(bodyStart, bodyStart + dataLen)
                return DecodedPcmAudio(pcm, sampleRate, channels)
            }

            if (chunkSize < 0) break
            offset = bodyStart + chunkSize + (chunkSize and 1)
        }
        return null
    }

    /**
     * Computes real normalized RMS amplitude (0f..1f) from 16-bit little-endian PCM samples
     * to drive authentic lip-sync and avatar animation directly from generated speech audio.
     */
    fun computeChunkRmsNormalized(pcmBytes: ByteArray, offset: Int = 0, length: Int = pcmBytes.size): Float {
        val end = (offset + length).coerceAtMost(pcmBytes.size)
        val sampleCount = (end - offset) / 2
        if (sampleCount <= 0) return 0f

        var sumSquares = 0.0
        var i = offset
        while (i + 1 < end) {
            val lo = pcmBytes[i].toInt() and 0xFF
            val hi = pcmBytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val norm = sample / 32768.0
            sumSquares += norm * norm
            i += 2
        }

        val rms = sqrt(sumSquares / sampleCount).toFloat()
        return (rms * 3.4f).coerceIn(0f, 1f)
    }

    fun wrapPcmAsWav(pcmBytes: ByteArray, sampleRate: Int = 24000, channels: Int = 1): ByteArray {
        val bitsPerSample = 16
        val byteRate = sampleRate * channels * (bitsPerSample / 8)
        val blockAlign = channels * (bitsPerSample / 8)
        val totalDataLen = pcmBytes.size
        val totalSize = 36 + totalDataLen

        val out = ByteBuffer.allocate(44 + totalDataLen).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray(Charsets.US_ASCII))
        out.putInt(totalSize)
        out.put("WAVE".toByteArray(Charsets.US_ASCII))
        out.put("fmt ".toByteArray(Charsets.US_ASCII))
        out.putInt(16)
        out.putShort(1.toShort())
        out.putShort(channels.toShort())
        out.putInt(sampleRate)
        out.putInt(byteRate)
        out.putShort(blockAlign.toShort())
        out.putShort(bitsPerSample.toShort())
        out.put("data".toByteArray(Charsets.US_ASCII))
        out.putInt(totalDataLen)
        out.put(pcmBytes)
        return out.array()
    }
}
