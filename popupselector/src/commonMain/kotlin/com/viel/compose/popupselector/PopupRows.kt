package com.viel.compose.popupselector

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt

/**
 * The resting collapsed button: an outlined surface showing the current selection, or a custom
 * [collapsedContent] for menu-style usage, plus a chevron.
 *
 * The chevron here is the resting-state icon; during the morph the anchor is hidden and the single
 * animated instance drawn by the morph surface takes over, so the icon never double-draws.
 *
 * Pressing the trigger shows the selection highlight immediately — the same indicator the panel
 * uses, covering the chip's visual rect only, not the surrounding touch target. On pointer
 * platforms hovering shows the same fill, fading in and out over
 * [PopupTiming.anchorHighlightFadeMillis]. That is exactly the rectangle the flying highlight
 * starts from when the panel opens, so the press feedback hands over seamlessly. On the way back
 * the flying highlight fades across the whole collapse and is already gone at the handover, so the
 * resting trigger never has to carry it.
 */
@Composable
internal fun CollapsedAnchor(
    items: List<PopupItem>,
    selectedIndex: Int?,
    collapsedContent: (@Composable RowScope.() -> Unit)?,
    style: PopupStyle,
    expanded: Boolean,
    surface: PopupSurface,
    focusRequester: FocusRequester,
    onClick: () -> Unit,
    onPrewarmIntent: (() -> Unit)?,
    onVisualBoundsMeasured: (Rect) -> Unit,
) {
    val metrics = style.metrics
    val colors = style.colors
    val sizeAnimationSpec = remember(style.animationSpec) {
        deriveSizeAnimationSpec(style.animationSpec)
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    // Press shows the highlight at once; on desktop the same fill doubles as hover feedback, so
    // entering/leaving with the pointer is the fade path. On release the panel takes over and the
    // anchor is hidden before any fade is visible — the fade-out only plays for canceled presses
    // and unhover.
    val highlight by animateFloatAsState(
        targetValue = if (pressed || hovered) 1f else 0f,
        animationSpec = tween(durationMillis = style.timing.anchorHighlightFadeMillis),
        label = "collapsedHoverHighlight",
    )

    // The outer box is the hit area and inherits any minimum width the caller forces (a
    // fillMaxWidth root propagates it here), forwarding that minimum so the visible chip fills it
    // too — the visual must never be smaller than the hit area.
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = metrics.rowHeight)
            .focusRequester(focusRequester)
            .prewarmOnIntent(onPrewarmIntent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.DropdownList,
                onClick = onClick,
            )
            .semantics {
                stateDescription = if (expanded) "Expanded" else "Collapsed"
            },
        contentAlignment = Alignment.CenterStart,
        propagateMinConstraints = true,
    ) {
        surface.Anchor(
            modifier = Modifier
                // Outside animateContentSize, so the tracked rect is the animating node's
                // bounds — the size the morph should land on.
                .trackAnchorBounds(onVisualBoundsMeasured)
                .requiredHeight(metrics.collapsedHeight),
        ) {
            Row(
                modifier = Modifier
                    // Press feedback fills the visual chip bounds directly; the surface clips it
                    // to whatever corner geometry the active material defines.
                    .drawBehind {
                        if (highlight > 0f) {
                            val base = focusedRowHighlightColor(style)
                            drawRect(color = base.copy(alpha = base.alpha * highlight))
                        }
                    }
                    // Placed inside the shell so animateContentSize's built-in clipToBounds never
                    // clips outer shadows or clipShell=false halos; the outer Box wraps this
                    // animated size so trackAnchorBounds still observes the live animating bounds.
                    .animateContentSize(animationSpec = sizeAnimationSpec)
                    .padding(
                        start = metrics.chevronLeadingPadding,
                        end = metrics.horizontalPadding,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(metrics.chevronLeadingPadding),
            ) {
                // Resting-state chevron. It fills the same slot the morph surface's animated chevron
                // lands in, so the handover at the end of the collapse is pixel-aligned; the surface
                // is unmounted once the morph finishes, so the two never draw at the same time.
                Icon(
                    imageVector = PopupIcons.ChevronDown,
                    contentDescription = null,
                    modifier = Modifier.size(metrics.chevronSize),
                    tint = colors.content,
                )

                if (collapsedContent != null) {
                    CompositionLocalProvider(LocalContentColor provides colors.content) {
                        Row(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .then(marqueeModifier(style.autoMarquee)),
                            verticalAlignment = Alignment.CenterVertically,
                            content = collapsedContent,
                        )
                    }
                } else {
                    val item = selectedIndex?.let(items::getOrNull)
                    if (item != null) {
                        PopupRowBody(
                            item = item,
                            contentColor = colors.content,
                            metrics = metrics,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .then(if (item.enabled) Modifier else Modifier.disabledLook(metrics)),
                            autoMarquee = style.autoMarquee,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Shared row body: the caller's content slot plus the optional trailing count slot.
 *
 * The content color is provided once so callers do not need to thread it through their own slots.
 * The content row is weighted (without filling) so a count hugs the trailing edge whenever the row
 * is given more width than its content needs.
 */
@Composable
internal fun PopupRowBody(
    item: PopupItem,
    contentColor: Color,
    metrics: PopupMetrics,
    modifier: Modifier = Modifier,
    autoMarquee: Boolean = true,
) {
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.countSpacing),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .then(marqueeModifier(autoMarquee)),
                verticalAlignment = Alignment.CenterVertically,
                content = item.content,
            )
            // The count slot shares the row scope so it can align and weight like the content.
            item.count?.let { count -> count() }
        }
    }
}

/**
 * How a panel row's content and count sections are laid out.
 *
 * @see PopupRowContent
 */
@Immutable
internal sealed interface RowSectionLayout {
    /** A resting row: both slots occupy the shared section widths measured across all items. */
    data object Static : RowSectionLayout

    /**
     * The flying selected row: the content section interpolates from the item's own width — the
     * trigger's concatenated layout — to the shared width, so the count lands exactly where the
     * anchor and the list row each put it at the two handovers. A static layout would offset one
     * of them for every item that is not the widest.
     *
     * @param itemIndex Index of the item into the sections' per-item width lists.
     * @param morphFraction The morph progress provider, read during layout.
     * @param collapsedContentWidthPx The trigger's content-box width, when known. A label longer
     *   than that is clamped by the trigger itself (count pinned to the trailing edge), so the
     *   interpolation must start from the clamped width too — starting from the natural width
     *   would place the count far outside the surface mid-morph and visibly jump it at the
     *   handover. Null falls back to the item's natural width.
     * @param rowContentWidthPx The panel row's content-box width — the flying row's landing
     *   width. The count's flight interpolates linearly between the two boxes; deriving it from
     *   the *current* container width instead makes the path dip inward while the container is
     *   still narrower than the row it is growing into. Null keeps that container-coupled path.
     */
    data class Flying(
        val itemIndex: Int,
        val morphFraction: () -> Float,
        val rowContentWidthPx: Float,
        val collapsedContentWidthPx: (() -> Float)? = null,
    ) : RowSectionLayout
}

/**
 * The in-panel row body: full width with the content and count slots laid out as justified
 * sections.
 *
 * When [sections] is supplied, both slots occupy their shared section width — measured as the
 * per-slot maximum across all items — with the content section hugging the start edge and the
 * count section pinned to the trailing edge.
 */
@Composable
internal fun PopupRowContent(
    item: PopupItem,
    contentColor: Color,
    metrics: PopupMetrics,
    autoMarquee: Boolean = true,
    sections: RowSectionWidths? = null,
    layout: RowSectionLayout = RowSectionLayout.Static,
) {
    if (sections == null) {
        PopupRowBody(
            item = item,
            contentColor = contentColor,
            metrics = metrics,
            modifier = Modifier.fillMaxWidth(),
            autoMarquee = autoMarquee,
        )
        return
    }

    val density = LocalDensity.current
    val contentWidth = with(density) { sections.contentWidthPx.toDp() }
    val countWidth = with(density) { sections.countWidthPx.toDp() }
    val flying = (layout as? RowSectionLayout.Flying)
        ?.takeIf { sections.itemContentWidthsPx.getOrNull(it.itemIndex) != null }

    val contentSectionModifier = if (flying != null) {
        val ownContentPx = sections.itemContentWidthsPx[flying.itemIndex]
        val reservedCountPx = if (item.count != null) {
            with(density) { metrics.countSpacing.toPx() } +
                (sections.itemCountWidthsPx.getOrNull(flying.itemIndex) ?: 0f)
        } else {
            0f
        }
        val shared = sections.contentWidthPx
        Modifier.layout { measurable, _ ->
            val fraction = flying.morphFraction().coerceIn(0f, 1f)
            val collapsedWidthPx = flying.collapsedContentWidthPx?.invoke()
            val startPx = if (collapsedWidthPx != null) {
                minOf(ownContentPx, (collapsedWidthPx - reservedCountPx).coerceAtLeast(0f))
            } else {
                ownContentPx
            }
            val width = lerp(startPx, shared, fraction).roundToInt().coerceAtLeast(0)
            val placeable = measurable.measure(Constraints.fixedWidth(width))
            layout(width, placeable.height) { placeable.placeRelative(0, 0) }
        }
    } else {
        Modifier.width(contentWidth)
    }

    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = contentSectionModifier.then(marqueeModifier(autoMarquee)),
                verticalAlignment = Alignment.CenterVertically,
                content = item.content,
            )
            item.count?.let { count ->
                Spacer(modifier = Modifier.width(metrics.countSpacing))
                if (flying != null) {
                    val shared = sections.contentWidthPx
                    val ownCount = sections.itemCountWidthsPx.getOrNull(flying.itemIndex) ?: 0f
                    val countSpacingPx = with(density) { metrics.countSpacing.toPx() }
                    Row(
                        modifier = Modifier.layout { measurable, constraints ->
                            val fraction = flying.morphFraction().coerceIn(0f, 1f)
                            val x = fraction * (flying.rowContentWidthPx - ownCount - countSpacingPx - shared)
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                placeable.placeRelative(x.roundToInt(), 0)
                            }
                        },
                        verticalAlignment = Alignment.CenterVertically,
                        content = count,
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                    Row(
                        modifier = Modifier.width(countWidth),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                        content = count,
                    )
                }
            }
        }
    }
}

