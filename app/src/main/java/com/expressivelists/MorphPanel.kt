package com.expressivelists

import androidx.activity.compose.BackHandler
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

@Stable
internal class PanelState {
    var kind by mutableStateOf<String?>(null)
    var source by mutableStateOf("")
    var expanded by mutableStateOf(false)
    var popupCount by mutableIntStateOf(0)
    val bounds = mutableStateMapOf<String, Rect>()
    private val anchors = HashMap<String, LayoutCoordinates>()
    fun registerAnchor(id: String, coordinates: LayoutCoordinates) { anchors[id] = coordinates }
    fun captureBounds(id: String): Rect? = anchors[id]?.takeIf { it.isAttached }?.boundsInRoot()?.also { bounds[id] = it } ?: bounds[id]
    fun show(kind: String, source: String) {
        if (this.kind != null && expanded) return
        captureBounds(source)
        if (source == "floating-add" || source == "add-new-panel") captureBounds("floating-add")
        this.source = source; this.kind = kind; expanded = true
    }
    fun dismiss() {
        captureBounds(if (source == "add-new-panel") "floating-add" else source)
        expanded = false
    }
    fun commit(action: () -> Unit) {
        if (!expanded) return
        captureBounds(if (source == "add-new-panel") "floating-add" else source)
        expanded = false
        action()
    }
    fun replace(kind: String) {
        captureBounds(source)
        this.kind = kind; expanded = true
    }
}
internal val PanelSaver = listSaver<PanelState, String>(
    save = { listOf(it.kind.orEmpty(), it.source, it.expanded.toString()) },
    restore = { saved -> PanelState().apply { kind = saved[0].ifEmpty { null }; source = saved[1]; expanded = saved[2].toBoolean() } },
)
internal val LocalPanelReady = staticCompositionLocalOf { true }
internal val LocalPanels = staticCompositionLocalOf<PanelState> { error("Panel host missing") }

/** Keep the real control in layout so its anchor tracks rotation and inset changes. */
@Composable
internal fun Modifier.panelSource(id: String): Modifier {
    val panels = LocalPanels.current
    val hidden = panels.kind != null && (panels.source == id || (id == "floating-add" && panels.source == "add-new-panel"))
    val base = this.onPlaced { panels.registerAnchor(id, it) }
    return if (hidden) base
        .onGloballyPositioned { panels.bounds[id] = it.boundsInRoot() }
        .graphicsLayer { alpha = 0f }
        .clearAndSetSemantics { }
    else base
}

private val RectConverter = TwoWayConverter<Rect, AnimationVector4D>(
    convertToVector = { AnimationVector4D(it.left, it.top, it.right, it.bottom) },
    convertFromVector = { Rect(it.v1, it.v2, it.v3, it.v4) },
)

