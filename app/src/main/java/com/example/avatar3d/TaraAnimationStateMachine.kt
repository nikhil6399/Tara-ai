package com.example.avatar3d

import com.example.data.model.AvatarState
import com.example.data.model.EmotionAnimationDirective
import com.example.data.model.TaraEmotion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.cos
import kotlin.math.sin

/**
 * Interpolated skeletal & facial pose computed cleanly from one active AvatarState at a time.
 * Smooth damping prevents sudden or robotic transitions and guarantees no two conflicting animations collide.
 */
data class AvatarPoseFrame(
    val state: AvatarState = AvatarState.IDLE,
    val headPitchDeg: Float = 0f,
    val headYawDeg: Float = 0f,
    val headRollDeg: Float = 0f,
    val torsoLeanDeg: Float = 0f,
    val torsoSwayDeg: Float = 0f,
    val breathingOffset: Float = 0f,
    val rightShoulderRaiseDeg: Float = 18f,
    val rightShoulderOutDeg: Float = 16f,
    val rightElbowBendDeg: Float = 24f,
    val leftShoulderRaiseDeg: Float = 12f,
    val leftShoulderOutDeg: Float = -15f,
    val leftElbowBendDeg: Float = 18f,
    val smileAmount: Float = 0.45f,
    val eyeOpenness: Float = 1.0f,
    val browTiltDeg: Float = 0f,
    val browLift: Float = 0f,
    val mouthOpenness: Float = 0f,
    val isWalking: Boolean = false,
    val walkBobY: Float = 0f,
    val leftThighSwingDeg: Float = 0f,
    val leftKneeBendDeg: Float = 0f,
    val rightThighSwingDeg: Float = 0f,
    val rightKneeBendDeg: Float = 0f,
    val eyeLookYawDeg: Float = 0f,
    val eyeLookPitchDeg: Float = 0f,
    val frownAmount: Float = 0f,
    val eyeWideAmount: Float = 0f,
    val browDownAmount: Float = 0f
)

class TaraAnimationStateMachine {

    private val _currentState = MutableStateFlow(AvatarState.IDLE)
    val currentState: StateFlow<AvatarState> = _currentState.asStateFlow()

    private val _currentDirective = MutableStateFlow(EmotionAnimationDirective())
    val currentDirective: StateFlow<EmotionAnimationDirective> = _currentDirective.asStateFlow()

    @Volatile
    private var expressiveEnabled: Boolean = true

    @Volatile
    private var walkingEnabled: Boolean = false

    @Volatile
    private var gazeNormX: Float = 0f

    @Volatile
    private var gazeNormY: Float = 0f

    @Volatile
    private var lastGazeTouchAtMs: Long = 0L

    @Volatile
    private var lastTransitionAtMs: Long = System.currentTimeMillis()

    private var smoothedPose = AvatarPoseFrame()

    fun setExpressiveAnimationsEnabled(enabled: Boolean) {
        expressiveEnabled = enabled
        if (!enabled && _currentState.value !in listOf(AvatarState.IDLE, AvatarState.LISTENING, AvatarState.TALKING)) {
            _currentState.value = AvatarState.IDLE
        }
    }

    fun setWalkingEnabled(enabled: Boolean) {
        walkingEnabled = enabled
    }

    fun isWalking(): Boolean = walkingEnabled

    fun setEyeGazeTarget(normX: Float, normY: Float) {
        gazeNormX = normX.coerceIn(-1f, 1f)
        gazeNormY = normY.coerceIn(-1f, 1f)
        lastGazeTouchAtMs = System.currentTimeMillis()
    }

    /**
     * Single-owner atomic state transition. Never allows conflicting animations simultaneously.
     */
    @Synchronized
    fun transitionTo(state: AvatarState, directive: EmotionAnimationDirective? = null) {
        val resolvedState = if (!expressiveEnabled && state !in listOf(AvatarState.IDLE, AvatarState.LISTENING, AvatarState.THINKING, AvatarState.TALKING)) {
            AvatarState.TALKING
        } else {
            state
        }
        _currentState.value = resolvedState
        if (directive != null) {
            _currentDirective.value = directive
        }
        lastTransitionAtMs = System.currentTimeMillis()
    }

    fun applyEmotionDirective(directive: EmotionAnimationDirective, isSpeakingNow: Boolean) {
        val emotion = directive.toTaraEmotion()
        val target = if (!expressiveEnabled) {
            if (isSpeakingNow) AvatarState.TALKING else AvatarState.IDLE
        } else if (isSpeakingNow && emotion == TaraEmotion.CALM) {
            AvatarState.TALKING
        } else {
            emotion.targetState
        }
        transitionTo(target, directive)
    }

