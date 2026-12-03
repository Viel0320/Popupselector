package com.viel.compose.popupselector

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val anchorLabel = "SELECT"

@OptIn(ExperimentalTestApi::class)
class PopupPanelUiTest : BaseComposeUiTest() {

    private val anchorTag = "popup-anchor"

    private fun rowLabel(i: Int) = "Item $i"

    private fun probeItems(count: Int = 3): List<PopupItem> = List(count) { i ->
        PopupItem(i) { Text("${rowLabel(i)} ${LocalTextStyle.current.color.value}") }
    }

    private fun colorProbeItems(count: Int = 3): List<PopupItem> = List(count) { i ->
        PopupItem(i) { Text("${rowLabel(i)} ${LocalContentColor.current.value}") }
    }

    private fun sectionItems(): List<PopupItem> = listOf(
        textPopupItem(0, "A", count = 1),
        textPopupItem(1, "A much longer label", count = 45),
    )

    private fun fixedLayout(host: PopupHostPolicy = PopupHostPolicy.Overlay()) =
        PopupLayout(width = PopupWidth.Fixed(240.dp), host = host)

    @Composable
    private fun RowScope.AnchorLabel() = Text(anchorLabel)

    private fun ComposeUiTest.settle(ms: Long = 1_000) {
        waitForIdle()
        mainClock.advanceTimeBy(ms)
        waitForIdle()
    }

    private fun ComposeUiTest.openPanel() {
        onNodeWithTag(anchorTag).performClick()
        settle()
    }

    private fun ComposeUiTest.row(i: Int) = onNodeWithText(rowLabel(i), substring = true)

    private fun ComposeUiTest.bounds(tag: String) = onNodeWithTag(tag).getUnclippedBoundsInRoot()

    private fun ComposeUiTest.unmergedBounds(text: String) =
        onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun DpRect.centerY() = ((top + bottom) / 2f).value

    @Composable
    private fun TestSelector(
        expanded: Boolean,
        onExpandedChange: (Boolean) -> Unit,
        items: List<PopupItem> = probeItems(),
        selectedIndex: Int? = null,
        onSelect: (Int) -> Unit = {},
        style: PopupStyle = PopupDefaults.style(),
        layout: PopupLayout = fixedLayout(),
        surface: PopupSurface = PopupDefaults.surface(),
        collapsedContent: (@Composable RowScope.() -> Unit)? = { AnchorLabel() },
    ) {
        PopupSelector(
            items = items,
            expanded = expanded,
            onExpandedChange = onExpandedChange,
            onSelect = onSelect,
            modifier = Modifier.testTag(anchorTag),
            selectedIndex = selectedIndex,
            style = style,
            layout = layout,
            surface = surface,
            collapsedContent = collapsedContent,
        )
    }

    @Test
    fun anchorClickTogglesExpansion() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        setContent { TestSelector(expanded, { expanded = it }) }

        openPanel()
        assertTrue(expanded)

