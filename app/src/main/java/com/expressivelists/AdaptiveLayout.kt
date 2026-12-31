package com.expressivelists

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Width is the window's usable content width after horizontal insets and app gutters. */
internal data class AdaptiveLayout(val width: Float, val fontScale: Float) {
    private val extraTextRoom = (fontScale - 1f).coerceAtLeast(0f)
    val overviewColumns get() = if (width >= 584f + extraTextRoom * 180f) 2 else 1
    private val sidebarMinimum get() = 222f + extraTextRoom * 92f
    private val detailMinimum get() = 360f + extraTextRoom * 144f
    val split get() = width >= sidebarMinimum + detailMinimum + PaneGap
    val sidebar get() = ((width - PaneGap) * .35f).coerceIn(
        sidebarMinimum, (width - PaneGap - detailMinimum).coerceAtLeast(sidebarMinimum),
    )
    val settings get() = width >= 610f + extraTextRoom * 224f
    val syncManagementColumns get() = if (width >= 586f + extraTextRoom * 290f) 2 else 1

    companion object {
        const val PaneGap = 25f
    }
}

@Composable
internal fun AdaptiveListLayout(
    layout: AdaptiveLayout,
    browser: @Composable () -> Unit,
    detail: @Composable () -> Unit,
) {
    // The detail composition (including edit/search input and lazy list state) moves between
    // containers instead of getting disposed when the window crosses the pane breakpoint.
    val movableDetail = remember { movableContentOf<@Composable () -> Unit> { content -> content() } }
    if (layout.split) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(layout.sidebar.dp).fillMaxHeight()) { browser() }
            VerticalDivider(Modifier.padding(horizontal = 12.dp).fillMaxHeight())
            Column(
                Modifier.weight(1f).fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(24.dp))
                    .padding(horizontal = 14.dp),
            ) { movableDetail(detail) }
        }
    } else {
        movableDetail(detail)
    }
}
