package com.lumixpad.core.cloud

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Base64
import com.lumixpad.core.model.InferenceEngineSource
import com.lumixpad.core.model.PortraitAnalysisResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File

data class NetworkEnhancePolicy(
    val enabled: Boolean = false,
    val wifiOnly: Boolean = true,
    val timeoutMs: Long = 3_000L
)

/**
 * 联网增强客户端：
 * - 仅上传降采样至 1024px 的压缩 JPEG 代理图（约 200-350KB），原始 .RW2 永不离机
 * - 内置 3 秒超时熔断，弱网/离线时立即返回 null 由路由层无感降级到端侧引擎
 */
class CloudEnhancementRepository(
    private val context: Context,
    private val api: CloudPortraitApi?,
    private val maskCacheDir: File
) {
    fun canUseCloud(policy: NetworkEnhancePolicy): Boolean {
        if (!policy.enabled || api == null) return false
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) return false
        return if (policy.wifiOnly) caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) else true
    }

    suspend fun requestCloudPortraitAnalysis(
        photoId: String,
        proxyBitmap: Bitmap,
        includeNeck: Boolean,
        policy: NetworkEnhancePolicy
    ): PortraitAnalysisResult? = withContext(Dispatchers.IO) {
        if (!canUseCloud(policy)) return@withContext null
        val activeApi = api ?: return@withContext null

        withTimeoutOrNull(policy.timeoutMs) {
            runCatching {
                val jpegBytes = compressProxyTo1024(proxyBitmap)
                val imgPart = MultipartBody.Part.createFormData(
                    name = "proxy_image",
                    filename = "${photoId}_proxy.jpg",
                    body = jpegBytes.toRequestBody("image/jpeg".toMediaType())
                )
                val neckBody = includeNeck.toString().toRequestBody("text/plain".toMediaType())
                val resp = activeApi.parsePortraitHighRes(imgPart, neckBody)

                var savedMaskPath: String? = null
                if (!resp.skinMaskPngBase64.isNullOrBlank()) {
                    maskCacheDir.mkdirs()
                    val maskFile = File(maskCacheDir, "${photoId}_cloud_skin_mask.png")
                    val rawPng = Base64.decode(resp.skinMaskPngBase64, Base64.DEFAULT)
                    maskFile.writeBytes(rawPng)
                    savedMaskPath = maskFile.absolutePath
                }

                PortraitAnalysisResult(
                    photoId = photoId,
                    hasFaceDetected = resp.hasFaceDetected,
                    landmarks478 = resp.landmarks478,
                    faceBoundingBox = resp.faceBoundingBox,
                    skinMaskFilePath = savedMaskPath,
                    maskWidth = resp.maskWidth,
                    maskHeight = resp.maskHeight,
                    includeNeckSkin = includeNeck,
                    engineSource = InferenceEngineSource.CLOUD_ENHANCED_HIGH_RES
                )
            }.getOrNull()
        }
    }

    private fun compressProxyTo1024(src: Bitmap): ByteArray {
        val maxEdge = 1024
        val scale = minOf(1f, maxEdge.toFloat() / maxOf(src.width, src.height))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                src,
                (src.width * scale).toInt().coerceAtLeast(1),
                (src.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            src
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
        if (scaled !== src) scaled.recycle()
        return out.toByteArray()
    }
}
