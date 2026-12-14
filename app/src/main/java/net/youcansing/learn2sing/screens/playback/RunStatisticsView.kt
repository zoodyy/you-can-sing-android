package net.youcansing.learn2sing.screens.playback

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.visuals.VisualSettings
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** The rounded face the score screen's big numbers are set in (iOS's SF Rounded). */
fun roundedFamily(weight: Int): FontFamily =
    FontFamily(androidx.compose.ui.text.font.Typeface(RoundedTypeface.at(weight)))

/** Rounds half away from zero, as Swift's `rounded()` does. */
internal fun roundedAway(value: Double): Long = if (value >= 0) floor(value + 0.5).toLong() else -floor(-value + 0.5).toLong()

/** The score screen's "Run Details": two cards worked out from the run just sung, with a
 *  spinner while they are being worked out. */
@Composable
fun RunStatisticsView(statistics: RunStatistics?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (statistics != null) {
            NotePositionCard(statistics)
            NoteChangesCard(statistics.noteChanges)
        } else {
            Box(Modifier.fillMaxWidth().heightIn(min = 160.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.secondaryLabel)
            }
        }
    }
}

@Composable
private fun StatisticsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(palette.cell).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun statisticStyle() = remember {
    TextStyle(fontSize = 34.sp, fontFamily = roundedFamily(700), fontFeatureSettings = "tnum")
}

@Composable
private fun NotePositionCard(statistics: RunStatistics) {
    StatisticsCard {
        Column(
            Modifier.fillMaxWidth().explain(L("Where your voice sat on the notes while you held them, on average. A cent (ct) is a hundredth of a semitone: plus is above the center of the note, minus below it.")),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(L("Where You Sang on the Notes"), style = TextStyles.headline, color = palette.label)
            val cents = statistics.averageCents
            if (cents != null) {
                Text(centsText(cents), style = statisticStyle(), color = palette.label)
                Text(direction(cents), style = TextStyles.subheadline, color = palette.secondaryLabel)
                if (statistics.measuredNotes < statistics.noteCount) {
                    Text(L("Measured on %d of %d notes.", statistics.measuredNotes, statistics.noteCount),
                        style = TextStyles.footnote, color = palette.secondaryLabel, modifier = Modifier.padding(top = 2.dp))
                }
            } else {
                Text(L("No note was sung clearly enough to measure."), style = TextStyles.subheadline, color = palette.secondaryLabel)
            }
        }
        if (statistics.averageCents != null) {
            NotePathGraphic(statistics.averagePath, Modifier.fillMaxWidth().height(120.dp)
                .explain(L("Your pitch line averaged over all the notes you sang, from the start of a note on the left to its end on the right. The dashed line is the exact pitch.")))
        }
    }
}

private fun centsText(cents: Double): String {
    val whole = roundedAway(cents)
    val number = when {
        whole > 0 -> "+$whole"
        whole < 0 -> "−${-whole}"
        else -> "0"
    }
    return L("%s ct", number)
}

private fun direction(cents: Double): String {
    val whole = roundedAway(cents)
    return when {
        whole >= 1 -> L("On average, you sang above the center of the notes.")
        whole < 0 -> L("On average, you sang below the center of the notes.")
        else -> L("On average, you sang right on the center of the notes.")
    }
}

@Composable
private fun NoteChangesCard(changes: RunStatistics.NoteChanges?) {
    StatisticsCard(Modifier.explain(L("How fast your voice moved from one note to the next, measured on the changes you sang without a break. Going up and going down are shown separately when the exercise has both."))) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(L("Speed Between Notes"), style = TextStyles.headline, color = palette.label)
            if (changes != null) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(speedText(changes.semitonesPerSecond), style = statisticStyle(), color = palette.label,
                        modifier = Modifier.alignByBaseline())
                    Text(L("semitones per second"), style = TextStyles.subheadline, color = palette.secondaryLabel,
                        modifier = Modifier.alignByBaseline())
                }
                Text(L("About %d ms per note change.", (roundedAway(changes.secondsPerChange * 100) * 10).toInt()),
                    style = TextStyles.subheadline, color = palette.secondaryLabel)
            } else {
                Text(L("No note changes could be measured in this run."), style = TextStyles.subheadline, color = palette.secondaryLabel)
            }
        }
        val up = changes?.upwardSemitonesPerSecond
        val down = changes?.downwardSemitonesPerSecond
        if (up != null && down != null) {
            HorizontalDivider(color = palette.separator)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SpeedRow(L("Going up"), up, true)
                SpeedRow(L("Going down"), down, false)
            }
        }
    }
}

