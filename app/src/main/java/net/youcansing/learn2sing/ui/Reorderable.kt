package net.youcansing.learn2sing.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/** Drag-to-reorder for a run of rows in a LazyColumn — SwiftUI's `.onMove` in edit mode:
 *  each row carries a handle, and dragging it moves the row past its neighbours. */
@Stable
class ReorderState(val listState: LazyListState) {
    var draggedKey by mutableStateOf<Any?>(null)
        internal set
    internal var delta by mutableFloatStateOf(0f)

    fun translation(key: Any): Float = if (draggedKey == key) delta else 0f
}

@Composable
fun rememberReorderState(listState: LazyListState) = remember(listState) { ReorderState(listState) }

/** The rows, each given the modifier its drag handle takes. `onMove(from, to)` moves the
 *  item at `from` to index `to` of the list (the list must update straight away). */
fun <T> LazyListScope.reorderableItems(
    state: ReorderState,
    items: List<T>,
    key: (T) -> Any,
    onMove: (Int, Int) -> Unit,
    onDragEnd: () -> Unit = {},
    content: @Composable (index: Int, item: T, handle: Modifier, isDragging: Boolean) -> Unit,
) {
    items.forEachIndexed { index, item ->
        val itemKey = key(item)
        this.item(key = itemKey) {
            val currentItems by rememberUpdatedState(items)
            val currentMove by rememberUpdatedState(onMove)
            val currentEnd by rememberUpdatedState(onDragEnd)
            val haptics = LocalHapticFeedback.current
            val density = LocalDensity.current
            val dragging = state.draggedKey == itemKey
            val handle = Modifier.pointerInput(itemKey) {
                detectDragGestures(
                    onDragStart = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        state.draggedKey = itemKey
                        state.delta = 0f
                    },
                    onDragEnd = {
                        state.draggedKey = null
                        state.delta = 0f
                        currentEnd()
                    },
                    onDragCancel = {
                        state.draggedKey = null
                        state.delta = 0f
                        currentEnd()
                    },
                ) { change, amount ->
                    change.consume()
                    state.delta += amount.y
                    val list = currentItems
                    val from = list.indexOfFirst { key(it) == itemKey }
                    if (from < 0) return@detectDragGestures
                    val info = state.listState.layoutInfo.visibleItemsInfo
                    val mine = info.firstOrNull { it.key == itemKey } ?: return@detectDragGestures
                    if (state.delta > 0 && from + 1 < list.size) {
                        val next = info.firstOrNull { it.key == key(list[from + 1]) }
                        if (next != null && state.delta > next.size / 2f) {
                            currentMove(from, from + 1)
                            state.delta -= next.size
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    } else if (state.delta < 0 && from > 0) {
                        val previous = info.firstOrNull { it.key == key(list[from - 1]) }
                        if (previous != null && -state.delta > previous.size / 2f) {
                            currentMove(from, from - 1)
                            state.delta += previous.size
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                    @Suppress("UNUSED_EXPRESSION") mine
                }
            }
            val layer = Modifier
                .zIndex(if (dragging) 1f else 0f)
                .graphicsLayer {
                    translationY = state.translation(itemKey)
                    if (dragging) {
                        shadowElevation = with(density) { 8.dp.toPx() }
                    }
                }
            androidx.compose.foundation.layout.Box(layer) {
                content(index, item, handle, dragging)
            }
        }
    }
}

/** The ≡ grip at the end of a reorderable row. */
@Composable
fun DragHandle(modifier: Modifier) {
    Icon(Icons.Filled.DragHandle, null, tint = palette.tertiaryLabel, modifier = modifier.size(24.dp))
}
