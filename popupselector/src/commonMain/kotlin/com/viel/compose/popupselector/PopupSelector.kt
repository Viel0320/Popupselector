package com.viel.compose.popupselector

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.viel.compose.popupselector.PopupDefaults.colors
import com.viel.compose.popupselector.PopupDefaults.style

/**
 * One popup option.
 *
 * @param key Stable identity for the option. Used for list diffing and as the default selection key.
 * @param enabled Whether the option can be selected. Disabled rows are rendered dimmed and reject clicks.
 * @param count Optional trailing slot, typically a badge or count. Also [RowScope] scoped.
 * @param content The primary row content, scoped to a [RowScope] so it can use `weight` and `align`.
 */
@Stable
data class PopupItem(
    val key: Any? = null,
    val enabled: Boolean = true,
    val count: (@Composable RowScope.() -> Unit)? = null,
    val content: @Composable RowScope.() -> Unit,
)

/**
 * Convenience builder for the common "label + optional count" row, such as "All 75".
 *
 * @param key Stable identity for the option.
 * @param label The row label.
 * @param count Optional trailing count rendered in the `count` slot.
 * @param enabled Whether the option can be selected.
 * @param textStyle Overrides the ambient text style for the label.
 * @param countTextStyle Overrides the ambient text style for the count. Falls back to [textStyle].
 */
