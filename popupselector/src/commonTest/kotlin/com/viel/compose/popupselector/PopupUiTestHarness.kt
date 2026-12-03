package com.viel.compose.popupselector

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp

/** Shared test fixtures and interaction helpers for Compose UI tests. */
internal const val AnchorTag = "popup-anchor"
internal const val AnchorLabel = "SELECT"

internal fun rowLabel(i: Int) = "Item $i"

internal fun probeItems(count: Int = 3): List<PopupItem> = List(count) { i ->
    PopupItem(i) { Text("${rowLabel(i)} ${LocalTextStyle.current.color.value}") }
}

internal fun colorProbeItems(count: Int = 3): List<PopupItem> = List(count) { i ->
    PopupItem(i) { Text("${rowLabel(i)} ${LocalContentColor.current.value}") }
}

internal fun sectionItems(): List<PopupItem> = listOf(
    textPopupItem(0, "A", count = 1),
    textPopupItem(1, "A much longer label", count = 45),
)

internal fun fixedLayout(host: PopupHostPolicy = PopupHostPolicy.Overlay()) =
    PopupLayout(width = PopupWidth.Fixed(240.dp), host = host)

@Composable
internal fun RowScope.AnchorLabelText() = Text(AnchorLabel)

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.settle(ms: Long = 1_000) {
    waitForIdle()
    mainClock.advanceTimeBy(ms)
    waitForIdle()
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.openPanel() {
    onNodeWithTag(AnchorTag).performClick()
    settle()
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.row(i: Int) = onNodeWithText(rowLabel(i), substring = true)

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.bounds(tag: String) = onNodeWithTag(tag).getUnclippedBoundsInRoot()

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.unmergedBounds(text: String) =
    onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()

internal fun DpRect.centerY() = ((top + bottom) / 2f).value

@Composable
internal fun TestSelector(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    items: List<PopupItem> = probeItems(),
    selectedIndex: Int? = null,
    onSelect: (Int) -> Unit = {},
    style: PopupStyle = PopupDefaults.style(),
    layout: PopupLayout = fixedLayout(),
    surface: PopupSurface = PopupDefaults.surface(),
    collapsedContent: (@Composable RowScope.() -> Unit)? = { AnchorLabelText() },
) {
    PopupSelector(
        items = items,
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        onSelect = onSelect,
        modifier = Modifier.testTag(AnchorTag),
        selectedIndex = selectedIndex,
        style = style,
        layout = layout,
        surface = surface,
        collapsedContent = collapsedContent,
    )
}
