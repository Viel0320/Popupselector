package com.viel.compose.popupselector.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.viel.compose.popupselector.PopupDefaults
import com.viel.compose.popupselector.PopupSurface
import com.viel.compose.popupselector.PopupSurfaceStyle
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.textureBlurEffect
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassStyles
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/**
 * Builds a frosted [PopupSurface] backed by `miuix-blur`'s multi-layer [textureBlurEffect].
 *
 * The `effects` lambda and anchor shape provider are remembered so `DrawBackdropElement` preserves
 * its downscaled `RenderEffect` cache across unrelated recompositions.
 */
@Composable
internal fun miuixBlurSurface(
    parentBackdrop: LayerBackdrop,
    rootBackdrop: LayerBackdrop,
    isDark: Boolean,
    anchorMaterial: Boolean,
): PopupSurface {
    val surfaceTint = MaterialTheme.colorScheme.surfaceContainerHigh
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant
    val blurColors = BlurDefaults.blurColors(
        blendColors = remember(isDark, surfaceTint) {
            if (isDark) {
                listOf(
                    BlendColorEntry(Color(0x26000000), BlurBlendMode.PlusDarker),
                    BlendColorEntry(Color(0x66565656), BlurBlendMode.Luminosity),
                    BlendColorEntry(surfaceTint.copy(alpha = 0.72f), BlurBlendMode.SrcOver),
                )
            } else {
                listOf(
                    BlendColorEntry(Color(0x0D000000), BlurBlendMode.PlusDarker),
                    BlendColorEntry(Color(0x99FFFFFF), BlurBlendMode.SoftLight),
                    BlendColorEntry(surfaceTint.copy(alpha = 0.68f), BlurBlendMode.SrcOver),
                )
            }
        },
        saturation = 1.35f,
    )
    val blurEffects: BackdropEffectScope.() -> Unit = remember(blurColors) {
        { textureBlurEffect(blurRadiusX = 28f, colors = blurColors) }
    }
    val fallbackFill = if (!isRuntimeShaderSupported()) Modifier.background(surfaceTint) else Modifier

    return PopupDefaults.surface(
        expanded = PopupSurfaceStyle(
            corner = 14.dp,
            elevation = 4.dp,
            border = outlineVariant.copy(alpha = 0.5f),
            borderWidth = 0.5.dp,
        ),
        anchor = if (anchorMaterial) {
            { shape ->
                val shapeBlock = remember(shape) { { shape } }
                Modifier
                    .then(fallbackFill)
                    .drawBackdrop(
                        backdrop = parentBackdrop,
                        shape = shapeBlock,
                        effects = blurEffects,
                    )
            }
        } else {
            null
        },
        panel = { shape ->
            Modifier
                .then(fallbackFill)
                .drawBackdrop(
                    backdrop = rootBackdrop,
                    shape = shape,
                    effects = blurEffects,
                )
        },
    )
}

/**
 * Builds a refractive liquid-glass [PopupSurface] backed by `miuix-glass`'s [Modifier.glassPanel].
 *
 * `GlassShape` evaluates its [CornerSize] on every draw and effect pass, so delegating to `shape()`
 * animates SDF lens refraction, rim lighting, and continuous-corner masking without recomposition.
 */
@Composable
internal fun miuixGlassSurface(
    parentBackdrop: LayerBackdrop,
    rootBackdrop: LayerBackdrop,
    isDark: Boolean,
    anchorMaterial: Boolean,
): PopupSurface {
    val surfaceTint = MaterialTheme.colorScheme.surfaceContainerHigh
    val glassStyle = GlassStyles.forTheme(
        isDark = isDark,
        light = GlassStyles.BionicMediumThin,
        dark = GlassStyles.CommonMediumRegularDark,
    )
    val glassStroke = GlassEdgeStrokes.forTheme(
        isDark = isDark,
        light = GlassEdgeStrokes.SmallLight,
        dark = GlassEdgeStrokes.SmallDark,
    )

    fun glassModifier(
        backdrop: LayerBackdrop,
        shape: GlassShape,
        shadow: GlassShadow,
    ): Modifier = Modifier.glassPanel(
        backdrop = backdrop,
        shape = shape,
        style = glassStyle,
        stroke = glassStroke,
        shadow = shadow,
        fallback = if (!isRuntimeShaderSupported()) {
            Modifier.background(surfaceTint, shape)
        } else {
            null
        },
    )

    return PopupDefaults.surface(
        expandedCorner = 16.dp,
        clipShell = false,
        anchor = if (anchorMaterial) {
            { shape ->
                val glassShape = remember(shape) {
                    GlassShape(
                        topStart = shape.topStart,
                        topEnd = shape.topEnd,
                        bottomEnd = shape.bottomEnd,
                        bottomStart = shape.bottomStart,
                    )
                }
                glassModifier(parentBackdrop, glassShape, GlassShadows.Low)
            }
        } else {
            null
        },
        panel = { shape ->
            val glassShape = remember(shape) {
                val corner = object : CornerSize {
                    override fun toPx(shapeSize: Size, density: Density): Float =
                        shape().topStart.toPx(shapeSize, density)
                }
                GlassShape(corner, corner, corner, corner)
            }
            glassModifier(rootBackdrop, glassShape, GlassShadows.Regular)
        },
    )
}
