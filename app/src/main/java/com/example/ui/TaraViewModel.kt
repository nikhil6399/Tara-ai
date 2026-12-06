package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.TaraApplication
import com.example.avatar3d.GlbModelLoader
import com.example.avatar3d.GlbModelStatus
import com.example.data.model.AvatarGender
import com.example.data.model.AvatarRenderMode
import com.example.data.model.AvatarState
import com.example.data.model.DailyReminder
import com.example.data.model.GeneratedImageItem
import com.example.data.model.GeneratedVideoItem
import com.example.data.model.ImageAspectRatio
import com.example.data.model.ImageStylePreset
import com.example.data.model.InstalledAppItem
import com.example.data.model.PhoneActionType
import com.example.data.model.TaraVoiceEmotion
import com.example.data.model.TaraVoiceProfile
import com.example.data.model.VideoMotionPreset
import com.example.data.model.VoiceStylePreset
import com.example.generation.VideoGenerationStage
import com.example.voice.MediaTriggerEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class TaraSection(val title: String) {
    ASSISTANT("TARA AI"),
    CHAT("AI Chat"),
    CLASSROOM("AI Live Classroom"),
    PHONE_CONTROL("Phone Control"),
    IMAGE_GEN("AI Photo"),
    VIDEO_GEN("AI Video"),
    PROFILE("Profile")
}

enum class ProfileTab(val label: String) {
    HISTORY("History"),
    MEMORY("Memory"),
    REMINDERS("Reminders"),
    VOICE("Voice"),
    AVATAR("Avatar"),
    PRIVACY("Privacy"),
    API("API")
}

class TaraViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as TaraApplication
    private val prefs = app.preferencesManager
    private val phoneManager = app.phoneAutomationManager
    private val imageGen = app.imageGenerator
    private val videoGen = app.videoGenerator
    private val orchestrator = app.voiceOrchestrator

    val voiceEngine = orchestrator.voiceEngine
    val speechRecognizer = orchestrator.speechRecognizer
    val animationStateMachine = orchestrator.animationStateMachine

    private val _currentSection = MutableStateFlow(TaraSection.ASSISTANT)
    val currentSection: StateFlow<TaraSection> = _currentSection.asStateFlow()

    private val _selectedProfileTab = MutableStateFlow(ProfileTab.HISTORY)
    val selectedProfileTab: StateFlow<ProfileTab> = _selectedProfileTab.asStateFlow()

    val avatarState = orchestrator.avatarState
    val emotionDirective = orchestrator.emotionDirective
    val liveTranscript = orchestrator.liveTranscript
    val chatMessages = orchestrator.chatMessages
    val memoryFacts = orchestrator.memoryFacts
    val dailyReminders = orchestrator.dailyReminders
    val lastActionStatus = orchestrator.lastActionStatus

    val speakerIdentity = orchestrator.speakerIdentity
    val isRecordingVoicePrint = orchestrator.isRecordingVoicePrint
    val enrolledVoicePrint = prefs.enrolledVoicePrint
    val ownerGuardEnabled = prefs.ownerGuardEnabled

    val voiceSettings = prefs.voiceSettings
    private val _isGeminiApiKeySaved = MutableStateFlow(prefs.hasGeminiApiKey())
    val isGeminiApiKeySaved: StateFlow<Boolean> = _isGeminiApiKeySaved.asStateFlow()
    private val _apiConnectionStatus = MutableStateFlow("")
    val apiConnectionStatus: StateFlow<String> = _apiConnectionStatus.asStateFlow()
    val voicePlaybackState = voiceEngine.playbackState
    val activeVoiceInfo = voiceEngine.activeVoiceInfo
    val ttsErrorMessage = voiceEngine.ttsErrorMessage
    val lastDetectedEmotion = voiceEngine.lastDetectedEmotion

    private val _glbModelStatus = MutableStateFlow<GlbModelStatus>(
        GlbModelStatus.RiggedPlaceholderActive(
            reason = "Inspecting 3D asset bundle..."
        )
    )
    val glbModelStatus: StateFlow<GlbModelStatus> = _glbModelStatus.asStateFlow()

    private val _isWalking = MutableStateFlow(false)
    val isWalking: StateFlow<Boolean> = _isWalking.asStateFlow()

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _isAccessibilityEnabled = MutableStateFlow(false)
    val isAccessibilityEnabled: StateFlow<Boolean> = _isAccessibilityEnabled.asStateFlow()

    private val _generatedImages = MutableStateFlow<List<GeneratedImageItem>>(emptyList())
    val generatedImages: StateFlow<List<GeneratedImageItem>> = _generatedImages.asStateFlow()

    private val _isGeneratingImage = MutableStateFlow(false)
    val isGeneratingImage: StateFlow<Boolean> = _isGeneratingImage.asStateFlow()

    private val _generatedVideos = MutableStateFlow<List<GeneratedVideoItem>>(emptyList())
    val generatedVideos: StateFlow<List<GeneratedVideoItem>> = _generatedVideos.asStateFlow()

    private val _videoGenStatus = MutableStateFlow<String?>(null)
    val videoGenStatus: StateFlow<String?> = _videoGenStatus.asStateFlow()

    private val _videoGenProgress = MutableStateFlow(0)
    val videoGenProgress: StateFlow<Int> = _videoGenProgress.asStateFlow()

    init {
        loadInstalledApps()
        checkAccessibility()
        inspectGlbModelAsset()

        viewModelScope.launch {
            orchestrator.mediaTriggers.collect { event ->
                when (event) {
                    is MediaTriggerEvent.GenerateImage -> {
                        generateImage(event.prompt, ImageStylePreset.REALISTIC_PORTRAIT, ImageAspectRatio.SQUARE)
                    }
                    is MediaTriggerEvent.GenerateVideo -> {
                        generateVideo(event.prompt, VideoMotionPreset.CINEMATIC_ORBIT)
                    }
                }
            }
        }
    }

    private fun inspectGlbModelAsset() {
        viewModelScope.launch(Dispatchers.IO) {
            _glbModelStatus.value = GlbModelLoader.inspectAsset(app)
        }
    }

    fun startAlwaysOnMic() = orchestrator.startAlwaysOnVoiceSystem()

    fun stopVoiceSystem() = orchestrator.stopBackgroundVoiceSystem()

    fun triggerLaunchHeartCheckIn() = orchestrator.triggerLaunchHeartCheckIn()

    fun enrollOwnerVoice(ownerName: String) = orchestrator.enrollOwnerVoice(ownerName)

    fun verifyCurrentSpeaker() = orchestrator.verifyCurrentSpeaker()

    fun clearOwnerVoicePrint() = prefs.clearOwnerVoicePrint()

    fun updateOwnerGuard(enabled: Boolean) = prefs.updateOwnerGuard(enabled)

    fun updateExpressiveAnimations(enabled: Boolean) = orchestrator.setExpressiveAnimationsEnabled(enabled)

    fun toggleWalking() {
        val next = !_isWalking.value
        _isWalking.value = next
        orchestrator.animationStateMachine.setWalkingEnabled(next)
    }

    fun setWalkingEnabled(enabled: Boolean) {
        _isWalking.value = enabled
        orchestrator.animationStateMachine.setWalkingEnabled(enabled)
    }

    fun activateMicListening() {
        if (voiceEngine.isSpeaking.value) {
            orchestrator.stopSpeakingAndListen()
        } else {
            orchestrator.startAlwaysOnVoiceSystem()
            orchestrator.setAvatarState(AvatarState.LISTENING)
        }
    }

    fun updateRenderMode(mode: AvatarRenderMode) = prefs.updateRenderMode(mode)

    fun selectSection(section: TaraSection) {
        _currentSection.value = section
    }

    fun openProfileWithTab(tab: ProfileTab = ProfileTab.HISTORY) {
        _selectedProfileTab.value = tab
        _currentSection.value = TaraSection.PROFILE
    }

    fun selectProfileTab(tab: ProfileTab) {
        _selectedProfileTab.value = tab
    }

    fun setInputText(text: String) {
        _inputText.value = text
    }

    fun checkAccessibility() {
        _isAccessibilityEnabled.value = phoneManager.isAccessibilityEnabled()
    }

    fun hasMicPermission(): Boolean = speechRecognizer.hasMicPermission()

    fun canDrawOverlays(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(app)
        } else true
    }

    fun openAccessibilitySettings() = phoneManager.openAccessibilitySettings()

    fun openOverlaySettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${app.packageName}")
                ).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
                app.startActivity(intent)
            } catch (_: Exception) {}
        }
    }

    fun openBatteryOptimizationSettings() {
        try {
            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            app.startActivity(intent)
        } catch (_: Exception) {}
    }

    fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            _installedApps.value = phoneManager.getInstalledApps()
        }
    }

    fun sendMessage(userText: String) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty()) return
        _inputText.value = ""
        orchestrator.processUserMessage(trimmed)
    }

    fun speakText(text: String) = orchestrator.speakWithAutoResume(text)

    fun stopSpeaking() = orchestrator.stopSpeakingAndListen()

    fun executePhoneAction(type: PhoneActionType, argument: String? = null) {
        val (_, message) = phoneManager.executePhoneAction(type, argument)
        orchestrator.setLastActionStatus(message)
        orchestrator.appendSystemMessage(message, executedAction = message)
    }

    fun addManualMemory(factText: String) = orchestrator.addManualMemory(factText)
    fun deleteMemory(id: String) = orchestrator.deleteMemory(id)

    fun addReminder(title: String, hour: Int, minute: Int, isDaily: Boolean = true) =
        orchestrator.addReminder(title, hour, minute, isDaily)

    fun toggleReminder(reminder: DailyReminder, enabled: Boolean) =
        orchestrator.toggleReminder(reminder, enabled)

    fun deleteReminder(id: String) = orchestrator.deleteReminder(id)

    fun generateImage(
        prompt: String,
        style: ImageStylePreset = ImageStylePreset.REALISTIC_PORTRAIT,
        aspectRatio: ImageAspectRatio = ImageAspectRatio.SQUARE
    ) {
        if (prompt.isBlank()) return
        _isGeneratingImage.value = true
        orchestrator.setAvatarState(AvatarState.THINKING)

        viewModelScope.launch {
            val result = imageGen.generateImage(prompt, style, aspectRatio)
            _isGeneratingImage.value = false
            orchestrator.setAvatarState(AvatarState.HAPPY)

            result.onSuccess { item ->
                _generatedImages.value = listOf(item) + _generatedImages.value
                orchestrator.appendAssistantMessage("Aapki AI image taiyaar hai: \"$prompt\"!")
            }.onFailure { err ->
                orchestrator.appendSystemMessage("Image generate nahi ho paayi: ${err.message}")
            }
        }
    }

    fun saveImageToGallery(item: GeneratedImageItem, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val result = imageGen.downloadAndSaveImageToGallery(item.imageUrl, item.prompt)
            result.onSuccess { onResult("Image saved to Pictures/TaraAI!") }
                .onFailure { onResult("Failed to save: ${it.message}") }
        }
    }

    fun generateVideo(
        prompt: String,
        motion: VideoMotionPreset = VideoMotionPreset.CINEMATIC_ORBIT
    ) {
        if (prompt.isBlank()) return
        _videoGenProgress.value = 5
        _videoGenStatus.value = "Starting generation..."

        viewModelScope.launch {
            videoGen.generateVideo(prompt, motion).collect { stage ->
                when (stage) {
                    is VideoGenerationStage.Progress -> {
                        _videoGenProgress.value = stage.percent
                        _videoGenStatus.value = stage.statusText
                    }
                    is VideoGenerationStage.Complete -> {
                        _videoGenProgress.value = 100
                        _videoGenStatus.value = null
                        _generatedVideos.value = listOf(stage.videoItem) + _generatedVideos.value
                        orchestrator.appendAssistantMessage("Aapka AI Video preview taiyaar hai: \"$prompt\"!")
                    }
                    is VideoGenerationStage.Error -> {
                        _videoGenStatus.value = null
                        _videoGenProgress.value = 0
                    }
                }
            }
        }
    }

    fun switchAvatarGender(gender: AvatarGender) {
        prefs.updateAvatarGender(gender)
        orchestrator.setAvatarState(AvatarState.HAPPY)
        val greeting = if (gender == AvatarGender.FEMALE) {
            "Namaste! Main TARA hoon. Boliye, main kaise madad kar sakti hoon?"
        } else {
            "Namaste! Main TARUN hoon. Bataiye kya karna hai?"
        }
        speakText(greeting)
    }

    fun updateVoiceStyle(style: VoiceStylePreset) {
        prefs.updateVoiceStyle(style)
        speechRecognizer.updateLanguage(style.localeTag)
        if (speechRecognizer.hasMicPermission()) {
            orchestrator.startAlwaysOnVoiceSystem()
        }
        speakText("Namaste! Now speaking in ${style.displayName} vocal style.")
    }

    fun updateSpeechRate(rate: Float) = prefs.updateSpeechRate(rate)
    fun updatePitch(pitch: Float) = prefs.updatePitch(pitch)

    fun updateVolume(volume: Float) {
        prefs.updateVolume(volume)
        voiceEngine.setLiveVolume(volume)
    }

    fun updateEmotionIntensity(intensity: Float) = prefs.updateEmotionIntensity(intensity)

    fun updateOnlineVoiceMode(enabled: Boolean) = prefs.updateOnlineVoiceMode(enabled)

    fun saveGeminiApiKey(apiKey: String) {
        prefs.updateGeminiApiKey(apiKey)
        _isGeminiApiKeySaved.value = prefs.hasGeminiApiKey()
        _apiConnectionStatus.value = if (_isGeminiApiKeySaved.value) "API key is saved on this device." else "API key cleared."
    }

    fun clearGeminiApiKey() {
        prefs.clearGeminiApiKey()
        _isGeminiApiKeySaved.value = false
        _apiConnectionStatus.value = "API key removed from this device."
    }

    fun testGeminiApiKey(apiKey: String = "") {
        val keyToTest = apiKey.trim().ifBlank { prefs.getGeminiApiKey() }
        viewModelScope.launch(Dispatchers.IO) {
            _apiConnectionStatus.value = "Testing Gemini connection..."
            _apiConnectionStatus.value = orchestrator.testGeminiApiKey(keyToTest)
        }
    }

    fun updateTaraVoiceProfile(profile: TaraVoiceProfile) {
        prefs.updateTaraVoiceProfile(profile)
        val langHi = prefs.voiceSettings.value.languageCode.startsWith("hi")
        val preview = if (langHi) {
            "Namaste! Main TARA hoon. Ab aap meri ${profile.displayName} aawaaz sun rahe hain."
        } else {
            "Hello! I am TARA, speaking with the ${profile.displayName} voice."
        }
        orchestrator.speakWithAutoResume(
            text = preview,
            targetState = AvatarState.HAPPY,
            speechStyle = "warm",
            emotion = "happy",
            explicitVoiceEmotion = TaraVoiceEmotion.HAPPY
        )
    }

    fun previewEmotionQualityTest(emotion: TaraVoiceEmotion) =
        orchestrator.previewEmotionQualityTest(emotion)

    fun pauseVoicePlayback() = orchestrator.pauseVoicePlayback()
    fun resumeVoicePlayback() = orchestrator.resumeVoicePlayback()

    fun updateLanguage(lang: String) {
        prefs.updateLanguage(lang)
        speechRecognizer.updateLanguage(lang)
        if (speechRecognizer.hasMicPermission()) {
            orchestrator.startAlwaysOnVoiceSystem()
        }
    }

    fun updateWakeWordEnabled(enabled: Boolean) {
        prefs.updateWakeWordEnabled(enabled)
        if (enabled) orchestrator.startAlwaysOnVoiceSystem() else orchestrator.stopBackgroundVoiceSystem()
    }

    fun updateCrossAppAssist(enabled: Boolean) = prefs.updateCrossAppAssist(enabled)
    fun updateInterruptible(interruptible: Boolean) = prefs.updateInterruptible(interruptible)

    fun testExpression(state: AvatarState) {
        orchestrator.setAvatarState(state)
        viewModelScope.launch {
            delay(2800)
            orchestrator.setAvatarState(AvatarState.LISTENING)
        }
    }

    fun clearHistory() = orchestrator.clearHistory()

    fun clearAllData() {
        prefs.clearAllData()
        orchestrator.clearAllLocalDb()
        _generatedImages.value = emptyList()
        _generatedVideos.value = emptyList()
    }
}
