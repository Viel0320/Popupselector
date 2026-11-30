package com.viel.compose.popupselector

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Hosts the morphing shell ([PopupSurface.Panel]) together with the chevron, scrollable option
 * list, and flying selected row inside it.
 *
 * Every visual layer derives its geometry from a single [PanelPlacement] and a single morph
 * fraction, so the surface, rows and flying selection can never disagree about where things are.
 */
@Composable
internal fun PopupMorphSurface(
    expanded: Boolean,
    placement: PanelPlacement,
    liveAnchor: () -> Rect,
    px: PopupMetricsPx,
    context: PanelContext,
    sections: RowSectionWidths?,
) {
    val style = context.style
    val metrics = style.metrics
    val timing = style.timing
    val colors = style.colors
    val items = context.items
    val selectedIndex = context.selectedIndex

    val fractionProvider = context.morph.provider()
    // Seed directly with initialScrollPx so initially-expanded lists draw at the selected row on frame 0.
    val scrollState = rememberScrollState(initial = placement.initialScrollPx.roundToInt())
    val coroutineScope = rememberCoroutineScope()

    // Keyboard cursor, independent of the selection so arrow keys can preview without committing.
    val cursor = remember(items) { PopupKeyboardCursor(items, selectedIndex) }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(expanded) {
        if (expanded) focusRequester.requestFocus()
    }
    DisposableEffect(context.morph) {
        onDispose { context.morph.panelHasFocus = false }
    }

    /** Moves the keyboard cursor and scrolls just enough to keep it visible. */
    fun moveFocus(moveDown: Boolean) {
        coroutineScope.launch {
            val next = cursor.move(items, moveDown) ?: return@launch
            val deltaPx = scrollDeltaToReveal(
                index = next,
                rowHeightPx = px.rowHeightPx,
                rowSpacingPx = px.rowSpacingPx,
                panelPaddingPx = px.panelPaddingPx,
                viewportHeightPx = placement.panelRect.height,
                scrollOffsetPx = scrollState.value.toFloat(),
                maxScrollPx = placement.maxScrollPx,
            ) ?: return@launch
            scrollState.animateScrollBy(deltaPx)
        }
    }

    val panelRect = placement.panelRect

    val panelModifier = Modifier
        .focusRequester(focusRequester)
        .onFocusChanged { context.morph.panelHasFocus = it.hasFocus }
        .focusTarget()
        .onKeyEvent { event ->
            // Ignore keyboard input while collapsing so fading rows cannot be re-activated.
            if (!expanded || event.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (event.key) {
                Key.DirectionDown -> {
                    moveFocus(moveDown = true)
                    true
                }
                Key.DirectionUp -> {
                    moveFocus(moveDown = false)
                    true
                }
                Key.Tab -> {
                    moveFocus(moveDown = !event.isShiftPressed)
                    true
                }
                Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                    cursor.activatable(items)?.let { index ->
                        context.onSelect(index)
                        context.onDismiss()
                    }
                    true
                }
                Key.Escape, Key.Back -> {
                    context.onDismiss()
                    true
                }
                else -> false
            }
        }
        .layout { measurable, _ ->
            val f = fractionProvider().coerceIn(0f, 1f)
            val rect = lerpRect(liveAnchor(), panelRect, f)
            val w = rect.width.roundToInt().coerceAtLeast(0)
            val h = rect.height.roundToInt().coerceAtLeast(0)
            val placeable = measurable.measure(Constraints.fixed(w, h))
            layout(w, h) {
                placeable.place(rect.left.roundToInt(), rect.top.roundToInt())
            }
        }

    val surface = context.surface
    val rowHighlightShape = remember(metrics.rowCorner) {
        RoundedCornerShape(metrics.rowCorner)
    }
    val anchorSizeProvider = remember(liveAnchor) { { liveAnchor().size } }
    val visibilityProvider = remember(context.morph) { { context.morph.isVisible } }
    val layoutDirection = LocalLayoutDirection.current

    surface.Panel(
        modifier = panelModifier,
        fraction = fractionProvider,
        anchorSize = anchorSizeProvider,
        panelSize = panelRect.size,
        visible = visibilityProvider,
    ) {
        PopupChevron(
            liveAnchor = liveAnchor,
            panelRect = panelRect,
            fractionProvider = fractionProvider,
            metrics = metrics,
            timing = timing,
            contentColor = colors.content,
            chevronLeadingPaddingPx = px.chevronLeadingPaddingPx,
            chevronSizePx = px.chevronSizePx,
            layoutDirection = layoutDirection,
        )

        PopupOptionList(
            expanded = expanded,
            items = items,
            selectedIndex = selectedIndex,
            focusedIndex = cursor.index,
            focusIndicatorVisible = selectedIndex != null || cursor.engaged,
            placement = placement,
            fractionProvider = fractionProvider,
            scrollState = scrollState,
            style = style,
            px = px,
            rowHighlightShape = rowHighlightShape,
            sections = sections,
            onSelect = context.onSelect,
            onDismiss = context.onDismiss,
        )

        if (selectedIndex != null) {
            FlyingSelectedRow(
                item = items[selectedIndex],
                selectedIndex = selectedIndex,
                expanded = expanded,
                placement = placement,
                liveAnchor = liveAnchor,
                fractionProvider = fractionProvider,
                style = style,
                px = px,
                collapsedCorner = surface.collapsed.corner,
                sections = sections,
                layoutDirection = layoutDirection,
                scrollState = scrollState,
            )
        }
    }
}

