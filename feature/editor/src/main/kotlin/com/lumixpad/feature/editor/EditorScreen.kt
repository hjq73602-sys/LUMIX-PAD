package com.lumixpad.feature.editor

import android.opengl.GLSurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lumixpad.core.gpu.DarkroomGlRenderer
import com.lumixpad.core.model.EditParams
import com.lumixpad.core.model.LutInputSpace
import com.lumixpad.core.model.PortraitAnalysisResult

enum class EditorTab(val title: String) {
    LIGHT("光影"),
    COLOR("色彩"),
    PORTRAIT("人像"),
    LUT("LUT"),
    CROP("裁剪")
}

@Composable
fun EditorScreen(
    params: EditParams,
    portraitAnalysis: PortraitAnalysisResult?,
    networkEnhanceEnabled: Boolean,
    onParamsChange: (EditParams) -> Unit,
    onToggleNetworkEnhance: (Boolean) -> Unit
) {
    var activeTab by remember { mutableStateOf(EditorTab.PORTRAIT) }
    var showSkinMask by remember { mutableStateOf(false) }
    var splitCompare by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxSize().background(Color(0xFF141414))) {
        // 左侧：OpenGL ES 3.2 暗房实时渲染画布
        Box(Modifier.weight(1f).fillMaxHeight()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    GLSurfaceView(ctx).apply {
                        setEGLContextClientVersion(3)
                        val renderer = DarkroomGlRenderer(ctx)
                        tag = renderer
                        setRenderer(renderer)
                        renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                    }
                },
                update = { view ->
                    val renderer = view.tag as? DarkroomGlRenderer ?: return@AndroidView
                    renderer.editParams = params
                    renderer.portraitAnalysis = portraitAnalysis
                    renderer.showSkinMask = showSkinMask
                    renderer.splitCompare = splitCompare
                    view.requestRender()
                }
            )
            Row(
                Modifier.align(Alignment.TopEnd).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = splitCompare,
                    onClick = { splitCompare = !splitCompare },
                    label = { Text("分屏对比", fontSize = 12.sp) }
                )
            }
        }

        // 右侧：348dp 专业暗房参数抽屉
        Column(
            Modifier
                .width(348.dp)
                .fillMaxHeight()
                .background(Color(0xFF1E1E1E))
        ) {
            TabRow(
                selectedTabIndex = activeTab.ordinal,
                containerColor = Color(0xFF191919),
                contentColor = Color.White
            ) {
                EditorTab.entries.forEach { tab ->
                    Tab(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        text = { Text(tab.title, fontSize = 12.sp) }
                    )
                }
            }

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeTab) {
                    EditorTab.LIGHT -> {
                        DarkroomSlider("曝光 (EV)", params.light.exposureEv, -3f..3f) {
                            onParamsChange(params.copy(light = params.light.copy(exposureEv = it)))
                        }
                        DarkroomSlider("对比度", params.light.contrast, -100f..100f) {
                            onParamsChange(params.copy(light = params.light.copy(contrast = it)))
                        }
                        DarkroomSlider("高光（边缘保持）", params.light.highlights, -100f..100f) {
                            onParamsChange(params.copy(light = params.light.copy(highlights = it)))
                        }
                        DarkroomSlider("阴影（边缘保持）", params.light.shadows, -100f..100f) {
                            onParamsChange(params.copy(light = params.light.copy(shadows = it)))
                        }
                        DarkroomSlider("胶片高光滚落", params.light.filmicShoulder * 100f, 0f..100f) {
                            onParamsChange(params.copy(light = params.light.copy(filmicShoulder = it / 100f)))
                        }
                    }
                    EditorTab.COLOR -> {
                        DarkroomSlider("色温（Bradford LMS）", params.color.tempKelvinShift, -100f..100f) {
                            onParamsChange(params.copy(color = params.color.copy(tempKelvinShift = it)))
                        }
                        DarkroomSlider("色调", params.color.tintShift, -100f..100f) {
                            onParamsChange(params.copy(color = params.color.copy(tintShift = it)))
                        }
                        DarkroomSlider("自然饱和度（肤色保护）", params.color.vibrance, -100f..100f) {
                            onParamsChange(params.copy(color = params.color.copy(vibrance = it)))
                        }
                        DarkroomSlider("胶片色彩密度", params.color.colorDensity, 0f..100f) {
                            onParamsChange(params.copy(color = params.color.copy(colorDensity = it)))
                        }
                    }
                    EditorTab.PORTRAIT -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("云端高精识别增强", color = Color(0xFFD4D4D4), fontSize = 12.sp)
                            Switch(checked = networkEnhanceEnabled, onCheckedChange = onToggleNetworkEnhance)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = showSkinMask,
                                onClick = { showSkinMask = !showSkinMask },
                                label = { Text("精准肤色蒙版预览", fontSize = 11.sp) }
                            )
                        }
                        Text("脸型轮廓塑形 · 液化", color = Color(0xFFFF6B6D), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        DarkroomSlider("瘦脸", params.portrait.faceSlim, 0f..100f) {
                            onParamsChange(params.copy(portrait = params.portrait.copy(faceSlim = it)))
                        }
                        DarkroomSlider("窄脸", params.portrait.faceNarrow, 0f..100f) {
                            onParamsChange(params.copy(portrait = params.portrait.copy(faceNarrow = it)))
                        }
                        DarkroomSlider("颧骨内推", params.portrait.cheekbone, 0f..100f) {
                            onParamsChange(params.copy(portrait = params.portrait.copy(cheekbone = it)))
                        }
                        DarkroomSlider("下颌收紧", params.portrait.jawline, 0f..100f) {
                            onParamsChange(params.copy(portrait = params.portrait.copy(jawline = it)))
                        }
                        DarkroomSlider("去双下巴", params.portrait.doubleChin, 0f..100f) {
                            onParamsChange(params.copy(portrait = params.portrait.copy(doubleChin = it)))
                        }
                        Text("五官精细调整", color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        DarkroomSlider("自然大眼", params.portrait.eyeEnlarge, 0f..100f) {
                            onParamsChange(params.copy(portrait = params.portrait.copy(eyeEnlarge = it)))
                        }
                        DarkroomSlider("瘦鼻 / 缩鼻翼", params.portrait.noseSlim, 0f..100f) {
                            onParamsChange(params.copy(portrait = params.portrait.copy(noseSlim = it)))
                        }
                        DarkroomSlider("嘴角微笑", params.portrait.mouthSmile, 0f..100f) {
                            onParamsChange(params.copy(portrait = params.portrait.copy(mouthSmile = it)))
                        }
                        Text("肤质高低频（仅面部肤色蒙版）", color = Color(0xFFF5B951), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        DarkroomSlider("中性灰磨皮", params.portrait.skinSmooth, 0f..100f) {
                            onParamsChange(params.copy(portrait = params.portrait.copy(skinSmooth = it)))
                        }
                        DarkroomSlider("保留毛孔质感", params.portrait.textureKeep, 0f..100f) {
                            onParamsChange(params.copy(portrait = params.portrait.copy(textureKeep = it)))
                        }
                        DarkroomSlider("面部去油光", params.portrait.shineRemove, 0f..100f) {
                            onParamsChange(params.copy(portrait = params.portrait.copy(shineRemove = it)))
                        }
                    }
                    EditorTab.LUT -> {
                        Text("CST 输入空间对齐", color = Color(0xFFD4D4D4), fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = params.lut.inputSpace == LutInputSpace.PANASONIC_VLOG_VGAMUT,
                                onClick = { onParamsChange(params.copy(lut = params.lut.copy(inputSpace = LutInputSpace.PANASONIC_VLOG_VGAMUT))) },
                                label = { Text("V-Log / V-Gamut", fontSize = 11.sp) }
                            )
                            FilterChip(
                                selected = params.lut.inputSpace == LutInputSpace.REC709,
                                onClick = { onParamsChange(params.copy(lut = params.lut.copy(inputSpace = LutInputSpace.REC709))) },
                                label = { Text("Rec.709", fontSize = 11.sp) }
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("仅应用色彩（保留当前影调）", color = Color(0xFFD4D4D4), fontSize = 12.sp)
                            Switch(
                                checked = params.lut.colorOnlyBlend,
                                onCheckedChange = { onParamsChange(params.copy(lut = params.lut.copy(colorOnlyBlend = it))) }
                            )
                        }
                        DarkroomSlider("3D LUT 强度（四面体插值）", params.lut.strength, 0f..100f) {
                            onParamsChange(params.copy(lut = params.lut.copy(strength = it)))
                        }
                    }
                    EditorTab.CROP -> {
                        DarkroomSlider("水平拉直 (°)", params.crop.straightenDeg, -15f..15f) {
                            onParamsChange(params.copy(crop = params.crop.copy(straightenDeg = it)))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkroomSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color(0xFFD4D4D4), fontSize = 12.sp)
            Text("${"%.1f".format(value)}", color = Color.White, fontSize = 12.sp)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
    }
}
