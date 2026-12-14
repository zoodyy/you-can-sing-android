package net.youcansing.learn2sing.visuals

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.i18n.L
import java.util.Locale
import kotlin.math.roundToInt

/** The app's accent colour (the iOS asset catalogue's AccentColor). */
val AppAccent = Color(0xFFCD49FD)

/** App-wide appearance choice. "System" follows the device's light/dark setting. */
enum class AppTheme(val raw: String) {
    System("System"),
    Light("Light"),
    Dark("Dark");

    /** Whether the theme forces dark, light, or (null) follows the device. */
    val forcesDark: Boolean?
        get() = when (this) {
            System -> null
            Light -> false
            Dark -> true
        }

    /** The appearance this theme actually puts the app in. */
    val isDark: Boolean get() = forcesDark ?: SystemAppearance.isDark

    companion object {
        const val storageKey = "appTheme"
        fun from(raw: String?): AppTheme = entries.firstOrNull { it.raw == raw } ?: System
        val current: AppTheme get() = from(Defaults.string(storageKey))
        val currentIsDark: Boolean get() = current.isDark
    }
}

/** The device's own light/dark setting, kept up to date by the activity. */
object SystemAppearance {
    var isDark by mutableStateOf(false)
}

/** Font family for the floating text labels on the playback screen. */
enum class PlaybackFont(val raw: String) {
    System("System"),
    Rounded("Rounded"),
    Serif("Serif"),
    Monospaced("Monospaced");

    companion object {
        fun from(raw: String?): PlaybackFont = entries.firstOrNull { it.raw == raw } ?: System
    }
}

enum class PlayheadStyle(val raw: String) {
    Line("Line"),
    Dots("Dots");

    companion object {
        fun from(raw: String?): PlayheadStyle = entries.firstOrNull { it.raw == raw } ?: Line
    }
}

enum class RepetitionCounterPosition(val raw: String) {
    TopRight("Top right"),
    BottomLeft("Bottom left"),
    BottomMiddle("Bottom middle"),
    BottomRight("Bottom right");

    companion object {
        fun from(raw: String?): RepetitionCounterPosition = entries.firstOrNull { it.raw == raw } ?: BottomRight
    }
}

// MARK: - Colour <-> hex

/** A colour from "#RRGGBB" or "#RRGGBBAA"; black for anything unparseable. */
fun colorFromHex(hex: String): Color {
    val cleaned = hex.trim().trim('#', ' ').uppercase(Locale.ROOT)
    val value = cleaned.toLongOrNull(16) ?: 0L
    return if (cleaned.length == 8) {
        Color(
            red = ((value shr 24) and 0xFF) / 255f,
            green = ((value shr 16) and 0xFF) / 255f,
            blue = ((value shr 8) and 0xFF) / 255f,
            alpha = (value and 0xFF) / 255f,
        )
    } else {
        Color(
            red = ((value shr 16) and 0xFF) / 255f,
            green = ((value shr 8) and 0xFF) / 255f,
            blue = (value and 0xFF) / 255f,
        )
    }
}

/** "#RRGGBB" — a colour picked without opacity. */
fun Color.hexString(): String = String.format(
    Locale.ROOT, "#%02X%02X%02X",
    (red * 255).roundToInt(), (green * 255).roundToInt(), (blue * 255).roundToInt())

/** "#RRGGBBAA" — for colours whose opacity matters (the singer indicator's). */
fun Color.hexStringWithAlpha(): String = String.format(
    Locale.ROOT, "#%02X%02X%02X%02X",
    (red * 255).roundToInt(), (green * 255).roundToInt(), (blue * 255).roundToInt(), (alpha * 255).roundToInt())

fun Color.argb(): Int = toArgb()

// MARK: - Stored keys & defaults

object VisualKeys {
    const val noteColor = "vis_noteColor"
    const val playingNoteColor = "vis_playingNoteColor"
    const val noteRoundness = "vis_noteRoundness"
    const val verticalZoom = "vis_verticalZoom"
    const val horizontalZoom = "vis_horizontalZoom"
    const val showLines = "vis_showHorizontalLines"
    const val background = "vis_backgroundColor"
    const val showKeyboard = "vis_showKeyboard"
    const val showPitches = "vis_showPitches"
    const val autoPitchNameColor = "vis_autoPitchNameColor"
    const val pitchNameColor = "vis_pitchNameColor"
    const val textColor = "vis_textColor"
    const val textFont = "vis_textFont"
    const val singerSize = "vis_singerSize"
    const val singerInnerColor = "vis_singerInnerColor"
    const val singerOuterColor = "vis_singerOuterColor"
    const val singerLineColor = "vis_singerLineColor"
    const val playheadColor = "vis_playheadColor"
    const val playheadStyle = "vis_playheadStyle"
    const val hideUnusedDots = "vis_hideUnusedDots"
    const val showRepetitionCounter = "vis_showRepetitionCounter"
    const val repetitionCounterPosition = "vis_repetitionCounterPosition"
    const val showTimeline = "vis_showTimeline"
    const val timelineColor = "vis_timelineColor"

