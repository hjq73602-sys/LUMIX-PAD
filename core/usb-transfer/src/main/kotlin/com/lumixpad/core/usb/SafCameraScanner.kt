package com.lumixpad.core.usb

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.lumixpad.core.model.CardSlot
import com.lumixpad.core.model.ExifMetadata
import com.lumixpad.core.model.PhotoFormat
import com.lumixpad.core.model.PhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 扫描松下 LUMIX S5 (PC Storage 模式) 通过 SAF 挂载的 DCIM 目录：
 * - 兼容双卡槽（卡槽 1 UHS-II / 卡槽 2 UHS-I）
 * - 自动将同名 .RW2 与 .JPG 折叠配对为 R+J 卡片
 * - 通过 dedupKey 对照本地已导入索引自动标注增量状态
 */
class SafCameraScanner(private val context: Context) {

    suspend fun scanSlot(
        treeUri: Uri,
        slot: CardSlot,
        importedDedupKeys: Set<String>
    ): List<PhotoItem> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val dcim = root.findFile("DCIM") ?: root

        val grouped = LinkedHashMap<String, MutableMap<String, DocumentFile>>()
        for (folder in dcim.listFiles()) {
            if (!folder.isDirectory) continue
            val dirName = folder.name.orEmpty().uppercase(Locale.US)
            if (!dirName.contains("PANA") && !dirName.matches(Regex("^\\d{3}.*"))) continue

            for (file in folder.listFiles()) {
                if (!file.isFile) continue
                val name = file.name ?: continue
                val ext = name.substringAfterLast('.', "").uppercase(Locale.US)
                if (ext != "RW2" && ext != "JPG" && ext != "JPEG") continue
                val base = name.substringBeforeLast('.')
                val bucket = grouped.getOrPut(base) { mutableMapOf() }
                if (ext == "RW2") bucket["RAW"] = file else bucket["JPG"] = file
            }
        }

        grouped.entries.map { (baseName, files) ->
            val rawFile = files["RAW"]
            val jpgFile = files["JPG"]
            val format = when {
                rawFile != null && jpgFile != null -> PhotoFormat.RAW_PLUS_JPEG
                rawFile != null -> PhotoFormat.RAW_ONLY
                else -> PhotoFormat.JPEG_ONLY
            }
            val totalBytes = (rawFile?.length() ?: 0L) + (jpgFile?.length() ?: 0L)
            val timestamp = rawFile?.lastModified() ?: jpgFile?.lastModified() ?: 0L
            val item = PhotoItem(
                id = "${slot.name}_$baseName",
                baseName = baseName,
                rawFileName = rawFile?.name,
                jpegFileName = jpgFile?.name,
                rawUriString = rawFile?.uri?.toString(),
                jpegUriString = jpgFile?.uri?.toString(),
                slot = slot,
                format = format,
                totalSizeBytes = totalBytes,
                exif = ExifMetadata(capturedAtEpochMs = timestamp),
                imported = false
            )
            item.copy(imported = item.dedupKey in importedDedupKeys)
        }.sortedByDescending { it.exif.capturedAtEpochMs }
    }
}
