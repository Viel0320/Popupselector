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
import androidx.compose.material3.ProvideTextStyle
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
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
 * Everything the expanded panel needs to render, captured once at the [PopupSelector] call site.
 *
 * Threading these as a single value keeps every layer of the host -> content -> layout -> surface
 * chain down to three parameters (`expanded`, `anchor`, context) instead of a dozen, and lets the
 * overlay host forward changing inputs with one [rememberUpdatedState].
 *
 * [PopupSelector] remembers the instance and replaces it only when a panel input changes, so the
 * per-frame anchor tracking during the collapse does not rebuild it. Marked [Stable] on that
 * contract: the properties are read-only vals, identity equality is the observable one, and a new
 * instance therefore means an input actually changed — which is what lets the host chain skip
 * recomposition while the anchor animates.
 */
@Stable
internal class PanelContext(
    val items: List<PopupItem>,
    val selectedIndex: Int?,
    val morph: PopupMorphState,
    val style: PopupStyle,
    val layout: PopupLayout,
    val contentContext: PopupContentContext,
    val surfaceModifier: Modifier,
    val onSelect: (Int) -> Unit,
    val onDismiss: () -> Unit,
)

/**
 * Renders the expanded panel into whichever host the [PopupLayout.host] policy resolves to.
 *
 * The panel content itself is host-agnostic; only the surrounding container differs.
 */
@Composable
internal fun PopupPanelHost(
    expanded: Boolean,
    anchor: Rect,
    context: PanelContext,
) {
    val localHost = LocalPopupOverlayHost.current
    val targetHostState = when (val host = context.layout.host) {
        PopupHostPolicy.Window -> null
        is PopupHostPolicy.Overlay -> host.hostState ?: localHost
    }

    if (targetHostState != null) {
        OverlayHostedPanel(
            hostState = targetHostState,
            expanded = expanded,
            anchor = anchor,
            context = context,
        )
    } else {
        WindowHostedPanel(
            expanded = expanded,
            anchor = anchor,
            context = context,
        )
    }
}

/**
 * Publishes the panel into an in-window overlay host.
 *
 * Registration happens once per host/owner pair; changing inputs are forwarded through
 * [rememberUpdatedState] so the overlay is not torn down and rebuilt on every recomposition.
 */
@Composable
private fun OverlayHostedPanel(
    hostState: PopupOverlayHostState,
    expanded: Boolean,
    anchor: Rect,
    context: PanelContext,
) {
    val owner = remember { Any() }

    val currentExpanded by rememberUpdatedState(expanded)
    val currentAnchor by rememberUpdatedState(anchor)
    val currentContext by rememberUpdatedState(context)

    DisposableEffect(hostState, owner) {
        hostState.setContent(owner) {
            PopupPanelContent(
                expanded = currentExpanded,
                anchor = currentAnchor,
                context = currentContext,
            )
        }
        onDispose {
            hostState.clearContent(owner)
        }
    }
}

/**
 * Hosts the morph surface in a full-screen [Popup] with clipping disabled, so the surface can
 * paint above or below the anchor.
 */
@Composable
private fun WindowHostedPanel(
    expanded: Boolean,
    anchor: Rect,
    context: PanelContext,
) {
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
        PopupPanelContent(
            expanded = expanded,
            anchor = anchor,
            context = context,
        )
    }
}

/**
 * Restores the caller's styling context, then measures, resolves geometry and renders the panel.
 *
 * The restore matters for the overlay host in particular: the panel is composed at the host's
 * position in the tree, so without it the caller's content color and text style would be replaced
 * by whatever the host inherits. All layout decisions are then delegated to [PopupPanelLayout].
 */
@Composable
internal fun PopupPanelContent(
    expanded: Boolean,
    anchor: Rect,
    context: PanelContext,
) {
    context.contentContext.Provide {
        PopupPanelLayout(
            expanded = expanded,
            anchor = anchor,
            context = context,
        )
    }
}

