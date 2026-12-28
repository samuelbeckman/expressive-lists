package com.expressivelists

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

private class SearchAnchor {
    var root: LayoutCoordinates? = null
    var icon: LayoutCoordinates? = null
    var bounds by mutableStateOf<Rect?>(null)
    var hidden by mutableStateOf(false)
    var progressProvider: () -> Float = { 0f }
    fun capture() {
        val r = root
        val i = icon
        if (r?.isAttached == true && i?.isAttached == true) bounds = r.localBoundingBoxOf(i, false)
    }
}

private val LocalSearchAnchor = staticCompositionLocalOf { SearchAnchor() }

@Composable
internal fun Modifier.homeSearchSource(): Modifier {
    val anchor = LocalSearchAnchor.current
    return onGloballyPositioned { anchor.icon = it; anchor.capture() }
        .graphicsLayer { alpha = if (anchor.hidden) 0f else 1f }
        .then(if (anchor.hidden) Modifier.clearAndSetSemantics { } else Modifier)
}

@Composable
internal fun Modifier.homeSearchHeaderFade(): Modifier {
    val anchor = LocalSearchAnchor.current
    return graphicsLayer { alpha = (1f - anchor.progressProvider() * 3f).coerceIn(0f, 1f) }
}

/** Persistent Home search overlay that morphs smoothly from the search icon and back without unmounting HomeCards. */
@Composable
internal fun HomeSearchOverlay(
    open: Boolean,
    predictiveBackEnabled: Boolean,
    onGestureActiveChanged: (Boolean) -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    results: @Composable ColumnScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    val anchor = remember { SearchAnchor() }
    val progress = remember { Animatable(if (open) 1f else 0f) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val backCard = remember { PredictiveBackCard() }
    var skipCloseMorph by remember { mutableStateOf(false) }
    PredictiveBackCardHandler(
        card = backCard,
        enabled = open && predictiveBackEnabled,
        onGestureStarted = { onGestureActiveChanged(true) },
        onGestureFinished = { onGestureActiveChanged(false) },
        onBack = { animated ->
            skipCloseMorph = animated
            onClose()
        },
    )
    var focusPending by rememberSaveable { mutableStateOf(false) }
    var fieldValue by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(query)) }
    LaunchedEffect(query) { if (fieldValue.text != query) fieldValue = TextFieldValue(query) }
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val statusBarsTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val barHeightDp = (56f * maxOf(1f, density.fontScale / 1.25f)).dp

    anchor.progressProvider = { progress.value }

    LaunchedEffect(open) {
        if (open) {
            anchor.capture()
            if (progress.value < .999f) focusPending = true
            progress.animateTo(1f, spring(dampingRatio = .94f, stiffness = 460f))
            if (focusPending) {
                withFrameNanos { }
                focus.requestFocus()
                keyboard?.show()
                focusPending = false
            }
        } else {
            focusPending = false
            keyboard?.hide()
            if (skipCloseMorph) {
                progress.snapTo(0f)
                skipCloseMorph = false
            } else {
                progress.animateTo(0f, spring(dampingRatio = .94f, stiffness = 480f))
            }
        }
    }

    val active = !skipCloseMorph && (open || progress.value > .0001f)
    SideEffect { anchor.hidden = active }

    CompositionLocalProvider(LocalSearchAnchor provides anchor) {
        Box(
            modifier.then(if (backCard.active) Modifier.clipToBounds() else Modifier)
                .onGloballyPositioned { anchor.root = it; anchor.capture() },
        ) {
            Box(backCard.background(Modifier.fillMaxSize())) { content() }
            if (active) {
                Box(backCard.foreground(Modifier.fillMaxSize())) {
                    // Smooth background veil covering HomeCards while search is open or morphing.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = ((progress.value - .10f) / .65f).coerceIn(0f, 1f) }
                            .background(backgroundColor)
                            .pointerInput(Unit) { detectTapGestures { } },
                    )
                    // Filter chips and search results glide in below the search bar.
                    Column(
                        Modifier
                            .fillMaxSize()
                            .imePadding()
                            .padding(top = statusBarsTop + 22.dp + barHeightDp + 10.dp)
                            .graphicsLayer {
                                val p = progress.value.coerceIn(0f, 1f)
                                alpha = ((p - .28f) / .72f).coerceIn(0f, 1f)
                                translationY = (1f - p) * 14.dp.toPx()
                            },
                    ) {
                        results()
                    }
                    // Morphing search bar anchored to the real Search IconButton bounds.
                    SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
                        val p = progress.value.coerceIn(0f, 1f)
                        val width = constraints.maxWidth
                        val targetTop = statusBarsTop.toPx() + 22.dp.toPx()
                        val barHeight = barHeightDp.roundToPx()
                        val start = anchor.bounds ?: Rect(width - 48.dp.toPx(), targetTop, width.toFloat(), targetTop + 48.dp.toPx())
                        val target = Rect(0f, targetTop, width.toFloat(), targetTop + barHeight)
                        val frame = lerp(start, target, p)
                        val corner = 24.dp.toPx() + (28.dp.toPx() - 24.dp.toPx()) * p
                        val shape = RoundedCornerShape(corner.toDp())
                        val shell = subcompose("shell") {
                            Box(
                                Modifier
                                    .panelGlow(scheme.primary, scheme.surface.luminance() < .5f, corner) { progress.value }
                                    .background(lerp(scheme.surface.copy(alpha = .65f), scheme.surfaceContainerLow, p), shape)
                                    .border(1.dp, scheme.primary.copy(alpha = .16f * p), shape),
                            )
                        }.single().measure(Constraints.fixed(frame.width.roundToInt().coerceAtLeast(1), frame.height.roundToInt().coerceAtLeast(1)))
                        val form = subcompose("field") {
                            TextField(
                                fieldValue,
                                { fieldValue = it; onQuery(it.text) },
                                Modifier.fillMaxWidth().focusRequester(focus),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                placeholder = { Text("Search lists, items and notes…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.graphicsLayer { alpha = if (progress.value >= .9999f) 1f else 0f }, tint = scheme.primary) },
                                trailingIcon = {
                                    Row {
                                        if (query.isNotEmpty()) IconButton({ fieldValue = TextFieldValue(""); onQuery("") }) { Icon(Icons.Outlined.Close, "Clear search") }
                                        IconButton(onClose) { Icon(Icons.Outlined.ArrowBack, "Close search") }
                                    }
                                },
                                shape = RoundedCornerShape(28.dp),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                            )
                        }.single().measure(Constraints.fixed(width, barHeight))
                        val icon = if (p < .9999f) subcompose("magnifier") {
                            Icon(Icons.Outlined.Search, null, tint = lerp(scheme.onSurface, scheme.primary, p), modifier = Modifier.size(24.dp))
                        }.single().measure(Constraints()) else null
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            shell.place(frame.left.roundToInt(), frame.top.roundToInt())
                            form.placeWithLayer(0, targetTop.roundToInt()) {
                                alpha = ((p - .70f) / .30f).coerceIn(0f, 1f)
                                clip = true
                                this.shape = object : Shape {
                                    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
                                        Outline.Rounded(RoundRect(frame.left, frame.top - targetTop, frame.right, frame.bottom - targetTop, CornerRadius(corner)))
                                }
                            }
                            if (icon != null) {
                                val centre = lerp(start.center, Offset(24.dp.toPx(), targetTop + barHeight / 2f), p)
                                icon.place((centre.x - icon.width / 2).roundToInt(), (centre.y - icon.height / 2).roundToInt())
                            }
                        }
                    }
                }
            }
        }
    }
}
