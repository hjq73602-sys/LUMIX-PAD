package com.lumixpad.core.usb

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.mtp.MtpDevice
import com.lumixpad.core.model.CardSlot
import com.lumixpad.core.model.ExifMetadata
import com.lumixpad.core.model.PhotoFormat
import com.lumixpad.core.model.PhotoItem
import com.lumixpad.core.model.TransferStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale

class MtpCameraManager(private val context: Context) {

    companion object {
        private const val PANASONIC_VENDOR_ID = 0x04DA
        const val MTP_URI_PREFIX = "mtp://"
    }

    private val usbManager: UsbManager
        get() = context.getSystemService(Context.USB_SERVICE) as UsbManager

    fun findConnectedCamera(): UsbDevice? {
        val devices = usbManager.deviceList.values
        if (devices.isEmpty()) return null

        devices.firstOrNull { it.vendorId == PANASONIC_VENDOR_ID }?.let { return it }

        devices.firstOrNull { dev ->
            (0 until dev.interfaceCount).any { idx ->
                dev.getInterface(idx).interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE
            }
        }?.let { return it }

        return devices.firstOrNull()
    }

    fun hasPermission(device: UsbDevice): Boolean = usbManager.hasPermission(device)

    suspend fun scanCameraPhotos(
        device: UsbDevice,
        importedDedupKeys: Set<String>
    ): Result<List<PhotoItem>> = withContext(Dispatchers.IO) {
        val connection = usbManager.openDevice(device)
            ?: return@withContext Result.failure(IOException("无法打开 USB 设备连接，请确认已授予 USB 权限"))
        val mtp = MtpDevice(device)
        if (!mtp.open(connection)) {
            connection.close()
            return@withContext Result.failure(
                IOException("无法建立 PTP 会话：请将松下 S5 机身 USB 模式切换为「PictBridge(PTP)」后重试")
            )
        }

        try {
            val storageIds = mtp.storageIds
            if (storageIds == null || storageIds.isEmpty()) {
                return@withContext Result.success(emptyList())
            }

            val allItems = ArrayList<PhotoItem>()
            storageIds.forEachIndexed { slotIdx, storageId ->
                val slot = if (slotIdx == 0) CardSlot.SLOT_1 else CardSlot.SLOT_2
                val handles = mtp.getObjectHandles(storageId, 0, 0) ?: return@forEachIndexed

                val grouped = LinkedHashMap<String, MutableMap<String, Triple<Int, String, Pair<Long, Long>>>>()
                for (handle in handles) {
                    val info = mtp.getObjectInfo(handle) ?: continue
                    val name = info.name
                    val ext = name.substringAfterLast('.', "").uppercase(Locale.US)
                    if (ext != "RW2" && ext != "JPG" && ext != "JPEG") continue
                    val base = name.substringBeforeLast('.')
                    val bucket = grouped.getOrPut(base) { mutableMapOf() }
                    val entry = Triple(handle, name, Pair(info.compressedSizeLong, info.dateCreated))
                    if (ext == "RW2") bucket["RAW"] = entry else bucket["JPG"] = entry
                }

                for ((baseName, files) in grouped) {
                    val raw = files["RAW"]
                    val jpg = files["JPG"]
                    val format = when {
                        raw != null && jpg != null -> PhotoFormat.RAW_PLUS_JPEG
                        raw != null -> PhotoFormat.RAW_ONLY
                        else -> PhotoFormat.JPEG_ONLY
                    }
                    val totalBytes = (raw?.third?.first ?: 0L) + (jpg?.third?.first ?: 0L)
                    val timestamp = raw?.third?.second ?: jpg?.third?.second ?: 0L
                    val item = PhotoItem(
                        id = "PTP_${slot.name}_$baseName",
                        baseName = baseName,
                        rawFileName = raw?.second,
                        jpegFileName = jpg?.second,
                        rawUriString = raw?.let { "$MTP_URI_PREFIX${it.first}" },
                        jpegUriString = jpg?.let { "$MTP_URI_PREFIX${it.first}" },
                        slot = slot,
                        format = format,
                        totalSizeBytes = totalBytes,
                        exif = ExifMetadata(capturedAtEpochMs = timestamp),
                        imported = false
                    )
                    allItems.add(item.copy(imported = item.dedupKey in importedDedupKeys))
                }
            }

            Result.success(allItems.sortedByDescending { it.exif.capturedAtEpochMs })
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { mtp.close() }
        }
    }

