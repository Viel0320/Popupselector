package com.viel.compose.popupselector

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.SubcomposeMeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Non-snapshot mutable holder so writing cached layout values never schedules recomposition. */
private class Ref<T>(var value: T)

private enum class PanelSlot {
    MeasureContent,
    MeasureCount,
    Content,
}

/**
 * Caches measured [RowSectionWidths] across expand/collapse cycles for a [PopupSelector] instance,
 * invalidating automatically whenever any measurement input in [Key] changes.
 */
@Stable
internal class SectionWidthsCache {
    data class Key(
        val items: List<PopupItem>,
        val textStyle: TextStyle,
        val contentColor: Color,
        val density: Density,
        val maxWrapWidthPx: Float,
    )

    private var cachedKey: Key? = null
    private var cachedWidths: RowSectionWidths? = null

    fun get(key: Key): RowSectionWidths? = if (cachedKey == key) cachedWidths else null

    fun put(key: Key, widths: RowSectionWidths) {
        cachedKey = key
        cachedWidths = widths
    }
}

/**
 * Everything the expanded panel needs to render, captured once at the [PopupSelector] call site.
 */
@Stable
internal class PanelContext(
    val items: List<PopupItem>,
    val selectedIndex: Int?,
    val morph: PopupMorphState,
    val style: PopupStyle,
    val layout: PopupLayout,
    val contentContext: PopupContentContext,
    val surface: PopupSurface,
    val overlayOwner: Any,
    val sectionCache: SectionWidthsCache,
    val liveAnchor: () -> Rect,
    val onSelect: (Int) -> Unit,
    val onDismiss: () -> Unit,
)

/**
 * Renders the expanded panel into whichever host the [PopupLayout.host] policy resolves to.
 */
@Composable
internal fun PopupPanelHost(
    expanded: Boolean,
    anchor: Rect,
    overlayHost: PopupOverlayHostState?,
    context: PanelContext,
) {
    if (overlayHost != null) {
        val owner = context.overlayOwner
        val currentExpanded by rememberUpdatedState(expanded)
        val currentAnchor by rememberUpdatedState(anchor)
        val currentContext by rememberUpdatedState(context)

        DisposableEffect(overlayHost, owner) {
            overlayHost.setContent(owner) {
                currentContext.contentContext.Provide {
                    PopupPanelLayout(
                        expanded = currentExpanded,
                        anchor = currentAnchor,
                        context = currentContext,
                    )
                }
            }
            onDispose {
                overlayHost.clearContent(owner)
            }
        }
    } else {
        Popup(
            popupPositionProvider = TopLeftPositionProvider,
            onDismissRequest = context.onDismiss,
            properties = PopupProperties(
                focusable = true,
                dismissOnBackPress = true,
                dismissOnClickOutside = true,
                clippingEnabled = false,
            ),
        ) {
            context.contentContext.Provide {
                PopupPanelLayout(
                    expanded = expanded,
                    anchor = anchor,
                    context = context,
                )
            }
        }
    }
}

