package com.viel.compose.popupselector

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.util.lerp

/** Minimum painted stroke width in pixels before the morphing border drops out. */
internal const val BorderMinWidthPx = 0.25f

/** Minimum border alpha before outline painting is skipped. */
internal const val BorderMinAlpha = 0.01f

/** Minimum container alpha before the morphing fill is skipped. */
internal const val ContainerMinAlpha = 0.001f

/** Minimum container alpha treated as opaque enough to hide hardware shadow cutouts. */
internal const val OpaqueBackdropMinAlpha = 0.95f

/**
 * Morph progress at which a non-opaque, un-elevated trigger finishes fading its panel backdrop
 * to full opacity and begins ramping [androidx.compose.ui.graphics.GraphicsLayerScope.shadowElevation].
 *
 * Android HWUI punches an opaque-occluder hole inside hardware shadows, which shows through as a
 * dark gray inset frame whenever elevation is drawn behind a semi-transparent surface. Completing
 * the backdrop fade before elevation starts eliminates that artifact while still leaving 65% of
 * the morph for a smooth shadow rise (and symmetric fade-out before collapse transparency).
 */
internal const val TransparentElevationStartFraction = 0.35f

/**
 * Rescales the progress past [start] onto `[0, 1]`: zero until [start], then the remaining progress
 * renormalized and clamped. Degenerate at `start >= 1`, where it stays zero.
 */
internal fun progressPast(fraction: Float, start: Float): Float =
    if (fraction <= start) {
        0f
    } else {
        ((fraction - start) / (1f - start)).coerceIn(0f, 1f)
    }

/** Interpolates each edge of a rectangle. */
internal fun lerpRect(start: Rect, stop: Rect, fraction: Float): Rect = Rect(
    left = lerp(start.left, stop.left, fraction),
    top = lerp(start.top, stop.top, fraction),
    right = lerp(start.right, stop.right, fraction),
    bottom = lerp(start.bottom, stop.bottom, fraction),
)

/**
 * Top-left of the morphing surface in window coordinates: the anchor's at fraction `0`, the
 * panel's at `1`.
 */
internal fun surfaceOrigin(anchor: Rect, panelRect: Rect, fraction: Float): Offset =
    Offset(
        lerp(anchor.left, panelRect.left, fraction),
        lerp(anchor.top, panelRect.top, fraction),
    )

/**
 * Clamps [requestedCornerPx] to half of [size]'s shorter side when [size] is specified, matching
 * how rounded outlines cap pill/capsule radii at render time so oversized endpoint radii never
 * balloon mid-morph.
 */
internal fun effectiveCornerPx(requestedCornerPx: Float, size: Size): Float =
    if (size.isSpecified) {
        requestedCornerPx.coerceIn(0f, (size.minDimension / 2f).coerceAtLeast(0f))
    } else {
        requestedCornerPx.coerceAtLeast(0f)
    }

/** Interpolates the panel's corner radius between its collapsed and expanded endpoints. */
internal fun morphCornerPx(
    collapsedCornerPx: Float,
    expandedCornerPx: Float,
    fraction: Float,
): Float = lerp(collapsedCornerPx, expandedCornerPx, fraction.coerceIn(0f, 1f))

/**
 * Whether expanding from [collapsed] into [expanded] with [material] must complete its panel
 * backdrop fade before ramping hardware elevation.
 *
 * True when an un-elevated trigger lacks an opaque fill or anchor material (including translucent
 * tonal fills that would still expose Android's shadow cutout), while the expanded endpoint provides
 * an occluding fill or material.
 */
internal fun needsOpaqueElevationHandoff(
    collapsed: PopupSurfaceStyle,
    expanded: PopupSurfaceStyle,
    material: PopupMaterial?,
): Boolean {
    if (collapsed.elevation.value > 0f || expanded.elevation.value <= 0f) return false
    val collapsedOccludes =
        collapsed.container.alpha >= OpaqueBackdropMinAlpha || material?.anchor != null
    if (collapsedOccludes) return false
    return expanded.container.alpha >= OpaqueBackdropMinAlpha || material != null
}

/**
 * Returns the backdrop fade progress for a morphing panel.
 *
 * When [completeBeforeElevation] is true, the backdrop reaches full opacity by
 * [TransparentElevationStartFraction] so hardware elevation never bleeds through a translucent
 * interior.
 */
internal fun backdropFadeProgress(
    fraction: Float,
    completeBeforeElevation: Boolean,
): Float {
    val f = fraction.coerceIn(0f, 1f)
    return if (completeBeforeElevation) {
        (f / TransparentElevationStartFraction).coerceIn(0f, 1f)
    } else {
        f
    }
}

/**
 * Interpolates elevation between endpoints.
 *
 * When [delayForBackdrop] is true and [collapsedElevationPx] is un-elevated, elevation stays zero
 * until [TransparentElevationStartFraction] (when the panel backdrop has reached full opacity) and
 * then rises smoothly across the remaining 65% of the morph.
 */
internal fun lerpElevationPx(
    collapsedElevationPx: Float,
    expandedElevationPx: Float,
    delayForBackdrop: Boolean,
    fraction: Float,
): Float {
    val f = fraction.coerceIn(0f, 1f)
    val ramp = if (delayForBackdrop && collapsedElevationPx <= 0f) {
        progressPast(f, TransparentElevationStartFraction)
    } else {
        f
    }
    return lerp(collapsedElevationPx, expandedElevationPx, ramp)
}

/**
 * Interpolates container fill colors between endpoints without muddying the hue when one endpoint
 * is transparent (`Color.Transparent` carries black RGB channels that would darken a naive lerp).
 */
internal fun lerpContainerColor(
    collapsed: Color,
    expanded: Color,
    fraction: Float,
): Color = lerpActiveColor(
    collapsed = collapsed,
    hasCollapsed = collapsed.alpha > ContainerMinAlpha,
    expanded = expanded,
    hasExpanded = expanded.alpha > ContainerMinAlpha,
    fraction = fraction,
)

/** Interpolates border stroke width in pixels between its collapsed and expanded endpoints. */
internal fun lerpBorderWidthPx(
    collapsedWidthPx: Float,
    expandedWidthPx: Float,
    fraction: Float,
): Float = lerp(collapsedWidthPx, expandedWidthPx, fraction.coerceIn(0f, 1f))

/**
 * Interpolates border colors between endpoints, preserving the active endpoint's hue when the
 * other endpoint has no visible border.
 */
internal fun lerpBorderColor(
    collapsedColor: Color,
    collapsedWidthPx: Float,
    expandedColor: Color,
    expandedWidthPx: Float,
    fraction: Float,
): Color = lerpActiveColor(
    collapsed = collapsedColor,
    hasCollapsed = collapsedWidthPx > BorderMinWidthPx && collapsedColor.alpha > BorderMinAlpha,
    expanded = expandedColor,
    hasExpanded = expandedWidthPx > BorderMinWidthPx && expandedColor.alpha > BorderMinAlpha,
    fraction = fraction,
)

private fun lerpActiveColor(
    collapsed: Color,
    hasCollapsed: Boolean,
    expanded: Color,
    hasExpanded: Boolean,
    fraction: Float,
): Color {
    val f = fraction.coerceIn(0f, 1f)
    return when {
        hasCollapsed && hasExpanded -> lerp(collapsed, expanded, f)
        hasCollapsed -> collapsed.copy(alpha = collapsed.alpha * (1f - f))
        hasExpanded -> expanded.copy(alpha = expanded.alpha * f)
        else -> Color.Transparent
    }
}
