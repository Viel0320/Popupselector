package com.viel.compose.popupselector

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** UI tests covering panel placement, row section alignment, flying row, typography, and colors. */
@OptIn(ExperimentalTestApi::class)
class PopupLayoutUiTest : BaseComposeUiTest() {

    @Test
    fun panelContentSeesTheCallSiteTextStyleUnderWindowHost() = runComposeUiTest {
        val probeColor = Color(0xFF00FF00)
        var expanded by mutableStateOf(false)
        setContent {
            CompositionLocalProvider(LocalTextStyle provides TextStyle(color = probeColor)) {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    layout = fixedLayout(PopupHostPolicy.Window),
                )
            }
        }

        openPanel()
        val probe = probeColor.value.toString()
        row(0).assertTextContains(probe, substring = true)
        row(1).assertTextContains(probe, substring = true)
    }

    @Test
    fun panelContentSeesTheCallSiteTextStyleUnderOverlayHost() = runComposeUiTest {
        val probeColor = Color(0xFFFF0000)
        var expanded by mutableStateOf(false)
        setContent {
            PopupOverlayContainer {
                CompositionLocalProvider(LocalTextStyle provides TextStyle(color = probeColor)) {
                    TestSelector(expanded, { expanded = it })
                }
            }
        }

        openPanel()
        val probe = probeColor.value.toString()
        row(0).assertTextContains(probe, substring = true)
        row(1).assertTextContains(probe, substring = true)
    }

    @Test
    fun explicitTextStyleOverridesTheAmbientOneUnderOverlayHost() = runComposeUiTest {
        val probeColor = Color(0xFF0000FF)
        var expanded by mutableStateOf(false)
        setContent {
            PopupOverlayContainer {
                CompositionLocalProvider(LocalTextStyle provides TextStyle(color = Color(0xFF00FF00))) {
                    TestSelector(
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                        style = PopupDefaults.style(textStyle = TextStyle(color = probeColor)),
                    )
                }
            }
        }

        openPanel()
        row(0).assertTextContains(probeColor.value.toString(), substring = true)
    }

    @Test
    fun selectedRowResolvesItsContentAgainstTheActiveColor() = runComposeUiTest {
        val contentColor = Color(0xFF111111)
        val activeColor = Color(0xFFFF00FF)
        var expanded by mutableStateOf(false)
        setContent {
            TestSelector(
                expanded = expanded,
                onExpandedChange = { expanded = it },
                items = colorProbeItems(),
                selectedIndex = 1,
                style = PopupDefaults.style(
                    colors = PopupDefaults.colors(content = contentColor, activeContent = activeColor),
                ),
            )
        }

        openPanel()
        row(1).assertTextContains(activeColor.value.toString(), substring = true)
        row(0).assertTextContains(contentColor.value.toString(), substring = true)
        row(2).assertTextContains(contentColor.value.toString(), substring = true)
    }

    @Test
    fun selectedRowFallsBackToTheContentColorWithoutAnActiveColor() = runComposeUiTest {
        val contentColor = Color(0xFF111111)
        var expanded by mutableStateOf(false)
        setContent {
            TestSelector(
                expanded = expanded,
                onExpandedChange = { expanded = it },
                items = colorProbeItems(),
                selectedIndex = 1,
                style = PopupStyle(PopupColors(contentColor)),
            )
        }

        openPanel()
        listOf(0, 1, 2).forEach { i ->
            row(i).assertTextContains(contentColor.value.toString(), substring = true)
        }
    }

    @Test
    fun scrollableListCentresTheSelectedRowOnTheTrigger() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        setContent {
            Box(Modifier.fillMaxSize().padding(top = 200.dp)) {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    items = probeItems(20),
                    selectedIndex = 10,
                    layout = PopupLayout(
                        width = PopupWidth.Fixed(240.dp),
                        maxHeight = PopupMaxHeight.Fixed(240.dp),
                    ),
                )
            }
        }

        openPanel()
        assertEquals(bounds(AnchorTag).centerY(), row(10).getUnclippedBoundsInRoot().centerY(), 2f)
    }

    @Test
    fun collapsedSizeMatchesTheNewlySelectedContent() = runComposeUiTest {
        val longLabel = "A much longer option label for width probing"
        var expanded by mutableStateOf(false)
        var selected by mutableStateOf<Int?>(0)
        setContent {
            TestSelector(
                expanded = expanded,
                onExpandedChange = { expanded = it },
                items = listOf(
                    PopupItem(0) { Text("S") },
                    PopupItem(1) { Text(longLabel) },
                ),
                selectedIndex = selected,
                onSelect = { selected = it },
                collapsedContent = null,
            )
        }
        fun anchorWidth() = bounds(AnchorTag).let { it.right - it.left }

        waitForIdle()
        val shortW = anchorWidth()

        selected = 1
        settle(2_000)
        val longW = anchorWidth()
        assertTrue(longW > shortW + 40.dp)

        selected = 0
        settle(2_000)
        assertEquals(shortW.value, anchorWidth().value, 1f)

        openPanel()
        assertTrue(expanded)

        onNodeWithText(longLabel).performClick()
        settle(2_000)
        assertFalse(expanded)
        assertEquals(longW.value, anchorWidth().value, 1f)
    }

    @Test
    fun inheritFollowsTheAmbientAlignmentContext() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        val inheritLayout = PopupLayout(
            width = PopupWidth.Fixed(240.dp),
            verticalAlignment = PopupVerticalAlignment.Inherit,
            horizontalAlignment = PopupHorizontalAlignment.Inherit,
        )
        setContent {
            PopupOverlayContainer {
                CompositionLocalProvider(LocalPopupAlignment provides Alignment.BottomEnd) {
                    Box(Modifier.fillMaxSize().padding(top = 300.dp, start = 300.dp)) {
                        TestSelector(
                            expanded = expanded,
                            onExpandedChange = { expanded = it },
                            selectedIndex = 0,
                            layout = inheritLayout,
                        )
                    }
                }
            }
        }

        openPanel()
        val anchor = bounds(AnchorTag)
        assertEquals(anchor.bottom.value - 16f, row(2).getUnclippedBoundsInRoot().bottom.value, 1f)
        assertEquals(anchor.right.value, row(0).getUnclippedBoundsInRoot().right.value, 1f)
    }

    @Test
    fun inheritFallsBackToTheLibraryDefaultsWithoutAmbient() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        val inheritLayout = PopupLayout(
            width = PopupWidth.Fixed(240.dp),
            verticalAlignment = PopupVerticalAlignment.Inherit,
            horizontalAlignment = PopupHorizontalAlignment.Inherit,
        )
        setContent {
            Box(Modifier.fillMaxSize().padding(top = 100.dp, start = 100.dp)) {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    selectedIndex = 0,
                    layout = inheritLayout,
                )
            }
        }

        openPanel()
        val anchor = bounds(AnchorTag)
        val firstRow = row(0).getUnclippedBoundsInRoot()
        assertEquals(anchor.centerY(), firstRow.centerY(), 1f)
        assertEquals(anchor.left.value, firstRow.left.value, 1f)
    }

    @Test
    fun noSelectionComparesSpaceInsteadOfCentringRow() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        setContent {
            Box(Modifier.fillMaxSize().padding(top = 100.dp, start = 100.dp)) {
                TestSelector(expanded, { expanded = it })
            }
        }

        openPanel()
        assertEquals(bounds(AnchorTag).top.value + 16f, row(0).getUnclippedBoundsInRoot().top.value, 1f)
    }

    @Test
    fun itemSectionsAlignAcrossRows() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        setContent {
            TestSelector(
                expanded = expanded,
                onExpandedChange = { expanded = it },
                items = sectionItems(),
                layout = PopupLayout(width = PopupWidth.Wrap),
                collapsedContent = null,
            )
        }

        openPanel()
        assertEquals(unmergedBounds("A").left.value, unmergedBounds("A much longer label").left.value, 0.5f)
        assertEquals(unmergedBounds("1").right.value, unmergedBounds("45").right.value, 0.5f)
    }

    @Test
    fun itemSectionsFollowTheTextDirection() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        setContent {
            PopupOverlayContainer {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    TestSelector(
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                        items = sectionItems(),
                        layout = PopupLayout(width = PopupWidth.Wrap),
                        collapsedContent = null,
                    )
                }
            }
        }

        openPanel()
        assertEquals(unmergedBounds("A").right.value, unmergedBounds("A much longer label").right.value, 0.5f)
        assertEquals(unmergedBounds("1").left.value, unmergedBounds("45").left.value, 0.5f)
    }

    @Test
    fun sectionsAreJustifiedCountsPinnedToTheTrailingEdge() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        setContent {
            TestSelector(
                expanded = expanded,
                onExpandedChange = { expanded = it },
                items = sectionItems(),
                layout = PopupLayout(width = PopupWidth.Fixed(300.dp)),
                collapsedContent = null,
            )
        }

        openPanel()
        assertEquals(unmergedBounds("A").left.value, unmergedBounds("A much longer label").left.value, 0.5f)
        assertEquals(unmergedBounds("1").right.value, unmergedBounds("45").right.value, 0.5f)
    }

    @Test
    fun longLabelsClampTheContentSectionAndKeepTheCountVisible() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        val items = listOf(
            textPopupItem("long", "An extremely long label that far exceeds the panel width", count = 42),
            textPopupItem("short", "Short", count = 7),
        )
        setContent {
            Box(Modifier.fillMaxSize().padding(top = 100.dp, start = 100.dp)) {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    items = items,
                    collapsedContent = null,
                )
            }
        }

        openPanel()
        val panelRight = bounds(AnchorTag).left.value + 240f
        val countLong = unmergedBounds("42").right.value
        assertTrue(countLong <= panelRight - PopupMetrics().horizontalPadding.value + 0.5f)
        assertEquals(countLong, unmergedBounds("7").right.value, 0.5f)
    }

    @Test
    fun flyingRowSectionsInterpolateBetweenTheTwoHandoverLayouts() = runComposeUiTest {
        var fraction by mutableStateOf(1f)
        setContent {
            Box(Modifier.width(300.dp)) {
                PopupRowContent(
                    item = PopupItem(0, count = { Text("9") }) { Text("Lbl") },
                    contentColor = Color.Black,
                    metrics = PopupMetrics(),
                    sections = RowSectionWidths(120f, 30f, listOf(48f), listOf(14f)),
                    layout = RowSectionLayout.Flying(0, { fraction }, rowContentWidthPx = 300f),
                )
            }
        }

        fraction = 0f
        waitForIdle()
        assertEquals(48f + 12f, unmergedBounds("9").left.value, 0.5f)

        fraction = 1f
        waitForIdle()
        assertEquals(300f - 14f, unmergedBounds("9").left.value, 0.5f)
    }

    @Test
    fun flyingRowClampsALabelWiderThanTheTrigger() = runComposeUiTest {
        var fraction by mutableStateOf(1f)
        setContent {
            Box(Modifier.width(300.dp)) {
                PopupRowContent(
                    item = PopupItem(0, count = { Text("9") }) { Text("A long label") },
                    contentColor = Color.Black,
                    metrics = PopupMetrics(),
                    sections = RowSectionWidths(200f, 30f, listOf(800f), listOf(14f)),
                    layout = RowSectionLayout.Flying(
                        itemIndex = 0,
                        morphFraction = { fraction },
                        rowContentWidthPx = 300f,
                        collapsedContentWidthPx = { 260f },
                    ),
                )
            }
        }

        fraction = 0f
        waitForIdle()
        assertEquals(260f - 14f, unmergedBounds("9").left.value, 0.5f)

        fraction = 1f
        waitForIdle()
        assertEquals(300f - 14f, unmergedBounds("9").left.value, 0.5f)

        fraction = 0.5f
        waitForIdle()
        assertTrue(unmergedBounds("9").left.value in 246f..287f)
    }

    @Test
    fun anchorBoundsIgnoreWindowClipping() = runComposeUiTest {
        var measured by mutableStateOf<Rect?>(null)
        setContent {
            Box(Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .offset(y = (-10).dp)
                        .size(width = 120.dp, height = 32.dp)
                        .trackAnchorBounds { measured = it },
                )
            }
        }

        waitForIdle()
        val rect = assertNotNull(measured)
        assertEquals(-10f, rect.top, 0.5f)
        assertEquals(32f, rect.bottom - rect.top, 0.5f)
    }

    @Test
    fun wrapPanelRealignsCountsAcrossReopen() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        val items = sectionItems()
        setContent {
            PopupOverlayContainer {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    items = items,
                    layout = PopupLayout(width = PopupWidth.Wrap),
                    collapsedContent = null,
                )
            }
        }

        openPanel()
        val firstRight = unmergedBounds("45").right.value

        runOnIdle { expanded = false }
        settle()

        openPanel()
        assertEquals(firstRight, unmergedBounds("45").right.value, 0.5f)
        assertEquals(unmergedBounds("1").right.value, unmergedBounds("45").right.value, 0.5f)
    }

    @Test
    fun wrapPanelRemeasuresWhenItemsChangeWhileExpanded() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var items by mutableStateOf(
            listOf(
                textPopupItem(0, "A", count = 1),
                textPopupItem(1, "B", count = 2),
            ),
        )
        setContent {
            PopupOverlayContainer {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    items = items,
                    layout = PopupLayout(width = PopupWidth.Wrap),
                    collapsedContent = null,
                )
            }
        }

        openPanel()
        val initialRight = unmergedBounds("2").right.value

        runOnIdle {
            items = listOf(
                textPopupItem(0, "A", count = 1),
                textPopupItem(1, "A much longer dynamic label", count = 456),
            )
        }
        settle()

        val updatedRight = unmergedBounds("456").right.value
        assertTrue(updatedRight > initialRight + 20f)
        assertEquals(unmergedBounds("1").right.value, updatedRight, 0.5f)
    }

    @Test
    fun wrapPanelRemeasuresWhenAmbientTextStyleChangesWithPartialStyleOverride() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var fontSize by mutableStateOf(12.sp)
        // Drive width from LocalTextStyle.fontSize directly so Robolectric glyph metrics don't mask changes.
        val items = listOf(
            PopupItem(0, count = { Text("1") }) { Box(Modifier.size(24.dp, 16.dp)) },
            PopupItem(1, count = { Text("45") }) {
                val width = LocalTextStyle.current.fontSize.value.dp * 6
                Box(Modifier.size(width, 16.dp))
            },
        )
        setContent {
            PopupOverlayContainer {
                CompositionLocalProvider(LocalTextStyle provides TextStyle(fontSize = fontSize)) {
                    TestSelector(
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                        items = items,
                        style = PopupDefaults.style(textStyle = TextStyle(color = Color.Blue)),
                        layout = PopupLayout(width = PopupWidth.Wrap),
                        collapsedContent = null,
                    )
                }
            }
        }

        openPanel()
        val smallRight = unmergedBounds("45").right.value

        runOnIdle { fontSize = 28.sp }
        settle()
        assertTrue(unmergedBounds("45").right.value > smallRight + 50f)
    }
}