/**
 * The chevron, drawn once and positioned continuously between its collapsed and expanded slots.
 *
 * Rendering a single instance avoids the positional jump that occurs when the collapsed anchor and
 * the expanded surface each draw their own copy and rely on matching constants to stay aligned.
 */
@Composable
private fun PopupChevron(
    liveAnchor: () -> Rect,
    panelRect: Rect,
    fractionProvider: () -> Float,
    metrics: PopupMetrics,
    timing: PopupTiming,
    contentColor: Color,
    chevronLeadingPaddingPx: Float,
    chevronSizePx: Float,
    layoutDirection: LayoutDirection,
) {
    Box(
        modifier = Modifier
            .clearAndSetSemantics { }
            .graphicsLayer {
                val f = fractionProvider().coerceIn(0f, 1f)
                val span = timing.chevronFadeSpan
                alpha = if (span <= 0f) 0f else (1f - f / span).coerceIn(0f, 1f)
            }
            .layout { measurable, constraints ->
                val anchor = liveAnchor()
                val f = fractionProvider().coerceIn(0f, 1f)
                val origin = surfaceOrigin(anchor, panelRect, f)
                val iconLeft = when (layoutDirection) {
                    LayoutDirection.Ltr -> anchor.left + chevronLeadingPaddingPx
                    LayoutDirection.Rtl -> anchor.right - chevronLeadingPaddingPx - chevronSizePx
                }
                val iconTop = anchor.top + (anchor.height - chevronSizePx) / 2f
                val placeable = measurable.measure(
                    Constraints.fixed(chevronSizePx.roundToInt(), chevronSizePx.roundToInt()),
                )
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(
                        (iconLeft - origin.x).roundToInt(),
                        (iconTop - origin.y).roundToInt(),
                    )
                }
            },
    ) {
        Icon(
            imageVector = PopupIcons.ChevronDown,
            contentDescription = null,
            modifier = Modifier.height(metrics.chevronSize),
            tint = contentColor,
        )
    }
}

/**
 * The scrollable option list.
 *
 * Rows are laid out at their natural content height; their on-screen position during the morph is
 * controlled entirely by alpha and translation, never by the layout, so the list geometry stays
 * stable while the surface around it animates.
 */
