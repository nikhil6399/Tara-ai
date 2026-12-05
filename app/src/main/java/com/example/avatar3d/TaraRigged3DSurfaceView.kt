package com.example.avatar3d

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AvatarGender
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-Screen, Full-Body Interactive OpenGL ES 2.0 3D Renderer for TARA AI.
 *
 * Loads the bundled rigged & textured glTF 2.0 binary (`assets/models/tara_avatar.glb`) via [GlbRuntimeModel],
 * uploads embedded PNG textures, evaluates the 24-bone skeletal hierarchy + 8 facial morph targets every frame
 * at 60fps from [TaraAnimationStateMachine], and renders TARA head-to-feet in a futuristic soft-blue stage.
 */
@Composable
fun TaraRigged3DSurfaceView(
    stateMachine: TaraAnimationStateMachine,
    avatarGender: AvatarGender,
    mouthOpenness: Float,
    modifier: Modifier = Modifier,
    yawOrbitDeg: Float = 0f
) {
    val context = LocalContext.current
    val renderer = remember(stateMachine) {
        Tara3DSkeletalRenderer(context.applicationContext, stateMachine)
    }

    LaunchedEffect(avatarGender, mouthOpenness, yawOrbitDeg) {
        renderer.isMale = (avatarGender == AvatarGender.MALE)
        renderer.currentMouthOpenness = mouthOpenness
        renderer.userOrbitYawDeg = yawOrbitDeg
    }

    val glView = remember(context, renderer) {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    DisposableEffect(glView) {
        glView.onResume()
        onDispose {
            glView.onPause()
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier
    )
}

private class Tara3DSkeletalRenderer(
    private val appContext: Context,
    private val stateMachine: TaraAnimationStateMachine
) : GLSurfaceView.Renderer {

    @Volatile
    var isMale: Boolean = false

    @Volatile
    var currentMouthOpenness: Float = 0f

    @Volatile
    var userOrbitYawDeg: Float = 0f

    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val modelIdentity = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    // Textured + lit GLB shader program
    private var texProgramId = 0
    private var texPosHandle = 0
    private var texNormHandle = 0
    private var texUvHandle = 0
    private var texMvpHandle = 0
    private var texModelHandle = 0
    private var texSamplerHandle = 0
    private var texTintHandle = 0

    // Solid color shader for futuristic soft-blue studio environment & TARUN fallback
    private var solidProgramId = 0
    private var solidPosHandle = 0
    private var solidNormHandle = 0
    private var solidMvpHandle = 0
    private var solidModelHandle = 0
    private var solidColorHandle = 0

    private var startTimeNs = System.nanoTime()
    private var lastFrameNs = System.nanoTime()

    private var glbModel: GlbRuntimeModel? = null
    private var glTextureIds: IntArray = IntArray(0)
    private var primGpuBuffers: List<PrimGpuBuffer> = emptyList()

    // Reusable skeleton & morph buffers (zero per-frame heap churn)
    private val localMats = Array(32) { FloatArray(16) }
    private val worldMats = Array(32) { FloatArray(16) }
    private val skinMats = Array(32) { FloatArray(16) }
    private val morphWeights = FloatArray(8)

    private lateinit var boxMesh: GlMesh
    private lateinit var cylinderMesh: GlMesh
    private lateinit var ringMesh: GlMesh

    private class PrimGpuBuffer(prim: GlbSkinnedPrimitive) {
        val vCount = prim.vertexCount
        val skinnedPos = FloatArray(vCount * 3)
        val skinnedNorm = FloatArray(vCount * 3)
        val posBuffer: FloatBuffer = ByteBuffer.allocateDirect(vCount * 3 * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        val normBuffer: FloatBuffer = ByteBuffer.allocateDirect(vCount * 3 * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        val uvBuffer: FloatBuffer = ByteBuffer.allocateDirect(prim.texCoords.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(prim.texCoords)
                position(0)
            }
        val indexCount = prim.indices.size
        val indexBuffer: ShortBuffer = ByteBuffer.allocateDirect(prim.indices.size * 2)
            .order(ByteOrder.nativeOrder()).asShortBuffer().apply {
                put(prim.indices)
                position(0)
            }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // Soft futuristic deep-sapphire atmospheric backdrop
        GLES20.glClearColor(0.04f, 0.11f, 0.25f, 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)

        val texVs = """
            uniform mat4 uMVPMatrix;
            uniform mat4 uModelMatrix;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec2 aTexCoord;
            varying vec3 vNormal;
            varying vec2 vTexCoord;
            varying vec3 vViewDir;
            void main() {
                vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
                vNormal = normalize((uModelMatrix * vec4(aNormal, 0.0)).xyz);
                vTexCoord = aTexCoord;
                vViewDir = normalize(vec3(0.0, 0.80, 3.28) - worldPos.xyz);
                gl_Position = uMVPMatrix * vec4(aPosition, 1.0);
            }
        """.trimIndent()

        val texFs = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform vec4 uTint;
            varying vec3 vNormal;
            varying vec2 vTexCoord;
            varying vec3 vViewDir;
            void main() {
                vec4 texColor = texture2D(uTexture, vTexCoord) * uTint;
                vec3 n = normalize(vNormal);
                vec3 v = normalize(vViewDir);

                // Studio dual-light setup: Key warm light + Cool azure fill
                vec3 keyLight = normalize(vec3(0.35, 0.78, 0.82));
                vec3 fillLight = normalize(vec3(-0.48, 0.28, 0.62));

                float diffKey = max(dot(n, keyLight), 0.0);
                float diffFill = max(dot(n, fillLight), 0.0);

                // Blinn-Phong specular highlight for silky hair sheen, glossy lips & metallic star emblem
                vec3 hKey = normalize(keyLight + v);
                float specKey = pow(max(dot(n, hKey), 0.0), 28.0);
                vec3 specular = vec3(0.96, 0.98, 1.0) * specKey * 0.26;

                // Fresnel rim lighting with soft cyan glow matching the futuristic room
                float ndotv = max(dot(n, v), 0.0);
                float fresnel = pow(1.0 - ndotv, 2.4);
                vec3 rimGlow = vec3(0.28, 0.78, 1.0) * fresnel * 0.36;

                // Balanced ambient + diffuse + specular + rim
                vec3 ambient = vec3(0.50, 0.52, 0.56) * texColor.rgb;
                vec3 diffuse = texColor.rgb * (0.50 * diffKey + 0.16 * diffFill);
                vec3 lit = ambient + diffuse + specular + rimGlow;

                gl_FragColor = vec4(lit, texColor.a);
            }
        """.trimIndent()

        texProgramId = createProgram(texVs, texFs)
        texPosHandle = GLES20.glGetAttribLocation(texProgramId, "aPosition")
        texNormHandle = GLES20.glGetAttribLocation(texProgramId, "aNormal")
        texUvHandle = GLES20.glGetAttribLocation(texProgramId, "aTexCoord")
        texMvpHandle = GLES20.glGetUniformLocation(texProgramId, "uMVPMatrix")
        texModelHandle = GLES20.glGetUniformLocation(texProgramId, "uModelMatrix")
        texSamplerHandle = GLES20.glGetUniformLocation(texProgramId, "uTexture")
        texTintHandle = GLES20.glGetUniformLocation(texProgramId, "uTint")

        val solidVs = """
            uniform mat4 uMVPMatrix;
            uniform mat4 uModelMatrix;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            varying vec3 vNormal;
            void main() {
                vNormal = normalize((uModelMatrix * vec4(aNormal, 0.0)).xyz);
                gl_Position = uMVPMatrix * vec4(aPosition, 1.0);
            }
        """.trimIndent()

        val solidFs = """
            precision mediump float;
            uniform vec4 uColor;
            varying vec3 vNormal;
            void main() {
                vec3 lightDir = normalize(vec3(0.35, 0.85, 0.75));
                float diff = max(dot(normalize(vNormal), lightDir), 0.0);
                vec3 rimLight = vec3(0.22, 0.78, 1.0) * (1.0 - max(vNormal.z, 0.0)) * 0.32;
                vec3 lit = uColor.rgb * (0.50 + 0.56 * diff) + rimLight;
                gl_FragColor = vec4(lit, uColor.a);
            }
        """.trimIndent()

        solidProgramId = createProgram(solidVs, solidFs)
        solidPosHandle = GLES20.glGetAttribLocation(solidProgramId, "aPosition")
        solidNormHandle = GLES20.glGetAttribLocation(solidProgramId, "aNormal")
        solidMvpHandle = GLES20.glGetUniformLocation(solidProgramId, "uMVPMatrix")
        solidModelHandle = GLES20.glGetUniformLocation(solidProgramId, "uModelMatrix")
        solidColorHandle = GLES20.glGetUniformLocation(solidProgramId, "uColor")

        boxMesh = createBoxMesh()
        cylinderMesh = createCylinderMesh(16)
        ringMesh = createRingMesh(48)

        // Load real rigged + textured GLB character asset
        val loaded = GlbRuntimeModel.load(appContext, GlbModelStatus.DEFAULT_MODEL_ASSET_PATH, decodeTextures = true)
        glbModel = loaded
        if (loaded != null) {
            primGpuBuffers = loaded.primitives.map { PrimGpuBuffer(it) }
            uploadGlbTextures(loaded.textureBitmaps)
        }
    }

    private fun uploadGlbTextures(bitmaps: List<Bitmap?>) {
        if (bitmaps.isEmpty()) return
        val ids = IntArray(bitmaps.size)
        GLES20.glGenTextures(bitmaps.size, ids, 0)
        bitmaps.forEachIndexed { idx, bmp ->
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[idx])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
            if (bmp != null) {
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
                GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
            }
        }
        glTextureIds = ids
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val ratio = width.toFloat() / height.coerceAtLeast(1).toFloat()
        // Natural portrait camera framing:
        // TARA's height is y = 0.00 (feet) .. y = 1.68 (top of hair).
        // Framing vertical span ~2.35m at z=0 puts feet cleanly above bottom chat/mic HUD and top of hair below top bar.
        val halfH = 0.58f
        val halfW = halfH * ratio
        Matrix.frustumM(projMatrix, 0, -halfW, halfW, -halfH, halfH, 1.55f, 22.0f)
        Matrix.setLookAtM(
            viewMatrix, 0,
            0f, 0.80f, 3.28f,
            0f, 0.68f, 0f,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val nowNs = System.nanoTime()
        val timeSec = (nowNs - startTimeNs) / 1_000_000_000f
        val dtSec = ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.008f, 0.05f)
        lastFrameNs = nowNs

        val pose = stateMachine.stepPoseFrame(timeSec, currentMouthOpenness, dtSec)

        // 1. Futuristic soft-blue stage environment (floor glow rings, floating holo backdrop)
        GLES20.glUseProgram(solidProgramId)
        drawFuturisticRoomEnvironment(timeSec)

        val loaded = glbModel
        if (!isMale && loaded != null && primGpuBuffers.size == loaded.primitives.size) {
            // 2. Render actual rigged, textured, morph-targeted GLB character
            updateGlbSkeleton(loaded, pose, timeSec)
            updateMorphWeights(pose)
            drawSkinnedGlbCharacter(loaded, pose)
        } else {
            // Fallback or Male TARUN procedural articulated rig
            drawLegacyProceduralCharacter(pose)
        }
    }

    private fun updateGlbSkeleton(model: GlbRuntimeModel, pose: AvatarPoseFrame, timeSec: Float) {
        val jCount = model.joints.size.coerceAtMost(32)
        for (i in 0 until jCount) {
            val j = model.joints[i]
            val m = localMats[i]
            Matrix.setIdentityM(m, 0)
            val tx = j.baseTranslation[0]
            val ty = j.baseTranslation[1]
            val tz = j.baseTranslation[2]

            when (j.name) {
                "Hips" -> {
                    Matrix.translateM(m, 0, tx, ty + pose.breathingOffset * 0.35f + pose.walkBobY, tz)
                    Matrix.rotateM(m, 0, userOrbitYawDeg + pose.torsoSwayDeg * 0.4f, 0f, 1f, 0f)
                    Matrix.rotateM(m, 0, pose.torsoSwayDeg * 0.35f, 0f, 0f, 1f)
                }
                "Spine" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, pose.torsoLeanDeg * 0.5f, 1f, 0f, 0f)
                    Matrix.rotateM(m, 0, pose.torsoSwayDeg * 0.4f, 0f, 0f, 1f)
                }
                "Chest" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, pose.torsoLeanDeg * 0.5f, 1f, 0f, 0f)
                    val s = 1f + pose.breathingOffset * 0.6f
                    Matrix.scaleM(m, 0, s, 1f, s)
                }
                "Neck" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, pose.headYawDeg * 0.35f, 0f, 1f, 0f)
                    Matrix.rotateM(m, 0, pose.headPitchDeg * 0.35f, 1f, 0f, 0f)
                }
                "Head" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, pose.headYawDeg * 0.65f, 0f, 1f, 0f)
                    Matrix.rotateM(m, 0, pose.headPitchDeg * 0.65f, 1f, 0f, 0f)
                    Matrix.rotateM(m, 0, pose.headRollDeg, 0f, 0f, 1f)
                }
                "Eye_L", "Eye_R" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, pose.eyeLookYawDeg, 0f, 1f, 0f)
                    Matrix.rotateM(m, 0, pose.eyeLookPitchDeg, 1f, 0f, 0f)
                }
                "UpperArm_L" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, -pose.leftShoulderRaiseDeg, 1f, 0f, 0f)
                    Matrix.rotateM(m, 0, -pose.leftShoulderOutDeg.coerceAtLeast(8f) * 0.6f, 0f, 0f, 1f)
                }
                "Forearm_L" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, -pose.leftElbowBendDeg, 1f, 0f, 0f)
                }
                "UpperArm_R" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, -pose.rightShoulderRaiseDeg, 1f, 0f, 0f)
                    Matrix.rotateM(m, 0, pose.rightShoulderOutDeg.coerceAtLeast(8f) * 0.6f, 0f, 0f, 1f)
                }
                "Forearm_R" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, -pose.rightElbowBendDeg, 1f, 0f, 0f)
                }
                "Thigh_L" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, pose.leftThighSwingDeg, 1f, 0f, 0f)
                }
                "Shin_L" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, pose.leftKneeBendDeg, 1f, 0f, 0f)
                }
                "Thigh_R" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, pose.rightThighSwingDeg, 1f, 0f, 0f)
                }
                "Shin_R" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, pose.rightKneeBendDeg, 1f, 0f, 0f)
                }
                "Hair_Back" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, sin(timeSec * 1.8f) * 2.2f - pose.headRollDeg * 0.3f, 0f, 0f, 1f)
                }
                "Skirt" -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                    Matrix.rotateM(m, 0, sin(timeSec * 2.2f) * 1.4f, 0f, 0f, 1f)
                }
                else -> {
                    Matrix.translateM(m, 0, tx, ty, tz)
                }
            }

            if (j.parentIndex in 0 until i) {
                Matrix.multiplyMM(worldMats[i], 0, worldMats[j.parentIndex], 0, m, 0)
            } else {
                System.arraycopy(m, 0, worldMats[i], 0, 16)
            }

            val ibmOffset = i * 16
            if (ibmOffset + 16 <= model.inverseBindMatrices.size) {
                Matrix.multiplyMM(skinMats[i], 0, worldMats[i], 0, model.inverseBindMatrices, ibmOffset)
            } else {
                System.arraycopy(worldMats[i], 0, skinMats[i], 0, 16)
            }
        }
    }

    private fun updateMorphWeights(pose: AvatarPoseFrame) {
        // Order matches generate_tara_glb.py:
        // [0] mouthSmile, [1] mouthFrown, [2] jawOpen, [3] eyeBlinkLeft,
        // [4] eyeBlinkRight, [5] browInnerUp, [6] browDown, [7] eyeWide
        val blink = (1f - pose.eyeOpenness).coerceIn(0f, 1f)
        morphWeights[0] = pose.smileAmount.coerceIn(0f, 1f)
        morphWeights[1] = pose.frownAmount.coerceIn(0f, 1f)
        morphWeights[2] = pose.mouthOpenness.coerceIn(0f, 1f)
        morphWeights[3] = blink
        morphWeights[4] = blink
        morphWeights[5] = pose.browLift.coerceIn(0f, 1f)
        morphWeights[6] = pose.browDownAmount.coerceIn(0f, 1f)
        morphWeights[7] = pose.eyeWideAmount.coerceIn(0f, 1f)
    }

    private fun drawSkinnedGlbCharacter(model: GlbRuntimeModel, pose: AvatarPoseFrame) {
        GLES20.glUseProgram(texProgramId)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelIdentity, 0)
        GLES20.glUniformMatrix4fv(texMvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(texModelHandle, 1, false, modelIdentity, 0)
        GLES20.glUniform4f(texTintHandle, 1f, 1f, 1f, 1f)

        val jointCount = model.joints.size

        for (pIdx in model.primitives.indices) {
            val prim = model.primitives[pIdx]
            val gpu = primGpuBuffers[pIdx]

            val basePos = prim.positions
            val baseNorm = prim.normals
            val jArr = prim.joints
            val wArr = prim.weights
            val outPos = gpu.skinnedPos
            val outNorm = gpu.skinnedNorm
            val morphs = prim.morphPositionDeltas
            val vCount = gpu.vCount

            for (v in 0 until vCount) {
                val p3 = v * 3
                var px = basePos[p3]
                var py = basePos[p3 + 1]
                var pz = basePos[p3 + 2]

                if (morphs.isNotEmpty()) {
                    for (mIdx in morphs.indices) {
                        val mw = if (mIdx < morphWeights.size) morphWeights[mIdx] else 0f
                        if (mw > 0.004f) {
                            val d = morphs[mIdx]
                            px += d[p3] * mw
                            py += d[p3 + 1] * mw
                            pz += d[p3 + 2] * mw
                        }
                    }
                }

                val nx = baseNorm[p3]
                val ny = baseNorm[p3 + 1]
                val nz = baseNorm[p3 + 2]

                val j4 = v * 4
                var sx = 0f
                var sy = 0f
                var sz = 0f
                var snx = 0f
                var sny = 0f
                var snz = 0f

                for (k in 0 until 4) {
                    val weight = wArr[j4 + k]
                    if (weight <= 0.001f) continue
                    val jIdx = jArr[j4 + k].coerceIn(0, jointCount - 1)
                    val mat = skinMats[jIdx]
                    sx += (mat[0] * px + mat[4] * py + mat[8] * pz + mat[12]) * weight
                    sy += (mat[1] * px + mat[5] * py + mat[9] * pz + mat[13]) * weight
                    sz += (mat[2] * px + mat[6] * py + mat[10] * pz + mat[14]) * weight

                    snx += (mat[0] * nx + mat[4] * ny + mat[8] * nz) * weight
                    sny += (mat[1] * nx + mat[5] * ny + mat[9] * nz) * weight
                    snz += (mat[2] * nx + mat[6] * ny + mat[10] * nz) * weight
                }

                outPos[p3] = sx
                outPos[p3 + 1] = sy
                outPos[p3 + 2] = sz
                outNorm[p3] = snx
                outNorm[p3 + 1] = sny
                outNorm[p3 + 2] = snz
            }

            gpu.posBuffer.position(0)
            gpu.posBuffer.put(outPos)
            gpu.posBuffer.position(0)

            gpu.normBuffer.position(0)
            gpu.normBuffer.put(outNorm)
            gpu.normBuffer.position(0)

            val texId = if (prim.materialIndex in glTextureIds.indices) glTextureIds[prim.materialIndex] else 0
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glUniform1i(texSamplerHandle, 0)

            GLES20.glEnableVertexAttribArray(texPosHandle)
            GLES20.glVertexAttribPointer(texPosHandle, 3, GLES20.GL_FLOAT, false, 0, gpu.posBuffer)

            GLES20.glEnableVertexAttribArray(texNormHandle)
            GLES20.glVertexAttribPointer(texNormHandle, 3, GLES20.GL_FLOAT, false, 0, gpu.normBuffer)

            GLES20.glEnableVertexAttribArray(texUvHandle)
            GLES20.glVertexAttribPointer(texUvHandle, 2, GLES20.GL_FLOAT, false, 0, gpu.uvBuffer)

            GLES20.glDrawElements(GLES20.GL_TRIANGLES, gpu.indexCount, GLES20.GL_UNSIGNED_SHORT, gpu.indexBuffer)

            GLES20.glDisableVertexAttribArray(texPosHandle)
            GLES20.glDisableVertexAttribArray(texNormHandle)
            GLES20.glDisableVertexAttribArray(texUvHandle)
        }
    }

    private fun drawFuturisticRoomEnvironment(timeSec: Float) {
        val id = FloatArray(16)
        Matrix.setIdentityM(id, 0)
        val softStageBlue = floatArrayOf(0.11f, 0.28f, 0.54f, 1f)
        val cyanPulse = 0.72f + 0.20f * sin(timeSec * 2.2f)
        val neonCyan = floatArrayOf(0.18f * cyanPulse, 0.86f * cyanPulse, 1.0f, 1f)
        val softHoloPanel = floatArrayOf(0.10f, 0.34f, 0.68f, 1f)

        // Concentric glowing futuristic floor rings directly beneath TARA's feet (y = 0)
        drawPart(id, 0f, -0.01f, 0f, 1.48f, 0.016f, 1.48f, softStageBlue, ringMesh)
        drawPart(id, 0f, 0.00f, 0f, 1.04f, 0.014f, 1.04f, neonCyan, ringMesh)
        drawPart(id, 0f, 0.005f, 0f, 0.68f, 0.012f, 0.68f, floatArrayOf(0.45f, 0.88f, 1.0f, 1f), ringMesh)

        // Subtle futuristic studio floating architectural panels in background (z = -1.65)
        drawPart(id, -0.92f, 1.15f, -1.65f, 0.62f, 1.20f, 0.03f, softHoloPanel, boxMesh)
        drawPart(id, 0.92f, 1.05f, -1.65f, 0.68f, 1.35f, 0.03f, softHoloPanel, boxMesh)
    }

    private fun drawLegacyProceduralCharacter(pose: AvatarPoseFrame) {
        val skinColor = floatArrayOf(0.95f, 0.80f, 0.72f, 1f)
        val hairColor = floatArrayOf(0.11f, 0.09f, 0.14f, 1f)
        val outfitBlue = floatArrayOf(0.36f, 0.68f, 0.98f, 1f)
        val outfitTrimWhite = floatArrayOf(0.94f, 0.97f, 1.0f, 1f)
        val neonCyan = floatArrayOf(0.15f, 0.90f, 1.0f, 1f)
        val eyeDark = floatArrayOf(0.08f, 0.08f, 0.14f, 1f)
        val lipRose = floatArrayOf(0.82f, 0.30f, 0.42f, 1f)

        val rootMat = FloatArray(16)
        Matrix.setIdentityM(rootMat, 0)
        Matrix.translateM(rootMat, 0, 0f, 0.86f + pose.breathingOffset * 0.4f + pose.walkBobY, 0f)
        Matrix.rotateM(rootMat, 0, userOrbitYawDeg + pose.torsoSwayDeg, 0f, 0f, 1f)

        drawLeg(rootMat, -1f, outfitTrimWhite, skinColor, outfitBlue)
        drawLeg(rootMat, 1f, outfitTrimWhite, skinColor, outfitBlue)

        drawPart(rootMat, 0f, -0.05f, 0f, 0.28f, 0.16f, 0.20f, floatArrayOf(0.15f, 0.28f, 0.48f, 1f), cylinderMesh)

        val torsoMat = rootMat.copyOf()
        Matrix.translateM(torsoMat, 0, 0f, 0.14f, 0f)
        Matrix.rotateM(torsoMat, 0, pose.torsoLeanDeg, 1f, 0f, 0f)

        drawPart(torsoMat, 0f, 0.12f, 0f, 0.26f, 0.28f, 0.17f, outfitBlue, cylinderMesh)
        drawArm(torsoMat, -1f, pose.leftShoulderRaiseDeg, pose.leftShoulderOutDeg, pose.leftElbowBendDeg, skinColor, outfitBlue)
        drawArm(torsoMat, 1f, pose.rightShoulderRaiseDeg, pose.rightShoulderOutDeg, pose.rightElbowBendDeg, skinColor, outfitBlue)

        val headMat = torsoMat.copyOf()
        Matrix.translateM(headMat, 0, 0f, 0.31f, 0f)
        drawPart(headMat, 0f, -0.02f, 0f, 0.075f, 0.10f, 0.075f, skinColor, cylinderMesh)
        Matrix.translateM(headMat, 0, 0f, 0.13f, 0f)
        Matrix.rotateM(headMat, 0, pose.headYawDeg, 0f, 1f, 0f)
        Matrix.rotateM(headMat, 0, pose.headPitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(headMat, 0, pose.headRollDeg, 0f, 0f, 1f)

        drawPart(headMat, 0f, 0f, 0f, 0.19f, 0.23f, 0.19f, skinColor, cylinderMesh)
        drawPart(headMat, 0f, 0.09f, -0.01f, 0.21f, 0.10f, 0.21f, hairColor, cylinderMesh)

        val eyeH = (0.026f * pose.eyeOpenness).coerceAtLeast(0.004f)
        drawPart(headMat, -0.042f, 0.02f, 0.096f, 0.028f, eyeH, 0.016f, eyeDark, boxMesh)
        drawPart(headMat, 0.042f, 0.02f, 0.096f, 0.028f, eyeH, 0.016f, eyeDark, boxMesh)

        val browY = 0.052f + pose.browLift * 0.018f
        drawAngledPart(headMat, -0.043f, browY, 0.098f, pose.browTiltDeg, 0.036f, 0.009f, 0.014f, hairColor)
        drawAngledPart(headMat, 0.043f, browY, 0.098f, -pose.browTiltDeg, 0.036f, 0.009f, 0.014f, hairColor)

        val mouthWidth = 0.044f + pose.smileAmount * 0.018f
        val mouthHeight = 0.010f + pose.mouthOpenness * 0.036f
        drawPart(headMat, 0f, -0.048f, 0.098f, mouthWidth, mouthHeight, 0.016f, lipRose, boxMesh)
    }

    private fun drawLeg(
        rootMat: FloatArray,
        side: Float,
        trimWhite: FloatArray,
        skin: FloatArray,
        shoeBlue: FloatArray
    ) {
        val legMat = rootMat.copyOf()
        Matrix.translateM(legMat, 0, side * 0.095f, -0.22f, 0f)
        drawPart(legMat, 0f, -0.14f, 0f, 0.10f, 0.32f, 0.10f, floatArrayOf(0.15f, 0.28f, 0.48f, 1f), cylinderMesh)
        drawPart(legMat, 0f, -0.44f, 0f, 0.082f, 0.30f, 0.082f, floatArrayOf(0.15f, 0.28f, 0.48f, 1f), cylinderMesh)
        drawPart(legMat, 0f, -0.58f, 0f, 0.088f, 0.06f, 0.09f, trimWhite, cylinderMesh)
        drawPart(legMat, 0f, -0.625f, 0.025f, 0.10f, 0.065f, 0.16f, shoeBlue, boxMesh)
    }

    private fun drawArm(
        torsoMat: FloatArray,
        side: Float,
        raiseDeg: Float,
        outDeg: Float,
        elbowBendDeg: Float,
        skin: FloatArray,
        sleeveBlue: FloatArray
    ) {
        val shoulderMat = torsoMat.copyOf()
        Matrix.translateM(shoulderMat, 0, side * 0.155f, 0.21f, 0f)
        Matrix.rotateM(shoulderMat, 0, raiseDeg, -1f, 0f, 0f)
        Matrix.rotateM(shoulderMat, 0, outDeg, 0f, 0f, 1f)
        drawPart(shoulderMat, 0f, -0.12f, 0f, 0.075f, 0.24f, 0.075f, sleeveBlue, cylinderMesh)

        val elbowMat = shoulderMat.copyOf()
        Matrix.translateM(elbowMat, 0, 0f, -0.24f, 0f)
        Matrix.rotateM(elbowMat, 0, elbowBendDeg, -1f, 0f, 0f)
        Matrix.rotateM(elbowMat, 0, side * 12f, 0f, 0f, 1f)
        drawPart(elbowMat, 0f, -0.11f, 0f, 0.062f, 0.22f, 0.062f, skin, cylinderMesh)
        drawPart(elbowMat, 0f, -0.24f, 0.01f, 0.065f, 0.075f, 0.04f, skin, boxMesh)
    }

    private fun drawAngledPart(
        parent: FloatArray,
        tx: Float,
        ty: Float,
        tz: Float,
        rollDeg: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        color: FloatArray
    ) {
        val m = parent.copyOf()
        Matrix.translateM(m, 0, tx, ty, tz)
        Matrix.rotateM(m, 0, rollDeg, 0f, 0f, 1f)
        Matrix.scaleM(m, 0, sx, sy, sz)
        drawSolidMesh(m, color, boxMesh)
    }

    private fun drawPart(
        parent: FloatArray,
        tx: Float,
        ty: Float,
        tz: Float,
        sx: Float,
        sy: Float,
        sz: Float,
        color: FloatArray,
        mesh: GlMesh
    ) {
        val m = parent.copyOf()
        Matrix.translateM(m, 0, tx, ty, tz)
        Matrix.scaleM(m, 0, sx, sy, sz)
        drawSolidMesh(m, color, mesh)
    }

    private fun drawSolidMesh(model: FloatArray, color: FloatArray, mesh: GlMesh) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, model, 0)
        GLES20.glUniformMatrix4fv(solidMvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(solidModelHandle, 1, false, model, 0)
        GLES20.glUniform4fv(solidColorHandle, 1, color, 0)

        GLES20.glEnableVertexAttribArray(solidPosHandle)
        GLES20.glVertexAttribPointer(solidPosHandle, 3, GLES20.GL_FLOAT, false, 0, mesh.vertexBuffer)

        GLES20.glEnableVertexAttribArray(solidNormHandle)
        GLES20.glVertexAttribPointer(solidNormHandle, 3, GLES20.GL_FLOAT, false, 0, mesh.normalBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.vertexCount)
        GLES20.glDisableVertexAttribArray(solidPosHandle)
        GLES20.glDisableVertexAttribArray(solidNormHandle)
    }

    private fun createProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        return GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        return GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
        }
    }

    private class GlMesh(vertices: FloatArray, normals: FloatArray) {
        val vertexCount = vertices.size / 3
        val vertexBuffer: FloatBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(vertices); position(0) }
        val normalBuffer: FloatBuffer = ByteBuffer.allocateDirect(normals.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(normals); position(0) }
    }

    private fun createBoxMesh(): GlMesh {
        val v = floatArrayOf(
            -0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 0.5f, 0.5f, 0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 0.5f,
            0.5f, -0.5f, -0.5f, -0.5f, -0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, -0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f,
            -0.5f, -0.5f, -0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f, -0.5f, -0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f, -0.5f,
            0.5f, -0.5f, 0.5f, 0.5f, -0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 0.5f, 0.5f,
            -0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f, 0.5f, -0.5f, -0.5f, 0.5f, -0.5f,
            -0.5f, -0.5f, -0.5f, 0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, -0.5f, -0.5f, -0.5f, 0.5f, -0.5f, 0.5f, -0.5f, -0.5f, 0.5f
        )
        val n = floatArrayOf(
            0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f,
            0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f,
            -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f,
            1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f,
            0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f,
            0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f
        )
        return GlMesh(v, n)
    }

    private fun createCylinderMesh(segments: Int): GlMesh {
        val verts = ArrayList<Float>(segments * 18)
        val norms = ArrayList<Float>(segments * 18)
        for (i in 0 until segments) {
            val a0 = (2.0 * Math.PI * i / segments).toFloat()
            val a1 = (2.0 * Math.PI * (i + 1) / segments).toFloat()
            val x0 = cos(a0) * 0.5f; val z0 = sin(a0) * 0.5f
            val x1 = cos(a1) * 0.5f; val z1 = sin(a1) * 0.5f
            val nx0 = cos(a0); val nz0 = sin(a0)
            val nx1 = cos(a1); val nz1 = sin(a1)
            verts.addAll(listOf(x0, -0.5f, z0, x1, -0.5f, z1, x1, 0.5f, z1, x0, -0.5f, z0, x1, 0.5f, z1, x0, 0.5f, z0))
            norms.addAll(listOf(nx0, 0f, nz0, nx1, 0f, nz1, nx1, 0f, nz1, nx0, 0f, nz0, nx1, 0f, nz1, nx0, 0f, nz0))
        }
        return GlMesh(verts.toFloatArray(), norms.toFloatArray())
    }

    private fun createRingMesh(segments: Int): GlMesh {
        val verts = ArrayList<Float>(segments * 18)
        val norms = ArrayList<Float>(segments * 18)
        val rInner = 0.45f
        val rOuter = 0.50f
        for (i in 0 until segments) {
            val a0 = (2.0 * Math.PI * i / segments).toFloat()
            val a1 = (2.0 * Math.PI * (i + 1) / segments).toFloat()
            val xi0 = cos(a0) * rInner; val zi0 = sin(a0) * rInner
            val xo0 = cos(a0) * rOuter; val zo0 = sin(a0) * rOuter
            val xi1 = cos(a1) * rInner; val zi1 = sin(a1) * rInner
            val xo1 = cos(a1) * rOuter; val zo1 = sin(a1) * rOuter
            verts.addAll(listOf(xi0, 0f, zi0, xo0, 0f, zo0, xo1, 0f, zo1, xi0, 0f, zi0, xo1, 0f, zo1, xi1, 0f, zi1))
            repeat(6) { norms.addAll(listOf(0f, 1f, 0f)) }
        }
        return GlMesh(verts.toFloatArray(), norms.toFloatArray())
    }
}
