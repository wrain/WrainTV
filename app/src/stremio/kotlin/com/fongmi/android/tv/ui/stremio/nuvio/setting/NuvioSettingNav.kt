package com.fongmi.android.tv.ui.stremio.nuvio.setting

import androidx.fragment.app.FragmentActivity
import com.fongmi.android.tv.ui.stremio.nuvio.NuvioNav

/** 深层设置页共用的侧栏导航，统一委托给 [NuvioNav] 做主菜单清栈切换。 */
object NuvioSettingNav {
    fun handle(activity: FragmentActivity, route: String) = NuvioNav.handle(activity, route)
}
