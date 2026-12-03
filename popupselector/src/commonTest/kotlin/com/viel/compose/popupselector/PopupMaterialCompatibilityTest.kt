package com.viel.compose.popupselector

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class PopupMaterialCompatibilityTest {
    /** Positional construction, copy and destructuring must keep the 3.0 field order. */
    @Test
    fun legacyCallsKeepPanelInThirdPosition() {
        val anchor: @Composable (RoundedCornerShape) -> Modifier = { Modifier }
        val panel: @Composable (() -> RoundedCornerShape) -> Modifier = { Modifier }
        val material = PopupMaterial(false, anchor, panel)
        val (clipShell, actualAnchor, actualPanel) = material

        assertEquals(false, clipShell)
        assertSame(anchor, actualAnchor)
        assertSame(panel, actualPanel)
        assertNull(material.key)
        assertEquals(material, PopupMaterial(clipShell = false, anchor = anchor, panel = panel))
        assertEquals(material, material.copy())
        assertEquals(material, material.copy(false, anchor, panel))
        assertSame(panel, material.copy(clipShell = true).panel)
    }

    /** Both legacy and explicitly keyed materials retain trailing-lambda construction. */
    @Test
    fun trailingLambdasAndExplicitKeysRemainAvailable() {
        val legacy = PopupMaterial { Modifier }
        val keyed = PopupMaterial(key = "glass") { Modifier }
        assertNull(legacy.key)
        assertEquals("glass", keyed.key)
        assertEquals("blur", keyed.copy(key = "blur").key)
        assertEquals("glass", keyed.copy(false, null, legacy.panel).key)
    }
}
