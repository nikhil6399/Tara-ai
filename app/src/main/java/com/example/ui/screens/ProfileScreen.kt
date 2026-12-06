package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AvatarGender
import com.example.ui.ProfileTab
import com.example.ui.TaraViewModel
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.NeonEmerald

@Composable
fun ProfileScreen(
    viewModel: TaraViewModel,
    modifier: Modifier = Modifier
) {
    val selectedTab by viewModel.selectedProfileTab.collectAsState()
    val voiceSettings by viewModel.voiceSettings.collectAsState()
    val isAlwaysOnActive by viewModel.speechRecognizer.isAlwaysOnActive.collectAsState()

    val avatarDrawable = if (voiceSettings.avatarGender == AvatarGender.FEMALE) {
        R.drawable.img_tara_female
    } else {
        R.drawable.img_tara_male
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("profile_screen_root")
    ) {
        // Profile Header Card
        Surface(
            color = Color(0xFF0F172A),
            border = BorderStroke(1.dp, Color(0xFF1E293B)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = avatarDrawable),
                        contentDescription = "Profile Avatar",
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .border(2.dp, CyberCyan, CircleShape)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (voiceSettings.avatarGender == AvatarGender.FEMALE) "TARA AI ❤️" else "TARUN AI",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${voiceSettings.voiceStyle.displayName} • ${if (isAlwaysOnActive) "Mic Always On" else "Ready"}",
                            color = if (isAlwaysOnActive) NeonEmerald else Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // Scrollable Profile Sub-Tabs (History, Memory, Reminders, Voice, Avatar, Privacy)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .background(Color(0xFF0F172A), RoundedCornerShape(16.dp))
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(16.dp))
                .horizontalScroll(rememberScrollState())
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ProfileSubTabItem(ProfileTab.HISTORY, Icons.Default.History, selectedTab == ProfileTab.HISTORY) {
                viewModel.selectProfileTab(ProfileTab.HISTORY)
            }
            ProfileSubTabItem(ProfileTab.MEMORY, Icons.Default.Psychology, selectedTab == ProfileTab.MEMORY) {
                viewModel.selectProfileTab(ProfileTab.MEMORY)
            }
            ProfileSubTabItem(ProfileTab.REMINDERS, Icons.Default.Alarm, selectedTab == ProfileTab.REMINDERS) {
                viewModel.selectProfileTab(ProfileTab.REMINDERS)
            }
            ProfileSubTabItem(ProfileTab.VOICE, Icons.Default.RecordVoiceOver, selectedTab == ProfileTab.VOICE) {
                viewModel.selectProfileTab(ProfileTab.VOICE)
            }
            ProfileSubTabItem(ProfileTab.AVATAR, Icons.Default.Face, selectedTab == ProfileTab.AVATAR) {
                viewModel.selectProfileTab(ProfileTab.AVATAR)
            }
            ProfileSubTabItem(ProfileTab.PRIVACY, Icons.Default.Security, selectedTab == ProfileTab.PRIVACY) {
                viewModel.selectProfileTab(ProfileTab.PRIVACY)
            }
            ProfileSubTabItem(ProfileTab.API, Icons.Default.Settings, selectedTab == ProfileTab.API) {
                viewModel.selectProfileTab(ProfileTab.API)
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Box(modifier = Modifier.weight(1f)) {
            when (selectedTab) {
                ProfileTab.HISTORY -> HistoryScreen(viewModel = viewModel)
                ProfileTab.MEMORY -> MemoryVaultScreen(viewModel = viewModel)
                ProfileTab.REMINDERS -> DailyRemindersScreen(viewModel = viewModel)
                ProfileTab.VOICE -> VoiceSettingsScreen(viewModel = viewModel)
                ProfileTab.AVATAR -> AvatarStudioScreen(viewModel = viewModel)
                ProfileTab.PRIVACY -> PrivacyScreen(viewModel = viewModel)
                ProfileTab.API -> ApiSettingsScreen(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun ProfileSubTabItem(
    tab: ProfileTab,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) CyberCyan.copy(alpha = 0.2f) else Color.Transparent,
        border = if (isSelected) BorderStroke(1.dp, CyberCyan) else null,
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag("profile_tab_${tab.label.lowercase()}")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = tab.label,
                tint = if (isSelected) CyberCyan else Color(0xFF94A3B8),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = tab.label,
                color = if (isSelected) Color.White else Color(0xFF94A3B8),
                fontSize = 11.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}
