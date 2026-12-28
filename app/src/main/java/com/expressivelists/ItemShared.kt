package com.expressivelists

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.*
import androidx.compose.ui.semantics.clearAndSetSemantics

/** Source bounds remain measured while their row is hidden. Target bounds are local to the
 * editor, so moving the editor surface cannot feed back into the shared-element destination. */
internal class ItemSharedRegistry {
    val sources = mutableStateMapOf<String, Rect>()
    val targets = mutableStateMapOf<String, Rect>()
    val targetCoordinates = mutableMapOf<String, LayoutCoordinates>()
    var form: LayoutCoordinates? = null
    fun captureTargets() {
        val root = form?.takeIf { it.isAttached } ?: return
        targetCoordinates.forEach { (key, coordinates) ->
            if (coordinates.isAttached) targets[key] = root.localBoundingBoxOf(coordinates, clipBounds = false)
        }
    }
}
internal val LocalItemShared = staticCompositionLocalOf { ItemSharedRegistry() }
internal data class ItemSharedTarget(val id: String, val hidden: Boolean)
internal val LocalItemSharedTarget = staticCompositionLocalOf<ItemSharedTarget?> { null }

@Composable
internal fun Modifier.itemSharedPart(id: String, part: String, target: Boolean = false): Modifier {
    val registry = LocalItemShared.current
    val destination = LocalItemSharedTarget.current
    val hidden = target && destination?.id == id && destination.hidden
    val key = "$id/$part"
    return this.onGloballyPositioned {
        if (target) { registry.targetCoordinates[key] = it; registry.captureTargets() }
        else registry.sources[key] = it.boundsInRoot()
    }.graphicsLayer { alpha = if (hidden) 0f else 1f }
        .then(if (hidden) Modifier.clearAndSetSemantics { } else Modifier)
}
