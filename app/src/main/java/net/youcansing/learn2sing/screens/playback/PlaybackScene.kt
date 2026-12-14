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
import net.youcansing.learn2sing.model.TextLabelBox
import net.youcansing.learn2sing.model.TextLetters
import net.youcansing.learn2sing.model.fittedTextLabelScales
import net.youcansing.learn2sing.model.midiTextFontSize
import net.youcansing.learn2sing.model.noteFitScale
import net.youcansing.learn2sing.model.textLabelMargin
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
    companion object {
        /** The share of the gap to the repetition's centre the playback screen closes on
         *  each frame it draws. Shared with the review screen, which replays the run's
         *  frames through it (see `PlaybackCenterTrack`). */
        const val playbackFactor = 0.08
    }

    private var shown: Double? = null
    val current: Double? get() = shown
    fun step(target: Double, factor: Double): Double {
        val next = shown?.let { it + (target - it) * factor } ?: target
        shown = next
        return next
    }
    fun reset() { shown = null }
}

/**
 * The pitch a finished run had at the vertical centre of the screen, all the way through
 * it, so the review screen can move up and down exactly as playback did while the singer
 * drags along its timeline. Worked out by replaying the run: the recording holds one
 * sample per frame the playback screen drew, at the beat that frame was drawn at, and that
 * screen stepped its `VerticalFollower` once on each of those frames.
 */
class PlaybackCenterTrack private constructor(frames: List<PitchSample>, repeatLayout: RepeatLayout,
                                             repetitionCenters: DoubleArray, lastBeat: Double) {
    private val beats = ArrayList<Double>()
    private val centers = ArrayList<Double>()

    constructor(frames: List<PitchSample>, repeatLayout: RepeatLayout, repetitionCenters: DoubleArray) :
        this(frames, repeatLayout, repetitionCenters, Double.POSITIVE_INFINITY)

    init {
        if (repeatLayout.count > 0 && repetitionCenters.isNotEmpty()) {
            val follower = VerticalFollower()
            // Up to and including the first frame past `lastBeat`, which is all `center`
            // reads for any beat up to it.
            for (frame in frames) {
                val index = kotlin.math.min(repetitionCenters.size - 1, repeatLayout.index(frame.beat))
                beats += frame.beat
                centers += follower.step(repetitionCenters[index], VerticalFollower.playbackFactor)
                if (frame.beat > lastBeat) break
            }
        }
    }

    /** The centre playback showed when the playhead was at `beat`, eased between the frames
     *  either side of it; held at the first or the last outside the run. null when empty. */
    fun center(beat: Double): Double? {
        if (beats.isEmpty()) return null
        if (beat <= beats.first()) return centers.first()
        if (beat >= beats.last()) return centers.last()
        var low = 0
        var high = beats.size - 1
        while (low < high) {
            val mid = (low + high) / 2
            if (beats[mid] < beat) low = mid + 1 else high = mid
        }
        val before = kotlin.math.max(0, low - 1)
        val span = beats[low] - beats[before]
        if (span <= 0) return centers[low]
        val t = (beat - beats[before]) / span
        return centers[before] + (centers[low] - centers[before]) * t
    }

    companion object {
        /** The centre at `beat`, replaying only the frames up to it. */
        fun center(beat: Double, frames: List<PitchSample>, repeatLayout: RepeatLayout, repetitionCenters: DoubleArray): Double? =
            PlaybackCenterTrack(frames, repeatLayout, repetitionCenters, beat).center(beat)
    }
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
    /** A copy of `label` kept at the written size, for measuring. */
    private val measure = Paint(label)
    private val labelWidths = HashMap<String, Float>()
    /** How wide a label's text is drawn at the size it was written at, in pixels. */
    fun labelWidth(text: String): Float = labelWidths.getOrPut(text) { measure.measureText(text) }
    val letterHeight: Float = TextLetters.letterHeight(measure)
    val letterReach = TextLetters.letterReach(measure)
    val counter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font.typeface(600)
        textSize = 15 * density
        color = android.graphics.Color.WHITE
        textAlign = Paint.Align.CENTER
    }
}

private fun gray(white: Float, alpha: Float = 1f) = Color(white, white, white, alpha)

/**
 * Where the playhead is along the exercise, for the timeline drawn across the foot of the
 * scene: during playback when Settings ▸ Visuals ▸ Playback ▸ Timeline is on, and always
 * on the review screen, where it is also dragged to get around.
 */
data class PlaybackTimelineMark(
    /** How far through, from 0 at the start of the bar to 1 at its end. */
    val progress: Double,
    /** Whether the handle is drawn at `progress`: only while a finger drags along the
     *  review screen's bar. */
    val showsHandle: Boolean = false,
)

/** The timeline's geometry, in points (multiply by the density), shared by everything
 *  that draws it and by the review screen, which tells a drag along it apart. */
