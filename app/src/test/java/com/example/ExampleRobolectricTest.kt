package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.avatar3d.GlbModelLoader
import com.example.avatar3d.GlbModelStatus
import com.example.avatar3d.GlbRuntimeModel
import com.example.avatar3d.TaraAnimationStateMachine
import com.example.brain.BrainResult
import com.example.brain.GeminiBrainService
import com.example.brain.TaraPersonality
import com.example.data.model.AvatarGender
import com.example.data.model.AvatarRenderMode
import com.example.data.model.AvatarState
import com.example.data.model.EmotionAnimationDirective
import com.example.data.model.MemoryFact
import com.example.data.model.PhoneActionType
import com.example.data.model.TaraVoiceEmotion
import com.example.data.model.TaraVoiceProfile
import com.example.data.model.VoiceStylePreset
import com.example.data.preferences.TaraPreferencesManager
import com.example.voice.PcmAudioUtils
import com.example.voice.TaraTtsPromptBuilder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("TARA AI 🇮🇳", appName)
    }

    @Test
    fun `test cross-app media search click and combined app commands`() {
        val brain = GeminiBrainService()

        val pauseCmd = brain.parseLocalIntent("pause")
        assertNotNull(pauseCmd)
        assertEquals(PhoneActionType.MEDIA_PAUSE, pauseCmd?.type)

        val nextCmd = brain.parseLocalIntent("next song")
        assertNotNull(nextCmd)
        assertEquals(PhoneActionType.MEDIA_NEXT, nextCmd?.type)

        val searchPlayCmd = brain.parseLocalIntent("search and play Kesariya on YouTube")
        assertNotNull(searchPlayCmd)
        assertEquals(PhoneActionType.SEARCH_AND_PLAY, searchPlayCmd?.type)
        assertEquals("kesariya", searchPlayCmd?.argument?.lowercase())

        val combinedCmd = brain.parseLocalIntent("YouTube kholo aur Arijit Singh search karke play karo")
        assertNotNull(combinedCmd)
        assertEquals(PhoneActionType.SEARCH_AND_PLAY, combinedCmd?.type)
        assertEquals("youtube", combinedCmd?.targetAppName)
        assertTrue(combinedCmd?.argument?.contains("arijit singh", ignoreCase = true) == true)

        val clickHindiCmd = brain.parseLocalIntent("Subscribe par click karo")
        assertNotNull(clickHindiCmd)
        assertEquals(PhoneActionType.CLICK_ON_SCREEN, clickHindiCmd?.type)
        assertEquals("subscribe", clickHindiCmd?.argument)

        val ordinalClick = brain.parseLocalIntent("pehla video chalao")
        assertNotNull(ordinalClick)
        assertEquals(PhoneActionType.CLICK_ON_SCREEN, ordinalClick?.type)
        assertEquals("__FIRST__", ordinalClick?.argument)

        val appCmd = brain.parseLocalIntent("YouTube kholo")
        assertNotNull(appCmd)
        assertEquals(PhoneActionType.OPEN_APP, appCmd?.type)
        assertEquals("YouTube", appCmd?.argument)
    }

    @Test
    fun `test accented date time and math tool answers instead of echo`() = runBlocking {
        val brain = GeminiBrainService()

        val tomorrowRes = brain.queryBrain(
            userMessage = "kàl ka day kyà hai",
            conversationHistory = emptyList(),
            savedMemories = emptyList(),
            avatarGender = AvatarGender.FEMALE,
            userLanguage = "hi-IN"
        )
        assertTrue(tomorrowRes is BrainResult.Success)
        val reply = (tomorrowRes as BrainResult.Success).replyText

        val expectedTomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
        val expectedDay = SimpleDateFormat("EEEE", Locale.ENGLISH).format(expectedTomorrow.time)
        assertTrue("Expected tomorrow weekday $expectedDay in reply: $reply", reply.contains(expectedDay))
        assertFalse(reply.contains("Aapne kaha:"))

        val mathRes = brain.queryBrain(
            userMessage = "500 ka 20 percent kitna hota hai",
            conversationHistory = emptyList(),
            savedMemories = emptyList(),
            avatarGender = AvatarGender.FEMALE,
            userLanguage = "hi-IN"
        )
        assertTrue(mathRes is BrainResult.Success)
        assertTrue((mathRes as BrainResult.Success).replyText.contains("100"))
    }

    @Test
    fun `test passive identity memory extraction recall and daily reminders`() = runBlocking {
        val brain = GeminiBrainService()

        val passiveName = brain.extractImportantMemory("Main Nikhil hoon")
        assertNotNull(passiveName)
        assertEquals("Identity", passiveName!!.category)
        assertTrue(passiveName.fact.contains("Nikhil"))

        val mem = brain.extractImportantMemory("Yaad rakhna mera naam Nikhil hai")
        assertNotNull(mem)
        assertTrue(mem!!.fact.contains("Nikhil"))

        val rem = brain.parseDailyReminder("Roz subah 7 baje pani peene ki yaad dilana")
        assertNotNull(rem)
        assertEquals(7, rem!!.hour)
        assertTrue(rem.isDaily)

        val recallRes = brain.queryBrain(
            userMessage = "Mera naam kya hai?",
            conversationHistory = emptyList(),
            savedMemories = listOf(MemoryFact(fact = "mera naam Nikhil hai", category = "Identity")),
            avatarGender = AvatarGender.FEMALE,
            userLanguage = "hi-IN"
        )
        assertTrue(recallRes is BrainResult.Success)
        assertTrue((recallRes as BrainResult.Success).replyText.contains("Nikhil"))
    }

    @Test
    fun `test voice style preset and render mode voice commands`() {
        val brain = GeminiBrainService()

        assertEquals(VoiceStylePreset.DEEPIKA_STYLE, brain.parseVoiceStyleSwitch("use Deepika voice"))
        assertEquals(VoiceStylePreset.SIRI_CLASSIC, brain.parseVoiceStyleSwitch("switch to Siri voice"))
        assertEquals(VoiceStylePreset.EMMA_LIFELIKE, brain.parseVoiceStyleSwitch("Emma voice lagao"))
        assertEquals(VoiceStylePreset.XANIA_MELODIC, brain.parseVoiceStyleSwitch("Xania voice use karo"))

        assertEquals(AvatarRenderMode.SKELETAL_3D, brain.parseRenderModeSwitch("show 3d avatar"))
        assertEquals(AvatarRenderMode.REFERENCE_VIDEO, brain.parseRenderModeSwitch("switch to video avatar"))
    }

    @Test
    fun `test proactive heart check in structured JSON emotion brain and 10-state animation state machine`() {
        val checkIn = TaraPersonality.buildProactiveHeartCheckIn(
            gender = AvatarGender.FEMALE,
            ownerName = "Nikhil",
            savedMemories = emptyList()
        )
        assertTrue(checkIn.contains("Nikhil"))
        assertTrue(checkIn.contains("din", ignoreCase = true) || checkIn.contains("kaise", ignoreCase = true) || checkIn.contains("kaisi", ignoreCase = true) || checkIn.contains("kaisa", ignoreCase = true))

        val brain = GeminiBrainService()
        val (reply, directive) = brain.parseStructuredResponse(
            """{"emotion":"happy","gesture":"excited","intensity":0.8,"speechStyle":"enthusiastic","reply":"Bahut badhiya Nikhil!"}"""
        )
        assertEquals("Bahut badhiya Nikhil!", reply)
        assertEquals("happy", directive.emotion)
        assertEquals("excited", directive.gesture)
        assertEquals(0.8f, directive.intensity, 0.01f)
        assertEquals("enthusiastic", directive.speechStyle)

        val machine = TaraAnimationStateMachine()
        AvatarState.entries.forEach { targetState ->
            machine.transitionTo(targetState)
            assertEquals(targetState, machine.currentState.value)
            val frame = machine.stepPoseFrame(timeSec = 1.25f, mouthOpenness = 0.45f, dtSec = 0.03f)
            assertEquals(targetState, frame.state)
            assertTrue(frame.eyeOpenness in 0f..1.2f)
        }

        // Verify disabling expressive animations suppresses emotional overrides cleanly
        machine.setExpressiveAnimationsEnabled(false)
        machine.applyEmotionDirective(
            EmotionAnimationDirective(emotion = "happy", gesture = "excited", intensity = 0.9f, speechStyle = "enthusiastic"),
            isSpeakingNow = true
        )
        assertEquals(AvatarState.TALKING, machine.currentState.value)

        // Verify generated tara_avatar.glb asset is bundled, rigged, morph-targeted, and detected
        val context = ApplicationProvider.getApplicationContext<Context>()
        val glbStatus = GlbModelLoader.inspectAsset(context)
        assertTrue("Expected CustomGlbReady but got $glbStatus", glbStatus is GlbModelStatus.CustomGlbReady)
        val ready = glbStatus as GlbModelStatus.CustomGlbReady
        assertEquals(1, ready.meshCount)
        assertEquals(24, ready.jointCount)
        assertTrue(ready.hasMorphTargets)
        assertTrue(ready.animationNames.containsAll(listOf("Idle", "Walk", "Talk", "Happy", "Thinking")))

        // Verify full GLB runtime parser loads vertex buffers, bone IBMs, morph targets, and 4 PNG textures
        val runtimeModel = GlbRuntimeModel.load(context, decodeTextures = true)
        assertNotNull(runtimeModel)
        assertEquals(24, runtimeModel!!.joints.size)
        assertEquals(24 * 16, runtimeModel.inverseBindMatrices.size)
        assertEquals(4, runtimeModel.primitives.size)
        assertEquals(4, runtimeModel.textureBitmaps.size)
        assertEquals(8, runtimeModel.morphTargetNames.size)
        assertTrue(runtimeModel.primitives.first().morphPositionDeltas.size == 8)

        // Verify walking gait and eye-tracking gaze kinematics
        machine.setExpressiveAnimationsEnabled(true)
        machine.setWalkingEnabled(true)
        machine.setEyeGazeTarget(0.8f, -0.4f)
        val walkPose = machine.stepPoseFrame(timeSec = 0.40f, mouthOpenness = 0.5f, dtSec = 0.04f)
        assertTrue(walkPose.isWalking)
        assertTrue(kotlin.math.abs(walkPose.leftThighSwingDeg) > 0.1f)
        assertTrue(kotlin.math.abs(walkPose.eyeLookYawDeg) > 0.1f)
    }

    @Test
    fun `test 6-emotion Hindi quality test prompts and all 10 voice emotions`() {
        val sixQualityEmotions = listOf(
            TaraVoiceEmotion.HAPPY,
            TaraVoiceEmotion.CARING,
            TaraVoiceEmotion.EXCITED,
            TaraVoiceEmotion.CALM,
            TaraVoiceEmotion.CURIOUS,
            TaraVoiceEmotion.EXPLAINING
        )

        val generatedPrompts = sixQualityEmotions.map { emotion ->
            val prompt = TaraTtsPromptBuilder.buildGeminiTtsPrompt(
                spokenText = TaraTtsPromptBuilder.HINDI_QUALITY_TEST_SENTENCE,
                emotion = emotion,
                emotionIntensity = 0.85f,
                speechRate = 0.96f,
                isFemale = true,
                languageCode = "hi-IN"
            )
            assertTrue(prompt.contains("TARA (Original Indian Female AI Companion)"))
            assertTrue(prompt.contains(TaraTtsPromptBuilder.HINDI_QUALITY_TEST_SENTENCE))
            assertTrue(prompt.contains(emotion.audioTag))
            assertTrue(prompt.contains(emotion.displayName))
            prompt
        }

        // All 6 emotion prompts must produce distinct style/tag directives while keeping speaker identity
        assertEquals(6, generatedPrompts.toSet().size)
        assertEquals(10, TaraVoiceEmotion.entries.size)

        // Verify automatic emotion classification across natural Hindi/Hinglish replies
        assertEquals(
            TaraVoiceEmotion.CARING,
            TaraTtsPromptBuilder.classifyVoiceEmotion("Udaas mat ho jaan, main hoon na aapke saath", "empathetic", "gentle")
        )
        assertEquals(
            TaraVoiceEmotion.HAPPY,
            TaraVoiceEmotion.valueOf(
                TaraTtsPromptBuilder.classifyVoiceEmotion("Wah, kamaal kar diya aapne!", "happy", "enthusiastic").name
            )
        )
        assertEquals(
            TaraVoiceEmotion.CURIOUS,
            TaraTtsPromptBuilder.classifyVoiceEmotion("Aaj aapne kya naya sikha batao?", "curious", "warm")
        )
        assertEquals(
            TaraVoiceEmotion.PLAYFUL,
            TaraTtsPromptBuilder.classifyVoiceEmotion("Hehe, aap bhi na bahut cute ho", "playful", "playful")
        )
    }

    @Test
    fun `test Gemini TTS PCM and WAV audio decoding and RMS lip-sync calculation`() {
        // 1. Raw audio/L16 PCM mime parsing
        val sampleRate = PcmAudioUtils.parseSampleRateFromMimeType("audio/L16;codec=pcm;rate=24000")
        assertEquals(24000, sampleRate)
        assertEquals(1, PcmAudioUtils.parseChannelsFromMimeType("audio/L16;codec=pcm;rate=24000"))

        // 2. Synthesize 16-bit LE PCM tone and verify non-zero RMS vs silence
        val pcmSamples = ByteArray(480)
        for (i in 0 until 240) {
            val sample = if (i % 2 == 0) 12000 else -12000
            pcmSamples[i * 2] = (sample and 0xFF).toByte()
            pcmSamples[i * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
        }
        val activeRms = PcmAudioUtils.computeChunkRmsNormalized(pcmSamples)
        assertTrue("Expected positive lip-sync RMS, got $activeRms", activeRms > 0.5f)
        assertEquals(0f, PcmAudioUtils.computeChunkRmsNormalized(ByteArray(480)), 0.001f)

        // 3. Round-trip WAV wrap + RIFF decode
        val wavBytes = PcmAudioUtils.wrapPcmAsWav(pcmSamples, sampleRate = 24000, channels = 1)
        val decodedWav = PcmAudioUtils.decodeToPcm16(wavBytes, "audio/wav")
        assertNotNull(decodedWav)
        assertEquals(24000, decodedWav!!.sampleRateHz)
        assertEquals(1, decodedWav.channels)
        assertEquals(pcmSamples.size, decodedWav.pcmBytes.size)
    }

    @Test
    fun `test custom voice profile volume intensity and online mode persistence`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = TaraPreferencesManager(context)
        assertEquals(TaraVoiceProfile.TARA_SULAFAT, prefs.voiceSettings.value.taraVoiceProfile)
        assertFalse(prefs.voiceSettings.value.onlineVoiceMode)

        prefs.updateTaraVoiceProfile(TaraVoiceProfile.TARA_ACHERNAR)
        prefs.updateVolume(0.75f)
        prefs.updateEmotionIntensity(0.92f)
        prefs.updateOnlineVoiceMode(false)

        val reloaded = TaraPreferencesManager(context)
        assertEquals(TaraVoiceProfile.TARA_ACHERNAR, reloaded.voiceSettings.value.taraVoiceProfile)
        assertEquals(0.75f, reloaded.voiceSettings.value.volume, 0.01f)
        assertEquals(0.92f, reloaded.voiceSettings.value.emotionIntensity, 0.01f)
        assertFalse(reloaded.voiceSettings.value.onlineVoiceMode)
    }
}
