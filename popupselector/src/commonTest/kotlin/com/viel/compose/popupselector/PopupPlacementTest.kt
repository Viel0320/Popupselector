package com.viel.compose.popupselector

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Unit tests for end-to-end [resolvePlacement], sizing policies, safe-drawing insets, and initial scroll. */
class PopupPlacementTest {

    private val density = Density(density = 2f, fontScale = 1f)
    private val metrics = PopupMetrics()
    private val px = metrics.toPx(density)
    private val windowSize = IntSize(800, 1000)

    private fun PanelPlacement.rowRect(index: Int): Rect {
        val top = panelRect.top +
            rowTopInContentPx(index, px.rowHeightPx, px.rowSpacingPx, px.panelPaddingPx) -
            initialScrollPx
        return Rect(panelRect.left, top, panelRect.right, top + px.rowHeightPx)
    }

    private fun PanelPlacement.rowCenter(index: Int): Float =
        rowRect(index).let { it.top + it.height / 2f }

    private fun placement(
        anchor: Rect,
        rowCount: Int = 4,
        selectedIndex: Int? = null,
        width: PopupWidth = PopupWidth.MatchAnchor,
        maxHeight: PopupMaxHeight = PopupMaxHeight.Fraction(),
        verticalAlignment: PopupVerticalAlignment = PopupVerticalAlignment.Auto,
        horizontalAlignment: PopupHorizontalAlignment = PopupHorizontalAlignment.Auto,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        measuredSections: RowSectionWidths? = null,
        window: IntSize = windowSize,
        safeDrawingTopPx: Float = 0f,
        safeDrawingBottomPx: Float = 0f,
    ): PanelPlacement = resolvePlacement(
        anchor = anchor,
        windowSize = window,
        rowCount = rowCount,
        selectedIndex = selectedIndex,
        width = width,
        maxHeight = maxHeight,
        verticalAlignment = verticalAlignment,
        horizontalAlignment = horizontalAlignment,
        metrics = metrics,
        layoutDirection = layoutDirection,
        density = density,
        measuredSections = measuredSections,
        safeDrawingTopPx = safeDrawingTopPx,
        safeDrawingBottomPx = safeDrawingBottomPx,
    )

    private fun assertEquals(
        expected: Float,
        actual: Float,
        absoluteTolerance: Float,
        message: String? = null,
    ) {
        assertTrue(
            abs(expected - actual) <= absoluteTolerance,
            message ?: "Expected $expected but was $actual (tolerance $absoluteTolerance)",
        )
    }

    @Test
    fun testPlacementAutoCentringHonoursTheHorizontalPlacement() {
        val anchor = Rect(100f, 500f, 300f, 540f)
        val end = placement(anchor, rowCount = 3, selectedIndex = 1, horizontalAlignment = PopupHorizontalAlignment.End)
        val start = placement(anchor, rowCount = 3, selectedIndex = 1, horizontalAlignment = PopupHorizontalAlignment.Start)

        assertEquals(anchor.right, end.panelRect.right)
        assertEquals(anchor.left, start.panelRect.left)

        val anchorCenter = (anchor.top + anchor.bottom) / 2f
        for (result in listOf(end, start)) {
            assertEquals(anchorCenter, result.rowCenter(1), absoluteTolerance = 0.5f)
        }
    }

    @Test
    fun testPlacementZeroRowsProducesEmptyLayout() {
        val result = placement(anchor = Rect(100f, 200f, 300f, 240f), rowCount = 0)
        assertEquals(px.panelPaddingPx * 2f, result.panelRect.height, absoluteTolerance = 0.5f)
        assertEquals(0f, result.maxScrollPx)
    }

