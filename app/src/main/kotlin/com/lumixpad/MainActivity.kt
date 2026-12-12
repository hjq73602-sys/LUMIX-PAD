package com.lumixpad

import android.content.Intent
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
import com.lumixpad.core.model.EditParams
import com.lumixpad.core.model.PhotoItem
import com.lumixpad.core.model.TransferStatus
import com.lumixpad.feature.editor.EditorScreen
import com.lumixpad.feature.cameraimport.ImportScreen
import com.lumixpad.feature.library.LibraryScreen
import dagger.hilt.android.AndroidEntryPoint

private enum class MainDestination(val label: String) {
    IMPORT("相机导入"),
    LIBRARY("原片库"),
    EDITOR("暗房精修")
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var onSafTreePicked: ((android.net.Uri) -> Unit)? = null

    private val safLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            onSafTreePicked?.invoke(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LumixDarkroomTheme {
                var destination by remember { mutableStateOf(MainDestination.IMPORT) }
                var isUsbMounted by remember { mutableStateOf(false) }
                var cameraPhotos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
                var localPhotos by remember { mutableStateOf<List<PhotoItem>>(emptyList()) }
                var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
                var editParams by remember { mutableStateOf(EditParams()) }
                var networkEnhanceEnabled by remember { mutableStateOf(false) }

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
                                photos = cameraPhotos,
                                selectedIds = selectedIds,
                                transferStatus = TransferStatus.Idle,
                                onRequestSafMount = {
                                    onSafTreePicked = { _ -> isUsbMounted = true }
                                    safLauncher.launch(null)
                                },
                                onToggleSelect = { id ->
                                    selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                                },
                                onStartLosslessImport = { /* 委托 ChunkedTransferManager + ForegroundService */ }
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
