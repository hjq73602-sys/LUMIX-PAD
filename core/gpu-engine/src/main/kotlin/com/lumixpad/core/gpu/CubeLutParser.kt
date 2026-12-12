package com.lumixpad.core.gpu

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

data class ParsedCubeLut(
    val title: String,
    val size: Int,
    val rgbData: FloatBuffer
)

/**
 * 标准 Adobe/Resolve .cube 3D LUT 解析器（支持 17^3 / 33^3 / 65^3），
 * 解析为 FloatBuffer 直接通过 glTexImage3D 上传至 GPU 3D 纹理。
 */
object CubeLutParser {
    fun parse(file: File): ParsedCubeLut? {
        if (!file.exists()) return null
        var title = file.nameWithoutExtension
        var size = 0
        val values = ArrayList<Float>(33 * 33 * 33 * 3)

        file.forEachLine { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachLine
            when {
                line.startsWith("TITLE") -> title = line.substringAfter("TITLE").trim().trim('"')
                line.startsWith("LUT_3D_SIZE") -> size = line.substringAfter("LUT_3D_SIZE").trim().toIntOrNull() ?: 0
                line[0].isDigit() || line[0] == '-' || line[0] == '.' -> {
                    val parts = line.split(Regex("\\s+"))
                    if (parts.size >= 3) {
                        values.add(parts[0].toFloat())
                        values.add(parts[1].toFloat())
                        values.add(parts[2].toFloat())
                    }
                }
            }
        }
        val expected = size * size * size * 3
        if (size <= 1 || values.size < expected) return null

        val buf = ByteBuffer.allocateDirect(expected * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        for (i in 0 until expected) buf.put(values[i])
        buf.rewind()
        return ParsedCubeLut(title, size, buf)
    }
}
