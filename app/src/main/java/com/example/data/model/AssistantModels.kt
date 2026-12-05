package com.example.data.model

import java.util.UUID

enum class AvatarGender(val displayName: String, val assistantName: String) {
    FEMALE("Tara (Female)", "Tara"),
    MALE("Tarun (Male)", "Tarun")
}

/**
 * 10-state single-active Animation State Machine for TARA AI.
 */
enum class AvatarState {
    IDLE,
    LISTENING,
    THINKING,
    TALKING,
    HAPPY,
    SAD,
    ANGRY,
    SURPRISED,
    EMPATHETIC,
    EXPLAINING
}

/**
 * 9 conversational tone emotions returned by Gemini structured JSON.
 */
enum class TaraEmotion(val wireName: String, val targetState: AvatarState) {
    HAPPY("happy", AvatarState.HAPPY),
    SAD("sad", AvatarState.SAD),
    ANGRY("angry", AvatarState.ANGRY),
    SURPRISED("surprised", AvatarState.SURPRISED),
    CURIOUS("curious", AvatarState.LISTENING),
    THINKING("thinking", AvatarState.THINKING),
    CALM("calm", AvatarState.IDLE),
    EMPATHETIC("empathetic", AvatarState.EMPATHETIC),
    EXPLAINING("explaining", AvatarState.EXPLAINING);

    companion object {
        fun fromWireName(raw: String?): TaraEmotion {
            val clean = raw?.trim()?.lowercase() ?: return CALM
            return entries.firstOrNull { it.wireName == clean } ?: CALM
        }
    }
}

data class EmotionAnimationDirective(
    val emotion: String = "calm",
    val gesture: String = "gentle_nod",
    val intensity: Float = 0.70f,
    val speechStyle: String = "warm"
) {
    fun toTaraEmotion(): TaraEmotion = TaraEmotion.fromWireName(emotion)
}

enum class AvatarRenderMode(val label: String, val description: String) {
    REFERENCE_VIDEO(
        label = "Companion Video",
        description = "Animated reference companion video"
    ),
    SKELETAL_3D(
        label = "Interactive 3D GLB",
        description = "Full-body textured, rigged & morph-targeted 3D GLB character"
    )
}

enum class TaraVoiceEmotion(
    val displayName: String,
    val description: String,
    val styleCue: String,
    val audioTag: String
) {
    HAPPY("Happy", "Cheerful, bright and lively", "cheerful, bright, smiling and lively", "[cheerfully]"),
    CARING("Caring", "Gentle, warm and comforting", "extremely gentle, warm, affectionate and comforting", "[warmly]"),
    EXCITED("Excited", "Energetic and enthusiastic", "bright, energetic and enthusiastically delighted", "[excited]"),
    SAD("Sad", "Soft and empathetic", "soft-spoken, tender and deeply empathetic", "[softly]"),
    SURPRISED("Surprised", "Expressive and natural", "naturally surprised, expressive and animated", "[surprised]"),
    CURIOUS("Curious", "Interested and engaging", "curious, genuinely interested and engaging", "[curiously]"),
    THINKING("Thinking", "Thoughtful with natural pauses", "thoughtful, reflective with natural brief pauses", "[thoughtfully]"),
    CALM("Calm", "Peaceful and soothing", "peaceful, relaxed, calm and soothing", "[calmly]"),
    PLAYFUL("Playful", "Cute and friendly", "cute, lighthearted, playful and friendly", "[playfully]"),
    EXPLAINING("Explaining", "Clear and confident", "clear, articulate, steady and helpful", "[clearly]")
}