/** Panel rendering, composed inside the styling context restored by [PopupPanelContent]. */
@Composable
private fun PopupPanelLayout(
    expanded: Boolean,
    anchor: Rect,
    context: PanelContext,
) {
    val style = context.style
    val layout = context.layout
    val metrics = style.metrics
    val px = rememberMetricsPx(metrics)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val windowSize = windowSize()

    val maxWrapWidthPx = safeContentWidthPx(windowSize.width.toFloat(), px.edgeMarginPx)
    val effectiveTextStyle = style.textStyle ?: context.contentContext.textStyle
    // Only non-empty Wrap panels or item sets with count slots need per-section width measurement;
    // MatchAnchor and Fixed panels without counts render as plain full-width rows.
    val needsMeasurement = remember(layout.width, context.items) {
        context.items.isNotEmpty() &&
            (layout.width == PopupWidth.Wrap || context.items.any { it.count != null })
    }

    // Cross-platform safe-drawing insets. Under edge-to-edge these cover the status/navigation
    // bars, so the vertical clamping keeps the panel clear of them with no caller configuration;
    // on platforms without insets they are zero and only the margins apply. Read pixel values
    // before remember because WindowInsets.safeDrawing keeps a stable object reference across
    // inset changes.
    val safeDrawing = WindowInsets.safeDrawing
    val safeDrawingTopPx = safeDrawing.getTop(density).toFloat()
    val safeDrawingBottomPx = safeDrawing.getBottom(density).toFloat()

    val alignments = resolvePanelAlignments(
        layout = layout,
        ambientAlignment = LocalPopupAlignment.current,
        layoutDirection = layoutDirection,
    )
    // Scoped to the current open session so per-frame anchor updates reuse the measured widths
    // without carrying stale measurements across expand/collapse cycles.
    val cachedSections = remember(
        context.items,
        effectiveTextStyle,
        style.colors.content,
        density,
        maxWrapWidthPx,
    ) { Ref<RowSectionWidths?>(null) }
    val coroutineScope = rememberCoroutineScope()
    // Incremented once after a synchronous probe pass so SubcomposeLayout runs a follow-up measure
    // from the local ref and disposes the unused probe slots instead of keeping them in the tree.
    var probeCleanupTick by remember { mutableIntStateOf(0) }

    // Synchronous subcomposition resolves section widths in the same layout pass as the first
    // expanded frame, avoiding an initial fallback-width frame jump while keeping the container
    // full-screen even after the dismiss scrim is removed during collapse.
    SubcomposeLayout(modifier = Modifier.fillMaxSize()) { constraints ->
        @Suppress("UNUSED_EXPRESSION")
        probeCleanupTick

        val measuredSections = if (!needsMeasurement) {
            null
        } else {
            cachedSections.value ?: measureRowSections(
                items = context.items,
                contentColor = style.colors.content,
                textStyle = style.textStyle,
                maxWrapWidthPx = maxWrapWidthPx,
            ).also { measured ->
                cachedSections.value = measured
                coroutineScope.launch { probeCleanupTick++ }
            }
        }

        // Relax min constraints (matching Box's default) so PopupMorphSurface is not stretched to
        // fill the window while the scrim still fills max bounds via fillMaxSize().
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val panelPlaceables = subcompose(PanelSlot.Content) {
            PopupPanelBody(
                expanded = expanded,
                anchor = anchor,
                windowSize = windowSize,
                alignments = alignments,
                safeDrawingTopPx = safeDrawingTopPx,
                safeDrawingBottomPx = safeDrawingBottomPx,
                measuredSections = measuredSections,
                px = px,
                context = context,
            )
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

/** Resolves active geometry and emits the dismiss scrim plus morph surface once sections are ready. */
@Composable
private fun PopupPanelBody(
    expanded: Boolean,
    anchor: Rect,
    windowSize: IntSize,
    alignments: PanelAlignments,
    safeDrawingTopPx: Float,
    safeDrawingBottomPx: Float,
    measuredSections: RowSectionWidths?,
    px: PopupMetricsPx,
    context: PanelContext,
) {
    val style = context.style
    val layout = context.layout
    val metrics = style.metrics
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val frozenPlacement = remember { Ref<PanelPlacement?>(null) }

    val placement = remember(
        anchor,
        windowSize,
        context.items.size,
        context.selectedIndex,
        layout.width,
        layout.maxHeight,
        alignments.vertical,
        alignments.horizontal,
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
            verticalAlignment = alignments.vertical,
            horizontalAlignment = alignments.horizontal,
            metrics = metrics,
            layoutDirection = layoutDirection,
            density = density,
            measuredSections = measuredSections,
            // With no selection, vertical Auto centres the panel on the keyboard cursor's default
            // row (the first enabled item) — the same row the cursor rests on, so the panel and
            // the cursor agree about where "the current row" is.
            defaultCentringRow = initialFocusIndex(context.items, context.selectedIndex),
            safeDrawingTopPx = safeDrawingTopPx,
            safeDrawingBottomPx = safeDrawingBottomPx,
        )
    }

    // Selecting an item collapses the panel and changes `selectedIndex` in the same frame, so the
    // geometry from the last expanded frame is held for the duration of the collapse. Storing it in
    // a plain holder inside SideEffect avoids scheduling an extra recomposition while expanded.
    SideEffect {
        if (expanded) frozenPlacement.value = placement
    }
    val activePlacement = resolveActivePlacement(
        frozen = frozenPlacement.value,
        expanded = expanded,
        placement = placement,
    )

    val rowSections = measuredSections?.let { sections ->
        val contentAreaPx = (activePlacement.panelRect.width - px.rowHorizontalPaddingPx * 2f)
            .coerceAtLeast(0f)
        sections.clampedToContentArea(contentAreaPx, px.countSpacingPx)
    }

    // Remove the dismiss scrim as soon as collapse begins so touch events pass through to the
    // underlying screen during the spring tail.
    if (expanded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Tap-outside-to-dismiss surface. It is deliberately invisible to accessibility: an
                // unlabelled full-screen clickable would otherwise shadow every row for screen readers,
                // while dismissal remains available via Esc (the surface holds focus) and Back.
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
        context = context,
        sections = rowSections,
    )
}

/**
 * Decides which geometry the panel renders this frame.
 *
 * While expanding or open, the geometry tracks its inputs. While collapsing, the panel-side
 * geometry (rectangle, rows, scroll) is held at the last expanded value, because re-resolving it
 * against a newly selected index would move the panel at the exact moment it is supposed to be
 * shrinking back into the trigger.
 *
 * The anchor rectangle is the one exception and always stays live: selecting an item re-measures
 * the trigger to the new content's width, and the morph's landing rect must be wherever the trigger
 * actually is on the handover frame. Holding the stale anchor rect would make the surface land at
 * the old width and the newly sized trigger would pop into view — a visible size jump.
 *
 * The selection is deliberately not part of this decision: the item being flown home must be the
 * one the user just picked, so it is always read live.
 */
internal fun resolveActivePlacement(
    frozen: PanelPlacement?,
    expanded: Boolean,
    placement: PanelPlacement,
): PanelPlacement = when {
    expanded -> placement
    frozen == null -> placement
    else -> frozen.copy(anchorRect = placement.anchorRect)
}

/**
 * The two placement axes of a panel, with [PopupVerticalAlignment.Inherit] and
 * [PopupHorizontalAlignment.Inherit] resolved against the ambient alignment context, falling back
 * to the library defaults when the caller provided none.
 */
private data class PanelAlignments(
    val vertical: PopupVerticalAlignment,
    val horizontal: PopupHorizontalAlignment,
)

private fun resolvePanelAlignments(
    layout: PopupLayout,
    ambientAlignment: Alignment?,
    layoutDirection: LayoutDirection,
): PanelAlignments = PanelAlignments(
    vertical = if (layout.verticalAlignment == PopupVerticalAlignment.Inherit) {
        ambientAlignment?.toPopupVerticalAlignment() ?: PopupVerticalAlignment.Auto
    } else {
        layout.verticalAlignment
    },
    horizontal = if (layout.horizontalAlignment == PopupHorizontalAlignment.Inherit) {
        ambientAlignment?.toPopupHorizontalAlignment(layoutDirection) ?: PopupHorizontalAlignment.Auto
    } else {
        layout.horizontalAlignment
    },
)

/**
 * Synchronously measures each item's content and optional count slot via subcomposition without
 * placing the probe nodes into the rendered tree.
 */
private fun SubcomposeMeasureScope.measureRowSections(
    items: List<PopupItem>,
    contentColor: Color,
    textStyle: TextStyle?,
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

    val contentMeasurables = subcompose(PanelSlot.MeasureContent) {
        SectionProbeItems(
            items = items,
            contentColor = contentColor,
            textStyle = textStyle,
            slot = { it.content },
        )
    }
    val contentWidths = contentMeasurables.map { it.measure(probeConstraints).width.toFloat() }

    val countIndices = items.indices.filter { items[it].count != null }
    val countWidths = MutableList(items.size) { 0f }
    if (countIndices.isNotEmpty()) {
        val countMeasurables = subcompose(PanelSlot.MeasureCount) {
            SectionProbeItems(
                items = items,
                contentColor = contentColor,
                textStyle = textStyle,
                slot = { it.count },
            )
        }
        countIndices.forEachIndexed { measurableIndex, itemIndex ->
            countMeasurables.getOrNull(measurableIndex)?.let { measurable ->
                countWidths[itemIndex] = measurable.measure(probeConstraints).width.toFloat()
            }
        }
    }

    return RowSectionWidths(
        contentWidthPx = contentWidths.maxOrNull() ?: 0f,
        countWidthPx = countWidths.maxOrNull() ?: 0f,
        itemContentWidthsPx = contentWidths,
        itemCountWidthsPx = countWidths,
    )
}

@Composable
private fun SectionProbeItems(
    items: List<PopupItem>,
    contentColor: Color,
    textStyle: TextStyle?,
    slot: (PopupItem) -> (@Composable RowScope.() -> Unit)?,
) {
    val emitRows: @Composable () -> Unit = {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            items.forEach { item ->
                val rowContent = slot(item) ?: return@forEach
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    content = rowContent,
                )
            }
        }
    }
    if (textStyle != null) {
        ProvideTextStyle(textStyle, content = emitRows)
    } else {
        emitRows()
    }
}
