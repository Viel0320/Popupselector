package com.viel.compose.popupselector

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** UI tests covering custom [PopupSurface] rendering and on-demand material prewarming. */
@OptIn(ExperimentalTestApi::class)
class PopupPrewarmUiTest : BaseComposeUiTest() {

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
    fun panelOnlyUnclippedSurfaceRendersExactBoundsAndSelectsCleanly() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var selected by mutableStateOf<Int?>(null)
        var materialSize: IntSize? = null
        var densityValue = 1f
        setContent {
            densityValue = LocalDensity.current.density
            PopupOverlayContainer {
                TestSelector(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                    selectedIndex = selected,
                    onSelect = { selected = it },
                    surface = PopupDefaults.surface(expandedCorner = 16.dp, clipShell = false) {
                        Modifier
                            .testTag("panel-only-material")
                            .onSizeChanged { materialSize = it }
                    },
                    layout = PopupLayout(width = PopupWidth.Fixed(220.dp)),
                )
            }
        }

        openPanel()
        onNodeWithTag("panel-only-material").assertExists()
        assertEquals(220f, assertNotNull(materialSize).width / densityValue, 1f)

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
        onNodeWithTag(AnchorTag).performTouchInput { down(center) }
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

        onNodeWithTag(AnchorTag).performTouchInput { cancel() }
        mainClock.autoAdvance = true
        waitForIdle()
        val afterFirstWarm = panelInvocations
        assertTrue(afterFirstWarm > 0)

        // Subsequent presses on the same warmed material do not remount a probe.
        onNodeWithTag(AnchorTag).performTouchInput { down(center) }
        assertFalse(hostState.hasActivePrewarm)
        mainClock.advanceTimeBy(100)
        waitForIdle()
        onNodeWithTag(AnchorTag).performTouchInput { cancel() }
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

        onNodeWithTag(AnchorTag).performMouseInput { enter(center) }
        mainClock.advanceTimeBy(100)
        waitForIdle()
        val firstBlur = blurWarms
        assertTrue(firstBlur > 0)
        assertEquals(0, hostState.entries.size)

        // Unrelated parent recomposition must not trigger another prewarm for the same material.
        runOnIdle { parentTick++ }
        onNodeWithTag(AnchorTag).performMouseInput {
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

        onNodeWithTag(AnchorTag).performMouseInput {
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
        onNodeWithText(AnchorLabel).assertIsFocused()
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

        onNodeWithTag(AnchorTag).performTouchInput { down(center) }
        assertFalse(hostState.hasActivePrewarm)
        mainClock.advanceTimeBy(100)
        waitForIdle()
        onNodeWithTag(AnchorTag).performTouchInput { cancel() }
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
        onNodeWithTag(AnchorTag).performTouchInput { down(center) }
        mainClock.advanceTimeByFrame()
        assertTrue(hostState.hasActivePrewarm)
        assertEquals(0, hostState.entries.size)

        // Expanding while the probe is active tears down the probe immediately so layers never overlap.
        onNodeWithTag(AnchorTag).performTouchInput { up() }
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
        onNodeWithTag(AnchorTag).performTouchInput { down(center) }
        mainClock.advanceTimeBy(120)
        waitForIdle()
        assertEquals(0, hostState.entries.size)

        onNodeWithTag(AnchorTag).performTouchInput { up() }
        settle()
        assertTrue(expanded)
        assertEquals(1, hostState.entries.size)
    }

    @Test
    fun prewarmProbeUsesRealisticSizeNearAnchorAndSeesCallSiteContentContext() =
        assertPrewarmProbePlacement(LayoutDirection.Ltr, LayoutDirection.Rtl)

    @Test
    fun prewarmProbeKeepsWindowCoordinatesInRtlHost() =
        assertPrewarmProbePlacement(LayoutDirection.Rtl, LayoutDirection.Rtl)

    @Test
    fun prewarmProbeKeepsWindowCoordinatesForLtrCallSiteInRtlHost() =
        assertPrewarmProbePlacement(LayoutDirection.Rtl, LayoutDirection.Ltr)

    /** Verify physical coordinates as well as captured direction; a Y-only check misses RTL mirroring. */
    private fun assertPrewarmProbePlacement(
        hostDirection: LayoutDirection,
        callSiteDirection: LayoutDirection,
    ) = runComposeUiTest {
        val hostState = PopupOverlayHostState()
        var observedDirection: LayoutDirection? = null
        var observedSize: IntSize? = null
        var observedPosition: Offset? = null
        var windowSize = IntSize.Zero
        var densityValue = 1f
        setContent {
            densityValue = LocalDensity.current.density
            windowSize = LocalWindowInfo.current.containerSize
            CompositionLocalProvider(LocalLayoutDirection provides hostDirection) {
                PopupOverlayContainer(Modifier.fillMaxSize(), state = hostState) {
                    CompositionLocalProvider(LocalLayoutDirection provides callSiteDirection) {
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
        }

        val anchorBounds = bounds(AnchorTag)
        onNodeWithTag(AnchorTag).performTouchInput { down(center) }
        mainClock.advanceTimeBy(100)
        waitForIdle()
        onNodeWithTag(AnchorTag).performTouchInput { cancel() }
        waitForIdle()

        assertEquals(callSiteDirection, observedDirection)
        val probeSize = assertNotNull(observedSize)
        assertEquals(PrewarmProbeSize.value, probeSize.width / densityValue, 1f)
        assertEquals(PrewarmProbeSize.value, probeSize.height / densityValue, 1f)
        val probePos = assertNotNull(observedPosition)
        assertTrue(probePos.x >= 0f, "Probe must stay inside the window: $probePos")
        assertTrue(probePos.x + probeSize.width <= windowSize.width + 1f)
        assertTrue(probePos.x / densityValue <= anchorBounds.left.value + 1f)
        assertTrue((probePos.x + probeSize.width) / densityValue >= anchorBounds.left.value - 4f)
        assertTrue(probePos.y / densityValue >= 100f)
        assertEquals(0, hostState.entries.size)
    }
}
