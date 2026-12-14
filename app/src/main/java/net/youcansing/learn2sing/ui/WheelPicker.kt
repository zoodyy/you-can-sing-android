package net.youcansing.learn2sing.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlin.math.abs

private val wheelRowHeight = 36.dp
private const val wheelVisibleRows = 5

/**
 * A wheel of values, the iOS wheel picker: the row in the middle band is the one chosen,
 * and `onSelect` hears it each time the wheel comes to rest on a new one.
 */
@Composable
fun <T> WheelPicker(values: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier,
                    visibleRows: Int = wheelVisibleRows) {
    val initial = values.indexOf(selected).coerceAtLeast(0)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = initial)
    val fling = rememberSnapFlingBehavior(state)
    val centred by remember { derivedStateOf { state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > 0) 1 else 0 } }
    val currentValues by rememberUpdatedState(values)
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }
            .filter { !it }
            .collect {
                val list = currentValues
                if (list.isEmpty()) return@collect
                val index = state.firstVisibleItemIndex.coerceIn(0, list.lastIndex)
                if (list[index] != currentSelected) currentOnSelect(list[index])
            }
    }
    // A value set from outside, by another wheel or a reset, turns the wheel to it.
    LaunchedEffect(selected, values.size) {
        val target = values.indexOf(selected)
        if (target >= 0 && !state.isScrollInProgress && (state.firstVisibleItemIndex != target || state.firstVisibleItemScrollOffset != 0)) {
            state.animateScrollToItem(target)
        }
    }
    Box(modifier.fillMaxWidth().height(wheelRowHeight * visibleRows), contentAlignment = Alignment.Center) {
        // The band the chosen row sits in.
        Box(Modifier.fillMaxWidth().height(wheelRowHeight).background(palette.tertiaryFill, RoundedCornerShape(8.dp)))
        LazyColumn(
            state = state,
            flingBehavior = fling,
            contentPadding = PaddingValues(vertical = wheelRowHeight * (visibleRows / 2)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            itemsIndexed(values) { index, value ->
                val distance = abs(index - centred)
                Box(Modifier.fillMaxWidth().height(wheelRowHeight).graphicsLayer {
                    alpha = when (distance) { 0 -> 1f; 1 -> 0.55f; else -> 0.3f }
                }, contentAlignment = Alignment.Center) {
                    Text(label(value), style = TextStyles.title3.copy(fontWeight = null), color = palette.label, textAlign = TextAlign.Center,
                        maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
