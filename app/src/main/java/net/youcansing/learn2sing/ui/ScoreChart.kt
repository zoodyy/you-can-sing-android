package net.youcansing.learn2sing.ui

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Check
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.progress.ScoreEntry
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ScoreRange(val raw: String, val seconds: Double?) {
    Day("24h", 24 * 3600.0),
    Week("7d", 7 * 24 * 3600.0),
    Month("30d", 30 * 24 * 3600.0),
    HalfYear("6m", 182 * 24 * 3600.0),
    Year("1y", 365 * 24 * 3600.0),
    All("All", null),
}

/** An iOS-style segmented control. */
@Composable
fun <T> SegmentedControl(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit,
                         modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(palette.tertiaryFill)
            .padding(2.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 30.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (isSelected) (if (palette.isDark) Color(0xFF636366) else Color.White) else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 4.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label(option), style = TextStyles.footnote.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium),
                    color = palette.label, maxLines = 1, textAlign = TextAlign.Center)
            }
        }
    }
}

/** The surface the chart sits on. */
@Composable
fun scoreChartSurface(): Color = if (palette.isDark) Color.Black else Color(0xFFF2F2F7)

private class Tick(val x: Double, val label: String, val center: Float, val width: Float)

/** One point of a `HistoryLineChart`: when it happened (epoch seconds), where it goes
 *  along the x scale, its value, and that value written out for the bubble. */
data class HistoryChartPoint(
    val date: Double,
    /** The date's seconds for a chart laid out along time, or a position by order. */
    val x: Double,
    val value: Double,
    val valueText: String,
    /** What the bubble says in place of the date, for a point standing for a stretch. */
    val dateText: String? = null,
    /** The colour of a point set apart from the others (a personal record), drawn on
     *  top and even when the line is too dense for dots. */
    val highlight: Color? = null,
)

/**
 * The line chart a history is drawn in: an exercise's scores and the time practised on
 * each day. A tap on a point shows its value and date in a bubble; a tap away puts it
 * away. A drag that sets off near the line moves the bubble from point to point by how far
 * along the plot the finger is, and leaves it on the last one.
 */
