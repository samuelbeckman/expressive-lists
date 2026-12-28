package com.expressivelists

import android.provider.Settings
import android.os.SystemClock
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.delay

internal data class MovingCard<T>(val value: T, val fresh: Boolean = false, val removedAt: Long? = null)

/** Removed snapshots live only long enough to finish Clock's exit, never in saved data. */
@Composable internal fun <T> rememberMovingCards(source: List<T>, key: (T) -> String, retainRemoved: (T) -> Boolean = { true }): List<MovingCard<T>> {
    val resolver = LocalContext.current.contentResolver
    val scale = remember(resolver) { runCatching { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f).coerceAtLeast(0f) }
    var shown by remember { mutableStateOf(source.map { MovingCard(it) }) }
    val known = remember { source.map(key).toMutableSet() }
    LaunchedEffect(source, scale) {
        val current = source.associateBy(key)
        val now = SystemClock.uptimeMillis()
        val updated = shown.map { old -> current[key(old.value)]?.let { old.copy(value = it, removedAt = null) }
            ?: old.copy(removedAt = old.removedAt ?: now) }
        val byKey = updated.associateBy { key(it.value) }
        val active = source.map { value -> byKey[key(value)] ?: MovingCard(value, fresh = known.add(key(value))) }.toMutableList()
        // Retain old slots while leaving surviving cards in authoritative sorted order.
        updated.forEachIndexed { index, item -> if (key(item.value) !in current && scale > 0f && retainRemoved(item.value)) active.add(index.coerceAtMost(active.size), item) }
        shown = active
        while (shown.any { it.removedAt != null }) {
            val deadline = shown.mapNotNull { it.removedAt }.min() + (360 * scale).toLong()
            delay((deadline - SystemClock.uptimeMillis()).coerceAtLeast(1))
            shown = shown.filter { it.removedAt == null || SystemClock.uptimeMillis() - it.removedAt < 360 * scale }
        }
    }
    return shown
}

/** Clock's scale-and-rise entrance and soft exit; footprint stays intact until exit ends. */
@Composable internal fun CardMotion(fresh: Boolean, exiting: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (!fresh && !exiting) {
        Box(modifier) { content() }
        return
    }
    var arrived by rememberSaveable { mutableStateOf(!fresh) }
    LaunchedEffect(Unit) { if (!arrived) { withFrameNanos { }; arrived = true } }
    val targetScale = if (exiting) .90f else if (arrived) 1f else .86f
    val scale by animateFloatAsState(targetScale, spring(dampingRatio = if (exiting) .78f else .62f, stiffness = if (exiting) 500f else 400f), label = "cardScale")
    val alpha by animateFloatAsState(if (!exiting && arrived) 1f else 0f, tween(if (exiting) 260 else 180), label = "cardAlpha")
    val rise by animateFloatAsState(if (arrived) 0f else .1f, spring(dampingRatio = .62f, stiffness = 400f), label = "cardRise")
    val blocked = if (exiting) Modifier.clearAndSetSemantics { }.pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
    } else Modifier
    Box(modifier.then(blocked).graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha; translationY = size.height * rise }) { content() }
}
