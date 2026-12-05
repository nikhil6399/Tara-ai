package com.example.ui.components

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.avatar3d.TaraAnimationStateMachine
import com.example.avatar3d.TaraRigged3DSurfaceView
import com.example.data.model.AvatarGender
import com.example.data.model.AvatarRenderMode
import com.example.data.model.AvatarState
import com.example.data.model.EmotionAnimationDirective
import kotlinx.coroutines.delay

fun avatarStateAccentColor(state: AvatarState): Color = when (state) {
    AvatarState.IDLE -> Color(0xFF00B0FF)
    AvatarState.LISTENING -> Color(0xFF00E5FF)
    AvatarState.THINKING -> Color(0xFF8B5CF6)
    AvatarState.TALKING -> Color(0xFFFF6B9D)
    AvatarState.HAPPY -> Color(0xFFFFB300)
    AvatarState.SAD -> Color(0xFF60A5FA)
    AvatarState.ANGRY -> Color(0xFFF97316)
    AvatarState.SURPRISED -> Color(0xFFFF4081)
    AvatarState.EMPATHETIC -> Color(0xFF34D399)
    AvatarState.EXPLAINING -> Color(0xFF38BDF8)
}

/**
 * Full-body digital human stage fitted cleanly inside the unobstructed center region so
 * head, hair clip, outfit, legs, and sneakers are 100% visible with zero cropping.
 *
 * Supports two honest rendering modes:
 * 1. REFERENCE_VIDEO: Plays the user's animated TARA companion video (R.raw.tara_live_companion)
 *    with aspect-fit TextureView matrix scaling and uncropped img_tara_female fallback.
 * 2. SKELETAL_3D: Real-time OpenGL ES 2.0 articulated 3D skeletal placeholder driven by
 *    TaraAnimationStateMachine (ready to swap for assets/models/tara_avatar.glb).
 */