    @Test
    fun testPlacementPanelRespectsMaxHeightAndWindowFraction() {
        val anchor = Rect(100f, 100f, 300f, 140f)
        val unconstrained = placement(anchor, rowCount = 20)
        val constrained = placement(anchor, rowCount = 20, maxHeight = PopupMaxHeight.Fixed(120.dp))

        assertTrue(constrained.panelRect.height <= with(density) { 120.dp.toPx() } + 0.5f)
        assertTrue(constrained.panelRect.height < unconstrained.panelRect.height)
        assertTrue(constrained.maxScrollPx > 0f)

        val defaultFraction = placement(anchor, rowCount = 100)
        assertTrue(defaultFraction.panelRect.height <= windowSize.height * PopupMaxHeight.Fraction().fraction + 0.5f)

        val customFraction = placement(anchor, rowCount = 100, maxHeight = PopupMaxHeight.Fraction(0.3f))
        assertEquals(windowSize.height * 0.3f, customFraction.panelRect.height, absoluteTolerance = 0.5f)
    }

    @Test
    fun testPlacementWidthStrategies() {
        val anchor = Rect(100f, 200f, 340f, 240f)
        assertEquals(anchor.width, placement(anchor, width = PopupWidth.MatchAnchor).panelRect.width)

        val fixed = placement(anchor, width = PopupWidth.Fixed(280.dp))
        assertEquals(with(density) { 280.dp.toPx() }, fixed.panelRect.width)

        val sectionsWithCount = RowSectionWidths(contentWidthPx = 200f, countWidthPx = 100f)
        val wrappedWithCount = placement(anchor, width = PopupWidth.Wrap, measuredSections = sectionsWithCount)
        assertEquals(sectionsWithCount.totalWidthPx(px.horizontalPaddingPx, px.countSpacingPx), wrappedWithCount.panelRect.width)

        val sectionsNoCount = RowSectionWidths(contentWidthPx = 200f, countWidthPx = 0f)
        val narrowAnchor = Rect(100f, 200f, 200f, 240f)
        val wrappedNoCount = placement(narrowAnchor, width = PopupWidth.Wrap, measuredSections = sectionsNoCount)
        assertEquals(px.horizontalPaddingPx * 2f + 200f, wrappedNoCount.panelRect.width)

        val wrappedFloor = placement(anchor, width = PopupWidth.Wrap, measuredSections = RowSectionWidths(20f, 10f))
        assertEquals(anchor.width, wrappedFloor.panelRect.width)

        val wrappedClamped = placement(anchor, width = PopupWidth.Wrap, measuredSections = RowSectionWidths(4000f, 900f))
        assertEquals(windowSize.width - px.edgeMarginPx * 2f, wrappedClamped.panelRect.width)
    }

    @Test
    fun testPlacementPanelStaysInsideWindowAndRespectsSafeDrawingInsets() {
        val corner = placement(Rect(760f, 960f, 790f, 990f), rowCount = 12, width = PopupWidth.Fixed(300.dp))
        assertTrue(corner.panelRect.left >= px.edgeMarginPx - 0.5f)
        assertTrue(corner.panelRect.right <= windowSize.width - px.edgeMarginPx + 0.5f)
        assertTrue(corner.panelRect.top >= px.edgeMarginPx - 0.5f)
        assertTrue(corner.panelRect.bottom <= windowSize.height - px.edgeMarginPx + 0.5f)

        val fromTop = placement(
            anchor = Rect(20f, 30f, 320f, 62f),
            width = PopupWidth.Fixed(240.dp),
            safeDrawingTopPx = 100f,
            safeDrawingBottomPx = 40f,
        )
        assertEquals(100f, fromTop.panelRect.top, 0.5f, "the panel must clear the top safe-drawing inset")

        val fromBottom = placement(
            anchor = Rect(20f, 940f, 320f, 990f),
            width = PopupWidth.Fixed(240.dp),
            safeDrawingTopPx = 100f,
            safeDrawingBottomPx = 40f,
        )
        assertEquals(
            windowSize.height - 40f,
            fromBottom.panelRect.bottom,
            0.5f,
            "the panel must clear the bottom safe-drawing inset",
        )

        val edgeFloor = placement(
            anchor = Rect(20f, 4f, 320f, 36f),
            width = PopupWidth.Fixed(240.dp),
            safeDrawingTopPx = 4f,
            safeDrawingBottomPx = 0f,
        )
        assertEquals(
            px.edgeMarginPx,
            edgeFloor.panelRect.top,
            0.5f,
            "the plain edge margin must remain the floor when the insets are smaller",
        )
    }

