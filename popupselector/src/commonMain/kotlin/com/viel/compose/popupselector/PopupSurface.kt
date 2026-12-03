package com.viel.compose.popupselector

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Shell chrome for one endpoint (collapsed anchor or expanded panel) of a [PopupSurface].
 *
 * Every visual property — container fill, corner radius, border color/width, and elevation — is
 * interpolated continuously between the collapsed and expanded endpoints during the morph.
 */
@Immutable
data class PopupSurfaceStyle(
    val container: Color = Color.Transparent,
    val corner: Dp = 8.dp,
    val border: Color = Color.Transparent,
    val borderWidth: Dp = 0.dp,
    val elevation: Dp = 0.dp,
)

/**
 * Pluggable backdrop material (such as frosted-glass blur or refraction) mounted behind a
 * [PopupSurface]'s fill and border.
 *
 * When [anchor] is null, the material is panel-only: its layer automatically fades in and out with
 * the morph fraction so foreground rows keep full opacity. In-window [PopupOverlayHost] containers
 * prewarm [panel] on demand when the user presses, hovers, or focuses the collapsed trigger ahead
 * of the first expansion.
 *
 * @param clipShell When true, clips the outer shell directly (ideal for blur modifiers that rely on
 *   outer clipping). Set to false for materials that draw their own outer shadow or refraction halo
 *   (such as Haze Glass or miuix-blur), so only inner content clips.
 * @param anchor Optional composable modifier applied to the collapsed trigger shell.
 * @param key Optional identity distinguishing shader variants that share one [panel] factory lambda
 *   during material prewarming. Defaults to `panel::class` when null.
 * @param panel Composable modifier applied to the morphing panel shell. Read `shape()` lazily
 *   inside draw/layout/style scopes when dynamic corner geometry is needed.
 */
@Stable
@ConsistentCopyVisibility
data class PopupMaterial private constructor(
    val clipShell: Boolean = true,
    val anchor: (@Composable (shape: RoundedCornerShape) -> Modifier)? = null,
    val panel: @Composable (shape: () -> RoundedCornerShape) -> Modifier,
    val key: Any?,
) {
    /** Keeps the 3.0 constructor and component order, including trailing panel lambdas. */
    constructor(
        clipShell: Boolean = true,
        anchor: (@Composable (shape: RoundedCornerShape) -> Modifier)? = null,
        panel: @Composable (shape: () -> RoundedCornerShape) -> Modifier,
    ) : this(clipShell, anchor, panel, null)

    /** An explicit key selects this overload without shifting legacy positional arguments. */
    constructor(
        clipShell: Boolean = true,
        anchor: (@Composable (shape: RoundedCornerShape) -> Modifier)? = null,
        key: Any?,
        panel: @Composable (shape: () -> RoundedCornerShape) -> Modifier,
    ) : this(clipShell, anchor, panel, key)

    /** Retains the 3.0 copy signature while preserving an existing prewarm key. */
    fun copy(
        clipShell: Boolean = this.clipShell,
        anchor: (@Composable (shape: RoundedCornerShape) -> Modifier)? = this.anchor,
        panel: @Composable (shape: () -> RoundedCornerShape) -> Modifier = this.panel,
    ): PopupMaterial = PopupMaterial(clipShell, anchor, panel, key)

    /** Keeps keyed copies public without exposing the reordered primary constructor. */
    fun copy(
        clipShell: Boolean = this.clipShell,
        anchor: (@Composable (shape: RoundedCornerShape) -> Modifier)? = this.anchor,
        key: Any?,
        panel: @Composable (shape: () -> RoundedCornerShape) -> Modifier = this.panel,
    ): PopupMaterial = PopupMaterial(clipShell, anchor, panel, key)
}

/**
 * Container shell configuration for both endpoints of a [PopupSelector].
 *
 * Owns every visual concern of the outer shell — container fill, corner radius, elevation shadow,
 * border, and optional [PopupMaterial] effects — while the library owns geometry, morph layout,
 * focus, and row content.
 *
 * During the morph, [collapsed] and [expanded] styles are interpolated continuously. Use
 * [PopupDefaults.surface] for theme-aligned Material 3 defaults, or construct [PopupSurface]
 * directly when providing explicit colors or custom [material] effects.
 *
 * @param collapsed Shell chrome for the resting collapsed trigger.
 * @param expanded Shell chrome for the expanded panel.
 * @param material Optional backdrop material (e.g. Haze Blur, Haze Glass, or miuix-blur).
 */