@Composable
private fun SpeedRow(title: String, speed: Double, up: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (up) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown, null,
            tint = palette.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(title, style = TextStyles.subheadline, color = palette.label, modifier = Modifier.weight(1f))
        Text(L("%s semitones/s", speedText(speed)), style = TextStyles.subheadline.copy(fontFeatureSettings = "tnum"),
            color = palette.secondaryLabel)
    }
}

private fun speedText(speed: Double): String =
    if (speed < 9.95) String.format(LanguageManager.language.locale, "%.1f", speed) else roundedAway(speed).toString()

/** The run's pitch line averaged across a note, drawn over one note of the playback
 *  screen's own look. */
@Composable
private fun NotePathGraphic(path: List<Double?>, modifier: Modifier) {
    val visuals = remember { VisualSettings.current }
    val label = L("Average pitch line across a note")
    val border = palette.label.copy(alpha = 0.1f)
    Canvas(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .semantics { contentDescription = label }
    ) {
        val d = density
        val furthest = path.filterNotNull().maxOfOrNull { abs(it) } ?: 0.0
        val reach = listOf(1.0, 2.0, 3.0).firstOrNull { furthest + 25 <= 50 + 100 * it }?.let { 50 + 100 * it } ?: 350.0
        val rowH = (size.height / (reach / 50)).toFloat()
        val midY = size.height / 2
        fun y(cents: Double) = (midY - cents / 100 * rowH).toFloat()
        drawRect(if (visuals.showHorizontalLines) Color(0xFF1C1C1C) else visuals.backgroundColor)
        if (visuals.showHorizontalLines) {
            var edge = 50.0
            while (edge <= reach) {
                for (lineY in listOf(y(edge), y(-edge))) {
                    drawLine(Color(0xFF333333), Offset(0f, lineY), Offset(size.width, lineY), 0.5f * d)
                }
                edge += 100
            }
        }
        val inset = 12 * d
        val noteLeft = inset
        val noteTop = midY - rowH / 2 + 1 * d
        val noteWidth = max(1f, size.width - 2 * inset)
        val noteHeight = max(1f, rowH - 2 * d)
        val radius = max(0f, min((visuals.noteRoundness * noteHeight / 2).toFloat(), min(noteWidth / 2, noteHeight / 2)))
        drawRoundRect(visuals.noteColor, Offset(noteLeft, noteTop), Size(noteWidth, noteHeight), CornerRadius(radius))
        drawRoundRect(visuals.noteColor.copy(alpha = visuals.noteColor.alpha * 0.7f), Offset(noteLeft, noteTop),
            Size(noteWidth, noteHeight), CornerRadius(radius), style = Stroke(1 * d))
        val c = visuals.noteColor
        val isLight = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue > 0.5f
        drawLine(if (isLight) Color.Black.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.7f),
            Offset(noteLeft + radius / 2, midY), Offset(noteLeft + noteWidth - radius / 2, midY), 1 * d,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * d, 3 * d)))
        val count = path.size
        if (count == 0) return@Canvas
        val line = Path()
        var penDown = false
        fun point(x: Float, cents: Double) {
            if (penDown) line.lineTo(x, y(cents)) else { line.moveTo(x, y(cents)); penDown = true }
        }
        for ((k, value) in path.withIndex()) {
            if (value == null) { penDown = false; continue }
            if (k == 0) point(noteLeft, value)
            point(noteLeft + (k + 0.5f) / count * noteWidth, value)
            if (k == count - 1) point(noteLeft + noteWidth, value)
        }
        drawPath(line, visuals.singerLineColor, style = Stroke(2.5f * d, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
