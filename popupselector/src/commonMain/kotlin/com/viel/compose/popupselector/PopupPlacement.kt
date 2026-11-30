package com.viel.compose.popupselector

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection

/**
 * The complete, window-space geometry of an expanded popup.
 *
 * Produced by [resolvePlacement] from immutable inputs so the rendering layer never re-derives
 * layout decisions and never mixes coordinate spaces.
 */
@Immutable
internal data class PanelPlacement(
    /** Final panel rectangle in window coordinates. */
    val panelRect: Rect,
    /** Whether the panel opens downward; orders the staggered row reveal. */
    val opensDown: Boolean,
    /** Whether the panel hugs the anchor's left side; the horizontal mirror of the reveal. */
    val opensRight: Boolean,
    /** Maximum scroll offset the content can reach. */
    val maxScrollPx: Float,
    /** Scroll offset the list and flying selected row adopt when the panel opens. */
    val initialScrollPx: Float,
)

/**
 * Measured widths of the aligned item sections, shared by every row of a panel.
 *
 * Items render as two sections — the content slot and the optional count slot — and these are the
 * per-section maxima across all items, so every row's sections line up instead of each count
 * hugging its own label. The per-item lists keep each item's own section widths: only the flying
 * selected row consumes them, to interpolate between the trigger's concatenated layout (its own
 * widths) and the panel's aligned layout (the shared widths) during the morph.
 */
@Immutable
internal data class RowSectionWidths(
    /** Widest content slot across all items, excluding row padding. */
    val contentWidthPx: Float,
    /** Widest count slot across all items, excluding row padding; zero when no item has a count. */
    val countWidthPx: Float,
    /** Each item's own content slot width, index-aligned with the items list. */
    val itemContentWidthsPx: List<Float> = emptyList(),
    /** Each item's own count slot width (zero where an item has no count), index-aligned. */
    val itemCountWidthsPx: List<Float> = emptyList(),
) {
    /** Full intrinsic row width: the shared sections plus row padding and the intersection gap. */
    fun totalWidthPx(rowHorizontalPaddingPx: Float, countSpacingPx: Float): Float =
        rowHorizontalPaddingPx * 2f + contentWidthPx +
            (if (countWidthPx > 0f) countSpacingPx + countWidthPx else 0f)

    /**
     * The content section clamped so both sections fit [contentAreaPx] — the panel's content area
     * between the row padding. When the widest label would push the count section out of the
     * clipped surface, only the label truncates (marquee); the count section stays reserved and
     * visible.
     */
    fun clampedToContentArea(contentAreaPx: Float, countSpacingPx: Float): RowSectionWidths {
        val maxContentPx = if (countWidthPx > 0f) {
            (contentAreaPx - countWidthPx - countSpacingPx).coerceAtLeast(0f)
        } else {
            contentAreaPx
        }
        return if (contentWidthPx > maxContentPx) {
            copy(contentWidthPx = maxContentPx)
        } else {
            this
        }
    }
}

/**
 * Width available between the two edge margins — the widest a panel or a measurement probe may be.
 */
internal fun safeContentWidthPx(windowWidthPx: Float, edgeMarginPx: Float): Float =
    (windowWidthPx - edgeMarginPx * 2f).coerceAtLeast(0f)

/**
 * Content-space top of row [index]: the panel's top padding plus the row stride. Its top in
 * viewport coordinates is this minus the current scroll offset.
 *
 * The single definition of the row stride, shared by [resolvePlacement], [FlyingRowGeometry],
 * and the scroll helpers, so the row geometry can never disagree between them.
 */
internal fun rowTopInContentPx(
    index: Int,
    rowHeightPx: Float,
    rowSpacingPx: Float,
    panelPaddingPx: Float,
): Float = panelPaddingPx + index * (rowHeightPx + rowSpacingPx)

/**
 * Smallest scroll adjustment that brings a row fully into the padded viewport.
 *
 * [rowTopPx] is the row's top in viewport coordinates — its content-space top minus the current
 * scroll offset. Returns the (signed) scroll delta to apply, clamped so the resulting offset stays
 * within `[0, maxScrollPx]`, or 0 when the row is already fully visible.
 *
 * When a row violates both edges (taller than the padded viewport), aligning its top edge wins:
 * the keyboard reveal historically scrolled the row's top back to the padding. The placement path
 * can never trip this branch — its row tops are `panelPadding + index * stride` by construction,
 * so only the bottom edge can be violated there.
 */