@Stable
data class PopupSurface(
    val collapsed: PopupSurfaceStyle = PopupSurfaceStyle(),
    val expanded: PopupSurfaceStyle = PopupSurfaceStyle(),
    val material: PopupMaterial? = null,
)

/**
 * Renders the resting collapsed trigger shell around [content].
 *
 * Layering from bottom to top matches [Panel]: outer shadow/clip -> [PopupMaterial.anchor] ->
 * [PopupSurface.collapsed] fill -> [content] -> [PopupSurface.collapsed] border.
 */
@Composable
internal fun PopupSurface.Anchor(
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val clipShell = material?.clipShell ?: true
    val anchorShape = remember(collapsed.corner) { RoundedCornerShape(collapsed.corner) }
    val collapsedElevationPx = with(density) { collapsed.elevation.toPx() }
    val shellLayerModifier = when {
        collapsedElevationPx > 0f -> Modifier.graphicsLayer {
            shadowElevation = collapsedElevationPx
            shape = anchorShape
            clip = clipShell
        }
        clipShell -> Modifier.clip(anchorShape)
        else -> Modifier
    }
    val extraModifier = material?.anchor?.invoke(anchorShape) ?: Modifier
    val fillModifier = if (collapsed.container.alpha > ContainerMinAlpha) {
        Modifier.background(collapsed.container, anchorShape)
    } else {
        Modifier
    }
    val borderModifier = if (collapsed.borderWidth > 0.dp && collapsed.border.alpha > BorderMinAlpha) {
        Modifier.border(collapsed.borderWidth, collapsed.border, anchorShape)
    } else {
        Modifier
    }

    // Propagate incoming min width (e.g. fillMaxWidth) so the inner row stretches with the chip.
    Box(
        modifier = modifier
            .then(shellLayerModifier)
            .then(extraModifier)
            .then(fillModifier)
            .then(borderModifier),
        propagateMinConstraints = true,
    ) {
        if (clipShell) {
            content()
        } else {
            Box(
                modifier = Modifier.clip(anchorShape),
                propagateMinConstraints = true,
            ) {
                content()
            }
        }
    }
}

/**
 * Renders the morphing and expanded panel shell around [content].
 *
 * Layering from bottom to top matches [Anchor]: outer shadow/clip -> [PopupMaterial.panel] ->
 * interpolated fill -> [content] -> interpolated border.
 */
