package net.youcansing.learn2sing.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.max
import kotlin.math.min

/**
 * Press and hold anything with this to read what it does — the iOS app's `.explain` /
 * `.settingHelp`: after 0.4 s a bubble with `text` opens next to it, and the press is
 * kept from also counting as a tap. A tap anywhere closes the bubble.
 */
fun Modifier.explain(text: String?, enabled: Boolean = true): Modifier = if (text == null || !enabled) this else composed {
    var bounds by remember { mutableStateOf(IntRect.Zero) }
    val haptics = LocalHapticFeedback.current
    val slop = LocalViewConfiguration.current.touchSlop
    val bubble = this
        .onGloballyPositioned {
            val p = it.positionInWindow()
            bounds = IntRect(IntOffset(p.x.toInt(), p.y.toInt()), it.size)
        }
        .semantics { onLongClick(label = text) { HelpCenter.show(text, bounds); true } }
        .pointerInput(text) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val start = down.position
                val released: Boolean? = withTimeoutOrNull(400L) {
                    var done = false
                    while (!done) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        done = change == null || change.changedToUp() ||
                            (change.position - start).getDistance() > slop
                    }
                    true
                }
                if (released != null) return@awaitEachGesture
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                HelpCenter.show(text, bounds)
                // Swallow the rest of this press so it doesn't also tap what it is on.
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                    if (event.changes.all { !it.pressed }) break
                }
            }
        }
    bubble
}

/** The one help bubble on screen, shown by the root of the UI (see `HelpBubbleHost`). */
object HelpCenter {
    class Bubble(val text: String, val anchor: IntRect)

    var bubble by mutableStateOf<Bubble?>(null)
        private set

    fun show(text: String, anchor: IntRect) {
        bubble = Bubble(text, anchor)
    }

    fun dismiss() {
        bubble = null
    }
}

@Composable
fun HelpBubbleHost() {
    val bubble = HelpCenter.bubble ?: return
    HelpBubble(bubble.text, bubble.anchor) { HelpCenter.dismiss() }
}

/** A help bubble shown above or below `anchor` (window coordinates). */
@Composable
fun HelpBubble(text: String, anchor: IntRect, width: Dp = 260.dp, onDismiss: () -> Unit) {
    val margin = with(LocalDensity.current) { 8.dp.roundToPx() }
    Popup(
        popupPositionProvider = object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
                                           layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val x = min(max(margin, anchor.center.x - popupContentSize.width / 2),
                    windowSize.width - popupContentSize.width - margin)
                val below = anchor.bottom + margin
                val y = if (below + popupContentSize.height <= windowSize.height - margin) below
                else max(margin, anchor.top - margin - popupContentSize.height)
                return IntOffset(x, y)
            }
        },
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Box(
            Modifier
                .widthIn(max = width + 32.dp)
                .shadow(12.dp, RoundedCornerShape(14.dp))
                .background(palette.elevated, RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Text(text, style = TextStyles.callout, color = palette.label)
        }
    }
}

/** A position in window coordinates for a bubble to point at. */
fun IntRect.Companion.around(offset: Offset, size: IntSize = IntSize.Zero) =
    IntRect(IntOffset(offset.x.toInt(), offset.y.toInt()), size)
