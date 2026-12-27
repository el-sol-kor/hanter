package com.moa.terminal.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/**
 * Shared state for the top-bar long-press tab gesture (SSH and SFTP tabs alike). Pointer and tab
 * bounds use window coordinates: the bar lives in a Popup window above embedded AndroidViews,
 * while the trash overlay lives in the main window, so window coordinates are the common space.
 */
@Stable
internal class TerminalTabDragState {
    var draggedId by mutableStateOf<String?>(null)
        private set
    var pointer by mutableStateOf(Offset.Zero)
        private set
    var hoverTargetId by mutableStateOf<String?>(null)
        private set
    var overTrash by mutableStateOf(false)
        private set
    var overRename by mutableStateOf(false)
        private set

    var containerOrigin by mutableStateOf(Offset.Zero)
    var trashBounds: Rect? by mutableStateOf(null)
    var renameBounds: Rect? by mutableStateOf(null)
    val tabBounds = mutableStateMapOf<String, Rect>()

    val dragging: Boolean get() = draggedId != null
    val draggedBounds: Rect? get() = draggedId?.let { tabBounds[it] }

    fun begin(id: String, pointerRoot: Offset) {
        draggedId = id
        pointer = pointerRoot
        hoverTargetId = null
        overTrash = false
        overRename = false
    }

    fun updateTabBounds(id: String, bounds: Rect) {
        val previous = tabBounds[id]
        if (previous == bounds) return
        tabBounds[id] = bounds
        if (dragging) updateDropTarget()
    }

    fun retainTabBounds(ids: Set<String>) {
        tabBounds.keys.retainAll(ids)
    }

    fun updateTrashBounds(bounds: Rect?) {
        if (trashBounds == bounds) return
        trashBounds = bounds
        if (dragging) updateDropTarget()
    }

    fun updateRenameBounds(bounds: Rect?) {
        if (renameBounds == bounds) return
        renameBounds = bounds
        if (dragging) updateDropTarget()
    }

    fun drag(delta: Offset) {
        if (!dragging) return
        pointer += delta
        updateDropTarget()
    }

    private fun updateDropTarget() {
        val id = draggedId ?: return
        overRename = renameBounds?.contains(pointer) == true
        overTrash = !overRename && trashBounds?.contains(pointer) == true
        hoverTargetId = if (overTrash || overRename) null else tabBounds.entries
            .firstOrNull { it.key != id && it.value.contains(pointer) }?.key
    }

    fun reset() {
        draggedId = null
        hoverTargetId = null
        overTrash = false
        overRename = false
        trashBounds = null
        renameBounds = null
    }
}
