package com.example.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MessageSender
import kotlin.math.max

@Composable
fun JarvisLiveVoiceScreen(
    viewModel: TaraViewModel,
    onClose: () -> Unit
) {
    val isListening by viewModel.speechRecognizer.isListening.collectAsState()
    val isAlwaysOn by viewModel.speechRecognizer.isAlwaysOnActive.collectAsState()
    val isSpeaking by viewModel.voiceEngine.isSpeaking.collectAsState()
    val amplitude by viewModel.speechRecognizer.rmsAmplitude.collectAsState()
    val mouth by viewModel.voiceEngine.mouthOpenness.collectAsState()
    val transcript by viewModel.liveTranscript.collectAsState()
    val messages by viewModel.chatMessages.collectAsState()
    val micActive = isListening || isAlwaysOn
    val status = when {
        isSpeaking -> "TARA बोल रही है"
        micActive -> "मैं सुन रही हूँ..."
        else -> "बात शुरू करने के लिए Mic दबाएँ"
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.activateMicListening()
    }
    val lastReply = messages.lastOrNull { it.sender != MessageSender.USER }?.text.orEmpty()

    val transition = rememberInfiniteTransition(label = "jarvis_orb")
    val pulse by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isSpeaking || micActive) 900 else 1800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )
    val glow = if (isSpeaking) Color(0xFFFF4F9A) else Color(0xFF00D9FF)
    val activity = max(if (isSpeaking) mouth else amplitude, 0.12f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF102B50), Color(0xFF071321), Color(0xFF02050D))
                )
            )
            .testTag("jarvis_live_voice_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("TARA", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                    Text("VOICE INTERFACE", color = Color(0xFF7DD3FC), fontSize = 10.sp, letterSpacing = 2.sp)
                }
                IconButton(onClick = onClose, modifier = Modifier.testTag("jarvis_close_button")) {
                    Icon(Icons.Default.Close, contentDescription = "Close live voice", tint = Color.White)
                }
            }

            Spacer(Modifier.weight(0.65f))
            Text(
                text = status,
                color = Color(0xFFE5F7FF),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))

            Box(
                modifier = Modifier.size(270.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
                    val base = size.minDimension * 0.29f * pulse
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glow.copy(alpha = 0.34f), glow.copy(alpha = 0.08f), Color.Transparent),
                            center = center,
                            radius = base * 2.3f
                        ),
                        radius = base * 2.3f,
                        center = center
                    )
                    drawCircle(
                        color = glow.copy(alpha = 0.5f),
                        radius = base * 1.62f,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                    drawCircle(
                        color = Color(0xFF60A5FA).copy(alpha = 0.45f),
                        radius = base * 1.34f,
                        center = center,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White, glow, Color(0xFF073B62)),
                            center = center - androidx.compose.ui.geometry.Offset(base * 0.28f, base * 0.32f),
                            radius = base * 1.55f
                        ),
                        radius = base * (0.82f + activity * 0.22f),
                        center = center
                    )
                    val ringRadius = base * (1.82f + activity * 0.14f)
                    drawArc(
                        color = glow.copy(alpha = 0.85f),
                        startAngle = -90f,
                        sweepAngle = 210f,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(center.x - ringRadius, center.y - ringRadius),
                        size = androidx.compose.ui.geometry.Size(ringRadius * 2f, ringRadius * 2f),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            Surface(
                color = Color.White.copy(alpha = 0.07f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = transcript.ifBlank { lastReply.ifBlank { "नमस्ते! मैं TARA हूँ। आप बोल सकते हैं।" } },
                    color = Color.White,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }

            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (micActive) glow else Color(0xFF15263A),
                    shape = CircleShape,
                    border = androidx.compose.foundation.BorderStroke(1.dp, glow.copy(alpha = 0.65f)),
                    modifier = Modifier.size(76.dp),
                    onClick = {
                        if (micActive) {
                            viewModel.stopVoiceSystem()
                        } else if (viewModel.hasMicPermission()) {
                            viewModel.activateMicListening()
                        } else {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (micActive) Icons.Default.Mic else Icons.Default.MicOff,
                            contentDescription = if (micActive) "Stop microphone" else "Start microphone",
                            tint = if (micActive) Color(0xFF04111D) else Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Spacer(Modifier.size(28.dp))
                Surface(
                    color = Color(0xFF3B1524),
                    shape = CircleShape,
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFF6B9D).copy(alpha = 0.7f)),
                    modifier = Modifier.size(58.dp),
                    onClick = {
                        viewModel.stopVoiceSystem()
                        viewModel.stopSpeaking()
                        onClose()
                    }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Stop, contentDescription = "End voice session", tint = Color(0xFFFF8FB8), modifier = Modifier.size(24.dp))
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("MIC " + (if (micActive) "ON" else "OFF") + "  •  PHONE VOICE", color = Color(0xFF8AA4BC), fontSize = 10.sp, letterSpacing = 1.sp)
            Spacer(Modifier.height(12.dp))
        }
    }
}
