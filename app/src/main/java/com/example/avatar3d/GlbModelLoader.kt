package com.example.avatar3d

import android.content.Context
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

sealed class GlbModelStatus {
    data class CustomGlbReady(
        val assetPath: String,
        val meshCount: Int,
        val jointCount: Int,
        val animationNames: List<String>,
        val hasMorphTargets: Boolean
    ) : GlbModelStatus()

    data class RiggedPlaceholderActive(
        val expectedAssetPath: String = DEFAULT_MODEL_ASSET_PATH,
        val reason: String
    ) : GlbModelStatus()

    companion object {
        const val DEFAULT_MODEL_ASSET_PATH = "models/tara_avatar.glb"
    }
}

/**
 * Parses GLB 2.0 binary headers & glTF JSON metadata from app/src/main/assets/models/tara_avatar.glb.
 * When no external GLB model is bundled yet, reports PlaceholderFallback honestly so the OpenGL ES
 * skeletal rig placeholder renders without pretending to be an imported asset.
 */
object GlbModelLoader {

    private const val GLB_MAGIC = 0x46546C67 // "glTF" little-endian
    private const val CHUNK_JSON = 0x4E4F534A // "JSON" little-endian

    fun inspectAsset(
        context: Context,
        assetPath: String = GlbModelStatus.DEFAULT_MODEL_ASSET_PATH
    ): GlbModelStatus {
        return try {
            context.assets.open(assetPath).use { stream ->
                val header = ByteArray(12)
                if (stream.read(header) != 12) {
                    return GlbModelStatus.RiggedPlaceholderActive(
                        assetPath,
                        "Invalid GLB header in $assetPath"
                    )
                }
                val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val magic = bb.int
                val version = bb.int
                if (magic != GLB_MAGIC || version < 2) {
                    return GlbModelStatus.RiggedPlaceholderActive(
                        assetPath,
                        "Unsupported glTF version ($version) in $assetPath"
                    )
                }

                val chunkHeader = ByteArray(8)
                if (stream.read(chunkHeader) != 8) {
                    return GlbModelStatus.RiggedPlaceholderActive(
                        assetPath,
                        "Missing GLB JSON chunk in $assetPath"
                    )
                }
                val chBb = ByteBuffer.wrap(chunkHeader).order(ByteOrder.LITTLE_ENDIAN)
                val chunkLength = chBb.int
                val chunkType = chBb.int
                if (chunkType != CHUNK_JSON || chunkLength <= 0 || chunkLength > 4_000_000) {
                    return GlbModelStatus.RiggedPlaceholderActive(
                        assetPath,
                        "Invalid GLB JSON metadata chunk in $assetPath"
                    )
                }

                val jsonBytes = ByteArray(chunkLength)
                var readTotal = 0
                while (readTotal < chunkLength) {
                    val n = stream.read(jsonBytes, readTotal, chunkLength - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                val json = JSONObject(String(jsonBytes, 0, readTotal, Charsets.UTF_8))
                val meshes = json.optJSONArray("meshes")?.length() ?: 0
                val skins = json.optJSONArray("skins")
                var jointCount = 0
                var hasTargets = false
                if (skins != null && skins.length() > 0) {
                    jointCount = skins.optJSONObject(0)?.optJSONArray("joints")?.length() ?: 0
                }
                val meshesArr = json.optJSONArray("meshes")
                if (meshesArr != null) {
                    for (i in 0 until meshesArr.length()) {
                        val prims = meshesArr.optJSONObject(i)?.optJSONArray("primitives") ?: continue
                        for (j in 0 until prims.length()) {
                            if (prims.optJSONObject(j)?.has("targets") == true) {
                                hasTargets = true
                                break
                            }
                        }
                    }
                }
                val anims = mutableListOf<String>()
                val animArr = json.optJSONArray("animations")
                if (animArr != null) {
                    for (i in 0 until animArr.length()) {
                        anims.add(animArr.optJSONObject(i)?.optString("name", "Clip_$i") ?: "Clip_$i")
                    }
                }

                GlbModelStatus.CustomGlbReady(
                    assetPath = assetPath,
                    meshCount = meshes,
                    jointCount = jointCount,
                    animationNames = anims,
                    hasMorphTargets = hasTargets
                )
            }
        } catch (_: Exception) {
            GlbModelStatus.RiggedPlaceholderActive(
                assetPath,
                "No custom $assetPath bundled yet — running real-time OpenGL ES 3D skeletal placeholder"
            )
        }
    }
}
