package net.youcansing.learn2sing.screens.playback

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.MIDIText
import net.youcansing.learn2sing.model.PitchSample
import net.youcansing.learn2sing.model.RepeatLayout
import net.youcansing.learn2sing.model.isBlack
import net.youcansing.learn2sing.model.midiTextChipWidth
import net.youcansing.learn2sing.model.midiTextFontSize
import net.youcansing.learn2sing.model.pitchName
import net.youcansing.learn2sing.visuals.PlaybackFont
import net.youcansing.learn2sing.visuals.PlayheadStyle
import net.youcansing.learn2sing.visuals.RepetitionCounterPosition
import net.youcansing.learn2sing.visuals.VisualSettings
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Where things go on the playback canvas: a semitone per row, a fixed playhead, the
 *  timeline scrolling past it. All in pixels. */
class SceneLayout(
    val size: Size,
    val pianoW: Float,
    val rowH: Float,
    val beatPx: Float,
    val playheadX: Float,
    val centerPitch: Double,
    val centerY: Float = size.height / 2,
) {
    fun y(pitch: Double): Float = centerY - ((pitch - centerPitch) * rowH).toFloat()
    fun x(noteBeat: Double, beat: Double): Float = playheadX + ((noteBeat - beat) * beatPx).toFloat()
    val topPitch: Int get() = min(127, ceil(centerPitch + centerY / rowH).toInt())
    val bottomPitch: Int get() = max(0, floor(centerPitch - (size.height - centerY) / rowH).toInt())
}

/** Eases the view's vertical centre towards each repetition's middle. */
class VerticalFollower {
    private var shown: Double? = null
    fun step(target: Double, factor: Double): Double {
        val next = shown?.let { it + (target - it) * factor } ?: target
        shown = next
        return next
    }
    fun reset() { shown = null }
}

/** The pitches the repetition being sung (or about to be) uses — the dots playhead's
 *  "hide unused dots". */
fun repetitionPitches(notes: List<MIDINote>, beat: Double, repeatLayout: RepeatLayout): Set<Int> {
    if (repeatLayout.count <= 1) return notes.map { it.pitch }.toSet()
    var firstRep = Int.MAX_VALUE
    var lastRep = Int.MIN_VALUE
    for (note in notes) {
        val rep = repeatLayout.index(note.beat)
        firstRep = min(firstRep, rep)
        lastRep = max(lastRep, rep)
    }
    if (firstRep > lastRep) return emptySet()
    var index = min(max(repeatLayout.index(beat), firstRep), lastRep)
    if (index < lastRep) {
        var end = Double.NEGATIVE_INFINITY
        for (note in notes) if (repeatLayout.index(note.beat) == index) end = max(end, note.beat + note.length)
        if (end > Double.NEGATIVE_INFINITY && beat >= end) index += 1
    }
    return notes.filter { repeatLayout.index(it.beat) == index }.map { it.pitch }.toSet()
}

fun PlaybackFont.typeface(weight: Int): Typeface {
    val family = when (this) {
        PlaybackFont.System -> Typeface.DEFAULT
        PlaybackFont.Rounded -> return RoundedTypeface.at(weight)
        PlaybackFont.Serif -> Typeface.SERIF
        PlaybackFont.Monospaced -> Typeface.MONOSPACE
    }
    return Typeface.create(family, weight, false)
}

/**
 * Nunito, bundled in its variable cut, standing in for iOS's SF Rounded — Android has no
 * rounded system face. One typeface per weight, set on the font's own weight axis.
 */
object RoundedTypeface {
    lateinit var assets: android.content.res.AssetManager
    private val cache = HashMap<Int, Typeface>()

    /** Nunito draws lighter than SF Rounded at the same nominal weight; one step up matches it. */
    private const val weightOffset = 100

