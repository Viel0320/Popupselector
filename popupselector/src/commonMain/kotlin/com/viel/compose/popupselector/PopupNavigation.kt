package com.viel.compose.popupselector

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Index the keyboard cursor should move to, or null if the key was not handled.
 *
 * Only enabled options can receive the cursor, so disabled rows are skipped rather than trapping
 * focus on a row the user cannot activate.
 */
internal fun nextFocusIndex(
    items: List<PopupItem>,
    from: Int,
    moveDown: Boolean,
): Int? {
    if (items.isEmpty()) return null
    val step = if (moveDown) 1 else -1
    // Out-of-range starting indices (e.g. -1 when nothing is selected) enter from the leading or
    // trailing end so arrow-up lands on the last enabled item instead of skipping it.
    var index = if (from in items.indices) from else if (moveDown) -1 else items.size
    repeat(items.size) {
        index = (index + step + items.size) % items.size
        if (items[index].enabled) return index
    }
    return null
}

/**
 * The option list's keyboard cursor, independent of the selection so arrow keys can preview
 * without committing.
 *
 * Without a selection the cursor does not exist until an arrow key is pressed — a hidden but
 * active cursor would let Enter commit a row nothing indicates. Arrow-down then lands on the
 * first enabled item, arrow-up on the last.
 */
@Stable
internal class PopupKeyboardCursor(items: List<PopupItem>, selectedIndex: Int?) {
    var index: Int by mutableIntStateOf(
        selectedIndex?.takeIf { it in items.indices && items[it].enabled } ?: -1,
    )
        private set

    /** Whether the user has moved the cursor with the keyboard, making the highlight visible. */
    var engaged: Boolean by mutableStateOf(false)
        private set

    /** Moves the cursor one step, skipping disabled rows; null when it cannot move. */
    fun move(items: List<PopupItem>, moveDown: Boolean): Int? {
        val next = nextFocusIndex(items, index, moveDown) ?: return null
        index = next
        engaged = true
        return next
    }

    /** The row Enter/Space would commit, or null when nothing enabled sits under the cursor. */
    fun activatable(items: List<PopupItem>): Int? =
        index.takeIf { it in items.indices && items[it].enabled }
}
