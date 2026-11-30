package com.viel.compose.popupselector

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt

/**
 * The flying selected row's interpolation geometry, precomputed per panel placement.
 *
 * Panel-space landing bounds and scroll-clamp limits are fixed per placement, while the trigger
 * [anchor] is supplied at read time so collapsing animations track a live resizing trigger in the
 * `Layout` phase without recomposing the panel tree.
 */
internal class FlyingRowGeometry private constructor(
    private val slotLeft: Float,
    private val slotRight: Float,
    private val slotBaseTop: Float,
    private val slotMinTop: Float,
    private val slotMaxTop: Float,
    private val rowHeightPx: Float,
    private val rowHorizontalPaddingPx: Float,
    private val collapsedHeightPx: Float,
    private val chevronBlockPx: Float,
    private val layoutDirection: LayoutDirection,
) {
    /** Width of the content box in its row slot — the landing width. Scroll-independent. */
    val rowContentWidthPx: Float = slotRight - slotLeft - rowHorizontalPaddingPx * 2f

    /** Trigger's content-box rectangle for [anchor]. */
    fun collapsedContentRect(anchor: Rect): Rect {
        val srcTop = anchor.top + (anchor.height - collapsedHeightPx) / 2f
        return when (layoutDirection) {
            LayoutDirection.Ltr -> Rect(
                left = anchor.left + chevronBlockPx,
                top = srcTop,
                right = anchor.right - rowHorizontalPaddingPx,
                bottom = srcTop + collapsedHeightPx,
            )
            LayoutDirection.Rtl -> Rect(
                left = anchor.left + rowHorizontalPaddingPx,
                top = srcTop,
                right = anchor.right - chevronBlockPx,
                bottom = srcTop + collapsedHeightPx,
            )
        }
    }

    /** Width of the content box at the trigger for [anchor]. */
    fun collapsedContentWidthPx(anchor: Rect): Float = collapsedContentRect(anchor).width

    /** The row's slot rectangle at [scrollOffsetPx], clamped into the panel's padded area. */
    private fun slotRect(scrollOffsetPx: Float): Rect {
        val top = (slotBaseTop - scrollOffsetPx).coerceIn(slotMinTop, slotMaxTop)
        return Rect(slotLeft, top, slotRight, top + rowHeightPx)
    }

    /** Full-row rectangle carried by the highlight: whole trigger at `0`, whole row slot at `1`. */
    fun containerRect(anchor: Rect, fraction: Float, scrollOffsetPx: Float): Rect =
        lerpRect(anchor, slotRect(scrollOffsetPx), fraction)

    /** Content-box rectangle: the trigger's content box at `0`, the inset row slot at `1`. */
    fun contentRect(anchor: Rect, fraction: Float, scrollOffsetPx: Float): Rect {
        val slot = slotRect(scrollOffsetPx)
        val target = Rect(
            left = slot.left + rowHorizontalPaddingPx,
            top = slot.top,
            right = slot.right - rowHorizontalPaddingPx,
            bottom = slot.top + rowHeightPx,
        )
        return lerpRect(collapsedContentRect(anchor), target, fraction)
    }

    companion object {
        /** Derives panel-side flying row geometry for option [index] inside [panelRect]. */
        fun of(
            panelRect: Rect,
            index: Int,
            px: PopupMetricsPx,
            layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        ): FlyingRowGeometry {
            val minimumTop = panelRect.top + px.panelPaddingPx
            return FlyingRowGeometry(
                slotLeft = panelRect.left,
                slotRight = panelRect.right,
                slotBaseTop = panelRect.top +
                    rowTopInContentPx(index, px.rowHeightPx, px.rowSpacingPx, px.panelPaddingPx),
                slotMinTop = minimumTop,
                slotMaxTop = (panelRect.bottom - px.panelPaddingPx - px.rowHeightPx)
                    .coerceAtLeast(minimumTop),
                rowHeightPx = px.rowHeightPx,
                rowHorizontalPaddingPx = px.horizontalPaddingPx,
                collapsedHeightPx = px.collapsedHeightPx,
                chevronBlockPx = px.chevronBlockPx,
                layoutDirection = layoutDirection,
            )
        }
    }
}

/**
 * The flying selected row's content colour at a morph [fraction].
 */
internal fun flyingRowContentColor(style: PopupStyle, fraction: Float): Color =
    lerp(style.colors.content, selectedRowContentColor(style), fraction.coerceIn(0f, 1f))

/**
 * The selected row, drawn as an independent child that flies from the collapsed button into its
 * computed in-list slot.
 */