@Composable
private fun PopupOptionList(
    expanded: Boolean,
    items: List<PopupItem>,
    selectedIndex: Int?,
    focusedIndex: Int,
    focusIndicatorVisible: Boolean,
    placement: PanelPlacement,
    fractionProvider: () -> Float,
    scrollState: ScrollState,
    style: PopupStyle,
    px: PopupMetricsPx,
    rowHighlightShape: Shape,
    sections: RowSectionWidths?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val metrics = style.metrics
    val timing = style.timing
    val rowEnterTranslationPx = px.rowEnterTranslationPx

    // Adopt the placement's scroll offset once per expansion: the geometry resolved when the panel
    // opened assumed this offset, so the list has to start there for the flying selected row and
    // the real rows to agree. Re-adopting on every placement change would yank the user's scroll
    // position on a window resize, and relaunch per frame while the collapsing panel tracks the
    // live anchor — so later changes never overwrite the user's scroll.
    LaunchedEffect(expanded) {
        if (expanded) {
            val target = placement.initialScrollPx.roundToInt()
            if (scrollState.value != target) scrollState.scrollTo(target)
        }
    }

    // No explicit height: the morph surface measures this list with the surface's own size, so the
    // scroll viewport grows and shrinks with the morph and settles on the panel height when open.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .padding(vertical = metrics.panelVerticalPadding),
        verticalArrangement = Arrangement.spacedBy(metrics.rowVerticalSpacing),
    ) {
        items.forEachIndexed { index, item ->
            key(item.key ?: index) {
                val isSelected = index == selectedIndex
                // The focus highlight doubles as the selection indicator before the handover, so
                // with no selection it stays hidden until the keyboard cursor actually moves.
                val isFocused = index == focusedIndex && focusIndicatorVisible
                val orderFromOrigin = if (placement.opensDown) index else items.lastIndex - index

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(metrics.rowHeight)
                        .graphicsLayer {
                            val f = fractionProvider().coerceIn(0f, 1f)
                            val baseAlpha = revealAlpha(
                                fraction = f,
                                expanded = expanded,
                                isSelected = isSelected,
                                orderFromOrigin = orderFromOrigin,
                                timing = timing,
                            )
                            if (!isSelected && expanded) {
                                val eased = revealProgress(
                                    fraction = f,
                                    orderFromOrigin = orderFromOrigin,
                                    timing = timing,
                                    easing = FastOutSlowInEasing,
                                )
                                val dir = if (placement.opensDown) 1f else -1f
                                translationY = (1f - eased) * rowEnterTranslationPx * dir
                            }
                            alpha = revealAlphaFor(item, baseAlpha, metrics)
                        }
                        // While collapsing, the fading rows leave the accessibility tree with
                        // the surface; once collapsed the surface unmounts entirely.
                        .then(if (expanded) Modifier else Modifier.clearAndSetSemantics { })
                        .selectable(
                            selected = isSelected,
                            enabled = expanded && item.enabled,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = if (selectedIndex != null) Role.RadioButton else Role.Button,
                            onClick = {
                                onSelect(index)
                                onDismiss()
                            },
                        )
                        .then(
                            if (isFocused) {
                                Modifier.focusedRowBackground(style, rowHighlightShape)
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = metrics.horizontalPadding),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    PopupRowContent(
                        item = item,
                        contentColor = if (isSelected) selectedRowContentColor(style) else style.colors.content,
                        metrics = metrics,
                        autoMarquee = style.autoMarquee,
                        sections = sections,
                    )
                }
            }
        }
    }
}

/** Fraction of the reveal animation already completed for one row. */
private fun revealProgress(
    fraction: Float,
    orderFromOrigin: Int,
    timing: PopupTiming,
    easing: Easing,
): Float {
    val startAt = (timing.staggerBase + orderFromOrigin * timing.staggerStep)
        .coerceAtMost(timing.staggerMax)
        .coerceAtMost(1f - MorphVisibleEpsilon)
    val raw = progressPast(fraction, startAt)
    return if (raw <= 0f) 0f else easing.transform(raw)
}

/** Alpha of one row at a given morph fraction. */
private fun revealAlpha(
    fraction: Float,
    expanded: Boolean,
    isSelected: Boolean,
    orderFromOrigin: Int,
    timing: PopupTiming,
): Float {
    if (isSelected) {
        // The flying row owns the selection until the morph is essentially finished.
        return if (fraction >= MorphCompleteThreshold) 1f else 0f
    }
    if (!expanded) return fraction.coerceIn(0f, 1f)
    return revealProgress(fraction, orderFromOrigin, timing, FastOutSlowInEasing)
}