internal fun scrollDeltaToRevealRow(
    rowTopPx: Float,
    rowHeightPx: Float,
    viewportHeightPx: Float,
    panelPaddingPx: Float,
    scrollOffsetPx: Float,
    maxScrollPx: Float,
): Float {
    val rowBottomPx = rowTopPx + rowHeightPx
    val bottomBoundPx = viewportHeightPx - panelPaddingPx

    val raw = when {
        rowTopPx < panelPaddingPx -> rowTopPx - panelPaddingPx
        rowBottomPx > bottomBoundPx -> rowBottomPx - bottomBoundPx
        else -> return 0f
    }
    val target = (scrollOffsetPx + raw).coerceIn(0f, maxScrollPx)
    return target - scrollOffsetPx
}

/**
 * Scroll offset that keeps the row at [index] visible, given the current scroll position.
 *
 * Returns null when no adjustment is needed, so callers can avoid an unnecessary animation.
 */
internal fun scrollDeltaToReveal(
    index: Int,
    rowHeightPx: Float,
    rowSpacingPx: Float,
    panelPaddingPx: Float,
    viewportHeightPx: Float,
    scrollOffsetPx: Float,
    maxScrollPx: Float,
): Float? {
    val delta = scrollDeltaToRevealRow(
        rowTopPx = rowTopInContentPx(index, rowHeightPx, rowSpacingPx, panelPaddingPx) -
            scrollOffsetPx,
        rowHeightPx = rowHeightPx,
        viewportHeightPx = viewportHeightPx,
        panelPaddingPx = panelPaddingPx,
        scrollOffsetPx = scrollOffsetPx,
        maxScrollPx = maxScrollPx,
    )
    return delta.takeIf { it != 0f }
}

/**
 * Chooses whether the panel opens downward.
 *
 * [PopupVerticalAlignment.Auto] compares the room on each side; explicit sides are honoured
 * verbatim. The centred behaviour for `Auto` with a selection is resolved by the caller into the
 * centred placement before reaching this function.
 */
internal fun resolveVerticalOpenDown(
    vertical: PopupVerticalAlignment,
    anchor: Rect,
    panelHeightPx: Float,
    windowHeightPx: Float,
    topMarginPx: Float,
    bottomMarginPx: Float,
): Boolean = when (vertical) {
    PopupVerticalAlignment.Top -> true
    PopupVerticalAlignment.Bottom -> false
    else -> {
        // Above/below room is measured against the vertical margins so an edge-to-edge app can
        // reserve the status/navigation bars here too.
        val spaceBelow = windowHeightPx - anchor.bottom - bottomMarginPx
        val spaceAbove = anchor.top - topMarginPx
        when {
            spaceBelow >= panelHeightPx -> true
            spaceAbove >= panelHeightPx -> false
            else -> spaceBelow >= spaceAbove
        }
    }
}

/**
 * Chooses whether the panel opens to the right.
 *
 * [PopupHorizontalAlignment.Start]/[End] follow the layout direction, and [Auto] compares the room
 * on each side, falling back to the direction's leading side when both fit.
 */
internal fun resolveHorizontalOpensRight(
    horizontal: PopupHorizontalAlignment,
    anchor: Rect,
    panelWidthPx: Float,
    windowWidthPx: Float,
    edgeMarginPx: Float,
    layoutDirection: LayoutDirection,
): Boolean = when (horizontal) {
    PopupHorizontalAlignment.Start -> layoutDirection == LayoutDirection.Ltr
    PopupHorizontalAlignment.End -> layoutDirection != LayoutDirection.Ltr
    // Inherit is resolved against the ambient context before geometry runs; defensively degrade
    // to the leading side rather than failing if one slips through.
    PopupHorizontalAlignment.Inherit -> layoutDirection == LayoutDirection.Ltr
    PopupHorizontalAlignment.Auto -> {
        val maxRight = windowWidthPx - edgeMarginPx
        val spaceToRight = maxRight - anchor.left
        val spaceToLeft = anchor.right - edgeMarginPx
        when {
            spaceToRight >= panelWidthPx && spaceToLeft >= panelWidthPx -> layoutDirection == LayoutDirection.Ltr
            spaceToRight >= panelWidthPx -> true
            spaceToLeft >= panelWidthPx -> false
            else -> spaceToRight >= spaceToLeft
        }
    }
}

/**
 * Resolves the panel rectangle in window coordinates, clamped into the safe area.
 *
 * When [centeredRowOffsetPx] is non-null, aligns that viewport-relative row centre with the
 * anchor's vertical centre; otherwise opens from the anchor's top or bottom edge per [opensDown].
 */
