package com.viel.compose.popupselector

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PopupNavigationTest {

    private fun items(vararg enabled: Boolean): List<PopupItem> = enabled.map { isEnabled ->
        PopupItem(key = isEnabled, enabled = isEnabled, content = {})
    }

    private fun reveal(
        index: Int,
        viewportHeightPx: Float = 300f,
        scrollOffsetPx: Float = 0f,
        maxScrollPx: Float = 500f,
    ): Float? = scrollDeltaToReveal(
        index = index,
        rowHeightPx = 48f,
        rowSpacingPx = 4f,
        panelPaddingPx = 8f,
        viewportHeightPx = viewportHeightPx,
        scrollOffsetPx = scrollOffsetPx,
        maxScrollPx = maxScrollPx,
    )

    // region nextFocusIndex

    @Test
    fun testNextFocusIndexMovesDown() {
        val list = items(true, true, true)
        assertEquals(1, nextFocusIndex(list, from = 0, moveDown = true))
        assertEquals(2, nextFocusIndex(list, from = 1, moveDown = true))
    }

    @Test
    fun testNextFocusIndexWrapsAround() {
        val list = items(true, true, true)
        assertEquals(0, nextFocusIndex(list, from = 2, moveDown = true))
        assertEquals(2, nextFocusIndex(list, from = 0, moveDown = false))
    }

    @Test
    fun testNextFocusIndexSkipsDisabledRows() {
        val list = items(true, false, false, true)
        assertEquals(3, nextFocusIndex(list, from = 0, moveDown = true))
        assertEquals(0, nextFocusIndex(list, from = 3, moveDown = true))
        assertEquals(0, nextFocusIndex(list, from = 3, moveDown = false))
    }

    @Test
    fun testNextFocusIndexAllDisabledReturnsNull() {
        val list = items(false, false)
        assertNull(nextFocusIndex(list, from = 0, moveDown = true))
        assertNull(nextFocusIndex(list, from = 0, moveDown = false))
    }

    @Test
    fun testNextFocusIndexEmptyList() {
        assertNull(nextFocusIndex(emptyList(), from = 0, moveDown = true))
    }

    @Test
    fun testNextFocusIndexSingleEnabledRowStays() {
        val list = items(false, true, false)
        assertEquals(1, nextFocusIndex(list, from = 1, moveDown = true))
        assertEquals(1, nextFocusIndex(list, from = 1, moveDown = false))
    }

    @Test
    fun testNextFocusIndexFromUnselectedStartsAtEnds() {
        val list = items(true, true, true)
        assertEquals(0, nextFocusIndex(list, from = -1, moveDown = true))
        assertEquals(2, nextFocusIndex(list, from = -1, moveDown = false))

        assertEquals(1, nextFocusIndex(items(true, true), from = -1, moveDown = false))
        assertEquals(1, nextFocusIndex(items(true, true, false), from = -1, moveDown = false))
    }

    @Test
    fun testKeyboardCursorArrowUpWithoutSelectionLandsOnLastEnabled() {
        val list = items(true, true, true)
        val cursor = PopupKeyboardCursor(list, selectedIndex = null)
        assertEquals(2, cursor.move(list, moveDown = false))
        assertEquals(2, cursor.index)
    }

    // endregion

    // region scrollDeltaToReveal

    @Test
    fun testScrollDeltaToRevealNoChangeWhenVisible() {
        assertNull(reveal(index = 1))
    }

    @Test
    fun testScrollDeltaToRevealScrollsDownForRowBelowViewport() {
        // Row 10 top = 8 + 10*52 = 528, bottom = 576. Visible bottom = 300 - 8 = 292. Delta = 284.
        assertEquals(284f, reveal(index = 10))
    }

    @Test
    fun testScrollDeltaToRevealScrollsUpForRowAboveViewport() {
        // With scroll = 200, row 0 top = 8 - 200 = -192 < top bound 8. Delta = -200.
        assertEquals(-200f, reveal(index = 0, scrollOffsetPx = 200f))
    }

    @Test
    fun testScrollDeltaToRevealClampedAtMaxScroll() {
        assertEquals(120f, reveal(index = 100, maxScrollPx = 120f))
    }

    @Test
    fun testScrollDeltaToRevealNoChangeWhenAlreadyAtMaxScroll() {
        assertNull(reveal(index = 100, scrollOffsetPx = 120f, maxScrollPx = 120f))
    }

    @Test
    fun testScrollDeltaToRevealUnscrollableContent() {
        assertNull(reveal(index = 50, maxScrollPx = 0f))
    }

    // endregion

    // region scrollDeltaToRevealRow

    @Test
    fun testScrollDeltaToRevealRowBothEdgesViolatedAlignsTheTop() {
        // A row taller than the padded viewport violates both edges at once: top (4 < 8) and
        // bottom (52 > 42). The keyboard reveal aligns the row's TOP with the padding.
        val delta = scrollDeltaToRevealRow(
            rowTopPx = 4f,
            rowHeightPx = 48f,
            viewportHeightPx = 50f,
            panelPaddingPx = 8f,
            scrollOffsetPx = 20f,
            maxScrollPx = 100f,
        )
        assertEquals(-4f, delta)
    }

    @Test
    fun testScrollDeltaToRevealRowBothEdgesViolatedClampedAtZero() {
        val delta = scrollDeltaToRevealRow(
            rowTopPx = 2f,
            rowHeightPx = 48f,
            viewportHeightPx = 50f,
            panelPaddingPx = 8f,
            scrollOffsetPx = 0f,
            maxScrollPx = 100f,
        )
        assertEquals(0f, delta)
    }

    @Test
    fun testScrollDeltaToRevealKeepsTheTopEdgePreferenceForTallRows() {
        // Row 1 top = 8 + 52 = 60; at scroll 56 its top is 4 (< 8) and bottom is 52 (> 42).
        assertEquals(-4f, reveal(index = 1, viewportHeightPx = 50f, scrollOffsetPx = 56f, maxScrollPx = 100f))
    }

    // endregion
}
