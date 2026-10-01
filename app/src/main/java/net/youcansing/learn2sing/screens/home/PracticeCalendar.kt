package net.youcansing.learn2sing.screens.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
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
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.max
import kotlin.math.min

object PracticeCalendar {
    const val dayCount = 30
    const val columns = 10
    const val gapRatio = 0.22f
}

/**
 * The Home tab's "Time Spent Singing": a square per day for the last thirty, filled in
 * the accent colour as far as the day got towards the daily goal, ticked once it got
 * there. Tap a square to see the day; tap anywhere else (or scroll) to put it away.
 */
@Composable
fun PracticeCalendarCard(days: List<PracticeDay>, goalMinutes: Int) {
    val goalSeconds = max(1, goalMinutes) * 60.0
    val columns = PracticeCalendar.columns
    val rows = max(1, (days.size + columns - 1) / columns)
    val ratio = (columns + (columns - 1) * PracticeCalendar.gapRatio) / (rows + (rows - 1) * PracticeCalendar.gapRatio)
    val empty = if (palette.isDark) Color(0xFF3A3A3C) else Color(0xFFE5E5EA)
    val accent = palette.accent
    val check = rememberVectorPainter(Icons.Filled.Check)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var selected by remember { mutableStateOf<Int?>(null) }
    var gridBounds by remember { mutableStateOf(IntRect.Zero) }
    var dismissed by remember { mutableStateOf<Pair<Int, Long>?>(null) }
    val description = days.joinToString(", ") { day ->
        day.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(LanguageManager.language.locale)) +
            " " + Durations.practice(day.seconds) + if (day.seconds >= goalSeconds) " " + L("Goal reached") else ""
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .onGloballyPositioned {
                    val p = it.positionInWindow()
                    gridBounds = IntRect(IntOffset(p.x.toInt(), p.y.toInt()), it.size)
                }
                .semantics { contentDescription = description }
                .explain(L("One square per day, oldest first. The more you practiced, the fuller the color, and a day that reached your daily practice time gets a check mark. Tap a square to see that day."))
                .pointerInput(days) {
                    detectTapGestures { location ->
                        val side = size.width / (columns + (columns - 1) * PracticeCalendar.gapRatio)
                        val step = side * (1 + PracticeCalendar.gapRatio)
                        val x = if (rtl) size.width - location.x else location.x
                        val column = (x / step).toInt()
                        val row = (location.y / step).toInt()
                        val index = row * columns + column
                        val tapped = if (column < columns && index in days.indices) index else null
                        val recent = dismissed
                        dismissed = null
                        selected = if (tapped != null && recent != null && recent.first == tapped &&
                            System.currentTimeMillis() - recent.second < 600) null else tapped
                    }
                }
        ) {
            val side = size.width / (columns + (columns - 1) * PracticeCalendar.gapRatio)
            val step = side * (1 + PracticeCalendar.gapRatio)
            days.forEachIndexed { index, day ->
                val column = index % columns
                val x = if (rtl) size.width - column * step - side else column * step
                val y = (index / columns) * step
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
    }

    val index = selected
    if (index != null && index in days.indices) {
        val day = days[index]
        val density = LocalDensity.current
        val width = gridBounds.width.toFloat()
        val side = width / (columns + (columns - 1) * PracticeCalendar.gapRatio)
        val step = side * (1 + PracticeCalendar.gapRatio)
        val column = index % columns
        val squareX = gridBounds.left + (if (rtl) width - column * step - side / 2 else column * step + side / 2)
        val squareY = gridBounds.top + (index / columns) * step + side / 2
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
                dismissed = index to System.currentTimeMillis()
                selected = null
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
                Text(day.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(LanguageManager.language.locale)),
                    style = TextStyles.caption2, color = palette.label.copy(alpha = 0.7f), maxLines = 1)
            }
        }
    }
}