object PlaybackTimeline {
    const val thickness = 4f
    /** From the foot of what the bars leave visible up to the middle of the bar. */
    const val bottomInset = 14f
    /** From each side of the note area in to the bar's rounded ends. */
    const val sideInset = 16f
    const val handleRadius = 9f
    const val handleGlow = 6f
    /** How much higher the repetition badge sits while the bar is drawn under it. */
    const val clearance = 26f
    /** From the middle of the bar up to where the pitch names and the playhead stop. */
    const val headroom = 10f
    /** The room it all takes up above the foot of what is visible. */
    const val footprint = bottomInset + headroom
    /** Height of the strip along the bar that a drag can start in. */
    const val touchHeight = 40f

    /** Height of the middle of the bar, in pixels, on a scene `height` px tall with
     *  `safeBottom` px of it covered at the foot. */
    fun y(height: Float, safeBottom: Float, d: Float): Float = height - safeBottom - bottomInset * d

    /** Where the bar starts and ends across a scene `width` px wide. */
    fun ends(width: Float, pianoW: Float, d: Float): Pair<Float, Float> {
        val start = pianoW + sideInset * d
        return start to max(start, width - sideInset * d)
    }

    /** The stretch of the playback timeline the bar stands for: from the first note to
     *  the end of the last, ghost notes included. null when there is nothing to play. */
    fun span(notes: List<MIDINote>, ghosts: List<MIDINote>): ClosedFloatingPointRange<Double>? {
        var first = Double.POSITIVE_INFINITY
        var last = Double.NEGATIVE_INFINITY
        for (note in notes) { first = min(first, note.beat); last = max(last, note.beat + note.length) }
        for (note in ghosts) { first = min(first, note.beat); last = max(last, note.beat + note.length) }
        return if (first <= last) first..last else null
    }

    /** How far through `span` the playhead at `beat` is, held between 0 and 1. */
    fun progress(beat: Double, span: ClosedFloatingPointRange<Double>?): Double {
        if (span == null || span.endInclusive <= span.start) return 0.0
        return min(max((beat - span.start) / (span.endInclusive - span.start), 0.0), 1.0)
    }
}

/** The timeline itself: the whole bar faintly, the part already played in full, and the
 *  handle while one is being dragged. */
private fun DrawScope.drawTimeline(mark: PlaybackTimelineMark, pianoW: Float, safeBottom: Float, color: Color, d: Float) {
    val (start, end) = PlaybackTimeline.ends(size.width, pianoW, d)
    if (end <= start) return
    val y = PlaybackTimeline.y(size.height, safeBottom, d)
    val progress = min(max(mark.progress, 0.0), 1.0)
    val x = start + (end - start) * progress.toFloat()
    val width = PlaybackTimeline.thickness * d
    drawLine(color.copy(alpha = color.alpha * 0.3f), Offset(start, y), Offset(end, y), width, StrokeCap.Round)
    // Nothing played yet draws nothing, rather than the dot a round cap would put there.
    if (progress > 0) drawLine(color, Offset(start, y), Offset(x, y), width, StrokeCap.Round)
    if (mark.showsHandle) {
        val r = PlaybackTimeline.handleRadius * d
        drawCircle(color.copy(alpha = color.alpha * 0.2f), r + PlaybackTimeline.handleGlow * d, Offset(x, y))
        drawCircle(color, r, Offset(x, y))
    }
}

