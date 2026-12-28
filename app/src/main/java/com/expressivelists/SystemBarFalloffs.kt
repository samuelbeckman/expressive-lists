package com.expressivelists

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** System edges use a compact continuous Gaussian falloff tucked behind the system bars. */
@Composable
internal fun Modifier.systemBarFalloffs(background: Color): Modifier {
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.getTop(density)
    val bottom = WindowInsets.navigationBars.getBottom(density)
    return progressiveFalloffs(
        background = background,
        topBand = if (top > 0) with(density) { top.toDp() } + 8.dp else 0.dp,
        bottomBand = if (bottom > 0) with(density) { bottom.toDp() } + 12.dp else 0.dp,
    )
}

@Composable
internal fun Modifier.cardScrollFalloff(background: Color, scrolled: Boolean, bandHeight: Dp = 32.dp, rampInset: Dp = 0.dp): Modifier {
    val amountState = animateFloatAsState(if (scrolled) 1f else 0f, tween(160), label = "cardScrollFalloff")
    return progressiveFalloffs(background, topBand = bandHeight, amountState = amountState, topRampInset = rampInset, softenTopBoundary = true)
}

/** Record interactive content once; each compact edge band samples that same sharp recording. */
@Composable
private fun Modifier.progressiveFalloffs(
    background: Color,
    topBand: Dp = 0.dp,
    bottomBand: Dp = 0.dp,
    amountState: State<Float>? = null,
    topRampInset: Dp = 0.dp,
    softenTopBoundary: Boolean = false,
): Modifier {
    if (topBand <= 0.dp && bottomBand <= 0.dp) return this
    val density = LocalDensity.current
    val top = with(density) { topBand.toPx() }
    val bottom = with(density) { bottomBand.toPx() }
    val rampInset = with(density) { topRampInset.toPx() }
    val radius = with(density) { 14.dp.toPx() }
    val sharp = rememberGraphicsLayer()
    val topLayer = if (topBand > 0.dp) rememberGraphicsLayer() else null
    val bottomLayer = if (bottomBand > 0.dp) rememberGraphicsLayer() else null
    val topBlur = remember(radius, topLayer, rampInset, softenTopBoundary) {
        topLayer?.let { ProgressiveBlurBand(it, radius, atTop = true, rampInset = rampInset, softenBoundary = softenTopBoundary) }
    }
    val bottomBlur = remember(radius, bottomLayer) {
        bottomLayer?.let { ProgressiveBlurBand(it, radius, atTop = false) }
    }
    return drawWithContent {
        val amount = amountState?.value ?: 1f
        val supported = (topBlur?.supported == true) || (bottomBlur?.supported == true)
        if (amount <= 0.001f || !supported) { drawContent(); return@drawWithContent }
        val topHeight = if (topBlur != null) top.coerceIn(0f, size.height).roundToInt().toFloat() else 0f
        val bottomHeight = if (bottomBlur != null) bottom.coerceIn(0f, size.height - topHeight).roundToInt().toFloat() else 0f
        if (topHeight <= 0f && bottomHeight <= 0f) { drawContent(); return@drawWithContent }
        sharp.record { this@drawWithContent.drawContent() }
        drawLayer(sharp)
        if (topHeight > 0f && topBlur != null) with(topBlur) { drawBand(sharp, background, start = 0f, height = topHeight, amount = amount) }
        if (bottomHeight > 0f && bottomBlur != null) with(bottomBlur) { drawBand(sharp, background, start = size.height - bottomHeight, height = bottomHeight, amount = amount) }
    }
}

/** Sample beyond the visible band so entering card edges are blurred from real neighbours,
 * not a clamped copy of the boundary row. Clip only the final composite, never the source. */
