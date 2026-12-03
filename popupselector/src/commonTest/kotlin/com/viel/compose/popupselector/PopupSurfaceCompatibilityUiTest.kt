package com.viel.compose.popupselector

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

@OptIn(ExperimentalTestApi::class)
class PopupSurfaceCompatibilityUiTest : BaseComposeUiTest() {
    /** The new material key must not consume either of the legacy style arguments. */
    @Test
    fun positionalAndNamedCallsPreserveStyleEndpoints() = runComposeUiTest {
        val collapsed = PopupSurfaceStyle(container = Color.Red, corner = 9.dp)
        val expanded = PopupSurfaceStyle(container = Color.Blue, corner = 21.dp)
        val panel: @Composable (() -> RoundedCornerShape) -> Modifier = { Modifier }
        var positional: PopupSurface? = null
        var trailing: PopupSurface? = null
        var named: PopupSurface? = null
        var keyed: PopupSurface? = null
        setContent {
            positional = PopupDefaults.surface(8.dp, 8.dp, 8.dp, false, null, collapsed, expanded, panel)
            trailing = PopupDefaults.surface(8.dp, 8.dp, 8.dp, false, null, collapsed, expanded) { Modifier }
            named = PopupDefaults.surface(collapsed = collapsed, expanded = expanded, panel = panel)
            keyed = PopupDefaults.surface(
                materialKey = "glass",
                collapsed = collapsed,
                expanded = expanded,
            ) { Modifier }
        }
        for (surface in listOf(positional, trailing, named, keyed).map { assertNotNull(it) }) {
            assertEquals(collapsed, surface.collapsed)
            assertEquals(expanded, surface.expanded)
        }
        assertSame(panel, assertNotNull(positional?.material).panel)
        assertNull(assertNotNull(trailing?.material).key)
        assertEquals("glass", assertNotNull(keyed?.material).key)
    }
}