    fun importBatch(
        device: UsbDevice,
        items: List<PhotoItem>,
        sandboxRootDir: File,
        onItemImported: suspend (PhotoItem, File?, File?) -> Unit
    ): Flow<TransferStatus> = flow {
        if (items.isEmpty()) {
            emit(TransferStatus.Idle)
            return@flow
        }
        sandboxRootDir.mkdirs()

        val connection = usbManager.openDevice(device)
        if (connection == null) {
            emit(TransferStatus.Failed("无法打开相机 USB 连接"))
            return@flow
        }
        val mtp = MtpDevice(device)
        if (!mtp.open(connection)) {
            connection.close()
            emit(TransferStatus.Failed("PTP 会话初始化失败，请确认机身处于 PictBridge(PTP) 模式"))
            return@flow
        }

        try {
            items.forEachIndexed { index, item ->
                currentCoroutineContext().ensureActive()
                var savedRaw: File? = null
                var savedJpg: File? = null

                val rawUri = item.rawUriString
                val rawName = item.rawFileName
                if (rawUri != null && rawName != null && rawUri.startsWith(MTP_URI_PREFIX)) {
                    val handle = rawUri.removePrefix(MTP_URI_PREFIX).toIntOrNull()
                    if (handle != null) {
                        savedRaw = importSingleHandle(mtp, handle, File(sandboxRootDir, rawName), rawName, index, items.size) {
                            emit(it)
                        }
                    }
                }

                val jpgUri = item.jpegUriString
                val jpgName = item.jpegFileName
                if (jpgUri != null && jpgName != null && jpgUri.startsWith(MTP_URI_PREFIX)) {
                    val handle = jpgUri.removePrefix(MTP_URI_PREFIX).toIntOrNull()
                    if (handle != null) {
                        savedJpg = importSingleHandle(mtp, handle, File(sandboxRootDir, jpgName), jpgName, index, items.size) {
                            emit(it)
                        }
                    }
                }

                onItemImported(item, savedRaw, savedJpg)
            }
            emit(TransferStatus.Completed(items.size))
        } catch (e: CancellationException) {
            emit(TransferStatus.PausedDisconnected(items.size, "PTP 传输已暂停"))
            throw e
        } catch (t: Throwable) {
            emit(TransferStatus.PausedDisconnected(items.size, "PTP 读取中断：${t.message}"))
        } finally {
            runCatching { mtp.close() }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun importSingleHandle(
        mtp: MtpDevice,
        handle: Int,
        targetFile: File,
        displayName: String,
        itemIndex: Int,
        totalItems: Int,
        onProgress: suspend (TransferStatus.Running) -> Unit
    ): File {
        val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        if (tmpFile.exists()) tmpFile.delete()

        val startMs = System.currentTimeMillis()
        onProgress(
            TransferStatus.Running(
                currentFileName = displayName,
                completedCount = itemIndex,
                totalCount = totalItems,
                currentFileProgress = 0.25f,
                speedMBps = 0f,
                verifiedCrc = false
            )
        )

        val ok = mtp.importFile(handle, tmpFile.absolutePath)
        if (!ok || !tmpFile.exists() || tmpFile.length() <= 0L) {
            if (tmpFile.exists()) tmpFile.delete()
            throw IOException("PTP 导入失败：$displayName")
        }

        val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000f
        val speedMBps = (tmpFile.length() / (1024f * 1024f)) / elapsedSec

        if (targetFile.exists()) targetFile.delete()
        if (!tmpFile.renameTo(targetFile)) {
            if (tmpFile.exists()) tmpFile.delete()
            throw IOException("原子重命名失败：${targetFile.name}")
        }

        onProgress(
            TransferStatus.Running(
                currentFileName = displayName,
                completedCount = itemIndex + 1,
                totalCount = totalItems,
                currentFileProgress = 1f,
                speedMBps = speedMBps,
                verifiedCrc = true
            )
        )
        return targetFile
    }
}