@Composable
internal fun PopupSurface.Panel(
    modifier: Modifier,
    fraction: () -> Float,
    anchorSize: () -> Size = UnspecifiedSizeProvider,
    panelSize: Size = Size.Unspecified,
    visible: () -> Boolean = AlwaysVisibleProvider,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val clipShell = material?.clipShell ?: true
    val rawCollapsedCornerPx = with(density) { collapsed.corner.toPx() }
    val rawExpandedCornerPx = with(density) { expanded.corner.toPx() }
    val collapsedBorderWidthPx = with(density) { collapsed.borderWidth.toPx() }
    val expandedBorderWidthPx = with(density) { expanded.borderWidth.toPx() }
    val collapsedElevationPx = with(density) { collapsed.elevation.toPx() }
    val expandedElevationPx = with(density) { expanded.elevation.toPx() }

    fun currentCornerPx(f: Float): Float = resolvedMorphCornerPx(
        rawCollapsedCornerPx = rawCollapsedCornerPx,
        rawExpandedCornerPx = rawExpandedCornerPx,
        anchorSize = anchorSize(),
        panelSize = panelSize,
        fraction = f,
    )

    // Caches the latest RoundedCornerShape so multiple draw/layer readers within the same frame
    // (or across settled frames) reuse one instance while still producing a distinct instance
    // whenever the resolved radius changes.
    val shapeProvider: () -> RoundedCornerShape = remember(
        rawCollapsedCornerPx,
        rawExpandedCornerPx,
        fraction,
        anchorSize,
        panelSize,
    ) {
        var cachedCornerPx = Float.NaN
        var cachedShape = RoundedCornerShape(0f)
        return@remember {
            val cornerPx = currentCornerPx(fraction().coerceIn(0f, 1f))
            if (cornerPx != cachedCornerPx) {
                cachedCornerPx = cornerPx
                cachedShape = RoundedCornerShape(cornerPx)
            }
            cachedShape
        }
    }

    val hasFill =
        collapsed.container.alpha > ContainerMinAlpha || expanded.container.alpha > ContainerMinAlpha
    val hasElevation = collapsedElevationPx > 0f || expandedElevationPx > 0f
    // Complete backdrop fade-in before hardware elevation starts so Android's opaque-occluder
    // shadow cutout never bleeds through a transparent or translucent trigger surface.
    val needsOpaqueHandoff = needsOpaqueElevationHandoff(collapsed, expanded, material)
    val shellLayerModifier = Modifier.graphicsLayer {
        alpha = if (visible()) 1f else 0f
        if (clipShell || hasElevation) {
            if (hasElevation) {
                shadowElevation = lerpElevationPx(
                    collapsedElevationPx = collapsedElevationPx,
                    expandedElevationPx = expandedElevationPx,
                    delayForBackdrop = needsOpaqueHandoff,
                    fraction = fraction().coerceIn(0f, 1f),
                )
            }
            shape = shapeProvider()
            clip = clipShell
        }
    }

    val fillModifier = if (hasFill) {
        Modifier.drawBehind {
            val f = fraction().coerceIn(0f, 1f)
            drawMorphFill(
                collapsed = collapsed.container,
                expanded = expanded.container,
                fraction = backdropFadeProgress(f, completeBeforeElevation = needsOpaqueHandoff),
                cornerPx = currentCornerPx(f),
            )
        }
    } else {
        Modifier
    }

    val hasBorder =
        (collapsedBorderWidthPx > BorderMinWidthPx && collapsed.border.alpha > BorderMinAlpha) ||
            (expandedBorderWidthPx > BorderMinWidthPx && expanded.border.alpha > BorderMinAlpha)
    // Paint the interpolated outline after children so it sits above both the backdrop layer
    // and clipped content, matching Anchor's Modifier.border() layering.
    val borderModifier = if (hasBorder) {
        Modifier.drawWithContent {
            drawContent()
            val f = fraction().coerceIn(0f, 1f)
            drawMorphBorder(
                collapsedColor = collapsed.border,
                collapsedWidthPx = collapsedBorderWidthPx,
                expandedColor = expanded.border,
                expandedWidthPx = expandedBorderWidthPx,
                fraction = f,
                cornerPx = currentCornerPx(f),
            )
        }
    } else {
        Modifier
    }

    val materialModifier = material?.panel?.invoke(shapeProvider)
    val fadePanelMaterial = material != null && material.anchor == null && materialModifier != null
    // Keep non-fading materials (and any fill) directly on the outer shell so foreground passes
    // (such as glass rim highlights and inner shadows) match Anchor's exact draw topology.
    val outerMaterialModifier = if (materialModifier != null && !fadePanelMaterial) {
        materialModifier
    } else {
        Modifier
    }
    val outerFillModifier = if (!fadePanelMaterial) fillModifier else Modifier

    Box(
        modifier = modifier
            .then(shellLayerModifier)
            .then(outerMaterialModifier)
            .then(outerFillModifier)
            .then(borderModifier),
    ) {
        if (fadePanelMaterial) {
            val bleedPx = if (!clipShell) {
                with(density) { UnclippedFadeBleed.toPx() }.roundToInt()
            } else {
                0
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .fadingMaterialLayer(
                        bleedPx = bleedPx,
                        fraction = fraction,
                        completeBeforeElevation = needsOpaqueHandoff,
                    )
                    .then(materialModifier),
            )
            if (hasFill) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .then(fillModifier),
                )
            }
        }

        if (clipShell) {
            content()
        } else {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        shape = shapeProvider()
                        clip = true
                    },
            ) {
                content()
            }
        }
    }
}

/** Extra canvas bleed around unclipped fading material layers so outer shadows are not clipped. */
private val UnclippedFadeBleed: Dp = 48.dp

private val UnspecifiedSizeProvider: () -> Size = { Size.Unspecified }
private val AlwaysVisibleProvider: () -> Boolean = { true }