internal fun resolvePanelRect(
    anchor: Rect,
    opensDown: Boolean,
    opensRight: Boolean,
    panelWidthPx: Float,
    panelHeightPx: Float,
    windowWidthPx: Float,
    windowHeightPx: Float,
    edgeMarginPx: Float,
    topMarginPx: Float = edgeMarginPx,
    bottomMarginPx: Float = edgeMarginPx,
    centeredRowOffsetPx: Float? = null,
): Rect {
    val clampedWidth = panelWidthPx.coerceIn(0f, safeContentWidthPx(windowWidthPx, edgeMarginPx))

    val preferredLeft = if (opensRight) anchor.left else anchor.right - clampedWidth
    val maxLeft = windowWidthPx - edgeMarginPx - clampedWidth
    val left = if (maxLeft >= edgeMarginPx) {
        preferredLeft.coerceIn(edgeMarginPx, maxLeft)
    } else {
        edgeMarginPx
    }
    val right = (left + clampedWidth).coerceAtMost(windowWidthPx - edgeMarginPx)

    val preferredTop = when {
        centeredRowOffsetPx != null -> (anchor.top + anchor.bottom) / 2f - centeredRowOffsetPx
        opensDown -> anchor.top
        else -> anchor.bottom - panelHeightPx
    }
    val maxTop = (windowHeightPx - bottomMarginPx - panelHeightPx).coerceAtLeast(topMarginPx)
    val top = preferredTop.coerceIn(topMarginPx, maxTop)

    return Rect(left, top, right, top + panelHeightPx)
}

/** Total content height for [rowCount] rows, excluding the scroll viewport. */
internal fun Density.contentHeightPx(rowCount: Int, metrics: PopupMetrics): Float {
    if (rowCount <= 0) return metrics.panelVerticalPadding.toPx() * 2f
    return metrics.panelVerticalPadding.toPx() * 2f +
        rowCount * metrics.rowHeight.toPx() +
        (rowCount - 1) * metrics.rowVerticalSpacing.toPx()
}

/**
 * Scroll offset that brings a row to the vertical centre of the viewport.
 *
 * Used by [PopupVerticalAlignment.Auto] with a selection, so the row sits mid-viewport before the
 * panel is positioned. Centring the row first means the panel's own centre also lands on the
 * anchor, which keeps the two independent of how far the list had to scroll.
 *
 * Returns 0 when the content is not scrollable, and clamps to [maxScrollPx] when the row is too
 * close to either end for exact centring.
 */
internal fun centeredScrollOffsetPx(
    rowCenterInContentPx: Float,
    viewportHeightPx: Float,
    maxScrollPx: Float,
): Float {
    if (maxScrollPx <= 0f) return 0f
    val target = rowCenterInContentPx - viewportHeightPx / 2f
    return target.coerceIn(0f, maxScrollPx)
}

/**
 * The single entry point for popup geometry.
 *
 * Everything downstream consumes these values verbatim; no rendering code performs its own
 * measurement or direction resolution.
 *
 * @param anchor The collapsed surface bounds in window coordinates.
 * @param windowSize The window size in pixels. Supplied explicitly so the geometry never depends
 *  on the constraints of whichever host happens to be composing the panel.
 * @param rowCount Number of options.
 * @param selectedIndex Index of the selected option, or null when nothing is selected.
 * @param width Strategy for resolving the panel width.
 * @param maxHeight Strategy for capping the panel height.
 * @param verticalAlignment Vertical placement. [PopupVerticalAlignment.Auto] centres the selected
 *  row when [selectedIndex] is non-null and otherwise compares the room on each side.
 * @param horizontalAlignment Horizontal placement.
 * @param measuredSections Per-section intrinsic widths measured by the panel layout when
 *  [PopupWidth.Wrap] or count slots are used, or null before they have been measured.
 */
