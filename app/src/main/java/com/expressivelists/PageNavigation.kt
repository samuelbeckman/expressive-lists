@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.expressivelists

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged

internal data class PageRoute(val page: String, val listId: String? = null) {
    val key get() = "$page/${listId.orEmpty()}"
    val depth get() = if (listId != null) 2 else if (page == "home") 0 else 1
    val hasAdd get() = listId != null || page == "home"
}

internal data class PageSharedScope(val shared: SharedTransitionScope, val visibility: AnimatedVisibilityScope, val activeListId: String? = null)
internal val LocalPageSharedScope = staticCompositionLocalOf<PageSharedScope?> { null }

/** Icon geometry and the title/surface bounds connect the card with its detail identity header. */
@Composable
internal fun Modifier.sharedListPart(id: String, part: String): Modifier {
    val scope = LocalPageSharedScope.current ?: return this
    if (scope.activeListId != id) return this
    return with(scope.shared) {
        if (part == "icon") this@sharedListPart.sharedElement(
            rememberSharedContentState("list/$id/$part"), scope.visibility,
            boundsTransform = { _, _ -> tween(300) },
        ) else this@sharedListPart.sharedBounds(
            rememberSharedContentState("list/$id/$part"), scope.visibility,
            boundsTransform = { _, _ -> tween(300) },
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
        )
    }
}

internal val LocalCardTitleWidths = staticCompositionLocalOf<MutableMap<String, Int>> { error("Card title layout registry missing") }
internal val LocalCaptureCardTitles = staticCompositionLocalOf { false }

/** Capture resting text widths, not intermediate shared-transition or predictive-preview bounds. */
@Composable
internal fun Modifier.cardTitle(id: String, source: Boolean, captureWidth: Boolean = source): Modifier {
    val widths = LocalCardTitleWidths.current
    val capture = captureWidth && source && LocalCaptureCardTitles.current
    val sharedMod = this.sharedListPart(id, "title")
    return if (capture) sharedMod.onSizeChanged { if (it.width > 0) widths[id] = it.width } else sharedMod
}