@Composable
fun HistoryLineChart(
    points: List<HistoryChartPoint>,
    xDomain: ClosedFloatingPointRange<Double>,
    /** The stretch of time the x axis spans, which its labels are written for; null for a
     *  chart laid out by order, where nothing is written under it. */
    dateWindow: ClosedFloatingPointRange<Double>?,
    yDomain: ClosedFloatingPointRange<Double>,
    yTicks: List<Double>,
    yLabel: (Double) -> String,
    dateText: (Double) -> String,
    tint: Color,
    selectedDate: Double?,
    onSelect: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    /** Whether the x axis may count in hours and minutes; false for whole days. */
    labelsTimesOfDay: Boolean = true,
) {
    val ink = if (palette.isDark) Color.White else Color.Black
    val locale = LanguageManager.language.locale
    val density = LocalDensity.current
    val labelPaint = remember(ink) {
        Paint().apply {
            isAntiAlias = true
            color = ink.copy(alpha = 0.5f).toArgb()
            textSize = with(density) { 12.sp.toPx() }
            typeface = Typeface.DEFAULT
        }
    }
    val yLabelWidth = (yTicks.maxOfOrNull { labelPaint.measureText(yLabel(it)) } ?: 0f) + with(density) { 6.dp.toPx() }
    val xLabelHeight = with(density) { (if (dateWindow != null) 20.dp else 6.dp).toPx() }
    val currentOnSelect by androidx.compose.runtime.rememberUpdatedState(onSelect)
    BoxWithConstraints(modifier.fillMaxWidth().heightIn(min = 120.dp)) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val plotLeft = yLabelWidth
        val plotTop = with(density) { 8.dp.toPx() }
        val plotWidth = widthPx - plotLeft - with(density) { 4.dp.toPx() }
        val plotHeight = heightPx - xLabelHeight - plotTop
        val xSpan = (xDomain.endInclusive - xDomain.start).takeIf { it > 0 } ?: 1.0
        val ySpan = (yDomain.endInclusive - yDomain.start).takeIf { it > 0 } ?: 1.0
        fun xPos(x: Double) = plotLeft + ((x - xDomain.start) / xSpan).toFloat() * plotWidth
        fun yPos(value: Double) = plotTop + (1 - ((value - yDomain.start) / ySpan).toFloat()) * plotHeight
        val marks = points.map { it to Offset(xPos(it.x), yPos(it.value)) }
        val ticks = remember(dateWindow, plotWidth, locale, labelsTimesOfDay) {
            dateWindow?.let { axisTicks(it.start, it.endInclusive, plotWidth, labelPaint, locale, labelsTimesOfDay) } ?: emptyList()
        }
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(marks) {
                    val near = 44.dp.toPx()
                    fun nearestByX(x: Float) = marks.minByOrNull { kotlin.math.abs(it.second.x - x) }?.first
                    fun distanceToLine(p: Offset): Float =
                        marks.minOfOrNull { hypot(it.second.x - p.x, it.second.y - p.y) } ?: Float.MAX_VALUE
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startsOnLine = distanceToLine(down.position) <= near
                        var moved = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (!moved) {
                                    val hit = marks.map { it to hypot(it.second.x - down.position.x, it.second.y - down.position.y) }
                                        .filter { it.second <= near }.minByOrNull { it.second }?.first?.first
                                    currentOnSelect(hit?.date)
                                }
                                break
                            }
                            val travelled = (change.position - down.position).getDistance()
                            if (!moved && travelled > viewConfiguration.touchSlop) {
                                // Only a drag that sets off near the line is the chart's;
                                // any other is left to the screen.
                                if (!startsOnLine) break
                                moved = true
                            }
                            if (moved) {
                                change.consume()
                                nearestByX(change.position.x)?.let { currentOnSelect(it.date) }
                            }
                        }
                    }
                }
        ) {
            val grid = ink.copy(alpha = 0.15f)
            for (value in yTicks) {
                val y = yPos(value)
                drawLine(grid, Offset(plotLeft, y), Offset(plotLeft + plotWidth, y), 1f)
                drawContext.canvas.nativeCanvas.drawText(yLabel(value), 0f, y + labelPaint.textSize / 3, labelPaint)
            }
            for (tick in ticks) {
                val x = plotLeft + tick.center
                drawLine(grid, Offset(x, plotTop), Offset(x, plotTop + plotHeight), 1f)
                drawContext.canvas.nativeCanvas.drawText(tick.label, x - tick.width / 2,
                    plotTop + plotHeight + labelPaint.textSize + 4.dp.toPx(), labelPaint)
            }
            val positions = marks.map { it.second }
            if (positions.size > 1) {
                drawPath(monotonePath(positions), tint, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            }
            // Dots make sparse history readable; dense lines skip them, but for a point
            // that stands out, drawn on top.
            if (positions.size <= 30) marks.forEach { if (it.first.highlight == null) drawCircle(tint, 3.dp.toPx(), it.second) }
            marks.forEach { (point, at) -> point.highlight?.let { drawCircle(it, 3.5.dp.toPx(), at) } }
            marks.firstOrNull { it.first.date == selectedDate }?.let { (point, p) ->
                drawCircle(point.highlight ?: tint, 4.5.dp.toPx(), p)
                drawCircle(ink.copy(alpha = 0.9f), 4.5.dp.toPx(), p, style = Stroke(2.dp.toPx()))
            }
        }
        marks.firstOrNull { it.first.date == selectedDate }?.let { (point, p) ->
            ChartBubble(point.valueText, point.dateText ?: dateText(point.date), p, widthPx, point.highlight ?: tint, ink)
        }
    }
}

/** Writes an epoch-seconds date the way the score bubble does: day, month, year, time. */
fun scoreDateText(date: Double): String =
    ZonedDateTime.ofInstant(Instant.ofEpochMilli((date * 1000).toLong()), ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(LanguageManager.language.locale))

/** A drop-down of the chart's time ranges: a capsule naming the one picked. */
@Composable
private fun RangeMenu(range: ScoreRange, onSelect: (ScoreRange) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val ink = if (palette.isDark) Color.White else Color.Black
    Box {
        Row(
            Modifier.clip(CircleShape).background(palette.tertiaryFill).clickable { open = true }
                .semantics(mergeDescendants = true) {
                    contentDescription = L("Time Range")
                    stateDescription = L(range.raw)
                }
                .explain(L("How far back the chart looks, from the last day to everything you have sung."))
                .heightIn(min = 32.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(L(range.raw), style = TextStyles.footnote.copy(fontWeight = FontWeight.SemiBold), color = ink)
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.UnfoldMore, null, tint = ink,
                modifier = Modifier.size(14.dp))
        }
        androidx.compose.material3.DropdownMenu(open, { open = false }) {
            ScoreRange.entries.forEach { option ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(L(option.raw)) },
                    leadingIcon = if (option == range) ({
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Check, null)
                    }) else null,
                    onClick = { open = false; onSelect(option) },
                )
            }
        }
    }
}

