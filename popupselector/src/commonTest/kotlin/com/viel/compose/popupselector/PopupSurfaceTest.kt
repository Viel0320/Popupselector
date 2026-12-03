package com.viel.compose.popupselector

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PopupSurfaceTest {

    private fun assertColor(expected: Color, actual: Color) {
        assertEquals(expected.red, actual.red, 0.01f)
        assertEquals(expected.green, actual.green, 0.01f)
        assertEquals(expected.blue, actual.blue, 0.01f)
        assertEquals(expected.alpha, actual.alpha, 0.01f)
    }

    @Test
    fun morphCornerPxInterpolatesAndClampsAcrossFraction() {
        assertEquals(8f, morphCornerPx(8f, 20f, -0.5f))
        assertEquals(8f, morphCornerPx(8f, 20f, 0f))
        assertEquals(14f, morphCornerPx(8f, 20f, 0.5f))
        assertEquals(20f, morphCornerPx(8f, 20f, 1f))
        assertEquals(20f, morphCornerPx(8f, 20f, 1.5f))
    }

    @Test
    fun resolvedMorphCornerPxClampsOversizedPillRadiusPreventingMidMorphBallooning() {
        // A pill trigger (corner = 100px on a 120x32px chip -> effective radius 16px) morphing
        // into a 16px-corner panel must stay at 16px across the whole morph instead of ballooning
        // from 100px down to 16px while the panel grows taller.
        val anchorSize = Size(120f, 32f)
        val panelSize = Size(240f, 200f)

        assertEquals(16f, resolvedMorphCornerPx(100f, 16f, anchorSize, panelSize, 0f))
        assertEquals(16f, resolvedMorphCornerPx(100f, 16f, anchorSize, panelSize, 0.5f))
        assertEquals(16f, resolvedMorphCornerPx(100f, 16f, anchorSize, panelSize, 1f))
    }

    @Test
    fun lerpContainerColorPreservesHueWhenOneEndpointIsTransparent() {
        assertColor(
            Color.White.copy(alpha = 0.5f),
            lerpContainerColor(Color.Transparent, Color.White, 0.5f),
        )
        assertColor(
            Color.Red.copy(alpha = 0.75f),
            lerpContainerColor(Color.Red, Color.Transparent, 0.25f),
        )
        assertEquals(Color.Transparent, lerpContainerColor(Color.Transparent, Color.Transparent, 0.5f))
        assertEquals(Color.Blue, lerpContainerColor(Color.Red, Color.Blue, 1f))
        assertEquals(Color.Red, lerpContainerColor(Color.Red, Color.Blue, 0f))
    }

    @Test
    fun lerpBorderWidthAndColorInterpolateAcrossBothEndpoints() {
        assertEquals(1.5f, lerpBorderWidthPx(1f, 2f, 0.5f))
        assertEquals(0.5f, lerpBorderWidthPx(1f, 0f, 0.5f))

        assertColor(
            Color.White.copy(alpha = 0.5f),
            lerpBorderColor(Color.White, 1f, Color.Transparent, 0f, 0.5f),
        )
        assertColor(
            Color.Cyan.copy(alpha = 0.5f),
            lerpBorderColor(Color.Transparent, 0f, Color.Cyan, 2f, 0.5f),
        )
        assertEquals(Color.Red, lerpBorderColor(Color.Red, 1f, Color.Blue, 2f, 0f))
        assertEquals(Color.Blue, lerpBorderColor(Color.Red, 1f, Color.Blue, 2f, 1f))
    }

    @Test
    fun lerpElevationPxHandsOffAfterOpaqueThresholdAndDetectsTranslucentTriggers() {
        assertEquals(0f, lerpElevationPx(0f, 12f, delayForBackdrop = true, fraction = 0f), 0.001f)
        assertEquals(
            0f,
            lerpElevationPx(0f, 12f, delayForBackdrop = true, fraction = TransparentElevationStartFraction),
            0.001f,
        )
        assertEquals(
            6f,
            lerpElevationPx(
                0f,
                12f,
                delayForBackdrop = true,
                fraction = (TransparentElevationStartFraction + 1f) / 2f,
            ),
            0.01f,
        )
        assertEquals(12f, lerpElevationPx(0f, 12f, delayForBackdrop = true, fraction = 1f), 0.001f)

        assertEquals(1f, backdropFadeProgress(TransparentElevationStartFraction, completeBeforeElevation = true), 0.001f)
        assertEquals(0.5f, backdropFadeProgress(0.5f, completeBeforeElevation = false), 0.001f)

        assertEquals(6f, lerpElevationPx(0f, 12f, delayForBackdrop = false, fraction = 0.5f), 0.001f)
        assertEquals(8f, lerpElevationPx(4f, 12f, delayForBackdrop = true, fraction = 0.5f), 0.001f)

        val elevatedExpanded = PopupSurfaceStyle(container = Color.White, elevation = 6.dp)
        // Transparent and low-alpha tonal triggers both require opaque handoff before elevation.
        assertTrue(needsOpaqueElevationHandoff(PopupSurfaceStyle(), elevatedExpanded, material = null))
        assertTrue(
            needsOpaqueElevationHandoff(
                collapsed = PopupSurfaceStyle(container = Color.White.copy(alpha = 0.12f)),
                expanded = elevatedExpanded,
                material = null,
            ),
        )
        // Opaque triggers or anchored backdrop materials can ramp elevation linearly from frame 0.
        assertFalse(
            needsOpaqueElevationHandoff(
                collapsed = PopupSurfaceStyle(container = Color.White.copy(alpha = 0.98f)),
                expanded = elevatedExpanded,
                material = null,
            ),
        )
        assertFalse(
            needsOpaqueElevationHandoff(
                collapsed = PopupSurfaceStyle(),
                expanded = PopupSurfaceStyle(elevation = 6.dp),
                material = PopupMaterial(anchor = { Modifier }) { Modifier },
            ),
        )
        // Non-occluding translucent expanded surfaces without a material skip accelerated handoff.
        assertFalse(
            needsOpaqueElevationHandoff(
                collapsed = PopupSurfaceStyle(),
                expanded = PopupSurfaceStyle(container = Color.White.copy(alpha = 0.3f), elevation = 6.dp),
                material = null,
            ),
        )
    }

    @Test
    fun progressPastAndLerpRectInterpolateAcrossBounds() {
        assertEquals(0f, progressPast(fraction = 0f, start = 0.5f))
        assertEquals(0f, progressPast(fraction = 0.2f, start = 0.5f))
        assertEquals(0f, progressPast(fraction = 0.5f, start = 0.5f))
        assertEquals(0.5f, progressPast(fraction = 0.75f, start = 0.5f))
        assertEquals(1f, progressPast(fraction = 1f, start = 0.5f))
        assertEquals(0.25f, progressPast(fraction = 0.25f, start = 0f))
        assertEquals(0f, progressPast(fraction = 1f, start = 1f))

        val mid = lerpRect(Rect(10f, 20f, 110f, 60f), Rect(50f, 80f, 250f, 180f), 0.5f)
        assertEquals(Rect(30f, 50f, 180f, 120f), mid)
    }

    @Test
    fun deriveSizeAnimationSpecMirrorsSpringTweenAndSnapParametersWithPixelThreshold() {
        val derivedSpring = assertIs<SpringSpec<IntSize>>(
            deriveSizeAnimationSpec(
                spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
            ),
        )
        assertEquals(0.75f, derivedSpring.dampingRatio)
        assertEquals(Spring.StiffnessMedium, derivedSpring.stiffness)
        assertEquals(IntSize.VisibilityThreshold, derivedSpring.visibilityThreshold)

        val derivedTween = assertIs<TweenSpec<IntSize>>(
            deriveSizeAnimationSpec(
                tween(durationMillis = 240, delayMillis = 15, easing = LinearEasing),
            ),
        )
        assertEquals(240, derivedTween.durationMillis)
        assertEquals(15, derivedTween.delay)
        assertEquals(LinearEasing, derivedTween.easing)

        val derivedSnap = assertIs<SnapSpec<IntSize>>(
            deriveSizeAnimationSpec(snap(delayMillis = 10)),
        )
        assertEquals(10, derivedSnap.delay)

        val fallback = assertIs<SpringSpec<IntSize>>(
            deriveSizeAnimationSpec(keyframes { durationMillis = 150 }),
        )
        assertEquals(0.9f, fallback.dampingRatio)
        assertEquals(Spring.StiffnessMediumLow, fallback.stiffness)
        assertEquals(IntSize.VisibilityThreshold, fallback.visibilityThreshold)
    }

    @Test
    fun prewarmProbeOffsetAlignsViewportAcrossCornerArcApexAndGuardsNonFiniteInputs() {
        // Zero corner radius stays pinned to the origin without negative shift.
        assertEquals(0, prewarmProbeOffsetPx(expandedCornerPx = 0f, probeSizePx = 180f, viewportSizePx = 4f))
        // Typical corner radius straddles the top-left arc apex across outer shadow, rim, and interior.
        assertEquals(-3, prewarmProbeOffsetPx(expandedCornerPx = 16f, probeSizePx = 180f, viewportSizePx = 4f))
        // Oversized pill radius clamps to half the probe dimension.
        assertEquals(
            prewarmProbeOffsetPx(expandedCornerPx = 90f, probeSizePx = 180f, viewportSizePx = 4f),
            prewarmProbeOffsetPx(expandedCornerPx = 300f, probeSizePx = 180f, viewportSizePx = 4f),
        )
        // Non-finite or non-positive inputs safely fall back to zero instead of throwing.
        assertEquals(0, prewarmProbeOffsetPx(Float.NaN, 180f, 4f))
        assertEquals(0, prewarmProbeOffsetPx(Float.POSITIVE_INFINITY, 180f, 4f))
        assertEquals(0, prewarmProbeOffsetPx(16f, 0f, 4f))
        assertEquals(0, prewarmProbeOffsetPx(16f, -10f, 4f))
        assertEquals(0, prewarmProbeOffsetPx(16f, 180f, 0f))

        assertEquals(
            IntOffset(0, 0),
            prewarmAnchorOffsetPx(Offset(-20f, Float.NaN), probeSizePx = 180f, windowSize = IntSize(400, 800)),
        )
        assertEquals(
            IntOffset(48, 120),
            prewarmAnchorOffsetPx(Offset(48.2f, 119.8f), probeSizePx = 180f, windowSize = IntSize(400, 800)),
        )
        // Bottom-end anchors clamp inward so the 180dp probe remains inside the window bounds.
        assertEquals(
            IntOffset(220, 620),
            prewarmAnchorOffsetPx(Offset(380f, 790f), probeSizePx = 180f, windowSize = IntSize(400, 800)),
        )
    }

    @Test
    fun prewarmCoordinatorQueuesConcurrentRequestsSupportsExplicitKeysAndEvictsOldest() {
        val sharedFactory: @Composable (() -> RoundedCornerShape) -> Modifier = { Modifier }
        val blurSurface = PopupSurface(material = PopupMaterial(key = "blur", panel = sharedFactory))
        val glassSurface = PopupSurface(material = PopupMaterial(key = "glass", panel = sharedFactory))
        val first = prewarmSignatureOf(blurSurface)!!
        val second = prewarmSignatureOf(glassSurface)!!
        assertNotEquals(first, second)

        val context = PopupContentContext(
            contentColor = Color.Black,
            textStyle = TextStyle.Default,
            absoluteTonalElevation = 0.dp,
            layoutDirection = LayoutDirection.Ltr,
            popupAlignment = null,
        )
        val coordinator = PopupPrewarmCoordinator()

        coordinator.request(first, blurSurface, context) { Offset.Zero }
        assertEquals(first, coordinator.activeTicket?.signature)

        // A second request arriving mid-probe stays queued rather than being dropped or overlapping.
        coordinator.request(second, glassSurface, context) { Offset.Zero }
        assertEquals(first, coordinator.activeTicket?.signature)

        coordinator.finish(first)
        assertTrue(coordinator.isWarmed(first))
        assertEquals(second, coordinator.activeTicket?.signature)

        coordinator.cancel(second)
        assertFalse(coordinator.isWarmed(second))
        assertNull(coordinator.activeTicket)

        // Filling beyond capacity evicts the earliest signature so cache memory stays bounded.
        for (i in 1..PopupPrewarmCoordinator.MaxWarmedSignatures) {
            coordinator.markWarmed(PrewarmSignature(materialKey = "K$i", clipShell = true, isRounded = true))
        }
        assertFalse(coordinator.isWarmed(first))
        assertTrue(
            coordinator.isWarmed(
                PrewarmSignature(
                    materialKey = "K${PopupPrewarmCoordinator.MaxWarmedSignatures}",
                    clipShell = true,
                    isRounded = true,
                ),
            ),
        )
    }
}
