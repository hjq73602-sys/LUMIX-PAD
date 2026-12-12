package com.lumixpad.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumixpad.core.model.PhotoItem

@Composable
fun LibraryScreen(
    localPhotos: List<PhotoItem>,
    onOpenInEditor: (PhotoItem) -> Unit
) {
    Column(Modifier.fillMaxSize().background(Color(0xFF141414)).padding(16.dp)) {
        Text("本地无损原片库（R+J 自动折叠）", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 210.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(localPhotos, key = { it.id }) { photo ->
                Column(
                    Modifier
                        .background(Color(0xFF1F1F1F), RoundedCornerShape(12.dp))
                        .border(1.dp, Color(0xFF323232), RoundedCornerShape(12.dp))
                        .clickable { onOpenInEditor(photo) }
                        .padding(14.dp)
                ) {
                    Text(photo.rawFileName ?: photo.baseName, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(photo.exif.toSummaryLine(), color = Color(0xFFA3A3A3), fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (photo.isEdited) "已调色 · 点击进入暗房" else "未调色 · 点击进入暗房",
                        color = if (photo.isEdited) Color(0xFFFF6B6D) else Color(0xFF8A8A8A),
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}
