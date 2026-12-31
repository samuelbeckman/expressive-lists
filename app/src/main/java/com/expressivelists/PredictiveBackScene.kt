package com.expressivelists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.clearAndSetSemantics

@Composable
internal fun PredictiveBackScene(
    enabled: Boolean,
    holdPreviewOnCommit: Boolean = false,
    onBack: (Boolean) -> Unit,
    onGestureActiveChanged: (Boolean) -> Unit,
    previous: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val card = remember { PredictiveBackCard() }
    PredictiveBackCardHandler(
        card = card,
        enabled = enabled,
        holdPreviewOnCommit = holdPreviewOnCommit,
        onGestureStarted = { onGestureActiveChanged(true) },
        onGestureFinished = { committed ->
            // Keep shared elements suppressed until the snapped destination is placed.
            if (committed) {
                withFrameNanos { }
                withFrameNanos { }
            }
            onGestureActiveChanged(false)
        },
        onBack = onBack,
    )
    Box(Modifier.fillMaxSize().clipToBounds()) {
        if (card.active) Box(card.background(Modifier.fillMaxSize()).clearAndSetSemantics { }) {
            previous()
        }
        Box(card.foreground(Modifier.fillMaxSize())) { content() }
    }
}
