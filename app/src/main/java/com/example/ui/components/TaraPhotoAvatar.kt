package com.example.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.data.model.AvatarState

/**
 * Photo-first TARA avatar. Emotion-specific drawable assets can be dropped in
 * as tara_emotion_<name>.png without changing the UI code. Until those assets
 * exist, the approved master portrait is used as a safe fallback.
 */
@Composable
fun TaraPhotoAvatar(
    emotion: String,
    avatarState: AvatarState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val normalized = emotion.trim().lowercase()
        .replace('-', '_')
        .replace(' ', '_')
    val known = setOf(
        "neutral", "gentle_smile", "happy", "excited", "laughing",
        "listening", "thinking", "confused", "curious", "surprised",
        "shocked", "concerned", "sad", "disappointed", "comforting",
        "calm", "serious", "explaining", "encouraging", "waving"
    )
    val emotionName = if (normalized in known) normalized else when (avatarState) {
        AvatarState.HAPPY -> "happy"
        AvatarState.SAD -> "sad"
        AvatarState.THINKING -> "thinking"
        AvatarState.SURPRISED -> "surprised"
        AvatarState.EMPATHETIC -> "comforting"
        AvatarState.EXPLAINING -> "explaining"
        AvatarState.LISTENING -> "listening"
        AvatarState.TALKING -> "gentle_smile"
        AvatarState.ANGRY -> "serious"
        AvatarState.IDLE -> "neutral"
    }
    val emotionResource = context.resources.getIdentifier(
        "tara_emotion_$emotionName", "drawable", context.packageName
    )
    val drawable = if (emotionResource != 0) emotionResource else R.drawable.img_tara_female

    Crossfade(
        targetState = drawable,
        animationSpec = tween(durationMillis = 320),
        label = "tara_photo_emotion",
        modifier = modifier
    ) { imageId ->
        Image(
            painter = painterResource(imageId),
            contentDescription = "TARA expression: $emotionName",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}
