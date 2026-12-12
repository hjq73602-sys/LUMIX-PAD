package com.lumixpad.core.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import java.nio.FloatBuffer

/**
 * 端侧 19 类语义级人脸解析引擎（BiSeNet FaceParsing ONNX, 512x512）。
 * 仅在人脸外扩框（Face ROI Crop）内运行推理，精确分离 class 1 (face_skin) 与背景/头发/毛衣。
 */
class OnnxFaceParsingSegmenter(context: Context) {

    companion object {
        private const val INPUT_SIZE = 512
        private const val CLASS_FACE_SKIN = 1
        private const val CLASS_NECK_SKIN = 14
    }

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession? = runCatching {
        val modelBytes = context.assets.open("models/face_parsing_bisenet_512.onnx").use { it.readBytes() }
        val opts = OrtSession.SessionOptions().apply {
            runCatching { addNnapi() }
        }
        env.createSession(modelBytes, opts)
    }.getOrNull()

    /**
     * 返回与输入 Bitmap 等宽高的单通道概率数组 [0f..1f]，仅保留面部皮肤（可选含颈部），背景严格置 0。
     */
    fun segmentFaceSkin(
        source: Bitmap,
        faceCropRect: Rect,
        includeNeck: Boolean
    ): FloatArray {
        val fullProb = FloatArray(source.width * source.height)
        val activeSession = session ?: return fullProb

        val crop = Bitmap.createBitmap(
            source,
            faceCropRect.left.coerceAtLeast(0),
            faceCropRect.top.coerceAtLeast(0),
            faceCropRect.width().coerceAtMost(source.width - faceCropRect.left).coerceAtLeast(1),
            faceCropRect.height().coerceAtMost(source.height - faceCropRect.top).coerceAtLeast(1)
        )
        val resized = Bitmap.createScaledBitmap(crop, INPUT_SIZE, INPUT_SIZE, true)
        val inputBuffer = preprocessImageNet(resized)
        val inputName = activeSession.inputNames.first()

        OnnxTensor.createTensor(env, inputBuffer, longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())).use { tensor ->
            activeSession.run(mapOf(inputName to tensor)).use { outputs ->
                @Suppress("UNCHECKED_CAST")
                val logits = outputs[0].value as Array<Array<Array<FloatArray>>> // [1, 19, 512, 512]
                val cropW = crop.width
                val cropH = crop.height

                for (cy in 0 until cropH) {
                    val my = (cy * INPUT_SIZE) / cropH
                    val dstY = faceCropRect.top + cy
                    if (dstY !in 0 until source.height) continue
                    for (cx in 0 until cropW) {
                        val mx = (cx * INPUT_SIZE) / cropW
                        val dstX = faceCropRect.left + cx
                        if (dstX !in 0 until source.width) continue

                        var bestClass = 0
                        var bestVal = Float.NEGATIVE_INFINITY
                        for (c in 0 until 19) {
                            val v = logits[0][c][my][mx]
                            if (v > bestVal) {
                                bestVal = v
                                bestClass = c
                            }
                        }
                        val isSkin = (bestClass == CLASS_FACE_SKIN) || (includeNeck && bestClass == CLASS_NECK_SKIN)
                        fullProb[dstY * source.width + dstX] = if (isSkin) 1f else 0f
                    }
                }
            }
        }
        resized.recycle()
        crop.recycle()
        return fullProb
    }

    private fun preprocessImageNet(bmp: Bitmap): FloatBuffer {
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        bmp.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        val buf = FloatBuffer.allocate(3 * INPUT_SIZE * INPUT_SIZE)
        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)
        val planeSize = INPUT_SIZE * INPUT_SIZE

        for (i in pixels.indices) {
            val px = pixels[i]
            val r = ((px shr 16) and 0xFF) / 255f
            val g = ((px shr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            buf.put(i, (r - mean[0]) / std[0])
            buf.put(planeSize + i, (g - mean[1]) / std[1])
            buf.put(2 * planeSize + i, (b - mean[2]) / std[2])
        }
        buf.rewind()
        return buf
    }

    fun close() {
        session?.close()
    }
}
