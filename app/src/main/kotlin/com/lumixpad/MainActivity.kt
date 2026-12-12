package com.lumixpad

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import com.lumixpad.core.model.CardSlot
import com.lumixpad.core.model.EditParams
import com.lumixpad.core.model.PhotoItem
import com.lumixpad.core.model.TransferStatus
import com.lumixpad.core.usb.ChunkedTransferManager
import com.lumixpad.core.usb.MtpCameraManager
import com.lumixpad.core.usb.SafCameraScanner
import com.lumixpad.core.wifi.LumixWifiDiscovery
import com.lumixpad.core.wifi.WifiLiveMonitorManager
import com.lumixpad.feature.cameraimport.ImportScreen
import com.lumixpad.feature.editor.EditorScreen
import com.lumixpad.feature.library.LibraryScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.io.File

private enum class MainDestination(val label: String) {
    IMPORT("相机导入"),
    LIBRARY("原片库"),
    EDITOR("暗房精修")
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    companion object {
        private const val ACTION_USB_PERMISSION = "com.lumixpad.s5.USB_PERMISSION"
    }

    private var onSafTreePicked: ((Uri) -> Unit)? = null
    private var onUsbPermissionGranted: ((UsbDevice) -> Unit)? = null
    private var activePtpDevice: UsbDevice? = null

