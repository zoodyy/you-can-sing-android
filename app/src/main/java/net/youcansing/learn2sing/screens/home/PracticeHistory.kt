package net.youcansing.learn2sing.screens.home

import android.icu.text.DateIntervalFormat
import android.icu.text.MeasureFormat
import android.icu.util.DateInterval
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import net.youcansing.learn2sing.core.intPref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.model.RecommendedExercises
import net.youcansing.learn2sing.progress.PracticeDay
import net.youcansing.learn2sing.progress.PracticeLog
import net.youcansing.learn2sing.ui.Durations
import net.youcansing.learn2sing.ui.HistoryChartPoint
import net.youcansing.learn2sing.ui.HistoryLineChart
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

/** One of the ready-made stretches of days the Time Spent Singing screen shows, each
 *  ending today. */
enum class PracticeRange(private val dayCount: Int?) {
    Week(7), Month(PracticeCalendar.dayCount), Year(365), AllTime(null);

    val title: String
        get() = when (this) {
            Week -> L("Past Week")
            Month -> L("Past Month")
            Year -> L("Past Year")
            AllTime -> L("All Time")
        }

    /** The days this range covers, ending on `today` and starting no earlier than
     *  `earliest`, the first day anything was sung. */
    fun days(today: LocalDate, earliest: LocalDate): ClosedRange<LocalDate> {
        val count = dayCount ?: return earliest..today
        return maxOf(today.minusDays((count - 1).toLong()), earliest)..today
    }
}

/** What the Time Spent Singing screen shows: a ready-made range, or two days of the
 *  singer's own. */
sealed interface PracticeRangeSelection {
    data class Preset(val range: PracticeRange) : PracticeRangeSelection
    data class Custom(val first: LocalDate, val last: LocalDate) : PracticeRangeSelection

    /** The days shown, kept between `earliest` and `today` however long ago the custom
     *  days were picked. */
    fun days(today: LocalDate, earliest: LocalDate): ClosedRange<LocalDate> = when (this) {
        is Preset -> range.days(today, earliest)
        is Custom -> {
            val start = minOf(maxOf(first, earliest), today)
            start..minOf(maxOf(last, start), today)
        }
    }
}

private fun LocalDate.epochSeconds(): Double = atStartOfDay(ZoneId.systemDefault()).toEpochSecond().toDouble()

/**
 * How long was practised on each day of `days`, as a line: a point a day, or on long
 * ranges a point for each of 60 runs of days, standing for their average.
 */
@Composable
fun PracticeTimeChart(days: List<PracticeDay>, selectedDate: Double?, onSelect: (Double?) -> Unit, modifier: Modifier = Modifier) {
    val ink = if (palette.isDark) Color.White else Color.Black
    val locale = LanguageManager.language.locale
    if (days.all { it.seconds == 0 }) {
        Box(modifier.fillMaxWidth().heightIn(min = 120.dp)
            .explain(L("How long you practiced on each day. You didn't start an exercise on any day in this range.")),
            contentAlignment = Alignment.Center) {
            Text(L("No practice time in this period."), style = TextStyles.subheadline, color = ink.copy(alpha = 0.5f))
        }
        return
    }
    val window = if (days.size > 1) days.first().date.epochSeconds()..days.last().date.epochSeconds() else null
    val points = remember(days, locale, window != null) { practicePoints(days, window != null, locale) }
    val highest = points.maxOfOrNull { it.value } ?: 0.0
    val steps = listOf(60, 120, 300, 600, 900, 1_200, 1_800, 3_600, 7_200, 10_800, 14_400, 21_600)
    val step = steps.firstOrNull { it * 4.0 >= highest } ?: steps.last()
    val format = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
    HistoryLineChart(
        points = points,
        xDomain = window ?: (-1.0..1.0),
        dateWindow = window,
        yDomain = 0.0..(step * 4.0),
        yTicks = (0..4).map { (step * it).toDouble() },
        yLabel = { seconds ->
            if (step % 3_600 == 0) format.format(Measure((seconds / 3_600).roundToInt(), MeasureUnit.HOUR))
            else format.format(Measure((seconds / 60).roundToInt(), MeasureUnit.MINUTE))
        },
        dateText = { date ->
            Instant.ofEpochMilli((date * 1000).toLong()).atZone(ZoneId.systemDefault()).toLocalDate()
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        },
        tint = palette.accent,
        selectedDate = selectedDate,
        onSelect = onSelect,
        labelsTimesOfDay = false,
        modifier = modifier.explain(L("How long you practiced on each day, oldest on the left. Over long ranges, each point averages a few days. Tap a point to see its time and date.")),
    )
}

private fun practicePoints(days: List<PracticeDay>, alongTime: Boolean, locale: java.util.Locale): List<HistoryChartPoint> {
    val maxPoints = 60
    val runs: List<List<PracticeDay>> = if (days.size <= maxPoints) days.map { listOf(it) }
    else (0 until maxPoints).map { i -> days.subList(i * days.size / maxPoints, (i + 1) * days.size / maxPoints) }
    return runs.filter { it.isNotEmpty() }.map { run ->
        val first = run.first().date.epochSeconds()
        val last = run.last().date.epochSeconds()
        val average = run.sumOf { it.seconds }.toDouble() / run.size
        val middle = first + (last - first) / 2
        val time = Durations.practice(average.roundToInt(), locale)
        HistoryChartPoint(
            date = middle,
            x = if (alongTime) middle else 0.0,
            value = average,
            valueText = if (run.size == 1) time else L("%s a day", time),
            dateText = if (run.size == 1) null else DateIntervalFormat.getInstance("yMMMd", locale)
                .format(DateInterval((first * 1000).toLong(), (last * 1000).toLong())),
        )
    }
}

