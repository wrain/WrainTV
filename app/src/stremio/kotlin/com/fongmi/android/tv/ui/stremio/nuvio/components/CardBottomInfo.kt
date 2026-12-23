package com.fongmi.android.tv.ui.stremio.nuvio.components

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale

/**
 * 拼出节目卡片底部信息文本：订阅源备注（「更新至第N集」「全N集」…）+ 订阅源评分。
 * 两者都无则返回 null——调用方据此决定是否显示整块阴影，避免空卡片上出现无意义黑条。
 */
fun buildCardInfoText(remark: String?, rating: Float?): String? {
    val parts = buildList {
        remark?.trim()?.takeIf { it.isNotBlank() }?.let { add(it) }
        rating?.takeIf { it > 0f }?.let { add(String.format(Locale.US, "%.1f", it) + NuvioStrings.get(R.string.common_score)) }
    }
    return parts.joinToString(" · ").takeIf { it.isNotBlank() }
}

/**
 * 节目卡片底部信息：透明渐变阴影垫底 + 一行文字（更新至XX集 · 评分）。
 * 与继续观看卡片同一套「图片底部渐变阴影上叠文字」的观感。
 * 用法：放在卡片 Box 内，modifier 传 Modifier.align(Alignment.BottomStart).fillMaxWidth()。
 */
@Composable
fun CardBottomInfo(
    remark: String?,
    rating: Float?,
    modifier: Modifier = Modifier
) {
    val text = buildCardInfoText(remark, rating) ?: return
    Box(modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(48.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                    )
                )
        )
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, bottom = 6.dp)
        )
    }
}
