package com.viel.compose.popupselector

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

/** Stable constant provider used by the prewarm probe so shape caches stay intact. */
private val PrewarmFractionProvider: () -> Float = { 1f }

/**
 * Derives a closure-free prewarm identity for [material].
 *
 * Value-returning `@Composable (...) -> Modifier` lambdas are not slot-remembered by Compose when
 * they capture changing or unstable values, so instance identity churns on every parent
 * recomposition. The lambda's runtime class (`::class`) stays identical for the same source branch
 * across recompositions, differs across distinct branches, survives [PopupMaterial.copy], and holds
 * no reference to captured state.
 */
internal fun prewarmKeyOf(material: PopupMaterial): Any = material.panel::class

/**
 * Compiles lazy runtime shaders for a [PopupMaterial] before the user's first tap.
 *
 * Keys on `(overlayHost, prewarmKeyOf(material))` so parent recompositions never restart prewarming
 * while switching between material branches (whether via [PopupDefaults.surface] or directly
 * constructed [PopupMaterial]) triggers a fresh warm. Reference counting on [overlayHost] drops
 * the entry once the last selector using it unmounts.
 */
@Composable
internal fun PopupSurfacePrewarm(
    surface: PopupSurface,
    overlayHost: PopupOverlayHostState?,
    active: Boolean,
) {
    val material = surface.material
    if (overlayHost == null || material == null) return

    val prewarmKey: Any = prewarmKeyOf(material)

    // Kept ahead of early returns so the host retains warmed status across collapse cycles and
    // releases the key (and its lambda captures) once all selectors using it leave composition.
    DisposableEffect(overlayHost, prewarmKey) {
        overlayHost.attachMaterial(prewarmKey)
        onDispose {
            overlayHost.detachMaterial(prewarmKey)
        }
    }

    var done by remember(overlayHost, prewarmKey) {
        mutableStateOf(overlayHost.isMaterialWarmed(prewarmKey))
    }
    if (done) return

    if (active) {
        SideEffect {
            overlayHost.markMaterialWarmed(prewarmKey)
            done = true
        }
        return
    }

    val prewarmOwner = remember { Any() }
    val currentSurface by rememberUpdatedState(surface)
    val currentContentContext by rememberUpdatedState(PopupContentContext.capture())
    var claimed by remember(overlayHost, prewarmKey) { mutableStateOf(false) }

    DisposableEffect(overlayHost, prewarmKey) {
        val acquired = overlayHost.tryBeginPrewarm(prewarmKey)
        claimed = acquired
        if (acquired) {
            overlayHost.setContent(prewarmOwner) {
                currentContentContext.Provide {
                    currentSurface.Panel(
                        modifier = Modifier
                            .clearAndSetSemantics { }
                            .size(1.dp)
                            .graphicsLayer { alpha = 0.01f },
                        fraction = PrewarmFractionProvider,
                        content = {},
                    )
                }
            }
        }
        onDispose {
            if (acquired) {
                overlayHost.clearContent(prewarmOwner)
                overlayHost.cancelPrewarm(prewarmKey)
            }
        }
    }

    // Only the selector that actually mounted the probe may mark the material warmed; siblings
    // that lost the race must not call finishPrewarm if the owner unmounts early.
    if (claimed) {
        LaunchedEffect(overlayHost, prewarmKey) {
            withFrameNanos { }
            withFrameNanos { }
            overlayHost.finishPrewarm(prewarmKey)
            done = true
        }
    }
}
