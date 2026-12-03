package com.viel.compose.popupselector

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** UI tests covering core panel interactions, keyboard navigation, focus, and host lifecycle. */
@OptIn(ExperimentalTestApi::class)
class PopupPanelUiTest : BaseComposeUiTest() {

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

        onNodeWithTag(AnchorTag).performKeyInput { pressKey(Key.Enter) }
        settle()
        assertNull(selected)

        onNodeWithTag(AnchorTag).performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        onNodeWithTag(AnchorTag).performKeyInput { pressKey(Key.Enter) }
        settle()
        assertEquals(0, selected)
        assertFalse(expanded)

        openPanel()
        onNodeWithTag(AnchorTag).performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        onNodeWithTag(AnchorTag).performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        onNodeWithTag(AnchorTag).performKeyInput { pressKey(Key.Enter) }
        settle()
        assertEquals(1, selected)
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

        onNodeWithTag(AnchorTag).performKeyInput { pressKey(Key.Enter) }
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
        onNodeWithTag(AnchorTag).performKeyInput {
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

        onNodeWithTag(AnchorTag).performKeyInput { pressKey(Key.Back) }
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
        onNodeWithTag(AnchorTag).performKeyInput { pressKey(Key.Escape) }
        settle()
        assertFalse(expanded)
        onNodeWithText(AnchorLabel).assertIsFocused()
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
        onNodeWithText(AnchorLabel).assertIsNotFocused()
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
}