/** Marquee behavior for overflowing row content. */
private fun marqueeModifier(enabled: Boolean): Modifier =
    if (enabled) {
        Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1000)
    } else {
        Modifier
    }

/** Dims a row to the standard disabled opacity without changing its layout. */
private fun Modifier.disabledLook(metrics: PopupMetrics): Modifier =
    this.graphicsLayer { alpha = metrics.disabledAlpha }

/**
 * The selection/keyboard-cursor highlight: a translucent rounded fill using [PopupMetrics.rowCorner]
 * independently of the outer surface's corner radius.
 */
internal fun Modifier.focusedRowBackground(
    style: PopupStyle,
    shape: Shape,
): Modifier = this.background(color = focusedRowHighlightColor(style), shape = shape)

/** The [focusedRowBackground] fill, exposed so draw-based callers can reuse the same colour. */
internal fun focusedRowHighlightColor(style: PopupStyle): Color =
    style.colors.content.copy(alpha = 0.12f)

/**
 * The selected row's content colour: the palette's [PopupColors.activeContent] when specified, else
 * [PopupColors.content]. Applied through `LocalContentColor`, so it covers the whole row content —
 * the label and the count slot alike — while the highlight pill stays [focusedRowHighlightColor].
 */
internal fun selectedRowContentColor(style: PopupStyle): Color =
    if (style.colors.activeContent.isSpecified) style.colors.activeContent else style.colors.content

