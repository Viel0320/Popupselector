package com.viel.compose.popupselector

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Covers the selection's journey between the trigger and the panel: where it starts and ends
 * ([FlyingRowGeometry]), and which geometry it is flown against while the panel is closing
 * ([resolveActivePlacement]).
 */
class PopupFlyingRowTest {

    private val density = Density(density = 2f, fontScale = 1f)
    private val metrics = PopupMetrics()
    private val px = metrics.toPx(density)
    private val windowSize = IntSize(800, 1000)

    /** An anchor whose height matches the collapsed surface, so the content box is unambiguous. */
    private val anchor = Rect(100f, 200f, 300f, 200f + px.collapsedHeightPx)

    private fun placement(
        rowCount: Int,
        selectedIndex: Int?,
        anchorRect: Rect = anchor,
        maxHeight: PopupMaxHeight = PopupMaxHeight.Fraction(),
        verticalAlignment: PopupVerticalAlignment = PopupVerticalAlignment.Auto,
        horizontalAlignment: PopupHorizontalAlignment = PopupHorizontalAlignment.Auto,
    ): PanelPlacement = resolvePlacement(
        anchor = anchorRect,
        windowSize = windowSize,
        rowCount = rowCount,
        selectedIndex = selectedIndex,
        width = PopupWidth.MatchAnchor,
        maxHeight = maxHeight,
        verticalAlignment = verticalAlignment,
        horizontalAlignment = horizontalAlignment,
        metrics = metrics,
        layoutDirection = LayoutDirection.Ltr,
        density = density,
    )

    private fun geometry(
        p: PanelPlacement,
        index: Int,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ): FlyingRowGeometry = FlyingRowGeometry.of(
        panelRect = p.panelRect,
        index = index,
        px = px,
        layoutDirection = layoutDirection,
    )

    private fun flyingRect(
        p: PanelPlacement,
        index: Int,
        fraction: Float,
        scrollOffsetPx: Float = p.initialScrollPx,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ): Rect = geometry(p, index, layoutDirection).contentRect(anchor, fraction, scrollOffsetPx)

    private fun rowRectAt(p: PanelPlacement, index: Int): Rect {
        val top = p.panelRect.top +
            rowTopInContentPx(index, px.rowHeightPx, px.rowSpacingPx, px.panelPaddingPx) -
            p.initialScrollPx
        return Rect(p.panelRect.left, top, p.panelRect.right, top + px.rowHeightPx)
    }

    // region FlyingRowGeometry content rects

    @Test
    fun testAtRestItOccupiesTheCollapsedContentBox() {
        val expected = Rect(
            left = anchor.left + px.chevronBlockPx,
            top = anchor.top,
            right = anchor.right - px.horizontalPaddingPx,
            bottom = anchor.bottom,
        )
        val p = placement(rowCount = 4, selectedIndex = 1)
        assertEquals(expected, flyingRect(p, index = 1, fraction = 0f))
    }

    @Test
    fun testAtRestItIsIndependentOfTheSelectedIndex() {
        val p = placement(rowCount = 4, selectedIndex = 1)
        assertEquals(
            flyingRect(p, index = 0, fraction = 0f),
            flyingRect(p, index = 3, fraction = 0f),
        )
    }

    @Test
    fun testAtRestItMirrorsWithTheTextDirection() {
        val p = placement(rowCount = 4, selectedIndex = 1)
        val rtl = flyingRect(p, index = 1, fraction = 0f, layoutDirection = LayoutDirection.Rtl)
        val expected = Rect(
            left = anchor.left + px.horizontalPaddingPx,
            top = anchor.top,
            right = anchor.right - px.chevronBlockPx,
            bottom = anchor.bottom,
        )
        assertEquals(expected, rtl)
    }

    @Test
    fun testTheHighlightContainerStartsOnTheWholeTrigger() {
        val p = placement(rowCount = 4, selectedIndex = 1)
        val container = geometry(p, index = 1).containerRect(anchor, fraction = 0f, scrollOffsetPx = p.initialScrollPx)
        assertEquals(anchor, container)
    }

    @Test
    fun testTheHighlightContainerLandsOnTheFullRowSlot() {
        val p = placement(rowCount = 4, selectedIndex = 1)
        val container = geometry(p, index = 1).containerRect(anchor, fraction = 1f, scrollOffsetPx = p.initialScrollPx)
        val slot = rowRectAt(p, 1)

        assertEquals(slot, container)

        val content = flyingRect(p, index = 1, fraction = 1f)
        assertEquals(container.left + px.horizontalPaddingPx, content.left)
        assertEquals(container.right - px.horizontalPaddingPx, content.right)
    }

