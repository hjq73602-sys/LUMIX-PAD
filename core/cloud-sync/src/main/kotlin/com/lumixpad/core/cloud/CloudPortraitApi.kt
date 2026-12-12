package com.lumixpad.core.cloud

import com.lumixpad.core.model.NormalizedPoint3D
import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

@Serializable
data class CloudPortraitParseResponse(
    val hasFaceDetected: Boolean,
    val landmarks478: List<NormalizedPoint3D> = emptyList(),
    val faceBoundingBox: List<Float> = emptyList(),
    val skinMaskPngBase64: String? = null,
    val maskWidth: Int = 0,
    val maskHeight: Int = 0
)

@Serializable
data class CloudLutDescriptor(
    val id: String,
    val name: String,
    val inputSpace: String, // PANASONIC_VLOG_VGAMUT | REC709 | SRGB
    val downloadUrl: String,
    val sha256: String
)

@Serializable
data class CloudModelManifest(
    val faceParsingVersion: String,
    val faceParsingUrl: String,
    val faceParsingSha256: String
)

interface CloudPortraitApi {
    @Multipart
    @POST("v1/portrait/parse")
    suspend fun parsePortraitHighRes(
        @Part proxyImage: MultipartBody.Part,
        @Part("include_neck") includeNeck: RequestBody
    ): CloudPortraitParseResponse

    @GET("v1/assets/luts")
    suspend fun fetchCloudLutCatalog(): List<CloudLutDescriptor>

    @GET("v1/assets/models/manifest")
    suspend fun fetchModelManifest(): CloudModelManifest
}