    @Test
    fun testPlacementExplicitAlignmentHonouredWithAndWithoutSelection() {
        val anchor = Rect(100f, 400f, 300f, 440f)
        val withoutSelection = placement(
            anchor = anchor,
            rowCount = 3,
            verticalAlignment = PopupVerticalAlignment.Bottom,
            horizontalAlignment = PopupHorizontalAlignment.End,
        )
        assertFalse(withoutSelection.opensDown)
        assertFalse(withoutSelection.opensRight)
        assertEquals(anchor.right, withoutSelection.panelRect.right)
        assertEquals(anchor.bottom, withoutSelection.panelRect.bottom)

        // Regression: an explicit side must not be silently replaced by centred placement.
        val withSelection = placement(
            anchor = anchor,
            rowCount = 3,
            selectedIndex = 1,
            verticalAlignment = PopupVerticalAlignment.Top,
            horizontalAlignment = PopupHorizontalAlignment.Start,
        )
        assertTrue(withSelection.opensDown)
        assertTrue(withSelection.opensRight)
        assertEquals(anchor.top, withSelection.panelRect.top)
        assertEquals(anchor.left, withSelection.panelRect.left)
    }

    @Test
    fun testDefaultLayoutCentresSelectedRowOrComparesVerticalSpace() {
        val defaults = PopupLayout()
        val midAnchor = Rect(100f, 500f, 300f, 540f)
        val anchorCenter = (midAnchor.top + midAnchor.bottom) / 2f

        val withSelection = placement(
            anchor = midAnchor,
            rowCount = 6,
            selectedIndex = 2,
            verticalAlignment = defaults.verticalAlignment,
            horizontalAlignment = defaults.horizontalAlignment,
        )
        val explicitTop = placement(midAnchor, rowCount = 6, selectedIndex = 2, verticalAlignment = PopupVerticalAlignment.Top)
        assertEquals(anchorCenter, withSelection.rowCenter(2), absoluteTolerance = 0.5f)
        assertTrue(
            abs(anchorCenter - explicitTop.rowCenter(2)) > 0.5f,
            "Auto and Top were expected to produce different placements here",
        )

        val lowAnchor = Rect(100f, 700f, 300f, 740f)
        val withoutSelection = placement(
            lowAnchor,
            rowCount = 6,
            verticalAlignment = defaults.verticalAlignment,
            horizontalAlignment = defaults.horizontalAlignment,
        )
        assertEquals(lowAnchor.bottom, withoutSelection.panelRect.bottom, absoluteTolerance = 0.5f)
        assertTrue(withoutSelection.panelRect.top < lowAnchor.top, "the panel must extend above the anchor")
    }

    @Test
    fun testPlacementAutoWithSelectionSeedsScrollAndAlignsEveryRowInsideWindow() {
        val anchor = Rect(100f, 600f, 300f, 640f)
        val anchorCenter = (anchor.top + anchor.bottom) / 2f

        for (index in 0 until 20) {
            val result = placement(
                anchor = anchor,
                rowCount = 20,
                selectedIndex = index,
                maxHeight = PopupMaxHeight.Fixed(200.dp),
            )
            val row = result.rowRect(index)
            assertEquals(anchorCenter, result.rowCenter(index), absoluteTolerance = 0.5f)
            assertTrue(row.top >= result.panelRect.top, "row $index escaped the panel top")
            assertTrue(row.bottom <= result.panelRect.bottom + 0.5f, "row $index escaped the panel bottom")
            assertTrue(result.panelRect.top >= px.edgeMarginPx - 0.5f)
            assertTrue(result.panelRect.bottom <= windowSize.height - px.edgeMarginPx + 0.5f)
        }

        val offscreen = placement(
            anchor = Rect(100f, 500f, 300f, 540f),
            rowCount = 20,
            selectedIndex = 18,
            maxHeight = PopupMaxHeight.Fixed(200.dp),
        )
        assertTrue(offscreen.maxScrollPx > 0f)
        assertTrue(offscreen.initialScrollPx > 0f)
    }

