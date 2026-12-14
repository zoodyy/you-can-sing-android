package net.youcansing.learn2sing.ui

import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.KeyboardArrowDown
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import net.youcansing.learn2sing.i18n.LanguageManager
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** Five stars filled to `fraction`, coloured from green (easy) to red (hard). */
@Composable
fun DifficultyStars(fraction: Double, starSize: Dp = 14.dp, modifier: Modifier = Modifier) {
    val tint = difficultyTint(fraction, palette.isDark)
    val painter = rememberVectorPainter(Icons.Filled.Star)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(5) { index ->
            val fill = (fraction * 5 - index).coerceIn(0.0, 1.0).toFloat()
            Box(
                Modifier
                    .size(starSize)
                    .drawWithContent {
                        with(painter) { draw(size, colorFilter = ColorFilter.tint(Color.Gray.copy(alpha = 0.3f))) }
                        val width = size.width * fill
                        clipRect(left = if (rtl) size.width - width else 0f, right = if (rtl) size.width else width) {
                            with(painter) { draw(size, colorFilter = ColorFilter.tint(tint)) }
                        }
                    }
            )
        }
    }
}

fun difficultyTint(fraction: Double, dark: Boolean): Color {
    val hue = ((1 - fraction.coerceIn(0.0, 1.0)) * 0.33 * 360).toFloat()
    return if (dark) Color.hsv(hue, 0.85f, 0.95f) else Color.hsv(hue, 0.95f, 0.68f)
}

/** The wide tinted button at the bottom of the intro and lesson screens. */
@Composable
fun PrimaryButton(title: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                  help: String? = null, color: Color = palette.accent) {
    Box(
        modifier
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(color)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled, onClick = onClick)
            .explain(help)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(title, style = TextStyles.headline, color = Color.White, textAlign = TextAlign.Center)
    }
}

/** The square button next to it that skips ahead in a queue. */
@Composable
fun QueueSkipButton(contentDescription: String, help: String, onClick: () -> Unit,
                    icon: ImageVector = Icons.Filled.SkipNext, background: Color? = null) {
    Box(
        Modifier
            .heightIn(min = 54.dp)
            .widthIn(min = 54.dp)
            .clip(RoundedCornerShape(14.dp))
            .then(if (background != null) Modifier.background(background) else Modifier)
            .background(palette.accent.copy(alpha = 0.15f))
            .clickable(onClick = onClick)
            .explain(help)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = palette.accent, modifier = Modifier.size(22.dp))
    }
}

/** Where an exercise sits in the queue being played. */
data class QueuePosition(val position: Int, val count: Int) {
    fun title(word: String) = "$word ($position/$count)"
}

