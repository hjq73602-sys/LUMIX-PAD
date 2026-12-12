package com.lumixpad.core.wifi

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class LiveMonitoredShot(
    val objectId: String,
    val title: String,
    val localPreviewPath: String,
    val receivedAtMs: Long
)

sealed interface WifiMonitorState {
    data object Disconnected : WifiMonitorState
    data object Discovering : WifiMonitorState
    data class LiveWatching(
        val cameraIp: String,
        val recentShots: List<LiveMonitoredShot>
    ) : WifiMonitorState
    data class Reconnecting(val reason: String) : WifiMonitorState
}

/**
 * 双模架构之「Wi-Fi 边拍边看实时监看引擎」：
 * - 摄影师在 S5 机身自由按快门拍摄，后台以 1.5s 间隔轮询增量并拉取高清 JPG 预览图至平板大屏
 * - 拍摄结束后切回 USB-C (PC Storage) 模式即可极速无损导入对应的 14-bit .RW2 原片
 */
class WifiLiveMonitorManager(
    private val discovery: LumixWifiDiscovery,
    private val previewCacheDir: File
) {
    private val _state = MutableStateFlow<WifiMonitorState>(WifiMonitorState.Disconnected)
    val state: StateFlow<WifiMonitorState> = _state.asStateFlow()

    private val seenObjectIds = LinkedHashSet<String>()
    private val monitoredShots = ArrayList<LiveMonitoredShot>()
    private var monitorJob: Job? = null

    fun startLiveMonitoring(scope: CoroutineScope) {
        stop()
        monitorJob = scope.launch {
            _state.value = WifiMonitorState.Discovering
            discovery.bindSocketToWifiNetwork()
            val cam = discovery.discoverCamera()
            val client = LumixCamCgiClient(cam.hostIp, cam.upnpPort)

            while (isActive) {
                val alive = client.pingAndKeepAlive()
                if (!alive) {
                    _state.value = WifiMonitorState.Reconnecting("正在重连松下 S5 Wi-Fi (${cam.hostIp})...")
                    delay(2000)
                    continue
                }

                val entries = client.browseRecentShots(startIndex = 0, count = 15)
                var hasNew = false
                for (entry in entries) {
                    if (entry.objectId in seenObjectIds) continue
                    seenObjectIds.add(entry.objectId)
                    val outFile = File(previewCacheDir, "${entry.title}_wifi_preview.jpg")
                    val saved = client.downloadPreview(entry.previewUrl, outFile)
                    if (saved != null) {
                        monitoredShots.add(
                            0,
                            LiveMonitoredShot(
                                objectId = entry.objectId,
                                title = entry.title,
                                localPreviewPath = saved.absolutePath,
                                receivedAtMs = System.currentTimeMillis()
                            )
                        )
                        hasNew = true
                    }
                }
                if (hasNew || _state.value !is WifiMonitorState.LiveWatching) {
                    _state.value = WifiMonitorState.LiveWatching(cam.hostIp, monitoredShots.toList())
                }
                delay(1500)
            }
        }
    }

    fun stop() {
        monitorJob?.cancel()
        monitorJob = null
        _state.value = WifiMonitorState.Disconnected
    }
}
