package com.example.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

data class VoicePrint(
    val ownerName: String = "Malik",
    val fundamentalFreqHz: Float,
    val zeroCrossingRate: Float,
    val spectralCentroidHz: Float,
    val rmsEnergy: Float,
    val sampleCount: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

enum class SpeakerStatus {
    UNENROLLED,
    OWNER_VERIFIED,
    OTHER_USER
}

data class SpeakerIdentityState(
    val status: SpeakerStatus = SpeakerStatus.UNENROLLED,
    val speakerLabel: String = "Owner (Not Enrolled)",
    val confidencePercent: Int = 0,
    val lastVerifiedAt: Long = 0L,
    val measuredPitchHz: Float = 0f
)

data class VoiceMatchResult(
    val isOwner: Boolean,
    val similarityScore: Float,
    val confidencePercent: Int,
    val measuredSample: VoicePrint
)

class VoiceBiometricManager(private val context: Context) {

    fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Records a short PCM audio clip via Android AudioRecord (16kHz Mono)
     * and extracts fundamental pitch (F0), ZCR, spectral centroid, and RMS energy.
     */
    @SuppressLint("MissingPermission")
    suspend fun recordAndExtractVoicePrint(
        durationMs: Long = 2600L,
        ownerName: String = "Malik"
    ): Result<VoicePrint> = withContext(Dispatchers.IO) {
        if (!hasMicPermission()) {
            return@withContext Result.failure(SecurityException("Microphone permission required for voice identification"))
        }

        val sampleRate = 16000
        val minBufSize = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val audioRecord = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBufSize * 2
            )
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }

        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            return@withContext Result.failure(IllegalStateException("AudioRecord could not initialize"))
        }

        val totalTargetSamples = ((sampleRate * durationMs) / 1000L).toInt()
        val captured = ShortArray(totalTargetSamples)
        var offset = 0
        val chunk = ShortArray(1024)

        try {
            audioRecord.startRecording()
            val deadline = System.currentTimeMillis() + durationMs + 500L
            while (isActive && offset < totalTargetSamples && System.currentTimeMillis() < deadline) {
                val read = audioRecord.read(chunk, 0, minOf(chunk.size, totalTargetSamples - offset))
                if (read > 0) {
                    chunk.copyInto(captured, destinationOffset = offset, startIndex = 0, endIndex = read)
                    offset += read
                } else {
                    delay(15)
                }
            }
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        } finally {
            try {
                audioRecord.stop()
            } catch (_: Exception) {}
            audioRecord.release()
        }

        if (offset < sampleRate / 2) {
            return@withContext Result.failure(IllegalStateException("Not enough voice audio captured"))
        }

        val validSamples = captured.copyOf(offset)
        val extracted = extractFeaturesFromPcm(validSamples, sampleRate, ownerName)
            ?: return@withContext Result.failure(IllegalStateException("Voice was too quiet. Please speak clearly."))

        Result.success(extracted)
    }

    companion object {
        /**
         * Pure-Kotlin DSP feature extraction for deterministic testing and real-time PCM analysis.
         */
        fun extractFeaturesFromPcm(
            pcm: ShortArray,
            sampleRate: Int = 16000,
            ownerName: String = "Malik"
        ): VoicePrint? {
            if (pcm.size < 1024) return null

            val frameSize = 512
            val hopSize = 256
            val pitches = mutableListOf<Float>()
            val zcrs = mutableListOf<Float>()
            val centroids = mutableListOf<Float>()
            val rmsValues = mutableListOf<Float>()

            var idx = 0
            while (idx + frameSize <= pcm.size) {
                val frame = FloatArray(frameSize) { i -> pcm[idx + i] / 32768f }
                var sumSq = 0f
                var zc = 0
                for (i in frame.indices) {
                    sumSq += frame[i] * frame[i]
                    if (i > 0 && ((frame[i] >= 0f && frame[i - 1] < 0f) || (frame[i] < 0f && frame[i - 1] >= 0f))) {
                        zc++
                    }
                }
                val rms = sqrt(sumSq / frameSize)
                if (rms > 0.015f) {
                    rmsValues.add(rms)
                    zcrs.add(zc.toFloat() / frameSize)
                    estimatePitchAutocorrelation(frame, sampleRate)?.let { pitches.add(it) }
                    estimateSpectralCentroid(frame, sampleRate)?.let { centroids.add(it) }
                }
                idx += hopSize
            }

            if (pitches.isEmpty() || rmsValues.isEmpty()) return null

            val medianPitch = pitches.sorted()[pitches.size / 2]
            val avgZcr = zcrs.average().toFloat()
            val avgCentroid = if (centroids.isNotEmpty()) centroids.average().toFloat() else medianPitch * 5.2f
            val avgRms = rmsValues.average().toFloat()

            return VoicePrint(
                ownerName = ownerName,
                fundamentalFreqHz = medianPitch,
                zeroCrossingRate = avgZcr,
                spectralCentroidHz = avgCentroid,
                rmsEnergy = avgRms,
                sampleCount = 1
            )
        }

        private fun estimatePitchAutocorrelation(frame: FloatArray, sampleRate: Int): Float? {
            val minLag = sampleRate / 340 // ~340 Hz upper bound
            val maxLag = sampleRate / 70  // ~70 Hz lower bound
            if (maxLag >= frame.size) return null

            var zeroLag = 0f
            for (i in frame.indices) zeroLag += frame[i] * frame[i]
            if (zeroLag <= 1e-6f) return null

            var bestLag = -1
            var bestCorr = 0f
            for (lag in minLag..maxLag) {
                var corr = 0f
                val limit = frame.size - lag
                for (i in 0 until limit) {
                    corr += frame[i] * frame[i + lag]
                }
                val norm = corr / zeroLag
                if (norm > bestCorr) {
                    bestCorr = norm
                    bestLag = lag
                }
            }

            return if (bestLag > 0 && bestCorr > 0.32f) {
                sampleRate.toFloat() / bestLag.toFloat()
            } else null
        }

        private fun estimateSpectralCentroid(frame: FloatArray, sampleRate: Int): Float? {
            // Evaluate DFT energy across key vocal frequency bins (150 Hz .. 3800 Hz)
            var weightedSum = 0.0
            var totalMag = 0.0
            val binStepHz = 120
            var freq = 180
            while (freq <= 3600) {
                var real = 0.0
                var imag = 0.0
                val omega = 2.0 * PI * freq / sampleRate
                for (n in frame.indices) {
                    val sample = frame[n].toDouble()
                    real += sample * cos(omega * n)
                    imag -= sample * sin(omega * n)
                }
                val mag = sqrt(real * real + imag * imag)
                weightedSum += freq * mag
                totalMag += mag
                freq += binStepHz
            }
            return if (totalMag > 1e-4) (weightedSum / totalMag).toFloat() else null
        }

        fun mergeVoicePrints(existing: VoicePrint?, incoming: VoicePrint): VoicePrint {
            if (existing == null) return incoming
            val n = existing.sampleCount.coerceAtLeast(1)
            val total = n + 1
            return VoicePrint(
                ownerName = incoming.ownerName.ifBlank { existing.ownerName },
                fundamentalFreqHz = (existing.fundamentalFreqHz * n + incoming.fundamentalFreqHz) / total,
                zeroCrossingRate = (existing.zeroCrossingRate * n + incoming.zeroCrossingRate) / total,
                spectralCentroidHz = (existing.spectralCentroidHz * n + incoming.spectralCentroidHz) / total,
                rmsEnergy = (existing.rmsEnergy * n + incoming.rmsEnergy) / total,
                sampleCount = total,
                updatedAt = System.currentTimeMillis()
            )
        }

        /**
         * Compares incoming acoustic VoicePrint against enrolled Owner (Malik) VoicePrint.
         * Uses pitch distance in semitones + spectral timbre centroid + zero-crossing rate.
         */
        fun matchVoicePrint(enrolledOwner: VoicePrint, sample: VoicePrint): VoiceMatchResult {
            val pitchRatio = (sample.fundamentalFreqHz.coerceAtLeast(50f) / enrolledOwner.fundamentalFreqHz.coerceAtLeast(50f)).toDouble()
            val semitoneDiff = abs(12.0 * ln(pitchRatio) / ln(2.0)).toFloat()
            // 2.5 semitones tolerance -> sharp drop-off beyond ~3.5 semitones
            val pitchScore = (1f - (semitoneDiff / 5.5f)).coerceIn(0f, 1f)

            val centroidDiffRatio = abs(sample.spectralCentroidHz - enrolledOwner.spectralCentroidHz) /
                enrolledOwner.spectralCentroidHz.coerceAtLeast(250f)
            val centroidScore = (1f - (centroidDiffRatio / 0.55f)).coerceIn(0f, 1f)

            val zcrDiff = abs(sample.zeroCrossingRate - enrolledOwner.zeroCrossingRate)
            val zcrScore = (1f - (zcrDiff / 0.08f)).coerceIn(0f, 1f)

            val similarity = (pitchScore * 0.55f + centroidScore * 0.30f + zcrScore * 0.15f).coerceIn(0f, 1f)
            val confidencePercent = (similarity * 100f).toInt().coerceIn(0, 100)
            val isOwner = similarity >= 0.70f

            return VoiceMatchResult(
                isOwner = isOwner,
                similarityScore = similarity,
                confidencePercent = confidencePercent,
                measuredSample = sample
            )
        }
    }
}
