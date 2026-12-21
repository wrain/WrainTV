package com.fongmi.android.tv.ui.stremio.nuvio.ui.screens.ambient

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** 精简版：WrainTV 不使用环境模式（ambient mode），仅保留签名。 */
class AmbientIdleController {
    val isShowing: Flow<Boolean> = emptyFlow()
    fun onInteraction() {}
    fun dismiss() {}
}

val LocalAmbientIdleController = staticCompositionLocalOf<AmbientIdleController?> { null }

@Composable
fun AmbientDialogEffect(onDismiss: () -> Unit) {
    // no-op
}