    @Test
    fun testPlacementRtlMirrorsHorizontalPlacement() {
        val width = PopupWidth.Fixed(60.dp)
        val anchor = Rect(300f, 400f, 400f, 440f)
        val ltr = placement(anchor, width = width, verticalAlignment = PopupVerticalAlignment.Top, horizontalAlignment = PopupHorizontalAlignment.Start, layoutDirection = LayoutDirection.Ltr)
        val rtl = placement(anchor, width = width, verticalAlignment = PopupVerticalAlignment.Top, horizontalAlignment = PopupHorizontalAlignment.Start, layoutDirection = LayoutDirection.Rtl)

        assertEquals(anchor.left, ltr.panelRect.left)
        assertEquals(anchor.right, rtl.panelRect.right)
        assertEquals(anchor.right - with(density) { 60.dp.toPx() }, rtl.panelRect.left)
        assertTrue(rtl.panelRect.left < ltr.panelRect.left)
    }

    @Test
    fun testContentHeightAndCenteredScrollOffset() {
        assertEquals(px.panelPaddingPx * 2f, with(density) { contentHeightPx(0, metrics) })
        assertEquals(px.panelPaddingPx * 2f + px.rowHeightPx, with(density) { contentHeightPx(1, metrics) })
        assertEquals(
            px.panelPaddingPx * 2f + 5 * px.rowHeightPx + 4 * px.rowSpacingPx,
            with(density) { contentHeightPx(5, metrics) },
        )

        assertEquals(0f, centeredScrollOffsetPx(100f, 400f, maxScrollPx = 0f))
        assertEquals(0f, centeredScrollOffsetPx(60f, 400f, maxScrollPx = 900f))
        assertEquals(300f, centeredScrollOffsetPx(500f, 400f, maxScrollPx = 900f))
        assertEquals(120f, centeredScrollOffsetPx(5000f, 400f, maxScrollPx = 120f))
    }

    @Test
    fun testPlacementTinyViewportRevealsTheSelectedRowByItsBottomEdge() {
        val result = placement(
            anchor = Rect(100f, 200f, 300f, 240f),
            rowCount = 20,
            selectedIndex = 5,
            maxHeight = PopupMaxHeight.Fixed(60.dp),
            verticalAlignment = PopupVerticalAlignment.Top,
        )
        val viewportHeightPx = with(density) { 60.dp.toPx() }
        val rowTopPx = px.panelPaddingPx + 5 * (px.rowHeightPx + px.rowSpacingPx)
        val maxScrollPx = with(density) { contentHeightPx(20, metrics) - viewportHeightPx }

        assertEquals(
            (rowTopPx + px.rowHeightPx - (viewportHeightPx - px.panelPaddingPx)).coerceAtMost(maxScrollPx),
            result.initialScrollPx,
        )
    }

    @Test
    fun testPlacementClampsHeightToSafeVerticalArea() {
        val topInset = 100f
        val bottomInset = 300f
        val result = placement(
            anchor = Rect(100f, 200f, 300f, 240f),
            window = IntSize(800, 700),
            rowCount = 20,
            maxHeight = PopupMaxHeight.Fixed(500.dp),
            verticalAlignment = PopupVerticalAlignment.Top,
            horizontalAlignment = PopupHorizontalAlignment.Start,
            safeDrawingTopPx = topInset,
            safeDrawingBottomPx = bottomInset,
        )

        val expectedSafeHeight = 700f - topInset - bottomInset
        assertEquals(expectedSafeHeight, result.panelRect.height, absoluteTolerance = 0.5f)
        assertTrue(result.panelRect.top >= topInset - 0.5f)
        assertTrue(result.panelRect.bottom <= 700f - bottomInset + 0.5f)
        assertEquals(
            with(density) { contentHeightPx(20, metrics) } - expectedSafeHeight,
            result.maxScrollPx,
            absoluteTolerance = 0.5f,
        )
    }
}