    private val rawLibraryDir by lazy { File(filesDir, "lumix_raw_library") }
    private val scanner by lazy { SafCameraScanner(applicationContext) }
    private val mtpManager by lazy { MtpCameraManager(applicationContext) }
    private val transferManager by lazy {
        ChunkedTransferManager(
            contentResolver = contentResolver,
            sandboxRootDir = rawLibraryDir
        )
    }
    private val wifiMonitor by lazy {
        WifiLiveMonitorManager(
            discovery = LumixWifiDiscovery(applicationContext),
            previewCacheDir = File(cacheDir, "wifi_live_previews")
        )
    }

    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION_USB_PERMISSION) return
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            @Suppress("DEPRECATION")
            val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
            if (granted && device != null) {
                onUsbPermissionGranted?.invoke(device)
            }
        }
    }

    private val safLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onSafTreePicked?.invoke(uri)
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(usbPermissionReceiver) }
        wifiMonitor.stop()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(
            this,
            usbPermissionReceiver,
            IntentFilter(ACTION_USB_PERMISSION),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        setContent {
            LumixDarkroomTheme {
                val scope = rememberCoroutineScope()
                var destination by remember { mutableStateOf(MainDestination.IMPORT) }
                var isUsbMounted by remember { mutableStateOf(false) }
                var usbStatusMessage by remember { mutableStateOf<String?>(null) }
                var cameraPhotos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
                var localPhotos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
                var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
                var transferStatus by remember { mutableStateOf<TransferStatus>(TransferStatus.Idle) }
                var editParams by remember { mutableStateOf(EditParams()) }
                var networkEnhanceEnabled by remember { mutableStateOf(false) }
                val wifiState by wifiMonitor.state.collectAsState()

                fun scanViaPtp(device: UsbDevice) {
                    activePtpDevice = device
                    usbStatusMessage = "正在通过 USB PTP 扫描松下 S5 照片..."
                    scope.launch {
                        val importedKeys = localPhotos.map { it.dedupKey }.toSet()
                        val res = mtpManager.scanCameraPhotos(device, importedKeys)
                        res.onSuccess { scanned ->
                            isUsbMounted = true
                            cameraPhotos = scanned
                            selectedIds = scanned.filterNot { it.imported }.map { it.id }.toSet()
                            usbStatusMessage = if (scanned.isEmpty()) {
                                "已连上 S5，但未发现 .RW2/.JPG 照片"
                            } else {
                                "PTP 已连接 · 共发现 ${scanned.size} 张照片"
                            }
                        }.onFailure { err ->
                            usbStatusMessage = err.message ?: "PTP 扫描失败"
                        }
                    }
                }

                Row(Modifier.fillMaxSize().background(Color(0xFF141414))) {
                    NavigationRail(containerColor = Color(0xFF1A1A1A)) {
                        NavigationRailItem(
                            selected = destination == MainDestination.IMPORT,
                            onClick = { destination = MainDestination.IMPORT },
                            icon = { Icon(Icons.Outlined.Usb, contentDescription = null) },
                            label = { Text(MainDestination.IMPORT.label) }
                        )
                        NavigationRailItem(
                            selected = destination == MainDestination.LIBRARY,
                            onClick = { destination = MainDestination.LIBRARY },
                            icon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                            label = { Text(MainDestination.LIBRARY.label) }
                        )
                        NavigationRailItem(
                            selected = destination == MainDestination.EDITOR,
                            onClick = { destination = MainDestination.EDITOR },
                            icon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                            label = { Text(MainDestination.EDITOR.label) }
                        )
                    }

                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        when (destination) {
                            MainDestination.IMPORT -> ImportScreen(
                                isUsbMounted = isUsbMounted,
                                usbStatusMessage = usbStatusMessage,
                                photos = cameraPhotos,
                                selectedIds = selectedIds,
                                transferStatus = transferStatus,
                                wifiState = wifiState,
                                onRequestPtpConnect = {
                                    val device = mtpManager.findConnectedCamera()
                                    if (device == null) {
                                        usbStatusMessage = "未检测到 USB 相机：请插稳数据线并在 S5 机身选择「PictBridge(PTP)」"
                                    } else if (mtpManager.hasPermission(device)) {
                                        scanViaPtp(device)
                                    } else {
                                        usbStatusMessage = "请在系统弹窗中点击「允许」授予 USB 访问权限..."
                                        onUsbPermissionGranted = { grantedDev -> scanViaPtp(grantedDev) }
                                        val usbMgr = getSystemService(Context.USB_SERVICE) as UsbManager
                                        val permIntent = Intent(ACTION_USB_PERMISSION).setPackage(packageName)
                                        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            PendingIntent.FLAG_MUTABLE
                                        } else {
                                            0
                                        }
                                        val pi = PendingIntent.getBroadcast(this@MainActivity, 0, permIntent, flags)
                                        usbMgr.requestPermission(device, pi)
                                    }
                                },
                                onRequestSafMount = {
                                    onSafTreePicked = { treeUri ->
                                        activePtpDevice = null
                                        isUsbMounted = true
                                        usbStatusMessage = "正在扫描存储卷..."
                                        scope.launch {
                                            val importedKeys = localPhotos.map { it.dedupKey }.toSet()
                                            val scanned = scanner.scanSlot(treeUri, CardSlot.SLOT_1, importedKeys)
                                            cameraPhotos = scanned
                                            selectedIds = scanned.filterNot { it.imported }.map { it.id }.toSet()
                                            usbStatusMessage = "存储卷已挂载 · 发现 ${scanned.size} 张照片"
                                        }
                                    }
                                    safLauncher.launch(null)
                                },
                                onToggleSelect = { id ->
                                    selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                                },
                                onStartLosslessImport = {
                                    val toImport = cameraPhotos.filter { it.id in selectedIds }
                                    if (toImport.isNotEmpty()) {
                                        val isPtpBatch = toImport.any {
                                            it.rawUriString?.startsWith(MtpCameraManager.MTP_URI_PREFIX) == true ||
                                                it.jpegUriString?.startsWith(MtpCameraManager.MTP_URI_PREFIX) == true
                                        }
                                        val ptpDev = activePtpDevice
                                        scope.launch {
                                            val flow = if (isPtpBatch && ptpDev != null) {
                                                mtpManager.importBatch(ptpDev, toImport, rawLibraryDir) { item, savedRaw, savedJpg ->
                                                    val importedItem = item.copy(
                                                        localRawPath = savedRaw?.absolutePath,
                                                        localJpegPath = savedJpg?.absolutePath,
                                                        imported = true
                                                    )
                                                    localPhotos = (listOf(importedItem) + localPhotos).distinctBy { it.dedupKey }
                                                    cameraPhotos = cameraPhotos.map {
                                                        if (it.id == item.id) importedItem else it
                                                    }
                                                }
                                            } else {
                                                transferManager.importBatch(toImport) { item, savedRaw, savedJpg ->
                                                    val importedItem = item.copy(
                                                        localRawPath = savedRaw?.absolutePath,
                                                        localJpegPath = savedJpg?.absolutePath,
                                                        imported = true
                                                    )
                                                    localPhotos = (listOf(importedItem) + localPhotos).distinctBy { it.dedupKey }
                                                    cameraPhotos = cameraPhotos.map {
                                                        if (it.id == item.id) importedItem else it
                                                    }
                                                }
                                            }
                                            flow.collect { status -> transferStatus = status }
                                        }
                                    }
                                },
                                onStartWifiMonitor = { wifiMonitor.startLiveMonitoring(scope) },
                                onStopWifiMonitor = { wifiMonitor.stop() }
                            )
                            MainDestination.LIBRARY -> LibraryScreen(
                                localPhotos = localPhotos,
                                onOpenInEditor = { destination = MainDestination.EDITOR }
                            )
                            MainDestination.EDITOR -> EditorScreen(
                                params = editParams,
                                portraitAnalysis = null,
                                networkEnhanceEnabled = networkEnhanceEnabled,
                                onParamsChange = { editParams = it },
                                onToggleNetworkEnhance = { networkEnhanceEnabled = it }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LumixDarkroomTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Color(0xFFD9383A),
        background = Color(0xFF141414),
        surface = Color(0xFF1E1E1E),
        onPrimary = Color.White,
        onBackground = Color(0xFFE8E8E8),
        onSurface = Color(0xFFE8E8E8)
    )
    MaterialTheme(colorScheme = colors, content = content)
}
