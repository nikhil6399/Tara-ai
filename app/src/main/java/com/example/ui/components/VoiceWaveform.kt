package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.sin

@Composable
fun VoiceWaveform(
    amplitude: Float, // 0.0f .. 1.0f
    isActive: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    barCount: Int = 28,
    primaryColor: Color = Color(0xFF00E5FF), // Cyber Cyan
    secondaryColor: Color = Color(0xFFFF9933) // Saffron
) {
    val infiniteTransition = rememberInfiniteTransition(label = "waveform_phase")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .testTag("voice_waveform_canvas")
    ) {
        val width = size.width
        val canvasHeight = size.height
        val barWidth = (width / (barCount * 1.6f)).coerceIn(2.dp.toPx(), 8.dp.toPx())
        val spacing = (width - (barCount * barWidth)) / (barCount + 1)
        val centerY = canvasHeight / 2

        val brush = Brush.horizontalGradient(
            colors = listOf(primaryColor, secondaryColor, primaryColor)
        )

        for (i in 0 until barCount) {
            val x = spacing + i * (barWidth + spacing)

            // Wave calculation based on sine, phase and audio amplitude
            val normalizedIndex = i.toFloat() / barCount
            val wave = sin((normalizedIndex * 4 * Math.PI + phase).toDouble()).toFloat()
            val envelope = sin((normalizedIndex * Math.PI).toDouble()).toFloat() // Center peak

            val barHeight = if (isActive) {
                val dynamicHeight = (amplitude * canvasHeight * 0.85f * (0.35f + 0.65f * kotlin.math.abs(wave) * envelope))
                dynamicHeight.coerceIn(4.dp.toPx(), canvasHeight)
            } else {
                (3.dp.toPx() + 2.dp.toPx() * kotlin.math.abs(wave)).coerceIn(2.dp.toPx(), 8.dp.toPx())
            }

            val top = centerY - (barHeight / 2)

            drawRoundRect(
                brush = brush,
                topLeft = Offset(x, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2, barWidth / 2),
                alpha = if (isActive) 0.95f else 0.35f
            )
        }
    }
}