private class ProgressiveBlurBand(private val layer: GraphicsLayer, private val radius: Float, private val atTop: Boolean, private val rampInset: Float = 0f, private val softenBoundary: Boolean = false) {
    private val shaders = if (Build.VERSION.SDK_INT >= 33) runCatching {
        val source = """
            uniform shader content;
            uniform float band;
            uniform float bandOrigin;
            uniform float boundaryFade;
            uniform half4 background;
            uniform float rampInset;
            uniform float radius;
            uniform float atTop;
            uniform float bufW;
            uniform float bufH;
            half4 main(float2 p) {
                float ramp = max(1.0, band - rampInset);
                float t = clamp(atTop > 0.5 ? (band - (p.y - bandOrigin)) / ramp : (p.y - bandOrigin - rampInset) / ramp, 0.0, 1.0);
                float edgeAlpha = EDGE_ALPHA;
                if (edgeAlpha <= 0.001) return half4(0.0);
                float step = radius * t * t / 12.0;
                float2 minB = float2(0.5, 0.5);
                float2 maxB = float2(bufW - 0.5, bufH - 0.5);
                if (step < 0.015) {
                    half4 c = content.eval(clamp(p, minB, maxB));
                    return half4(c.rgb * edgeAlpha, edgeAlpha);
                }
                float2 d1 = AXIS * step;
                half4 colour = content.eval(clamp(p, minB, maxB)) * 0.089133;
                colour += (content.eval(clamp(p + d1, minB, maxB)) + content.eval(clamp(p - d1, minB, maxB))) * 0.086959;
                colour += (content.eval(clamp(p + d1 * 2.0, minB, maxB)) + content.eval(clamp(p - d1 * 2.0, minB, maxB))) * 0.080751;
                colour += (content.eval(clamp(p + d1 * 3.0, minB, maxB)) + content.eval(clamp(p - d1 * 3.0, minB, maxB))) * 0.071372;
                colour += (content.eval(clamp(p + d1 * 4.0, minB, maxB)) + content.eval(clamp(p - d1 * 4.0, minB, maxB))) * 0.060044;
                colour += (content.eval(clamp(p + d1 * 5.0, minB, maxB)) + content.eval(clamp(p - d1 * 5.0, minB, maxB))) * 0.048079;
                colour += (content.eval(clamp(p + d1 * 6.0, minB, maxB)) + content.eval(clamp(p - d1 * 6.0, minB, maxB))) * 0.036644;
                colour += (content.eval(clamp(p + d1 * 7.0, minB, maxB)) + content.eval(clamp(p - d1 * 7.0, minB, maxB))) * 0.026583;
                colour += (content.eval(clamp(p + d1 * 8.0, minB, maxB)) + content.eval(clamp(p - d1 * 8.0, minB, maxB))) * 0.018355;
                colour += (content.eval(clamp(p + d1 * 9.0, minB, maxB)) + content.eval(clamp(p - d1 * 9.0, minB, maxB))) * 0.012063;
                colour += (content.eval(clamp(p + d1 * 10.0, minB, maxB)) + content.eval(clamp(p - d1 * 10.0, minB, maxB))) * 0.007546;
                colour += (content.eval(clamp(p + d1 * 11.0, minB, maxB)) + content.eval(clamp(p - d1 * 11.0, minB, maxB))) * 0.004493;
                colour += (content.eval(clamp(p + d1 * 12.0, minB, maxB)) + content.eval(clamp(p - d1 * 12.0, minB, maxB))) * 0.002546;
                // The viewport starts against an opaque header. Blur alone cannot hide
                // that crop: settle its final few pixels into the same background.
                float boundaryMix = boundaryFade > 0.0 ? smoothstep(0.0, boundaryFade, p.y - bandOrigin) : 1.0;
                half3 rgb = mix(background.rgb, colour.rgb, boundaryMix);
                return half4(rgb * edgeAlpha, edgeAlpha);
            }
        """
        listOf(
            android.graphics.RuntimeShader(source.replace("AXIS", "float2(1.0, 0.0)").replace("EDGE_ALPHA", "1.0")),
            android.graphics.RuntimeShader(source.replace("AXIS", "float2(0.0, 1.0)").replace("EDGE_ALPHA", "smoothstep(0.0, 0.28, t)")),
        )
    }.onFailure { android.util.Log.w("ProgressiveBlur", "Using native blur fallback", it) }.getOrNull() else null
    private val fallback = if (shaders == null && Build.VERSION.SDK_INT >= 31) BlurEffect(radius / 2.5f, radius / 2.5f, TileMode.Clamp) else null
    val supported get() = shaders != null || fallback != null
    private var effect: RenderEffect? = null
    private var lastBufW = -1
    private var lastBufH = -1
    private var lastSx = Float.NaN
    private var lastSy = Float.NaN
    private var lastHeight = Float.NaN
    private var lastOrigin = Float.NaN
    private var lastBackground = Color.Unspecified

