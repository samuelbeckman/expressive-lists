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
    restore: (AppData) -> Boolean, blocked: () -> Boolean, safeToRestore: () -> Boolean, owner: String? = null,
) {
    val deferredRestore = false
    fun request() = Unit
}

@Composable internal fun rememberSharedLibraryOwner(context: Context): String? = null
@Composable internal fun BindAutomaticSync(sync: AutomaticSync, context: Context) = Unit
@Composable internal fun SyncConflictDialog(sync: AutomaticSync, safeToRestore: Boolean) = Unit
@Composable internal fun AccountPanel(sync: AutomaticSync, undoPending: Boolean) = Unit
@Composable internal fun CloudSyncBillingPanel(sync: AutomaticSync, onBack: () -> Unit, embedded: Boolean, library: AppData) = Unit
@Composable internal fun CloudSyncSettingsCard(sync: AutomaticSync, onClick: () -> Unit, sidebar: Boolean = false, sharedSource: Boolean = true, sidebarSelected: Boolean = false, sidebarSelection: Float = 0f) = Unit
@Composable internal fun AccountSettingsRow(sync: AutomaticSync, expanded: Boolean = false) = Unit
@Composable internal fun AccountRowFace(sync: AutomaticSync) = Unit
@Composable internal fun AccountAvatar(sync: AutomaticSync, modifier: Modifier, iconSize: Dp, initialsSize: TextUnit) = Unit

internal class AccountAvatarTarget {
    var form: LayoutCoordinates? = null
    val localBounds: Rect? = null
    fun capture() = Unit
}
internal val LocalAccountAvatarTarget = staticCompositionLocalOf<AccountAvatarTarget?> { null }
internal val LocalHideAccountAvatar = staticCompositionLocalOf { false }
