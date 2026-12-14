package net.youcansing.learn2sing.screens.exercises

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.WheelPicker
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * The Exercises tab's length filter: two minute-and-second wheels, "At least" and "At
 * most", over the lengths an intro screen shows. `span` is the shortest to the longest
 * exercise there is; a range that covers all of it is no filter at all, and is given back
 * as null. The list behind changes as the wheels turn, so "Done" only closes it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseLengthSheet(range: IntRange?, span: IntRange, matchCount: Int, onChange: (IntRange?) -> Unit, onDismiss: () -> Unit) {
    val start = range ?: span
    var shortest by remember { mutableIntStateOf(start.first) }
    var longest by remember { mutableIntStateOf(start.last) }
    val maxMinutes = max(1, max(span.last, longest) / 60)
    val locale = LanguageManager.language.locale

    fun apply() {
        onChange(if (shortest <= span.first && longest >= span.last) null else shortest..longest)
    }
    fun setAtLeast(seconds: Int) {
        shortest = seconds
        longest = max(longest, seconds)
        apply()
    }
    fun setAtMost(seconds: Int) {
        longest = seconds
        shortest = min(shortest, seconds)
        apply()
    }
    fun reset() {
        shortest = span.first
        longest = span.last
        apply()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(),
        containerColor = palette.groupedBackground) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Box(Modifier.fillMaxWidth().height(48.dp)) {
                val isReset = shortest == span.first && longest == span.last
                TextButton(onClick = ::reset, enabled = !isReset, modifier = Modifier.align(Alignment.CenterStart)
                    .explain(L("Turns the wheels back to your shortest and your longest exercise, so no exercise is hidden for its length."))) {
                    Text(L("Reset"), style = TextStyles.body, color = if (isReset) palette.tertiaryLabel else palette.accent)
                }
                Text(L("Length"), style = TextStyles.headline, color = palette.label, modifier = Modifier.align(Alignment.Center))
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterEnd)
                    .explain(L("Closes this. The list already shows only the exercises in the range you set."))) {
                    Text(L("Done"), style = TextStyles.body.copy(fontWeight = FontWeight.SemiBold), color = palette.accent)
                }
            }
            Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.cell)) {
                BoundRow(L("At least"), shortest, maxMinutes, locale, ::setAtLeast,
                    L("Exercises shorter than this are hidden. An exercise's length is the time shown under its name when you open it."))
                Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(palette.separator))
                BoundRow(L("At most"), longest, maxMinutes, locale, ::setAtMost,
                    L("Exercises longer than this are hidden. Turning it below “At least” moves that down too."))
                Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(palette.separator))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        .explain(L("How many exercises the list shows with these lengths, your other filters and the search."))
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(L("Matching exercises"), style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
                    Text(java.text.NumberFormat.getIntegerInstance(locale).format(matchCount),
                        style = TextStyles.body.copy(fontFeatureSettings = "tnum"), color = palette.secondaryLabel)
                }
            }
        }
    }
}

/** A bound's title and its wheels, minutes and seconds. */
@Composable
private fun BoundRow(title: String, seconds: Int, maxMinutes: Int, locale: Locale, onChange: (Int) -> Unit, help: String) {
    val format = remember(locale) { MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = TextStyles.body, color = palette.label, modifier = Modifier.explain(help))
        Spacer(Modifier.weight(1f).width(8.dp))
        Row(Modifier.width(220.dp)) {
            WheelPicker((0..maxMinutes).toList(), min(seconds / 60, maxMinutes),
                label = { format.format(Measure(it, MeasureUnit.MINUTE)) },
                onSelect = { minutes -> onChange(minutes * 60 + seconds % 60) },
                modifier = Modifier.weight(1f), visibleRows = 3)
            WheelPicker((0..59).toList(), seconds % 60,
                label = { format.format(Measure(it, MeasureUnit.SECOND)) },
                onSelect = { s -> onChange(min(seconds / 60, maxMinutes) * 60 + s) },
                modifier = Modifier.weight(1f), visibleRows = 3)
        }
    }
}
