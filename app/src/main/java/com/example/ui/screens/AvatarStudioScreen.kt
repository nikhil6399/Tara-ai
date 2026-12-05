package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AvatarState
import com.example.ui.TaraViewModel
import com.example.ui.components.TaraPhotoAvatar
import com.example.ui.theme.CyberCyan

private val TaraPhotoExpressions = listOf(
    "neutral", "gentle_smile", "happy", "excited", "laughing",
    "listening", "thinking", "confused", "curious", "surprised",
    "shocked", "concerned", "sad", "disappointed", "comforting",
    "calm", "serious", "explaining", "encouraging", "waving"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AvatarStudioScreen(
    viewModel: TaraViewModel,
    modifier: Modifier = Modifier
) {
    val avatarState by viewModel.avatarState.collectAsState()
    val emotionDirective by viewModel.emotionDirective.collectAsState()
    var emotion by remember { mutableStateOf(emotionDirective.emotion.ifBlank { "neutral" }) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF071326))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "TARA PHOTO EXPRESSIONS",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            "One consistent portrait • expressions follow conversation tone",
            color = Color(0xFF9FB3CC),
            fontSize = 12.sp
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp)
                .testTag("studio_avatar_preview"),
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF10213A)
        ) {
            TaraPhotoAvatar(
                emotion = emotion,
                avatarState = avatarState,
                modifier = Modifier.fillMaxSize()
            )
        }
        Text(
            "Current expression: $emotion",
            color = CyberCyan,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            TaraPhotoExpressions.forEach { expression ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF142944),
                    modifier = Modifier.clickable { emotion = expression }
                ) {
                    Text(
                        expression.replace('_', ' '),
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}
