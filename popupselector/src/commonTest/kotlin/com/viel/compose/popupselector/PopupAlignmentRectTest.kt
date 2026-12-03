package com.viel.compose.popupselector

import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Unit tests for directional axis resolution, ambient alignment decomposition, and [resolvePanelRect]. */
class PopupAlignmentRectTest {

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

    @Test
    fun testResolvePanelRectPlacementAndClamping() {
        assertEquals(Rect(100f, 150f, 300f, 450f), panelRect())
        assertEquals(
            Rect(100f, 240f, 300f, 540f),
            panelRect(anchor = Rect(100f, 500f, 250f, 540f), opensDown = false),
        )
        assertEquals(Rect(100f, 16f, 300f, 316f), panelRect(opensDown = false))
    }

    @Test
    fun testResolvePanelRectEdgeAndOversizedClamping() {
        val rectClamped = panelRect(anchor = Rect(700f, 150f, 780f, 190f))
        val expectedMaxLeft = 800f - 16f - 200f
        assertEquals(expectedMaxLeft, rectClamped.left)
        assertEquals(expectedMaxLeft + 200f, rectClamped.right)

        val rectOversized = panelRect(panelWidthPx = 9999f)
        assertEquals(16f, rectOversized.left)
        assertEquals(800f - 16f, rectOversized.right)
        assertEquals(800f - 32f, rectOversized.width)

        // maxLeft < edgeMargin: the coerceIn branch must be skipped, not throw.
        val rectWiderThanWindow = panelRect(panelWidthPx = 900f)
        assertEquals(16f, rectWiderThanWindow.left)
        assertTrue(rectWiderThanWindow.right <= 800f - 16f)

        // Regression: an anchor inside the edge margin must not push the panel past the safe area.
        val rectNearBottom = panelRect(anchor = Rect(100f, 960f, 200f, 990f), opensDown = false)
        assertTrue(rectNearBottom.bottom <= 1000f - 16f + 0.5f)
        assertTrue(rectNearBottom.top >= 16f - 0.5f)
    }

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
}
