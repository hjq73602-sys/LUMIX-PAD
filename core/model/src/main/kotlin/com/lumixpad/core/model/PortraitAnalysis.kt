package com.lumixpad.core.model

import kotlinx.serialization.Serializable

enum class InferenceEngineSource {
    ON_DEVICE_MEDIAPIPE_ONNX,
    CLOUD_ENHANCED_HIGH_RES
}

@Serializable
data class NormalizedPoint3D(
    val x: Float,
    val y: Float,
    val z: Float = 0f
)

/**
 * 自动检测模式严格收敛为两项核心输出：
 * 1) 478 点五官与面部轮廓关键点（landmarks）
 * 2) 精准面部肤色单通道蒙版路径（skinMaskFilePath，已排除背景、头发、眼、眉、唇）
 */
@Serializable
data class PortraitAnalysisResult(
    val photoId: String,
    val hasFaceDetected: Boolean,
    val landmarks478: List<NormalizedPoint3D> = emptyList(),
    val faceBoundingBox: List<Float> = emptyList(), // [left, top, right, bottom] normalized
    val skinMaskFilePath: String? = null,           // 8-bit single-channel PNG alpha mask
    val maskWidth: Int = 0,
    val maskHeight: Int = 0,
    val includeNeckSkin: Boolean = false,
    val engineSource: InferenceEngineSource = InferenceEngineSource.ON_DEVICE_MEDIAPIPE_ONNX
)
