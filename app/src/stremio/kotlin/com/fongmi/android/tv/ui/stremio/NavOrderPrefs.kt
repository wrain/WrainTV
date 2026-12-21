package com.fongmi.android.tv.ui.stremio

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf

/**
 * 侧栏菜单排序 + 显示隐藏偏好。首页固定第一位（加锁不可移动），其余可排序。
 * 顺序以 route 串持久化；Compose 侧读取 orderState.value / hiddenState.value 即可随变化重组。
 */
object NavOrderPrefs {

    private const val NAME = "wrain_nav_order"
    private const val KEY_ORDER = "order"
    private const val KEY_HIDDEN = "hidden"
    private const val LOCKED_FIRST = "首页"
    // 首页与设置不可隐藏：设置是进入本管理页的保底入口，隐藏后无法恢复。
    private val ALWAYS_VISIBLE = setOf("首页", "设置")
    // 默认隐藏历史：用户可在「菜单排序」里手动显示，之后按用户配置保留。
    private const val DEFAULT_HIDDEN = "历史"

    val DEFAULT_ORDER = listOf("首页", "点播", "直播", "搜索", "收藏", "历史", "连接", "设置")

    private var prefs: SharedPreferences? = null

    // 初值即默认；init 时从磁盘覆盖。Composable 读 .value 触发重组。
    val orderState = mutableStateOf(DEFAULT_ORDER.joinToString(","))
    val hiddenState = mutableStateOf(DEFAULT_HIDDEN)

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        orderState.value = normalize(prefs?.getString(KEY_ORDER, "").orEmpty())
        // 用 null 默认值区分「从未保存过」与「用户主动清空」：前者套用默认隐藏，后者尊重用户选择。
        val savedHidden = prefs?.getString(KEY_HIDDEN, null)
        hiddenState.value = normalizeHidden(savedHidden ?: DEFAULT_HIDDEN)
    }

    /** 当前顺序（route 列表），首页恒在首位。 */
    fun order(): List<String> = orderState.value.split(",").filter { it.isNotEmpty() }

    /** 当前隐藏的 route 集合。 */
    fun hidden(): Set<String> = hiddenState.value.split(",").filter { it.isNotEmpty() }.toSet()

    fun isLocked(route: String): Boolean = route == LOCKED_FIRST

    /** 是否不可隐藏（首页、设置保底常驻）。 */
    fun isAlwaysVisible(route: String): Boolean = route in ALWAYS_VISIBLE

    fun isHidden(route: String): Boolean = route in hidden()

    /** 保存顺序：归一化（首页固定第一、补缺去重）后写磁盘并更新状态。 */
    fun save(order: List<String>) {
        val normalized = normalize(order.joinToString(","))
        orderState.value = normalized
        prefs?.edit()?.putString(KEY_ORDER, normalized)?.apply()
    }

    /** 切换某项显示/隐藏；保底项不可隐藏。 */
    fun toggleHidden(route: String) {
        if (isAlwaysVisible(route)) return
        val current = hidden().toMutableSet()
        if (!current.add(route)) current.remove(route)
        val normalized = normalizeHidden(current.joinToString(","))
        hiddenState.value = normalized
        prefs?.edit()?.putString(KEY_HIDDEN, normalized)?.apply()
    }

    fun reset() {
        save(DEFAULT_ORDER)
        val default = normalizeHidden(DEFAULT_HIDDEN)
        hiddenState.value = default
        prefs?.edit()?.putString(KEY_HIDDEN, default)?.apply()
    }

    /** 交换相邻两项；首页不可动，也不接受目标落到首页位。 */
    fun move(index: Int, delta: Int): List<String> {
        val current = order().toMutableList()
        val target = index + delta
        if (target < 0 || target >= current.size) return current
        if (isLocked(current[index]) || isLocked(current[target])) return current
        val tmp = current[index]
        current[index] = current[target]
        current[target] = tmp
        save(current)
        return current
    }

    /** 归一化：首页固定第一；其余按给定顺序去重，补齐缺失项、剔除未知项。 */
    private fun normalize(raw: String): String {
        val parts = raw.split(",").filter { it.isNotEmpty() }.filter { it in DEFAULT_ORDER }
        val rest = parts.filterNot { it == LOCKED_FIRST }.distinct()
        val missing = DEFAULT_ORDER.filterNot { it == LOCKED_FIRST || it in rest }
        return (listOf(LOCKED_FIRST) + rest + missing).joinToString(",")
    }

    /** 归一化隐藏集合：剔除未知项与保底项。 */
    private fun normalizeHidden(raw: String): String =
        raw.split(",").filter { it in DEFAULT_ORDER }.filterNot { it in ALWAYS_VISIBLE }.distinct().joinToString(",")
}