    /**
     * Computes the next smoothly interpolated 3D skeletal + facial pose frame for the given timestamp & mouth openness.
     */
    fun stepPoseFrame(
        timeSec: Float,
        mouthOpenness: Float,
        dtSec: Float
    ): AvatarPoseFrame {
        val state = _currentState.value
        val dir = _currentDirective.value
        val intensity = if (expressiveEnabled) dir.intensity.coerceIn(0.25f, 1.0f) else 0.35f

        val breath = sin(timeSec * 1.9f) * 0.014f
        val sway = sin(timeSec * 1.1f) * 1.8f

        // Natural autonomous blink every ~3.8s
        val blinkPhase = timeSec % 3.8f
        val blinkClosure = when {
            blinkPhase in 3.55f..3.67f -> ((blinkPhase - 3.55f) / 0.12f)
            blinkPhase in 3.67f..3.79f -> (1f - (blinkPhase - 3.67f) / 0.12f)
            else -> 0f
        }.coerceIn(0f, 1f)

        val gestureWave = sin(timeSec * 3.2f)
        val gestureWaveSlow = cos(timeSec * 2.1f)

        val target = when (state) {
            AvatarState.IDLE -> AvatarPoseFrame(
                state = state,
                headPitchDeg = sin(timeSec * 0.8f) * 1.8f,
                headYawDeg = sin(timeSec * 0.6f) * 3.0f,
                headRollDeg = cos(timeSec * 0.7f) * 1.5f,
                torsoLeanDeg = 0f,
                torsoSwayDeg = sway * 0.7f,
                breathingOffset = breath,
                rightShoulderRaiseDeg = 12f + sin(timeSec * 1.2f) * 2f,
                rightShoulderOutDeg = 14f,
                rightElbowBendDeg = 20f,
                leftShoulderRaiseDeg = 10f,
                leftShoulderOutDeg = -14f,
                leftElbowBendDeg = 18f,
                smileAmount = 0.48f,
                eyeOpenness = 1.0f - blinkClosure,
                browTiltDeg = 0f,
                browLift = 0.05f,
                mouthOpenness = 0f
            )
            AvatarState.LISTENING -> AvatarPoseFrame(
                state = state,
                headPitchDeg = 3.5f + sin(timeSec * 2.1f) * 2.2f, // subtle attentive nod
                headYawDeg = -2.5f,
                headRollDeg = 4.2f,
                torsoLeanDeg = 3.0f,
                torsoSwayDeg = sway * 0.5f,
                breathingOffset = breath,
                rightShoulderRaiseDeg = 18f,
                rightShoulderOutDeg = 16f,
                rightElbowBendDeg = 32f,
                leftShoulderRaiseDeg = 14f,
                leftShoulderOutDeg = -14f,
                leftElbowBendDeg = 28f,
                smileAmount = 0.55f,
                eyeOpenness = (1.03f - blinkClosure).coerceIn(0f, 1.05f),
                browTiltDeg = 2f,
                browLift = 0.20f,
                mouthOpenness = 0f
            )
            AvatarState.THINKING -> AvatarPoseFrame(
                state = state,
                headPitchDeg = -6.0f,
                headYawDeg = 9.0f + sin(timeSec * 0.9f) * 2f,
                headRollDeg = -6.5f,
                torsoLeanDeg = -1.5f,
                torsoSwayDeg = sway * 0.4f,
                breathingOffset = breath,
                rightShoulderRaiseDeg = 42f,
                rightShoulderOutDeg = 12f,
                rightElbowBendDeg = 92f, // hand near chin pose
                leftShoulderRaiseDeg = 14f,
                leftShoulderOutDeg = -16f,
                leftElbowBendDeg = 34f,
                smileAmount = 0.22f,
                eyeOpenness = (0.88f - blinkClosure * 0.8f).coerceIn(0f, 1f),
                browTiltDeg = -4f,
                browLift = 0.15f,
                mouthOpenness = 0f
            )
            AvatarState.TALKING -> AvatarPoseFrame(
                state = state,
                headPitchDeg = sin(timeSec * 3.8f) * (2.5f + mouthOpenness * 3.5f),
                headYawDeg = sin(timeSec * 1.7f) * 5.0f,
                headRollDeg = cos(timeSec * 1.9f) * 3.0f,
                torsoLeanDeg = 2.0f,
                torsoSwayDeg = sway,
                breathingOffset = breath * 1.2f,
                rightShoulderRaiseDeg = 26f + gestureWave * 10f * intensity,
                rightShoulderOutDeg = 24f + gestureWaveSlow * 6f,
                rightElbowBendDeg = 55f + gestureWave * 14f,
                leftShoulderRaiseDeg = 20f - gestureWaveSlow * 7f * intensity,
                leftShoulderOutDeg = -20f,
                leftElbowBendDeg = 46f + gestureWaveSlow * 10f,
                smileAmount = 0.60f,
                eyeOpenness = 1.0f - blinkClosure,
                browTiltDeg = 1f,
                browLift = 0.18f + mouthOpenness * 0.12f,
                mouthOpenness = mouthOpenness
            )
            AvatarState.HAPPY -> AvatarPoseFrame(
                state = state,
                headPitchDeg = -2.0f + sin(timeSec * 4.2f) * 3.2f,
                headYawDeg = sin(timeSec * 2.2f) * 6.0f,
                headRollDeg = cos(timeSec * 2.5f) * 5.0f,
                torsoLeanDeg = 3.5f,
                torsoSwayDeg = sway * 1.3f,
                breathingOffset = breath * 1.4f,
                rightShoulderRaiseDeg = 48f + gestureWave * 18f * intensity, // joyful raised greeting/excited wave
                rightShoulderOutDeg = 36f + gestureWave * 10f,
                rightElbowBendDeg = 72f + gestureWaveSlow * 16f,
                leftShoulderRaiseDeg = 32f + gestureWaveSlow * 10f * intensity,
                leftShoulderOutDeg = -28f,
                leftElbowBendDeg = 58f,
                smileAmount = 0.95f * intensity,
                eyeOpenness = (0.95f - blinkClosure).coerceIn(0f, 1f),
                browTiltDeg = 4f,
                browLift = 0.35f,
                mouthOpenness = maxOf(mouthOpenness, 0.18f)
            )
            AvatarState.SAD -> AvatarPoseFrame(
                state = state,
                headPitchDeg = 9.5f,
                headYawDeg = sin(timeSec * 0.8f) * 2.0f,
                headRollDeg = -4.0f,
                torsoLeanDeg = 4.5f,
                torsoSwayDeg = sway * 0.35f,
                breathingOffset = breath * 0.8f,
                rightShoulderRaiseDeg = 8f,
                rightShoulderOutDeg = 10f,
                rightElbowBendDeg = 28f,
                leftShoulderRaiseDeg = 8f,
                leftShoulderOutDeg = -10f,
                leftElbowBendDeg = 28f,
                smileAmount = 0.05f,
                eyeOpenness = (0.78f - blinkClosure * 0.7f).coerceIn(0f, 1f),
                browTiltDeg = 8f, // empathetic / inner-up worried brows
                browLift = -0.10f,
                mouthOpenness = mouthOpenness * 0.65f
            )
            AvatarState.ANGRY -> AvatarPoseFrame(
                state = state,
                headPitchDeg = 4.5f,
                headYawDeg = sin(timeSec * 2.8f) * 2.5f,
                headRollDeg = 0f,
                torsoLeanDeg = 4.0f,
                torsoSwayDeg = 0f,
                breathingOffset = breath * 1.5f,
                rightShoulderRaiseDeg = 20f,
                rightShoulderOutDeg = 22f,
                rightElbowBendDeg = 64f,
                leftShoulderRaiseDeg = 20f,
                leftShoulderOutDeg = -22f,
                leftElbowBendDeg = 64f,
                smileAmount = 0.0f,
                eyeOpenness = (0.85f - blinkClosure * 0.5f).coerceIn(0f, 1f),
                browTiltDeg = -14f, // furrowed firm brows (non-aggressive assertive)
                browLift = -0.22f,
                mouthOpenness = mouthOpenness * 0.8f
            )
            AvatarState.SURPRISED -> AvatarPoseFrame(
                state = state,
                headPitchDeg = -6.5f,
                headYawDeg = 0f,
                headRollDeg = 3.0f,
                torsoLeanDeg = -4.0f,
                torsoSwayDeg = 0f,
                breathingOffset = breath * 1.2f,
                rightShoulderRaiseDeg = 42f,
                rightShoulderOutDeg = 34f,
                rightElbowBendDeg = 78f,
                leftShoulderRaiseDeg = 42f,
                leftShoulderOutDeg = -34f,
                leftElbowBendDeg = 78f,
                smileAmount = 0.35f,
                eyeOpenness = 1.15f, // wide surprised eyes
                browTiltDeg = 2f,
                browLift = 0.55f,
                mouthOpenness = maxOf(mouthOpenness, 0.45f)
            )
            AvatarState.EMPATHETIC -> AvatarPoseFrame(
                state = state,
                headPitchDeg = 4.0f + sin(timeSec * 1.4f) * 1.8f,
                headYawDeg = -2.0f,
                headRollDeg = 7.5f, // caring head tilt
                torsoLeanDeg = 4.5f,
                torsoSwayDeg = sway * 0.6f,
                breathingOffset = breath,
                rightShoulderRaiseDeg = 34f,
                rightShoulderOutDeg = 16f,
                rightElbowBendDeg = 74f, // gentle caring hand-over-heart/open gesture
                leftShoulderRaiseDeg = 22f + gestureWaveSlow * 4f,
                leftShoulderOutDeg = -22f,
                leftElbowBendDeg = 46f,
                smileAmount = 0.50f,
                eyeOpenness = (0.90f - blinkClosure * 0.8f).coerceIn(0f, 1f),
                browTiltDeg = 6f,
                browLift = 0.16f,
                mouthOpenness = mouthOpenness * 0.75f
            )
            AvatarState.EXPLAINING -> AvatarPoseFrame(
                state = state,
                headPitchDeg = sin(timeSec * 2.6f) * 2.5f,
                headYawDeg = sin(timeSec * 1.5f) * 4.5f,
                headRollDeg = 2.0f,
                torsoLeanDeg = 2.5f,
                torsoSwayDeg = sway * 0.8f,
                breathingOffset = breath,
                rightShoulderRaiseDeg = 32f + gestureWave * 11f,
                rightShoulderOutDeg = 32f + gestureWaveSlow * 8f,
                rightElbowBendDeg = 62f + gestureWave * 12f,
                leftShoulderRaiseDeg = 28f - gestureWave * 9f,
                leftShoulderOutDeg = -28f - gestureWaveSlow * 6f,
                leftElbowBendDeg = 56f - gestureWave * 10f,
                smileAmount = 0.58f,
                eyeOpenness = 1.0f - blinkClosure,
                browTiltDeg = 2f,
                browLift = 0.24f,
                mouthOpenness = mouthOpenness
            )
        }

        // Walking stride kinematics & natural idle micro-saccade eye tracking
        val isWalkActive = walkingEnabled
        val walkPhase = timeSec * 4.2f
        val walkBob = if (isWalkActive) kotlin.math.abs(sin(walkPhase)) * 0.022f else 0f
        val leftThigh = if (isWalkActive) -22f * sin(walkPhase) else 0f
        val rightThigh = if (isWalkActive) 22f * sin(walkPhase) else 0f
        val leftKnee = if (isWalkActive) (30f * sin(walkPhase + 0.55f)).coerceAtLeast(0f) else 0f
        val rightKnee = if (isWalkActive) (-30f * sin(walkPhase + 0.55f)).coerceAtLeast(0f) else 0f
        val walkArmSwing = if (isWalkActive) 16f * sin(walkPhase) else 0f

        val gazeRecent = (System.currentTimeMillis() - lastGazeTouchAtMs) < 3500L
        val targetEyeYaw = if (gazeRecent) {
            gazeNormX * 14f
        } else {
            sin(timeSec * 0.75f) * 5.5f + sin(timeSec * 2.1f) * 1.5f
        }
        val targetEyePitch = if (gazeRecent) {
            -gazeNormY * 10f
        } else {
            cos(timeSec * 0.62f) * 2.5f
        }

        val targetFrown = when (state) {
            AvatarState.SAD, AvatarState.ANGRY -> 0.72f
            AvatarState.EMPATHETIC -> 0.25f
            else -> 0f
        }
        val targetEyeWide = when (state) {
            AvatarState.SURPRISED -> 0.90f
            AvatarState.LISTENING -> 0.20f
            else -> 0f
        }
        val targetBrowDown = when (state) {
            AvatarState.ANGRY -> 0.85f
            AvatarState.THINKING -> 0.45f
            else -> 0f
        }

        val alpha = (dtSec * 6.5f).coerceIn(0.05f, 0.35f)
        smoothedPose = AvatarPoseFrame(
            state = state,
            headPitchDeg = lerp(smoothedPose.headPitchDeg, target.headPitchDeg, alpha),
            headYawDeg = lerp(smoothedPose.headYawDeg, target.headYawDeg + (if (gazeRecent) gazeNormX * 6f else 0f), alpha),
            headRollDeg = lerp(smoothedPose.headRollDeg, target.headRollDeg, alpha),
            torsoLeanDeg = lerp(smoothedPose.torsoLeanDeg, target.torsoLeanDeg + (if (isWalkActive) 3f else 0f), alpha),
            torsoSwayDeg = lerp(smoothedPose.torsoSwayDeg, target.torsoSwayDeg, alpha),
            breathingOffset = lerp(smoothedPose.breathingOffset, target.breathingOffset, alpha),
            rightShoulderRaiseDeg = lerp(smoothedPose.rightShoulderRaiseDeg, target.rightShoulderRaiseDeg - walkArmSwing, alpha),
            rightShoulderOutDeg = lerp(smoothedPose.rightShoulderOutDeg, target.rightShoulderOutDeg, alpha),
            rightElbowBendDeg = lerp(smoothedPose.rightElbowBendDeg, target.rightElbowBendDeg, alpha),
            leftShoulderRaiseDeg = lerp(smoothedPose.leftShoulderRaiseDeg, target.leftShoulderRaiseDeg + walkArmSwing, alpha),
            leftShoulderOutDeg = lerp(smoothedPose.leftShoulderOutDeg, target.leftShoulderOutDeg, alpha),
            leftElbowBendDeg = lerp(smoothedPose.leftElbowBendDeg, target.leftElbowBendDeg, alpha),
            smileAmount = lerp(smoothedPose.smileAmount, target.smileAmount, alpha),
            eyeOpenness = lerp(smoothedPose.eyeOpenness, target.eyeOpenness, (alpha * 2.2f).coerceAtMost(0.85f)),
            browTiltDeg = lerp(smoothedPose.browTiltDeg, target.browTiltDeg, alpha),
            browLift = lerp(smoothedPose.browLift, target.browLift, alpha),
            mouthOpenness = lerp(smoothedPose.mouthOpenness, target.mouthOpenness, 0.55f),
            isWalking = isWalkActive,
            walkBobY = lerp(smoothedPose.walkBobY, walkBob, alpha),
            leftThighSwingDeg = lerp(smoothedPose.leftThighSwingDeg, leftThigh, alpha * 1.4f),
            leftKneeBendDeg = lerp(smoothedPose.leftKneeBendDeg, leftKnee, alpha * 1.4f),
            rightThighSwingDeg = lerp(smoothedPose.rightThighSwingDeg, rightThigh, alpha * 1.4f),
            rightKneeBendDeg = lerp(smoothedPose.rightKneeBendDeg, rightKnee, alpha * 1.4f),
            eyeLookYawDeg = lerp(smoothedPose.eyeLookYawDeg, targetEyeYaw, alpha * 1.5f),
            eyeLookPitchDeg = lerp(smoothedPose.eyeLookPitchDeg, targetEyePitch, alpha * 1.5f),
            frownAmount = lerp(smoothedPose.frownAmount, targetFrown, alpha),
            eyeWideAmount = lerp(smoothedPose.eyeWideAmount, targetEyeWide, alpha),
            browDownAmount = lerp(smoothedPose.browDownAmount, targetBrowDown, alpha)
        )
        return smoothedPose
    }

