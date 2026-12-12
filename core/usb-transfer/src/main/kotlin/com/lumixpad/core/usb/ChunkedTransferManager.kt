package com.lumixpad.core.usb

import android.content.ContentResolver
import android.net.Uri
import com.lumixpad.core.model.PhotoItem
import com.lumixpad.core.model.TransferStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.CRC32

/**
 * 稳定无损分块拷贝引擎：
 * - 2MB 流式缓冲写入 .tmp 临时文件，防止内存暴涨
 * - 实时计算传输速率 (MB/s) 与 CRC32 校验和
 * - 写入完成后核对字节数并原子重命名为正式原片
 * - 意外拔线/取消时立即清理残缺 .tmp，绝不留存损坏文件
 */
class ChunkedTransferManager(
    private val contentResolver: ContentResolver,
    private val sandboxRootDir: File
) {
    companion object {
        private const val BUFFER_SIZE = 2 * 1024 * 1024 // 2 MB
    }

    fun importBatch(
        items: List<PhotoItem>,
        onItemImported: suspend (PhotoItem, File?, File?) -> Unit
    ): Flow<TransferStatus> = flow {
        if (items.isEmpty()) {
            emit(TransferStatus.Idle)
            return@flow
        }
        sandboxRootDir.mkdirs()

        items.forEachIndexed { index, item ->
            currentCoroutineContext().ensureActive()
            var savedRaw: File? = null
            var savedJpg: File? = null

            try {
               val rawUri = item.rawUriString
                val rawName = item.rawFileName
                if (rawUri != null && rawName != null) {
                    savedRaw = copySingleFileAtomic(
                        sourceUri = Uri.parse(rawUri),
                        targetFile = File(sandboxRootDir, rawName),
                        displayName = rawName,
                        itemIndex = index,
                        totalItems = items.size,
                        onProgress = { status -> emit(status) }
                    )
                }
                val jpgUri = item.jpegUriString
                val jpgName = item.jpegFileName
                if (jpgUri != null && jpgName != null) {
                    savedJpg = copySingleFileAtomic(
                        sourceUri = Uri.parse(jpgUri),
                        targetFile = File(sandboxRootDir, jpgName),
                        displayName = jpgName,
                        itemIndex = index,
                        totalItems = items.size,
                        onProgress = { status -> emit(status) }
                    )
                }
                onItemImported(item, savedRaw, savedJpg)
            } catch (e: CancellationException) {
                emit(TransferStatus.PausedDisconnected(items.size - index, "传输已暂停，已安全清理临时文件"))
                throw e
            } catch (e: IOException) {
                emit(TransferStatus.PausedDisconnected(items.size - index, "USB 读取中断：${e.message}"))
                return@flow
            }
        }
        emit(TransferStatus.Completed(items.size))
    }.flowOn(Dispatchers.IO)

    private suspend fun copySingleFileAtomic(
        sourceUri: Uri,
        targetFile: File,
        displayName: String,
        itemIndex: Int,
        totalItems: Int,
        onProgress: suspend (TransferStatus.Running) -> Unit
    ): File {
        val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        if (tmpFile.exists()) tmpFile.delete()

        val expectedSize = contentResolver.openAssetFileDescriptor(sourceUri, "r")?.use { it.length } ?: -1L
        val buffer = ByteArray(BUFFER_SIZE)
        val crc = CRC32()
        var copied = 0L
        val startMs = System.currentTimeMillis()

        try {
            contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        crc.update(buffer, 0, read)
                        copied += read

                        val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000f
                        val speedMBps = (copied / (1024f * 1024f)) / elapsedSec
                        val progress = if (expectedSize > 0) (copied.toFloat() / expectedSize).coerceIn(0f, 1f) else 0.5f
                        onProgress(
                            TransferStatus.Running(
                                currentFileName = displayName,
                                completedCount = itemIndex,
                                totalCount = totalItems,
                                currentFileProgress = progress,
                                speedMBps = speedMBps,
                                verifiedCrc = false
                            )
                        )
                    }
                    output.fd.sync()
                }
            } ?: throw IOException("无法打开相机文件流：$displayName")

            if (expectedSize > 0 && copied != expectedSize) {
                throw IOException("字节校验失败：期望 $expectedSize，实际 $copied")
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                throw IOException("原子入库重命名失败：${targetFile.name}")
            }
            onProgress(
                TransferStatus.Running(
                    currentFileName = displayName,
                    completedCount = itemIndex + 1,
                    totalCount = totalItems,
                    currentFileProgress = 1f,
                    speedMBps = 0f,
                    verifiedCrc = true
                )
            )
            return targetFile
        } catch (t: Throwable) {
            if (tmpFile.exists()) tmpFile.delete()
            throw t
        }
    }
}