@Composable
internal fun FlyingSelectedRow(
    item: PopupItem,
    selectedIndex: Int,
    expanded: Boolean,
    placement: PanelPlacement,
    liveAnchor: () -> Rect,
    fractionProvider: () -> Float,
    style: PopupStyle,
    px: PopupMetricsPx,
    collapsedCorner: Dp,
    sections: RowSectionWidths?,
    layoutDirection: LayoutDirection,
    scrollState: ScrollState,
) {
    val metrics = style.metrics
    val density = LocalDensity.current
    val rawCollapsedCornerPx = with(density) { collapsedCorner.toPx() }
    val rawExpandedCornerPx = px.rowCornerPx

    val panelRect = placement.panelRect
    val rowSlotSize = Size(panelRect.width, px.rowHeightPx)

    val geometry = remember(panelRect, selectedIndex, px, layoutDirection) {
        FlyingRowGeometry.of(
            panelRect = panelRect,
            index = selectedIndex,
            px = px,
            layoutDirection = layoutDirection,
        )
    }

    Box(
        modifier = Modifier
            .clearAndSetSemantics { }
            .graphicsLayer {
                val base = if (fractionProvider() < MorphCompleteThreshold) 1f else 0f
                alpha = revealAlphaFor(item, base, metrics)
            }
            .layout { measurable, constraints ->
                val anchor = liveAnchor()
                val f = fractionProvider().coerceIn(0f, 1f)
                val container = geometry.containerRect(anchor, f, scrollState.value.toFloat())
                val origin = surfaceOrigin(anchor, panelRect, f)
                val w = container.width.roundToInt().coerceAtLeast(0)
                val h = container.height.roundToInt().coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(
                        (container.left - origin.x).roundToInt(),
                        (container.top - origin.y).roundToInt(),
                    )
                }
            },
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    val f = fractionProvider().coerceIn(0f, 1f)
                    val alpha = if (expanded) 1f else f
                    if (alpha > 0f) {
                        val base = focusedRowHighlightColor(style)
                        val cornerPx = effectiveCornerPx(
                            resolvedMorphCornerPx(
                                rawCollapsedCornerPx = rawCollapsedCornerPx,
                                rawExpandedCornerPx = rawExpandedCornerPx,
                                anchorSize = liveAnchor().size,
                                panelSize = rowSlotSize,
                                fraction = f,
                            ),
                            size,
                        )
                        drawRoundRect(
                            color = base.copy(alpha = base.alpha * alpha),
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                        )
                    }
                },
        )

        FlyingRowContentSlot(
            item = item,
            selectedIndex = selectedIndex,
            style = style,
            sections = sections,
            geometry = geometry,
            liveAnchor = liveAnchor,
            fractionProvider = fractionProvider,
            scrollState = scrollState,
        )
    }
}

@Composable
private fun FlyingRowContentSlot(
    item: PopupItem,
    selectedIndex: Int,
    style: PopupStyle,
    sections: RowSectionWidths?,
    geometry: FlyingRowGeometry,
    liveAnchor: () -> Rect,
    fractionProvider: () -> Float,
    scrollState: ScrollState,
) {
    val targetColor = selectedRowContentColor(style)
    val contentColor = if (targetColor == style.colors.content) {
        targetColor
    } else {
        flyingRowContentColor(style, fractionProvider())
    }
    val flyingLayout = remember(selectedIndex, fractionProvider, geometry, liveAnchor) {
        RowSectionLayout.Flying(
            itemIndex = selectedIndex,
            morphFraction = fractionProvider,
            rowContentWidthPx = geometry.rowContentWidthPx,
            collapsedContentWidthPx = { geometry.collapsedContentWidthPx(liveAnchor()) },
        )
    }

    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val anchor = liveAnchor()
                val f = fractionProvider().coerceIn(0f, 1f)
                val scrollOffsetPx = scrollState.value.toFloat()
                val container = geometry.containerRect(anchor, f, scrollOffsetPx)
                val content = geometry.contentRect(anchor, f, scrollOffsetPx)
                val w = content.width.roundToInt().coerceAtLeast(0)
                val h = content.height.roundToInt().coerceAtLeast(0)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(
                        (content.left - container.left).roundToInt(),
                        (content.top - container.top).roundToInt(),
                    )
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        PopupRowContent(
            item = item,
            contentColor = contentColor,
            metrics = style.metrics,
            autoMarquee = style.autoMarquee,
            sections = sections,
            layout = flyingLayout,
        )
    }
}
