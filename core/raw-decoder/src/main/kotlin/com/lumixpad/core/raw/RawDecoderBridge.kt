package com.lumixpad.core.raw

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class LinearRawBuffer(
    val width: Int,
    val height: Int,
    val rgba16Buffer: ByteBuffer
)

/**
 * 桥接 C++ LibRaw 与 OpenGL ES / Vulkan 的零拷贝 16-bit 线性纹理加载器。
 */
object RawDecoderBridge {
    init {
        runCatching { System.loadLibrary("lumix_raw_decoder") }
    }

    private external fun nativeDecodeLinearRgba16(
        filePath: String,
        halfSize: Boolean,
        outDirectBuffer: ByteBuffer
    ): IntArray

    suspend fun decodeRw2ToLinearBuffer(
        filePath: String,
        halfSize: Boolean = true
    ): LinearRawBuffer? = withContext(Dispatchers.IO) {
        val maxPixels = if (halfSize) 3200 * 2200 else 6200 * 4200
        val directBuf = ByteBuffer
            .allocateDirect(maxPixels * 4 * 2) // RGBA16 uint16
            .order(ByteOrder.nativeOrder())

        val dims = nativeDecodeLinearRgba16(filePath, halfSize, directBuf)
        val w = dims.getOrElse(0) { 0 }
        val h = dims.getOrElse(1) { 0 }
        if (w <= 0 || h <= 0) return@withContext null

        directBuf.limit(w * h * 4 * 2)
        directBuf.rewind()
        LinearRawBuffer(w, h, directBuf)
    }
}