enum class TaraVoiceProfile(
    val geminiVoiceName: String,
    val displayName: String,
    val description: String,
    val isFemale: Boolean = true
) {
    TARA_SULAFAT(
        geminiVoiceName = "Sulafat",
        displayName = "TARA Original (Sulafat)",
        description = "Warm, sweet, affectionate Indian companion voice (Default)",
        isFemale = true
    ),
    TARA_ACHERNAR(
        geminiVoiceName = "Achernar",
        displayName = "TARA Soft (Achernar)",
        description = "Soft, gentle, delicate higher-pitch voice",
        isFemale = true
    ),
    TARA_LEDA(
        geminiVoiceName = "Leda",
        displayName = "TARA Cute (Leda)",
        description = "Youthful, cute, bright conversational voice",
        isFemale = true
    ),
    TARA_DESPINA(
        geminiVoiceName = "Despina",
        displayName = "TARA Smooth (Despina)",
        description = "Smooth, calm, silky soothing delivery",
        isFemale = true
    ),
    TARA_AOEDE(
        geminiVoiceName = "Aoede",
        displayName = "TARA Breezy (Aoede)",
        description = "Breezy, natural, effortless human warmth",
        isFemale = true
    ),
    TARA_CALLIRRHOE(
        geminiVoiceName = "Callirrhoe",
        displayName = "TARA Friendly (Callirrhoe)",
        description = "Easy-going, expressive friendly tone",
        isFemale = true
    ),
    TARA_ZEPHYR(
        geminiVoiceName = "Zephyr",
        displayName = "TARA Bright (Zephyr)",
        description = "Bright, crisp Hindi & English articulation",
        isFemale = true
    ),
    TARUN_PUCK(
        geminiVoiceName = "Puck",
        displayName = "TARUN Male (Puck)",
        description = "Friendly natural male assistant voice",
        isFemale = false
    );

    companion object {
        fun femaleProfiles(): List<TaraVoiceProfile> = entries.filter { it.isFemale }
    }
}

enum class VoicePlaybackState {
    IDLE,
    GENERATING,
    PLAYING,
    PAUSED,
    ERROR
}

enum class VoiceStylePreset(
    val displayName: String,
    val subtitle: String,
    val localeTag: String,
    val defaultRate: Float,
    val defaultPitch: Float,
    val mappedTaraVoice: TaraVoiceProfile
) {
    DEEPIKA_STYLE(
        displayName = "TARA Warm (Indian Style)",
        subtitle = "Warm sweet Indian melodious companion",
        localeTag = "hi-IN",
        defaultRate = 0.96f,
        defaultPitch = 1.05f,
        mappedTaraVoice = TaraVoiceProfile.TARA_SULAFAT
    ),
    SIRI_CLASSIC(
        displayName = "TARA Crisp (Classic Style)",
        subtitle = "Clear balanced assistant cadence",
        localeTag = "en-US",
        defaultRate = 1.00f,
        defaultPitch = 1.04f,
        mappedTaraVoice = TaraVoiceProfile.TARA_ZEPHYR
    ),
    EMMA_LIFELIKE(
        displayName = "TARA Cute (Lifelike)",
        subtitle = "Sweet conversational charm",
        localeTag = "hi-IN",
        defaultRate = 1.02f,
        defaultPitch = 1.08f,
        mappedTaraVoice = TaraVoiceProfile.TARA_LEDA
    ),
    XANIA_MELODIC(
        displayName = "TARA Soft (Melodic)",
        subtitle = "Soft soulful gentle cadence",
        localeTag = "hi-IN",
        defaultRate = 0.92f,
        defaultPitch = 1.06f,
        mappedTaraVoice = TaraVoiceProfile.TARA_ACHERNAR
    )
}

enum class MessageSender {
    USER,
    ASSISTANT,
    SYSTEM
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val sender: MessageSender,
    val timestamp: Long = System.currentTimeMillis(),
    val executedAction: String? = null,
    val emotionTag: String? = null,
    val suggestedActions: List<String> = emptyList()
)

data class MemoryFact(
    val id: String = UUID.randomUUID().toString(),
    val fact: String,
    val category: String = "Personal",
    val timestamp: Long = System.currentTimeMillis()
)

