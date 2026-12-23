package com.fongmi.android.tv.ui.stremio.nuvio.components

import com.fongmi.android.tv.R
import com.fongmi.android.tv.ui.stremio.NuvioStrings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.fongmi.android.tv.ui.stremio.NavOrderPrefs

/**
 * 全站共用的侧栏菜单项定义（默认顺序）。
 * 首页与点播页共用同一份定义，配合 [ModernSidebar] 得到完全一致的收起/展开外观与焦点规则。
 */
/** route 是稳定业务 key（与界面语言无关，且与 NavOrderPrefs 持久化值一致）；label 才随语言变化。 */
fun appNavItems(): List<SidebarItem> = listOf(
    SidebarItem("首页", NuvioStrings.get(R.string.ui_nav_home), Icons.Default.Home),
    SidebarItem("点播", NuvioStrings.get(R.string.nav_vod), Icons.Default.Explore),
    SidebarItem("直播", NuvioStrings.get(R.string.nav_live), Icons.Default.LiveTv),
    SidebarItem("搜索", NuvioStrings.get(R.string.ui_nav_search), Icons.Default.Search),
    SidebarItem("收藏", NuvioStrings.get(R.string.nav_keep), Icons.Default.Bookmark),
    SidebarItem("历史", NuvioStrings.get(R.string.nav_history), Icons.Default.History),
    SidebarItem("连接", NuvioStrings.get(R.string.nav_connect), Icons.Default.Link),
    SidebarItem("设置", NuvioStrings.get(R.string.nav_setting), Icons.Default.Settings)
)

/** 按用户排序偏好返回侧栏菜单项；首页恒定第一。UI 层调用此函数而非直接使用 [appNavItems]。 */
@Composable
fun rememberAppNavItems(): List<SidebarItem> {
    NavOrderPrefs.init(LocalContext.current)
    val orderKey = NavOrderPrefs.orderState.value
    val hiddenKey = NavOrderPrefs.hiddenState.value
    return androidx.compose.runtime.remember(orderKey, hiddenKey) {
        val byRoute = appNavItems().associateBy { it.route }
        val hidden = hiddenKey.split(",").filter { it.isNotEmpty() }.toSet()
        orderKey.split(",").filter { it.isNotEmpty() }.filterNot { it in hidden }.mapNotNull { byRoute[it] }
    }
}
