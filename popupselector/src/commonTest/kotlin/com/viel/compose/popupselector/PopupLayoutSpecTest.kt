package com.viel.compose.popupselector

import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PopupLayoutSpecTest {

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

    private fun panelRect(
        anchor: Rect = Rect(100f, 150f, 250f, 190f),
        opensDown: Boolean = true,
        opensRight: Boolean = true,
        panelWidthPx: Float = 200f,
        panelHeightPx: Float = 300f,
        centeredRowOffsetPx: Float? = null,
    ): Rect = resolvePanelRect(
        anchor = anchor,
        opensDown = opensDown,
        opensRight = opensRight,
        panelWidthPx = panelWidthPx,
        panelHeightPx = panelHeightPx,
        windowWidthPx = 800f,
        windowHeightPx = 1000f,
        edgeMarginPx = 16f,
        centeredRowOffsetPx = centeredRowOffsetPx,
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

    // region lerp

    @Test
    fun testLerp() {
        assertEquals(0f, lerp(0f, 100f, 0f))
        assertEquals(50f, lerp(0f, 100f, 0.5f))
        assertEquals(100f, lerp(0f, 100f, 1f))
    }

    @Test
    fun testProgressPastStaysZeroUntilStartAndRescalesRemainingProgress() {
        assertEquals(0f, progressPast(fraction = 0f, start = 0.5f))
        assertEquals(0f, progressPast(fraction = 0.2f, start = 0.5f))
        assertEquals(0f, progressPast(fraction = 0.5f, start = 0.5f))
        assertEquals(0.5f, progressPast(fraction = 0.75f, start = 0.5f))
        assertEquals(1f, progressPast(fraction = 1f, start = 0.5f))
        assertEquals(0.25f, progressPast(fraction = 0.25f, start = 0f))
        assertEquals(0f, progressPast(fraction = 1f, start = 1f))
    }

    @Test
    fun testLerpRect() {
        val mid = lerpRect(Rect(10f, 20f, 110f, 60f), Rect(50f, 80f, 250f, 180f), 0.5f)
        assertEquals(Rect(30f, 50f, 180f, 120f), mid)
    }

    // endregion

    // region resolveVerticalOpenDown

    @Test
    fun testVerticalAutoOpensDownWhenSpaceAvailable() {
        val opensDown = resolveVerticalOpenDown(
            vertical = PopupVerticalAlignment.Auto,
            anchor = Rect(100f, 100f, 200f, 140f),
            panelHeightPx = 200f,
            windowHeightPx = 800f,
            topMarginPx = 16f,
            bottomMarginPx = 16f,
        )
        assertTrue(opensDown)
    }

    @Test
    fun testVerticalAutoFlipsUpWhenBottomSpaceInsufficient() {
        val opensDown = resolveVerticalOpenDown(
            vertical = PopupVerticalAlignment.Auto,
            anchor = Rect(100f, 700f, 200f, 740f),
            panelHeightPx = 200f,
            windowHeightPx = 800f,
            topMarginPx = 16f,
            bottomMarginPx = 16f,
        )
        assertFalse(opensDown)
    }

    @Test
    fun testVerticalExplicitSidesAreHonoured() {
        val anchor = Rect(100f, 100f, 200f, 140f)
        assertTrue(resolveVerticalOpenDown(PopupVerticalAlignment.Top, anchor, 100f, 500f, 10f, 10f))
        assertFalse(resolveVerticalOpenDown(PopupVerticalAlignment.Bottom, anchor, 100f, 500f, 10f, 10f))
    }

    // endregion

    // region resolveHorizontalOpensRight

    @Test
    fun testHorizontalAutoFlipsLeftWhenRightSpaceInsufficient() {
        val opensRight = resolveHorizontalOpensRight(
            horizontal = PopupHorizontalAlignment.Auto,
            anchor = Rect(500f, 100f, 580f, 140f),
            panelWidthPx = 200f,
            windowWidthPx = 600f,
            edgeMarginPx = 16f,
            layoutDirection = LayoutDirection.Ltr,
        )
        assertFalse(opensRight)
    }

    @Test
    fun testHorizontalAutoFallsBackToTheLeadingSideWhenBothFit() {
        val anchor = Rect(100f, 100f, 200f, 140f)
        assertTrue(
            resolveHorizontalOpensRight(PopupHorizontalAlignment.Auto, anchor, 100f, 500f, 10f, LayoutDirection.Ltr),
        )
        assertFalse(
            resolveHorizontalOpensRight(PopupHorizontalAlignment.Auto, anchor, 100f, 500f, 10f, LayoutDirection.Rtl),
        )
    }

    @Test
    fun testHorizontalExplicitSidesAndDirectionAwareness() {
        val anchor = Rect(100f, 100f, 200f, 140f)
        fun resolve(horizontal: PopupHorizontalAlignment, dir: LayoutDirection) =
            resolveHorizontalOpensRight(horizontal, anchor, 100f, 500f, 10f, dir)

        assertTrue(resolve(PopupHorizontalAlignment.Start, LayoutDirection.Ltr))
        assertFalse(resolve(PopupHorizontalAlignment.Start, LayoutDirection.Rtl))
        assertFalse(resolve(PopupHorizontalAlignment.End, LayoutDirection.Ltr))
        assertTrue(resolve(PopupHorizontalAlignment.End, LayoutDirection.Rtl))
    }

    // endregion

    // region ambient alignment decomposition

    @Test
    fun testAmbientAlignmentDecomposesIntoBothAxes() {
        val expected = listOf(
            Alignment.TopStart to (PopupVerticalAlignment.Top to PopupHorizontalAlignment.Start),
            Alignment.TopCenter to (PopupVerticalAlignment.Top to PopupHorizontalAlignment.Auto),
            Alignment.TopEnd to (PopupVerticalAlignment.Top to PopupHorizontalAlignment.End),
            Alignment.CenterStart to (PopupVerticalAlignment.Auto to PopupHorizontalAlignment.Start),
            Alignment.Center to (PopupVerticalAlignment.Auto to PopupHorizontalAlignment.Auto),
            Alignment.CenterEnd to (PopupVerticalAlignment.Auto to PopupHorizontalAlignment.End),
            Alignment.BottomStart to (PopupVerticalAlignment.Bottom to PopupHorizontalAlignment.Start),
            Alignment.BottomCenter to (PopupVerticalAlignment.Bottom to PopupHorizontalAlignment.Auto),
            Alignment.BottomEnd to (PopupVerticalAlignment.Bottom to PopupHorizontalAlignment.End),
        )
        expected.forEach { (alignment, axes) ->
            assertEquals(
                axes,
                alignment.toPopupVerticalAlignment() to alignment.toPopupHorizontalAlignment(LayoutDirection.Ltr),
            )
        }
    }

    @Test
    fun testAmbientAlignmentDecompositionMirrorsWithTheLayoutDirection() {
        assertEquals(
            PopupHorizontalAlignment.End,
            Alignment.CenterEnd.toPopupHorizontalAlignment(LayoutDirection.Rtl),
        )
        assertEquals(
            PopupHorizontalAlignment.Start,
            Alignment.CenterStart.toPopupHorizontalAlignment(LayoutDirection.Rtl),
        )
    }

    @Test
    fun testCustomAmbientAlignmentDecomposesByResolvedPosition() {
        val custom = Alignment { _, space, _ -> IntOffset(space.width, space.height / 2) }
        assertEquals(PopupVerticalAlignment.Auto, custom.toPopupVerticalAlignment())
        assertEquals(PopupHorizontalAlignment.End, custom.toPopupHorizontalAlignment(LayoutDirection.Ltr))
    }

    // endregion

    // region resolvePanelRect

    @Test
    fun testResolvePanelRectPlacementAndClamping() {
        assertEquals(Rect(100f, 150f, 300f, 450f), panelRect())
    }

    @Test
    fun testResolvePanelRectOpensUpFromAnchorBottom() {
        val rect = panelRect(anchor = Rect(100f, 500f, 250f, 540f), opensDown = false)
        assertEquals(Rect(100f, 240f, 300f, 540f), rect)
    }

    @Test
    fun testResolvePanelRectOpensUpClampedWhenAnchorTooHigh() {
        assertEquals(Rect(100f, 16f, 300f, 316f), panelRect(opensDown = false))
    }

    @Test
    fun testResolvePanelRectRightEdgeClamping() {
        val rectClamped = panelRect(anchor = Rect(700f, 150f, 780f, 190f))
        val expectedMaxLeft = 800f - 16f - 200f
        assertEquals(expectedMaxLeft, rectClamped.left)
        assertEquals(expectedMaxLeft + 200f, rectClamped.right)
    }

    @Test
    fun testResolvePanelRectOversizedWidthClamping() {
        val rectOversized = panelRect(panelWidthPx = 9999f)
        assertEquals(16f, rectOversized.left)
        assertEquals(800f - 16f, rectOversized.right)
        assertEquals(800f - 32f, rectOversized.width)
    }

    @Test
    fun testResolvePanelRectPanelWiderThanWindowDegradesToLeftEdge() {
        // maxLeft < edgeMargin: the coerceIn branch must be skipped, not throw.
        val rect = panelRect(panelWidthPx = 900f)
        assertEquals(16f, rect.left)
        assertTrue(rect.right <= 800f - 16f)
    }

    @Test
    fun testResolvePanelRectVerticalClampingWhenAnchorNearBottomEdge() {
        // Regression: an anchor inside the edge margin must not push the panel past the safe area.
        val rect = panelRect(anchor = Rect(100f, 960f, 200f, 990f), opensDown = false)
        assertTrue(rect.bottom <= 1000f - 16f + 0.5f)
        assertTrue(rect.top >= 16f - 0.5f)
    }

    // endregion

    // region resolvePanelRect centered

    @Test
    fun testResolvePanelRectCenteredVerticalAlignment() {
        val anchor = Rect(100f, 200f, 250f, 240f)
        // Row 0 centre = 28 -> top = 220 - 28 = 192; row 2 centre = 116 -> top = 220 - 116 = 104.
        assertEquals(
            Rect(100f, 192f, 250f, 392f),
            panelRect(anchor = anchor, panelWidthPx = 150f, panelHeightPx = 200f, centeredRowOffsetPx = 28f),
        )
        assertEquals(
            Rect(100f, 104f, 250f, 304f),
            panelRect(anchor = anchor, panelWidthPx = 150f, panelHeightPx = 200f, centeredRowOffsetPx = 116f),
        )
    }

    @Test
    fun testResolvePanelRectCenteredVerticalClamping() {
        val rectClampedTop = panelRect(
            anchor = Rect(100f, 20f, 250f, 60f),
            panelWidthPx = 150f,
            panelHeightPx = 200f,
            centeredRowOffsetPx = 116f,
        )
        assertEquals(16f, rectClampedTop.top)
        assertEquals(216f, rectClampedTop.bottom)

        val rectClampedBottom = panelRect(
            anchor = Rect(100f, 960f, 250f, 1000f),
            panelWidthPx = 150f,
            panelHeightPx = 200f,
            centeredRowOffsetPx = 28f,
        )
        assertEquals(784f, rectClampedBottom.top)
        assertEquals(984f, rectClampedBottom.bottom)
    }

    @Test
    fun testResolvePanelRectCenteredHorizontalFollowsOpensRight() {
        val anchor = Rect(100f, 200f, 250f, 240f)
        val rectLtr = panelRect(anchor, opensRight = true, panelWidthPx = 180f, panelHeightPx = 200f, centeredRowOffsetPx = 28f)
        val rectRtl = panelRect(anchor, opensRight = false, panelWidthPx = 180f, panelHeightPx = 200f, centeredRowOffsetPx = 28f)
        assertEquals(100f, rectLtr.left)
        assertEquals(280f, rectLtr.right)
        assertEquals(70f, rectRtl.left)
        assertEquals(250f, rectRtl.right)
    }

    // endregion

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

    // region resolvePlacement

    @Test
    fun testPlacementZeroRowsProducesEmptyLayout() {
        val result = placement(anchor = Rect(100f, 200f, 300f, 240f), rowCount = 0)
        assertEquals(px.panelPaddingPx * 2f, result.panelRect.height, absoluteTolerance = 0.5f)
        assertEquals(0f, result.maxScrollPx)
    }

    @Test
    fun testPlacementPanelRespectsMaxHeight() {
        val anchor = Rect(100f, 100f, 300f, 140f)
        val unconstrained = placement(anchor, rowCount = 20)
        val constrained = placement(anchor, rowCount = 20, maxHeight = PopupMaxHeight.Fixed(120.dp))

        assertTrue(constrained.panelRect.height <= with(density) { 120.dp.toPx() } + 0.5f)
        assertTrue(constrained.panelRect.height < unconstrained.panelRect.height)
        assertTrue(constrained.maxScrollPx > 0f)
    }

    @Test
    fun testPlacementMaxHeightDefaultUsesWindowFraction() {
        val anchor = Rect(100f, 100f, 300f, 140f)
        val result = placement(anchor, rowCount = 100)
        assertTrue(result.panelRect.height <= windowSize.height * PopupMaxHeight.Fraction().fraction + 0.5f)

        val customFraction = placement(anchor, rowCount = 100, maxHeight = PopupMaxHeight.Fraction(0.3f))
        assertEquals(windowSize.height * 0.3f, customFraction.panelRect.height, absoluteTolerance = 0.5f)
    }

    @Test
    fun testPlacementMatchAnchorUsesAnchorWidth() {
        val anchor = Rect(100f, 200f, 340f, 240f)
        assertEquals(anchor.width, placement(anchor, width = PopupWidth.MatchAnchor).panelRect.width)
    }

    @Test
    fun testPlacementFixedWidthUsesRequestedWidth() {
        val result = placement(Rect(100f, 200f, 300f, 240f), width = PopupWidth.Fixed(280.dp))
        assertEquals(with(density) { 280.dp.toPx() }, result.panelRect.width)
    }

    @Test
    fun testPlacementWrapSumsTheSectionMaxima() {
        val sections = RowSectionWidths(contentWidthPx = 200f, countWidthPx = 100f)
        val result = placement(Rect(100f, 200f, 300f, 240f), width = PopupWidth.Wrap, measuredSections = sections)
        assertEquals(sections.totalWidthPx(px.horizontalPaddingPx, px.countSpacingPx), result.panelRect.width)
    }

    @Test
    fun testPlacementWrapWithoutCountsOmitsTheCountSection() {
        val sections = RowSectionWidths(contentWidthPx = 200f, countWidthPx = 0f)
        val result = placement(Rect(100f, 200f, 300f, 240f), width = PopupWidth.Wrap, measuredSections = sections)
        assertEquals(px.horizontalPaddingPx * 2f + 200f, result.panelRect.width)
    }

    @Test
    fun testPlacementWrapNeverNarrowerThanAnchor() {
        val anchor = Rect(100f, 200f, 300f, 240f)
        val result = placement(anchor, width = PopupWidth.Wrap, measuredSections = RowSectionWidths(20f, 10f))
        assertEquals(anchor.width, result.panelRect.width)
    }

    @Test
    fun testPlacementWrapClampsToWindowWidth() {
        val result = placement(
            Rect(100f, 200f, 300f, 240f),
            width = PopupWidth.Wrap,
            measuredSections = RowSectionWidths(4000f, 900f),
        )
        assertEquals(windowSize.width - px.edgeMarginPx * 2f, result.panelRect.width)
    }

    @Test
    fun testPlacementPanelStaysInsideWindow() {
        val result = placement(Rect(760f, 960f, 790f, 990f), rowCount = 12, width = PopupWidth.Fixed(300.dp))
        assertTrue(result.panelRect.left >= px.edgeMarginPx - 0.5f)
        assertTrue(result.panelRect.right <= windowSize.width - px.edgeMarginPx + 0.5f)
        assertTrue(result.panelRect.top >= px.edgeMarginPx - 0.5f)
        assertTrue(result.panelRect.bottom <= windowSize.height - px.edgeMarginPx + 0.5f)
    }

    @Test
    fun testSafeDrawingInsetsApplyPerSideWithoutAnyConfiguration() {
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
    }

    @Test
    fun testTheEdgeMarginIsTheFloorForTheSafeDrawingInsets() {
        val result = placement(
            anchor = Rect(20f, 4f, 320f, 36f),
            width = PopupWidth.Fixed(240.dp),
            safeDrawingTopPx = 4f,
            safeDrawingBottomPx = 0f,
        )
        assertEquals(
            px.edgeMarginPx,
            result.panelRect.top,
            0.5f,
            "the plain edge margin must remain the floor when the insets are smaller",
        )
    }

    @Test
    fun testPlacementExplicitAlignmentHonouredWithoutSelection() {
        val anchor = Rect(100f, 400f, 300f, 440f)
        val result = placement(
            anchor = anchor,
            rowCount = 3,
            verticalAlignment = PopupVerticalAlignment.Bottom,
            horizontalAlignment = PopupHorizontalAlignment.End,
        )
        assertFalse(result.opensDown)
        assertFalse(result.opensRight)
        assertEquals(anchor.right, result.panelRect.right)
        assertEquals(anchor.bottom, result.panelRect.bottom)
    }

    @Test
    fun testPlacementExplicitAlignmentHonouredWithSelection() {
        // Regression: an explicit side must not be silently replaced by centred placement.
        val anchor = Rect(100f, 400f, 300f, 440f)
        val result = placement(
            anchor = anchor,
            rowCount = 3,
            selectedIndex = 1,
            verticalAlignment = PopupVerticalAlignment.Top,
            horizontalAlignment = PopupHorizontalAlignment.Start,
        )
        assertTrue(result.opensDown)
        assertTrue(result.opensRight)
        assertEquals(anchor.top, result.panelRect.top)
        assertEquals(anchor.left, result.panelRect.left)
    }

    @Test
    fun testDefaultAlignmentIsAutoOnBothAxes() {
        assertEquals(PopupVerticalAlignment.Auto, PopupLayout().verticalAlignment)
        assertEquals(PopupHorizontalAlignment.Auto, PopupLayout().horizontalAlignment)
        assertEquals(PopupWidth.Wrap, PopupLayout().width)
    }

    @Test
    fun testDefaultLayoutWithSelectionCentresTheSelectedRow() {
        val anchor = Rect(100f, 500f, 300f, 540f)
        val anchorCenter = (anchor.top + anchor.bottom) / 2f
        val defaults = PopupLayout()

        val default = placement(
            anchor = anchor,
            rowCount = 6,
            selectedIndex = 2,
            verticalAlignment = defaults.verticalAlignment,
            horizontalAlignment = defaults.horizontalAlignment,
        )
        val explicitTop = placement(anchor, rowCount = 6, selectedIndex = 2, verticalAlignment = PopupVerticalAlignment.Top)

        assertEquals(anchorCenter, default.rowCenter(2), absoluteTolerance = 0.5f)
        assertTrue(
            abs(anchorCenter - explicitTop.rowCenter(2)) > 0.5f,
            "Auto and Top were expected to produce different placements here",
        )
    }

    @Test
    fun testDefaultLayoutWithoutSelectionComparesSpaceOnTheVerticalAxis() {
        val anchor = Rect(100f, 700f, 300f, 740f)
        val defaults = PopupLayout()
        val default = placement(anchor, rowCount = 6, verticalAlignment = defaults.verticalAlignment, horizontalAlignment = defaults.horizontalAlignment)
        val explicit = placement(anchor, rowCount = 6, verticalAlignment = PopupVerticalAlignment.Auto, horizontalAlignment = defaults.horizontalAlignment)

        assertEquals(explicit.panelRect, default.panelRect)
        assertEquals(anchor.bottom, default.panelRect.bottom, absoluteTolerance = 0.5f)
        assertTrue(default.panelRect.top < anchor.top, "the panel must extend above the anchor")
    }

    @Test
    fun testPlacementAutoWithSelectionCentresTheSelectedRow() {
        val anchor = Rect(100f, 500f, 300f, 540f)
        val result = placement(anchor, rowCount = 6, selectedIndex = 2)
        assertEquals((anchor.top + anchor.bottom) / 2f, result.rowCenter(2), absoluteTolerance = 0.5f)
    }

    @Test
    fun testPlacementAutoWithSelectionSeedsScrollForOffscreenSelection() {
        val result = placement(
            anchor = Rect(100f, 500f, 300f, 540f),
            rowCount = 20,
            selectedIndex = 18,
            maxHeight = PopupMaxHeight.Fixed(200.dp),
        )
        assertTrue(result.maxScrollPx > 0f)
        assertTrue(result.initialScrollPx > 0f)
        val selected = result.rowRect(18)
        assertTrue(selected.top >= result.panelRect.top)
        assertTrue(selected.bottom <= result.panelRect.bottom + 0.5f)
    }

    @Test
    fun testPlacementAutoWithSelectionStaysAlignedForScrollableList() {
        // Regression: scroll must be resolved before positioning so scrollable lists still centre.
        val anchor = Rect(100f, 500f, 300f, 540f)
        val result = placement(anchor, rowCount = 20, selectedIndex = 10, maxHeight = PopupMaxHeight.Fixed(200.dp))
        assertEquals((anchor.top + anchor.bottom) / 2f, result.rowCenter(10), absoluteTolerance = 0.5f)
    }

    @Test
    fun testPlacementAutoWithSelectionAlignsForEveryRow() {
        val anchor = Rect(100f, 600f, 300f, 640f)
        val anchorCenter = (anchor.top + anchor.bottom) / 2f

        for (index in 0 until 20) {
            val result = placement(anchor, rowCount = 20, selectedIndex = index, maxHeight = PopupMaxHeight.Fixed(200.dp))
            assertEquals(anchorCenter, result.rowCenter(index), absoluteTolerance = 0.5f)
        }
    }

    @Test
    fun testPlacementAutoWithSelectionKeepsTheRowInsideViewport() {
        val anchor = Rect(100f, 500f, 300f, 540f)
        for (index in 0 until 20) {
            val result = placement(anchor, rowCount = 20, selectedIndex = index, maxHeight = PopupMaxHeight.Fixed(200.dp))
            val row = result.rowRect(index)
            assertTrue(row.top >= result.panelRect.top, "row $index escaped the panel top")
            assertTrue(row.bottom <= result.panelRect.bottom + 0.5f, "row $index escaped the panel bottom")
        }
    }

    @Test
    fun testPlacementAutoWithSelectionPanelStaysInWindow() {
        for (index in 0 until 20) {
            val result = placement(
                anchor = Rect(100f, 500f, 300f, 540f),
                rowCount = 20,
                selectedIndex = index,
                maxHeight = PopupMaxHeight.Fixed(200.dp),
            )
            assertTrue(result.panelRect.top >= px.edgeMarginPx - 0.5f)
            assertTrue(result.panelRect.bottom <= windowSize.height - px.edgeMarginPx + 0.5f)
        }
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

    // endregion

    // region helpers

    @Test
    fun testContentHeightPx() {
        assertEquals(px.panelPaddingPx * 2f, with(density) { contentHeightPx(0, metrics) })
        assertEquals(px.panelPaddingPx * 2f + px.rowHeightPx, with(density) { contentHeightPx(1, metrics) })
        assertEquals(
            px.panelPaddingPx * 2f + 5 * px.rowHeightPx + 4 * px.rowSpacingPx,
            with(density) { contentHeightPx(5, metrics) },
        )
    }

    @Test
    fun testScrollDeltaToRevealRowAlreadyVisible() {
        assertEquals(0f, scrollDeltaToRevealRow(100f, 48f, 400f, 16f, 0f, 600f))
    }

    @Test
    fun testScrollDeltaToRevealRowBelowViewport() {
        // Row bottom at 500 exceeds visible bottom (400 - 16 = 384) by 116.
        assertEquals(116f, scrollDeltaToRevealRow(452f, 48f, 400f, 16f, 0f, 600f))
    }

    @Test
    fun testScrollDeltaToRevealRowClampedToMaxScroll() {
        assertEquals(600f, scrollDeltaToRevealRow(9000f, 48f, 400f, 16f, 0f, 600f))
    }

    @Test
    fun testCenteredScrollOffsetPxNoScroll() {
        assertEquals(0f, centeredScrollOffsetPx(100f, 400f, maxScrollPx = 0f))
    }

    @Test
    fun testCenteredScrollOffsetPxRowNearTop() {
        assertEquals(0f, centeredScrollOffsetPx(60f, 400f, maxScrollPx = 900f))
    }

    @Test
    fun testCenteredScrollOffsetPxCentresRow() {
        assertEquals(300f, centeredScrollOffsetPx(500f, 400f, maxScrollPx = 900f))
    }

    @Test
    fun testCenteredScrollOffsetPxClampedToMaxScroll() {
        assertEquals(120f, centeredScrollOffsetPx(5000f, 400f, maxScrollPx = 120f))
    }

    @Test
    fun testCenteredScrollOffsetPxCentresPanelWhenRowIsCentral() {
        val scroll = centeredScrollOffsetPx(800f, 400f, maxScrollPx = 2000f)
        assertEquals(200f, 800f - scroll, absoluteTolerance = 0.5f)
    }

    @Test
    fun testScrollDeltaToRevealRowNoScrollableContent() {
        assertEquals(0f, scrollDeltaToRevealRow(200f, 48f, 400f, 16f, 0f, maxScrollPx = 0f))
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

    // endregion
}