private class PlottedScore(val date: Double, val score: Int, var isRecord: Boolean = false, var isApart: Boolean = false)

/**
 * An exercise's scores over time: a range drop-down above the line, 0–100 % down the
 * side. The personal record wears `recordTint`: the newest run's if it set one
 * (`marksNewest`), otherwise the one it was measured against.
 */
@Composable
fun ScoreHistoryChart(entries: List<ScoreEntry>, tint: Color, recordTint: Color, modifier: Modifier = Modifier,
                      marksNewest: Boolean = true) {
    var range by rememberSaveable { mutableStateOf(ScoreRange.All) }
    var selected by remember(range) { mutableStateOf<Double?>(null) }
    val ink = if (palette.isDark) Color.White else Color.Black
    val now = remember(range, entries) { System.currentTimeMillis() / 1000.0 }
    val points = remember(range, entries, marksNewest) { visiblePoints(entries, range, now, marksNewest) }
    val window = range.seconds?.let { (now - it)..now }
    val domain: ClosedFloatingPointRange<Double> = when {
        window != null -> window
        points.size > 1 -> 0.0..(points.size - 1).toDouble()
        else -> -1.0..1.0
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { RangeMenu(range) { range = it } }
        if (points.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f).heightIn(min = 120.dp)
                .explain(L("Your scores for this exercise over time. Nothing was sung in the period picked above.")),
                contentAlignment = Alignment.Center) {
                Text(L("No scores in this period."), style = TextStyles.subheadline, color = ink.copy(alpha = 0.5f))
            }
            return@Column
        }
        HistoryLineChart(
            points = points.mapIndexed { index, entry ->
                HistoryChartPoint(entry.date, if (window == null) index.toDouble() else entry.date, entry.score.toDouble(),
                    "${entry.score}%", highlight = if (entry.isRecord) recordTint else null)
            },
            xDomain = domain, dateWindow = window, yDomain = 0.0..100.0, yTicks = listOf(0.0, 25.0, 50.0, 75.0, 100.0),
            yLabel = { "${it.toInt()}%" }, dateText = ::scoreDateText, tint = tint,
            selectedDate = selected, onSelect = { selected = it },
            modifier = Modifier.weight(1f)
                .explain(L("Your scores for this exercise over time, oldest on the left. The point in a different color is your personal record. Tap a point to see its score and date.")),
        )
    }
}

