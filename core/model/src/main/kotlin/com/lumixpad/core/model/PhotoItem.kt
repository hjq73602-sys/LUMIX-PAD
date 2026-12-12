package com.lumixpad.core.model

import kotlinx.serialization.Serializable

enum class CardSlot(val label: String) {
    SLOT_1("卡槽 1 · UHS-II"),
    SLOT_2("卡槽 2 · UHS-I")
}

enum class PhotoFormat(val badge: String) {
    RAW_ONLY("RAW"),
    JPEG_ONLY("JPG"),
    RAW_PLUS_JPEG("R+J")
}

@Serializable
data class ExifMetadata(
    val cameraModel: String = "DC-S5",
    val focalLengthMm: Int = 50,
    val aperture: Float = 1.8f,
    val shutterSpeed: String = "1/250s",
    val iso: Int = 100,
    val capturedAtEpochMs: Long = 0L,
    val widthPx: Int = 6000,
    val heightPx: Int = 4000
) {
    fun toSummaryLine(): String =
        "$cameraModel · ${focalLengthMm}mm · f/$aperture · $shutterSpeed · ISO $iso"
}

@Serializable
data class PhotoItem(
    val id: String,
    val baseName: String,
    val rawFileName: String?,
    val jpegFileName: String?,
    val rawUriString: String?,
    val jpegUriString: String?,
    val localRawPath: String? = null,
    val localJpegPath: String? = null,
    val slot: CardSlot = CardSlot.SLOT_1,
    val format: PhotoFormat = PhotoFormat.RAW_PLUS_JPEG,
    val totalSizeBytes: Long,
    val exif: ExifMetadata = ExifMetadata(),
    val imported: Boolean = false,
    val rating: Int = 0,
    val isEdited: Boolean = false
) {
    val dedupKey: String
        get() = "${baseName}_${totalSizeBytes}_${exif.capturedAtEpochMs}"
}

sealed interface TransferStatus {
    data object Idle : TransferStatus
    data class Running(
        val currentFileName: String,
        val completedCount: Int,
        val totalCount: Int,
        val currentFileProgress: Float,
        val speedMBps: Float,
        val verifiedCrc: Boolean = false
    ) : TransferStatus
    data class PausedDisconnected(
        val remainingCount: Int,
        val message: String
    ) : TransferStatus
    data class Completed(val importedCount: Int) : TransferStatus
    data class Failed(val reason: String) : TransferStatus
}
