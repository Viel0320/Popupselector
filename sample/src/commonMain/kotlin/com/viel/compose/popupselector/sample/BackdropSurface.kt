package com.viel.compose.popupselector.sample

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.isRenderEffectSupported
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.viel.compose.popupselector.PopupDefaults
import com.viel.compose.popupselector.PopupSurface

/**
 * Builds a refractive liquid-glass [PopupSurface] backed by `io.github.kyant0:backdrop`.
 *
 * Guards `lens(...)` on `size.isSpecified` because `DrawBackdropNode.onAttach` evaluates `effects`
 * once before the first measure/draw pass while `BackdropEffectScope.size` is still `Unspecified`;
 * reading `shape` in the `else` branch keeps `ObserverModifierNode` subscribed to morph corner
 * updates. Modifiers are remembered per inputs because `drawBackdrop` allocates a non-value
 * `ShapeProvider` wrapper on each call.
 */
@Composable
internal fun kyantBackdropSurface(
    parentBackdrop: LayerBackdrop,
    rootBackdrop: LayerBackdrop,
    isDark: Boolean,
    anchorMaterial: Boolean,
): PopupSurface {
    val surfaceTint = MaterialTheme.colorScheme.surfaceContainerHigh
    val tintOverlay = surfaceTint.copy(alpha = if (isDark) 0.44f else 0.32f)
    val onDrawSurface: DrawScope.() -> Unit = remember(tintOverlay) {
        { drawRect(tintOverlay) }
    }
    val highlightProvider: () -> Highlight = remember(isDark) {
        val highlight = Highlight(
            width = 0.5.dp,
            style = HighlightStyle.Default(
                color = Color.White.copy(alpha = if (isDark) 0.35f else 0.55f),
            ),
        )
        return@remember { highlight }
    }
    val innerShadowProvider: () -> InnerShadow = remember(isDark) {
        val innerShadow = InnerShadow(
            radius = 8.dp,
            offset = DpOffset(0.dp, 2.dp),
            color = Color.White.copy(alpha = if (isDark) 0.08f else 0.24f),
        )
        return@remember { innerShadow }
    }
    val anchorShadowProvider: () -> Shadow = remember(isDark) {
        val shadow = Shadow(
            radius = 12.dp,
            color = Color.Black.copy(alpha = if (isDark) 0.22f else 0.08f),
        )
        return@remember { shadow }
    }
    val panelShadowProvider: () -> Shadow = remember(isDark) {
        val shadow = Shadow(
            radius = 20.dp,
            color = Color.Black.copy(alpha = if (isDark) 0.28f else 0.12f),
        )
        return@remember { shadow }
    }
    val effects: BackdropEffectScope.() -> Unit = remember {
        {
            vibrancy()
            blur(4.dp.toPx())
            if (size.isSpecified) {
                lens(
                    refractionHeight = (size.minDimension * 0.45f).coerceAtMost(14.dp.toPx()),
                    refractionAmount = (size.minDimension * 0.65f).coerceAtMost(28.dp.toPx()),
                    depthEffect = true,
                    chromaticAberration = true,
                )
            } else {
                shape
            }
        }
    }

    return PopupDefaults.surface(
        expandedCorner = 16.dp,
        clipShell = false,
        anchor = if (anchorMaterial) {
            { shape ->
                remember(
                    parentBackdrop,
                    shape,
                    effects,
                    highlightProvider,
                    anchorShadowProvider,
                    innerShadowProvider,
                    onDrawSurface,
                    surfaceTint,
                ) {
                    if (!isRenderEffectSupported()) {
                        Modifier.background(surfaceTint, shape)
                    } else {
                        Modifier.drawBackdrop(
                            backdrop = parentBackdrop,
                            shape = { shape },
                            effects = effects,
                            highlight = highlightProvider,
                            shadow = anchorShadowProvider,
                            innerShadow = innerShadowProvider,
                            onDrawSurface = onDrawSurface,
                        )
                    }
                }
            }
        } else {
            null
        },
        panel = { shape ->
            remember(
                rootBackdrop,
                shape,
                effects,
                highlightProvider,
                panelShadowProvider,
                innerShadowProvider,
                onDrawSurface,
                surfaceTint,
            ) {
                if (!isRenderEffectSupported()) {
                    // clipShell is false, so paint the fallback along the live morph outline.
                    Modifier.drawBehind {
                        drawOutline(shape().createOutline(size, layoutDirection, this), surfaceTint)
                    }
                } else {
                    Modifier.drawBackdrop(
                        backdrop = rootBackdrop,
                        shape = shape,
                        effects = effects,
                        highlight = highlightProvider,
                        shadow = panelShadowProvider,
                        innerShadow = innerShadowProvider,
                        onDrawSurface = onDrawSurface,
                    )
                }
            }
        },
    )
}