/** [alpha] dimmed by the standard disabled opacity unless [item] is enabled. */
internal fun revealAlphaFor(item: PopupItem, alpha: Float, metrics: PopupMetrics): Float =
    if (item.enabled) alpha else alpha * metrics.disabledAlpha

/**
 * Observes press, pointer enter, and keyboard focus ahead of `clickable` without allocating a
 * pointer coroutine or consuming events.
 */
private fun Modifier.prewarmOnIntent(onIntent: (() -> Unit)?): Modifier =
    if (onIntent != null) this then PrewarmIntentElement(onIntent) else this

private data class PrewarmIntentElement(
    val onIntent: () -> Unit,
) : ModifierNodeElement<PrewarmIntentNode>() {
    override fun create(): PrewarmIntentNode = PrewarmIntentNode(onIntent)

    override fun update(node: PrewarmIntentNode) {
        node.onIntent = onIntent
    }
}

private class PrewarmIntentNode(
    var onIntent: () -> Unit,
) : Modifier.Node(), PointerInputModifierNode, FocusEventModifierNode {
    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (
            pass == PointerEventPass.Initial &&
            (pointerEvent.type == PointerEventType.Press || pointerEvent.type == PointerEventType.Enter)
        ) {
            onIntent()
        }
    }

    override fun onCancelPointerInput() = Unit

    override fun onFocusEvent(focusState: FocusState) {
        if (focusState.isFocused) {
            onIntent()
        }
    }
}