@Composable
private fun ChartBubble(valueText: String, dateText: String, point: Offset, width: Float, tint: Color, ink: Color) {
    val density = LocalDensity.current
    val gap = with(density) { 7.dp.toPx() }
    Layout(content = {
        Column(
            Modifier
                .background(if (palette.isDark) Color(0xFF292929) else Color.White, RoundedCornerShape(9.dp))
                .border(1.dp, tint.copy(alpha = 0.8f), RoundedCornerShape(9.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(valueText, style = TextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold), color = tint, maxLines = 1)
            Text(dateText, style = TextStyles.caption2, color = ink.copy(alpha = 0.7f), maxLines = 1)
        }
    }) { measurables, constraints ->
        val placeable = measurables.first().measure(Constraints())
        layout(constraints.maxWidth, constraints.maxHeight) {
            val pointsUp = point.y - gap - placeable.height < 0
            val top = if (pointsUp) point.y + gap else point.y - gap - placeable.height
            val half = placeable.width / 2f
            val centre = min(max(point.x, half + 2), max(width - half - 2, half + 2))
            placeable.place(IntOffset((centre - half).roundToInt(), top.roundToInt()))
        }
    }
}

/** Fritsch–Carlson monotone cubic through the points — Swift Charts' `.monotone`. */
private fun monotonePath(points: List<Offset>): Path {
    val path = Path()
    val n = points.size
    path.moveTo(points[0].x, points[0].y)
    if (n == 2) {
        path.lineTo(points[1].x, points[1].y)
        return path
    }
    val dx = FloatArray(n - 1) { points[it + 1].x - points[it].x }
    val slope = FloatArray(n - 1) { if (dx[it] == 0f) 0f else (points[it + 1].y - points[it].y) / dx[it] }
    val tangent = FloatArray(n)
    tangent[0] = slope[0]
    tangent[n - 1] = slope[n - 2]
    for (i in 1 until n - 1) {
        tangent[i] = if (slope[i - 1] * slope[i] <= 0) 0f else (slope[i - 1] + slope[i]) / 2
    }
    for (i in 0 until n - 1) {
        if (slope[i] == 0f) {
            tangent[i] = 0f
            tangent[i + 1] = 0f
            continue
        }
        val a = tangent[i] / slope[i]
        val b = tangent[i + 1] / slope[i]
        val s = a * a + b * b
        if (s > 9) {
            val t = 3 / kotlin.math.sqrt(s)
            tangent[i] = t * a * slope[i]
            tangent[i + 1] = t * b * slope[i]
        }
    }
    for (i in 0 until n - 1) {
        val h = dx[i] / 3
        path.cubicTo(
            points[i].x + h, points[i].y + tangent[i] * h,
            points[i + 1].x - h, points[i + 1].y - tangent[i + 1] * h,
            points[i + 1].x, points[i + 1].y,
        )
    }
    return path
}

/** The scores shown for `range`: the record looked for among every run, the lowest
 *  twentieth dropped as flukes (never the record), then averaged into at most 60 points,
 *  keeping the record and the run it beat points of their own. */
private fun visiblePoints(entries: List<ScoreEntry>, range: ScoreRange, now: Double, marksNewest: Boolean): List<PlottedScore> {
    var visible = entries.sortedBy { it.date }.map { PlottedScore(it.date, it.score) }
    fun record(runs: List<PlottedScore>): Int? {
        val best = runs.maxOfOrNull { it.score } ?: return null
        return runs.indexOfFirst { it.score == best }.takeIf { it >= 0 }
    }
    val record = record(visible)
    val beaten = record(visible.dropLast(1))
    listOfNotNull(record, beaten).forEach { visible[it].isApart = true }
    (if (marksNewest) record else beaten)?.let { visible[it].isRecord = true }
    range.seconds?.let { duration -> visible = visible.filter { it.date >= now - duration } }
    val drop = visible.size / 20
    if (drop > 0) {
        val lowest = visible.indices.filter { !visible[it].isApart }.sortedBy { visible[it].score }.take(drop).toSet()
        visible = visible.filterIndexed { index, _ -> index !in lowest }
    }
    val maxPoints = 60
    if (visible.size <= maxPoints) return visible
    val groups: List<List<PlottedScore>> = if (range.seconds == null) {
        (0 until maxPoints).map { i -> visible.subList(i * visible.size / maxPoints, (i + 1) * visible.size / maxPoints) }
    } else {
        val first = visible.first()
        val last = visible.last()
        if (last.date <= first.date) return visible
        val slotLength = (last.date - first.date) / maxPoints
        visible.groupBy { min(maxPoints - 1, ((it.date - first.date) / slotLength).toInt()) }
            .toSortedMap().values.toList()
    }
    // A group is split around a run set apart, so the record keeps a point of its own.
    fun settingApart(group: List<PlottedScore>): List<List<PlottedScore>> {
        val parts = ArrayList<MutableList<PlottedScore>>()
        for (run in group) {
            val last = parts.lastOrNull()?.lastOrNull()
            if (last != null && !last.isApart && !run.isApart) parts.last().add(run) else parts.add(mutableListOf(run))
        }
        return parts
    }
    return groups.filter { it.isNotEmpty() }.flatMap(::settingApart).map { group ->
        if (group.size == 1) group[0]
        else PlottedScore(group.sumOf { it.date } / group.size, group.sumOf { it.score } / group.size)
    }
}

private enum class StepUnit(val seconds: Double) {
    Minute(60.0), Hour(3600.0), Day(86400.0), Week(7 * 86400.0), Month(30.44 * 86400.0), Year(365.25 * 86400.0)
}

private val axisSteps = listOf(
    StepUnit.Minute to 1, StepUnit.Minute to 2, StepUnit.Minute to 5, StepUnit.Minute to 10, StepUnit.Minute to 15,
    StepUnit.Minute to 30, StepUnit.Hour to 1, StepUnit.Hour to 2, StepUnit.Hour to 3, StepUnit.Hour to 6,
    StepUnit.Hour to 12, StepUnit.Day to 1, StepUnit.Day to 2, StepUnit.Week to 1, StepUnit.Week to 2,
    StepUnit.Month to 1, StepUnit.Month to 3, StepUnit.Month to 6, StepUnit.Year to 1, StepUnit.Year to 2,
    StepUnit.Year to 5, StepUnit.Year to 10,
)

/** Date ticks along the bottom: the finest step whose labels fit without overlapping. */
private fun axisTicks(start: Double, end: Double, plotWidth: Float, paint: Paint, locale: java.util.Locale,
                      labelsTimesOfDay: Boolean = true): List<Tick> {
    val span = end - start
    if (plotWidth <= 0 || span <= 0) return emptyList()
    val zone = ZoneId.systemDefault()
    val startDate = ZonedDateTime.ofInstant(Instant.ofEpochMilli((start * 1000).toLong()), zone)
    val endDate = ZonedDateTime.ofInstant(Instant.ofEpochMilli((end * 1000).toLong()), zone)
    val spansYears = startDate.year != endDate.year
    val gap = 10f * paint.textSize / 12f
    var widest = emptyList<Tick>()

    fun fitted(ticks: List<Tick>): List<Tick>? {
        val inside = ticks.filter { it.center - it.width / 2 >= 0 && it.center + it.width / 2 <= plotWidth }
        for (i in 0 until inside.size - 1) if (inside[i + 1].center - inside[i + 1].width / 2 - (inside[i].center + inside[i].width / 2) < gap) return null
        return inside
    }

    for ((unit, count) in axisSteps) {
        if (!labelsTimesOfDay && (unit == StepUnit.Minute || unit == StepUnit.Hour)) continue
        if (span / (unit.seconds * count) > 30) continue
        val pattern = when (unit) {
            StepUnit.Minute, StepUnit.Hour -> if (span > 26 * 3600) DateTimeFormatter.ofPattern(
                android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMMjmm"), locale)
            else DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "jmm"), locale)
            StepUnit.Day, StepUnit.Week -> DateTimeFormatter.ofPattern(
                android.text.format.DateFormat.getBestDateTimePattern(locale, if (spansYears) "dMMMy" else "dMMM"), locale)
            StepUnit.Month -> DateTimeFormatter.ofPattern(
                android.text.format.DateFormat.getBestDateTimePattern(locale, if (spansYears) "MMMy" else "MMM"), locale)
            StepUnit.Year -> DateTimeFormatter.ofPattern("y", locale)
        }
        var tick: ZonedDateTime = when (unit) {
            StepUnit.Minute -> startDate.truncatedTo(ChronoUnit.HOURS)
            StepUnit.Hour -> startDate.truncatedTo(ChronoUnit.DAYS)
            StepUnit.Day -> startDate.truncatedTo(ChronoUnit.DAYS).withDayOfMonth(1)
            StepUnit.Week -> startDate.truncatedTo(ChronoUnit.DAYS)
                .with(TemporalAdjusters.previousOrSame(WeekFields.of(locale).firstDayOfWeek))
            StepUnit.Month -> startDate.truncatedTo(ChronoUnit.DAYS).withDayOfYear(1)
            StepUnit.Year -> startDate.truncatedTo(ChronoUnit.DAYS).withDayOfYear(1).minusYears((startDate.year % count).toLong())
        }
        val ticks = ArrayList<Tick>()
        for (i in 0 until 200) {
            if (tick.isAfter(endDate)) break
            val seconds = tick.toEpochSecond().toDouble()
            if (seconds >= start) {
                val label = tick.format(pattern)
                ticks += Tick(seconds, label, (plotWidth * (seconds - start) / span).toFloat(), paint.measureText(label))
            }
            tick = when (unit) {
                StepUnit.Minute -> tick.plusMinutes(count.toLong())
                StepUnit.Hour -> tick.plusHours(count.toLong())
                StepUnit.Day -> tick.plusDays(count.toLong())
                StepUnit.Week -> tick.plusWeeks(count.toLong())
                StepUnit.Month -> tick.plusMonths(count.toLong())
                StepUnit.Year -> tick.plusYears(count.toLong())
            }
        }
        val fit = fitted(ticks)
        if (fit != null && fit.isNotEmpty()) return fit
        if (ticks.size > 1) widest = ticks
    }
    if (widest.size <= 1) return emptyList()
    for (keepEvery in 2..widest.size) {
        val thinned = widest.filterIndexed { index, _ -> index % keepEvery == 0 }
        fitted(thinned)?.let { return it }
    }
    return emptyList()
}
