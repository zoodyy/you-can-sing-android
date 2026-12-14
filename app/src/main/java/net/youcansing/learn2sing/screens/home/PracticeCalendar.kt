package net.youcansing.learn2sing.screens.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.progress.PracticeDay
import net.youcansing.learn2sing.ui.Durations
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.max
import kotlin.math.min

object PracticeCalendar {
    /** How many days the Home tab's card shows, and the Time Spent Singing screen's
     *  "Past Month". */
    const val dayCount = 30
    const val columns = 10
    const val gapRatio = 0.22f
}

/**
 * The Home tab's "Time Spent Singing" card: the last thirty days, newest first. Tap a
 * square to see the day; a double tap anywhere on the card, on its squares or around
 * them, opens the card out into a screen of its own (`onExpand`).
 */
@Composable
fun PracticeCalendarCard(days: List<PracticeDay>, goalMinutes: Int, onExpand: (() -> Unit)? = null) {
    var selected by remember { mutableStateOf<LocalDate?>(null) }
    val expand by rememberUpdatedState(onExpand)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .semantics {
                if (onExpand != null) customActions = listOf(
                    androidx.compose.ui.semantics.CustomAccessibilityAction(L("Expand Calendar")) { expand?.invoke(); true })
            }
            .pointerInput(onExpand != null) {
                if (onExpand == null) return@pointerInput
                // Watches without taking anything, so a single tap still reaches the
                // squares at once, and a scroll still scrolls.
                var lastUp = 0L
                var lastUpAt = Offset.Unspecified
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var up: PointerInputChange? = null
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.size > 1) break
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) { up = change; break }
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                    }
                    val released = up
                    if (released == null || released.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) {
                        lastUp = 0L
                        return@awaitEachGesture
                    }
                    val gap = down.uptimeMillis - lastUp
                    if (lastUp != 0L && gap in viewConfiguration.doubleTapMinTimeMillis..viewConfiguration.doubleTapTimeoutMillis &&
                        (down.position - lastUpAt).getDistance() < 100.dp.toPx()) {
                        lastUp = 0L
                        selected = null
                        expand?.invoke()
                    } else {
                        lastUp = released.uptimeMillis
                        lastUpAt = released.position
                    }
                }
            }
    ) {
        PracticeCalendarGrid(
            days, goalMinutes, selected, { selected = it },
            explain = L("One square per day, newest first. The more you practiced, the fuller the color, and a day that reached your daily practice time gets a check mark. Tap a square to see that day, or double-tap the card to see more days."),
        )
    }
}

/**
 * A square per day, newest first (top left), filled in the accent colour as far as the
 * day got towards the daily goal and ticked once it got there. The tapped day's time and
 * date show in a bubble pointing at its square; tapping it again, anywhere else, or
 * scrolling puts the bubble away.
 */
