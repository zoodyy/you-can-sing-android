package net.youcansing.learn2sing.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.i18n.L
import kotlin.math.abs
import kotlin.math.roundToInt

private val actionWidth = 80.dp

/**
 * A row with one destructive action behind its trailing edge, as SwiftUI's `.swipeActions`
 * / `.onDelete`: swipe a little to reveal the button, or all the way across to run it.
 */
@Composable
fun SwipeActionRow(
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = L("Delete"),
    icon: ImageVector = Icons.Filled.Delete,
    color: Color = palette.destructive,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val actionPx = with(density) { actionWidth.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Trailing is negative in left-to-right layouts and positive in right-to-left ones.
    val direction = if (rtl) 1f else -1f
    val offset = remember { Animatable(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    val scope = rememberCoroutineScope()
    val currentAction by rememberUpdatedState(onAction)
    fun close() { scope.launch { offset.animateTo(0f) } }
    fun run() {
        scope.launch { offset.animateTo(0f) }
        currentAction()
    }

    Box(modifier.fillMaxWidth().onSizeChanged { width = it.width.toFloat() }) {
        if (offset.value != 0f) {
            Row(Modifier.matchParentSize()) {
                Spacer(Modifier.weight(1f))
                Column(
                    Modifier.width(with(density) { abs(offset.value).toDp() }).fillMaxHeight()
                        .background(color).clickable { run() },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Text(title, style = TextStyles.caption, color = Color.White, maxLines = 1)
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .fillMaxWidth()
                .background(palette.cell)
                .pointerInput(rtl) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val distance = abs(offset.value)
                            scope.launch {
                                when {
                                    distance > width * 0.55f -> run()
                                    distance > actionPx * 0.6f -> offset.animateTo(direction * actionPx)
                                    else -> offset.animateTo(0f)
                                }
                            }
                        },
                        onDragCancel = { close() },
                    ) { change, amount ->
                        val next = offset.value + amount
                        val clamped = if (next * direction < 0) 0f else next.coerceIn(-width, width)
                        change.consume()
                        scope.launch { offset.snapTo(clamped) }
                    }
                },
        ) {
            content()
            // While the action shows, a tap on the row only puts it back.
            if (offset.value != 0f) {
                Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null) { close() })
            }
        }
    }
}
