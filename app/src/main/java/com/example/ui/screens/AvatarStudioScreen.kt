package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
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
import com.example.avatar3d.GlbModelStatus
import com.example.data.model.AvatarGender
import com.example.data.model.AvatarRenderMode
import com.example.data.model.AvatarState
import com.example.ui.TaraViewModel
import com.example.ui.components.TaraAvatar3D
import com.example.ui.components.TaraFullScreenAvatar
import com.example.ui.components.avatarStateAccentColor
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.IndianSaffron
import com.example.ui.theme.NeonEmerald

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AvatarStudioScreen(
    viewModel: TaraViewModel,
    modifier: Modifier = Modifier
) {
    val voiceSettings by viewModel.voiceSettings.collectAsState()
    val avatarState by viewModel.avatarState.collectAsState()
    val emotionDirective by viewModel.emotionDirective.collectAsState()
    val glbStatus by viewModel.glbModelStatus.collectAsState()
    val mouthOpenness by viewModel.voiceEngine.mouthOpenness.collectAsState()
    val currentPhoneme by viewModel.voiceEngine.currentPhoneme.collectAsState()
    val micRms by viewModel.speechRecognizer.rmsAmplitude.collectAsState()
    val isWalking by viewModel.isWalking.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Section Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp)
        ) {
            Icon(Icons.Default.Face, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text("3D Digital Human & Emotion Studio", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("10-State Animation Engine • GLB-Ready Rig & Video Avatar", color = Color(0xFF94A3B8), fontSize = 11.sp)
            }
        }

        // Gender Switch Selector (Female Tara vs Male Tarun)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0F172A), RoundedCornerShape(20.dp))
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(20.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            val isFemale = voiceSettings.avatarGender == AvatarGender.FEMALE
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isFemale) CyberCyan else Color.Transparent,
                modifier = Modifier
                    .weight(1f)
                    .clickable { viewModel.switchAvatarGender(AvatarGender.FEMALE) }
                    .testTag("switch_female_tara")
            ) {
                Text(
                    text = "Female TARA",
                    color = if (isFemale) Color.Black else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 14.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (!isFemale) IndianSaffron else Color.Transparent,
                modifier = Modifier
                    .weight(1f)
                    .clickable { viewModel.switchAvatarGender(AvatarGender.MALE) }
                    .testTag("switch_male_tarun")
            ) {
                Text(
                    text = "Male TARUN",
                    color = if (!isFemale) Color.Black else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 14.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Render Mode Selector (Live Reference Video vs 3D Rigged Skeletal Placeholder)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0F172A), RoundedCornerShape(16.dp))
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(16.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AvatarRenderMode.entries.forEach { mode ->
                val selected = voiceSettings.renderMode == mode
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) Color(0xFF1D4ED8) else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { viewModel.updateRenderMode(mode) }
                        .testTag("render_mode_${mode.name.lowercase()}")
                ) {
                    Text(
                        text = mode.label,
                        color = Color.White,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Studio Avatar Preview (shows 3D Rigged Surface directly if SKELETAL_3D selected, else Portrait Preview)
        if (voiceSettings.renderMode == AvatarRenderMode.SKELETAL_3D || voiceSettings.avatarGender == AvatarGender.MALE) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF0A1B3D),
                border = BorderStroke(1.dp, avatarStateAccentColor(avatarState).copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
                    .testTag("studio_avatar_preview")
            ) {
                TaraFullScreenAvatar(
                    renderMode = voiceSettings.renderMode,
                    stateMachine = viewModel.animationStateMachine,
                    expressiveEnabled = voiceSettings.expressiveAnimationsEnabled,
                    avatarGender = voiceSettings.avatarGender,
                    avatarState = avatarState,
                    mouthOpenness = mouthOpenness,
                    micRmsAmplitude = micRms
                )
            }
        } else {
            TaraAvatar3D(
                avatarGender = voiceSettings.avatarGender,
                avatarState = avatarState,
                mouthOpenness = mouthOpenness,
                micRmsAmplitude = micRms,
                phonemeShape = currentPhoneme,
                avatarSize = 230.dp,
                interactiveGaze = true,
                modifier = Modifier.testTag("studio_avatar_preview")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Active Emotion & Animation Directive Telemetry Pill
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF0F172A),
            border = BorderStroke(1.dp, avatarStateAccentColor(avatarState).copy(alpha = 0.6f))
        ) {
            Text(
                text = "State: ${avatarState.name} • Emotion: ${emotionDirective.emotion} • Gesture: ${emotionDirective.gesture}",
                color = avatarStateAccentColor(avatarState),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Expressive Animation Toggle (lets user customize or disable expressive emotional animations)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
            border = BorderStroke(1.dp, Color(0xFF1E293B)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Expressive Emotion Animations", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("Synchronize facial expressions, gestures & voice tone", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                Switch(
                    checked = voiceSettings.expressiveAnimationsEnabled,
                    onCheckedChange = { viewModel.updateExpressiveAnimations(it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonEmerald),
                    modifier = Modifier.testTag("expressive_animations_switch")
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Walking Animation Toggle
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
            border = BorderStroke(1.dp, Color(0xFF1E293B)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Walking Gait Animation", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("Natural full-body stride & arm counter-swing", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                Switch(
                    checked = isWalking,
                    onCheckedChange = { viewModel.setWalkingEnabled(it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = CyberCyan),
                    modifier = Modifier.testTag("walking_animation_switch")
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 10-State Animation State Machine Tester
        Text(
            text = "TEST 10-STATE ANIMATION MACHINE",
            color = Color(0xFF64748B),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            modifier = Modifier
                .align(Alignment.Start)
                .padding(bottom = 8.dp)
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AvatarState.entries.forEach { state ->
                val chipColor = avatarStateAccentColor(state)
                val isActive = avatarState == state
                ExpressionChip(
                    label = state.name.lowercase().replaceFirstChar { it.uppercase() },
                    color = chipColor,
                    isSelected = isActive,
                    onClick = { viewModel.testExpression(state) }
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Voice Test Button
        Button(
            onClick = {
                val greeting = if (voiceSettings.avatarGender == AvatarGender.FEMALE) {
                    "Namaste! Main Tara hoon. Meri awaaz, expressions, aur body gestures ab ek saath synchronized hain."
                } else {
                    "Namaste! Main Tarun hoon. Natural 3D skeletal gestures ab active hain."
                }
                viewModel.speakText(greeting)
            },
            colors = ButtonDefaults.buttonColors(containerColor = CyberCyan),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("test_voice_avatar_button")
        ) {
            Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = Color.Black)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Test Voice & Lip-Sync Animation", color = Color.Black, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Honest GLB / 3D Rig Status & Architecture Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            border = BorderStroke(1.dp, Color(0xFF334155)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ViewInAr, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("3D GLB/GLTF & ANIMATION ARCHITECTURE", color = Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                when (val s = glbStatus) {
                    is GlbModelStatus.CustomGlbReady -> {
                        SpecRow("Custom GLB Active", s.assetPath)
                        SpecRow("Meshes / Joints", "${s.meshCount} meshes • ${s.jointCount} bones")
                        SpecRow("Blendshapes", if (s.hasMorphTargets) "8 Facial Morphs Active" else "Bone-driven")
                        if (s.animationNames.isNotEmpty()) {
                            SpecRow("GLB Clips", s.animationNames.joinToString(", "))
                        }
                    }
                    is GlbModelStatus.RiggedPlaceholderActive -> {
                        SpecRow("3D Rig Status", "Working OpenGL ES Placeholder")
                        SpecRow("Drop-in Asset Path", s.expectedAssetPath)
                        Text(
                            text = "To swap in your final rigged 3D character, add tara_avatar.glb inside app/src/main/assets/models/ (see README_3D_MODEL.md).",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                SpecRow("State Machine", "Single-active 10-state smooth interpolation")
                SpecRow("Blink & Lip-Sync", "Autonomous 3.8s blink + live speech mouth")
            }
        }
    }
}

@Composable
private fun SpecRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(value, color = CyberCyan, fontSize = 12.sp)
    }
}

@Composable
private fun ExpressionChip(
    label: String,
    color: Color,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) color.copy(alpha = 0.28f) else color.copy(alpha = 0.12f),
        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, color.copy(alpha = if (isSelected) 1f else 0.65f)),
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag("expression_${label.lowercase()}")
    ) {
        Text(
            text = label,
            color = if (isSelected) Color.White else color,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}