@Composable
fun TaraFullScreenAvatar(
    renderMode: AvatarRenderMode,
    stateMachine: TaraAnimationStateMachine,
    expressiveEnabled: Boolean,
    avatarGender: AvatarGender,
    avatarState: AvatarState,
    mouthOpenness: Float,
    micRmsAmplitude: Float,
    modifier: Modifier = Modifier
) {
    val emotionDirective by stateMachine.currentDirective.collectAsState()
    val infiniteTransition = rememberInfiniteTransition(label = "companion_stage_motion")

    val breathingScale by infiniteTransition.animateFloat(
        initialValue = 0.992f,
        targetValue = 1.012f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathing_scale"
    )

    val bodySwayDeg by infiniteTransition.animateFloat(
        initialValue = -0.8f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "body_sway"
    )

    val gentleBounceY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = when (avatarState) {
            AvatarState.HAPPY -> -5f
            AvatarState.TALKING, AvatarState.EXPLAINING -> -3.5f
            AvatarState.SURPRISED -> -4f
            AvatarState.EMPATHETIC, AvatarState.SAD -> 2f
            else -> -1.5f
        },
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (avatarState == AvatarState.HAPPY || avatarState == AvatarState.TALKING) 650 else 2400,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "gentle_bounce"
    )

    val speechWeight by animateFloatAsState(
        targetValue = if (avatarState == AvatarState.TALKING || avatarState == AvatarState.EXPLAINING) mouthOpenness else 0f,
        animationSpec = tween(90),
        label = "speech_weight"
    )

    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var orbitYawDeg by remember { mutableFloatStateOf(0f) }

    val auraColor = avatarStateAccentColor(avatarState)
    val voiceIntensity = when (avatarState) {
        AvatarState.TALKING, AvatarState.EXPLAINING -> (mouthOpenness * 0.45f).coerceIn(0.14f, 0.48f)
        AvatarState.HAPPY, AvatarState.SURPRISED -> 0.36f
        AvatarState.LISTENING -> (micRmsAmplitude * 0.35f).coerceIn(0.10f, 0.38f)
        AvatarState.THINKING, AvatarState.EMPATHETIC -> 0.28f
        else -> 0.12f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(stateMachine) {
                detectDragGestures(
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragOffsetX = (dragOffsetX + dragAmount.x * 0.04f).coerceIn(-12f, 12f)
                        dragOffsetY = (dragOffsetY + dragAmount.y * 0.04f).coerceIn(-8f, 8f)
                        orbitYawDeg = (orbitYawDeg + dragAmount.x * 0.18f).coerceIn(-38f, 38f)
                        val normX = ((change.position.x / size.width.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                        val normY = ((change.position.y / size.height.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                        stateMachine.setEyeGazeTarget(normX, normY)
                    },
                    onDragEnd = {
                        dragOffsetX = 0f
                        dragOffsetY = 0f
                        orbitYawDeg = 0f
                    }
                )
            }
            .testTag("tara_fullscreen_avatar"),
        contentAlignment = Alignment.Center
    ) {
        if (renderMode == AvatarRenderMode.SKELETAL_3D || avatarGender == AvatarGender.MALE) {
            TaraRigged3DSurfaceView(
                stateMachine = stateMachine,
                avatarGender = avatarGender,
                mouthOpenness = mouthOpenness,
                yawOrbitDeg = orbitYawDeg,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("avatar_3d_skeletal_surface")
            )
        } else {
            // Live Reference Animated Video + Uncropped Fit Reference Image Fallback
            val motionModifier = if (expressiveEnabled) {
                Modifier.graphicsLayer {
                    val activeScale = breathingScale + (speechWeight * 0.008f)
                    scaleX = activeScale
                    scaleY = activeScale
                    transformOrigin = TransformOrigin(0.5f, 0.92f)
                    rotationZ = bodySwayDeg + (dragOffsetX * 0.08f)
                    rotationY = (speechWeight * 1.4f) + (dragOffsetX * 0.20f)
                    cameraDistance = 20f * density
                    translationX = dragOffsetX
                    translationY = gentleBounceY + dragOffsetY
                }
            } else {
                Modifier
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .then(motionModifier),
                contentAlignment = Alignment.Center
            ) {
                TaraReferenceVideoPlayer(
                    avatarState = avatarState,
                    emotionDirective = emotionDirective,
                    mouthOpenness = mouthOpenness,
                    expressiveEnabled = expressiveEnabled,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

private data class VideoEmotionWindow(
    val startMs: Int,
    val endMs: Int,
    val speed: Float
)

private fun resolveVideoEmotionWindow(
    avatarState: AvatarState,
    emotionDirective: EmotionAnimationDirective,
    mouthOpenness: Float,
    expressiveEnabled: Boolean
): VideoEmotionWindow {
    if (!expressiveEnabled) {
        return VideoEmotionWindow(startMs = 0, endMs = 6800, speed = 0.85f)
    }
    val speakingActive = mouthOpenness > 0.03f
    val intensityBoost = (emotionDirective.intensity.coerceIn(0.2f, 1.0f) - 0.5f) * 0.14f
    val emoLower = emotionDirective.emotion.lowercase()

    return when {
        avatarState == AvatarState.HAPPY || avatarState == AvatarState.SURPRISED ||
            emoLower == "happy" || emoLower == "excited" || emoLower == "playful" || emoLower == "surprised" -> {
            val baseSpeed = if (speakingActive) 1.08f + intensityBoost else 0.92f
            VideoEmotionWindow(startMs = 4200, endMs = 6750, speed = baseSpeed.coerceIn(0.80f, 1.25f))
        }
        avatarState == AvatarState.EMPATHETIC || avatarState == AvatarState.SAD ||
            emoLower == "empathetic" || emoLower == "caring" || emoLower == "sad" -> {
            val baseSpeed = if (speakingActive) 0.90f else 0.80f
            VideoEmotionWindow(startMs = 3900, endMs = 6450, speed = baseSpeed)
        }
        avatarState == AvatarState.TALKING || avatarState == AvatarState.EXPLAINING ||
            avatarState == AvatarState.ANGRY || speakingActive -> {
            val baseSpeed = 0.96f + (mouthOpenness * 0.18f)
            VideoEmotionWindow(startMs = 2150, endMs = 4350, speed = baseSpeed.coerceIn(0.88f, 1.22f))
        }
        avatarState == AvatarState.THINKING -> {
            VideoEmotionWindow(startMs = 200, endMs = 1950, speed = 0.56f)
        }
        else -> {
            VideoEmotionWindow(startMs = 0, endMs = 2150, speed = 0.72f)
        }
    }
}

/**
 * Plays R.raw.tara_live_companion with strict FIT-INSIDE aspect scaling (never cropping head or shoes),
 * muted audio so TTS voice stays clear, and R.drawable.img_tara_female (ContentScale.Fit) underneath
 * while the video prepares or in Robolectric test environments.
 *
 * Synchronizes video segment loops and playback tempo directly with TARA's speaking & emotion state.
 */
@Composable
private fun TaraReferenceVideoPlayer(
    avatarState: AvatarState,
    emotionDirective: EmotionAnimationDirective,
    mouthOpenness: Float,
    expressiveEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isVideoReady by remember { mutableStateOf(false) }

    val videoState = remember {
        object {
            var mediaPlayer: MediaPlayer? = null
            var surface: Surface? = null
            var videoWidth: Int = 9
            var videoHeight: Int = 16
            var currentWindowStart: Int = -1
            var lastSpeed: Float = -1f
        }
    }

    val targetWindow = resolveVideoEmotionWindow(
        avatarState = avatarState,
        emotionDirective = emotionDirective,
        mouthOpenness = mouthOpenness,
        expressiveEnabled = expressiveEnabled
    )

    LaunchedEffect(isVideoReady, targetWindow.startMs, targetWindow.endMs, targetWindow.speed) {
        if (!isVideoReady) return@LaunchedEffect
        val mp = videoState.mediaPlayer ?: return@LaunchedEffect

        if (kotlin.math.abs(videoState.lastSpeed - targetWindow.speed) >= 0.04f) {
            try {
                mp.playbackParams = PlaybackParams().setSpeed(targetWindow.speed)
                videoState.lastSpeed = targetWindow.speed
            } catch (_: Exception) {
            }
        }

        if (videoState.currentWindowStart != targetWindow.startMs) {
            videoState.currentWindowStart = targetWindow.startMs
            try {
                val pos = mp.currentPosition
                if (pos < targetWindow.startMs || pos > targetWindow.endMs) {
                    mp.seekTo(targetWindow.startMs)
                }
            } catch (_: Exception) {
            }
        }

        while (isVideoReady && videoState.mediaPlayer === mp) {
            try {
                if (!mp.isPlaying) mp.start()
                val pos = mp.currentPosition
                if (pos < targetWindow.startMs || pos >= targetWindow.endMs) {
                    mp.seekTo(targetWindow.startMs)
                }
            } catch (_: Exception) {
                break
            }
            delay(85L)
        }
    }

    fun applyFitTransform(tv: TextureView) {
        val vw = tv.width.toFloat()
        val vh = tv.height.toFloat()
        val vidW = videoState.videoWidth.toFloat().coerceAtLeast(1f)
        val vidH = videoState.videoHeight.toFloat().coerceAtLeast(1f)
        if (vw <= 0f || vh <= 0f) return

        val viewRatio = vw / vh
        val videoRatio = vidW / vidH

        val scaleX: Float
        val scaleY: Float
        if (videoRatio > viewRatio) {
            scaleX = 1.0f
            scaleY = viewRatio / videoRatio
        } else {
            scaleX = videoRatio / viewRatio
            scaleY = 1.0f
        }

        val matrix = Matrix()
        matrix.setScale(scaleX, scaleY, vw / 2f, vh / 2f)
        tv.setTransform(matrix)
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                videoState.mediaPlayer?.stop()
                videoState.mediaPlayer?.release()
            } catch (_: Exception) {
            }
            videoState.mediaPlayer = null
            videoState.surface?.release()
            videoState.surface = null
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // Fallback uncropped full-body image (100% Fit — head to sneakers)
        Image(
            painter = painterResource(id = R.drawable.img_tara_female),
            contentDescription = "TARA Full Body Reference Avatar",
            contentScale = ContentScale.Fit,
            alignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (isVideoReady) 0f else 1f)
                .testTag("avatar_character_image")
        )

        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            try {
                                val surface = Surface(st)
                                videoState.surface = surface
                                val mp = MediaPlayer()
                                videoState.mediaPlayer = mp
                                val uri = Uri.parse("android.resource://${ctx.packageName}/${R.raw.tara_live_companion}")
                                mp.setDataSource(ctx, uri)
                                mp.setSurface(surface)
                                mp.isLooping = true
                                mp.setVolume(0f, 0f)
                                mp.setOnVideoSizeChangedListener { _, vidW, vidH ->
                                    videoState.videoWidth = vidW.coerceAtLeast(1)
                                    videoState.videoHeight = vidH.coerceAtLeast(1)
                                    applyFitTransform(this@apply)
                                }
                                mp.setOnPreparedListener { player ->
                                    applyFitTransform(this@apply)
                                    player.start()
                                    isVideoReady = true
                                }
                                mp.prepareAsync()
                            } catch (_: Exception) {
                                isVideoReady = false
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            applyFitTransform(this@apply)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            try {
                                videoState.mediaPlayer?.stop()
                                videoState.mediaPlayer?.release()
                            } catch (_: Exception) {
                            }
                            videoState.mediaPlayer = null
                            videoState.surface?.release()
                            videoState.surface = null
                            isVideoReady = false
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (isVideoReady) 1f else 0.01f)
                .testTag("avatar_reference_video")
        )
    }
}

/**
 * Circular studio avatar preview for Profile / Avatar Studio.
 */
@Composable
fun TaraAvatar3D(
    avatarGender: AvatarGender,
    avatarState: AvatarState,
    mouthOpenness: Float,
    micRmsAmplitude: Float,
    phonemeShape: String,
    modifier: Modifier = Modifier,
    avatarSize: Dp = 220.dp,
    interactiveGaze: Boolean = true
) {
    val infiniteTransition = rememberInfiniteTransition(label = "avatar_motion")

    val breathingOffsetY by infiniteTransition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathing"
    )

    val headTiltAngle by infiniteTransition.animateFloat(
        initialValue = -1.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "head_tilt"
    )

    val nodOffsetY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = when (avatarState) {
            AvatarState.HAPPY -> 6f
            AvatarState.TALKING, AvatarState.EXPLAINING, AvatarState.LISTENING -> 4f
            AvatarState.SURPRISED -> -4f
            else -> 0f
        },
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (avatarState == AvatarState.HAPPY) 420 else 850,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "nodding"
    )

    var gazeOffsetX by remember { mutableFloatStateOf(0f) }
    var gazeOffsetY by remember { mutableFloatStateOf(0f) }

    val glowColor = avatarStateAccentColor(avatarState)

    val imageRes = if (avatarGender == AvatarGender.FEMALE) {
        R.drawable.img_tara_female
    } else {
        R.drawable.img_tara_male
    }

    Box(
        modifier = modifier
            .size(avatarSize)
            .testTag("tara_avatar_container")
            .then(
                if (interactiveGaze) {
                    Modifier.pointerInput(Unit) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                gazeOffsetX = (gazeOffsetX + dragAmount.x * 0.05f).coerceIn(-12f, 12f)
                                gazeOffsetY = (gazeOffsetY + dragAmount.y * 0.05f).coerceIn(-8f, 8f)
                            },
                            onDragEnd = {
                                gazeOffsetX = 0f
                                gazeOffsetY = 0f
                            }
                        )
                    }
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        val pulseScale = 1f + if (avatarState == AvatarState.LISTENING) {
            micRmsAmplitude * 0.25f
        } else if (avatarState == AvatarState.TALKING || avatarState == AvatarState.EXPLAINING) {
            mouthOpenness * 0.16f
        } else 0.04f

        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerOffset = Offset(size.width / 2, size.height / 2)
            val baseRadius = (size.minDimension / 2) - 8.dp.toPx()

            drawCircle(
                color = glowColor.copy(alpha = 0.22f),
                radius = baseRadius * pulseScale,
                center = centerOffset
            )

            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        glowColor.copy(alpha = 0.7f),
                        glowColor.copy(alpha = 0.1f),
                        glowColor.copy(alpha = 0.8f),
                        glowColor.copy(alpha = 0.2f),
                        glowColor.copy(alpha = 0.7f)
                    )
                ),
                radius = baseRadius + 4.dp.toPx(),
                center = centerOffset,
                style = Stroke(width = 2.dp.toPx())
            )
        }

        Box(
            modifier = Modifier
                .size(avatarSize - 24.dp)
                .clip(CircleShape)
                .background(Color(0xFF0A1B3D))
                .border(2.5.dp, glowColor.copy(alpha = 0.85f), CircleShape)
                .shadow(16.dp, CircleShape, spotColor = glowColor)
                .graphicsLayer {
                    translationY = breathingOffsetY + nodOffsetY + gazeOffsetY
                    translationX = gazeOffsetX
                    rotationZ = headTiltAngle + (gazeOffsetX * 0.15f)
                },
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = imageRes),
                contentDescription = "${avatarGender.displayName} Avatar",
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize()
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 12.dp)
                .size(30.dp)
                .background(Color(0xFF0F172A), CircleShape)
                .border(2.dp, glowColor, CircleShape)
                .shadow(6.dp, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(14.dp)) {
                drawCircle(
                    color = glowColor,
                    radius = size.minDimension / 2
                )
            }
        }
    }
}
