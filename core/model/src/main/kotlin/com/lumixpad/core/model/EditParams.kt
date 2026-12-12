package com.lumixpad.core.model

import kotlinx.serialization.Serializable

@Serializable
data class LightParams(
    val exposureEv: Float = 0f,        // -3.0 .. +3.0 EV (Scene-Linear 2^EV)
    val contrast: Float = 0f,          // -100 .. +100
    val highlights: Float = 0f,        // -100 .. +100 (Edge-aware guided)
    val shadows: Float = 0f,           // -100 .. +100 (Edge-aware guided)
    val whites: Float = 0f,            // -100 .. +100
    val blacks: Float = 0f,            // -100 .. +100
    val filmicShoulder: Float = 0.35f  // 0.0 .. 1.0 AgX/Filmic highlight roll-off
)

@Serializable
data class OklabHslAdjust(
    val hueDeg: Float = 0f,            // -30 .. +30 deg
    val chroma: Float = 0f,            // -100 .. +100
    val lightness: Float = 0f          // -100 .. +100
)

@Serializable
data class ColorWheelOffset(
    val hueDeg: Float = 0f,
    val strength: Float = 0f,          // 0 .. 100
    val luminance: Float = 0f          // -50 .. +50
)

@Serializable
data class ColorParams(
    val tempKelvinShift: Float = 0f,   // -100 .. +100 (Bradford LMS chromatic adaptation)
    val tintShift: Float = 0f,         // -100 .. +100
    val vibrance: Float = 0f,          // -100 .. +100 (Skin-protected)
    val saturation: Float = 0f,        // -100 .. +100
    val colorDensity: Float = 0f,      // 0 .. 100 (Film-like chroma-vs-luma density)
    val hslChannels: Map<String, OklabHslAdjust> = emptyMap(), // red,orange,yellow,green,cyan,blue,purple,magenta
    val shadowWheel: ColorWheelOffset = ColorWheelOffset(),
    val midtoneWheel: ColorWheelOffset = ColorWheelOffset(),
    val highlightWheel: ColorWheelOffset = ColorWheelOffset()
)

enum class LutInputSpace {
    PANASONIC_VLOG_VGAMUT,
    REC709,
    SRGB
}

@Serializable
data class LutParams(
    val lutId: String = "standard",
    val cubeFilePath: String? = null,
    val inputSpace: LutInputSpace = LutInputSpace.PANASONIC_VLOG_VGAMUT,
    val strength: Float = 100f,        // 0 .. 100
    val colorOnlyBlend: Boolean = false // Preserve current luminance in OKLab
)

@Serializable
data class PortraitParams(
    // 1. Face Contour Liquify (Mesh Warping)
    val faceSlim: Float = 0f,          // 0 .. 100 瘦脸
    val faceNarrow: Float = 0f,        // 0 .. 100 窄脸
    val cheekbone: Float = 0f,         // 0 .. 100 颧骨内推
    val jawline: Float = 0f,           // 0 .. 100 下颌收紧
    val chinLength: Float = 0f,        // -50 .. +50 下巴长短
    val doubleChin: Float = 0f,        // 0 .. 100 去双下巴
    // 2. Facial Features Adjustment
    val eyeEnlarge: Float = 0f,        // 0 .. 100 自然大眼
    val eyeDistance: Float = 0f,       // -50 .. +50 眼距微调
    val noseSlim: Float = 0f,          // 0 .. 100 瘦鼻 / 缩鼻翼
    val noseBridge: Float = 0f,        // 0 .. 100 立体鼻梁
    val mouthSmile: Float = 0f,        // 0 .. 100 嘴角微笑
    val lipPlump: Float = 0f,          // -50 .. +50 唇形丰盈/收薄
    // 3. Precision Skin Mask High/Low Frequency Retouching
    val skinSmooth: Float = 0f,        // 0 .. 100 中性灰磨皮
    val textureKeep: Float = 70f,      // 0 .. 100 保留毛孔质感
    val shineRemove: Float = 0f,       // 0 .. 100 面部去油光
    val skinEven: Float = 0f,          // 0 .. 100 均匀肤色
    val skinBright: Float = 0f,        // -50 .. +50 肤色提亮/美白
    val skinRosy: Float = 0f,          // -50 .. +50 肤色红润度
    val faceRelight: Float = 0f,       // 0 .. 100 面部立体补光
    val eyeClarity: Float = 0f,        // 0 .. 100 眼神光/五官清晰
    val darkCircle: Float = 0f,        // 0 .. 100 眼袋/法令纹柔化
    val teethWhiten: Float = 0f,       // 0 .. 100 牙齿/眼白净白
    // 4. Atmosphere
    val softMist: Float = 0f,          // 0 .. 100 1/4 黑柔滤镜感
    val portraitVignette: Float = 0f   // -100 .. +100 人像暗角
)

@Serializable
data class CropParams(
    val aspectRatio: String = "3:2",
    val straightenDeg: Float = 0f,     // -15 .. +15
    val rotationDeg: Int = 0           // 0, 90, 180, 270
)

@Serializable
data class EditParams(
    val version: Int = 1,
    val light: LightParams = LightParams(),
    val color: ColorParams = ColorParams(),
    val lut: LutParams = LutParams(),
    val portrait: PortraitParams = PortraitParams(),
    val crop: CropParams = CropParams()
)
