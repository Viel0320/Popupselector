package com.viel.compose.popupselector.sample

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.shadow.DropShadowPainter
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.viel.compose.popupselector.PopupDefaults
import com.viel.compose.popupselector.PopupSurface
import com.viel.compose.popupselector.PopupSurfaceStyle
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass

/**
 * Builds a frosted [PopupSurface] backed by [HazeMaterials.ultraThin], matching
 * [miuixBlurSurface]'s shell chrome (14.dp expanded corner, 4.dp elevation, 0.5.dp outline).
 */
@Composable
internal fun hazeBlurSurface(
    parentHazeState: HazeState,
    rootHazeState: HazeState,
    anchorMaterial: Boolean,
): PopupSurface {
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val blurStyle = HazeMaterials.ultraThin()

    return PopupDefaults.surface(
        expanded = PopupSurfaceStyle(
            corner = 14.dp,
            elevation = 4.dp,
            border = outlineVariant.copy(alpha = 0.5f),
            borderWidth = 0.5.dp,
        ),
        anchor = if (anchorMaterial) {
            { Modifier.hazeBlur(HazeInput.Sources(parentHazeState), blurStyle) }
        } else {
            null
        },
        panel = { Modifier.hazeBlur(HazeInput.Sources(rootHazeState), blurStyle) },
    )
}

/**
 * Builds a refractive liquid-glass [PopupSurface] backed by Haze Glass, aligned with
 * [miuixGlassSurface]: disables Haze's hard dark `edgeOutline` and 1.dp `edgeShadow`, pairs a
 * single soft luminous border with an outer-clipped drop shadow, and locks optics to [isDark].
 */
@Composable
internal fun hazeGlassSurface(
    parentHazeState: HazeState,
    rootHazeState: HazeState,
    isDark: Boolean,
    anchorMaterial: Boolean,
): PopupSurface {
    val glassBorder = if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.65f)
    val anchorShadow = remember(isDark) {
        Shadow(
            radius = 12.dp,
            offset = DpOffset(0.dp, 4.dp),
            color = Color.Black.copy(alpha = if (isDark) 0.22f else 0.08f),
        )
    }
    val panelShadow = remember(isDark) {
        Shadow(
            radius = 20.dp,
            offset = DpOffset(0.dp, 8.dp),
            color = Color.Black.copy(alpha = if (isDark) 0.30f else 0.12f),
        )
    }

    // GlassStyle.regular reads OS night mode instead of MaterialTheme and draws a dark outer
    // hairline (`edgeOutline`) plus a 1.dp dark rim (`edgeShadow`). Disable both and let the soft
    // outer drop shadow + PopupSurfaceStyle border define the glass silhouette like miuix-glass.
    val baseGlass = remember(isDark) {
        if (isDark) {
            GlassStyle.regular.then {
                tint(Color(0xFF141414).copy(alpha = 0.36f))
                specularIntensity(0.32f)
                edgeShadow(Color.Transparent)
                ambientResponse(0.08f)
                contrast(-0.18f)
                whitePoint(-0.16f)
                chromaMultiplier(1.35f)
                edgeOutline(Color.Transparent, 0.dp)
                rimHighlight(0.22f, 1.dp, 0.65f)
            }
        } else {
            GlassStyle.regular.then {
                tint(Color.White.copy(alpha = 0.16f))
                specularIntensity(0.42f)
                edgeShadow(Color.Transparent)
                ambientResponse(0.14f)
                contrast(0.02f)
                whitePoint(0.28f)
                chromaMultiplier(1.35f)
                edgeOutline(Color.Transparent, 0.dp)
                rimHighlight(0.42f, 1.dp, 0.7f)
            }
        }
    }

    val collapsedStyle = if (anchorMaterial) {
        PopupSurfaceStyle(
            corner = 8.dp,
            border = glassBorder,
            borderWidth = 0.75.dp,
        )
    } else {
        PopupSurfaceStyle(
            corner = 8.dp,
            border = MaterialTheme.colorScheme.outline,
            borderWidth = 1.dp,
        )
    }

    return PopupDefaults.surface(
        collapsed = collapsedStyle,
        expanded = PopupSurfaceStyle(
            corner = 16.dp,
            border = glassBorder,
            borderWidth = 0.75.dp,
        ),
        clipShell = false,
        anchor = if (anchorMaterial) {
            { shape ->
                val glass = remember(baseGlass, shape) { baseGlass.then { shape(shape) } }
                val shapeBlock = remember(shape) { { shape } }
                Modifier
                    .outerDropShadow(shape = shapeBlock, shadow = anchorShadow)
                    .hazeGlass(HazeInput.Sources(parentHazeState), glass)
            }
        } else {
            null
        },
        panel = { shape ->
            // Haze observes snapshot reads inside style blocks, so reading shape() animates
            // refraction and rim geometry per frame without recomposition.
            val glass = remember(baseGlass, shape) { baseGlass.then { shape(shape()) } }
            Modifier
                .outerDropShadow(shape = shape, shadow = panelShadow)
                .hazeGlass(HazeInput.Sources(rootHazeState), glass)
        },
    )
}

/**
 * Paints a soft drop shadow clipped strictly outside [shape] so translucent glass interiors never
 * pick up shadow darkening.
 *
 * Implemented as a [DrawModifierNode] that rewinds a persistent [Path] only when geometry changes
 * and keeps a single-entry [DropShadowPainter] so morph frames never churn global shadow caches or
 * native path buffers.
 */
private fun Modifier.outerDropShadow(
    shape: () -> RoundedCornerShape,
    shadow: Shadow,
): Modifier = this then OuterDropShadowElement(shape = shape, shadow = shadow)

private data class OuterDropShadowElement(
    val shape: () -> RoundedCornerShape,
    val shadow: Shadow,
) : ModifierNodeElement<OuterDropShadowNode>() {
    override fun create(): OuterDropShadowNode = OuterDropShadowNode(shape, shadow)

    override fun update(node: OuterDropShadowNode) {
        if (node.shadow != shadow) {
            node.shadow = shadow
            node.cachedShape = null
            node.cachedPainter = null
        }
        node.shape = shape
    }
}

private class OuterDropShadowNode(
    var shape: () -> RoundedCornerShape,
    var shadow: Shadow,
) : Modifier.Node(), DrawModifierNode {
    private val clipPath = Path()
    private var pathSize = Size.Unspecified
    private var pathRadius = Float.NaN
    var cachedShape: RoundedCornerShape? = null
    var cachedPainter: DropShadowPainter? = null

    override fun ContentDrawScope.draw() {
        if (size.width > 0f && size.height > 0f) {
            val currentShape = shape()
            val radius = currentShape.topStart.toPx(size, this)
                .coerceIn(0f, size.minDimension / 2f)
            if (size != pathSize || radius != pathRadius) {
                pathSize = size
                pathRadius = radius
                clipPath.rewind()
                clipPath.addRoundRect(
                    RoundRect(
                        left = 0f,
                        top = 0f,
                        right = size.width,
                        bottom = size.height,
                        cornerRadius = CornerRadius(radius, radius),
                    ),
                )
            }
            val painter = if (cachedShape == currentShape && cachedPainter != null) {
                cachedPainter!!
            } else {
                DropShadowPainter(currentShape, shadow).also {
                    cachedShape = currentShape
                    cachedPainter = it
                }
            }
            clipPath(clipPath, clipOp = ClipOp.Difference) {
                with(painter) { draw(size = size) }
            }
        }
        drawContent()
    }
}
