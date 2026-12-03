package com.viel.compose.popupselector

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Stable constant provider used by the prewarm probe so shape caches stay intact. */
private val PrewarmFractionProvider: () -> Float = { 1f }

/**
 * Internal probe layout size: crosses responsive glass optics thresholds (such as Haze Glass's
 * 176.dp breakpoint) so the probe compiles the same refraction and blur shader paths as a real
 * panel instead of degenerate 1.dp fallbacks.
 */
internal val PrewarmProbeSize: Dp = 180.dp

/** Outer clip viewport aligned to the top-left corner arc apex for near-zero pixel fill cost. */
private val PrewarmViewportSize: Dp = 4.dp

/** Minimal non-zero alpha (~1/255): invisible to the eye while avoiding HWUI zero-alpha culling. */
private const val PrewarmProbeAlpha: Float = 0.004f

/** Minimum real draw passes before tearing down so first-frame backdrop setup and submission run. */
private const val MinPrewarmDrawFrames: Int = 2

/** Frame ceiling for headless environments where draw callbacks may not fire. */
private const val MaxPrewarmFrames: Int = 6

/** `1 - sqrt(2) / 2`, the inward ratio of a rounded-rect top-left corner arc apex. */
private val CornerArcApexFactor: Float = 1f - (sqrt(2f) / 2f)

/**
 * Closure-free prewarm identity for a [PopupSurface].
 *
 * Combines [PopupMaterial.key] (falling back to `panel::class`) with shell geometry flags
 * (`clipShell`, `isRounded`) that select distinct shader variants without over-invalidating on
 * uniform corner radius tweaks.
 */
internal data class PrewarmSignature(
    val materialKey: Any,
    val clipShell: Boolean,
    val isRounded: Boolean,
)

/** Extracts the prewarm signature for [surface], or null when no custom material is present. */
internal fun prewarmSignatureOf(surface: PopupSurface): PrewarmSignature? {
    val material = surface.material ?: return null
    val corner = surface.expanded.corner
    return PrewarmSignature(
        materialKey = material.key ?: material.panel::class,
        clipShell = material.clipShell,
        isRounded = corner.isSpecified && corner > 0.dp,
    )
}

/** Transient render inputs for a single queued or active prewarm probe. */
internal class PrewarmTicket(
    val signature: PrewarmSignature,
    var surface: PopupSurface,
    var contentContext: PopupContentContext,
    var anchorOrigin: () -> Offset,
)

/**
 * Coordinates on-demand material prewarming across all selectors sharing a [PopupOverlayHostState].
 *
 * Runs at most one probe at a time to bound transient offscreen texture memory, queues distinct
 * follow-up requests when the user sweeps across multiple selectors so none are dropped, and
 * isolates probe state from selector compositions so trigger interactions never recompose anchors.
 */
@Stable
internal class PopupPrewarmCoordinator {
    private val warmedSignatures = LinkedHashSet<PrewarmSignature>()
    private val pendingQueue = ArrayDeque<PrewarmTicket>()

    internal var activeTicket: PrewarmTicket? by mutableStateOf(null)
        private set

    /** Whether [signature] has already completed prewarming in this host. */
    fun isWarmed(signature: PrewarmSignature): Boolean = signature in warmedSignatures

    /**
     * Enqueues or starts prewarming for [signature] unless it is already warmed.
     *
     * Duplicate in-flight or queued requests refresh their render inputs in place rather than
     * spawning redundant probes.
     */
    fun request(
        signature: PrewarmSignature,
        surface: PopupSurface,
        contentContext: PopupContentContext,
        anchorOrigin: () -> Offset,
    ) {
        if (signature in warmedSignatures) return

        val current = activeTicket
        if (current == null) {
            activeTicket = PrewarmTicket(signature, surface, contentContext, anchorOrigin)
            return
        }
        if (current.signature == signature) {
            current.surface = surface
            current.contentContext = contentContext
            current.anchorOrigin = anchorOrigin
            return
        }

        val existingIndex = pendingQueue.indexOfFirst { it.signature == signature }
        if (existingIndex >= 0) {
            val updated = pendingQueue.removeAt(existingIndex).apply {
                this.surface = surface
                this.contentContext = contentContext
                this.anchorOrigin = anchorOrigin
            }
            pendingQueue.addLast(updated)
            return
        }

        if (pendingQueue.size >= MaxPendingTickets) {
            pendingQueue.removeFirst()
        }
        pendingQueue.addLast(PrewarmTicket(signature, surface, contentContext, anchorOrigin))
    }

    /** Marks the active probe for [signature] complete and advances to the next queued ticket. */
    fun finish(signature: PrewarmSignature) {
        if (activeTicket?.signature == signature) {
            recordWarmed(signature)
            activeTicket = pendingQueue.removeFirstOrNull()
        }
    }

    /** Cancels an unfinished probe or queued request for [signature] and advances the queue. */
    fun cancel(signature: PrewarmSignature) {
        pendingQueue.removeAll { it.signature == signature }
        if (activeTicket?.signature == signature) {
            activeTicket = pendingQueue.removeFirstOrNull()
        }
    }

    /** Records [signature] as warmed directly (e.g. when a real expanded panel renders it first). */
    fun markWarmed(signature: PrewarmSignature) {
        recordWarmed(signature)
        pendingQueue.removeAll { it.signature == signature }
        if (activeTicket?.signature == signature) {
            activeTicket = pendingQueue.removeFirstOrNull()
        }
    }