/**
 * Applies panel-only material alpha fade while expanding the intermediate offscreen layer by
 * [bleedPx] when positive.
 *
 * Sub-1f `graphicsLayer` alpha allocates an offscreen buffer bounded by its coordinator size, which
 * would otherwise clip unclipped outer shadows until `alpha == 1f`. Sandwiching `graphicsLayer`
 * between inverse `Modifier.layout` wrappers expands only the alpha buffer while preserving exact
 * panel bounds for the downstream material modifier without an extra `LayoutNode`.
 */
private fun Modifier.fadingMaterialLayer(
    bleedPx: Int,
    fraction: () -> Float,
    completeBeforeElevation: Boolean,
): Modifier {
    if (bleedPx <= 0) {
        return this.graphicsLayer {
            alpha = backdropFadeProgress(
                fraction = fraction(),
                completeBeforeElevation = completeBeforeElevation,
            )
        }
    }
    return this
        .layout { measurable, constraints ->
            val expandedWidth = constraints.maxWidth + bleedPx * 2
            val expandedHeight = constraints.maxHeight + bleedPx * 2
            val placeable = measurable.measure(Constraints.fixed(expandedWidth, expandedHeight))
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.place(-bleedPx, -bleedPx)
            }
        }
        .graphicsLayer {
            alpha = backdropFadeProgress(
                fraction = fraction(),
                completeBeforeElevation = completeBeforeElevation,
            )
        }
        .layout { measurable, constraints ->
            val innerWidth = (constraints.maxWidth - bleedPx * 2).coerceAtLeast(0)
            val innerHeight = (constraints.maxHeight - bleedPx * 2).coerceAtLeast(0)
            val placeable = measurable.measure(Constraints.fixed(innerWidth, innerHeight))
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.place(bleedPx, bleedPx)
            }
        }
}

/** Resolves the interpolated corner radius after clamping both endpoints to their actual bounds. */
internal fun resolvedMorphCornerPx(
    rawCollapsedCornerPx: Float,
    rawExpandedCornerPx: Float,
    anchorSize: Size,
    panelSize: Size,
    fraction: Float,
): Float = morphCornerPx(
    collapsedCornerPx = effectiveCornerPx(rawCollapsedCornerPx, anchorSize),
    expandedCornerPx = effectiveCornerPx(rawExpandedCornerPx, panelSize),
    fraction = fraction,
)

/** Paints the interpolated container background fill for the current morph frame. */
private fun DrawScope.drawMorphFill(
    collapsed: Color,
    expanded: Color,
    fraction: Float,
    cornerPx: Float,
) {
    val bg = lerpContainerColor(collapsed, expanded, fraction)
    if (bg.alpha > ContainerMinAlpha) {
        val clampedPx = effectiveCornerPx(cornerPx, size)
        drawRoundRect(color = bg, cornerRadius = CornerRadius(clampedPx, clampedPx))
    }
}

/** Paints the interpolated outline stroke for the current morph frame. */
private fun DrawScope.drawMorphBorder(
    collapsedColor: Color,
    collapsedWidthPx: Float,
    expandedColor: Color,
    expandedWidthPx: Float,
    fraction: Float,
    cornerPx: Float,
) {
    val borderPx = lerpBorderWidthPx(collapsedWidthPx, expandedWidthPx, fraction)
    val borderColor = lerpBorderColor(
        collapsedColor = collapsedColor,
        collapsedWidthPx = collapsedWidthPx,
        expandedColor = expandedColor,
        expandedWidthPx = expandedWidthPx,
        fraction = fraction,
    )
    if (borderPx > BorderMinWidthPx && borderColor.alpha > BorderMinAlpha) {
        val clampedPx = effectiveCornerPx(cornerPx, size)
        val inset = borderPx / 2f
        val innerCornerPx = (clampedPx - inset).coerceAtLeast(0f)
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(inset, inset),
            size = Size(
                width = (size.width - borderPx).coerceAtLeast(0f),
                height = (size.height - borderPx).coerceAtLeast(0f),
            ),
            cornerRadius = CornerRadius(innerCornerPx, innerCornerPx),
            style = Stroke(width = borderPx),
        )
    }
}
