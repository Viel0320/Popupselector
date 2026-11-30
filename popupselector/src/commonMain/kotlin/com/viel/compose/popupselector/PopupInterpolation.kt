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

/**
 * Morph progress at which elevation starts ramping when expanding from a transparent, un-elevated
 * collapsed trigger. Drawing elevation behind a nearly transparent fill darkens the whole surface
 * interior rather than reading as depth.
 */
private const val TransparentShadowStartFraction = 0.85f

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
 * Interpolates elevation between endpoints, delaying the ramp when expanding from a transparent,
 * un-elevated anchor so low elevation does not tint the translucent interior gray.
 */
internal fun lerpElevationPx(
    collapsedElevationPx: Float,
    expandedElevationPx: Float,
    collapsedHasFill: Boolean,
    fraction: Float,
): Float {
    val f = fraction.coerceIn(0f, 1f)
    val ramp = if (collapsedElevationPx <= 0f && !collapsedHasFill) {
        progressPast(f, TransparentShadowStartFraction)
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