/**
 * The Home tab's calendar opened out: how long was sung on each day of a range picked
 * with the calendar button, as a chart and as the calendar's squares.
 */
@Composable
fun PracticeHistoryScreen() {
    val practiceMinutes by intPref(RecommendedExercises.minutesKey, RecommendedExercises.defaultMinutes)
    var selection by remember { mutableStateOf<PracticeRangeSelection>(PracticeRangeSelection.Preset(PracticeRange.Year)) }
    var isPickingRange by remember { mutableStateOf(false) }
    var chartSelection by remember { mutableStateOf<Double?>(null) }
    var calendarSelection by remember { mutableStateOf<LocalDate?>(null) }
    val today = LocalDate.now()
    val earliest = minOf(PracticeLog.firstDay() ?: today, today)
    val range = selection.days(today, earliest)
    val days = PracticeLog.days(range.start, range.endInclusive)
    val compact = LocalConfiguration.current.screenHeightDp < 500
    LaunchedEffect(range) {
        chartSelection = null
        calendarSelection = null
    }
    Screen(
        title = L("Time Spent Singing"),
        actions = {
            IconButton(onClick = { isPickingRange = true },
                modifier = Modifier.explain(L("Sets which days the chart and the calendar show: a start and an end date of your own, or one of the quick ranges."))) {
                Icon(Icons.Filled.CalendarMonth, L("Date Range"))
            }
        },
    ) { padding ->
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(top = padding.calculateTopPadding())
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            PracticeTimeChart(
                days, chartSelection,
                onSelect = {
                    chartSelection = it
                    if (it != null) calendarSelection = null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (palette.isDark) Color.Black else palette.cell)
                    .padding(16.dp)
                    .height(if (compact) 159.dp else 375.dp),
            )
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.cell).padding(16.dp)) {
                PracticeCalendarGrid(
                    days, practiceMinutes, calendarSelection,
                    onSelect = {
                        calendarSelection = it
                        chartSelection = null
                    },
                    explain = L("One square per day, newest first. The more you practiced, the fuller the color, and a day that reached your daily practice time gets a check mark. Tap a square to see that day."),
                )
            }
        }
    }
    if (isPickingRange) {
        PracticeRangeSheet(selection, today, earliest, onSelect = { selection = it }, onDismiss = { isPickingRange = false })
    }
}

/** Picks the days the Time Spent Singing screen shows: a quick range, or a start and an
 *  end date of the singer's own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PracticeRangeSheet(
    selection: PracticeRangeSelection,
    today: LocalDate,
    earliest: LocalDate,
    onSelect: (PracticeRangeSelection) -> Unit,
    onDismiss: () -> Unit,
) {
    val range = selection.days(today, earliest)
    var picking by remember { mutableStateOf<Boolean?>(null) } // true: "From", false: "To"
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = palette.groupedBackground) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.fillMaxWidth()) {
                Text(L("Date Range"), style = TextStyles.headline, color = palette.label, modifier = Modifier.align(Alignment.Center))
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterEnd)
                    .explain(L("Closes this. The chart and the calendar already show the days you set."))) {
                    Text(L("Done"), style = TextStyles.body.copy(fontWeight = FontWeight.SemiBold), color = palette.accent)
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.cell).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PracticeRange.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { preset ->
                            val isChosen = selection == PracticeRangeSelection.Preset(preset)
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (isChosen) palette.accent else palette.tertiaryFill)
                                    .clickable { onSelect(PracticeRangeSelection.Preset(preset)) }
                                    .explain(L("Sets both dates at once. Each range ends today, and “All Time” starts on the first day you sang."))
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(preset.title, style = TextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isChosen) Color.White else palette.label, maxLines = 1, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.cell)) {
                DateRow(L("From"), range.start,
                    help = L("The first day the chart and the calendar show. It can't be earlier than the first day you sang."),
                    onClick = { picking = true })
                Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(palette.separator))
                DateRow(L("To"), range.endInclusive,
                    help = L("The last day the chart and the calendar show. It can't be later than today."),
                    onClick = { picking = false })
            }
        }
    }
    picking?.let { isFrom ->
        val bounds = if (isFrom) earliest..range.endInclusive else range.start..today
        DatePickerFor(
            initial = if (isFrom) range.start else range.endInclusive,
            bounds = bounds,
            onDismiss = { picking = null },
            onPick = { day ->
                picking = null
                if (isFrom) {
                    if (day != range.start) onSelect(PracticeRangeSelection.Custom(day, maxOf(day, range.endInclusive)))
                } else if (day != range.endInclusive) {
                    onSelect(PracticeRangeSelection.Custom(minOf(day, range.start), day))
                }
            },
        )
    }
}

@Composable
private fun DateRow(title: String, date: LocalDate, help: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).explain(help).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
        Text(
            date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(LanguageManager.language.locale)),
            style = TextStyles.body, color = palette.label,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(palette.tertiaryFill).clickable(onClick = onClick)
                .padding(horizontal = 11.dp, vertical = 6.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePickerFor(initial: LocalDate, bounds: ClosedRange<LocalDate>, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    fun millis(day: LocalDate) = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = millis(initial),
        yearRange = bounds.start.year..bounds.endInclusive.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val day = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                return day in bounds
            }
            override fun isSelectableYear(year: Int) = year in bounds.start.year..bounds.endInclusive.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } ?: onDismiss()
            }) { Text(L("Done")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L("Cancel")) } },
    ) {
        DatePicker(state, showModeToggle = false)
    }
}