/** A bar of buttons along the bottom of a screen. */
@Composable
fun BottomBar(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

object Durations {
    /** "1 hr 5 min", or seconds under a minute — iOS's abbreviated units style. */
    fun practice(seconds: Int, locale: Locale = LanguageManager.language.locale): String {
        val format = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
        if (seconds in 1 until 60) return format.format(Measure(seconds, MeasureUnit.SECOND))
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        return if (hours > 0) {
            if (minutes > 0) format.formatMeasures(Measure(hours, MeasureUnit.HOUR), Measure(minutes, MeasureUnit.MINUTE))
            else format.format(Measure(hours, MeasureUnit.HOUR))
        } else format.format(Measure(minutes, MeasureUnit.MINUTE))
    }

    /** "3 min" / "45 sec" for an exercise's length. */
    fun short(seconds: Double, locale: Locale = LanguageManager.language.locale): String {
        val format = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
        val s = max(0, Math.round(seconds).toInt())
        if (s < 60) return format.format(Measure(s, MeasureUnit.SECOND))
        val minutes = s / 60
        val rest = s % 60
        return if (rest == 0) format.format(Measure(minutes, MeasureUnit.MINUTE))
        else format.formatMeasures(Measure(minutes, MeasureUnit.MINUTE), Measure(rest, MeasureUnit.SECOND))
    }

    fun clamp(value: Int, low: Int, high: Int) = min(max(value, low), high)
}

/** An exercise's length as the intro screen and the Exercises tab's length filter write
 *  it, "1 min 15 sec": with its seconds, since one exercise is short enough that "1 min"
 *  would hide most of a minute. Units that are zero are left out (iOS's condensed
 *  abbreviated units style). */
object ExerciseLength {
    fun text(seconds: Int, locale: Locale = LanguageManager.language.locale): String {
        val format = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
        val s = max(0, seconds)
        val parts = listOf(
            Measure(s / 3600, MeasureUnit.HOUR),
            Measure((s % 3600) / 60, MeasureUnit.MINUTE),
            Measure(s % 60, MeasureUnit.SECOND),
        ).filter { it.number.toInt() != 0 }
        if (parts.isEmpty()) return format.format(Measure(0, MeasureUnit.SECOND))
        return parts.joinToString(" ") { format.format(it) }
    }

    /** A range of lengths, both ends written as above. */
    fun text(range: IntRange, locale: Locale = LanguageManager.language.locale): String =
        "${text(range.first, locale)} \u2013 ${text(range.last, locale)}"
}

/** What a tab's title opens: the tab's settings, and its "Edit Categories" where it has one. */
class TabTitleMenu(
    val settingsTitle: String,
    val settingsScreen: net.youcansing.learn2sing.screens.settings.SettingsScreenID,
    val explanation: String,
    val editCategories: (() -> Unit)? = null,
)

/**
 * A navigation title that turns into an accent "Reordering" — popping in — while a row of
 * the list under it is being dragged. With a `menu`, the title has a small chevron beside
 * it and opens a menu: the tab's settings, and "Edit Categories" where the tab has one.
 */
@Composable
fun ReorderableTitle(title: String, isDragging: Boolean, menu: TabTitleMenu? = null) {
    val titleAlpha by androidx.compose.animation.core.animateFloatAsState(if (isDragging) 0f else 1f,
        androidx.compose.animation.core.tween(150), label = "title")
    val scale = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0.4f) }
    androidx.compose.runtime.LaunchedEffect(isDragging) {
        if (isDragging) {
            scale.snapTo(0.4f)
            scale.animateTo(2f, androidx.compose.animation.core.tween(180))
            scale.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 400f))
        }
    }
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Box(contentAlignment = Alignment.CenterStart) {
        if (menu == null) {
            Text(title, style = TextStyles.headline, color = palette.label, modifier = Modifier.alpha(titleAlpha))
        } else {
            Box {
                androidx.compose.foundation.layout.Row(
                    Modifier
                        .alpha(titleAlpha)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                        .clickable(enabled = !isDragging) { open = true }
                        .explain(menu.explanation)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, style = TextStyles.headline, color = palette.label, maxLines = 1)
                    Box(
                        Modifier
                            .padding(start = 7.dp)
                            .size(17.dp)
                            .background(palette.fill, androidx.compose.foundation.shape.CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.KeyboardArrowDown, null,
                            tint = palette.secondaryLabel, modifier = Modifier.size(14.dp))
                    }
                }
                androidx.compose.material3.DropdownMenu(open, { open = false }) {
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(menu.settingsTitle) },
                        leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Settings, null) },
                        onClick = {
                            open = false
                            net.youcansing.learn2sing.screens.AppNavigation.openSettings(menu.settingsScreen)
                        })
                    menu.editCategories?.let { edit ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(net.youcansing.learn2sing.i18n.L("Edit Categories")) },
                            leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Edit, null) },
                            onClick = { open = false; edit() })
                    }
                }
            }
        }
        Text(net.youcansing.learn2sing.i18n.L("Reordering"), style = TextStyles.headline, color = palette.accent,
            modifier = Modifier
                .alpha(1f - titleAlpha)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value })
    }
}

/** "3 months ago" in the app's language — iOS's RelativeDateTimeFormatter, full style. */
fun relativeTime(epochSeconds: Double, locale: Locale = LanguageManager.language.locale): String {
    val formatter = android.icu.text.RelativeDateTimeFormatter.getInstance(android.icu.util.ULocale.forLocale(locale))
    val seconds = max(0.0, System.currentTimeMillis() / 1000.0 - epochSeconds)
    val (amount, unit) = when {
        seconds >= 365.25 * 86400 -> seconds / (365.25 * 86400) to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.YEARS
        seconds >= 30.44 * 86400 -> seconds / (30.44 * 86400) to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.MONTHS
        seconds >= 7 * 86400 -> seconds / (7 * 86400) to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.WEEKS
        seconds >= 86400 -> seconds / 86400 to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.DAYS
        seconds >= 3600 -> seconds / 3600 to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.HOURS
        seconds >= 60 -> seconds / 60 to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.MINUTES
        else -> return formatter.format(android.icu.text.RelativeDateTimeFormatter.Direction.PLAIN,
            android.icu.text.RelativeDateTimeFormatter.AbsoluteUnit.NOW)
    }
    return formatter.format(kotlin.math.floor(amount), android.icu.text.RelativeDateTimeFormatter.Direction.LAST, unit)
}
