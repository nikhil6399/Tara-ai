package com.example.voice

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.automation.PhoneAutomationManager
import com.example.automation.ReminderScheduler
import com.example.avatar3d.TaraAnimationStateMachine
import com.example.brain.BrainResult
import com.example.brain.GeminiBrainService
import com.example.brain.TaraPersonality
import com.example.data.local.ChatMessageEntity
import com.example.data.local.DailyReminderEntity
import com.example.data.local.MemoryFactEntity
import com.example.data.local.TaraDao
import com.example.data.model.AvatarGender
import com.example.data.model.AvatarState
import com.example.data.model.ChatMessage
import com.example.data.model.DailyReminder
import com.example.data.model.EmotionAnimationDirective
import com.example.data.model.MemoryFact
import com.example.data.model.MessageSender
import com.example.data.model.PhoneActionType
import com.example.data.model.TaraVoiceEmotion
import com.example.data.preferences.TaraPreferencesManager
import com.example.service.TaraVoiceService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class MediaTriggerEvent {
    data class GenerateImage(val prompt: String) : MediaTriggerEvent()
    data class GenerateVideo(val prompt: String) : MediaTriggerEvent()
}

class TaraVoiceOrchestrator(
    private val context: Context,
    private val prefs: TaraPreferencesManager,
    private val phoneManager: PhoneAutomationManager,
    private val brain: GeminiBrainService,
    private val taraDao: TaraDao,
    private val reminderScheduler: ReminderScheduler
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val voiceEngine = TaraVoiceEngine(context, scope) { prefs.getGeminiApiKey() }
    val biometricManager = VoiceBiometricManager(context)
    val animationStateMachine = TaraAnimationStateMachine()

    private val _isAppInForeground = MutableStateFlow(true)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    val avatarState: StateFlow<AvatarState> = animationStateMachine.currentState
    val emotionDirective: StateFlow<EmotionAnimationDirective> = animationStateMachine.currentDirective

    private val _liveTranscript = MutableStateFlow("")
    val liveTranscript: StateFlow<String> = _liveTranscript.asStateFlow()

    private val _speakerIdentity = MutableStateFlow(initialSpeakerState())
    val speakerIdentity: StateFlow<SpeakerIdentityState> = _speakerIdentity.asStateFlow()

    private val _isRecordingVoicePrint = MutableStateFlow(false)
    val isRecordingVoicePrint: StateFlow<Boolean> = _isRecordingVoicePrint.asStateFlow()

    val chatMessages: StateFlow<List<ChatMessage>> = taraDao.observeMessages()
        .map { list -> list.map { it.toModel() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val memoryFacts: StateFlow<List<MemoryFact>> = taraDao.observeMemories()
        .map { list -> list.map { it.toModel() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val dailyReminders: StateFlow<List<DailyReminder>> = taraDao.observeReminders()
        .map { list -> list.map { it.toModel() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _lastActionStatus = MutableStateFlow<String?>(null)
    val lastActionStatus: StateFlow<String?> = _lastActionStatus.asStateFlow()

    private val _mediaTriggers = MutableSharedFlow<MediaTriggerEvent>(extraBufferCapacity = 4)
    val mediaTriggers: SharedFlow<MediaTriggerEvent> = _mediaTriggers.asSharedFlow()

    private var wakeHandledThisCycle = false
    private var hasTriggeredLaunchCheckIn = false

    val speechRecognizer = TaraSpeechRecognizer(
        context = context,
        coroutineScope = scope,
        onWakeWordDetected = { remaining ->
            handleWakeWord(remaining)
        },
        onFinalSpeechResult = { text ->
            handleRecognizedUtterance(text)
        },
        onPartialSpeechResult = { partial ->
            _liveTranscript.value = partial
            if (avatarState.value == AvatarState.IDLE) {
                animationStateMachine.transitionTo(AvatarState.LISTENING)
            }
        }
    )

    init {
        animationStateMachine.setExpressiveAnimationsEnabled(
            prefs.voiceSettings.value.expressiveAnimationsEnabled
        )
        scope.launch(Dispatchers.IO) {
            if (taraDao.getAllMessages().isEmpty()) {
                val greeting = if (prefs.voiceSettings.value.avatarGender == AvatarGender.FEMALE) {
                    TaraPersonality.INTRO_MESSAGE_FEMALE
                } else {
                    TaraPersonality.INTRO_MESSAGE_MALE
                }
                taraDao.insertMessage(
                    ChatMessageEntity.fromModel(
                        ChatMessage(text = greeting, sender = MessageSender.ASSISTANT)
                    )
                )
            }
            taraDao.getEnabledReminders().forEach {
                reminderScheduler.scheduleReminder(it.toModel())
            }
        }
    }

    private fun initialSpeakerState(): SpeakerIdentityState {
        val enrolled = prefs.enrolledVoicePrint.value
        return if (enrolled != null) {
            SpeakerIdentityState(
                status = SpeakerStatus.OWNER_VERIFIED,
                speakerLabel = enrolled.ownerName,
                confidencePercent = 100,
                measuredPitchHz = enrolled.fundamentalFreqHz
            )
        } else {
            SpeakerIdentityState()
        }
    }

    suspend fun testGeminiApiKey(apiKey: String): String = brain.testGeminiApiKey(apiKey)

    fun setExpressiveAnimationsEnabled(enabled: Boolean) {
        prefs.updateExpressiveAnimations(enabled)
        animationStateMachine.setExpressiveAnimationsEnabled(enabled)
    }

    fun setAppForeground(inForeground: Boolean) {
        _isAppInForeground.value = inForeground
    }

    fun startAlwaysOnVoiceSystem() {
        if (_isRecordingVoicePrint.value) return
        val settings = prefs.voiceSettings.value
        speechRecognizer.startAlwaysOn(settings.languageCode)
        if (settings.wakeWordEnabled && speechRecognizer.hasMicPermission()) {
            TaraVoiceService.start(context)
        }
    }

    fun stopBackgroundVoiceSystem() {
        speechRecognizer.stopAlwaysOn()
        TaraVoiceService.stop(context)
    }

    /**
     * Proactively greets & asks heart-to-heart about the user's day right when app opens,
     * naturally remembering the user's name from saved memories without manual ID prompts.
     */
    fun triggerLaunchHeartCheckIn() {
        if (hasTriggeredLaunchCheckIn) return
        hasTriggeredLaunchCheckIn = true

        scope.launch {
            delay(500L)
            val memories = kotlinx.coroutines.withContext(Dispatchers.IO) {
                taraDao.getAllMemories().map { it.toModel() }
            }
            val knownName = memories.firstOrNull { it.category == "Identity" }?.fact?.let {
                Regex("(?:mera naam|my name is|main|i am)\\s+([a-zA-Z]+)", RegexOption.IGNORE_CASE)
                    .find(it)?.groupValues?.getOrNull(1)
            } ?: prefs.enrolledVoicePrint.value?.ownerName

            val checkInText = TaraPersonality.buildProactiveHeartCheckIn(
                gender = prefs.voiceSettings.value.avatarGender,
                ownerName = knownName,
                savedMemories = memories
            )

            appendAssistantMessage(checkInText, executedAction = "Dil Ki Baat Check-In")
            speakWithAutoResume(
                text = checkInText,
                targetState = AvatarState.HAPPY,
                speechStyle = "warm",
                emotion = "happy"
            )
        }
    }

    fun enrollOwnerVoice(ownerName: String = "User") {
        if (_isRecordingVoicePrint.value) return
        val cleanName = ownerName.trim().ifBlank { "User" }

        scope.launch {
            _isRecordingVoicePrint.value = true
            _lastActionStatus.value = "Listening to save voice preference..."
            animationStateMachine.transitionTo(AvatarState.LISTENING)
            speechRecognizer.pauseForSpeech()
            delay(300L)

            val result = biometricManager.recordAndExtractVoicePrint(durationMs = 2700L, ownerName = cleanName)
            _isRecordingVoicePrint.value = false

            result.onSuccess { sample ->
                val merged = VoiceBiometricManager.mergeVoicePrints(prefs.enrolledVoicePrint.value, sample)
                prefs.saveOwnerVoicePrint(merged)
                _speakerIdentity.value = SpeakerIdentityState(
                    status = SpeakerStatus.OWNER_VERIFIED,
                    speakerLabel = merged.ownerName,
                    confidencePercent = 100,
                    lastVerifiedAt = System.currentTimeMillis(),
                    measuredPitchHz = merged.fundamentalFreqHz
                )
                val msg = "Bahut badhiya! Maine $cleanName ki aawaaz save kar li hai."
                _lastActionStatus.value = "Voice preference saved"
                appendAssistantMessage(msg, executedAction = "Voice Preference Saved")
                speakWithAutoResume(msg, targetState = AvatarState.HAPPY, speechStyle = "warm", emotion = "happy")
            }.onFailure { err ->
                val msg = "Aawaaz record nahi ho paayi: ${err.message}."
                _lastActionStatus.value = err.message
                appendSystemMessage(msg)
                speakWithAutoResume(msg, targetState = AvatarState.IDLE)
            }
        }
    }

    fun verifyCurrentSpeaker() {
        if (_isRecordingVoicePrint.value) return
        val enrolled = prefs.enrolledVoicePrint.value ?: return

        scope.launch {
            _isRecordingVoicePrint.value = true
            animationStateMachine.transitionTo(AvatarState.LISTENING)
            speechRecognizer.pauseForSpeech()
            delay(300L)

            val sampleRes = biometricManager.recordAndExtractVoicePrint(durationMs = 2600L, ownerName = "Speaker")
            _isRecordingVoicePrint.value = false

            sampleRes.onSuccess { sample ->
                val match = VoiceBiometricManager.matchVoicePrint(enrolled, sample)
                _speakerIdentity.value = SpeakerIdentityState(
                    status = if (match.isOwner) SpeakerStatus.OWNER_VERIFIED else SpeakerStatus.OTHER_USER,
                    speakerLabel = if (match.isOwner) enrolled.ownerName else "Guest",
                    confidencePercent = match.confidencePercent,
                    lastVerifiedAt = System.currentTimeMillis(),
                    measuredPitchHz = sample.fundamentalFreqHz
                )
                val msg = if (match.isOwner) {
                    "Haan ${enrolled.ownerName}, main aapko pehchan gayi! Boliye kya baat hai?"
                } else {
                    "Namaste! Main TARA hoon, aapki kaise madad kar sakti hoon?"
                }
                appendAssistantMessage(msg)
                speakWithAutoResume(msg, targetState = AvatarState.HAPPY, speechStyle = "warm", emotion = "happy")
            }.onFailure {
                speechRecognizer.resumeAfterSpeech()
                animationStateMachine.transitionTo(AvatarState.LISTENING)
            }
        }
    }

    private fun handleWakeWord(remainingCommand: String) {
        wakeHandledThisCycle = true
        animationStateMachine.transitionTo(AvatarState.HAPPY)

        val hasActionInRemaining = remainingCommand.isNotBlank() &&
            brain.parseLocalIntent(remainingCommand) != null

        if (!_isAppInForeground.value && !hasActionInRemaining) {
            wakeUpAppToForeground()
        }

        if (remainingCommand.isBlank()) {
            val isFemale = prefs.voiceSettings.value.avatarGender == AvatarGender.FEMALE
            val pool = if (isFemale) TaraPersonality.WAKE_RESPONSES_FEMALE else TaraPersonality.WAKE_RESPONSES_MALE
            val reply = pool.random()

            appendAssistantMessage(reply)
            speakWithAutoResume(reply, targetState = AvatarState.HAPPY, speechStyle = "warm", emotion = "happy")
        }
    }

    private fun handleRecognizedUtterance(text: String) {
        val clean = text.trim()
        val wasWakeTriggered = wakeHandledThisCycle
        wakeHandledThisCycle = false

        if (clean.isEmpty()) {
            _liveTranscript.value = ""
            return
        }

        val isCrossAppCommand = prefs.voiceSettings.value.crossAppAssistEnabled &&
            (brain.parseLocalIntent(clean) != null || brain.parseDailyReminder(clean) != null)

        if (!_isAppInForeground.value && !wasWakeTriggered && !isCrossAppCommand) {
            _liveTranscript.value = ""
            return
        }

        _liveTranscript.value = ""
        processUserMessage(clean)
    }

    fun processUserMessage(userText: String) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty()) return

        if (voiceEngine.isSpeaking.value) {
            voiceEngine.stop()
        }

        val userMsg = ChatMessage(text = trimmed, sender = MessageSender.USER)
        scope.launch(Dispatchers.IO) {
            taraDao.insertMessage(ChatMessageEntity.fromModel(userMsg))
        }

        animationStateMachine.transitionTo(AvatarState.THINKING)

        scope.launch {
            val settings = prefs.voiceSettings.value
            val currentMemories = kotlinx.coroutines.withContext(Dispatchers.IO) {
                taraDao.getAllMemories().map { it.toModel() }
            }
            val result = brain.queryBrain(
                userMessage = trimmed,
                conversationHistory = chatMessages.value,
                savedMemories = currentMemories,
                avatarGender = settings.avatarGender,
                userLanguage = settings.languageCode,
                customApiKey = prefs.getGeminiApiKey()
            )

            when (result) {
                is BrainResult.Success -> {
                    var actionFeedback: String? = null
                    var finalReply = result.replyText

                    result.newMemoryFact?.let { fact ->
                        scope.launch(Dispatchers.IO) {
                            taraDao.insertMemory(MemoryFactEntity.fromModel(fact))
                        }
                    }

                    result.newReminder?.let { rem ->
                        scope.launch(Dispatchers.IO) {
                            taraDao.insertReminder(DailyReminderEntity.fromModel(rem))
                            reminderScheduler.scheduleReminder(rem)
                        }
                        actionFeedback = "Daily reminder set: ${rem.title} (%02d:%02d)".format(rem.hour, rem.minute)
                    }

                    result.switchVoiceStyle?.let { style ->
                        prefs.updateVoiceStyle(style)
                        speechRecognizer.updateLanguage(style.localeTag)
                        actionFeedback = "Voice changed to ${style.displayName}"
                    }

                    result.switchRenderMode?.let { mode ->
                        prefs.updateRenderMode(mode)
                        actionFeedback = "Avatar mode: ${mode.label}"
                    }

                    if (result.detectedPhoneCommand != null) {
                        val cmd = result.detectedPhoneCommand
                        val (_, message) = phoneManager.executePhoneAction(cmd.type, cmd.argument, cmd.targetAppName)
                        actionFeedback = message
                        _lastActionStatus.value = message
                        if (cmd.type == PhoneActionType.READ_SCREEN) {
                            finalReply = message
                        }
                    }

                    if (result.isImageGenTriggered != null) {
                        _mediaTriggers.tryEmit(MediaTriggerEvent.GenerateImage(result.isImageGenTriggered))
                    }

                    if (result.isVideoGenTriggered != null) {
                        _mediaTriggers.tryEmit(MediaTriggerEvent.GenerateVideo(result.isVideoGenTriggered))
                    }

                    val directive = result.emotionDirective
                    animationStateMachine.applyEmotionDirective(directive, isSpeakingNow = true)

                    val assistantMsg = ChatMessage(
                        text = finalReply,
                        sender = MessageSender.ASSISTANT,
                        executedAction = actionFeedback,
                        emotionTag = directive.emotion
                    )
                    scope.launch(Dispatchers.IO) {
                        taraDao.insertMessage(ChatMessageEntity.fromModel(assistantMsg))
                    }

                    val expressive = prefs.voiceSettings.value.expressiveAnimationsEnabled
                    val targetState = directive.toTaraEmotion().targetState
                        .takeIf { expressive && it != AvatarState.IDLE }
                        ?: AvatarState.TALKING

                    speakWithAutoResume(
                        text = finalReply,
                        targetState = targetState,
                        speechStyle = directive.speechStyle,
                        emotion = directive.emotion,
                        emotionIntensity = directive.intensity
                    )
                }
                is BrainResult.Error -> {
                    animationStateMachine.transitionTo(AvatarState.EMPATHETIC)
                    appendSystemMessage(result.errorMessage, executedAction = "AI Connection Error")
                    speakWithAutoResume(
                        text = result.errorMessage,
                        targetState = AvatarState.EMPATHETIC,
                        speechStyle = "gentle",
                        emotion = "empathetic"
                    )
                }
            }
        }
    }

    fun speakReminderOutLoud(reminderTitle: String) {
        val text = "Namaste jaan, yaad dila rahi hoon... aapka daily reminder hai: $reminderTitle."
        appendAssistantMessage(text, executedAction = "Daily Voice Reminder")
        speakWithAutoResume(text, targetState = AvatarState.HAPPY, speechStyle = "warm", emotion = "happy")
    }

    fun speakWithAutoResume(
        text: String,
        targetState: AvatarState = AvatarState.TALKING,
        speechStyle: String = "warm",
        emotion: String = "calm",
        explicitVoiceEmotion: TaraVoiceEmotion? = null,
        emotionIntensity: Float? = null
    ) {
        speechRecognizer.pauseForSpeech()
        animationStateMachine.transitionTo(targetState)

        voiceEngine.speak(
            text = text,
            settings = prefs.voiceSettings.value,
            speechStyle = speechStyle,
            emotion = emotion,
            explicitVoiceEmotion = explicitVoiceEmotion,
            emotionIntensityOverride = emotionIntensity,
            onDone = {
                animationStateMachine.transitionTo(AvatarState.LISTENING)
                if (!_isRecordingVoicePrint.value) {
                    speechRecognizer.resumeAfterSpeech()
                }
            }
        )
    }

    fun previewEmotionQualityTest(emotion: TaraVoiceEmotion) {
        val targetAvatarState = when (emotion) {
            TaraVoiceEmotion.HAPPY, TaraVoiceEmotion.EXCITED, TaraVoiceEmotion.PLAYFUL -> AvatarState.HAPPY
            TaraVoiceEmotion.CARING -> AvatarState.EMPATHETIC
            TaraVoiceEmotion.SAD -> AvatarState.SAD
            TaraVoiceEmotion.SURPRISED -> AvatarState.SURPRISED
            TaraVoiceEmotion.THINKING -> AvatarState.THINKING
            TaraVoiceEmotion.EXPLAINING -> AvatarState.EXPLAINING
            TaraVoiceEmotion.CURIOUS, TaraVoiceEmotion.CALM -> AvatarState.TALKING
        }
        speakWithAutoResume(
            text = TaraTtsPromptBuilder.HINDI_QUALITY_TEST_SENTENCE,
            targetState = targetAvatarState,
            speechStyle = emotion.styleCue,
            emotion = emotion.name.lowercase(),
            explicitVoiceEmotion = emotion
        )
    }

    fun pauseVoicePlayback() {
        voiceEngine.pause()
    }

    fun resumeVoicePlayback() {
        voiceEngine.resume()
    }

    fun stopSpeakingAndListen() {
        voiceEngine.stop()
        animationStateMachine.transitionTo(AvatarState.LISTENING)
        if (!_isRecordingVoicePrint.value) {
            speechRecognizer.resumeAfterSpeech()
        }
    }

    fun appendAssistantMessage(text: String, executedAction: String? = null) {
        scope.launch(Dispatchers.IO) {
            taraDao.insertMessage(
                ChatMessageEntity.fromModel(
                    ChatMessage(text = text, sender = MessageSender.ASSISTANT, executedAction = executedAction)
                )
            )
        }
    }

    fun appendSystemMessage(text: String, executedAction: String? = null) {
        scope.launch(Dispatchers.IO) {
            taraDao.insertMessage(
                ChatMessageEntity.fromModel(
                    ChatMessage(text = text, sender = MessageSender.SYSTEM, executedAction = executedAction)
                )
            )
        }
    }

    fun addManualMemory(factText: String) {
        val clean = factText.trim()
        if (clean.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            taraDao.insertMemory(MemoryFactEntity.fromModel(MemoryFact(fact = clean, category = "Saved")))
        }
    }

    fun deleteMemory(id: String) {
        scope.launch(Dispatchers.IO) {
            taraDao.deleteMemory(id)
        }
    }

    fun addReminder(title: String, hour: Int, minute: Int, isDaily: Boolean = true) {
        val rem = DailyReminder(title = title.trim(), hour = hour, minute = minute, isDaily = isDaily, isEnabled = true)
        scope.launch(Dispatchers.IO) {
            taraDao.insertReminder(DailyReminderEntity.fromModel(rem))
            reminderScheduler.scheduleReminder(rem)
        }
    }

    fun toggleReminder(reminder: DailyReminder, enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            taraDao.setReminderEnabled(reminder.id, enabled)
            val updated = reminder.copy(isEnabled = enabled)
            if (enabled) reminderScheduler.scheduleReminder(updated) else reminderScheduler.cancelReminder(updated.id)
        }
    }

    fun deleteReminder(id: String) {
        scope.launch(Dispatchers.IO) {
            taraDao.deleteReminder(id)
            reminderScheduler.cancelReminder(id)
        }
    }

    fun setLastActionStatus(status: String?) {
        _lastActionStatus.value = status
    }

    fun setAvatarState(state: AvatarState) {
        animationStateMachine.transitionTo(state)
    }

    fun clearHistory() {
        scope.launch(Dispatchers.IO) {
            taraDao.clearAllMessages()
        }
    }

    fun clearAllLocalDb() {
        scope.launch(Dispatchers.IO) {
            taraDao.clearAllMessages()
            taraDao.clearAllMemories()
            taraDao.getEnabledReminders().forEach { reminderScheduler.cancelReminder(it.id) }
            taraDao.clearAllReminders()
        }
    }

    private fun wakeUpAppToForeground() {
        try {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
                putExtra("woken_by_voice", true)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            postWakeNotification()
        }
    }

    private fun postWakeNotification() {
        try {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val pendingIntent = PendingIntent.getActivity(
                context, 101, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, TaraVoiceService.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("TARA AI is listening ❤️")
                .setContentText("Tap to open TARA")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setFullScreenIntent(pendingIntent, true)
                .setAutoCancel(true)
                .build()

            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.notify(1002, notification)
        } catch (_: Exception) {
        }
    }
}
