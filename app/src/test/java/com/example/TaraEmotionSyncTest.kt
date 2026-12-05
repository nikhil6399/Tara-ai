package com.example

import com.example.data.model.TaraVoiceEmotion
import com.example.ui.components.TaraPhotoEmotion
import com.example.voice.TaraTtsPromptBuilder
import org.junit.Assert.assertEquals
import org.junit.Test

class TaraEmotionSyncTest {
    @Test
    fun allTwentyPhotoExpressionsResolveToTheirBundledAssets() {
        val expected = mapOf(
            "neutral" to "01_neutral",
            "gentle_smile" to "02_gentle_smile",
            "happy" to "03_happy",
            "laughing" to "04_laughing",
            "warm_affection" to "05_warm_affection",
            "thinking" to "06_thinking",
            "sad" to "07_sad",
            "worried" to "08_worried",
            "surprised" to "09_surprised",
            "curious" to "10_curious_side_glance",
            "confused" to "11_confused",
            "annoyed" to "12_annoyed",
            "serious" to "13_serious",
            "frustrated" to "14_frustrated",
            "excited" to "15_excited",
            "calm" to "16_calm",
            "confident" to "17_confident",
            "playful" to "18_playful_wink",
            "sleepy" to "19_sleepy",
            "grateful" to "20_grateful"
        )

        expected.forEach { (emotion, asset) ->
            assertEquals("Wrong photo for $emotion", asset, TaraPhotoEmotion.assetFor(emotion))
        }
    }

    @Test
    fun geminiDirectiveTakesPriorityWhenSelectingVoiceEmotion() {
        assertEquals(
            TaraVoiceEmotion.SAD,
            TaraTtsPromptBuilder.classifyVoiceEmotion("Yay! Great news!", "sad", "enthusiastic")
        )
        assertEquals(
            TaraVoiceEmotion.EXCITED,
            TaraTtsPromptBuilder.classifyVoiceEmotion("A short reply.", "excited", "warm")
        )
        assertEquals(
            TaraVoiceEmotion.CARING,
            TaraTtsPromptBuilder.classifyVoiceEmotion("I can help.", "worried", "clear")
        )
        assertEquals(
            TaraVoiceEmotion.THINKING,
            TaraTtsPromptBuilder.classifyVoiceEmotion("Here is the answer.", "confused", "warm")
        )
    }
}