        openPanel()
        assertFalse(expanded)
    }

    @Test
    fun clickingARowSelectsItAndDismissesThePanel() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var selected by mutableStateOf<Int?>(null)
        var dismissCount = 0
        setContent {
            TestSelector(
                expanded = expanded,
                onExpandedChange = {
                    expanded = it
                    if (!it) dismissCount++
                },
                selectedIndex = selected,
                onSelect = { selected = it },
            )
        }

        openPanel()
        assertTrue(expanded)

        row(1).performClick()
        settle()
        assertEquals(1, selected)
        assertTrue(dismissCount > 0)
    }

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
        assertEquals(bounds(anchorTag).centerY(), row(10).getUnclippedBoundsInRoot().centerY(), 2f)
    }

    @Test
    fun disabledRowsRejectClicks() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var selected by mutableStateOf<Int?>(null)
        val list = listOf(
            PopupItem(0, enabled = true) { Text(rowLabel(0)) },
            PopupItem(1, enabled = false) { Text(rowLabel(1)) },
        )
        setContent {
            TestSelector(
                expanded = expanded,
                onExpandedChange = { expanded = it },
                items = list,
                selectedIndex = selected,
                onSelect = { selected = it },
            )
        }

        openPanel()
        row(1).performClick()
        settle()
        assertNull(selected)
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
        fun anchorWidth() = bounds(anchorTag).let { it.right - it.left }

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
        val anchor = bounds(anchorTag)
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
        val anchor = bounds(anchorTag)
        val firstRow = row(0).getUnclippedBoundsInRoot()
        assertEquals(anchor.centerY(), firstRow.centerY(), 1f)
        assertEquals(anchor.left.value, firstRow.left.value, 1f)
    }

    @Test
    fun enterDoesNothingUntilTheCursorIsEngaged() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var selected by mutableStateOf<Int?>(null)
        setContent {
            PopupOverlayContainer {
                TestSelector(expanded, { expanded = it }, onSelect = { selected = it })
            }
        }

        openPanel()
        assertTrue(expanded)

        onNodeWithTag(anchorTag).performKeyInput { pressKey(Key.Enter) }
        settle()
        assertNull(selected)

        onNodeWithTag(anchorTag).performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        onNodeWithTag(anchorTag).performKeyInput { pressKey(Key.Enter) }
        settle()
        assertEquals(0, selected)
        assertFalse(expanded)

        openPanel()
        onNodeWithTag(anchorTag).performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        onNodeWithTag(anchorTag).performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        onNodeWithTag(anchorTag).performKeyInput { pressKey(Key.Enter) }
        settle()
        assertEquals(1, selected)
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
        assertEquals(bounds(anchorTag).top.value + 16f, row(0).getUnclippedBoundsInRoot().top.value, 1f)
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
        val panelRight = bounds(anchorTag).left.value + 240f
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
    fun collapsingPanelReleasesUnderlyingClicksAndIgnoresKeyboard() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var selectCount = 0
        var behindClicks = 0
        val hostState = PopupOverlayHostState()
        setContent {
            PopupOverlayContainer(state = hostState) {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(80.dp)
                            .testTag("behind-button")
                            .clickable { behindClicks++ },
                    )
                    TestSelector(
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                        selectedIndex = 0,
                        onSelect = { selectCount++ },
                        layout = fixedLayout(PopupHostPolicy.Overlay(hostState)),
                    )
                }
            }
        }

        openPanel()
        assertTrue(expanded)

        mainClock.autoAdvance = false
        row(1).performClick()
        mainClock.advanceTimeBy(48)
        assertFalse(expanded)
        assertEquals(1, selectCount)
        assertEquals(1, hostState.entries.size)

        onNodeWithTag("behind-button").performClick()
        mainClock.advanceTimeByFrame()
        assertEquals(1, behindClicks)

        onNodeWithTag(anchorTag).performKeyInput { pressKey(Key.Enter) }
        mainClock.advanceTimeByFrame()
        assertEquals(1, selectCount)

        mainClock.autoAdvance = true
        settle()
        assertEquals(0, hostState.entries.size)
    }

    @Test
    fun reopeningMidCollapseDoesNotUnmountPanelHost() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        val hostState = PopupOverlayHostState()
        setContent {
            PopupOverlayContainer(state = hostState) {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    selectedIndex = 0,
                    layout = fixedLayout(PopupHostPolicy.Overlay(hostState)),
                )
            }
        }

        openPanel()
        val initialOwner = hostState.entries.single().owner

        mainClock.autoAdvance = false
        runOnIdle { expanded = false }
        mainClock.advanceTimeBy(48)
        assertEquals(1, hostState.entries.size)

        runOnIdle { expanded = true }
        mainClock.advanceTimeBy(48)
        assertEquals(initialOwner, hostState.entries.single().owner)

        mainClock.autoAdvance = true
        settle()
        assertEquals(1, hostState.entries.size)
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
    fun shiftTabMovesCursorBackwardAndBackKeyDismissesOverlay() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var selected by mutableStateOf<Int?>(null)
        setContent {
            PopupOverlayContainer {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    selectedIndex = selected,
                    onSelect = { selected = it },
                )
            }
        }

        openPanel()
        onNodeWithTag(anchorTag).performKeyInput {
            pressKey(Key.Tab)
            pressKey(Key.Tab)
            withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) }
            pressKey(Key.Enter)
        }
        settle()
        assertEquals(0, selected)
        assertFalse(expanded)

        openPanel()
        assertTrue(expanded)

        onNodeWithTag(anchorTag).performKeyInput { pressKey(Key.Back) }
        settle()
        assertFalse(expanded)
    }

    @Test
    fun dismissingPanelRestoresFocusToAnchor() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var inputModeManager: InputModeManager? = null
        setContent {
            inputModeManager = LocalInputModeManager.current
            PopupOverlayContainer {
                TestSelector(expanded, { expanded = it }, selectedIndex = 0)
            }
        }

        openPanel()
        // Exit Android touch mode as a hardware keyboard press does so clickable accepts focus.
        runOnIdle { assertNotNull(inputModeManager).requestInputMode(InputMode.Keyboard) }
        onNodeWithTag(anchorTag).performKeyInput { pressKey(Key.Escape) }
        settle()
        assertFalse(expanded)
        onNodeWithText(anchorLabel).assertIsFocused()
    }

    @Test
    fun collapsingPanelDoesNotStealFocusMovedDuringCollapse() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        val otherFocus = FocusRequester()
        setContent {
            PopupOverlayContainer {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(80.dp)
                            .testTag("other-focusable")
                            .focusRequester(otherFocus)
                            .focusable()
                            .clickable { otherFocus.requestFocus() },
                    )
                    TestSelector(expanded, { expanded = it }, selectedIndex = 0)
                }
            }
        }

        openPanel()
        mainClock.autoAdvance = false
        row(1).performClick()
        mainClock.advanceTimeBy(48)
        assertFalse(expanded)

        onNodeWithTag("other-focusable").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithTag("other-focusable").assertIsFocused()

        mainClock.autoAdvance = true
        settle()
        onNodeWithTag("other-focusable").assertIsFocused()
        onNodeWithText(anchorLabel).assertIsNotFocused()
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
    fun customSurfaceThreadsLiveShapeAndDefaultsPreserveThemeAndOutline() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var selected by mutableStateOf<Int?>(null)
        var anchorShapeSeen = false
        var panelShapeProvider: (() -> Shape)? = null
        var plainCorner: PopupSurface? = null
        var haloOff: PopupSurface? = null
        var haloOn: PopupSurface? = null

        setContent {
            plainCorner = PopupDefaults.surface(collapsedCorner = 50.dp, expandedCorner = 16.dp)
            haloOff = PopupDefaults.surface(clipShell = false, anchor = null) { Modifier }
            haloOn = PopupDefaults.surface(clipShell = false, anchor = { Modifier }) { Modifier }
            PopupOverlayContainer {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    selectedIndex = selected,
                    onSelect = { selected = it },
                    surface = PopupDefaults.surface(
                        collapsedCorner = 8.dp,
                        expandedCorner = 16.dp,
                        clipShell = false,
                        anchor = {
                            anchorShapeSeen = true
                            Modifier.testTag("helper-anchor")
                        },
                        panel = { shape ->
                            panelShapeProvider = shape
                            Modifier.testTag("helper-panel")
                        },
                    ),
                )
            }
        }

        waitForIdle()
        assertTrue(anchorShapeSeen)
        val plain = assertNotNull(plainCorner)
        assertEquals(50.dp, plain.collapsed.corner)
        assertEquals(1.dp, plain.collapsed.borderWidth)
        assertEquals(16.dp, plain.expanded.corner)
        assertEquals(6.dp, plain.expanded.elevation)
        assertTrue(plain.expanded.container.alpha > 0.9f)
        assertEquals(1.dp, assertNotNull(haloOff).collapsed.borderWidth)
        assertEquals(0.dp, assertNotNull(haloOn).collapsed.borderWidth)

        openPanel()
        assertNotNull(assertNotNull(panelShapeProvider).invoke())

        row(1).performClick()
        settle()
        assertEquals(1, selected)
        assertFalse(expanded)
    }

    @Test
    fun panelOnlyCustomSurfaceRendersBackdropLayerAndSelectsCleanly() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var selected by mutableStateOf<Int?>(null)
        setContent {
            PopupOverlayContainer {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    selectedIndex = selected,
                    onSelect = { selected = it },
                    surface = PopupDefaults.surface(expandedCorner = 14.dp, clipShell = false) {
                        Modifier.testTag("panel-only-material")
                    },
                )
            }
        }

        openPanel()
        onNodeWithTag("panel-only-material").assertExists()

        row(0).performClick()
        settle()
        assertEquals(0, selected)
        assertFalse(expanded)
    }

    @Test
    fun panelOnlyCustomSurfacePrewarmsOnPressWithTwoDrawsAndUnmountsPromptly() = runComposeUiTest {
        val hostState = PopupOverlayHostState()
        var panelInvocations = 0
        var drawCount = 0
        var hostExecutesDraws = false
        setContent {
            PopupOverlayContainer(state = hostState) {
                Box(
                    Modifier
                        .size(1.dp)
                        .drawWithContent {
                            drawContent()
                            hostExecutesDraws = true
                        },
                )
                TestSelector(
                    expanded = false,
                    onExpandedChange = {},
                    surface = PopupDefaults.surface(expandedCorner = 14.dp) {
                        panelInvocations++
                        Modifier.drawWithContent {
                            drawContent()
                            drawCount++
                        }
                    },
                    layout = fixedLayout(PopupHostPolicy.Overlay(hostState)),
                )
            }
        }

        // Resting selectors must not mount a prewarm probe before interaction.
        mainClock.advanceTimeBy(100)
        waitForIdle()
        assertEquals(0, panelInvocations)
        assertEquals(0, hostState.entries.size)

        // Pressing the trigger mounts the probe in the dedicated prewarm slot without polluting
        // overlay entries, drives two real draw passes, and tears down promptly.
        mainClock.autoAdvance = false
        onNodeWithTag(anchorTag).performTouchInput { down(center) }
        assertTrue(hostState.hasActivePrewarm)
        assertEquals(0, hostState.entries.size)
        var frames = 0
        while (frames < 12 && (frames < 2 || hostState.hasActivePrewarm)) {
            mainClock.advanceTimeByFrame()
            waitForIdle()
            frames++
        }
        if (hostExecutesDraws) {
            assertTrue(drawCount >= 2, "Expected at least 2 draws, got $drawCount after $frames frames")
            assertTrue(frames <= 5, "Expected early teardown after 2 draws, took $frames frames")
        }
        assertFalse(hostState.hasActivePrewarm)
        assertEquals(0, hostState.entries.size)

        onNodeWithTag(anchorTag).performTouchInput { cancel() }
        mainClock.autoAdvance = true
        waitForIdle()
        val afterFirstWarm = panelInvocations
        assertTrue(afterFirstWarm > 0)

        // Subsequent presses on the same warmed material do not remount a probe.
        onNodeWithTag(anchorTag).performTouchInput { down(center) }
        assertFalse(hostState.hasActivePrewarm)
        mainClock.advanceTimeBy(100)
        waitForIdle()
        onNodeWithTag(anchorTag).performTouchInput { cancel() }
        waitForIdle()
        assertEquals(afterFirstWarm, panelInvocations)
        assertEquals(0, hostState.entries.size)
    }

    @Test
    fun hoverPrewarmsOnDemandSkipsParentRecomposeAndRewarmsOnMaterialSwitch() = runComposeUiTest {
        val hostState = PopupOverlayHostState()
        var useGlass by mutableStateOf(false)
        var parentTick by mutableStateOf(0)
        var blurWarms = 0
        var glassWarms = 0

        setContent {
            PopupOverlayContainer(state = hostState) {
                val tick = parentTick
                val surface = if (useGlass) {
                    PopupSurface(
                        material = PopupMaterial {
                            @Suppress("UNUSED_EXPRESSION")
                            tick
                            glassWarms++
                            Modifier
                        },
                    )
                } else {
                    PopupSurface(
                        material = PopupMaterial {
                            @Suppress("UNUSED_EXPRESSION")
                            tick
                            blurWarms++
                            Modifier
                        },
                    )
                }
                TestSelector(
                    expanded = false,
                    onExpandedChange = {},
                    surface = surface,
                    layout = fixedLayout(PopupHostPolicy.Overlay(hostState)),
                )
            }
        }

        waitForIdle()
        assertEquals(0, blurWarms)

        onNodeWithTag(anchorTag).performMouseInput { enter(center) }
        mainClock.advanceTimeBy(100)
        waitForIdle()
        val firstBlur = blurWarms
        assertTrue(firstBlur > 0)
        assertEquals(0, hostState.entries.size)

        // Unrelated parent recomposition must not trigger another prewarm for the same material.
        runOnIdle { parentTick++ }
        onNodeWithTag(anchorTag).performMouseInput {
            exit()
            enter(center)
        }
        mainClock.advanceTimeBy(100)
        waitForIdle()
        assertEquals(firstBlur, blurWarms)

        // Switching materials stays idle until the next interaction intent.
        runOnIdle { useGlass = true }
        mainClock.advanceTimeBy(100)
        waitForIdle()
        assertEquals(0, glassWarms)

        onNodeWithTag(anchorTag).performMouseInput {
            exit()
            enter(center)
        }
        mainClock.advanceTimeBy(100)
        waitForIdle()
        assertTrue(glassWarms > 0)
        assertEquals(0, hostState.entries.size)
    }

    @Test
    fun multipleSelectorsSharingMaterialDeduplicatePrewarmAcrossHost() = runComposeUiTest {
        val hostState = PopupOverlayHostState()
        var panelInvocations = 0
        setContent {
            PopupOverlayContainer(state = hostState) {
                val sharedSurface = PopupDefaults.surface(expandedCorner = 16.dp) {
                    panelInvocations++
                    Modifier
                }
                val overlayLayout = fixedLayout(PopupHostPolicy.Overlay(hostState))
                Box(Modifier.fillMaxSize()) {
                    PopupSelector(
                        items = probeItems(),
                        expanded = false,
                        onExpandedChange = {},
                        onSelect = {},
                        modifier = Modifier.testTag("selector-a"),
                        surface = sharedSurface,
                        layout = overlayLayout,
                        collapsedContent = { Text("A") },
                    )
                    PopupSelector(
                        items = probeItems(),
                        expanded = false,
                        onExpandedChange = {},
                        onSelect = {},
                        modifier = Modifier.padding(top = 80.dp).testTag("selector-b"),
                        surface = sharedSurface,
                        layout = overlayLayout,
                        collapsedContent = { Text("B") },
                    )
                }
            }
        }

        waitForIdle()
        assertEquals(0, panelInvocations)

        onNodeWithTag("selector-a").performTouchInput { down(center) }
        mainClock.advanceTimeBy(100)
        waitForIdle()
        onNodeWithTag("selector-a").performTouchInput { cancel() }
        waitForIdle()
        val afterFirst = panelInvocations
        assertTrue(afterFirst > 0)
        assertEquals(0, hostState.entries.size)

        // Interacting with a sibling selector sharing the same material reuses the host's warmed state.
        onNodeWithTag("selector-b").performTouchInput { down(center) }
        mainClock.advanceTimeBy(100)
        waitForIdle()
        onNodeWithTag("selector-b").performTouchInput { cancel() }
        waitForIdle()
        assertEquals(afterFirst, panelInvocations)
        assertEquals(0, hostState.entries.size)
    }

    @Test
    fun keyboardFocusTriggersOnDemandPrewarm() = runComposeUiTest {
        val hostState = PopupOverlayHostState()
        val leadFocus = FocusRequester()
        var inputModeManager: InputModeManager? = null
        var panelInvocations = 0
        setContent {
            inputModeManager = LocalInputModeManager.current
            PopupOverlayContainer(state = hostState) {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .focusRequester(leadFocus)
                            .focusable()
                            .testTag("lead-focus"),
                    )
                    Box(Modifier.padding(top = 60.dp)) {
                        TestSelector(
                            expanded = false,
                            onExpandedChange = {},
                            surface = PopupDefaults.surface(expandedCorner = 16.dp) {
                                panelInvocations++
                                Modifier
                            },
                            layout = fixedLayout(PopupHostPolicy.Overlay(hostState)),
                        )
                    }
                }
            }
        }

        waitForIdle()
        assertEquals(0, panelInvocations)

        // Exit Android touch mode so Tab navigation can focus the clickable anchor trigger.
        runOnIdle {
            assertNotNull(inputModeManager).requestInputMode(InputMode.Keyboard)
            leadFocus.requestFocus()
        }
        waitForIdle()
        onNodeWithTag("lead-focus").performKeyInput { pressKey(Key.Tab) }
        mainClock.advanceTimeBy(120)
        waitForIdle()
        onNodeWithText(anchorLabel).assertIsFocused()
        assertTrue(panelInvocations > 0)
        assertEquals(0, hostState.entries.size)
    }

    @Test
    fun initiallyExpandedCustomSurfaceSkipsRedundantPrewarmAfterCollapse() = runComposeUiTest {
        val hostState = PopupOverlayHostState()
        var expanded by mutableStateOf(true)
        var panelInvocations = 0
        val seenOwners = mutableSetOf<Any>()
        setContent {
            hostState.entries.forEach { seenOwners.add(it.owner) }
            PopupOverlayContainer(state = hostState) {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    selectedIndex = 0,
                    surface = PopupDefaults.surface {
                        panelInvocations++
                        Modifier
                    },
                    layout = fixedLayout(PopupHostPolicy.Overlay(hostState)),
                )
            }
        }

        settle()
        assertEquals(1, seenOwners.size)

        runOnIdle { expanded = false }
        settle()
        val invocationsAfterCollapse = panelInvocations

        onNodeWithTag(anchorTag).performTouchInput { down(center) }
        assertFalse(hostState.hasActivePrewarm)
        mainClock.advanceTimeBy(100)
        waitForIdle()
        onNodeWithTag(anchorTag).performTouchInput { cancel() }
        waitForIdle()
        assertEquals(invocationsAfterCollapse, panelInvocations)
        assertEquals(0, hostState.entries.size)
        assertEquals(1, seenOwners.size)
    }

    @Test
    fun sweepingPointerAcrossDistinctMaterialsQueuesAndPrewarmsBoth() = runComposeUiTest {
        val hostState = PopupOverlayHostState()
        var firstWarms = 0
        var secondWarms = 0
        setContent {
            PopupOverlayContainer(state = hostState) {
                val overlayLayout = fixedLayout(PopupHostPolicy.Overlay(hostState))
                Box(Modifier.fillMaxSize()) {
                    PopupSelector(
                        items = probeItems(),
                        expanded = false,
                        onExpandedChange = {},
                        onSelect = {},
                        modifier = Modifier.testTag("selector-first"),
                        surface = PopupDefaults.surface(expandedCorner = 16.dp) {
                            firstWarms++
                            Modifier
                        },
                        layout = overlayLayout,
                        collapsedContent = { Text("First") },
                    )
                    PopupSelector(
                        items = probeItems(),
                        expanded = false,
                        onExpandedChange = {},
                        onSelect = {},
                        modifier = Modifier.padding(top = 80.dp).testTag("selector-second"),
                        surface = PopupDefaults.surface(expandedCorner = 16.dp, clipShell = false) {
                            secondWarms++
                            Modifier
                        },
                        layout = overlayLayout,
                        collapsedContent = { Text("Second") },
                    )
                }
            }
        }

        waitForIdle()
        mainClock.autoAdvance = false
        onNodeWithTag("selector-first").performMouseInput { enter(center) }
        mainClock.advanceTimeByFrame()
        assertTrue(hostState.hasActivePrewarm)

        // Entering a second distinct material selector while the first probe is still running
        // queues the second request instead of dropping it.
        onNodeWithTag("selector-first").performMouseInput { exit() }
        onNodeWithTag("selector-second").performMouseInput { enter(center) }

        mainClock.autoAdvance = true
        mainClock.advanceTimeBy(300)
        waitForIdle()
        assertTrue(firstWarms > 0)
        assertTrue(secondWarms > 0)
        assertFalse(hostState.hasActivePrewarm)
    }

    @Test
    fun initiallyExpandedWindowHostedSelectorMountsCleanlyAfterFirstLayout() = runComposeUiTest {
        var expanded by mutableStateOf(true)
        setContent {
            TestSelector(
                expanded = expanded,
                onExpandedChange = { expanded = it },
                selectedIndex = 1,
                layout = fixedLayout(PopupHostPolicy.Window),
            )
        }

        settle()
        row(1).assertExists()
    }

    @Test
    fun prewarmProbeYieldsImmediatelyWhenExpandedMidPrewarm() = runComposeUiTest {
        val hostState = PopupOverlayHostState()
        var expanded by mutableStateOf(false)
        var maxConcurrentLayers = 0
        setContent {
            val prewarmLayers = if (hostState.entries.isEmpty() && hostState.hasActivePrewarm) 1 else 0
            maxConcurrentLayers = maxOf(maxConcurrentLayers, hostState.entries.size + prewarmLayers)
            PopupOverlayContainer(state = hostState) {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    selectedIndex = 0,
                    surface = PopupDefaults.surface(expandedCorner = 16.dp) { Modifier },
                    layout = fixedLayout(PopupHostPolicy.Overlay(hostState)),
                )
            }
        }

        mainClock.autoAdvance = false
        onNodeWithTag(anchorTag).performTouchInput { down(center) }
        mainClock.advanceTimeByFrame()
        assertTrue(hostState.hasActivePrewarm)
        assertEquals(0, hostState.entries.size)

        // Expanding while the probe is active tears down the probe immediately so layers never overlap.
        onNodeWithTag(anchorTag).performTouchInput { up() }
        mainClock.autoAdvance = true
        settle()
        assertTrue(expanded)
        assertFalse(hostState.hasActivePrewarm)
        assertEquals(1, hostState.entries.size)
        assertEquals(1, maxConcurrentLayers)
    }

    @Test
    fun tapCompletingPrewarmDuringPressStillExpandsOnRelease() = runComposeUiTest {
        val hostState = PopupOverlayHostState()
        var expanded by mutableStateOf(false)
        setContent {
            PopupOverlayContainer(state = hostState) {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    selectedIndex = 0,
                    surface = PopupDefaults.surface(expandedCorner = 16.dp) { Modifier },
                    layout = fixedLayout(PopupHostPolicy.Overlay(hostState)),
                )
            }
        }

        // Simulate a realistic ~100ms touch where prewarming finishes while the finger is still down.
        onNodeWithTag(anchorTag).performTouchInput { down(center) }
        mainClock.advanceTimeBy(120)
        waitForIdle()
        assertEquals(0, hostState.entries.size)

        onNodeWithTag(anchorTag).performTouchInput { up() }
        settle()
        assertTrue(expanded)
        assertEquals(1, hostState.entries.size)
    }

    @Test
    fun prewarmProbeUsesRealisticSizeNearAnchorAndSeesCallSiteContentContext() = runComposeUiTest {
        val hostState = PopupOverlayHostState()
        var observedDirection: LayoutDirection? = null
        var observedSize: IntSize? = null
        var observedPosition: Offset? = null
        var densityValue = 1f
        setContent {
            densityValue = LocalDensity.current.density
            PopupOverlayContainer(state = hostState) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.fillMaxSize().padding(top = 120.dp, start = 40.dp)) {
                        TestSelector(
                            expanded = false,
                            onExpandedChange = {},
                            surface = PopupDefaults.surface(expandedCorner = 16.dp) {
                                observedDirection = LocalLayoutDirection.current
                                Modifier
                                    .onSizeChanged { observedSize = it }
                                    .onGloballyPositioned { observedPosition = it.positionInWindow() }
                            },
                            layout = fixedLayout(PopupHostPolicy.Overlay(hostState)),
                        )
                    }
                }
            }
        }

        onNodeWithTag(anchorTag).performTouchInput { down(center) }
        mainClock.advanceTimeBy(100)
        waitForIdle()
        onNodeWithTag(anchorTag).performTouchInput { cancel() }
        waitForIdle()

        assertEquals(LayoutDirection.Rtl, observedDirection)
        val probeSize = assertNotNull(observedSize)
        assertEquals(PrewarmProbeSize.value, probeSize.width / densityValue, 1f)
        assertEquals(PrewarmProbeSize.value, probeSize.height / densityValue, 1f)
        // Probe is positioned near the offset anchor rather than stuck at window (0, 0).
        val probePos = assertNotNull(observedPosition)
        assertTrue(probePos.y / densityValue >= 100f)
        assertEquals(0, hostState.entries.size)
    }

    @Test
    fun unclippedFadingPanelMaterialKeepsExactPanelBounds() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var materialSize: IntSize? = null
        var densityValue = 1f
        setContent {
            densityValue = LocalDensity.current.density
            PopupOverlayContainer {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    surface = PopupDefaults.surface(expandedCorner = 16.dp, clipShell = false) {
                        Modifier.onSizeChanged { materialSize = it }
                    },
                    layout = PopupLayout(width = PopupWidth.Fixed(220.dp)),
                )
            }
        }

        openPanel()
        val measured = assertNotNull(materialSize)
        assertEquals(220f, measured.width / densityValue, 1f)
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
