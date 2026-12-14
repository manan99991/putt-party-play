package com.handytools.app.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow

/**
 * Swipe to select (Manan's rule: anywhere several things can be picked, drag across them instead of tapping each one;
 * the iPhone's DragToSelect). Touch and hold a row, then slide over the others: they all take the first row's new state.
 * The list keeps scrolling normally; only a hold starts the drag.
 */
class DragSelect(val isOn: (String) -> Boolean, val set: (String, Boolean) -> Unit) {
    internal val rows = HashMap<String, Rect>()
    internal var origin = Offset.Zero
    internal var mode = true
    internal var last: String? = null
    internal fun hit(p: Offset): String? = rows.entries.firstOrNull { it.value.contains(p) }?.key
}

@Composable
fun rememberDragSelect(isOn: (String) -> Boolean, set: (String, Boolean) -> Unit): DragSelect = remember { DragSelect(isOn, set) }

/** On the column that holds the rows. */
fun Modifier.dragSelectArea(s: DragSelect): Modifier = this
    .onGloballyPositioned { s.origin = it.positionInWindow() }
    .pointerInput(s) {
        detectDragGesturesAfterLongPress(
            onDragStart = { off ->
                val id = s.hit(s.origin + off)
                if (id != null) { s.mode = !s.isOn(id); s.last = id; s.set(id, s.mode) }
            },
            onDrag = { change, _ ->
                val id = s.hit(s.origin + change.position)
                if (id != null && id != s.last) { s.last = id; s.set(id, s.mode) }
            },
            onDragEnd = { s.last = null },
            onDragCancel = { s.last = null },
        )
    }

/** On each row, with its id. */
fun Modifier.dragSelectRow(s: DragSelect, id: String): Modifier = this.onGloballyPositioned { s.rows[id] = it.boundsInWindow() }