fun textPopupItem(
    key: Any,
    label: String,
    count: Int? = null,
    enabled: Boolean = true,
    textStyle: TextStyle? = null,
    countTextStyle: TextStyle? = null,
): PopupItem = PopupItem(
    key = key,
    enabled = enabled,
    content = {
        Text(
            text = label,
            style = textStyle ?: LocalTextStyle.current,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
    },
    count = count?.let { value ->
        {
            Text(
                text = value.toString(),
                style = countTextStyle ?: textStyle ?: LocalTextStyle.current,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
            )
        }
    },
)

/**
 * Foreground content color roles shared across the trigger and expanded rows.
 *
 * Container fills, borders, and surface opacity belong to [PopupSurface].
 *
 * @param content Default content color for the collapsed trigger, chevron, and unselected rows.
 * @param activeContent Content color of the selected row in the expanded panel — the selected
 *   counterpart of [content]. The whole row content (label and count slot) resolves against it
 *   through `LocalContentColor`. [Color.Unspecified] falls back to [content].
 *   `PopupDefaults.colors()` resolves the default to `MaterialTheme.colorScheme.primary`.
 */
@Stable
data class PopupColors(
    val content: Color,
    val activeContent: Color = Color.Unspecified,
)

/** Default spring driving the morph animation and the staggered row reveal. */
private val DefaultMorphAnimationSpec: AnimationSpec<Float> = spring(
    dampingRatio = 0.9f,
    stiffness = Spring.StiffnessMediumLow,
)

/** Fallback spring for the collapsed anchor's size changes when [PopupStyle.animationSpec] is custom. */
private val DefaultMorphSizeAnimationSpec: FiniteAnimationSpec<IntSize> = spring(
    dampingRatio = 0.9f,
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = IntSize.VisibilityThreshold,
)

/**
 * Derives a matching [IntSize] spec from [PopupStyle.animationSpec] so the collapsed trigger's
 * resize animation stays in lockstep with the morph animation and stops at integer-pixel bounds.
 */
internal fun deriveSizeAnimationSpec(
    spec: AnimationSpec<Float>,
): FiniteAnimationSpec<IntSize> = when (spec) {
    is SpringSpec<Float> -> spring(
        dampingRatio = spec.dampingRatio,
        stiffness = spec.stiffness,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )
    is TweenSpec<Float> -> tween(
        durationMillis = spec.durationMillis,
        delayMillis = spec.delay,
        easing = spec.easing,
    )
    is SnapSpec<Float> -> snap(delayMillis = spec.delay)
    else -> DefaultMorphSizeAnimationSpec
}

/**
 * Visual configuration shared by the collapsed anchor and the expanded panel.
 *
 * @param colors Foreground content color roles. The only required parameter: theme-dependent
 *  defaults resolve in [PopupDefaults.style] against the current `MaterialTheme`, which a plain
 *  constructor cannot do.
 * @param metrics Sizing and spacing values.
 * @param timing Morph animation thresholds and stagger constants.
 * @param textStyle Optional typography style for labels. Defaults to the ambient [LocalTextStyle].
 * @param animationSpec Main morph and reveal animation specification. Also drives the collapsed
 *  anchor's size animation so both layers move with the same physics.
 * @param autoMarquee Whether option rows overflowing their container scroll with a marquee.
 *
 * Note on equality: [animationSpec] has no structural equals implementation, so two structurally
 * identical styles never compare equal. Read individual fields into `remember` keys instead of
 * keying on a `PopupStyle` instance.
 */
@Stable
data class PopupStyle(
    val colors: PopupColors,
    val metrics: PopupMetrics = PopupMetrics.Default,
    val timing: PopupTiming = PopupTiming(),
    val textStyle: TextStyle? = null,
    val animationSpec: AnimationSpec<Float> = DefaultMorphAnimationSpec,
    val autoMarquee: Boolean = true,
)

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
        materialKey: Any? = null,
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

/**
 * State holder for [PopupSelector] controlling expansion and selection.
 *
 * Use [rememberPopupSelectorState] to create and remember an instance.
 *
 * @param initialExpanded Initial expanded state of the selector.
 * @param initialSelectedIndex Initial index of the selected option, or null if none is selected.
 */
@Stable
class PopupSelectorState(
    initialExpanded: Boolean = false,
    initialSelectedIndex: Int? = null,
) {
    var expanded: Boolean by mutableStateOf(initialExpanded)
    var selectedIndex: Int? by mutableStateOf(initialSelectedIndex)

    fun expand() {
        expanded = true
    }

    fun collapse() {
        expanded = false
    }

    fun toggle() {
        expanded = !expanded
    }

    /**
     * Selects the option at [index] and collapses the selector.
     *
     * The index is stored as given; an out-of-bounds index does not throw, but the collapsed
     * trigger will not display any selected option until a valid index is selected.
     */
    fun select(index: Int) {
        selectedIndex = index
        collapse()
    }

    companion object {
        val Saver: Saver<PopupSelectorState, Any> = listSaver(
            save = { listOf(it.expanded, it.selectedIndex) },
            restore = {
                PopupSelectorState(
                    initialExpanded = it[0] as Boolean,
                    initialSelectedIndex = it[1] as? Int,
                )
            },
        )
    }
}

/**
 * Creates and remembers a [PopupSelectorState] with [rememberSaveable].
 *
 * @param initialExpanded Initial expanded state of the selector.
 * @param initialSelectedIndex Initial index of the selected option, or null if none is selected.
 */
@Composable
fun rememberPopupSelectorState(
    initialExpanded: Boolean = false,
    initialSelectedIndex: Int? = null,
): PopupSelectorState = rememberSaveable(saver = PopupSelectorState.Saver) {
    PopupSelectorState(
        initialExpanded = initialExpanded,
        initialSelectedIndex = initialSelectedIndex,
    )
}

/**
 * A fluid popup selector that morphs between a collapsed button and an expanded floating panel,
 * driven by a [PopupSelectorState].
 *
 * @param items The options to display. Supply a stable list — one built inline per recomposition
 *  re-runs the panel's section-width measurement and can make the aligned columns visibly jump.
 *  `remember` the list, as the demo app does.
 * @param modifier Modifier for the root container.
 * @param state State holder controlling the expanded state and selected index.
 * @param onSelect Optional callback invoked when an option is selected.
 * @param style Visual configuration: metrics, timing, colors, typography and animation specs.
 * @param layout Layout configuration: width strategy, max height, vertical and horizontal
 *  placement, and host policy.
 * @param surface Container shell configuration owning background, corners, clipping, shadow,
 *  border, and material effects (such as blur) for both collapsed and expanded states.
 * @param collapsedContent Optional custom content for the collapsed button. When null, the
 *  selected option's content is shown instead. Last so it can be passed as a trailing lambda.
 */
@Composable
fun PopupSelector(
    items: List<PopupItem>,
    modifier: Modifier = Modifier,
    state: PopupSelectorState = rememberPopupSelectorState(),
    onSelect: ((index: Int) -> Unit)? = null,
    style: PopupStyle = style(),
    layout: PopupLayout = PopupLayout(),
    surface: PopupSurface = PopupDefaults.surface(),
    collapsedContent: (@Composable RowScope.() -> Unit)? = null,
) {
    PopupSelector(
        items = items,
        expanded = state.expanded,
        onExpandedChange = { state.expanded = it },
        onSelect = { index ->
            state.select(index)
            onSelect?.invoke(index)
        },
        modifier = modifier,
        selectedIndex = state.selectedIndex,
        style = style,
        layout = layout,
        surface = surface,
        collapsedContent = collapsedContent,
    )
}

/**
 * A fluid popup selector that morphs between a collapsed button and an expanded floating panel.
 *
 * @param items The options to display. Supply a stable list — one built inline per recomposition
 *  re-runs the panel's section-width measurement and can make the aligned columns visibly jump.
 *  `remember` the list, as the demo app does.
 * @param expanded Whether the popup is currently expanded.
 * @param onExpandedChange Called when the expansion state changes.
 * @param onSelect Called with the index of the selected option.
 * @param modifier Modifier for the root container.
 * @param selectedIndex Index of the currently selected option, or null if none.
 * @param style Visual configuration: metrics, timing, colors, typography and animation specs.
 * @param layout Layout configuration: width strategy, max height, vertical and horizontal
 *  placement, and host policy.
 * @param surface Container shell configuration owning background, corners, clipping, shadow,
 *  border, and material effects (such as blur) for both collapsed and expanded states.
 * @param collapsedContent Optional custom content for the collapsed button. When null, the
 *  selected option's content is shown instead. Last so it can be passed as a trailing lambda.
 */
@Composable
fun PopupSelector(
    items: List<PopupItem>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedIndex: Int? = null,
    style: PopupStyle = style(),
    layout: PopupLayout = PopupLayout(),
    surface: PopupSurface = PopupDefaults.surface(),
    collapsedContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val safeSelectedIndex = selectedIndex?.takeIf { it in items.indices }

    val morph = rememberMorphState(expanded)
    val anchorFocusRequester = remember { FocusRequester() }
    var wasExpanded by remember { mutableStateOf(expanded) }
    // Read through rememberUpdatedState rather than keying the effect on the spec: AnimationSpec
    // has no structural equality, and callers commonly build their style inline, so a spec key
    // would restart the morph on every recomposition.
    val currentAnimationSpec by rememberUpdatedState(style.animationSpec)
    LaunchedEffect(expanded) {
        val shouldRestoreFocus = wasExpanded && !expanded
        wasExpanded = expanded
        morph.animateTo(
            target = if (expanded) 1f else 0f,
            animationSpec = currentAnimationSpec,
        )
        if (shouldRestoreFocus && morph.panelHasFocus) {
            anchorFocusRequester.requestFocus()
        }
    }

    val anchorHolder = remember { AnchorBoundsHolder() }
    SideEffect {
        anchorHolder.observeInComposition = expanded
        if (expanded) {
            anchorHolder.syncObserved()
        }
    }

    val overlayOwner = remember { Any() }
    val sectionCache = remember { SectionWidthsCache() }
    val prewarmBridge = remember(anchorHolder) { PrewarmBridge { anchorHolder.current.topLeft } }
    val prewarmIntentHandler = remember(prewarmBridge) { { prewarmBridge.onIntent() } }

    // Stabilized callbacks: a caller passing fresh lambdas every recomposition must not force the
    // panel context (and with it the whole host chain) to rebuild.
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnExpandedChange by rememberUpdatedState(onExpandedChange)
    val selectHandler = remember { { index: Int -> currentOnSelect(index) } }
    val dismissHandler = remember { { currentOnExpandedChange(false) } }

    val contentScope: @Composable () -> Unit = {
        val targetOverlayHost = layout.host.resolveOverlayHost(LocalPopupOverlayHost.current)
        // Short-circuit on morph.isVisible first so closed selectors never subscribe to isReady on
        // initial composition, avoiding a redundant post-layout recomposition pass.
        val panelMounted = morph.isVisible && anchorHolder.isReady
        val prewarmSignature = if (targetOverlayHost != null) prewarmSignatureOf(surface) else null
        if (targetOverlayHost != null && prewarmSignature != null) {
            if (morph.isVisible) {
                if (!targetOverlayHost.prewarm.isWarmed(prewarmSignature)) {
                    SideEffect {
                        targetOverlayHost.prewarm.markWarmed(prewarmSignature)
                    }
                }
            } else {
                val capturedContext = PopupContentContext.capture()
                SideEffect {
                    prewarmBridge.bind(
                        host = targetOverlayHost,
                        signature = prewarmSignature,
                        surface = surface,
                        contentContext = capturedContext,
                    )
                }
            }
        }

        Box(
            modifier = modifier,
            propagateMinConstraints = true,
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        // Short-circuit before hasOwner so closed selectors do not subscribe to
                        // overlay host entries and invalidate when sibling popups open.
                        alpha = if (
                            panelMounted &&
                                morph.isVisible &&
                                (targetOverlayHost == null || targetOverlayHost.hasOwner(overlayOwner))
                        ) {
                            0f
                        } else {
                            1f
                        }
                    },
                propagateMinConstraints = true,
            ) {
                CollapsedAnchor(
                    items = items,
                    selectedIndex = safeSelectedIndex,
                    collapsedContent = collapsedContent,
                    style = style,
                    expanded = expanded,
                    surface = surface,
                    focusRequester = anchorFocusRequester,
                    onClick = { onExpandedChange(!expanded) },
                    onPrewarmIntent = if (prewarmSignature != null) prewarmIntentHandler else null,
                    onVisualBoundsMeasured = anchorHolder::update,
                )
            }

            if (panelMounted) {
                val contentContext = PopupContentContext.capture()
                val context = remember(
                    items,
                    safeSelectedIndex,
                    morph,
                    style.colors,
                    style.metrics,
                    style.timing,
                    style.textStyle,
                    style.autoMarquee,
                    layout,
                    contentContext,
                    surface,
                    overlayOwner,
                    sectionCache,
                    anchorHolder,
                    selectHandler,
                    dismissHandler,
                ) {
                    PanelContext(
                        items = items,
                        selectedIndex = safeSelectedIndex,
                        morph = morph,
                        style = style,
                        layout = layout,
                        contentContext = contentContext,
                        surface = surface,
                        overlayOwner = overlayOwner,
                        sectionCache = sectionCache,
                        liveAnchor = anchorHolder.provider,
                        onSelect = selectHandler,
                        onDismiss = dismissHandler,
                    )
                }
                PopupPanelHost(
                    expanded = expanded,
                    anchor = anchorHolder.anchorFor(expanded),
                    overlayHost = targetOverlayHost,
                    context = context,
                )
            }
        }
    }

    if (style.textStyle != null) {
        ProvideTextStyle(style.textStyle, content = contentScope)
    } else {
        contentScope()
    }
}

