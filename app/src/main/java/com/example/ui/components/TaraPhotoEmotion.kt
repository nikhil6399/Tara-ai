package com.example.ui.components

/**
 * Maps the conversational emotion returned by the AI to one of TARA's
 * pre-generated portrait expression assets. Unknown/low-confidence states
 * safely fall back to the neutral portrait.
 *
 * Add the corresponding JPEGs under app/src/main/assets/emotions/.
 */
object TaraPhotoEmotion {
    private val assets = mapOf(
        "neutral" to "01_neutral",
        "calm" to "16_calm",
        "happy" to "03_happy",
        "excited" to "15_excited",
        "sad" to "07_sad",
        "angry" to "14_annoyed",
        "surprised" to "09_surprised",
        "curious" to "10_curious",
        "thinking" to "11_thinking",
        "empathetic" to "05_warm_affection",
        "explaining" to "17_confident",
        "laughing" to "04_laughing",
        "shy" to "06_shy",
        "worried" to "08_worried",
        "confused" to "12_confused",
        "serious" to "13_serious",
        "playful" to "18_playful_wink",
        "sleepy" to "19_sleepy",
        "grateful" to "20_grateful",
        "gentle_smile" to "02_gentle_smile"
    )

    fun assetFor(emotion: String): String =
        assets[emotion.trim().lowercase()] ?: "01_neutral"
}
