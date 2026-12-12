package com.lumixpad.core.usb

import android.content.ContentResolver
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * 毫秒级读取松下 .RW2 文件内嵌 JPEG 预览图（避免列表页调用 LibRaw 全量解码导致 OOM）。
 * 松下 RW2 头部通常在前 1.5MB 内封装了完整的高清 JPEG 预览流（0xFF 0xD8 .. 0xFF 0xD9）。
 */
object Rw2PreviewExtractor {

    private const val MAX_HEADER_SCAN_BYTES = 2 * 1024 * 1024 // 2MB

    fun extractEmbeddedJpeg(contentResolver: ContentResolver, rw2Uri: Uri): ByteArray? {
        return contentResolver.openInputStream(rw2Uri)?.use { input ->
            scanLargestJpegInHeader(input)
        }
    }

    private fun scanLargestJpegInHeader(input: InputStream): ByteArray? {
        val headerBuf = ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        var total = 0
        while (total < MAX_HEADER_SCAN_BYTES) {
            val read = input.read(chunk)
            if (read <= 0) break
            headerBuf.write(chunk, 0, read)
            total += read
        }
        val bytes = headerBuf.toByteArray()
        var bestStart = -1
        var bestEnd = -1

        var i = 0
        while (i < bytes.size - 3) {
            if (bytes[i] == 0xFF.toByte() && bytes[i + 1] == 0xD8.toByte() && bytes[i + 2] == 0xFF.toByte()) {
                val start = i
                var j = i + 3
                while (j < bytes.size - 1) {
                    if (bytes[j] == 0xFF.toByte() && bytes[j + 1] == 0xD9.toByte()) {
                        val end = j + 2
                        if (end - start > bestEnd - bestStart) {
                            bestStart = start
                            bestEnd = end
                        }
                        i = end
                        break
                    }
                    j++
                }
            }
            i++
        }
        if (bestStart >= 0 && (bestEnd - bestStart) > 8 * 1024) {
            return bytes.copyOfRange(bestStart, bestEnd)
        }
        return null
    }
}
