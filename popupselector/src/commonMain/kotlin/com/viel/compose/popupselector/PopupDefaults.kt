package com.viel.compose.popupselector

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Theme-aligned defaults for [PopupSelector].
 *
 * Only the defaults that must resolve against the current theme live here: [colors], [style], and
 * [surface] read `MaterialTheme`. Every other default belongs to its data class directly — see
 * [PopupLayout], [PopupMetrics] and [PopupTiming].
 */
object PopupDefaults {
    /** Default foreground content colors aligned with the current `MaterialTheme`. */
    @Composable
    fun colors(
        content: Color = MaterialTheme.colorScheme.onSurface,
        activeContent: Color = MaterialTheme.colorScheme.primary,
    ): PopupColors = PopupColors(
        content = content,
        activeContent = activeContent,
    )

    /** Builds a [PopupStyle] from individual overrides. */
    @Composable
    fun style(
        colors: PopupColors = colors(),
        metrics: PopupMetrics = PopupMetrics.Default,
        timing: PopupTiming = PopupTiming(),
        textStyle: TextStyle? = null,
        animationSpec: AnimationSpec<Float> = DefaultMorphAnimationSpec,
        autoMarquee: Boolean = true,
    ): PopupStyle = PopupStyle(
        colors = colors,
        metrics = metrics,
        timing = timing,
        textStyle = textStyle,
        animationSpec = animationSpec,
        autoMarquee = autoMarquee,
    )

    /**
     * Theme-aligned [PopupSurface] defaults: transparent trigger with a 1dp theme outline
     * morphing into an opaque elevated panel (`surfaceContainerHigh`, 6dp elevation).
     *
     * Pass [corner] (or distinct [collapsedCorner] / [expandedCorner]) to customize corner radii
     * while preserving all theme colors, borders, and elevation.
     */
    @Composable
    fun surface(
        corner: Dp = 8.dp,
        collapsedCorner: Dp = corner,
        expandedCorner: Dp = corner,
        collapsed: PopupSurfaceStyle = PopupSurfaceStyle(
            corner = collapsedCorner,
            border = MaterialTheme.colorScheme.outline,
            borderWidth = 1.dp,
        ),
        expanded: PopupSurfaceStyle = PopupSurfaceStyle(
            container = MaterialTheme.colorScheme.surfaceContainerHigh,
            corner = expandedCorner,
            elevation = 6.dp,
        ),
    ): PopupSurface = PopupSurface(
        collapsed = collapsed,
        expanded = expanded,
    )

    /**
     * Builds a material-backed [PopupSurface] (e.g. Haze Blur, Haze Glass, or miuix-blur) with
     * transparent container fills and automatic outline fallback.
     *
     * Keeps a 1dp theme `outline` on the collapsed trigger whenever [clipShell] is true or [anchor]
     * is omitted (panel-only material), and drops the extra outline when an unclipped halo/glass
     * material is already applied to the trigger.
     */
    @Composable
    fun surface(
        corner: Dp = 8.dp,
        collapsedCorner: Dp = corner,
        expandedCorner: Dp = corner,
        clipShell: Boolean = true,
        anchor: (@Composable (shape: RoundedCornerShape) -> Modifier)? = null,
        collapsed: PopupSurfaceStyle = PopupSurfaceStyle(
            corner = collapsedCorner,
            border = if (clipShell || anchor == null) {
                MaterialTheme.colorScheme.outline
            } else {
                Color.Transparent
            },
            borderWidth = if (clipShell || anchor == null) 1.dp else 0.dp,
        ),
        expanded: PopupSurfaceStyle = PopupSurfaceStyle(corner = expandedCorner),
        panel: @Composable (shape: () -> RoundedCornerShape) -> Modifier,
    ): PopupSurface = surface(
        corner = corner,
        collapsedCorner = collapsedCorner,
        expandedCorner = expandedCorner,
        clipShell = clipShell,
        anchor = anchor,
        materialKey = null,
        collapsed = collapsed,
        expanded = expanded,
        panel = panel,
    )

    /** Requires an explicit key so legacy positional style arguments keep their 3.0 bindings. */
    @Composable
    fun surface(
        corner: Dp = 8.dp,
        collapsedCorner: Dp = corner,
        expandedCorner: Dp = corner,
        clipShell: Boolean = true,
        anchor: (@Composable (shape: RoundedCornerShape) -> Modifier)? = null,
        materialKey: Any?,
        collapsed: PopupSurfaceStyle = PopupSurfaceStyle(
            corner = collapsedCorner,
            border = if (clipShell || anchor == null) {
                MaterialTheme.colorScheme.outline
            } else {
                Color.Transparent
            },
            borderWidth = if (clipShell || anchor == null) 1.dp else 0.dp,
        ),
        expanded: PopupSurfaceStyle = PopupSurfaceStyle(corner = expandedCorner),
        panel: @Composable (shape: () -> RoundedCornerShape) -> Modifier,
    ): PopupSurface = PopupSurface(
        collapsed = collapsed,
        expanded = expanded,
        material = PopupMaterial(
            clipShell = clipShell,
            anchor = anchor,
            key = materialKey,
            panel = panel,
        ),
    )
}
