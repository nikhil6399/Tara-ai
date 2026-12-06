package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.AvatarGender
import com.example.data.model.AvatarRenderMode
import com.example.data.model.TaraVoiceProfile
import com.example.data.model.VoiceSettings
import com.example.data.model.VoiceStylePreset
import com.example.voice.VoicePrint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class TaraPreferencesManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("tara_ai_prefs", Context.MODE_PRIVATE)

    private val _voiceSettings = MutableStateFlow(loadVoiceSettings())
    val voiceSettings: StateFlow<VoiceSettings> = _voiceSettings.asStateFlow()

    private val _enrolledVoicePrint = MutableStateFlow(loadOwnerVoicePrint())
    val enrolledVoicePrint: StateFlow<VoicePrint?> = _enrolledVoicePrint.asStateFlow()

    private val _ownerGuardEnabled = MutableStateFlow(prefs.getBoolean(KEY_OWNER_GUARD, false))
    val ownerGuardEnabled: StateFlow<Boolean> = _ownerGuardEnabled.asStateFlow()

    fun getGeminiApiKey(): String = prefs.getString(KEY_GEMINI_API_KEY, "").orEmpty()

    fun hasGeminiApiKey(): Boolean = getGeminiApiKey().isNotBlank()

    fun updateGeminiApiKey(apiKey: String) {
        prefs.edit().putString(KEY_GEMINI_API_KEY, apiKey.trim()).apply()
    }

    fun clearGeminiApiKey() {
        prefs.edit().remove(KEY_GEMINI_API_KEY).apply()
    }

    fun updateAvatarGender(gender: AvatarGender) {
        val currentProfile = _voiceSettings.value.taraVoiceProfile
        val nextProfile = if (gender == AvatarGender.MALE) {
            TaraVoiceProfile.TARUN_PUCK
        } else if (!currentProfile.isFemale) {
            TaraVoiceProfile.TARA_SULAFAT
        } else {
            currentProfile
        }
        prefs.edit()
            .putString(KEY_AVATAR_GENDER, gender.name)
            .putString(KEY_TARA_VOICE_PROFILE, nextProfile.name)
            .apply()
        _voiceSettings.value = _voiceSettings.value.copy(
            avatarGender = gender,
            taraVoiceProfile = nextProfile
        )
    }

    fun updateVoiceStyle(style: VoiceStylePreset) {
        prefs.edit()
            .putString(KEY_VOICE_STYLE, style.name)
            .putString(KEY_TARA_VOICE_PROFILE, style.mappedTaraVoice.name)
            .putFloat(KEY_SPEECH_RATE, style.defaultRate)
            .putFloat(KEY_SPEECH_PITCH, style.defaultPitch)
            .putString(KEY_LANGUAGE, style.localeTag)
            .apply()
        _voiceSettings.value = _voiceSettings.value.copy(
            voiceStyle = style,
            taraVoiceProfile = style.mappedTaraVoice,
            speechRate = style.defaultRate,
            pitch = style.defaultPitch,
            languageCode = style.localeTag
        )
    }

    fun updateTaraVoiceProfile(profile: TaraVoiceProfile) {
        prefs.edit().putString(KEY_TARA_VOICE_PROFILE, profile.name).apply()
        _voiceSettings.value = _voiceSettings.value.copy(taraVoiceProfile = profile)
    }

    fun updateSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.6f, 1.6f)
        prefs.edit().putFloat(KEY_SPEECH_RATE, clamped).apply()
        _voiceSettings.value = _voiceSettings.value.copy(speechRate = clamped)
    }

    fun updatePitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.7f, 1.4f)
        prefs.edit().putFloat(KEY_SPEECH_PITCH, clamped).apply()
        _voiceSettings.value = _voiceSettings.value.copy(pitch = clamped)
    }

    fun updateVolume(volume: Float) {
        val clamped = volume.coerceIn(0.1f, 1.0f)
        prefs.edit().putFloat(KEY_VOICE_VOLUME, clamped).apply()
        _voiceSettings.value = _voiceSettings.value.copy(volume = clamped)
    }

    fun updateEmotionIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(0.2f, 1.0f)
        prefs.edit().putFloat(KEY_EMOTION_INTENSITY, clamped).apply()
        _voiceSettings.value = _voiceSettings.value.copy(emotionIntensity = clamped)
    }

    fun updateOnlineVoiceMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ONLINE_VOICE_MODE, enabled).apply()
        _voiceSettings.value = _voiceSettings.value.copy(onlineVoiceMode = enabled)
    }

    fun updateLanguage(lang: String) {
        prefs.edit().putString(KEY_LANGUAGE, lang).apply()
        _voiceSettings.value = _voiceSettings.value.copy(languageCode = lang)
    }

    fun updateWakeWordEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WAKE_WORD_ENABLED, enabled).apply()
        _voiceSettings.value = _voiceSettings.value.copy(wakeWordEnabled = enabled)
    }

    fun updateCrossAppAssist(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CROSS_APP_ASSIST, enabled).apply()
        _voiceSettings.value = _voiceSettings.value.copy(crossAppAssistEnabled = enabled)
    }

    fun updateInterruptible(interruptible: Boolean) {
        prefs.edit().putBoolean(KEY_INTERRUPTIBLE, interruptible).apply()
        _voiceSettings.value = _voiceSettings.value.copy(interruptible = interruptible)
    }

    fun updateExpressiveAnimations(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_EXPRESSIVE_ANIMATIONS, enabled).apply()
        _voiceSettings.value = _voiceSettings.value.copy(expressiveAnimationsEnabled = enabled)
    }

    fun updateRenderMode(mode: AvatarRenderMode) {
        prefs.edit().putString(KEY_RENDER_MODE, mode.name).apply()
        _voiceSettings.value = _voiceSettings.value.copy(renderMode = mode)
    }

    fun saveOwnerVoicePrint(voicePrint: VoicePrint) {
        prefs.edit()
            .putBoolean(KEY_VP_ENROLLED, true)
            .putString(KEY_VP_OWNER_NAME, voicePrint.ownerName)
            .putFloat(KEY_VP_PITCH, voicePrint.fundamentalFreqHz)
            .putFloat(KEY_VP_ZCR, voicePrint.zeroCrossingRate)
            .putFloat(KEY_VP_CENTROID, voicePrint.spectralCentroidHz)
            .putFloat(KEY_VP_RMS, voicePrint.rmsEnergy)
            .putInt(KEY_VP_COUNT, voicePrint.sampleCount)
            .putLong(KEY_VP_UPDATED, voicePrint.updatedAt)
            .apply()
        _enrolledVoicePrint.value = voicePrint
    }

    fun clearOwnerVoicePrint() {
        prefs.edit()
            .remove(KEY_VP_ENROLLED)
            .remove(KEY_VP_OWNER_NAME)
            .remove(KEY_VP_PITCH)
            .remove(KEY_VP_ZCR)
            .remove(KEY_VP_CENTROID)
            .remove(KEY_VP_RMS)
            .remove(KEY_VP_COUNT)
            .remove(KEY_VP_UPDATED)
            .apply()
        _enrolledVoicePrint.value = null
    }

    fun updateOwnerGuard(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_OWNER_GUARD, enabled).apply()
        _ownerGuardEnabled.value = enabled
    }

    fun clearAllData() {
        prefs.edit().clear().apply()
        _voiceSettings.value = VoiceSettings()
        _enrolledVoicePrint.value = null
        _ownerGuardEnabled.value = false
    }

    private fun loadOwnerVoicePrint(): VoicePrint? {
        if (!prefs.getBoolean(KEY_VP_ENROLLED, false)) return null
        return VoicePrint(
            ownerName = prefs.getString(KEY_VP_OWNER_NAME, "User") ?: "User",
            fundamentalFreqHz = prefs.getFloat(KEY_VP_PITCH, 140f),
            zeroCrossingRate = prefs.getFloat(KEY_VP_ZCR, 0.08f),
            spectralCentroidHz = prefs.getFloat(KEY_VP_CENTROID, 1100f),
            rmsEnergy = prefs.getFloat(KEY_VP_RMS, 0.1f),
            sampleCount = prefs.getInt(KEY_VP_COUNT, 1),
            updatedAt = prefs.getLong(KEY_VP_UPDATED, 0L)
        )
    }

    private fun loadVoiceSettings(): VoiceSettings {
        val genderStr = prefs.getString(KEY_AVATAR_GENDER, AvatarGender.FEMALE.name)
        val gender = try { AvatarGender.valueOf(genderStr ?: AvatarGender.FEMALE.name) } catch (_: Exception) { AvatarGender.FEMALE }

        val styleStr = prefs.getString(KEY_VOICE_STYLE, VoiceStylePreset.DEEPIKA_STYLE.name)
        val style = try { VoiceStylePreset.valueOf(styleStr ?: VoiceStylePreset.DEEPIKA_STYLE.name) } catch (_: Exception) { VoiceStylePreset.DEEPIKA_STYLE }

        val voiceProfileStr = prefs.getString(KEY_TARA_VOICE_PROFILE, TaraVoiceProfile.TARA_SULAFAT.name)
        val voiceProfile = try {
            TaraVoiceProfile.valueOf(voiceProfileStr ?: TaraVoiceProfile.TARA_SULAFAT.name)
        } catch (_: Exception) {
            TaraVoiceProfile.TARA_SULAFAT
        }

        val renderStr = prefs.getString(KEY_RENDER_MODE, AvatarRenderMode.SKELETAL_3D.name)
        val renderMode = try { AvatarRenderMode.valueOf(renderStr ?: AvatarRenderMode.SKELETAL_3D.name) } catch (_: Exception) { AvatarRenderMode.SKELETAL_3D }

        return VoiceSettings(
            avatarGender = gender,
            voiceStyle = style,
            taraVoiceProfile = voiceProfile,
            speechRate = prefs.getFloat(KEY_SPEECH_RATE, style.defaultRate),
            pitch = prefs.getFloat(KEY_SPEECH_PITCH, if (gender == AvatarGender.FEMALE) style.defaultPitch else 0.90f),
            volume = prefs.getFloat(KEY_VOICE_VOLUME, 1.0f).coerceIn(0.1f, 1.0f),
            emotionIntensity = prefs.getFloat(KEY_EMOTION_INTENSITY, 0.80f).coerceIn(0.2f, 1.0f),
            onlineVoiceMode = prefs.getBoolean(KEY_ONLINE_VOICE_MODE, true),
            languageCode = prefs.getString(KEY_LANGUAGE, style.localeTag) ?: style.localeTag,
            wakeWordEnabled = prefs.getBoolean(KEY_WAKE_WORD_ENABLED, true),
            interruptible = prefs.getBoolean(KEY_INTERRUPTIBLE, true),
            crossAppAssistEnabled = prefs.getBoolean(KEY_CROSS_APP_ASSIST, true),
            expressiveAnimationsEnabled = prefs.getBoolean(KEY_EXPRESSIVE_ANIMATIONS, true),
            renderMode = renderMode
        )
    }

    companion object {
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_AVATAR_GENDER = "avatar_gender"
        private const val KEY_VOICE_STYLE = "voice_style"
        private const val KEY_TARA_VOICE_PROFILE = "tara_voice_profile"
        private const val KEY_SPEECH_RATE = "speech_rate"
        private const val KEY_SPEECH_PITCH = "speech_pitch"
        private const val KEY_VOICE_VOLUME = "voice_volume"
        private const val KEY_EMOTION_INTENSITY = "emotion_intensity"
        private const val KEY_ONLINE_VOICE_MODE = "online_voice_mode"
        private const val KEY_LANGUAGE = "language_code"
        private const val KEY_WAKE_WORD_ENABLED = "wake_word_enabled"
        private const val KEY_CROSS_APP_ASSIST = "cross_app_assist"
        private const val KEY_INTERRUPTIBLE = "interruptible"
        private const val KEY_EXPRESSIVE_ANIMATIONS = "expressive_animations_enabled"
        private const val KEY_RENDER_MODE = "avatar_render_mode"

        private const val KEY_VP_ENROLLED = "vp_enrolled"
        private const val KEY_VP_OWNER_NAME = "vp_owner_name"
        private const val KEY_VP_PITCH = "vp_pitch"
        private const val KEY_VP_ZCR = "vp_zcr"
        private const val KEY_VP_CENTROID = "vp_centroid"
        private const val KEY_VP_RMS = "vp_rms"
        private const val KEY_VP_COUNT = "vp_count"
        private const val KEY_VP_UPDATED = "vp_updated"
        private const val KEY_OWNER_GUARD = "owner_guard_enabled"
    }
}
