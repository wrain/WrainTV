package com.fongmi.android.tv.ui.stremio

import android.content.Context
import android.content.SharedPreferences

/** 更新偏好：自动检查更新开关，由设置页维护、首页读取后决定是否开机静默检查。 */
object UpdatePrefs {

    private const val NAME = "wrain_update"
    private const val KEY_AUTO_CHECK = "auto_check"

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
    }

    /** 默认开启：开机自动检查更新。 */
    fun isAutoCheck(): Boolean = prefs?.getBoolean(KEY_AUTO_CHECK, true) ?: true

    fun setAutoCheck(enabled: Boolean) {
        prefs?.edit()?.putBoolean(KEY_AUTO_CHECK, enabled)?.apply()
    }
}