    private fun recordWarmed(signature: PrewarmSignature) {
        if (signature in warmedSignatures) return
        if (warmedSignatures.size >= MaxWarmedSignatures) {
            warmedSignatures.firstOrNull()?.let(warmedSignatures::remove)
        }
        warmedSignatures.add(signature)
    }

    internal companion object {
        /** Upper bound on remembered prewarm signatures per host. */
        const val MaxWarmedSignatures: Int = 32

        /** Upper bound on distinct queued prewarm requests awaiting the active probe. */
        const val MaxPendingTickets: Int = 4
    }
}

/**
 * Computes the probe placement offset so the clipped viewport straddles the top-left corner arc
 * apex (covering outer shadow, corner bevel/rim, and glass interior).
 *
 * Returns `0` when [expandedCornerPx] is zero or any dimension is non-finite/non-positive.
 */
internal fun prewarmProbeOffsetPx(
    expandedCornerPx: Float,
    probeSizePx: Float,
    viewportSizePx: Float,
): Int {
    if (
        !expandedCornerPx.isFinite() ||
        !probeSizePx.isFinite() ||
        !viewportSizePx.isFinite() ||
        probeSizePx <= 0f ||
        viewportSizePx <= 0f
    ) {
        return 0
    }
    val clampedRadius = expandedCornerPx.coerceIn(0f, probeSizePx / 2f)
    val apex = clampedRadius * CornerArcApexFactor
    val offset = -(apex - viewportSizePx / 2f)
    return offset.coerceAtMost(0f).roundToInt()
}

/**
 * Clamps the anchor's window origin so the prewarm probe stays near the trigger while remaining
 * inside [windowSize] even when the trigger sits near the bottom-end corner.
 */
internal fun prewarmAnchorOffsetPx(
    anchorOrigin: Offset,
    probeSizePx: Float,
    windowSize: IntSize,
): IntOffset {
    val maxX = if (windowSize.width > 0 && probeSizePx.isFinite()) {
        (windowSize.width - probeSizePx).coerceAtLeast(0f)
    } else {
        Float.POSITIVE_INFINITY
    }
    val maxY = if (windowSize.height > 0 && probeSizePx.isFinite()) {
        (windowSize.height - probeSizePx).coerceAtLeast(0f)
    } else {
        Float.POSITIVE_INFINITY
    }
    val x = anchorOrigin.x.takeIf { it.isFinite() }?.coerceIn(0f, maxX)?.roundToInt() ?: 0
    val y = anchorOrigin.y.takeIf { it.isFinite() }?.coerceIn(0f, maxY)?.roundToInt() ?: 0
    return IntOffset(x, y)
}

/**
 * Leaf host inside [PopupOverlayHost] that mounts the single active prewarm probe and drives two
 * real draw passes before advancing [coordinator].
 * Aligns directly in the host's [BoxScope] so RTL cannot mirror the physical top-left origin
 * or the absolute window offset.
 */
@Composable
internal fun BoxScope.PopupPrewarmProbe(coordinator: PopupPrewarmCoordinator) {
    val ticket = coordinator.activeTicket ?: return
    val signature = ticket.signature

    key(signature) {
        val drawCounter = remember { IntArray(1) }
        var drawTick by remember { mutableIntStateOf(0) }

        val density = LocalDensity.current
        val windowSize = LocalWindowInfo.current.containerSize
        val probeSizePx = with(density) { PrewarmProbeSize.toPx() }
        val viewportSizePx = with(density) { PrewarmViewportSize.toPx() }
        val rawCorner = ticket.surface.expanded.corner
        val cornerPx = if (rawCorner.isSpecified) with(density) { rawCorner.toPx() } else 0f
        val probeIntPx = probeSizePx.roundToInt().coerceAtLeast(1)
        val offsetPx = prewarmProbeOffsetPx(
            expandedCornerPx = cornerPx,
            probeSizePx = probeSizePx,
            viewportSizePx = viewportSizePx,
        )

        ticket.contentContext.Provide {
            Box(
                modifier = Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .clearAndSetSemantics { }
                    .absoluteOffset {
                        prewarmAnchorOffsetPx(
                            anchorOrigin = ticket.anchorOrigin(),
                            probeSizePx = probeSizePx,
                            windowSize = windowSize,
                        )
                    }
                    .size(PrewarmViewportSize)
                    .clipToBounds()
                    .graphicsLayer { alpha = PrewarmProbeAlpha },
            ) {
                ticket.surface.Panel(
                    modifier = Modifier
                        .layout { measurable, constraints ->
                            // Varying by 1px on drawTick forces inner GraphicsLayer-backed material
                            // modifiers (Haze, miuix, backdrop) to execute a real second draw pass
                            // on static screens instead of replaying a cached DisplayList.
                            val passSizePx = probeIntPx + (drawTick and 1)
                            val placeable = measurable.measure(
                                Constraints.fixed(passSizePx, passSizePx),
                            )
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                placeable.place(offsetPx, offsetPx)
                            }
                        }
                        .drawWithContent {
                            drawContent()
                            drawCounter[0]++
                        },
                    fraction = PrewarmFractionProvider,
                    panelSize = Size(probeSizePx, probeSizePx),
                    content = {},
                )
            }
        }

        DisposableEffect(coordinator, signature) {
            onDispose {
                if (!coordinator.isWarmed(signature)) {
                    coordinator.cancel(signature)
                }
            }
        }

        LaunchedEffect(coordinator, signature) {
            var frames = 0
            while (frames < MaxPrewarmFrames) {
                withFrameNanos { }
                frames++
                if (drawCounter[0] >= MinPrewarmDrawFrames) break
                if (drawCounter[0] > 0) {
                    drawTick++
                }
            }
            coordinator.finish(signature)
        }
    }
}