    fun at(nominal: Int): Typeface = synchronized(cache) {
        cache.getOrPut(nominal) {
            val weight = (nominal + weightOffset).coerceAtMost(1000)
            runCatching {
                val font = android.graphics.fonts.Font.Builder(assets, "fonts/Nunito.ttf")
                    .setFontVariationSettings("'wght' $weight")
                    .setWeight(weight)
                    .build()
                Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(font).build())
                    .setStyle(android.graphics.fonts.FontStyle(weight, android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT))
                    .build()
            }.getOrNull() ?: Typeface.create(Typeface.SANS_SERIF, nominal, false)
        }
    }
}

/** The paints the scene draws its text with, made once per run rather than per frame. */
class ScenePaints(density: Float, font: PlaybackFont) {
    val name = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, 500, false) }
    val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font.typeface(600)
        textAlign = Paint.Align.CENTER
        textSize = midiTextFontSize * density
    }
    val counter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font.typeface(600)
        textSize = 15 * density
        color = android.graphics.Color.WHITE
        textAlign = Paint.Align.CENTER
    }
}

private fun gray(white: Float, alpha: Float = 1f) = Color(white, white, white, alpha)

/**
 * Draws one frame of the playback scene — the iOS app's `drawPlaybackScene`: rows (or a
 * plain background), the keyboard, pitch names, the notes, the text labels, the playhead,
 * the singer's trail and dot, and the repetition counter. `d` is pixels per point.
 */
