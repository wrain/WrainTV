package com.fongmi.android.tv.ui.stremio.nuvio.components

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon

/**
 * 卡片删除态覆盖层：半透明暗背景 + 垂直水平居中的垃圾桶图标。
 * 收藏页、历史页、首页继续观看共用，保证删除态视觉一致。
 */
@Composable
fun DeleteOverlay(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Delete,
            contentDescription = NuvioStrings.get(R.string.delete),
            tint = Color.White,
            modifier = Modifier.size(40.dp)
        )
    }
}