    @Test
    fun testFullyExpandedItOccupiesTheRowSlot() {
        val p = placement(rowCount = 4, selectedIndex = 1)
        val rect = flyingRect(p, index = 1, fraction = 1f)
        val slot = rowRectAt(p, 1)

        assertEquals(slot.top, rect.top)
        assertEquals(slot.bottom, rect.bottom)
        assertEquals(p.panelRect.left + px.horizontalPaddingPx, rect.left)
        assertEquals(p.panelRect.right - px.horizontalPaddingPx, rect.right)
    }

    @Test
    fun testItTravelsBetweenTheTwoSlots() {
        // Explicit Top keeps the panel strictly below the trigger so descent is deterministic.
        val p = placement(rowCount = 4, selectedIndex = 1, verticalAlignment = PopupVerticalAlignment.Top)
        val start = flyingRect(p, index = 1, fraction = 0f)
        val end = flyingRect(p, index = 1, fraction = 1f)

        assertTrue(end.top > start.top, "expected the row to travel down into the panel")

        var previousTop = start.top
        for (step in 1..10) {
            val top = flyingRect(p, index = 1, fraction = step / 10f).top
            assertTrue(top >= previousTop - 0.5f, "row moved backwards at step $step")
            previousTop = top
        }
    }

    @Test
    fun testItFollowsTheCurrentScrollNotTheResolvedOne() {
        val p = placement(
            rowCount = 20,
            selectedIndex = 10,
            maxHeight = PopupMaxHeight.Fixed(400.dp),
            verticalAlignment = PopupVerticalAlignment.Auto,
        )
        assertTrue(p.maxScrollPx > 0f)
        assertTrue(p.initialScrollPx > 40f)

        val atResolvedScroll = flyingRect(p, index = 10, fraction = 1f)
        val afterScrollingUp = flyingRect(
            p,
            index = 10,
            fraction = 1f,
            scrollOffsetPx = p.initialScrollPx - 40f,
        )

        assertEquals(40f, afterScrollingUp.top - atResolvedScroll.top, absoluteTolerance = 0.5f)
    }

    @Test
    fun testItStaysInsideTheMorphingSurface() {
        val p = placement(rowCount = 8, selectedIndex = 4)
        for (step in 0..10) {
            val f = step / 10f
            val rect = flyingRect(p, index = 4, fraction = f)
            val surface = lerpRect(anchor, p.panelRect, f)
            assertTrue(rect.left >= surface.left - 0.5f, "escaped left at f=$f")
            assertTrue(rect.right <= surface.right + 0.5f, "escaped right at f=$f")
            assertTrue(rect.top >= surface.top - 0.5f, "escaped top at f=$f")
            assertTrue(rect.bottom <= surface.bottom + 0.5f, "escaped bottom at f=$f")
        }
    }

    @Test
    fun testAnOffScreenRowIsClampedIntoThePanel() {
        val p = placement(rowCount = 20, selectedIndex = 19, maxHeight = PopupMaxHeight.Fixed(200.dp))
        val rect = flyingRect(p, index = 19, fraction = 1f, scrollOffsetPx = 0f)

        assertTrue(rect.top >= p.panelRect.top + px.panelPaddingPx - 0.5f)
        assertTrue(rect.bottom <= p.panelRect.bottom - px.panelPaddingPx + 0.5f)
    }

    // endregion

    // region resolveActivePlacement

    @Test
    fun testOpenPanelAlwaysUsesTheLiveGeometry() {
        val open = placement(rowCount = 4, selectedIndex = 1)
        val stale = placement(rowCount = 4, selectedIndex = 3)
        assertSame(open, resolveActivePlacement(frozen = stale, expanded = true, placement = open))
    }

    @Test
    fun testCollapsingPanelHoldsTheLastExpandedGeometry() {
        val openOnRow1 = placement(rowCount = 4, selectedIndex = 1)
        val centredOnRow3 = placement(rowCount = 4, selectedIndex = 3)

        val held = resolveActivePlacement(frozen = openOnRow1, expanded = false, placement = centredOnRow3)

        assertEquals(openOnRow1.panelRect, held.panelRect)
        assertEquals(openOnRow1.opensDown, held.opensDown)
        assertEquals(openOnRow1.opensRight, held.opensRight)
        assertEquals(openOnRow1.initialScrollPx, held.initialScrollPx)
    }

