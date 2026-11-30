package com.viel.compose.popupselector

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection

/**
 * Vertical placement of the expanded panel relative to the trigger.
 *
 * - [Auto] *(default)* centres the selected row's vertical axis on the trigger's centre when a
 *   `selectedIndex` is given — so the current selection stays under the cursor as the panel opens
 *   — and otherwise picks the side with the most available room.
 * - [Top] and [Bottom] pin a side.
 * - [Inherit] follows the vertical component of [LocalPopupAlignment], falling back to [Auto]
 *   when no ambient alignment is provided.
 */
enum class PopupVerticalAlignment {
    Auto,
    Top,
    Bottom,

    /** Follows the vertical component of [LocalPopupAlignment]; [Auto] when none is provided. */
    Inherit,
}

/**
 * Horizontal placement of the expanded panel relative to the trigger.
 *
 * - [Auto] *(default)* hugs the trigger's leading side when both sides fit — or, when only one
 *   side has room, opens toward that side. Mirrors with the layout direction.
 * - [Start] hugs the trigger's leading edge and [End] its trailing edge; both mirror with the
 *   layout direction.
 * - [Inherit] follows the horizontal component of [LocalPopupAlignment], falling back to [Auto]
 *   when no ambient alignment is provided.
 */
enum class PopupHorizontalAlignment {
    Auto,
    Start,
    End,

    /** Follows the horizontal component of [LocalPopupAlignment]; [Auto] when none is provided. */
    Inherit,
}

/**
 * Ambient alignment context that [PopupVerticalAlignment.Inherit] and
 * [PopupHorizontalAlignment.Inherit] follow.
 *
 * Compose does not expose a layout's `contentAlignment` to its children, so a subtree that wants
 * its popups to follow along provides the container's alignment explicitly, typically next to it:
 *
 * ```
 * Box(contentAlignment = Alignment.BottomEnd) {
 *     CompositionLocalProvider(LocalPopupAlignment provides Alignment.BottomEnd) {
 *         PopupSelector(...)
 *     }
 * }
 * ```
 *
 * The two components map independently onto the popup's own vocabulary: the vertical component
 * becomes `Top`/`Auto`/`Bottom` and the horizontal one `Start`/`Auto`/`End` (direction-aware;
 * absolute `Left`/`Right` cannot be recovered from a resolved position). When no value is
 * provided, `Inherit` falls back to `Auto` on both axes.
 */
val LocalPopupAlignment = compositionLocalOf<Alignment?> { null }

/** Expanded panel width strategy. */
sealed interface PopupWidth {
    /** *(default)* Fits the intrinsic content width, never narrower than the anchor. */
    data object Wrap : PopupWidth

    /** Panel width matches the measured width of the collapsed anchor. */
    data object MatchAnchor : PopupWidth

    /** Panel width is fixed to [width], clamped to the window's safe area. */
    data class Fixed(val width: Dp) : PopupWidth
}

/** Expanded panel maximum height strategy. */
sealed interface PopupMaxHeight {
    /** *(default)* Caps panel height to [fraction] of the window height (default `0.6f`). */
    data class Fraction(val fraction: Float = 0.6f) : PopupMaxHeight

    /** Caps panel height to an explicit [height], still clamped to the window's safe area. */
    data class Fixed(val height: Dp) : PopupMaxHeight
}

/**
 * Layout configuration for the expanded panel.
 *
 * @param width Panel width strategy.
 * @param maxHeight Maximum panel height strategy. Defaults to 60% of the window height.
 * @param verticalAlignment Vertical placement. Defaults to [PopupVerticalAlignment.Auto], which
 *  centres the selected row when a selection exists and otherwise picks the roomier side.
 * @param horizontalAlignment Horizontal placement. Defaults to [PopupHorizontalAlignment.Auto],
 *  which hugs the leading side when both sides fit.
 * @param host Where the expanded panel is hosted.
 */
@Stable
data class PopupLayout(
    val width: PopupWidth = PopupWidth.Wrap,
    val maxHeight: PopupMaxHeight = PopupMaxHeight.Fraction(),
    val verticalAlignment: PopupVerticalAlignment = PopupVerticalAlignment.Auto,
    val horizontalAlignment: PopupHorizontalAlignment = PopupHorizontalAlignment.Auto,
    val host: PopupHostPolicy = PopupHostPolicy.Overlay(),
)

/** Reference space a probe is aligned into when decomposing an ambient [Alignment]. */
private const val AlignmentProbeSize = 100

/**
 * Vertical component of an ambient [Alignment], in the popup's own vocabulary.
 *
 * A zero-size probe is aligned inside a reference space and its landing position decides the side,
 * so custom `Alignment` implementations work without enumerating the standard instances.
 */
internal fun Alignment.toPopupVerticalAlignment(): PopupVerticalAlignment {
    val y = align(IntSize.Zero, IntSize(0, AlignmentProbeSize), LayoutDirection.Ltr).y
    return when {
        y <= 0f -> PopupVerticalAlignment.Top
        y >= AlignmentProbeSize -> PopupVerticalAlignment.Bottom
        // A centred ambient component maps to Auto: with a selection it centres the row, which is
        // the closest match to what the container's centre alignment conveys.
        else -> PopupVerticalAlignment.Auto
    }
}

/**
 * Horizontal component of an ambient [Alignment], in the popup's own vocabulary.
 *
 * Resolved positions cannot recover whether the original was direction-aware or absolute, so the
 * result is always expressed as [PopupVerticalAlignment]-style relative sides: start, end, or
 * [PopupHorizontalAlignment.Auto] for a centred component.
 */
internal fun Alignment.toPopupHorizontalAlignment(layoutDirection: LayoutDirection): PopupHorizontalAlignment {
    val x = align(IntSize.Zero, IntSize(AlignmentProbeSize, 0), layoutDirection).x
    return when {
        x <= 0f -> if (layoutDirection == LayoutDirection.Ltr) {
            PopupHorizontalAlignment.Start
        } else {
            PopupHorizontalAlignment.End
        }
        x >= AlignmentProbeSize -> if (layoutDirection == LayoutDirection.Ltr) {
            PopupHorizontalAlignment.End
        } else {
            PopupHorizontalAlignment.Start
        }
        else -> PopupHorizontalAlignment.Auto
    }
}