@Composable
fun PracticeCalendarGrid(
    days: List<PracticeDay>,
    goalMinutes: Int,
    selected: LocalDate?,
    onSelect: (LocalDate?) -> Unit,
    explain: String,
    modifier: Modifier = Modifier,
) {
    val goalSeconds = max(1, goalMinutes) * 60.0
    val columns = PracticeCalendar.columns
    val rows = max(1, (days.size + columns - 1) / columns)
    val ratio = (columns + (columns - 1) * PracticeCalendar.gapRatio) / (rows + (rows - 1) * PracticeCalendar.gapRatio)
    val empty = if (palette.isDark) Color(0xFF3A3A3C) else Color(0xFFE5E5EA)
    val accent = palette.accent
    val check = rememberVectorPainter(Icons.Filled.Check)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var gridBounds by remember { mutableStateOf(IntRect.Zero) }
    var dismissed by remember { mutableStateOf<Pair<LocalDate, Long>?>(null) }
    val currentSelect by rememberUpdatedState(onSelect)
    val locale = LanguageManager.language.locale
    val description = remember(days, goalSeconds, locale) {
        days.asReversed().joinToString(", ") { day ->
            day.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)) +
                " " + Durations.practice(day.seconds) + if (day.seconds >= goalSeconds) " " + L("Goal reached") else ""
        }
    }
    // The newest day takes the first place: top left, or top right in a mirrored language.
    fun place(index: Int) = days.size - 1 - index

    Canvas(
        modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .onGloballyPositioned {
                val p = it.positionInWindow()
                gridBounds = IntRect(IntOffset(p.x.toInt(), p.y.toInt()), it.size)
            }
            .semantics { contentDescription = description }
            .explain(explain)
            .pointerInput(days) {
                detectTapGestures { location ->
                    val side = size.width / (columns + (columns - 1) * PracticeCalendar.gapRatio)
                    val step = side * (1 + PracticeCalendar.gapRatio)
                    val x = if (rtl) size.width - location.x else location.x
                    val column = (x / step).toInt()
                    val row = (location.y / step).toInt()
                    val index = days.size - 1 - (row * columns + column)
                    val tapped = if (x >= 0 && column < columns && index in days.indices) days[index].date else null
                    val recent = dismissed
                    dismissed = null
                    // The bubble already pointing at this square was put away by the
                    // tap's own touch-down: this tap was meant to put it away.
                    currentSelect(if (tapped != null && recent != null && recent.first == tapped &&
                        System.currentTimeMillis() - recent.second < 600) null else tapped)
                }
            }
    ) {
        val side = size.width / (columns + (columns - 1) * PracticeCalendar.gapRatio)
        val step = side * (1 + PracticeCalendar.gapRatio)
        days.forEachIndexed { index, day ->
            val column = place(index) % columns
            val x = if (rtl) size.width - column * step - side else column * step
            val y = (place(index) / columns) * step
            val radius = CornerRadius(side * 0.24f)
            drawRoundRect(empty, Offset(x, y), Size(side, side), radius)
            val fill = min(day.seconds / goalSeconds, 1.0).toFloat()
            if (fill > 0) drawRoundRect(accent.copy(alpha = fill), Offset(x, y), Size(side, side), radius)
            if (day.seconds >= goalSeconds) {
                val glyph = side * 0.62f
                translate(x + (side - glyph) / 2, y + (side - glyph) / 2) {
                    with(check) { draw(Size(glyph, glyph), colorFilter = ColorFilter.tint(Color.White)) }
                }
            }
        }
    }

    val index = days.indexOfFirst { it.date == selected }
    if (index >= 0) {
        val day = days[index]
        val density = LocalDensity.current
        val width = gridBounds.width.toFloat()
        val side = width / (columns + (columns - 1) * PracticeCalendar.gapRatio)
        val step = side * (1 + PracticeCalendar.gapRatio)
        val column = place(index) % columns
        val squareX = gridBounds.left + (if (rtl) width - column * step - side / 2 else column * step + side / 2)
        val squareY = gridBounds.top + (place(index) / columns) * step + side / 2
        val clearance = side / 2 + with(density) { 3.dp.toPx() }
        Popup(
            popupPositionProvider = object : PopupPositionProvider {
                override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
                                               popupContentSize: IntSize): IntOffset {
                    val half = popupContentSize.width / 2f
                    val centre = min(max(squareX, gridBounds.left + half + 2), max(gridBounds.right - half - 2, gridBounds.left + half + 2))
                    val above = squareY - clearance - popupContentSize.height
                    val y = if (above < gridBounds.top) squareY + clearance else above
                    return IntOffset((centre - half).toInt(), y.toInt())
                }
            },
            onDismissRequest = {
                dismissed = day.date to System.currentTimeMillis()
                currentSelect(null)
            },
            properties = PopupProperties(focusable = false, dismissOnClickOutside = true),
        ) {
            Column(
                Modifier
                    .background(if (palette.isDark) Color(0xFF292929) else Color.White, RoundedCornerShape(10.dp))
                    .border(1.dp, palette.accent.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(Durations.practice(day.seconds), style = TextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.accent, maxLines = 1)
                Text(day.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)),
                    style = TextStyles.caption2, color = palette.label.copy(alpha = 0.7f), maxLines = 1)
            }
        }
    }
}
