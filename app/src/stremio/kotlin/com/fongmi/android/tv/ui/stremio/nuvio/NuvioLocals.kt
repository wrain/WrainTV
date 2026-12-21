package com.fongmi.android.tv.ui.stremio.nuvio

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp

/** Nuvio 原版在 MainActivity 里定义的全局 CompositionLocal，这里提供精简默认值。 */
val LocalSidebarExpanded = compositionLocalOf { false }
val LocalRootContentInset = compositionLocalOf { 0.dp }
val LocalContentFocusRequester = compositionLocalOf { FocusRequester.Default }

/**
 * 首页焦点锁：弹窗（升级等）打开期间置 true，首页所有异步焦点认领（首卡认领、
 * 续播恢复、切源/画报退出回焦等）都必须跳过，否则 feed 异步加载完成后会把焦点
 * 从弹窗抢回首页卡片。默认 false，不影响非首页场景。
 */
val LocalFocusLocked = compositionLocalOf { false }

/**
 * 请求把焦点交给首页左上角站源 chip。
 * 仅当内容区焦点在最顶部（第一行第一张卡片）时按上移才调用，chip 才会被临时"武装"进入焦点树。
 * 默认空实现：非首页场景或尚未提供时，上移无任何副作用。
 */
val LocalArmSourceChip = compositionLocalOf<() -> Unit> { {} }

object LocaleCache {
    const val UNSET = "__UNSET__"
    @Volatile
    var localeTag: String = UNSET
}
