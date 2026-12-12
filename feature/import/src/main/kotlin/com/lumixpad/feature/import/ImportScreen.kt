package com.lumixpad.feature.cameraimport

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumixpad.core.model.CardSlot
import com.lumixpad.core.model.PhotoItem
import com.lumixpad.core.model.TransferStatus
import com.lumixpad.core.wifi.WifiMonitorState

enum class ConnectionMode(val label: String) {
    USB_LOSSLESS("USB 无损导 RAW"),
    WIFI_LIVE_WATCH("Wi-Fi 边拍边看")
}

@Composable
fun ImportScreen(
    isUsbMounted: Boolean,
    usbStatusMessage: String? = null,
    photos: List<PhotoItem>,
    selectedIds: Set<String>,
    transferStatus: TransferStatus,
    wifiState: WifiMonitorState = WifiMonitorState.Disconnected,
    onRequestPtpConnect: () -> Unit = {},
    onRequestSafMount: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onStartLosslessImport: () -> Unit,
    onStartWifiMonitor: () -> Unit = {},
    onStopWifiMonitor: () -> Unit = {}
) {
    var mode by remember { mutableStateOf(ConnectionMode.USB_LOSSLESS) }

    Column(Modifier.fillMaxSize().background(Color(0xFF141414))) {
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF1A1A1A)).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ConnectionMode.entries.forEach { m ->
                FilterChip(
                    selected = mode == m,
                    onClick = { mode = m },
                    label = { Text(m.label, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
                )
            }
            if (isUsbMounted && mode == ConnectionMode.USB_LOSSLESS) {
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = onRequestPtpConnect) {
                    Text("重新扫描相机", fontSize = 12.sp)
                }
            }
        }

        if (mode == ConnectionMode.WIFI_LIVE_WATCH) {
            WifiLiveWatchPane(
                wifiState = wifiState,
                onStart = onStartWifiMonitor,
                onStop = onStopWifiMonitor
            )
            return@Column
        }

        if (!isUsbMounted) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .background(Color(0xFF1E1E1E), RoundedCornerShape(16.dp))
                        .border(1.dp, Color(0xFF333333), RoundedCornerShape(16.dp))
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("USB-C 极速无损导入（松下 S5）", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "推荐直连方式：插线后在 S5 机身选择「PictBridge(PTP)」，点击下方红钮直连读取，可彻底绕过安卓平板「U盘出现问题」的 exFAT 挂载限制。\n若使用 USB-C 读卡器，请点右侧「读卡器 / 存储卷挂载」。",
                        color = Color(0xFFA3A3A3),
                        fontSize = 13.sp
                    )
                    if (!usbStatusMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text(usbStatusMessage, color = Color(0xFFF5B951), fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = onRequestPtpConnect,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9383A))
                        ) {
                            Text("USB PTP 直连相机（推荐）")
                        }
                        OutlinedButton(onClick = onRequestSafMount) {
                            Text("读卡器 / 存储卷挂载")
                        }
                    }
                }
            }
            return@Column
        }

        var activeSlot by remember { mutableStateOf(CardSlot.SLOT_1) }
        val filtered = remember(photos, activeSlot) { photos.filter { it.slot == activeSlot } }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CardSlot.entries.forEach { slot ->
                val count = photos.count { it.slot == slot }
                FilterChip(
                    selected = activeSlot == slot,
                    onClick = { activeSlot = slot },
                    label = { Text("${slot.label} ($count)", fontSize = 12.sp) }
                )
            }
            if (!usbStatusMessage.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(usbStatusMessage, color = Color(0xFFF5B951), fontSize = 12.sp)
            }
        }

        if (filtered.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "当前卡槽暂无可显示的 .RW2 / .JPG 照片，可切换上方卡槽或点击右上角「重新扫描相机」。",
                    color = Color(0xFF8A8A8A),
                    fontSize = 13.sp
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 190.dp),
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(filtered, key = { it.id }) { item ->
                    val checked = item.id in selectedIds
                    Column(
                        Modifier
                            .background(Color(0xFF222222), RoundedCornerShape(12.dp))
                            .border(1.dp, if (checked) Color(0xFFD9383A) else Color(0xFF333333), RoundedCornerShape(12.dp))
                            .clickable { onToggleSelect(item.id) }
                            .padding(12.dp)
                    ) {
                        Text(item.rawFileName ?: item.jpegFileName ?: item.baseName, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${item.format.badge} · ${"%.1f".format(item.totalSizeBytes / (1024f * 1024f))} MB" + if (item.imported) " · 已导入" else "",
                            color = if (item.imported) Color(0xFF4ADE80) else Color(0xFFA3A3A3),
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().background(Color(0xFF1D1D1D)).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val statusText = when (transferStatus) {
                is TransferStatus.Running -> "导入中 ${transferStatus.currentFileName} (${"%.0f".format(transferStatus.speedMBps)} MB/s)"
                is TransferStatus.Completed -> "已完成 ${transferStatus.importedCount} 张无损校验入库"
                is TransferStatus.PausedDisconnected -> transferStatus.message
                is TransferStatus.Failed -> transferStatus.reason
                else -> "已选 ${selectedIds.size} 张原片"
            }
            Text(statusText, color = Color(0xFFD4D4D4), fontSize = 13.sp)
            Button(
                onClick = onStartLosslessImport,
                enabled = selectedIds.isNotEmpty() && transferStatus !is TransferStatus.Running,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9383A))
            ) {
                Text("无损导入到平板")
            }
        }
    }
}

@Composable
private fun ColumnScope.WifiLiveWatchPane(
    wifiState: WifiMonitorState,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    Column(Modifier.weight(1f).fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Wi-Fi 边拍边看实时监看（cam.cgi + UPnP）", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("平板连入 S5 Wi-Fi 热点后开启监看，每按一次快门自动同步高清预览图。", color = Color(0xFFA3A3A3), fontSize = 12.sp)
            }
            if (wifiState is WifiMonitorState.LiveWatching || wifiState is WifiMonitorState.Discovering) {
                OutlinedButton(onClick = onStop) { Text("停止监看") }
            } else {
                Button(onClick = onStart, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9383A))) {
                    Text("开启实时监看")
                }
            }
        }

        when (wifiState) {
            is WifiMonitorState.Disconnected -> Text("当前未开启监看。请先在平板系统 Wi-Fi 中连接松下 S5 热点。", color = Color(0xFF8A8A8A), fontSize = 13.sp)
            is WifiMonitorState.Discovering -> Text("正在通过 SSDP/UPnP 自动发现松下 S5...", color = Color(0xFFF5B951), fontSize = 13.sp)
            is WifiMonitorState.Reconnecting -> Text(wifiState.reason, color = Color(0xFFFF6B6D), fontSize = 13.sp)
            is WifiMonitorState.LiveWatching -> {
                Text("已连接 S5 (${wifiState.cameraIp}) · 已实时收到 ${wifiState.recentShots.size} 张预览", color = Color(0xFF4ADE80), fontSize = 13.sp)
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 180.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(wifiState.recentShots, key = { it.objectId }) { shot ->
                        Column(
                            Modifier
                                .background(Color(0xFF222222), RoundedCornerShape(12.dp))
                                .border(1.dp, Color(0xFF333333), RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Text(shot.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("已缓存实时预览 · 收工可插 USB 导 RAW", color = Color(0xFF9CA3AF), fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}