internal fun resolvePlacement(
    anchor: Rect,
    windowSize: IntSize,
    rowCount: Int,
    selectedIndex: Int?,
    width: PopupWidth,
    maxHeight: PopupMaxHeight,
    verticalAlignment: PopupVerticalAlignment,
    horizontalAlignment: PopupHorizontalAlignment,
    metrics: PopupMetrics,
    layoutDirection: LayoutDirection,
    density: Density,
    measuredSections: RowSectionWidths? = null,
    safeDrawingTopPx: Float = 0f,
    safeDrawingBottomPx: Float = 0f,
): PanelPlacement = with(density) {
    val px = metrics.toPx(density)
    val windowWidthPx = windowSize.width.toFloat()
    val windowHeightPx = windowSize.height.toFloat()
    val edgeMarginPx = px.edgeMarginPx
    // Per-side vertical margins: the safe-drawing insets (status/navigation bars) apply on top of
    // the plain margin, which stays as the floor.
    val topMarginPx = maxOf(edgeMarginPx, safeDrawingTopPx)
    val bottomMarginPx = maxOf(edgeMarginPx, safeDrawingBottomPx)
    val rowHeightPx = px.rowHeightPx
    val rowSpacingPx = px.rowSpacingPx
    val panelPaddingPx = px.panelPaddingPx

    val maxAllowedWidthPx = safeContentWidthPx(windowWidthPx, edgeMarginPx)
    val resolvedWidthPx = when (width) {
        PopupWidth.MatchAnchor -> anchor.width.coerceIn(0f, maxAllowedWidthPx)
        is PopupWidth.Fixed -> width.width.toPx().coerceIn(0f, maxAllowedWidthPx)
        PopupWidth.Wrap -> {
            // Sections, not rows, are the unit of width now: the panel must fit the widest
            // content section and the widest count section side by side, not merely the widest
            // single row — otherwise the aligned count column could not start at a shared offset.
            val fallback = measuredSections
                ?.totalWidthPx(px.horizontalPaddingPx, px.countSpacingPx)
                ?: anchor.width
            val minWidthPx = anchor.width.coerceAtMost(maxAllowedWidthPx)
            fallback.coerceIn(minWidthPx, maxAllowedWidthPx)
        }
    }

    val rawContentHeightPx = contentHeightPx(rowCount, metrics)
    val maxHeightPx = when (maxHeight) {
        is PopupMaxHeight.Fixed -> maxHeight.height.toPx()
        is PopupMaxHeight.Fraction -> windowHeightPx * maxHeight.fraction
    }
    // Cap height to the vertical safe area so large explicit maxHeights or heavy system insets
    // (e.g. navigation bars / IME) cannot push the panel off-screen or cut off trailing rows.
    val safeHeightPx = (windowHeightPx - topMarginPx - bottomMarginPx).coerceAtLeast(0f)
    val panelHeightPx = rawContentHeightPx
        .coerceAtMost(minOf(maxHeightPx, safeHeightPx))
        .coerceAtLeast(0f)

    // Auto centres the panel only when an active selection exists; menu-style popups
    // (selectedIndex == null) compare room above and below instead.
    val wantsCentered = verticalAlignment == PopupVerticalAlignment.Auto && selectedIndex != null
    val maxScrollPx = (rawContentHeightPx - panelHeightPx).coerceAtLeast(0f)

    // Step 1: scroll. The selected row is brought to the viewport centre when centring, or just
    // into view otherwise. Resolving the scroll before the panel rectangle is what keeps the row's
    // final position and the panel's position consistent for long, scrollable lists.
    val selectedRowCenterInContentPx = selectedIndex?.let {
        rowTopInContentPx(it, rowHeightPx, rowSpacingPx, panelPaddingPx) + rowHeightPx / 2f
    }

    val initialScrollPx = when {
        selectedRowCenterInContentPx == null -> 0f
        wantsCentered -> centeredScrollOffsetPx(
            rowCenterInContentPx = selectedRowCenterInContentPx,
            viewportHeightPx = panelHeightPx,
            maxScrollPx = maxScrollPx,
        )
        else -> scrollDeltaToRevealRow(
            rowTopPx = selectedRowCenterInContentPx - rowHeightPx / 2f,
            rowHeightPx = rowHeightPx,
            viewportHeightPx = panelHeightPx,
            panelPaddingPx = panelPaddingPx,
            scrollOffsetPx = 0f,
            maxScrollPx = maxScrollPx,
        )
    }

    // Step 2: which sides the panel opens from, used for placement and the staggered row reveal.
    // The two axes resolve independently, so a panel can open, say, downward while hugging the
    // trailing edge.
    val opensDown = resolveVerticalOpenDown(
        vertical = verticalAlignment,
        anchor = anchor,
        panelHeightPx = panelHeightPx,
        windowHeightPx = windowHeightPx,
        topMarginPx = topMarginPx,
        bottomMarginPx = bottomMarginPx,
    )
    val opensRight = resolveHorizontalOpensRight(
        horizontal = horizontalAlignment,
        anchor = anchor,
        panelWidthPx = resolvedWidthPx,
        windowWidthPx = windowWidthPx,
        edgeMarginPx = edgeMarginPx,
        layoutDirection = layoutDirection,
    )

    // Step 3: position, derived from where the selected row actually ended up after scrolling.
    val centeredOffsetPx = if (wantsCentered) {
        (selectedRowCenterInContentPx ?: 0f) - initialScrollPx
    } else {
        null
    }
    val panelRect = resolvePanelRect(
        anchor = anchor,
        opensDown = opensDown,
        opensRight = opensRight,
        panelWidthPx = resolvedWidthPx,
        panelHeightPx = panelHeightPx,
        windowWidthPx = windowWidthPx,
        windowHeightPx = windowHeightPx,
        edgeMarginPx = edgeMarginPx,
        topMarginPx = topMarginPx,
        bottomMarginPx = bottomMarginPx,
        centeredRowOffsetPx = centeredOffsetPx,
    )

    PanelPlacement(
        panelRect = panelRect,
        opensDown = opensDown,
        opensRight = opensRight,
        maxScrollPx = maxScrollPx,
        initialScrollPx = initialScrollPx,
    )
}
