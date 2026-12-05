package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.TaraVoiceEmotion
import com.example.data.model.TaraVoiceProfile
import com.example.data.model.VoicePlaybackState
import com.example.ui.TaraViewModel
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.IndianSaffron
import com.example.ui.theme.NeonEmerald
import com.example.voice.TaraTtsPromptBuilder

private val QUALITY_TEST_EMOTIONS = listOf(
    TaraVoiceEmotion.HAPPY,
    TaraVoiceEmotion.CARING,
    TaraVoiceEmotion.EXCITED,
    TaraVoiceEmotion.CALM,
    TaraVoiceEmotion.CURIOUS,
    TaraVoiceEmotion.EXPLAINING
)

@Composable
fun VoiceSettingsScreen(
    viewModel: TaraViewModel,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.voiceSettings.collectAsState()
    val playbackState by viewModel.voicePlaybackState.collectAsState()
    val activeVoiceInfo by viewModel.activeVoiceInfo.collectAsState()
    val ttsErrorMessage by viewModel.ttsErrorMessage.collectAsState()
    val lastEmotion by viewModel.lastDetectedEmotion.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Header + Live Gemini TTS Playback Status & Controls
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.RecordVoiceOver,
                contentDescription = "TARA Voice Studio",
                tint = IndianSaffron,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    "TARA Custom Gemini Voice",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Expressive Indian female voice powered by Gemini TTS",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp
                )
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
            border = BorderStroke(
                1.dp,
                when (playbackState) {
                    VoicePlaybackState.PLAYING -> NeonEmerald
                    VoicePlaybackState.GENERATING -> CyberCyan
                    VoicePlaybackState.ERROR -> Color(0xFFF87171)
                    else -> Color(0xFF334155)
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("voice_engine_status_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (playbackState) {
                            VoicePlaybackState.IDLE -> "READY"
                            VoicePlaybackState.GENERATING -> "GENERATING AUDIO..."
                            VoicePlaybackState.PLAYING -> "SPEAKING LIVE"
                            VoicePlaybackState.PAUSED -> "PAUSED"
                            VoicePlaybackState.ERROR -> "FALLBACK / ERROR"
                        },
                        color = when (playbackState) {
                            VoicePlaybackState.PLAYING -> NeonEmerald
                            VoicePlaybackState.GENERATING -> CyberCyan
                            VoicePlaybackState.ERROR -> Color(0xFFF87171)
                            else -> Color(0xFF94A3B8)
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = IndianSaffron.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "Emotion: ${lastEmotion.displayName}",
                            color = IndianSaffron,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = activeVoiceInfo,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )

                if (!ttsErrorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF7F1D1D).copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = ttsErrorMessage ?: "",
                            color = Color(0xFFFCA5A5),
                            fontSize = 11.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isPaused = playbackState == VoicePlaybackState.PAUSED
                    val isPlaying = playbackState == VoicePlaybackState.PLAYING
                    OutlinedButton(
                        onClick = {
                            if (isPaused) viewModel.resumeVoicePlayback()
                            else viewModel.pauseVoicePlayback()
                        },
                        enabled = isPlaying || isPaused,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pause_resume_voice_button")
                    ) {
                        Icon(
                            imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = if (isPaused) "Resume Voice" else "Pause Voice",
                            tint = CyberCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPaused) "Resume" else "Pause",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedButton(
                        onClick = { viewModel.stopSpeaking() },
                        enabled = playbackState != VoicePlaybackState.IDLE,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFFF87171).copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("stop_voice_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = "Stop Voice",
                            tint = Color(0xFFF87171),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stop", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // 2. Online Gemini Voice Mode vs Optional Offline Voice Mode
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            border = BorderStroke(1.dp, Color(0xFF334155)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Online Gemini AI Voice",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (settings.onlineVoiceMode) {
                            "Primary: Gemini 3.1 Flash TTS • Automatic offline backup on no network"
                        } else {
                            "Offline Voice Mode active (Device Text-to-Speech)"
                        },
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = settings.onlineVoiceMode,
                    onCheckedChange = { viewModel.updateOnlineVoiceMode(it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonEmerald),
                    modifier = Modifier.testTag("online_gemini_voice_switch")
                )
            }
        }

        // 3. Female Gemini Voice Identity Selection (Default: Sulafat)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "TARA VOICE IDENTITY (FEMALE PROFILES)",
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )

            TaraVoiceProfile.femaleProfiles().forEach { profile ->
                val isSelected = settings.taraVoiceProfile == profile
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) CyberCyan.copy(alpha = 0.16f) else Color(0xFF1E293B),
                    border = BorderStroke(1.dp, if (isSelected) CyberCyan else Color(0xFF334155)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.updateTaraVoiceProfile(profile) }
                        .testTag("tara_voice_${profile.geminiVoiceName.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile.displayName,
                                color = if (isSelected) CyberCyan else Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = profile.description,
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }
                        if (isSelected) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = "Selected Voice",
                                tint = CyberCyan
                            )
                        }
                    }
                }
            }
        }

        // 4. 6-Emotion Hindi Voice Quality Tester
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            border = BorderStroke(1.dp, IndianSaffron.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("hindi_quality_test_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "HINDI QUALITY & EMOTION TESTER",
                    color = IndianSaffron,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "\"${TaraTtsPromptBuilder.HINDI_QUALITY_TEST_SENTENCE}\"",
                    color = Color.White,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )

                QUALITY_TEST_EMOTIONS.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { emotion ->
                            val isActiveEmotion = lastEmotion == emotion &&
                                (playbackState == VoicePlaybackState.GENERATING || playbackState == VoicePlaybackState.PLAYING)
                            OutlinedButton(
                                onClick = { viewModel.previewEmotionQualityTest(emotion) },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isActiveEmotion) IndianSaffron else Color(0xFF475569)
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("test_emotion_${emotion.name.lowercase()}")
                            ) {
                                Text(
                                    text = emotion.displayName,
                                    color = if (isActiveEmotion) IndianSaffron else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "All 10 emotions auto-switch in conversation: Happy, Caring, Excited, Sad, Surprised, Curious, Thinking, Calm, Playful, Explaining.",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp
                )
            }
        }

        // 5. Language Preference Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            border = BorderStroke(1.dp, Color(0xFF334155)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("PRIMARY LANGUAGE", color = Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val isHindi = settings.languageCode.startsWith("hi")
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isHindi) IndianSaffron.copy(alpha = 0.2f) else Color(0xFF0F172A),
                        border = BorderStroke(1.dp, if (isHindi) IndianSaffron else Color(0xFF334155)),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { viewModel.updateLanguage("hi-IN") }
                            .testTag("lang_hi_in")
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("हिंदी / Hinglish", color = if (isHindi) IndianSaffron else Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Natural Indian Accent", color = Color(0xFF94A3B8), fontSize = 11.sp)
                        }
                    }

                    val isEnglish = !isHindi
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isEnglish) CyberCyan.copy(alpha = 0.2f) else Color(0xFF0F172A),
                        border = BorderStroke(1.dp, if (isEnglish) CyberCyan else Color(0xFF334155)),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { viewModel.updateLanguage("en-US") }
                            .testTag("lang_en_in")
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("English (IN/US)", color = if (isEnglish) CyberCyan else Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Warm Conversational", color = Color(0xFF94A3B8), fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // 6. Voice Tuning Sliders: Volume, Speaking Speed, Emotion Intensity, Offline Pitch
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            border = BorderStroke(1.dp, Color(0xFF334155)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Voice Volume", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("${(settings.volume * 100).toInt()}%", color = NeonEmerald, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = settings.volume,
                    onValueChange = { viewModel.updateVolume(it) },
                    valueRange = 0.1f..1.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = NeonEmerald,
                        activeTrackColor = NeonEmerald,
                        inactiveTrackColor = Color(0xFF334155)
                    ),
                    modifier = Modifier.testTag("voice_volume_slider")
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Speaking Speed", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("%.2fx".format(settings.speechRate), color = CyberCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = settings.speechRate,
                    onValueChange = { viewModel.updateSpeechRate(it) },
                    valueRange = 0.7f..1.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = CyberCyan,
                        activeTrackColor = CyberCyan,
                        inactiveTrackColor = Color(0xFF334155)
                    ),
                    modifier = Modifier.testTag("speech_rate_slider")
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Emotion Intensity", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("${(settings.emotionIntensity * 100).toInt()}%", color = IndianSaffron, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = settings.emotionIntensity,
                    onValueChange = { viewModel.updateEmotionIntensity(it) },
                    valueRange = 0.2f..1.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = IndianSaffron,
                        activeTrackColor = IndianSaffron,
                        inactiveTrackColor = Color(0xFF334155)
                    ),
                    modifier = Modifier.testTag("emotion_intensity_slider")
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Offline Backup Pitch", color = Color(0xFFCBD5E1), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("%.2fx".format(settings.pitch), color = Color(0xFFCBD5E1), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = settings.pitch,
                    onValueChange = { viewModel.updatePitch(it) },
                    valueRange = 0.7f..1.4f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFF94A3B8),
                        activeTrackColor = Color(0xFF94A3B8),
                        inactiveTrackColor = Color(0xFF334155)
                    ),
                    modifier = Modifier.testTag("speech_pitch_slider")
                )
            }
        }

        // 7. Always-On & Cross-App Toggles
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            border = BorderStroke(1.dp, Color(0xFF334155)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Always-On Background Mic", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Say \"Tara\" anytime to wake & assist", color = Color(0xFF94A3B8), fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = { viewModel.updateWakeWordEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = CyberCyan),
                        modifier = Modifier.testTag("wake_word_switch")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Cross-App Voice Control", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Play, pause, search & control inside other apps", color = Color(0xFF94A3B8), fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.crossAppAssistEnabled,
                        onCheckedChange = { viewModel.updateCrossAppAssist(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonEmerald)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Interruptible Conversations", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Stop speaking immediately when you reply", color = Color(0xFF94A3B8), fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.interruptible,
                        onCheckedChange = { viewModel.updateInterruptible(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = IndianSaffron),
                        modifier = Modifier.testTag("interruptible_switch")
                    )
                }
            }
        }

        // 8. Preview Button
        Button(
            onClick = {
                val sample = if (settings.languageCode.startsWith("hi")) {
                    "Haan jaan, main TARA hoon. Meri awaaz ab aapke dil ke bilkul kareeb aur madhur hai."
                } else {
                    "Hello! I am TARA speaking with ${settings.taraVoiceProfile.displayName}. I am always here to help."
                }
                viewModel.speakText(sample)
            },
            colors = ButtonDefaults.buttonColors(containerColor = IndianSaffron),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("play_sample_voice_button")
        ) {
            Icon(Icons.Default.VolumeUp, contentDescription = "Preview Selected Voice", tint = Color.Black)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Preview Selected Voice", color = Color.Black, fontWeight = FontWeight.Bold)
        }

        // 9. API Requirements & Free-Tier Notice
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
            border = BorderStroke(1.dp, Color(0xFF1E293B)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "VOICE API & FREE-TIER INFO",
                    color = CyberCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "• Model: gemini-3.1-flash-tts-preview (fallback: gemini-3.8-flash-tts) via Firebase AI Logic + App Check.\n" +
                        "• Security: Zero secret API keys embedded in APK.\n" +
                        "• Pricing: Free tier available with Google AI Studio RPM/RPD limits; Blaze paid tier charges ~$1/1M text input & ~$20/1M audio tokens.",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }
        }
    }
}