    fun DrawScope.drawBand(source: GraphicsLayer, background: Color, start: Float, height: Float, amount: Float) {
        if (size.width <= 0f || height <= 0f) return
        val sampling = if (shaders != null) 0.5f else 1f
        val bufW = (size.width * sampling).roundToInt().coerceAtLeast(1)
        // One maximum kernel radius of real source pixels on the interior side.
        val sourceStart = if (atTop) start else (start - radius).coerceAtLeast(0f)
        val sourceEnd = if (atTop) (start + height + radius).coerceAtMost(size.height) else start + height
        val sourceHeight = sourceEnd - sourceStart
        val bandOrigin = start - sourceStart
        val bufH = (sourceHeight * sampling).roundToInt().coerceAtLeast(1)
        val sx = bufW / size.width
        val sy = bufH / sourceHeight
        layer.clip = true
        layer.record(size = IntSize(bufW, bufH)) {
            drawRect(background)
            scale(sx, sy, pivot = Offset.Zero) {
                translate(left = 0f, top = -sourceStart) { drawLayer(source) }
            }
        }
        if (Build.VERSION.SDK_INT >= 33 && shaders != null && (lastBufW != bufW || lastBufH != bufH || lastSx != sx || lastSy != sy || lastHeight != height || lastOrigin != bandOrigin || lastBackground != background)) {
            shaders.forEachIndexed { index, shader ->
                shader.setFloatUniform("band", height * sy)
                shader.setFloatUniform("bandOrigin", bandOrigin * sy)
                // Only the final vertical pass blends; horizontal sampling stays pure.
                shader.setFloatUniform("boundaryFade", if (index == 1 && softenBoundary) minOf(radius * 1.5f, height * .45f) * sy else 0f)
                shader.setFloatUniform("background", background.red, background.green, background.blue, 1f)
                shader.setFloatUniform("rampInset", rampInset * sy)
                shader.setFloatUniform("radius", radius * if (index == 0) sx else sy)
                shader.setFloatUniform("atTop", if (atTop) 1f else 0f)
                shader.setFloatUniform("bufW", bufW.toFloat())
                shader.setFloatUniform("bufH", bufH.toFloat())
            }
            // RenderEffect captures uniforms, so rebuild only when band dimensions change.
            val horizontal = android.graphics.RenderEffect.createRuntimeShaderEffect(shaders[0], "content")
            val vertical = android.graphics.RenderEffect.createRuntimeShaderEffect(shaders[1], "content")
            effect = android.graphics.RenderEffect.createChainEffect(vertical, horizontal).asComposeRenderEffect()
            lastBufW = bufW; lastBufH = bufH; lastSx = sx; lastSy = sy
            lastHeight = height; lastOrigin = bandOrigin; lastBackground = background
        }
        layer.renderEffect = effect ?: fallback
        layer.alpha = amount.coerceIn(0f, 1f)
        clipRect(top = start, bottom = start + height) {
            translate(left = 0f, top = sourceStart) {
                scale(1f / sx, 1f / sy, pivot = Offset.Zero) { drawLayer(layer) }
            }
        }
    }
}
