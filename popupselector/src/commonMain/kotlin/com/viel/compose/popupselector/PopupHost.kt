package com.viel.compose.popupselector

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/**
 * Where the expanded popup panel is hosted and rendered.
 *
 * - [Overlay] *(default)* draws inside the current window. It shares the drawing tree with the
 *   underlying content, which is what makes background sampling possible.
 * - [Window] uses a system-level popup. It escapes any parent clipping with no setup required,
 *   but lives in a separate window and therefore cannot sample the pixels behind it. Effects that
 *   need background sampling (such as blur) will not work in this mode.
 *
 * [Overlay] with a null [hostState] and no ambient [LocalPopupOverlayHost] falls back to [Window],
 * so the default `PopupHostPolicy.Overlay()` works with zero configuration.
 */
sealed interface PopupHostPolicy {
    /**
     * Hosts the expanded surface in an in-window [PopupOverlayHost].
     *
     * @param hostState Explicit host state. When null, [LocalPopupOverlayHost] is used; when that
     *  is also absent, the panel falls back to [Window].
     */
    data class Overlay(val hostState: PopupOverlayHostState? = null) : PopupHostPolicy

    /** Hosts the expanded surface in a system-level popup window. */
    data object Window : PopupHostPolicy
}

/** Resolves the effective in-window overlay host, or null when the panel should use a window popup. */
internal fun PopupHostPolicy.resolveOverlayHost(
    ambientHost: PopupOverlayHostState?,
): PopupOverlayHostState? = when (this) {
    PopupHostPolicy.Window -> null
    is PopupHostPolicy.Overlay -> hostState ?: ambientHost
}

/**
 * State holder for [PopupOverlayHost], managing any number of concurrently active overlays.
 *
 * Each overlay registers under its own owner key, so multiple popups can be expanded at the same
 * time without overwriting one another. Overlays are drawn in registration order.
 */
@Stable
class PopupOverlayHostState {
    internal data class Entry(
        val owner: Any,
        val content: @Composable () -> Unit,
    )

    // An immutable list swapped in whole rather than a SnapshotStateList: every membership
    // change is a single state write, so a reader iterating during composition always observes
    // one consistent snapshot and never a half-applied one.
    internal var entries: List<Entry> by mutableStateOf(emptyList())
        private set

    // Ref-counted per attached selector so the root host drops keys (and any captured closures)
    // as soon as the last selector using a material leaves composition.
    private val attachedMaterialCounts = mutableMapOf<Any, Int>()
    private val warmedMaterialKeys = mutableSetOf<Any>()
    private val warmingMaterialKeys = mutableSetOf<Any>()

    /**
     * Registers or replaces the content for [owner].
     *
     * Passing null content removes the entry.
     */
    internal fun setContent(owner: Any, content: (@Composable () -> Unit)?) {
        if (content == null) {
            clearContent(owner)
            return
        }
        val entry = Entry(owner = owner, content = content)
        val current = entries
        val index = current.indexOfFirst { it.owner == owner }
        entries = if (index >= 0) {
            current.toMutableList().apply { set(index, entry) }
        } else {
            current + entry
        }
    }

    /** Whether [owner] currently has an active overlay entry in this host. */
    internal fun hasOwner(owner: Any): Boolean = entries.any { it.owner == owner }

    /** Removes the entry owned by [owner], if any. */
    internal fun clearContent(owner: Any) {
        if (entries.none { it.owner == owner }) return
        entries = entries.filterNot { it.owner == owner }
    }

    /** Retains prewarm tracking for [materialKey] while at least one selector uses it. */
    internal fun attachMaterial(materialKey: Any) {
        attachedMaterialCounts[materialKey] = (attachedMaterialCounts[materialKey] ?: 0) + 1
    }