    @Test
    fun testCollapsingPanelHoldsPanelGeometryWhileFlyingRowTracksLiveAnchor() {
        // Selecting a different item re-measures the trigger: panel geometry stays frozen while
        // the flying row reads the live anchor at fraction 0.
        val wideAnchor = Rect(100f, 200f, 500f, 200f + px.collapsedHeightPx)
        val openOnWideAnchor = placement(rowCount = 4, selectedIndex = 1, anchorRect = wideAnchor)
        val liveOnNarrowAnchor = placement(rowCount = 4, selectedIndex = 3)

        val held = resolveActivePlacement(
            frozen = openOnWideAnchor,
            expanded = false,
            placement = liveOnNarrowAnchor,
        )

        assertSame(openOnWideAnchor, held)
        assertEquals(
            anchor,
            geometry(held, index = 3).containerRect(anchor, fraction = 0f, scrollOffsetPx = held.initialScrollPx),
        )
        assertEquals(
            openOnWideAnchor.panelRect.width,
            geometry(held, index = 3).containerRect(anchor, fraction = 1f, scrollOffsetPx = held.initialScrollPx).width,
        )
    }

    @Test
    fun testCollapsingWithoutAFrozenGeometryFallsBackToTheLiveOne() {
        val p = placement(rowCount = 4, selectedIndex = 1)
        assertSame(p, resolveActivePlacement(frozen = null, expanded = false, placement = p))
    }

    // endregion

    // region the collapse as a whole

    @Test
    fun testNewlySelectedItemLandsBackOnTheTrigger() {
        // Regression: pick option 3 while option 1 was selected — option 3 must start at its
        // clicked slot inside the held panel and end on the trigger's content box.
        val openOnRow1 = placement(rowCount = 4, selectedIndex = 1)
        val centredOnRow3 = placement(rowCount = 4, selectedIndex = 3)
        val held = resolveActivePlacement(frozen = openOnRow1, expanded = false, placement = centredOnRow3)

        assertEquals(
            flyingRect(openOnRow1, index = 1, fraction = 0f),
            flyingRect(held, index = 3, fraction = 0f),
        )
        assertEquals(
            rowRectAt(openOnRow1, 3).top,
            flyingRect(held, index = 3, fraction = 1f).top,
            absoluteTolerance = 0.5f,
        )
    }

    // endregion

    // region the flying row's content colour

    private fun colorStyle(content: Color, activeContent: Color?) = PopupStyle(
        colors = if (activeContent == null) {
            PopupColors(content = content)
        } else {
            PopupColors(content = content, activeContent = activeContent)
        },
    )

    @Test
    fun testFlyingRowContentColorStartsAtTheTriggerColourAndEndsActive() {
        val style = colorStyle(content = Color(0xFF111111), activeContent = Color(0xFFFF00FF))
        assertEquals(Color(0xFF111111), flyingRowContentColor(style, 0f))
        assertEquals(Color(0xFFFF00FF), flyingRowContentColor(style, 1f))
    }

    @Test
    fun testFlyingRowContentColorBlendsThroughTheMorph() {
        val style = colorStyle(content = Color(0xFF000000), activeContent = Color(0xFFFFFFFF))
        val quarter = flyingRowContentColor(style, 0.25f)
        val half = flyingRowContentColor(style, 0.5f)
        val threeQuarters = flyingRowContentColor(style, 0.75f)

        assertTrue(
            quarter.red in 0f..half.red &&
                half.red in quarter.red..threeQuarters.red &&
                threeQuarters.red in half.red..1f,
            "the colour must blend monotonically between the endpoints ($quarter, $half, $threeQuarters)",
        )
        assertTrue(half != style.colors.content && half != style.colors.activeContent)
    }

    @Test
    fun testFlyingRowContentColorIgnoresTheMorphWithoutAnActiveColour() {
        val style = colorStyle(content = Color(0xFF111111), activeContent = null)
        assertEquals(Color(0xFF111111), flyingRowContentColor(style, 0f))
        assertEquals(Color(0xFF111111), flyingRowContentColor(style, 0.5f))
        assertEquals(Color(0xFF111111), flyingRowContentColor(style, 1f))
    }

    // endregion
}
