package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AvatarGender
import com.example.data.model.MessageSender
import com.example.ui.ProfileTab
import com.example.ui.TaraSection
import com.example.ui.TaraViewModel
import coil.compose.AsyncImage
import com.example.ui.components.TaraPhotoEmotion
import com.example.ui.components.VoiceWaveform
import com.example.ui.components.avatarStateAccentColor
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.IndianSaffron
import com.example.ui.theme.NeonEmerald

@Composable
fun AssistantScreen(
    viewModel: TaraViewModel,
    onNavigateSection: (TaraSection) -> Unit,
    onOpenLiveVoice: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val avatarState by viewModel.avatarState.collectAsState()
    val voiceSettings by viewModel.voiceSettings.collectAsState()
    val isSpeaking by viewModel.voiceEngine.isSpeaking.collectAsState()
    val mouthOpenness by viewModel.voiceEngine.mouthOpenness.collectAsState()
    val isListening by viewModel.speechRecognizer.isListening.collectAsState()
    val isAlwaysOnActive by viewModel.speechRecognizer.isAlwaysOnActive.collectAsState()
    val micRms by viewModel.speechRecognizer.rmsAmplitude.collectAsState()
    val liveTranscript by viewModel.liveTranscript.collectAsState()
    val chatMessages by viewModel.chatMessages.collectAsState()
    val lastActionStatus by viewModel.lastActionStatus.collectAsState()
    val inputText by viewModel.inputText.collectAsState()
    val emotionDirective by viewModel.emotionDirective.collectAsState()
    val isWalking by viewModel.isWalking.collectAsState()

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.activateMicListening()
        }
    }

    val lastAssistantMessage = chatMessages.lastOrNull { it.sender != MessageSender.USER }
    val statusColor = avatarStateAccentColor(avatarState)
    val micActive = isListening || isAlwaysOnActive

    val avatarDrawable = if (voiceSettings.avatarGender == AvatarGender.FEMALE) {
        R.drawable.img_tara_female
    } else {
        R.drawable.img_tara_male
    }

    // Full-screen photo avatar. Emotion images are bundled in app/src/main/assets/emotions/.
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF06132E),
                        Color(0xFF0B224C),
                        Color(0xFF102E63),
                        Color(0xFF061128)
                    )
                )
            )
            .imePadding()
            .testTag("assistant_fullscreen_root")
    ) {
        Crossfade(
            targetState = TaraPhotoEmotion.assetFor(emotionDirective.emotion),
            animationSpec = androidx.compose.animation.core.tween(durationMillis = 140),
            label = "tara_photo_emotion"
        ) { expressionAsset ->
            AsyncImage(
                model = "file:///android_asset/emotions/$expressionAsset.jpg",
                contentDescription = "TARA expression: ${emotionDirective.emotion}",
                placeholder = painterResource(id = R.drawable.img_tara_female),
                error = painterResource(id = R.drawable.img_tara_female),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .align(Alignment.Center)
                    .testTag("tara_photo_emotion_avatar")
            )
        }

        // 2. Floating Minimal Translucent Overlay HUD (top status/walk/profile & bottom chat/mic controls)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Minimal Floating Row: Waveform Status + Walk Mode Pill + Profile Avatar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF081124).copy(alpha = 0.56f),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f)),
                        modifier = Modifier.clickable {
                            if (!viewModel.hasMicPermission()) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                viewModel.activateMicListening()
                            }
                        }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(statusColor, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            VoiceWaveform(
                                amplitude = if (isSpeaking) mouthOpenness else micRms.coerceAtLeast(0.18f),
                                isActive = isSpeaking || micActive,
                                barCount = 10,
                                height = 16.dp,
                                primaryColor = statusColor,
                                secondaryColor = Color(0xFF60A5FA),
                                modifier = Modifier.width(50.dp)
                            )
                        }
                    }

                    // Walk Animation Toggle Pill
                    Surface(
                        shape = CircleShape,
                        color = if (isWalking) CyberCyan.copy(alpha = 0.28f) else Color(0xFF081124).copy(alpha = 0.52f),
                        border = BorderStroke(1.dp, if (isWalking) CyberCyan else Color.White.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .size(48.dp)
                            .clickable { viewModel.toggleWalking() }
                            .testTag("toggle_walk_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.DirectionsWalk,
                                contentDescription = if (isWalking) "Stop Walking" else "Walk Animation",
                                tint = if (isWalking) CyberCyan else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF071B2D).copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.85f)),
                    modifier = Modifier.clickable(onClick = onOpenLiveVoice).testTag("open_jarvis_live_voice")
                ) {
                    Text(
                        text = "JARVIS LIVE",
                        color = CyberCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp)
                    )
                }

                // Profile Shortcut Button (History, Memory, Reminders, Voice Styles, 3D Studio, Privacy)
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF081124).copy(alpha = 0.72f),
                    border = BorderStroke(1.5.dp, CyberCyan.copy(alpha = 0.80f)),
                    modifier = Modifier
                        .size(48.dp)
                        .clickable { viewModel.openProfileWithTab(ProfileTab.HISTORY) }
                        .testTag("profile_shortcut_button")
                ) {
                    Image(
                        painter = painterResource(id = avatarDrawable),
                        contentDescription = "Profile & History",
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                }
            }

            // Bottom Compact Floating HUD: Speech Bubble + Accessible Chat, Mic & Send Controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (liveTranscript.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF00E5FF).copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "You: $liveTranscript",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                if (lastAssistantMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF061024).copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNavigateSection(TaraSection.CHAT) }
                            .testTag("assistant_speech_card")
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (voiceSettings.avatarGender == AvatarGender.FEMALE) "TARA" else "TARUN",
                                    color = CyberCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (isSpeaking) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFFFF6B9D).copy(alpha = 0.25f),
                                        modifier = Modifier.clickable { viewModel.stopSpeaking() }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Stop,
                                                contentDescription = "Mute",
                                                tint = Color(0xFFFF6B9D),
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text("Stop", color = Color(0xFFFF6B9D), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(2.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Crossfade(
                                    targetState = TaraPhotoEmotion.assetFor(emotionDirective.emotion),
                                    animationSpec = androidx.compose.animation.core.tween(durationMillis = 140),
                                    label = "tara_message_emotion_photo"
                                ) { expressionAsset ->
                                    AsyncImage(
                                        model = "file:///android_asset/emotions/$expressionAsset.jpg",
                                        contentDescription = "TARA ${emotionDirective.emotion} expression",
                                        placeholder = painterResource(id = R.drawable.img_tara_female),
                                        error = painterResource(id = R.drawable.img_tara_female),
                                        contentScale = ContentScale.Crop,
                                        alignment = Alignment.TopCenter,
                                        modifier = Modifier
                                            .size(width = 58.dp, height = 66.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .testTag("tara_message_emotion_photo")
                                    )
                                }
                                Text(
                                    text = lastAssistantMessage.text,
                                    color = Color(0xFFF8FAFC),
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (lastActionStatus != null) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = lastActionStatus ?: "",
                                    color = NeonEmerald,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Accessible Controls Row: Chat Button + Mic Button + Message Input + Send Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = { onNavigateSection(TaraSection.CHAT) },
                        modifier = Modifier
                            .size(48.dp)
                            .background(Color(0xFF081124).copy(alpha = 0.78f), CircleShape)
                            .testTag("assistant_open_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Chat,
                            contentDescription = "Open Chat",
                            tint = CyberCyan
                        )
                    }

                    IconButton(
                        onClick = {
                            if (viewModel.hasMicPermission()) {
                                viewModel.activateMicListening()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                if (micActive) CyberCyan else Color(0xFF081124).copy(alpha = 0.78f),
                                CircleShape
                            )
                            .testTag("assistant_mic_button")
                    ) {
                        Icon(
                            imageVector = if (micActive) Icons.Default.Mic else Icons.Default.MicOff,
                            contentDescription = if (micActive) "Microphone Listening" else "Activate Microphone",
                            tint = if (micActive) Color.Black else Color.White
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { viewModel.setInputText(it) },
                        placeholder = { Text("Ask TARA...", color = Color(0xFF94A3B8), fontSize = 14.sp) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("assistant_message_input"),
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = CyberCyan,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                            focusedContainerColor = Color(0xFF081124).copy(alpha = 0.80f),
                            unfocusedContainerColor = Color(0xFF081124).copy(alpha = 0.72f)
                        ),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { viewModel.sendMessage(inputText) })
                    )

                    IconButton(
                        onClick = { viewModel.sendMessage(inputText) },
                        enabled = inputText.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                if (inputText.isNotBlank()) IndianSaffron else Color(0xFF081124).copy(alpha = 0.78f),
                                CircleShape
                            )
                            .testTag("assistant_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send Message",
                            tint = if (inputText.isNotBlank()) Color.Black else CyberCyan
                        )
                    }
                }
            }
        }
    }
}