    /** Releases prewarm tracking when a selector unmounts or switches materials. */
    internal fun detachMaterial(materialKey: Any) {
        val remaining = (attachedMaterialCounts[materialKey] ?: 0) - 1
        if (remaining > 0) {
            attachedMaterialCounts[materialKey] = remaining
        } else {
            attachedMaterialCounts.remove(materialKey)
            warmingMaterialKeys.remove(materialKey)
            warmedMaterialKeys.remove(materialKey)
        }
    }

    /** Whether [materialKey] has already completed warming in this host. */
    internal fun isMaterialWarmed(materialKey: Any): Boolean = materialKey in warmedMaterialKeys

    /** Records [materialKey] as already warmed (e.g. when a real panel mounts first). */
    internal fun markMaterialWarmed(materialKey: Any) {
        warmingMaterialKeys.remove(materialKey)
        if (materialKey in attachedMaterialCounts) {
            warmedMaterialKeys.add(materialKey)
        }
    }

    /** Claims prewarm ownership for [materialKey]; false when already warmed or in progress. */
    internal fun tryBeginPrewarm(materialKey: Any): Boolean =
        materialKey !in warmedMaterialKeys && warmingMaterialKeys.add(materialKey)

    /** Marks prewarming complete only if the claim is still active and attached. */
    internal fun finishPrewarm(materialKey: Any) {
        if (warmingMaterialKeys.remove(materialKey) && materialKey in attachedMaterialCounts) {
            warmedMaterialKeys.add(materialKey)
        }
    }

    /** Releases an unfinished prewarm claim if the owning selector unmounts mid-warm. */
    internal fun cancelPrewarm(materialKey: Any) {
        warmingMaterialKeys.remove(materialKey)
    }
}

/** Creates and remembers a [PopupOverlayHostState]. */
@Composable
fun rememberPopupOverlayHostState(): PopupOverlayHostState = remember { PopupOverlayHostState() }

/** Ambient composition local providing the nearest [PopupOverlayHostState]. */
val LocalPopupOverlayHost: ProvidableCompositionLocal<PopupOverlayHostState?> = compositionLocalOf { null }

/**
 * Container placed at the top of a layout to host in-window popup overlays.
 *
 * Every registered overlay is composed as a sibling, so a popup can visually escape the bounds of
 * its anchor's parent while still sharing the window's drawing tree.
 *
 * @param modifier Modifier applied to the host container.
 * @param state Host state to observe. Defaults to [LocalPopupOverlayHost.current] if present.
 */
@Composable
fun PopupOverlayHost(
    modifier: Modifier = Modifier,
    state: PopupOverlayHostState? = LocalPopupOverlayHost.current,
) {
    val entries = state?.entries?.takeIf { it.isNotEmpty() } ?: return

    Box(
        modifier = modifier.fillMaxSize(),
        propagateMinConstraints = false,
    ) {
        // Key each overlay by its owner rather than by position so independent unregistrations
        // never hand a removed overlay's remembered state slot to its neighbour mid-flight.
        entries.forEach { entry ->
            key(entry.owner) {
                Box(modifier = Modifier.fillMaxSize()) {
                    entry.content()
                }
            }
        }
    }
}

/**
 * Convenience root container that creates and provides a [PopupOverlayHostState], placing a
 * [PopupOverlayHost] above [content].
 *
 * Wrap your screen in this to enable in-window hosting for every [PopupSelector] inside it.
 *
 * The container must sit at the window's root and fill the window (as it does by default):
 * panel geometry is resolved in window coordinates, so hosting overlays inside a padded or
 * otherwise offset container would shift every panel — and its full-screen dismiss scrim —
 * by the container's own offset relative to the window origin.
 *
 * @param modifier Modifier applied to the root container.
 * @param state Host state to manage overlays. Defaults to a remembered state.
 * @param content The underlying application or screen layout content.
 */
@Composable
fun PopupOverlayContainer(
    modifier: Modifier = Modifier,
    state: PopupOverlayHostState = rememberPopupOverlayHostState(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalPopupOverlayHost provides state) {
        Box(modifier = modifier, propagateMinConstraints = true) {
            content()
            PopupOverlayHost(state = state)
        }
    }
}
