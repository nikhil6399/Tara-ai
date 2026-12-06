package com.example.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ClassroomScreen
import com.example.ui.screens.ImageGeneratorScreen
import com.example.ui.screens.PhoneControlScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.VideoGeneratorScreen
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.DeepObsidianBackground
import com.example.ui.theme.IndianSaffron
import com.example.ui.theme.NeonEmerald

data class NavSectionItem(
    val section: TaraSection,
    val icon: ImageVector,
    val label: String
)

@Composable
fun MainScreen(viewModel: TaraViewModel) {
    var showJarvisLive by remember { mutableStateOf(false) }
    val currentSection by viewModel.currentSection.collectAsState()
    val voiceSettings by viewModel.voiceSettings.collectAsState()
    val isListening by viewModel.speechRecognizer.isListening.collectAsState()
    val isAlwaysOnActive by viewModel.speechRecognizer.isAlwaysOnActive.collectAsState()
    val isSpeaking by viewModel.voiceEngine.isSpeaking.collectAsState()

    BackHandler(enabled = showJarvisLive) {
        showJarvisLive = false
        viewModel.stopVoiceSystem()
    }

    BackHandler(enabled = !showJarvisLive && currentSection != TaraSection.ASSISTANT) {
        viewModel.selectSection(TaraSection.ASSISTANT)
    }

    val navItems = listOf(
        NavSectionItem(TaraSection.ASSISTANT, Icons.Default.Face, "TARA"),
        NavSectionItem(TaraSection.CHAT, Icons.Default.Chat, "Chat"),
        NavSectionItem(TaraSection.CLASSROOM, Icons.Default.School, "Class"),
        NavSectionItem(TaraSection.PHONE_CONTROL, Icons.Default.PhoneAndroid, "Phone"),
        NavSectionItem(TaraSection.IMAGE_GEN, Icons.Default.AutoAwesome, "Photo"),
        NavSectionItem(TaraSection.VIDEO_GEN, Icons.Default.Movie, "Video"),
        NavSectionItem(TaraSection.PROFILE, Icons.Default.Person, "Profile")
    )

    val avatarDrawable = if (voiceSettings.avatarGender == AvatarGender.FEMALE) {
        R.drawable.img_tara_female
    } else {
        R.drawable.img_tara_male
    }

    val isFullScreenAssistant = currentSection == TaraSection.ASSISTANT
    val showFullScreenVoice = isFullScreenAssistant && showJarvisLive

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepObsidianBackground)
            .then(if (!isFullScreenAssistant) Modifier.statusBarsPadding() else Modifier),
        containerColor = DeepObsidianBackground,
        topBar = {
            if (!isFullScreenAssistant) {
                TopAppBarHeader(
                    currentSection = currentSection,
                    avatarDrawable = avatarDrawable,
                    isListening = isListening || isAlwaysOnActive,
                    isSpeaking = isSpeaking,
                    onAvatarClick = { viewModel.openProfileWithTab(ProfileTab.HISTORY) }
                )
            }
        },
        bottomBar = {
            if (!showFullScreenVoice) {
                BottomNavCategoryBar(
                    navItems = navItems,
                    currentSection = currentSection,
                    isTranslucent = isFullScreenAssistant,
                    onSelectSection = { viewModel.selectSection(it) }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isFullScreenAssistant) {
                        Modifier.padding(bottom = if (showFullScreenVoice) 0.dp else innerPadding.calculateBottomPadding())
                    } else {
                        Modifier.padding(innerPadding)
                    }
                )
                .background(DeepObsidianBackground)
        ) {
            if (showFullScreenVoice) {
                JarvisLiveVoiceScreen(
                    viewModel = viewModel,
                    onClose = {
                        viewModel.stopVoiceSystem()
                        showJarvisLive = false
                    }
                )
            } else when (currentSection) {
                TaraSection.ASSISTANT -> AssistantScreen(
                    viewModel = viewModel,
                    onNavigateSection = { viewModel.selectSection(it) },
                    onOpenLiveVoice = { showJarvisLive = true }
                )
                TaraSection.CHAT -> ChatScreen(viewModel = viewModel)
                TaraSection.CLASSROOM -> ClassroomScreen(viewModel = viewModel)
                TaraSection.PHONE_CONTROL -> PhoneControlScreen(viewModel = viewModel)
                TaraSection.IMAGE_GEN -> ImageGeneratorScreen(viewModel = viewModel)
                TaraSection.VIDEO_GEN -> VideoGeneratorScreen(viewModel = viewModel)
                TaraSection.PROFILE -> ProfileScreen(viewModel = viewModel)
            }
        }
    }
}

@Composable
fun TopAppBarHeader(
    currentSection: TaraSection,
    avatarDrawable: Int,
    isListening: Boolean,
    isSpeaking: Boolean,
    onAvatarClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .border(
                            1.5.dp,
                            when {
                                isSpeaking -> Color(0xFFFF6B9D)
                                isListening -> CyberCyan
                                else -> Color(0xFF334155)
                            },
                            CircleShape
                        )
                        .clickable(onClick = onAvatarClick)
                        .testTag("top_avatar_indicator"),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = avatarDrawable),
                        contentDescription = "Profile & History",
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "TARA AI",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            letterSpacing = 0.5.sp
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "🇮🇳", fontSize = 14.sp)
                    }
                    Text(
                        text = currentSection.title,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = CyberCyan
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF1E293B),
                border = BorderStroke(1.dp, Color(0xFF334155))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(
                                when {
                                    isSpeaking -> Color(0xFFFF6B9D)
                                    isListening -> CyberCyan
                                    else -> NeonEmerald
                                },
                                CircleShape
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            isSpeaking -> "Speaking"
                            isListening -> "Mic On"
                            else -> "Ready"
                        },
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
fun BottomNavCategoryBar(
    navItems: List<NavSectionItem>,
    currentSection: TaraSection,
    isTranslucent: Boolean,
    onSelectSection: (TaraSection) -> Unit
) {
    Surface(
        color = if (isTranslucent) Color(0xFF070C18).copy(alpha = 0.88f) else Color(0xFF0C1322),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            navItems.forEach { item ->
                val isSelected = item.section == currentSection
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) CyberCyan.copy(alpha = 0.22f) else Color.Transparent,
                    border = if (isSelected) BorderStroke(1.dp, CyberCyan) else null,
                    modifier = Modifier
                        .clickable { onSelectSection(item.section) }
                        .testTag("nav_tab_${item.label.lowercase().replace(" ", "_")}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = if (isSelected) CyberCyan else Color(0xFF94A3B8),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = item.label,
                            color = if (isSelected) Color.White else Color(0xFF94A3B8),
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}