/**
 * Non-snapshot holder forwarding the latest call-site prewarm inputs to [PopupPrewarmCoordinator]
 * on trigger interaction without recomposing [PopupSelector].
 */
private class PrewarmBridge(
    private val anchorOrigin: () -> Offset,
) {
    private var host: PopupOverlayHostState? = null
    private var signature: PrewarmSignature? = null
    private var surface: PopupSurface? = null
    private var contentContext: PopupContentContext? = null

    fun bind(
        host: PopupOverlayHostState,
        signature: PrewarmSignature,
        surface: PopupSurface,
        contentContext: PopupContentContext,
    ) {
        this.host = host
        this.signature = signature
        this.surface = surface
        this.contentContext = contentContext
    }

    fun onIntent() {
        val targetHost = host ?: return
        val sig = signature ?: return
        val targetSurface = surface ?: return
        val context = contentContext ?: return
        targetHost.prewarm.request(
            signature = sig,
            surface = targetSurface,
            contentContext = context,
            anchorOrigin = anchorOrigin,
        )
    }
}

/**
 * Holds the collapsed trigger's window-space bounds without scheduling recomposition on scroll or
 * collapse-resize frames.
 *
 * Snapshot state is reserved strictly for initial readiness ([isReady]) and open-panel tracking
 * ([observedRect] while [observeInComposition] is true). While closed or collapsing, layout updates
 * mutate only the plain [current] field read directly in the `Layout` phase via [provider].
 */
