package com.lumixpad.core.ai

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.lumixpad.core.model.NormalizedPoint3D

/**
 * 端侧五官关键点识别引擎（MediaPipe 478 点 3D 面部网格）。
 * 同时提供标准面部外轮廓与非皮肤五官孔洞（双眼、眉毛、嘴唇）索引，
 * 用于后续与 FaceParsing 语义分割做精准交集。
 */
class MediaPipeLandmarkDetector(context: Context) {

    companion object {
        // 标准 MediaPipe 478 点面部外轮廓索引（顺时针闭合多边形）
        val FACE_OVAL_INDICES = intArrayOf(
            10, 338, 297, 332, 284, 251, 389, 356, 454, 323, 361, 288,
            397, 365, 379, 378, 400, 377, 152, 148, 176, 149, 150, 136,
            172, 58, 132, 93, 234, 127, 162, 21, 54, 103, 67, 109
        )
        // 需要从面部肤色蒙版中精确扣除的非皮肤五官区域
        val LEFT_EYE_INDICES = intArrayOf(33, 7, 163, 144, 145, 153, 154, 155, 133, 173, 157, 158, 159, 160, 161, 246)
        val RIGHT_EYE_INDICES = intArrayOf(362, 382, 381, 380, 374, 373, 390, 249, 263, 466, 388, 387, 386, 385, 384, 398)
        val LEFT_BROW_INDICES = intArrayOf(70, 63, 105, 66, 107, 55, 65, 52, 53, 46)
        val RIGHT_BROW_INDICES = intArrayOf(300, 293, 334, 296, 336, 285, 295, 282, 283, 276)
        val OUTER_LIPS_INDICES = intArrayOf(61, 146, 91, 181, 84, 17, 314, 405, 321, 375, 291, 409, 270, 269, 267, 0, 37, 39, 40, 185)
    }

    private val landmarker: FaceLandmarker? = runCatching {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath("models/face_landmarker.task")
            .setDelegate(Delegate.GPU)
            .build()
        val options = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.IMAGE)
            .setNumFaces(1)
            .setMinFaceDetectionConfidence(0.55f)
            .build()
        FaceLandmarker.createFromOptions(context, options)
    }.getOrNull()

    fun detect(bitmap: Bitmap): List<NormalizedPoint3D> {
        val engine = landmarker ?: return emptyList()
        val mpImage = BitmapImageBuilder(bitmap).build()
        val result = engine.detect(mpImage)
        val firstFace = result.faceLandmarks().firstOrNull() ?: return emptyList()
        return firstFace.map { lm -> NormalizedPoint3D(lm.x(), lm.y(), lm.z()) }
    }

    fun close() {
        landmarker?.close()
    }
}
