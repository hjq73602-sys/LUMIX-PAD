package com.lumixpad.core.ai

import android.graphics.Bitmap
import com.lumixpad.core.cloud.CloudEnhancementRepository
import com.lumixpad.core.cloud.NetworkEnhancePolicy
import com.lumixpad.core.model.InferenceEngineSource
import com.lumixpad.core.model.PortraitAnalysisResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 端云协同人像分析路由：
 * - 自动检测严格限定为：五官识别（478 点）+ 精准面部肤色蒙版
 * - 开启联网增强且网络可达时优先请求云端高精分割，超 3 秒或断网无感降级为端侧引擎
 */
class PortraitAnalyzerRouter(
    private val landmarkDetector: MediaPipeLandmarkDetector,
    private val faceParser: OnnxFaceParsingSegmenter,
    private val cloudRepo: CloudEnhancementRepository,
    private val maskCacheDir: File
) {
    suspend fun analyzePortrait(
        photoId: String,
        proxyBitmap: Bitmap,
        includeNeck: Boolean = false,
        networkPolicy: NetworkEnhancePolicy = NetworkEnhancePolicy()
    ): PortraitAnalysisResult = withContext(Dispatchers.Default) {
        // 1. 若用户开启了联网增强，优先走云端高精识别（带 3s 熔断）
        if (networkPolicy.enabled) {
            val cloudResult = cloudRepo.requestCloudPortraitAnalysis(
                photoId = photoId,
                proxyBitmap = proxyBitmap,
                includeNeck = includeNeck,
                policy = networkPolicy
            )
            if (cloudResult != null && cloudResult.hasFaceDetected) {
                return@withContext cloudResult
            }
        }

        // 2. 端侧离线引擎（默认 / 弱网无缝兜底）
        val landmarks = landmarkDetector.detect(proxyBitmap)
        if (landmarks.isEmpty()) {
            return@withContext PortraitAnalysisResult(
                photoId = photoId,
                hasFaceDetected = false,
                engineSource = InferenceEngineSource.ON_DEVICE_MEDIAPIPE_ONNX
            )
        }

        val faceCrop = PrecisionSkinMaskComposer.computeFaceCropRect(landmarks, proxyBitmap.width, proxyBitmap.height)
        val semanticSkin = faceParser.segmentFaceSkin(proxyBitmap, faceCrop, includeNeck)
        val maskFile = File(maskCacheDir, "${photoId}_local_skin_mask.png")
        PrecisionSkinMaskComposer.composeAndSaveMask(
            source = proxyBitmap,
            landmarks = landmarks,
            semanticSkinProb = semanticSkin,
            outMaskFile = maskFile
        )

        PortraitAnalysisResult(
            photoId = photoId,
            hasFaceDetected = true,
            landmarks478 = landmarks,
            faceBoundingBox = listOf(
                faceCrop.left.toFloat() / proxyBitmap.width,
                faceCrop.top.toFloat() / proxyBitmap.height,
                faceCrop.right.toFloat() / proxyBitmap.width,
                faceCrop.bottom.toFloat() / proxyBitmap.height
            ),
            skinMaskFilePath = maskFile.absolutePath,
            maskWidth = proxyBitmap.width,
            maskHeight = proxyBitmap.height,
            includeNeckSkin = includeNeck,
            engineSource = InferenceEngineSource.ON_DEVICE_MEDIAPIPE_ONNX
        )
    }
}
