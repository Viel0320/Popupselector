package com.viel.compose.popupselector

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Progress below which the panel is considered fully collapsed and stops being composed. */
internal const val MorphVisibleEpsilon: Float = 0.0001f

/** Progress at which the flying selected row hands over to the real list row. */
internal const val MorphCompleteThreshold: Float = 0.999f

/**
 * Timing constants for the morph animation.
 *
 * Values are expressed as fractions of the single morph progress in `[0, 1]` so every animated
 * part of the popup derives its timing from one shared source instead of hard-coded literals.
 * [anchorHighlightFadeMillis] is the one exception: it is wall-clock milliseconds, because the
 * collapsed anchor's press/hover feedback runs independently of the morph.
 */
@Immutable
data class PopupTiming(
    /** Chevron fade span for both expanding and collapsing, as a fraction of total progress. */
    val chevronFadeSpan: Float = 0.25f,
    /** Progress at which the staggered row reveal starts. */
    val staggerBase: Float = 0.15f,
    /** Additional stagger delay added per row, measured from the expansion origin. */
    val staggerStep: Float = 0.06f,
    /** Upper bound for the accumulated stagger delay. */
    val staggerMax: Float = 0.6f,
    /**
     * Fade duration of the collapsed anchor's press/hover highlight, in milliseconds.
     *
     * Wall-clock rather than a morph fraction: the anchor's feedback plays before the morph starts
     * (press) and on hover, when no morph is running at all.
     */
    val anchorHighlightFadeMillis: Int = 90,
)

/**
 * Layout and spacing metrics shared across the collapsed trigger and expanded panel.
 *
 * Shell-only visual properties (corner radius, border width, elevation) live on [PopupSurface]
 * (see [PopupDefaults.surface]).
 */
@Immutable
data class PopupMetrics(
    /** Visual height of the collapsed trigger surface. */
    val collapsedHeight: Dp = 32.dp,
    /** Height of each expanded option row, and minimum touch target height of the collapsed trigger. */
    val rowHeight: Dp = 48.dp,
    /** Corner radius of the selection and keyboard-focus highlight on expanded option rows. */
    val rowCorner: Dp = 8.dp,
    /** Vertical gap between option rows. */
    val rowVerticalSpacing: Dp = 4.dp,
    /** Vertical padding inside the expanded panel. */
    val panelVerticalPadding: Dp = 8.dp,
    /** Horizontal padding on each option row and at the trailing end of the collapsed trigger. */
    val horizontalPadding: Dp = 12.dp,
    /** Leading padding before the chevron inside the collapsed surface. */
    val chevronLeadingPadding: Dp = 8.dp,
    /** Space between the primary text and the optional count slot. */
    val countSpacing: Dp = 12.dp,
    /** Size of the chevron icon. */
    val chevronSize: Dp = 18.dp,
    /** Vertical translation offset for the staggered entry animation. */
    val rowEnterTranslation: Dp = 14.dp,
    /** Margin kept between the panel and the window edges. */
    val edgeMargin: Dp = 8.dp,
    /** Standard disabled opacity factor (Material 3). */
    val disabledAlpha: Float = 0.38f,
) {
    companion object {
        /** The metrics used when no override is supplied. */
        val Default: PopupMetrics = PopupMetrics()
    }
}

/**
 * [PopupMetrics] resolved to pixels for one [Density].
 *
 * Render-layer code reads these instead of repeating `with(density) { …toPx() }` conversions;
 * [rememberMetricsPx] builds the instance once per metrics/density pair.
 */
@Immutable
internal data class PopupMetricsPx(
    /** Size of the chevron icon. */
    val chevronSizePx: Float,
    /** Leading padding before the chevron inside the collapsed surface. */
    val chevronLeadingPaddingPx: Float,
    /** Leading padding, chevron icon, and trailing gap ahead of the trigger's content box. */
    val chevronBlockPx: Float,
    /** Height of an option row (and minimum touch target height of the trigger). */
    val rowHeightPx: Float,
    /** Corner radius of the selection and focus highlight on expanded option rows. */
    val rowCornerPx: Float,
    /** Vertical gap between option rows. */
    val rowSpacingPx: Float,
    /** Vertical padding inside the expanded panel. */
    val panelPaddingPx: Float,
    /** Horizontal padding shared by option rows and the collapsed trigger's trailing edge. */
    val horizontalPaddingPx: Float,
    /** Space between the primary text and the optional count slot. */
    val countSpacingPx: Float,
    /** Visual height of the collapsed surface. */
    val collapsedHeightPx: Float,
    /** Vertical translation offset for the staggered entry animation. */
    val rowEnterTranslationPx: Float,
    /** Margin kept between the panel and the window edges. */
    val edgeMarginPx: Float,
)

/** Resolves every metric to pixels once, for use across a whole render pass. */
internal fun PopupMetrics.toPx(density: Density): PopupMetricsPx = with(density) {
    PopupMetricsPx(
        chevronSizePx = chevronSize.toPx(),
        chevronLeadingPaddingPx = chevronLeadingPadding.toPx(),
        chevronBlockPx = chevronSize.toPx() + chevronLeadingPadding.toPx() * 2f,
        rowHeightPx = rowHeight.toPx(),
        rowCornerPx = rowCorner.toPx(),
        rowSpacingPx = rowVerticalSpacing.toPx(),
        panelPaddingPx = panelVerticalPadding.toPx(),
        horizontalPaddingPx = horizontalPadding.toPx(),
        countSpacingPx = countSpacing.toPx(),
        collapsedHeightPx = collapsedHeight.toPx(),
        rowEnterTranslationPx = rowEnterTranslation.toPx(),
        edgeMarginPx = edgeMargin.toPx(),
    )
}

/** Remembers [metrics] resolved to pixels, rebuilt only when the metrics or density change. */
@Composable
internal fun rememberMetricsPx(metrics: PopupMetrics): PopupMetricsPx {
    val density = LocalDensity.current
    return remember(metrics, density) { metrics.toPx(density) }
}