/** How strongly a ghost note is drawn, as a share of an ordinary note's colour. */
private const val ghostNoteOpacity = 0.22f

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
    /** The notes played along with `notes` but never sung, drawn as faint copies of them
     *  underneath; nothing else here takes any notice of them. */
    ghosts: List<MIDINote> = emptyList(),
    /** Draws the timeline across the foot of the scene and lifts a badge at the bottom
     *  clear of it; null leaves it off. */
    timeline: PlaybackTimelineMark? = null,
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
    // The foot: the bottom edge, or a little above the timeline while that is drawn.
    val headFoot = if (timeline != null)
        max(headTop, PlaybackTimeline.y(size.height, safeBottom, d) - PlaybackTimeline.headroom * d)
    else size.height
    val nameFontSize = min(rowH * 0.55f, 11 * d)
    val rowMargin = max(rowH / 2, nameFontSize * 0.7f)
    val namePitches: List<Int> = if (settings.showPitches && rowH >= 9 * d) {
        (lo..hi).filter { pitch ->
            val y = layout.y(pitch.toDouble())
            y - rowMargin >= headTop && y + rowMargin <= headFoot
        }
    } else emptyList()
    val headLineTop = namePitches.lastOrNull()?.let { layout.y(it.toDouble()) - rowH / 2 } ?: headTop
    val headBottom = namePitches.firstOrNull()?.let { layout.y(it.toDouble()) + rowH / 2 } ?: headFoot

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

    // The ghost notes first, so a note sung at the same pitch covers its ghost rather
    // than being veiled by it. They take the notes' own colours, lighting up as they
    // sound like any other note, at a fraction of their strength.
    val noteStroke = Stroke(1 * d)
    fun drawNote(note: MIDINote, opacity: Float) {
        val noteX = layout.x(note.beat, beat)
        val noteW = (note.length * layout.beatPx).toFloat()
        val left = max(noteX, pianoW)
        val right = min(noteX + noteW, size.width)
        if (right <= left) return
        val cy = layout.y(note.pitch.toDouble())
        val rect = Rect(left, cy - rowH / 2 + 1 * d, right - 1 * d, cy - rowH / 2 + 1 * d + max(1 * d, rowH - 2 * d))
        val radius = max(0f, min((settings.noteRoundness * rect.height / 2).toFloat(), min(rect.width / 2, rect.height / 2)))
        val active = beat >= note.beat && beat < note.beat + note.length
        val base = if (active) settings.playingNoteColor else settings.noteColor
        val fill = base.copy(alpha = base.alpha * opacity)
        val edge = if (active) fill else base.copy(alpha = base.alpha * 0.7f * opacity)
        drawRoundRect(fill, rect.topLeft, rect.size, CornerRadius(radius))
        drawRoundRect(edge, rect.topLeft, rect.size, CornerRadius(radius), style = noteStroke)
    }
    for (ghost in ghosts) drawNote(ghost, ghostNoteOpacity)
    for (note in notes) drawNote(note, 1f)

    // Text labels, centred on the beat the editor placed them by, at the size they were
    // written at unless they have to shrink to keep clear of notes a faster repetition
    // squeezes in on them, or of other labels.
    if (texts.isNotEmpty()) {
        val xs = FloatArray(texts.size) { layout.x(texts[it].centreBeat, beat) }
        val halves = FloatArray(texts.size) { paints.labelWidth(texts[it].text) / 2 }
        fun reaches(i: Int, from: Float, to: Float) = xs[i] + halves[i] > from && xs[i] - halves[i] < to
        val shown = texts.indices.filter { reaches(it, pianoW, size.width) }
        if (shown.isNotEmpty()) {
            val margin = textLabelMargin * d
            val left = shown.minOf { xs[it] - halves[it] }
            val right = shown.maxOf { xs[it] + halves[it] }
            // Fitted against every neighbour within reach, on screen or not, so a label
            // doesn't change size as a neighbour scrolls in.
            val near = texts.indices.filter { reaches(it, left - margin, right + margin) }
            val fitted = fittedTextLabelScales(near.map { i ->
                val label = texts[i]
                TextLabelBox(xs[i], layout.y(label.pitch.toDouble()), halves[i] * 2, paints.letterHeight,
                    label.noteFitScale(halves[i], paints.letterReach, layout.beatPx, rowH, margin))
            }, margin)
            val scaleOf = HashMap<Int, Double>(near.size * 2)
            near.forEachIndexed { k, i -> scaleOf[i] = fitted[k] }
            val paint = paints.label
            paint.color = settings.textColor.toArgb()
            canvas.save()
            canvas.clipRect(pianoW, 0f, size.width, size.height)
            for (i in shown) {
                val label = texts[i]
                val y = layout.y(label.pitch.toDouble())
                if (y <= -24 * d || y >= size.height + 24 * d) continue
                paint.textSize = midiTextFontSize * d * (scaleOf[i] ?: 1.0).toFloat()
                val m = paint.fontMetrics
                canvas.drawText(label.text, xs[i], y - (m.ascent + m.descent) / 2, paint)
            }
            canvas.restore()
            paint.textSize = midiTextFontSize * d
        }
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
                (lo..hi).filter { layout.y(it.toDouble()) in headTop..headFoot }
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
        val belowBadge = safeBottom + if (timeline != null) PlaybackTimeline.clearance * d else 0f
        val bottomY = size.height - belowBadge - margin - badgeH
        val origin = when (settings.repetitionCounterPosition) {
            RepetitionCounterPosition.TopRight -> Offset(size.width - margin - badgeW, topY)
            RepetitionCounterPosition.BottomLeft -> Offset(margin, bottomY)
            RepetitionCounterPosition.BottomMiddle -> Offset((size.width - badgeW) / 2, bottomY)
            RepetitionCounterPosition.BottomRight -> Offset(size.width - margin - badgeW, bottomY)
        }
        drawRoundRect(Color.Black.copy(alpha = 0.55f), origin, Size(badgeW, badgeH), CornerRadius(badgeH / 2))
        canvas.drawText(text, origin.x + badgeW / 2, origin.y + badgeH / 2 - (metrics.ascent + metrics.descent) / 2, paint)
    }

    // Last of all, so neither the notes nor the singing indicator can cover it.
    if (timeline != null) drawTimeline(timeline, pianoW, safeBottom, settings.timelineColor, d)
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
