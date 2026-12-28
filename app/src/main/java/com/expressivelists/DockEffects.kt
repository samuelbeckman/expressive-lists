package com.expressivelists

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

@androidx.compose.runtime.Stable
private class ElasticState {
    var active by mutableStateOf(false)
    var rawTouchPosition by mutableStateOf<Offset?>(null)
    var lastTouchPosition: Offset? = null
    var lastRippleOrigin: Offset? = null
    private var dxAnim: Animatable<Float, *>? = null
    private var dyAnim: Animatable<Float, *>? = null
    private var scaleAnim: Animatable<Float, *>? = null
    private var luminousAnim: Animatable<Float, *>? = null
    private var rippleAnim: Animatable<Float, *>? = null
    private var dxJob: Job? = null
    private var dyJob: Job? = null
    private var scaleJob: Job? = null
    private var luminousJob: Job? = null
    private var rippleJob: Job? = null
    private var settleJob: Job? = null

    val dx get() = dxAnim?.value ?: 0f
    val dy get() = dyAnim?.value ?: 0f
    val scale get() = scaleAnim?.value ?: 1f
    val luminousAlpha get() = luminousAnim?.value ?: 0f
    val rippleProgress get() = rippleAnim?.value ?: 1f
    val isPressed get() = rawTouchPosition != null

    private fun ensureAnims() {
        if (dxAnim == null) {
            dxAnim = Animatable(0f)
            dyAnim = Animatable(0f)
            scaleAnim = Animatable(1f)
            luminousAnim = Animatable(0f)
            rippleAnim = Animatable(1f)
        }
    }

    fun press(scope: CoroutineScope, pos: Offset, dxTarget: Float, dyTarget: Float, fresh: Boolean) {
        ensureAnims()
        settleJob?.cancel()
        active = true
        rawTouchPosition = pos
        lastTouchPosition = pos
        if (fresh) {
            lastRippleOrigin = pos
            rippleJob?.cancel()
            rippleJob = scope.launch {
                rippleAnim!!.snapTo(0f)
                rippleAnim!!.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            }
            scaleJob?.cancel()
            scaleJob = scope.launch { scaleAnim!!.animateTo(.95f, tween(90, easing = FastOutSlowInEasing)) }
            luminousJob?.cancel()
            luminousJob = scope.launch { luminousAnim!!.animateTo(1f, tween(120, easing = FastOutSlowInEasing)) }
        }
        dxJob?.cancel()
        dxJob = scope.launch { dxAnim!!.animateTo(dxTarget, spring(stiffness = 550f, dampingRatio = 0.82f)) }
        dyJob?.cancel()
        dyJob = scope.launch { dyAnim!!.animateTo(dyTarget, spring(stiffness = 550f, dampingRatio = 0.82f)) }
    }

    fun release(scope: CoroutineScope, scrollCancelled: Boolean) {
        if (!active) return
        rawTouchPosition = null
        settleJob?.cancel()
        dxJob?.cancel()
        dyJob?.cancel()
        scaleJob?.cancel()
        luminousJob?.cancel()
        val fast = tween<Float>(80)
        val jDx = scope.launch { dxAnim!!.animateTo(0f, if (scrollCancelled) fast else spring(stiffness = 350f, dampingRatio = 0.52f)) }
        val jDy = scope.launch { dyAnim!!.animateTo(0f, if (scrollCancelled) fast else spring(stiffness = 350f, dampingRatio = 0.52f)) }
        val jScale = scope.launch { scaleAnim!!.animateTo(1f, if (scrollCancelled) fast else spring(stiffness = 420f, dampingRatio = 0.62f)) }
        val jLum = scope.launch { luminousAnim!!.animateTo(0f, if (scrollCancelled) fast else tween(260, easing = FastOutSlowInEasing)) }
        dxJob = jDx; dyJob = jDy; scaleJob = jScale; luminousJob = jLum
        val jRip = rippleJob
        settleJob = scope.launch {
            jDx.join(); jDy.join(); jScale.join(); jLum.join(); jRip?.join()
            if (rawTouchPosition == null) active = false
        }
    }
}

/**
 * A restrained glass surface for a white canvas: translucent white, a cool blue inner sheen and a
 * bright edge. The shadow is intentionally soft enough to read as light passing through glass.
 */
@Composable
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(28.dp),
    tint: Color = Color.White.copy(alpha = .88f),
    borderAlpha: Float = .82f,
    accent: Color? = null,
    shadowElevation: Dp = 14.dp,
): Modifier {
    val isDark = tint.luminance() < .5f
    val resolvedAccent = accent ?: MaterialTheme.colorScheme.primary
    val shadow = if (shadowElevation > 0.dp) {
        Modifier.shadow(
            elevation = shadowElevation,
            shape = shape,
            ambientColor = if (isDark) Color.Black.copy(alpha = .50f) else resolvedAccent.copy(alpha = .12f),
            spotColor = if (isDark) Color.Black.copy(alpha = .70f) else resolvedAccent.copy(alpha = .22f),
        )
    } else {
        Modifier
    }
    return this
    .then(shadow)
    .background(
        Brush.linearGradient(
            colors = if (isDark) {
                listOf(
                    tint.copy(alpha = .94f),
                    tint.copy(alpha = .88f),
                    tint.copy(alpha = .84f),
                )
            } else {
                listOf(
                    tint.copy(alpha = .96f),
                    tint.copy(alpha = .88f),
                    tint.copy(alpha = .82f),
                )
            },
            start = Offset(0f, 0f),
            end = Offset(600f, 600f),
        ),
        shape,
    )
    .border(1.25.dp, if (isDark) Color.White.copy(alpha = .14f) else Color.White.copy(alpha = borderAlpha), shape)
}