@Stable
internal class AnchorBoundsHolder {
    var current: Rect = Rect.Zero
        private set

    var isReady: Boolean by mutableStateOf(false)
        private set

    var observedRect: Rect by mutableStateOf(Rect.Zero)
        private set

    var observeInComposition: Boolean = false

    val provider: () -> Rect = { current }

    fun update(rect: Rect) {
        current = rect
        if (!isReady) {
            observedRect = rect
            isReady = true
        } else if (observeInComposition && observedRect != rect) {
            observedRect = rect
        }
    }

    fun syncObserved() {
        if (isReady && observedRect != current) {
            observedRect = current
        }
    }

    /**
     * Returns the anchor rect for composition: subscribes to [observedRect] while open, and reads
     * [current] directly so reopening after a closed-state scroll sees fresh bounds before the
     * commit-phase [SideEffect] sync runs.
     */
    fun anchorFor(expanded: Boolean): Rect {
        val observed = observedRect
        return if (expanded) current else observed
    }
}

/**
 * Tracks the collapsed surface bounds in window coordinates.
 *
 * Measured from the unclipped layout bounds ([positionInWindow] + size) rather than
 * [androidx.compose.ui.layout.boundsInWindow], which reports the visible slice when the chip sticks
 * out of the window or sits under a clipping ancestor.
 */
internal fun Modifier.trackAnchorBounds(onMeasured: (Rect) -> Unit): Modifier =
    this.onGloballyPositioned { coordinates ->
        val position = coordinates.positionInWindow()
        val size = coordinates.size
        onMeasured(
            Rect(
                left = position.x,
                top = position.y,
                right = position.x + size.width,
                bottom = position.y + size.height,
            ),
        )
    }
