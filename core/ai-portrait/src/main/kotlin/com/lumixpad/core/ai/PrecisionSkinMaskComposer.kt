package com.lumixpad.core.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import com.lumixpad.core.model.NormalizedPoint3D
import java.io.File
import java.io.FileOutputStream

/**
 * 精准面部肤色蒙版合成器（彻底杜绝背景误识别）：
 * 1) 基于 478 点绘制面部外轮廓（Face Oval）ROI，并精确扣除双眼、眉毛、嘴唇孔洞
 * 2) 若 ONNX 语义分割可用，与语义级 face_skin 概率图取像素交集（彻底排除刘海、眼镜、暖色背景）
 * 3) 对蒙版执行基于原图亮度的边缘保持引导滤波（Fast Guided Filter），发际线与下颌过渡自然
 */
object PrecisionSkinMaskComposer {

    fun computeFaceCropRect(
        landmarks: List<NormalizedPoint3D>,
        width: Int,
        height: Int
    ): Rect {
        var minX = 1f; var minY = 1f; var maxX = 0f; var maxY = 0f
        for (pt in landmarks) {
            if (pt.x < minX) minX = pt.x
            if (pt.y < minY) minY = pt.y
            if (pt.x > maxX) maxX = pt.x
            if (pt.y > maxY) maxY = pt.y
        }
        val padX = (maxX - minX) * 0.25f
        val padY = (maxY - minY) * 0.30f
        return Rect(
            ((minX - padX) * width).toInt().coerceIn(0, width - 1),
            ((minY - padY) * height).toInt().coerceIn(0, height - 1),
            ((maxX + padX) * width).toInt().coerceIn(1, width),
            ((maxY + padY) * height).toInt().coerceIn(1, height)
        )
    }

    fun composeAndSaveMask(
        source: Bitmap,
        landmarks: List<NormalizedPoint3D>,
        semanticSkinProb: FloatArray?,
        outMaskFile: File
    ): File {
        val w = source.width
        val h = source.height

        // 1. 构建 478 点 Face Oval 多边形 ROI 并扣除双眼/眉毛/嘴唇
        val roiBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(roiBmp)
        canvas.drawColor(Color.BLACK)

        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val blackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }

        canvas.drawPath(buildPolygonPath(landmarks, MediaPipeLandmarkDetector.FACE_OVAL_INDICES, w, h), whitePaint)
        canvas.drawPath(buildPolygonPath(landmarks, MediaPipeLandmarkDetector.LEFT_EYE_INDICES, w, h), blackPaint)
        canvas.drawPath(buildPolygonPath(landmarks, MediaPipeLandmarkDetector.RIGHT_EYE_INDICES, w, h), blackPaint)
        canvas.drawPath(buildPolygonPath(landmarks, MediaPipeLandmarkDetector.LEFT_BROW_INDICES, w, h), blackPaint)
        canvas.drawPath(buildPolygonPath(landmarks, MediaPipeLandmarkDetector.RIGHT_BROW_INDICES, w, h), blackPaint)
        canvas.drawPath(buildPolygonPath(landmarks, MediaPipeLandmarkDetector.OUTER_LIPS_INDICES, w, h), blackPaint)

        val roiPixels = IntArray(w * h)
        roiBmp.getPixels(roiPixels, 0, w, 0, 0, w, h)
        roiBmp.recycle()

        // 2. 与语义分割结果取交集（背景像素强制为 0）
        val hasSemantic = semanticSkinProb != null && semanticSkinProb.any { it > 0.5f }
        val combined = FloatArray(w * h)
        for (i in combined.indices) {
            val roiVal = (roiPixels[i] and 0xFF) / 255f
            combined[i] = if (hasSemantic) roiVal * semanticSkinProb!![i] else roiVal
        }

        // 3. 快速边缘保持引导滤波羽化（半径 6px，引导图 = 原图亮度）
        val srcPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)
        val guideLuma = FloatArray(w * h) { i ->
            val c = srcPixels[i]
            (0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)) / 255f
        }
        val refined = fastGuidedFilter(guideLuma, combined, w, h, radius = 6, eps = 0.01f)

        // 4. 输出 8-bit 灰度蒙版 PNG（可直接上传为 OpenGL GL_R8 纹理）
        val outBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val outPixels = IntArray(w * h) { i ->
            val v = (refined[i].coerceIn(0f, 1f) * 255f).toInt()
            Color.argb(255, v, v, v)
        }
        outBmp.setPixels(outPixels, 0, w, 0, 0, w, h)
        outMaskFile.parentFile?.mkdirs()
        FileOutputStream(outMaskFile).use { fos ->
            outBmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        outBmp.recycle()
        return outMaskFile
    }

    private fun buildPolygonPath(
        landmarks: List<NormalizedPoint3D>,
        indices: IntArray,
        w: Int,
        h: Int
    ): Path {
        val path = Path()
        indices.forEachIndexed { idx, lmIdx ->
            val pt = landmarks.getOrNull(lmIdx) ?: return@forEachIndexed
            val x = pt.x * w
            val y = pt.y * h
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    private fun fastGuidedFilter(
        I: FloatArray,
        p: FloatArray,
        w: Int,
        h: Int,
        radius: Int,
        eps: Float
    ): FloatArray {
        val meanI = boxMean(I, w, h, radius)
        val meanP = boxMean(p, w, h, radius)
        val ii = FloatArray(w * h) { I[it] * I[it] }
        val ip = FloatArray(w * h) { I[it] * p[it] }
        val corrI = boxMean(ii, w, h, radius)
        val corrIP = boxMean(ip, w, h, radius)

        val a = FloatArray(w * h)
        val b = FloatArray(w * h)
        for (k in a.indices) {
            val varI = (corrI[k] - meanI[k] * meanI[k]).coerceAtLeast(0f)
            val covIP = corrIP[k] - meanI[k] * meanP[k]
            a[k] = covIP / (varI + eps)
            b[k] = meanP[k] - a[k] * meanI[k]
        }
        val meanA = boxMean(a, w, h, radius)
        val meanB = boxMean(b, w, h, radius)
        return FloatArray(w * h) { k -> meanA[k] * I[k] + meanB[k] }
    }

    private fun boxMean(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(w * h)
        val dst = FloatArray(w * h)
        val diam = (2 * r + 1).toFloat()
        for (y in 0 until h) {
            val row = y * w
            var sum = 0f
            for (k in -r..r) sum += src[row + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = sum / diam
                sum += src[row + (x + r + 1).coerceAtMost(w - 1)] - src[row + (x - r).coerceAtLeast(0)]
            }
        }
        for (x in 0 until w) {
            var sum = 0f
            for (k in -r..r) sum += tmp[k.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                dst[y * w + x] = sum / diam
                sum += tmp[(y + r + 1).coerceAtMost(h - 1) * w + x] - tmp[(y - r).coerceAtLeast(0) * w + x]
            }
        }
        return dst
    }
}
