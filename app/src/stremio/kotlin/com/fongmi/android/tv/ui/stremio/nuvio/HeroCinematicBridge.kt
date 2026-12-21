package com.fongmi.android.tv.ui.stremio.nuvio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Rect

/**
 * 首页 Hero 当前状态桥：由 ModernHeroScene / ModernHeroMediaLayer 写入，
 * StremioHomeScreen 读取，用于画报模式「从 Hero 原位放大」的首帧对齐。
 *
 * - [rect]：Hero 背景图在窗口坐标系里的矩形（进入画报时作为放大起点）；
 * - [backdropUrl]：Hero 当前正在显示的背景图（画报首帧复用同一张，避免换图闪烁）；
 * - [heroMediaId]：Hero 当前轮播到的媒体 id（画报第一张固定为它）。
 *
 * 仅首页使用；其它页面不 provide，读到的就是默认值。
 */
class HeroCinematicBridge {
    var rect by mutableStateOf<Rect?>(null)
    var backdropUrl by mutableStateOf<String?>(null)
    var heroMediaId by mutableStateOf<String?>(null)
}

val LocalHeroCinematicBridge = compositionLocalOf { HeroCinematicBridge() }