/** A small theme-coloured drop shadow beneath floating controls. */
@Composable
fun Modifier.blueGlow(
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(32.dp),
    color: Color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
): Modifier = this.shadow(
    elevation = 34.dp,
    shape = shape,
    clip = false,
    ambientColor = color.copy(alpha = .24f),
    spotColor = color.copy(alpha = .40f),
)

/** A subtle elastic press response for interactive UI. */
@Composable
fun Modifier.elasticClickable(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    return this.luminousElasticClickable(
        enabled = enabled,
        shape = CircleShape,
        onClick = onClick,
    )
}

/**
 * An expressive, touch-reactive interaction modifier providing:
 * - Touch-originated radial ripple
 * - Finger-following luminous highlight
 * - One-sided directional elastic deformation
 * - Whole-component physical translation with spring release overshoot
 * - Rounded hardware-layer clipping without forcing an offscreen texture per control
 */
@Composable
fun Modifier.luminousElasticClickable(
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    maxStretchPercent: Float = 0.092f,
    maxTranslateDp: Dp = 2.6.dp,
    luminousRadiusScale: Float = 1.0f,
    onColoredSurface: Boolean = false,
    excludedTopEndSize: Dp = 0.dp,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
): Modifier {
    val state = remember { ElasticState() }
    val scope = rememberCoroutineScope()
    val isDarkTheme = onColoredSurface || MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val primaryColor = MaterialTheme.colorScheme.primary
    val layoutDirection = LocalLayoutDirection.current

    // As in Clock's dock, visual touch tracking is independent of click/scroll ownership.
    // Consumed motion must not leave just the generic pressed scale running.
    var mod = this.pointerInput(enabled, excludedTopEndSize, layoutDirection) {
        if (!enabled) return@pointerInput
        val excluded = excludedTopEndSize.toPx()
        var activePointer: androidx.compose.ui.input.pointer.PointerId? = null
        var ignoreGesture = false
        try {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (activePointer == null) {
                        val down = event.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                        activePointer = down.id
                        // Only the child's initial hit area is excluded. Do not gate the card's
                        // feedback on subsequent consumption by its clickable or scroll parent.
                        ignoreGesture = excluded > 0f && down.position.y in 0f..excluded &&
                            (if (layoutDirection == LayoutDirection.Rtl) down.position.x <= excluded
                             else down.position.x >= size.width - excluded)
                    }
                    val change = event.changes.firstOrNull { it.id == activePointer } ?: continue
                    if (change.pressed && !ignoreGesture) {
                        val pos = change.position
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val dx = if (cx > 0f) ((pos.x - cx) / cx).coerceIn(-1f, 1f) else 0f
                        val dy = if (cy > 0f) ((pos.y - cy) / cy).coerceIn(-1f, 1f) else 0f
                        state.press(scope, pos, dx, dy, fresh = state.rawTouchPosition == null)
                    }
                    if (!change.pressed) {
                        state.release(scope, scrollCancelled = false)
                        // Only a fresh down starts tracking; an already-held second finger
                        // cannot inherit the released pointer's light or stretch.
                        activePointer = null
                        ignoreGesture = false
                    }
                    val final = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == change.id }
                    if (final != null && final.pressed && final.position != final.previousPosition && final.isConsumed) {
                        // Lazy containers own this drag. Do not track/stretch the card again
                        // on every move and leave a spring fighting the scroll animation.
                        ignoreGesture = true
                        state.release(scope, scrollCancelled = true)
                    }
                }
            }
        } finally {
            state.release(scope, scrollCancelled = true)
        }
    }

    mod = mod
        .graphicsLayer {
            clip = true
            this.shape = shape
            compositingStrategy = CompositingStrategy.Auto
            if (state.active) {
                val animatedDx = state.dx
                val animatedDy = state.dy
                val animatedScale = state.scale
                val maxTranslatePx = maxTranslateDp.toPx()
                val stretchX = 1f + maxStretchPercent * abs(animatedDx) - .03f * abs(animatedDy)
                val stretchY = 1f + (maxStretchPercent * 1.06f) * abs(animatedDy) - .03f * abs(animatedDx)
                val pivotX = (0.5f - 0.30f * animatedDx).coerceIn(0.15f, 0.85f)
                val pivotY = (0.5f - 0.30f * animatedDy).coerceIn(0.15f, 0.85f)
                transformOrigin = TransformOrigin(pivotX, pivotY)
                scaleX = animatedScale * stretchX
                scaleY = animatedScale * stretchY
                translationX = animatedDx * maxTranslatePx
                translationY = animatedDy * maxTranslatePx
            }
        }
        .drawWithContent {
            drawContent()
            if (!state.active) return@drawWithContent

            val luminousAlpha = state.luminousAlpha
            val p = state.rippleProgress
            val rippleAlpha = (1f - p) * (if (state.isPressed) 1f else luminousAlpha)
            if (luminousAlpha <= 0.01f && (p >= 1f || rippleAlpha <= 0.01f || state.lastRippleOrigin == null)) {
                return@drawWithContent
            }

            val centerColor = if (isDarkTheme) {
                Color.White.copy(alpha = 0.48f * luminousAlpha)
            } else {
                primaryColor.copy(alpha = 0.28f * luminousAlpha)
            }
            val outerColor = if (isDarkTheme) {
                (if (onColoredSurface) lerp(primaryColor, Color.White, .45f) else Color(0xFF80D8FF)).copy(alpha = 0.22f * luminousAlpha)
            } else {
                primaryColor.copy(alpha = 0.11f * luminousAlpha)
            }
            val w = size.width
            val h = size.height
            val currentTouchCenter = state.rawTouchPosition ?: state.lastTouchPosition ?: Offset(w / 2f, h / 2f)

            if (luminousAlpha > 0.01f) {
                val baseBloomRadius = if (isDarkTheme) {
                    size.maxDimension * 0.75f
                } else {
                    size.minDimension * 1.15f + size.maxDimension * 0.22f
                }
                val bloomRadius = baseBloomRadius * luminousRadiusScale

                val luminousBrush = if (isDarkTheme) {
                    Brush.radialGradient(
                        colors = listOf(centerColor, outerColor, Color.Transparent),
                        center = currentTouchCenter,
                        radius = bloomRadius,
                    )
                } else {
                    Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to centerColor,
                            0.38f to primaryColor.copy(alpha = 0.15f * luminousAlpha),
                            0.72f to outerColor.copy(alpha = 0.04f * luminousAlpha),
                            1.00f to Color.Transparent,
                        ),
                        center = currentTouchCenter,
                        radius = bloomRadius,
                    )
                }
                when (val outline = shape.createOutline(size, layoutDirection, this)) {
                    is Outline.Rounded -> drawRoundRect(brush = luminousBrush, cornerRadius = outline.roundRect.topLeftCornerRadius)
                    is Outline.Generic -> drawPath(path = outline.path, brush = luminousBrush)
                    is Outline.Rectangle -> drawRect(brush = luminousBrush)
                }
            }

            if (p < 1f && rippleAlpha > 0.01f && state.lastRippleOrigin != null) {
                val maxRippleRadius = size.maxDimension * 0.90f
                val minRippleRadius = 12.dp.toPx()
                val currentRippleRadius = minRippleRadius + (maxRippleRadius - minRippleRadius) * p
                val rippleOrigin = Offset(
                    state.lastRippleOrigin!!.x.coerceIn(0f, w),
                    state.lastRippleOrigin!!.y.coerceIn(0f, h),
                )
                val rippleBrush = Brush.radialGradient(
                    colors = listOf(
                        centerColor.copy(alpha = centerColor.alpha * 0.85f * rippleAlpha),
                        outerColor.copy(alpha = outerColor.alpha * 0.45f * rippleAlpha),
                        Color.Transparent,
                    ),
                    center = rippleOrigin,
                    radius = currentRippleRadius,
                )
                when (val outline = shape.createOutline(size, layoutDirection, this)) {
                    is Outline.Rounded -> drawRoundRect(brush = rippleBrush, cornerRadius = outline.roundRect.topLeftCornerRadius)
                    is Outline.Generic -> drawPath(path = outline.path, brush = rippleBrush)
                    is Outline.Rectangle -> drawRect(brush = rippleBrush)
                }
            }
        }

    return if (onClick != null) mod.combinedClickable(
        enabled = enabled, interactionSource = null, indication = null,
        onClick = onClick, onLongClick = onLongClick,
    ) else mod
}

/** Clock-style low-frequency accent light, shaped to the editor instead of an elevation shadow.
 * Nested translucent contours approximate a soft falloff without a blur pass or a clipped layer.
 */
internal fun Modifier.panelGlow(accent: Color, dark: Boolean, corner: Float, progress: () -> Float): Modifier = drawWithCache {
    val spread = 32.dp.toPx()
    val layers = 24
    onDrawBehind {
        val p = progress().coerceIn(0f, 1f)
        val intensity = p * p * (3f - 2f * p)
        for (i in layers downTo 1) {
            val t = i.toFloat() / layers
            val outset = spread * t
            drawRoundRect(
                color = accent.copy(alpha = (if (dark) .15f else .13f) * intensity * 2f * (1f - t) / layers),
                topLeft = Offset(-outset, -outset),
                size = Size(size.width + 2f * outset, size.height + 2f * outset),
                cornerRadius = CornerRadius(corner + outset),
            )
        }
    }
}
