package com.fongmi.android.tv.ui.stremio.nuvio

import android.content.Intent
import androidx.fragment.app.FragmentActivity
import com.fongmi.android.tv.App
import com.fongmi.android.tv.api.config.LiveConfig
import com.fongmi.android.tv.ui.activity.NuvioHistoryActivity
import com.fongmi.android.tv.ui.activity.NuvioKeepActivity
import com.fongmi.android.tv.ui.activity.NuvioLiveActivity
import com.fongmi.android.tv.ui.activity.NuvioSearchActivity
import com.fongmi.android.tv.ui.activity.NuvioSettingActivity
import com.fongmi.android.tv.ui.activity.NuvioVodActivity
import com.fongmi.android.tv.ui.activity.StremioHomeActivity
import com.fongmi.android.tv.ui.dialog.LocalConnectDialog

/**
 * 侧栏主菜单的统一导航。
 *
 * 规则：只在主菜单之间横向切换时清栈——先结束首页之外的所有页面
 * （含当前页与所有层级页残留），只保留栈底常驻的首页，再启动目标页。
 * 这样任意时刻任务栈最多是 [首页, 当前顶级页]，从顶级页按返回键
 * finish() 即自然回到首页。层级页（播放/二级设置/搜索结果等）自身的
 * 进入与返回不经过这里，保持原逻辑不变。
 *
 * 连接项只是弹窗，不涉及页面切换，不清栈。
 */
object NuvioNav {

    fun handle(activity: FragmentActivity, route: String) {
        when (route) {
            "连接" -> LocalConnectDialog.show(activity, "push")
            "首页" -> switch(activity, StremioHomeActivity::class.java, home = true)
            "点播" -> switch(activity, NuvioVodActivity::class.java)
            "直播" -> switch(activity, NuvioLiveActivity::class.java) { putExtra("empty", LiveConfig.isEmpty()) }
            "搜索" -> switch(activity, NuvioSearchActivity::class.java)
            "收藏" -> switch(activity, NuvioKeepActivity::class.java)
            "历史" -> switch(activity, NuvioHistoryActivity::class.java)
            "设置" -> switch(activity, NuvioSettingActivity::class.java)
        }
    }

    private fun switch(
        activity: FragmentActivity,
        target: Class<*>,
        home: Boolean = false,
        extras: (Intent.() -> Unit)? = null
    ) {
        // 当前已在目标页：不重复启动，也不清栈。
        if (target.isInstance(activity)) return
        val intent = Intent(activity, target).apply { extras?.invoke(this) }
        if (home) {
            // 回首页时复用栈底已有实例（CLEAR_TOP 清掉其上残留），避免重复压栈。
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        // 先启动目标页：它尚未走 onCreate，不在 App 的存活列表里，不会被下一步误清。
        activity.startActivity(intent)
        // 再结束首页之外的所有 Activity（当前页 + 层级页残留），只留栈底首页常驻。
        App.finishExcept(StremioHomeActivity::class.java)
    }
}