/** Panel rendering, composed inside the caller's restored styling context. */
@Composable
private fun PopupPanelLayout(
    expanded: Boolean,
    anchor: Rect,
    context: PanelContext,
) {
    val style = context.style
    val layout = context.layout
    val px = rememberMetricsPx(style.metrics)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val rawWindowSize = LocalWindowInfo.current.containerSize
    val windowSize = IntSize(
        rawWindowSize.width.coerceAtLeast(0),
        rawWindowSize.height.coerceAtLeast(0),
    )

    val safeDrawing = WindowInsets.safeDrawing
    val safeDrawingTopPx = safeDrawing.getTop(density).toFloat()
    val safeDrawingBottomPx = safeDrawing.getBottom(density).toFloat()

    val ambient = LocalPopupAlignment.current
    val verticalAlignment = if (layout.verticalAlignment == PopupVerticalAlignment.Inherit) {
        ambient?.toPopupVerticalAlignment() ?: PopupVerticalAlignment.Auto
    } else {
        layout.verticalAlignment
    }
    val horizontalAlignment = if (layout.horizontalAlignment == PopupHorizontalAlignment.Inherit) {
        ambient?.toPopupHorizontalAlignment(layoutDirection) ?: PopupHorizontalAlignment.Auto
    } else {
        layout.horizontalAlignment
    }

    @Composable
    fun PanelBody(measuredSections: RowSectionWidths?) {
        PopupPanelBody(
            expanded = expanded,
            anchor = anchor,
            windowSize = windowSize,
            verticalAlignment = verticalAlignment,
            horizontalAlignment = horizontalAlignment,
            density = density,
            layoutDirection = layoutDirection,
            safeDrawingTopPx = safeDrawingTopPx,
            safeDrawingBottomPx = safeDrawingBottomPx,
            measuredSections = measuredSections,
            px = px,
            context = context,
        )
    }

    val needsMeasurement = remember(layout.width, context.items) {
        context.items.isNotEmpty() &&
            (layout.width == PopupWidth.Wrap || context.items.any { it.count != null })
    }

    if (!needsMeasurement) {
        Box(modifier = Modifier.fillMaxSize()) {
            PanelBody(measuredSections = null)
        }
        return
    }

    val maxWrapWidthPx = safeContentWidthPx(windowSize.width.toFloat(), px.edgeMarginPx)
    // contentContext.textStyle already merges ambient LocalTextStyle with style.textStyle at the
    // PopupSelector call site, so partial style overrides still invalidate when ambient font/size changes.
    val effectiveTextStyle = context.contentContext.textStyle
    val cacheKey = remember(
        context.items,
        effectiveTextStyle,
        style.colors.content,
        density,
        maxWrapWidthPx,
    ) {
        SectionWidthsCache.Key(
            items = context.items,
            textStyle = effectiveTextStyle,
            contentColor = style.colors.content,
            density = density,
            maxWrapWidthPx = maxWrapWidthPx,
        )
    }

    val coroutineScope = rememberCoroutineScope()
    var probeCleanupTick by remember { mutableIntStateOf(0) }

    SubcomposeLayout(modifier = Modifier.fillMaxSize()) { constraints ->
        @Suppress("UNUSED_EXPRESSION")
        probeCleanupTick

        val measuredSections = context.sectionCache.get(cacheKey) ?: measureRowSections(
            items = context.items,
            contentColor = style.colors.content,
            maxWrapWidthPx = maxWrapWidthPx,
        ).also { measured ->
            context.sectionCache.put(cacheKey, measured)
            coroutineScope.launch { probeCleanupTick++ }
        }

        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val panelPlaceables = subcompose(PanelSlot.Content) {
            PanelBody(measuredSections = measuredSections)
        }.map { it.measure(childConstraints) }

        val layoutWidth = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            panelPlaceables.maxOfOrNull { it.width } ?: 0
        }
        val layoutHeight = if (constraints.hasBoundedHeight) {
            constraints.maxHeight
        } else {
            panelPlaceables.maxOfOrNull { it.height } ?: 0
        }
        layout(layoutWidth, layoutHeight) {
            panelPlaceables.forEach { it.place(0, 0) }
        }
    }
}