    val all = listOf(
        noteColor, playingNoteColor, noteRoundness, verticalZoom, horizontalZoom,
        showLines, background, showKeyboard, showPitches,
        autoPitchNameColor, pitchNameColor, textColor, textFont, singerSize, singerInnerColor,
        singerOuterColor, singerLineColor, playheadColor, playheadStyle, hideUnusedDots,
        showRepetitionCounter, repetitionCounterPosition, showTimeline, timelineColor,
    )
}

object VisualDefaults {
    const val noteColor = "#34C759"
    const val playingNoteColor = "#FFFFFF"
    const val noteRoundness = 0.2
    const val verticalZoom = 1.0
    const val horizontalZoom = 1.0
    const val showLines = true
    const val background = "#0E0E14"
    const val showKeyboard = true
    const val showPitches = false
    const val autoPitchNameColor = true
    const val pitchNameColor = "#FFFFFF80"
    const val textColor = "#FF9500"
    val textFont = PlaybackFont.System.raw
    const val singerSize = 1.0
    const val singerInnerColor = "#00FFFFFF"
    const val singerOuterColor = "#FFFFFFFF"
    const val singerLineColor = "#00FFFFB2"
    const val playheadColor = "#FFFFFFFF"
    val playheadStyle = PlayheadStyle.Line.raw
    const val hideUnusedDots = false
    const val showRepetitionCounter = false
    val repetitionCounterPosition = RepetitionCounterPosition.BottomRight.raw
    const val showTimeline = false
    /** The accent, opaque: what a timeline is drawn in until it is given a colour of its
     *  own (the settings screen starts it at the note colour). */
    const val timelineColor = "#CD49FDFF"
}

object MenuVisualKeys {
    const val exercisePreviewColor = "menu_exercisePreviewColor"
}

object MenuVisualDefaults {
    val exercisePreviewColor: String get() = AppAccent.hexString()
}

/** The colour exercise pattern thumbnails are drawn in (Visuals ▸ Menus). */
val exercisePreviewColor: Color
    get() = colorFromHex(Defaults.string(MenuVisualKeys.exercisePreviewColor) ?: MenuVisualDefaults.exercisePreviewColor)

// MARK: - Resolved settings

/** The visual settings as ready-to-use values. */
data class VisualSettings(
    val noteColor: Color,
    val playingNoteColor: Color,
    val noteRoundness: Double,
    val verticalZoom: Double,
    val horizontalZoom: Double,
    val showHorizontalLines: Boolean,
    val backgroundColor: Color,
    val showKeyboard: Boolean,
    val showPitches: Boolean,
    val autoPitchNameColor: Boolean,
    val pitchNameColor: Color,
    val textColor: Color,
    val textFont: PlaybackFont,
    val singerSize: Double,
    val singerInnerColor: Color,
    val singerOuterColor: Color,
    val singerLineColor: Color,
    val playheadColor: Color,
    val playheadStyle: PlayheadStyle,
    val hideUnusedDots: Boolean,
    val showRepetitionCounter: Boolean,
    val repetitionCounterPosition: RepetitionCounterPosition,
    val showTimeline: Boolean = VisualDefaults.showTimeline,
    val timelineColor: Color = colorFromHex(VisualDefaults.timelineColor),
) {
    companion object {
        /** The current settings read straight from the store. */
        val current: VisualSettings get() = VisualTemplate.capturingCurrent("").settings
    }
}

/** The scene's fixed dimensions before zoom, in dp. */
const val playbackKeyboardWidth = 38f
const val playbackBeatWidth = 40f

/** Display names for the app-provided templates, translated; others as named. */
object VisualTemplateName {
    val appProvided = setOf(
        "Simplest - dark", "Simplest - light",
        "Piano Roll - dark", "Sunset - dark", "Terminal - dark", "Paper - light",
    )

    fun localized(name: String): String = if (name in appProvided) L(name) else name
}
