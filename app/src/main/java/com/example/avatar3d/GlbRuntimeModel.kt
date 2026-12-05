package com.example.avatar3d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class GlbJointNode(
    val index: Int,
    val name: String,
    val parentIndex: Int,
    val baseTranslation: FloatArray
)

data class GlbSkinnedPrimitive(
    val materialIndex: Int,
    val positions: FloatArray,   // N * 3
    val normals: FloatArray,     // N * 3
    val texCoords: FloatArray,   // N * 2
    val joints: IntArray,        // N * 4
    val weights: FloatArray,     // N * 4
    val indices: ShortArray,     // T * 3 (GL_UNSIGNED_SHORT safe for < 65535 verts)
    val morphPositionDeltas: List<FloatArray> // M x (N * 3)
) {
    val vertexCount: Int get() = positions.size / 3
}

class GlbRuntimeModel(
    val joints: List<GlbJointNode>,
    val inverseBindMatrices: FloatArray, // joints.size * 16
    val primitives: List<GlbSkinnedPrimitive>,
    val textureBitmaps: List<Bitmap?>,
    val morphTargetNames: List<String>,
    val animationNames: List<String>
) {
    companion object {
        private const val GLB_MAGIC = 0x46546C67 // "glTF"
        private const val CHUNK_JSON = 0x4E4F534A
        private const val CHUNK_BIN = 0x004E4942

        fun load(
            context: Context,
            assetPath: String = GlbModelStatus.DEFAULT_MODEL_ASSET_PATH,
            decodeTextures: Boolean = true
        ): GlbRuntimeModel? {
            return try {
                context.assets.open(assetPath).use { stream ->
                    loadFromStream(stream, decodeTextures = decodeTextures)
                }
            } catch (_: Exception) {
                null
            }
        }

        fun loadFromStream(
            stream: InputStream,
            decodeTextures: Boolean = true
        ): GlbRuntimeModel? {
            val allBytes = stream.readBytes()
            if (allBytes.size < 20) return null

            val bb = ByteBuffer.wrap(allBytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = bb.int
            val version = bb.int
            bb.int // total length
            if (magic != GLB_MAGIC || version < 2) return null

            var jsonText: String? = null
            var binBytes: ByteArray? = null

            while (bb.remaining() >= 8) {
                val chunkLen = bb.int
                val chunkType = bb.int
                if (chunkLen < 0 || chunkLen > bb.remaining()) break
                val data = ByteArray(chunkLen)
                bb.get(data)
                if (chunkType == CHUNK_JSON) {
                    jsonText = String(data, Charsets.UTF_8)
                } else if (chunkType == CHUNK_BIN) {
                    binBytes = data
                }
            }

            val json = JSONObject(jsonText ?: return null)
            val bin = binBytes ?: return null
            val binBuf = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)

            val bufferViews = json.getJSONArray("bufferViews")
            val accessors = json.getJSONArray("accessors")
            val nodesArr = json.getJSONArray("nodes")

            // Helper to read raw float array from accessor
            fun readFloatAccessor(accIdx: Int, compsPerElem: Int): FloatArray {
                val acc = accessors.getJSONObject(accIdx)
                val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
                val byteOff = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
                val count = acc.getInt("count")
                val total = count * compsPerElem
                val out = FloatArray(total)
                for (i in 0 until total) {
                    out[i] = binBuf.getFloat(byteOff + i * 4)
                }
                return out
            }

            fun readJointIndicesAccessor(accIdx: Int): IntArray {
                val acc = accessors.getJSONObject(accIdx)
                val compType = acc.getInt("componentType")
                val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
                val byteOff = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
                val count = acc.getInt("count")
                val total = count * 4
                val out = IntArray(total)
                if (compType == 5121) { // UNSIGNED_BYTE
                    for (i in 0 until total) {
                        out[i] = bin[byteOff + i].toInt() and 0xFF
                    }
                } else if (compType == 5123) { // UNSIGNED_SHORT
                    for (i in 0 until total) {
                        out[i] = binBuf.getShort(byteOff + i * 2).toInt() and 0xFFFF
                    }
                }
                return out
            }

            fun readIndicesAsShort(accIdx: Int): ShortArray {
                val acc = accessors.getJSONObject(accIdx)
                val compType = acc.getInt("componentType")
                val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
                val byteOff = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
                val count = acc.getInt("count")
                val out = ShortArray(count)
                when (compType) {
                    5125 -> { // UNSIGNED_INT -> clamp/cast to unsigned short for GLES2
                        for (i in 0 until count) {
                            out[i] = binBuf.getInt(byteOff + i * 4).toShort()
                        }
                    }
                    5123 -> { // UNSIGNED_SHORT
                        for (i in 0 until count) {
                            out[i] = binBuf.getShort(byteOff + i * 2)
                        }
                    }
                    5121 -> { // UNSIGNED_BYTE
                        for (i in 0 until count) {
                            out[i] = (bin[byteOff + i].toInt() and 0xFF).toShort()
                        }
                    }
                }
                return out
            }

            // Decode embedded textures
            val textures = mutableListOf<Bitmap?>()
            val imagesArr = json.optJSONArray("images")
            if (imagesArr != null) {
                for (i in 0 until imagesArr.length()) {
                    val imgObj = imagesArr.getJSONObject(i)
                    val bvIdx = imgObj.optInt("bufferView", -1)
                    if (decodeTextures && bvIdx >= 0) {
                        val bv = bufferViews.getJSONObject(bvIdx)
                        val off = bv.optInt("byteOffset", 0)
                        val len = bv.getInt("byteLength")
                        val bmp = try {
                            BitmapFactory.decodeByteArray(bin, off, len)
                        } catch (_: Exception) {
                            null
                        }
                        textures.add(bmp)
                    } else {
                        textures.add(null)
                    }
                }
            }

            // Read skeleton
            val skinsArr = json.optJSONArray("skins")
            val jointNodes = mutableListOf<GlbJointNode>()
            var ibm = FloatArray(0)
            if (skinsArr != null && skinsArr.length() > 0) {
                val skin = skinsArr.getJSONObject(0)
                val jointsJson = skin.getJSONArray("joints")
                val jointNodeIds = IntArray(jointsJson.length()) { jointsJson.getInt(it) }
                val nodeToJointIdx = HashMap<Int, Int>()
                jointNodeIds.forEachIndexed { jIdx, nodeIdx -> nodeToJointIdx[nodeIdx] = jIdx }

                val parentMap = IntArray(jointNodeIds.size) { -1 }
                for (jIdx in jointNodeIds.indices) {
                    val nodeObj = nodesArr.getJSONObject(jointNodeIds[jIdx])
                    val children = nodeObj.optJSONArray("children")
                    if (children != null) {
                        for (c in 0 until children.length()) {
                            val childJoint = nodeToJointIdx[children.getInt(c)]
                            if (childJoint != null) {
                                parentMap[childJoint] = jIdx
                            }
                        }
                    }
                }

                for (jIdx in jointNodeIds.indices) {
                    val nodeObj = nodesArr.getJSONObject(jointNodeIds[jIdx])
                    val trArr = nodeObj.optJSONArray("translation")
                    val tr = if (trArr != null && trArr.length() >= 3) {
                        floatArrayOf(
                            trArr.getDouble(0).toFloat(),
                            trArr.getDouble(1).toFloat(),
                            trArr.getDouble(2).toFloat()
                        )
                    } else {
                        floatArrayOf(0f, 0f, 0f)
                    }
                    jointNodes.add(
                        GlbJointNode(
                            index = jIdx,
                            name = nodeObj.optString("name", "Joint_$jIdx"),
                            parentIndex = parentMap[jIdx],
                            baseTranslation = tr
                        )
                    )
                }

                val ibmAcc = skin.optInt("inverseBindMatrices", -1)
                if (ibmAcc >= 0) {
                    ibm = readFloatAccessor(ibmAcc, 16)
                }
            }

            // Read meshes[0].primitives
            val meshesArr = json.getJSONArray("meshes")
            val meshObj = meshesArr.getJSONObject(0)
            val morphNames = mutableListOf<String>()
            val targetNamesJson = meshObj.optJSONObject("extras")?.optJSONArray("targetNames")
            if (targetNamesJson != null) {
                for (i in 0 until targetNamesJson.length()) {
                    morphNames.add(targetNamesJson.getString(i))
                }
            }

            val primsJson = meshObj.getJSONArray("primitives")
            val primList = mutableListOf<GlbSkinnedPrimitive>()
            for (p in 0 until primsJson.length()) {
                val pObj = primsJson.getJSONObject(p)
                val attrs = pObj.getJSONObject("attributes")
                val positions = readFloatAccessor(attrs.getInt("POSITION"), 3)
                val normals = if (attrs.has("NORMAL")) {
                    readFloatAccessor(attrs.getInt("NORMAL"), 3)
                } else {
                    FloatArray(positions.size)
                }
                val uvs = if (attrs.has("TEXCOORD_0")) {
                    readFloatAccessor(attrs.getInt("TEXCOORD_0"), 2)
                } else {
                    FloatArray((positions.size / 3) * 2)
                }
                val j4 = if (attrs.has("JOINTS_0")) {
                    readJointIndicesAccessor(attrs.getInt("JOINTS_0"))
                } else {
                    IntArray((positions.size / 3) * 4)
                }
                val w4 = if (attrs.has("WEIGHTS_0")) {
                    readFloatAccessor(attrs.getInt("WEIGHTS_0"), 4)
                } else {
                    FloatArray((positions.size / 3) * 4)
                }
                val indices = readIndicesAsShort(pObj.getInt("indices"))
                val matIdx = pObj.optInt("material", 0)

                val morphDeltas = mutableListOf<FloatArray>()
                val targetsArr = pObj.optJSONArray("targets")
                if (targetsArr != null) {
                    for (t in 0 until targetsArr.length()) {
                        val tObj = targetsArr.getJSONObject(t)
                        if (tObj.has("POSITION")) {
                            morphDeltas.add(readFloatAccessor(tObj.getInt("POSITION"), 3))
                        }
                    }
                }

                primList.add(
                    GlbSkinnedPrimitive(
                        materialIndex = matIdx,
                        positions = positions,
                        normals = normals,
                        texCoords = uvs,
                        joints = j4,
                        weights = w4,
                        indices = indices,
                        morphPositionDeltas = morphDeltas
                    )
                )
            }

            val animNames = mutableListOf<String>()
            val animArr = json.optJSONArray("animations")
            if (animArr != null) {
                for (i in 0 until animArr.length()) {
                    animNames.add(animArr.getJSONObject(i).optString("name", "Clip_$i"))
                }
            }

            return GlbRuntimeModel(
                joints = jointNodes,
                inverseBindMatrices = ibm,
                primitives = primList,
                textureBitmaps = textures,
                morphTargetNames = morphNames,
                animationNames = animNames
            )
        }
    }
}