data class DailyReminder(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val hour: Int,
    val minute: Int,
    val isDaily: Boolean = true,
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

data class VoiceSettings(
    val avatarGender: AvatarGender = AvatarGender.FEMALE,
    val voiceStyle: VoiceStylePreset = VoiceStylePreset.DEEPIKA_STYLE,
    val taraVoiceProfile: TaraVoiceProfile = TaraVoiceProfile.TARA_SULAFAT,
    val speechRate: Float = 0.96f,
    val pitch: Float = 1.05f,
    val volume: Float = 1.0f,
    val emotionIntensity: Float = 0.80f,
    val onlineVoiceMode: Boolean = false,
    val languageCode: String = "hi-IN",
    val wakeWordEnabled: Boolean = true,
    val wakeWord: String = "Tara",
    val interruptible: Boolean = true,
    val autoListenAfterSpeaking: Boolean = true,
    val crossAppAssistEnabled: Boolean = true,
    val expressiveAnimationsEnabled: Boolean = true,
    val renderMode: AvatarRenderMode = AvatarRenderMode.SKELETAL_3D
)

enum class PhoneActionType {
    OPEN_APP,
    GO_BACK,
    GO_HOME,
    GO_RECENTS,
    OPEN_NOTIFICATIONS,
    OPEN_QUICK_SETTINGS,
    TOGGLE_FLASHLIGHT,
    VOLUME_UP,
    VOLUME_DOWN,
    SET_ALARM,
    SET_REMINDER,
    OPEN_CAMERA,
    OPEN_GALLERY,
    OPEN_SETTINGS,
    OPEN_DIALER,
    MEDIA_PLAY_PAUSE,
    MEDIA_PLAY,
    MEDIA_PAUSE,
    MEDIA_NEXT,
    MEDIA_PREVIOUS,
    SEARCH_AND_PLAY,
    CLICK_ON_SCREEN,
    READ_SCREEN,
    SCROLL_DOWN,
    SCROLL_UP,
    SWITCH_VOICE_STYLE
}

data class PhoneCommand(
    val type: PhoneActionType,
    val title: String,
    val description: String,
    val targetPackage: String? = null,
    val argument: String? = null,
    val targetAppName: String? = null
)

data class InstalledAppItem(
    val name: String,
    val packageName: String,
    val isSystemApp: Boolean = false
)

enum class ImageAspectRatio(val label: String, val ratio: Float, val apiRatio: String) {
    SQUARE("1:1 Square", 1.0f, "1:1"),
    PORTRAIT("9:16 Story", 9f / 16f, "9:16"),
    LANDSCAPE("16:9 Banner", 16f / 9f, "16:9"),
    STANDARD("4:3 Standard", 4f / 3f, "4:3")
}

enum class ImageStylePreset(val label: String, val promptSuffix: String) {
    REALISTIC_PORTRAIT("Realistic Portrait", ", photorealistic 8k studio portrait, cinematic lighting, ultra-detailed skin texture"),
    INDIAN_ETHNIC("Indian Heritage", ", magnificent Indian traditional royal aesthetics, intricate silk and gold embroidery, rich cultural atmosphere"),
    CYBERPUNK("Cyberpunk Futuristic", ", cyberpunk 2077 aesthetic, volumetric neon cyan and magenta lights, futuristic high-tech city"),
    ARTISTIC_PAINTING("Artistic Canvas", ", oil painting masterpiece, expressive dramatic brush strokes, fine art gallery style"),
    WALLPAPER_3D("3D Wallpaper", ", ultra-detailed 3D octane render, glossy futuristic glass and luminous crystal, 8k resolution"),
    ANIME_ILLUSTRATION("Anime Style", ", high quality modern anime concept art, vibrant colors, makoto shinkai lighting")
}

data class GeneratedImageItem(
    val id: String = UUID.randomUUID().toString(),
    val prompt: String,
    val style: ImageStylePreset,
    val aspectRatio: ImageAspectRatio,
    val imageUrl: String,
    val localFilePath: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

enum class VideoMotionPreset(val label: String, val description: String) {
    CINEMATIC_ORBIT("Cinematic Orbit", "Smooth 360 degree slow camera rotation"),
    SLOW_ZOOM("Gentle Zoom In", "Dramatic cinematic focal push towards subject"),
    AVATAR_SPEAKING("Avatar Dialogue", "Natural blinking, speaking and head nods"),
    DRONE_SWEEP("Drone Flyover", "Expansive panoramic cinematic glide")
}

data class GeneratedVideoItem(
    val id: String = UUID.randomUUID().toString(),
    val prompt: String,
    val motionPreset: VideoMotionPreset,
    val videoUrl: String,
    val durationSeconds: Int = 5,
    val progressPercent: Int = 100,
    val isReady: Boolean = true,
    val timestamp: Long = System.currentTimeMillis()
)