fun DrawScope.drawPlaybackScene(
    layout: SceneLayout,
    beat: Double,
    notes: List<MIDINote>,
    texts: List<MIDIText>,
    trail: Path,
    singerPitch: Double?,
    settings: VisualSettings,
    paints: ScenePaints,
    d: Float,
    repetition: Pair<Int, Int>? = null,
    safeTop: Float = 0f,
    safeBottom: Float = 0f,
    playheadTop: Float = 0f,
    repeatLayout: RepeatLayout = RepeatLayout(),
) {
    val size = layout.size
    val pianoW = layout.pianoW
    val rowH = layout.rowH
    val lo = layout.bottomPitch
    val hi = layout.topPitch
    if (hi < lo) return
    val canvas = drawContext.canvas.nativeCanvas

    if (settings.showHorizontalLines) {
        val rowWidth = size.width - pianoW
        val black = gray(0.08f)
        val white = gray(0.14f)
        for (pitch in lo..hi) {
            val top = layout.y(pitch.toDouble()) - rowH / 2
            drawRect(if (isBlack(pitch)) black else white, Offset(pianoW, top), Size(rowWidth, rowH))
        }
        val lineColor = gray(0.2f)
        val hairline = 0.5f * d
        for (pitch in lo..hi + 1) {
            val y = layout.y(pitch.toDouble()) + rowH / 2
            drawLine(lineColor, Offset(pianoW, y), Offset(size.width, y), hairline)
        }
    } else {
        drawRect(settings.backgroundColor, Offset(pianoW, 0f), Size(size.width - pianoW, size.height))
    }

    if (settings.showKeyboard && pianoW > 0) {
        val keyW = pianoW - 1 * d
        val activePitches = HashSet<Int>()
        for (note in notes) if (beat >= note.beat && beat < note.beat + note.length) activePitches += note.pitch
        for (pitch in lo..hi) {
            val active = pitch in activePitches
            val color = when {
                active -> Color(0xFFFFCC00)
                isBlack(pitch) -> gray(0.07f)
                else -> gray(0.82f)
            }
            drawRect(color, Offset(0f, layout.y(pitch.toDouble()) - rowH / 2), Size(keyW, rowH))
        }
        drawLine(Color.Gray.copy(alpha = 0.4f), Offset(pianoW - 0.5f * d, 0f), Offset(pianoW - 0.5f * d, size.height), 1 * d)
    }

    val headTop = min(max(0f, playheadTop), size.height)
    val nameFontSize = min(rowH * 0.55f, 11 * d)
    val rowMargin = max(rowH / 2, nameFontSize * 0.7f)
    val namePitches: List<Int> = if (settings.showPitches && rowH >= 9 * d) {
        (lo..hi).filter { pitch ->
            val y = layout.y(pitch.toDouble())
            y - rowMargin >= headTop && y + rowMargin <= size.height
        }
    } else emptyList()
    val headLineTop = namePitches.lastOrNull()?.let { layout.y(it.toDouble()) - rowH / 2 } ?: headTop
    val headBottom = namePitches.firstOrNull()?.let { layout.y(it.toDouble()) + rowH / 2 } ?: size.height

    if (namePitches.isNotEmpty()) {
        val onKeys = settings.showKeyboard && pianoW > 0
        val paint = paints.name
        paint.textSize = nameFontSize
        paint.textAlign = if (onKeys) Paint.Align.CENTER else Paint.Align.LEFT
        val metrics = paint.fontMetrics
        val baselineShift = -(metrics.ascent + metrics.descent) / 2
        for (pitch in namePitches) {
            val y = layout.y(pitch.toDouble())
            paint.color = when {
                !settings.autoPitchNameColor -> settings.pitchNameColor.toArgb()
                onKeys -> if (isBlack(pitch)) Color.White.copy(alpha = 0.85f).toArgb() else Color.Black.copy(alpha = 0.7f).toArgb()
                else -> Color.White.copy(alpha = 0.5f).toArgb()
            }
            val x = if (onKeys) pianoW / 2 else pianoW + 4 * d
            canvas.drawText(pitchName(pitch), x, y + baselineShift, paint)
        }
    }

    val noteStroke = Stroke(1 * d)
    for (note in notes) {
        val noteX = layout.x(note.beat, beat)
        val noteW = (note.length * layout.beatPx).toFloat()
        val left = max(noteX, pianoW)
        val right = min(noteX + noteW, size.width)
        if (right <= left) continue
        val cy = layout.y(note.pitch.toDouble())
        val rect = Rect(left, cy - rowH / 2 + 1 * d, right - 1 * d, cy - rowH / 2 + 1 * d + max(1 * d, rowH - 2 * d))
        val radius = max(0f, min((settings.noteRoundness * rect.height / 2).toFloat(), min(rect.width / 2, rect.height / 2)))
        val active = beat >= note.beat && beat < note.beat + note.length
        val fill = if (active) settings.playingNoteColor else settings.noteColor
        val edge = if (active) settings.playingNoteColor else settings.noteColor.copy(alpha = settings.noteColor.alpha * 0.7f)
        drawRoundRect(fill, rect.topLeft, rect.size, CornerRadius(radius))
        drawRoundRect(edge, rect.topLeft, rect.size, CornerRadius(radius), style = noteStroke)
    }

    if (texts.isNotEmpty()) {
        val paint = paints.label
        paint.color = settings.textColor.toArgb()
        val metrics = paint.fontMetrics
        canvas.save()
        canvas.clipRect(pianoW, 0f, size.width, size.height)
        for (label in texts) {
            val x = layout.x(label.centreBeat, beat)
            val half = midiTextChipWidth(label.text) / 2 * 1.3f * d
            if (x + half <= pianoW || x - half >= size.width) continue
            val y = layout.y(label.pitch.toDouble())
            if (y <= -24 * d || y >= size.height + 24 * d) continue
            val scaled = midiTextFontSize * d * label.fontScale.toFloat()
            paint.textSize = scaled
            val m = if (label.fontScale == 1.0) metrics else paint.fontMetrics
            canvas.drawText(label.text, x, y - (m.ascent + m.descent) / 2, paint)
        }
        canvas.restore()
        paint.textSize = midiTextFontSize * d
    }

    val headColor = settings.playheadColor
    when (settings.playheadStyle) {
        PlayheadStyle.Line -> if (headBottom > headLineTop) {
            drawLine(headColor.copy(alpha = headColor.alpha * 0.12f), Offset(layout.playheadX, headLineTop),
                Offset(layout.playheadX, headBottom), 10 * d)
            drawLine(headColor, Offset(layout.playheadX, headLineTop), Offset(layout.playheadX, headBottom), 2 * d)
        }
        PlayheadStyle.Dots -> {
            val r = max(1 * d, min(rowH * 0.18f, 4 * d))
            val glowR = r + 3 * d
            var dotPitches = namePitches.ifEmpty {
                (lo..hi).filter { layout.y(it.toDouble()) in headTop..size.height }
            }
            if (settings.hideUnusedDots) {
                val used = repetitionPitches(notes, beat, repeatLayout)
                dotPitches = dotPitches.filter { it in used }
            }
            val glow = headColor.copy(alpha = headColor.alpha * 0.12f)
            for (pitch in dotPitches) {
                val centre = Offset(layout.playheadX, layout.y(pitch.toDouble()))
                drawCircle(glow, glowR, centre)
                drawCircle(headColor, r, centre)
            }
        }
    }

    clipRect(pianoW, 0f, size.width, size.height) {
        drawPath(trail, settings.singerLineColor, style = Stroke(2.5f * d, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    if (singerPitch != null) {
        val r = (min(rowH * 0.85f, 11 * d) * settings.singerSize).toFloat()
        val y = min(max(layout.y(singerPitch), r), size.height - r)
        drawCircle(settings.singerInnerColor, r, Offset(layout.playheadX, y))
        drawCircle(settings.singerOuterColor, r, Offset(layout.playheadX, y), style = Stroke(1.5f * d))
    }

    if (settings.showRepetitionCounter && repetition != null && repetition.second > 1) {
        val text = "${repetition.first}/${repetition.second}"
        val paint = paints.counter
        val textW = paint.measureText(text)
        val metrics = paint.fontMetrics
        val textH = metrics.descent - metrics.ascent
        val padH = 9 * d
        val padV = 4 * d
        val badgeW = textW + 2 * padH
        val badgeH = textH + 2 * padV
        val margin = 10 * d
        val topY = safeTop + margin
        val bottomY = size.height - safeBottom - margin - badgeH
        val origin = when (settings.repetitionCounterPosition) {
            RepetitionCounterPosition.TopRight -> Offset(size.width - margin - badgeW, topY)
            RepetitionCounterPosition.BottomLeft -> Offset(margin, bottomY)
            RepetitionCounterPosition.BottomMiddle -> Offset((size.width - badgeW) / 2, bottomY)
            RepetitionCounterPosition.BottomRight -> Offset(size.width - margin - badgeW, bottomY)
        }
        drawRoundRect(Color.Black.copy(alpha = 0.55f), origin, Size(badgeW, badgeH), CornerRadius(badgeH / 2))
        canvas.drawText(text, origin.x + badgeW / 2, origin.y + badgeH / 2 - (metrics.ascent + metrics.descent) / 2, paint)
    }
}

/** The singer's trail as a path, broken wherever nothing was heard. */
fun trailPath(samples: List<PitchSample>, layout: SceneLayout, beat: Double, radius: Float, height: Float): Path {
    val path = Path()
    var penDown = false
    for (sample in samples) {
        if (sample.pitch.isNaN()) {
            penDown = false
            continue
        }
        val x = layout.x(sample.beat, beat)
        val y = min(max(layout.y(sample.pitch), radius), height - radius)
        if (penDown) path.lineTo(x, y) else {
            path.moveTo(x, y)
            penDown = true
        }
    }
    return path
}

/** How much to crop off the top and bottom of a preview `fullHeight` tall as the form
 *  under it scrolls `scrollOffset` up, keeping the band the notes are in. */
fun collapsingPreviewCrop(fullHeight: Float, bandTop: Float, bandBottom: Float, scrollOffset: Float, minHeight: Float): Pair<Float, Float> {
    val top = min(max(0f, bandTop), fullHeight)
    val bottom = min(max(top, bandBottom), fullHeight)
    val minimum = max(bottom - top, minHeight)
    val visible = min(fullHeight, max(minimum, fullHeight - max(0f, scrollOffset)))
    val cropped = fullHeight - visible
    val slackAbove = top
    val slackBelow = fullHeight - bottom
    val total = slackAbove + slackBelow
    val topCrop = if (total > 0) cropped * slackAbove / total else 0f
    return topCrop to (cropped - topCrop)
}