/** One window, one measured surface. Text is laid out at destination size and clipped, never scaled. */
@Composable
internal fun MorphPanelHost(state: PanelState, sharedItem: Entry? = null, sharedKind: Kind? = null, sharedAccountSync: AutomaticSync? = null, wrapItemContent: Boolean = false, onClosed: () -> Unit = {}, footer: @Composable () -> Unit = {}, sourceReplica: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val kind = state.kind ?: return
    if (kind == "add-menu") { AddNewMenu(state, content); return }
    val registry = LocalItemShared.current
    val snapshot = remember(state.source) { sharedItem }
    val item = sharedItem ?: snapshot
    val itemKind = remember(state.source) { sharedKind } ?: Kind.CUSTOM
    val shareItem = kind == "item" && item != null && state.source == "entry-${item.id}"
    val accountAvatarTarget = remember(state.source, kind) { AccountAvatarTarget() }
    val shareAccountAvatar = kind == "account" && sharedAccountSync != null && state.source == "settings-account" && state.bounds["account-avatar-source"] != null
    val closingParts = remember(state.expanded) { registry.targets.toMap() }
    val closingAccountAvatar = remember(state.expanded) { accountAvatarTarget.localBounds }
    val latestOnClosed by rememberUpdatedState(onClosed)
    val progress = remember { Animatable(if (state.source == "add-new-panel") 1f else 0f) }
    val sourceRect = state.bounds[if (state.source == "add-new-panel" && !state.expanded) "floating-add" else state.source] ?: Rect(0f, 0f, 48f, 48f)
    val geometry = remember { Animatable(sourceRect, RectConverter) }
    var measuredDestination by remember { mutableStateOf<Rect?>(null) }
    val closingTarget = remember(state.expanded) { measuredDestination }
    val latestSource by rememberUpdatedState(sourceRect)
    val destination = if (state.expanded) measuredDestination ?: sourceRect else sourceRect
    val reveal = remember(kind) { Animatable(if (state.source == "add-new-panel") 1f else 0f) }
    LaunchedEffect(kind) { reveal.animateTo(1f, tween(180)) }
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing.union(WindowInsets.ime)
    val topInset = insets.getTop(density)
    val bottomInset = insets.getBottom(density)
    val leftInset = insets.getLeft(density, androidx.compose.ui.unit.LayoutDirection.Ltr)
    val rightInset = insets.getRight(density, androidx.compose.ui.unit.LayoutDirection.Ltr)
    val scheme = MaterialTheme.colorScheme
    fun dismiss() { keyboard?.hide(); state.dismiss() }
    BackHandler { dismiss() }
    LaunchedEffect(state.expanded, destination) {
        if (state.expanded && measuredDestination == null) return@LaunchedEffect
        if (!state.expanded) keyboard?.hide()
        coroutineScope {
            // Small action menus should arrive together in one short motion, without a long
            // pixel-distance spring tail or an initial animation towards an unmeasured target.
            launch { progress.animateTo(if (state.expanded) 1f else 0f,
                spring(dampingRatio = .94f, stiffness = 420f)) }
            launch { geometry.animateTo(destination,
                spring(dampingRatio = .94f, stiffness = 420f, visibilityThreshold = Rect(.5f, .5f, .5f, .5f))) }
        }
        if (!state.expanded) { state.kind = null; latestOnClosed() }
    }
    Box(Modifier.fillMaxSize()) {
        // Compose animation clocks honour the platform animator duration scale, including zero.
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .18f * progress.value))
            .pointerInput(state.source) {
                detectTapGestures { point ->
                    // A second tap on the moving source must not close and immediately reopen it.
                    if (!(geometry.isRunning && latestSource.contains(point))) dismiss()
                }
            }.semantics { onClick("Dismiss panel") { dismiss(); true } })
        SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
            val p = progress.value.coerceIn(0f, 1f)
            val margin = 16.dp.roundToPx()
            val availableWidth = (constraints.maxWidth - leftInset - rightInset - margin * 2).coerceAtLeast(1)
            val availableHeight = (constraints.maxHeight - topInset - bottomInset - margin * 2).coerceAtLeast(1)
            val anchored = kind == "filters"
            val compactMenu = kind == "group-menu" || kind == "menu"
            val accountMenu = kind == "account"
            val moveMenu = kind == "move" || kind == "batch-move"
            val accountAvatarFlying = shareAccountAvatar && (p < .9999f || geometry.isRunning || !state.expanded)
            val width = minOf(availableWidth, (if (anchored) 360.dp else 460.dp).roundToPx())
            val source = state.bounds[if (state.source == "add-new-panel" && !state.expanded) "floating-add" else state.source] ?: Rect(
                constraints.maxWidth / 2f - 24.dp.toPx(), constraints.maxHeight / 2f - 24.dp.toPx(),
                constraints.maxWidth / 2f + 24.dp.toPx(), constraints.maxHeight / 2f + 24.dp.toPx(),
            )
            val form = subcompose("form") {
                CompositionLocalProvider(
                    LocalItemSharedTarget provides (if (shareItem) ItemSharedTarget(item!!.id, progress.value < .9999f || geometry.isRunning || !state.expanded) else null),
                    LocalAccountAvatarTarget provides (if (shareAccountAvatar) accountAvatarTarget else null),
                    LocalHideAccountAvatar provides accountAvatarFlying,
                    LocalContentColor provides scheme.onSurface,
                    LocalPanelReady provides (state.expanded && progress.value > .97f && !geometry.isRunning),
                ) {
                if (kind == "filters") {
                    Column {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
                        Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { footer() }
                    }
                } else if (kind == "item") Column(Modifier.onGloballyPositioned { registry.form = it; registry.captureTargets() }.then(if (wrapItemContent) Modifier else Modifier.fillMaxHeight()).padding(20.dp)) { content() }
                else if (accountMenu) Column(Modifier.onGloballyPositioned { accountAvatarTarget.form = it; accountAvatarTarget.capture() }.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp)) { content() }
                else if (moveMenu) Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) { content() }
                else Column(Modifier.verticalScroll(rememberScrollState()).padding(if (compactMenu) 16.dp else 24.dp), verticalArrangement = Arrangement.spacedBy(if (compactMenu) 2.dp else 16.dp)) { content() }
                }
            }.single().measure(Constraints(minWidth = width, maxWidth = width, maxHeight = when { anchored -> minOf(availableHeight, 620.dp.roundToPx()); moveMenu -> minOf(availableHeight, 680.dp.roundToPx()); kind == "item" -> minOf(availableHeight, 720.dp.roundToPx()); else -> availableHeight }))
            val height = form.height
            val targetX = if (kind == "filters") (leftInset + constraints.maxWidth - rightInset - width) / 2f
                else if (anchored) (source.right - width).coerceIn((leftInset + margin).toFloat(), (constraints.maxWidth - rightInset - margin - width).toFloat())
                else (constraints.maxWidth - width) / 2f
            val targetY = if (anchored) source.bottom.coerceIn((topInset + margin).toFloat(), (constraints.maxHeight - bottomInset - margin - height).coerceAtLeast(topInset + margin).toFloat())
                else topInset + margin + (availableHeight - height) / 2f
            val target = Rect(targetX, targetY, targetX + width, targetY + height)
            if (measuredDestination != target) measuredDestination = target
            val frame = geometry.value
            val x = frame.left
            val y = frame.top
            val w = frame.width.coerceAtLeast(1f)
            val h = frame.height.coerceAtLeast(1f)
            val sourceCorner = if (state.source == "add-new-panel" && state.expanded) 26.dp.toPx() else if (sourceReplica != null) 20.dp.toPx() else if (state.source.startsWith("entry-")) 22.dp.toPx() else source.height / 2f
            val corner = sourceCorner + (28.dp.toPx() - sourceCorner) * p
            val shape = RoundedCornerShape(with(density) { corner.toDp() })
            val batchActionSource = state.source == "batch-move" || state.source == "batch-delete"
            val transparentSource = state.source.startsWith("list-") || sourceReplica != null || batchActionSource
            val sourceFill = when {
                transparentSource -> Color.Transparent
                state.source == "filters" -> scheme.surface.copy(alpha = .65f)
                state.source.startsWith("entry-") -> scheme.surface.copy(alpha = .85f)
                state.source == "floating-add" -> scheme.primaryContainer
                else -> scheme.surfaceContainerHigh
            }
            val fill = lerp(sourceFill, scheme.surface, p)
            val shell = subcompose("shell") {
                // Keep lighting outside the shell's clip and alive until the reverse morph settles.
                // Its intensity reaches zero with progress, rather than disappearing with a window/layer.
                Box(Modifier.panelGlow(scheme.primary, scheme.surface.luminance() < .5f, corner) { progress.value }
                    .background(fill, shape)
                    .background(Brush.linearGradient(listOf(scheme.primary.copy(alpha = if (transparentSource || state.source == "filters") .07f * p else .07f), Color.Transparent)), shape)
                    .border(1.dp, scheme.primary.copy(alpha = if (transparentSource || state.source == "filters") .20f * p else .12f + .08f * p), shape)
                    .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { })
            }.single().measure(Constraints.fixed(w.roundToInt(), h.roundToInt()))
            val icon = subcompose("icon") {
                if (state.source.startsWith("list-")) CardOverflowGlyph(tint = lerp(Color.White, scheme.primary, p))
                else {
                Icon(
                    when {
                        state.source.endsWith("add") -> Icons.Outlined.Add
                        state.source.endsWith("filters") -> Icons.Outlined.FilterList
                        state.source == "batch-move" -> Icons.AutoMirrored.Outlined.DriveFileMove
                        state.source == "batch-delete" -> Icons.Outlined.DeleteOutline
                        else -> Icons.Outlined.MoreHoriz
                    },
                    null,
                    tint = lerp(
                        when {
                            batchActionSource || state.source == "filters" -> scheme.onSurface
                            state.source == "floating-add" -> scheme.onPrimaryContainer
                            else -> scheme.primary
                        },
                        scheme.primary,
                        p,
                    ),
                    modifier = Modifier.size((if (state.source == "filters" || batchActionSource) 24f + 4f * p else 28f).dp),
                )
                }
            }.single().measure(Constraints())
            // A single copy of each identity element flies between measured source and preview
            // bounds. It is independent of the form fade/clip, and reverses using the same progress.
            val flying = if (shareItem && item != null && (p < .9999f || geometry.isRunning || !state.expanded)) {
                listOf("art", "title", "subtitle").mapNotNull { part ->
                    val key = "${item.id}/$part"
                    val start = registry.sources[key] ?: return@mapNotNull null
                    val local = (if (state.expanded) registry.targets else closingParts)[key]
                    val endSurface = if (state.expanded) target else closingTarget ?: target
                    val end = local?.translate(endSurface.topLeft) ?: start
                    val bounds = androidx.compose.ui.geometry.lerp(start, end, p)
                    val element = subcompose("item-$part") {
                        Box(Modifier.clearAndSetSemantics { }) {
                            when (part) {
                                "art" -> if (item.metadata != null) MetadataArtwork(item.metadata, itemKind, Modifier.fillMaxSize()) else Box(
                                    Modifier.fillMaxSize().background(lerp(itemKind.tint, scheme.primaryContainer, p), RoundedCornerShape((14f - 2f * p).dp)),
                                    contentAlignment = androidx.compose.ui.Alignment.Center,
                                ) { Icon(itemKind.icon, null, Modifier.size((24f + 4f * p).dp), tint = lerp(Color(0xFF3E4C45), scheme.primary, p)) }
                                "title" -> Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis, color = scheme.onSurface)
                                else -> Text(itemIdentitySubtitle(item), style = if (item.metadata?.subtitle.isNullOrBlank())
                                    androidx.compose.ui.text.lerp(MaterialTheme.typography.bodyLarge.copy(fontSize = 12.sp, color = scheme.primary), MaterialTheme.typography.bodySmall.copy(color = scheme.onSurfaceVariant), p)
                                    else MaterialTheme.typography.bodySmall.copy(color = scheme.onSurfaceVariant), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }.single().measure(Constraints.fixed(bounds.width.roundToInt().coerceAtLeast(1), bounds.height.roundToInt().coerceAtLeast(1)))
                    Triple(element, bounds, part)
                }
            } else emptyList()
            val flyingAccountAvatar = if (accountAvatarFlying && sharedAccountSync != null) {
                val start = state.bounds["account-avatar-source"]!!
                val local = if (state.expanded) accountAvatarTarget.localBounds else closingAccountAvatar ?: accountAvatarTarget.localBounds
                val endSurface = if (state.expanded) target else closingTarget ?: target
                val end = local?.translate(endSurface.topLeft) ?: start
                val bounds = androidx.compose.ui.geometry.lerp(start, end, p)
                val element = subcompose("account-avatar-fly") {
                    Box(Modifier.clearAndSetSemantics { }) {
                        AccountAvatar(
                            sync = sharedAccountSync,
                            modifier = Modifier.fillMaxSize(),
                            iconSize = (22f + 6f * p).dp,
                            initialsSize = (15f + 7f * p).sp,
                        )
                    }
                }.single().measure(Constraints.fixed(bounds.width.roundToInt().coerceAtLeast(1), bounds.height.roundToInt().coerceAtLeast(1)))
                element to bounds
            } else null
            // Use the real row renderer for its non-shared content and surface at the source end.
            // By progress zero this is pixel-identical to the row that replaces the overlay.
            val rowReplica = if (shareItem && sharedItem != null && p < .4f) subcompose("row-replica") {
                Surface(shape = RoundedCornerShape(22.dp), color = scheme.surface.copy(alpha = .85f), modifier = Modifier.clearAndSetSemantics { }) {
                    EntryRowBody(sharedItem, itemKind, {}, replica = true)
                }
            }.single().measure(Constraints.fixed(source.width.roundToInt().coerceAtLeast(1), source.height.roundToInt().coerceAtLeast(1))) else null
            val addReplica = if ((state.source == "floating-add" || state.source == "add-new-panel") && p < .4f) subcompose("add-replica") {
                FloatingAddFace(Modifier.fillMaxSize().clearAndSetSemantics { }.shadow(12.dp, CircleShape, clip = false, ambientColor = scheme.primary.copy(alpha = .12f), spotColor = scheme.primary.copy(alpha = .25f)))
            }.single().measure(Constraints.fixed(source.width.roundToInt(), source.height.roundToInt())) else null
            val settingsReplica = if (sourceReplica != null && p < .4f) subcompose("settings-replica") {
                CompositionLocalProvider(LocalContentColor provides scheme.onSurface, LocalHideAccountAvatar provides shareAccountAvatar) {
                    Box(Modifier.clearAndSetSemantics { }) { sourceReplica() }
                }
            }.single().measure(Constraints.fixed(source.width.roundToInt(),source.height.roundToInt())) else null
            layout(constraints.maxWidth, constraints.maxHeight) {
                shell.placeWithLayer(x.roundToInt(), y.roundToInt()) { alpha = if (rowReplica != null || addReplica != null || settingsReplica != null) (p / .4f).coerceIn(0f, 1f) else 1f }
                settingsReplica?.placeWithLayer(x.roundToInt(), y.roundToInt()) { alpha = (1f - p / .4f).coerceIn(0f,1f) }
                addReplica?.placeWithLayer((x + (w - addReplica.width) / 2f).roundToInt(), (y + (h - addReplica.height) / 2f).roundToInt()) { alpha = (1f - p / .4f).coerceIn(0f, 1f) }
                rowReplica?.placeWithLayer(x.roundToInt(), y.roundToInt()) { alpha = (1f - p / .4f).coerceIn(0f, 1f) }
                if (!shareItem && sourceReplica == null && state.source != "floating-add" && state.source != "add-new-panel" && p < .5f) icon.placeWithLayer((x + (w - icon.width) / 2).roundToInt(), (y + (h - icon.height) / 2).roundToInt()) { alpha = (1f - p * 2).coerceIn(0f, 1f) }
                form.placeWithLayer(x.roundToInt(), (y + 8.dp.toPx() * (1f - p)).roundToInt()) {
                    val space = minOf(p, w / width, h / height.coerceAtLeast(1))
                    alpha = ((space - .60f) / .40f).coerceIn(0f, 1f) * reveal.value
                    clip = true
                    this.shape = object : Shape {
                        override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
                            Outline.Rounded(RoundRect(0f, 0f, minOf(w, size.width), minOf(h, size.height), CornerRadius(corner)))
                    }
                }
                flying.forEach { (element, bounds, _) ->
                    element.placeWithLayer(bounds.left.roundToInt(), bounds.top.roundToInt()) {
                        clip = true
                        this.shape = object : Shape {
                            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
                                Outline.Generic(Path().apply { addRoundRect(RoundRect(x - bounds.left, y - bounds.top, x + w - bounds.left, y + h - bounds.top, CornerRadius(corner))) })
                        }
                    }
                }
                flyingAccountAvatar?.let { (element, bounds) ->
                    element.placeWithLayer(bounds.left.roundToInt(), bounds.top.roundToInt()) {
                        clip = true
                        this.shape = object : Shape {
                            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
                                Outline.Generic(Path().apply { addRoundRect(RoundRect(x - bounds.left, y - bounds.top, x + w - bounds.left, y + h - bounds.top, CornerRadius(corner))) })
                        }
                    }
                }
            }
        }
    }
}

/** Native popup windows own Back while focused; suspend page predictive-back callbacks. */
@Composable
internal fun ObservePopup(expanded: Boolean) {
    val panels = LocalPanels.current
    DisposableEffect(expanded) {
        if (expanded) panels.popupCount++
        onDispose { if (expanded) panels.popupCount-- }
    }
}