    companion object {
        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

        /**
         * Cautiously classifies conversational tone for local on-device replies without over-assuming feelings.
         */
        fun classifyLocalTone(userText: String, replyText: String): EmotionAnimationDirective {
            val u = userText.lowercase()
            val r = replyText.lowercase()
            return when {
                u.contains("sad") || u.contains("udaas") || u.contains("akela") || u.contains("tension") || u.contains("stress") || u.contains("hurt") || u.contains("rona") ->
                    EmotionAnimationDirective(emotion = "empathetic", gesture = "comfort_lean", intensity = 0.85f, speechStyle = "gentle")
                u.contains("angry") || u.contains("gussa") || u.contains("irritat") ->
                    EmotionAnimationDirective(emotion = "calm", gesture = "reassure_palm", intensity = 0.65f, speechStyle = "calm")
                u.contains("wow") || u.contains("sach mein") || u.contains("really") || r.contains("wah") ->
                    EmotionAnimationDirective(emotion = "surprised", gesture = "excited", intensity = 0.80f, speechStyle = "enthusiastic")
                u.contains("how") || u.contains("kaise") || u.contains("kya hai") || u.contains("explain") || u.contains("batao") || u.contains("day") || u.contains("percent") ->
                    EmotionAnimationDirective(emotion = "explaining", gesture = "open_palms", intensity = 0.72f, speechStyle = "clear")
                r.contains("haha") || r.contains("hehe") || r.contains("khush") || u.contains("love") || u.contains("pyaar") || u.contains("joke") || u.contains("haso") ->
                    EmotionAnimationDirective(emotion = "happy", gesture = "excited", intensity = 0.85f, speechStyle = "enthusiastic")
                else ->
                    EmotionAnimationDirective(emotion = "calm", gesture = "gentle_nod", intensity = 0.65f, speechStyle = "warm")
            }
        }
    }
}
