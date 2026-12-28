@file:Suppress("UNUSED_PARAMETER")

package com.expressivelists

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.CoroutineScope

// The shared screen layout has account hooks only in private builds.
internal class AutomaticSync(
    context: Context, scope: CoroutineScope, local: () -> AppData,
    restore: (AppData) -> Boolean, blocked: () -> Boolean, safeToRestore: () -> Boolean,
) {
    val deferredRestore = false
    fun request() = Unit
}

@Composable internal fun BindAutomaticSync(sync: AutomaticSync, context: Context) = Unit
@Composable internal fun SyncConflictDialog(sync: AutomaticSync, safeToRestore: Boolean) = Unit
@Composable internal fun AccountPanel(sync: AutomaticSync, undoPending: Boolean) = Unit
@Composable internal fun AccountSettingsRow(sync: AutomaticSync) = Unit
@Composable internal fun AccountRowFace(sync: AutomaticSync) = Unit
@Composable internal fun AccountAvatar(sync: AutomaticSync, modifier: Modifier, iconSize: Dp, initialsSize: TextUnit) = Unit

internal class AccountAvatarTarget {
    var form: LayoutCoordinates? = null
    val localBounds: Rect? = null
    fun capture() = Unit
}
internal val LocalAccountAvatarTarget = staticCompositionLocalOf<AccountAvatarTarget?> { null }
internal val LocalHideAccountAvatar = staticCompositionLocalOf { false }
