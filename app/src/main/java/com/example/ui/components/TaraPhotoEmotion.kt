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
        "angry" to "14_frustrated",
        "surprised" to "09_surprised",
        "curious" to "10_curious_side_glance",
        "thinking" to "06_thinking",
        "empathetic" to "05_warm_affection",
        "explaining" to "17_confident",
        "laughing" to "04_laughing",
        "shy" to "02_gentle_smile",
        "worried" to "08_worried",
        "confused" to "11_confused",
        "serious" to "13_serious",
        "playful" to "18_playful_wink",
        "sleepy" to "19_sleepy",
        "grateful" to "20_grateful",
        "gentle_smile" to "02_gentle_smile",
        "warm_affection" to "05_warm_affection",
        "annoyed" to "12_annoyed",
        "frustrated" to "14_frustrated",
        "confident" to "17_confident",
        "empathetic" to "05_warm_affection",
        "explaining" to "17_confident",
        "shy" to "02_gentle_smile"
    )

    fun assetFor(emotion: String): String =
        assets[emotion.trim().lowercase()] ?: "01_neutral"
}
