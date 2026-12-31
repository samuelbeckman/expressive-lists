@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.expressivelists

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged

internal data class PageRoute(val page: String, val listId: String? = null) {
    val key get() = "$page/${listId.orEmpty()}"
    val depth get() = if (listId != null || page == "cloud-sync") 2 else if (page == "home") 0 else 1
    val parent get() = when {
        listId != null -> PageRoute(page)
        page == "cloud-sync" -> PageRoute("settings")
        else -> PageRoute("home")
    }
    val hasAdd get() = listId != null || page == "home"
}

internal data class PageSharedScope(
    val shared: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
    val activeListId: String? = null,
    val cloudPair: Boolean = false,
    val shareCloudCard: Boolean = false,
)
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

internal fun isCloudNavigation(from: PageRoute, to: PageRoute): Boolean =
    (from.page == "settings" && to.page == "cloud-sync") ||
        (from.page == "cloud-sync" && to.page == "settings")

@Composable
internal fun Modifier.sharedCloudPart(part: String, enabled: Boolean = true): Modifier {
    val page = LocalPageSharedScope.current ?: return this
    if (!enabled || !page.shareCloudCard) return this
    return with(page.shared) {
        this@sharedCloudPart.sharedBounds(
            rememberSharedContentState("cloud-sync/$part"), page.visibility,
            enter = fadeIn(tween(185, delayMillis = 65)),
            exit = fadeOut(tween(185)),
            boundsTransform = { _, _ -> tween(360, easing = FastOutSlowInEasing) },
            resizeMode = if (part == "icon") SharedTransitionScope.ResizeMode.ScaleToBounds()
                else SharedTransitionScope.ResizeMode.RemeasureToBounds,
            zIndexInOverlay = if (part == "icon") 2f else 1f,
        )
    }
}

/** The gradient moves as an opaque element while the two card faces crossfade. */
@Composable
internal fun Modifier.sharedCloudSurface(enabled: Boolean): Modifier {
    val page = LocalPageSharedScope.current ?: return this
    if (!enabled || !page.shareCloudCard) return this
    return with(page.shared) {
        this@sharedCloudSurface.sharedElement(
            rememberSharedContentState("cloud-sync/surface"), page.visibility,
            boundsTransform = { _, _ -> tween(360, easing = FastOutSlowInEasing) },
            zIndexInOverlay = 0f,
        )
    }
}

@Composable
internal fun Modifier.cloudCardContentSize(enabled: Boolean = true): Modifier {
    val page = LocalPageSharedScope.current ?: return this
    return if (enabled && page.shareCloudCard) with(page.shared) { skipToLookaheadSize() } else this
}

internal fun settingsPaneEnter(direction: Int): EnterTransition =
    slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { direction * it / 14 } +
        fadeIn(tween(240))

internal fun settingsPaneExit(direction: Int): ExitTransition =
    slideOutHorizontally(tween(225, easing = FastOutSlowInEasing)) { -direction * it / 20 } +
        fadeOut(tween(175))

@Composable
internal fun Modifier.expandedSettingsPaneSlide(direction: Int): Modifier {
    val page = LocalPageSharedScope.current ?: return this
    return if (page.cloudPair && !page.shareCloudCard) with(page.visibility) {
        this@expandedSettingsPaneSlide.animateEnterExit(
            enter = settingsPaneEnter(direction), exit = settingsPaneExit(-direction),
        )
    } else this
}

@Composable
internal fun Modifier.cloudDetailFade(): Modifier {
    val page = LocalPageSharedScope.current ?: return this
    return if (page.cloudPair && page.shareCloudCard) with(page.visibility) {
        this@cloudDetailFade.animateEnterExit(
            enter = fadeIn(tween(200, delayMillis = 145)), exit = fadeOut(tween(160)),
        )
    } else this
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