/** Resolves active geometry and emits the dismiss scrim plus morph surface. */
@Composable
private fun PopupPanelBody(
    expanded: Boolean,
    anchor: Rect,
    windowSize: IntSize,
    verticalAlignment: PopupVerticalAlignment,
    horizontalAlignment: PopupHorizontalAlignment,
    density: Density,
    layoutDirection: LayoutDirection,
    safeDrawingTopPx: Float,
    safeDrawingBottomPx: Float,
    measuredSections: RowSectionWidths?,
    px: PopupMetricsPx,
    context: PanelContext,
) {
    val layout = context.layout
    val metrics = context.style.metrics
    val frozenPlacement = remember { Ref<PanelPlacement?>(null) }

    val placement = remember(
        anchor,
        windowSize,
        context.items.size,
        context.selectedIndex,
        layout.width,
        layout.maxHeight,
        verticalAlignment,
        horizontalAlignment,
        metrics,
        layoutDirection,
        density,
        measuredSections,
        safeDrawingTopPx,
        safeDrawingBottomPx,
    ) {
        resolvePlacement(
            anchor = anchor,
            windowSize = windowSize,
            rowCount = context.items.size,
            selectedIndex = context.selectedIndex,
            width = layout.width,
            maxHeight = layout.maxHeight,
            verticalAlignment = verticalAlignment,
            horizontalAlignment = horizontalAlignment,
            metrics = metrics,
            layoutDirection = layoutDirection,
            density = density,
            measuredSections = measuredSections,
            safeDrawingTopPx = safeDrawingTopPx,
            safeDrawingBottomPx = safeDrawingBottomPx,
        )
    }

    SideEffect {
        if (expanded) frozenPlacement.value = placement
    }
    val activePlacement = resolveActivePlacement(
        frozen = frozenPlacement.value,
        expanded = expanded,
        placement = placement,
    )

    val rowSections = measuredSections?.let { sections ->
        val contentAreaPx = (activePlacement.panelRect.width - px.horizontalPaddingPx * 2f)
            .coerceAtLeast(0f)
        sections.clampedToContentArea(contentAreaPx, px.countSpacingPx)
    }

    if (expanded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clearAndSetSemantics { }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = context.onDismiss,
                ),
        )
    }

    PopupMorphSurface(
        expanded = expanded,
        placement = activePlacement,
        liveAnchor = context.liveAnchor,
        px = px,
        context = context,
        sections = rowSections,
    )
}

/** Decides which geometry the panel renders this frame. */
internal fun resolveActivePlacement(
    frozen: PanelPlacement?,
    expanded: Boolean,
    placement: PanelPlacement,
): PanelPlacement = if (expanded || frozen == null) placement else frozen

/**
 * Synchronously measures each item's content and optional count slot via subcomposition without
 * placing the probe nodes into the rendered tree.
 */
private fun SubcomposeMeasureScope.measureRowSections(
    items: List<PopupItem>,
    contentColor: Color,
    maxWrapWidthPx: Float,
): RowSectionWidths {
    if (items.isEmpty()) {
        return RowSectionWidths(contentWidthPx = 0f, countWidthPx = 0f)
    }
    val probeConstraints = Constraints(
        minWidth = 0,
        maxWidth = maxWrapWidthPx.roundToInt().coerceAtLeast(0),
        minHeight = 0,
        maxHeight = Constraints.Infinity,
    )

    fun probe(
        slotKey: PanelSlot,
        slot: (PopupItem) -> (@Composable RowScope.() -> Unit)?,
    ): List<Float> = subcompose(slotKey) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            items.forEach { item ->
                val rowContent = slot(item) ?: return@forEach
                Row(verticalAlignment = Alignment.CenterVertically, content = rowContent)
            }
        }
    }.map { it.measure(probeConstraints).width.toFloat() }

    val contentWidths = probe(PanelSlot.MeasureContent) { it.content }
    val countIndices = items.indices.filter { items[it].count != null }
    val countWidths = MutableList(items.size) { 0f }
    if (countIndices.isNotEmpty()) {
        val measuredCounts = probe(PanelSlot.MeasureCount) { it.count }
        countIndices.forEachIndexed { measurableIndex, itemIndex ->
            measuredCounts.getOrNull(measurableIndex)?.let { countWidths[itemIndex] = it }
        }
    }

    return RowSectionWidths(
        contentWidthPx = contentWidths.maxOrNull() ?: 0f,
        countWidthPx = countWidths.maxOrNull() ?: 0f,
        itemContentWidthsPx = contentWidths,
        itemCountWidthsPx = countWidths,
    )
}
