package net.youcansing.learn2sing.model

import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// How text labels are shrunk where they'd run into something (the iOS TextLabelFit.swift).
// Two things crowd a label: the notes around it, once a repetition sped up by "speed up
// per repetition" squeezes them closer than they were written, and the other labels.
// Either way the text shrinks about its middle, staying where it was placed, until there's
// `textLabelMargin` between it and whatever it was running into. Only something the text
// would actually run into counts: a note or label drawn clear above or below it never makes
// it shrink, however close it passes. Playback, the review screen, the exercise settings
// preview and the MIDI editor all fit their labels through here.

/** The room kept clear to the side between a label and a note it would otherwise run
 *  into, and between two labels, in dp. */
const val textLabelMargin = 4f

/** The smallest share of its written size a label is ever shrunk to. */
const val minimumTextLabelScale = 0.5

/** One label as the fitting sees it, in the pixels of the screen drawing it. */
data class TextLabelBox(
    val centreX: Float,
    val centreY: Float,
    val width: Float,
    val height: Float,
    /** The largest share of its size it may be drawn at for some other reason, such as the
     *  notes around it. 1 when nothing else holds it back. */
    val limit: Double = 1.0,
)

/**
 * The share of its written size each of `boxes` is drawn at, in the same order: as large
 * as its own `limit` allows, and small enough that no two labels come within `margin` of
 * each other side by side (one above the other, their letters only have to stop
 * overlapping). Two labels that crowd each other shrink alike. Never below
 * `minimumTextLabelScale`.
 */
fun fittedTextLabelScales(boxes: List<TextLabelBox>, margin: Float): DoubleArray {
    val scales = DoubleArray(boxes.size) { min(1.0, boxes[it].limit) }
    val m = margin.toDouble()
    for (i in boxes.indices) {
        val a = boxes[i]
        for (j in i + 1 until boxes.size) {
            val b = boxes[j]
            val dx = abs(a.centreX - b.centreX).toDouble()
            val dy = abs(a.centreY - b.centreY).toDouble()
            val halfWidths = (a.width + b.width) / 2.0
            val halfHeights = (a.height + b.height) / 2.0
            val sideBySide = if (halfWidths > 0) (dx - m) / halfWidths else Double.POSITIVE_INFINITY
            val stacked = if (halfHeights > 0) dy / halfHeights else Double.POSITIVE_INFINITY
            val fit = max(sideBySide, stacked)
            if (fit >= 1) continue
            scales[i] = min(scales[i], fit)
            scales[j] = min(scales[j], fit)
        }
    }
    for (i in scales.indices) scales[i] = max(minimumTextLabelScale, scales[i])
    return scales
}

/** How far a label's letters reach above and below the middle it's drawn at, at the size
 *  it was written at. */
data class TextLetterReach(val above: Float, val below: Float)

/**
 * The largest share of its written size this label may be drawn at and still keep clear
 * of the notes around it, when its text reaches `halfWidth` px either side of its middle
 * and its letters `reach` px above and below it, on a screen giving a beat `beatPx` px and
 * a row `rowH`. Always 1 at the written tempo. `margin` is `textLabelMargin` in px.
 */
fun MIDIText.noteFitScale(halfWidth: Float, reach: TextLetterReach, beatPx: Float, rowH: Float, margin: Float): Double {
    if (tempoScale >= 1 || halfWidth <= 0 || beatPx <= 0) return 1.0
    val half = halfWidth.toDouble()
    val m = margin.toDouble()
    // A note is drawn a row high, less a pixel above and below.
    val noteHalfHeight = max(1f, rowH - 2f).toDouble() / 2
    var fit = 1.0
    for (gap in noteGaps) {                                   // nearest first
        val written = gap.beats * beatPx
        val squeezed = written * tempoScale
        // Clear of this note to the side at full size, and so of every note further out.
        if (squeezed - m >= half) break
        val edge = abs(gap.rows) * rowH.toDouble() - noteHalfHeight
        val towards = (if (gap.rows > 0) reach.above else reach.below).toDouble()
        if (edge >= towards) continue                         // the letters stop short of its row
        if (written < half) continue                          // the text reached over it as written
        val clearance = min(m, written - half)
        val sideBySide = (squeezed - clearance) / half
        val outOfItsRow = if (towards > 0) edge / towards else 0.0
        fit = min(fit, max(sideBySide, outOfItsRow))
    }
    return fit
}

/** The letter measurements of a paint set up to draw labels at their written size. */
object TextLetters {
    private val rect = Rect()

    /** How tall the letters stand, from the top of a capital to the bottom of a descender. */
    fun letterHeight(paint: Paint): Float {
        val fm = paint.fontMetrics
        return capHeight(paint) + fm.descent
    }

    /** The same letters measured from the middle of the line a label is laid out in,
     *  which is the point it is drawn at. */
    fun letterReach(paint: Paint): TextLetterReach {
        val fm = paint.fontMetrics
        // How far the baseline sits below the middle of the line.
        val baseline = (-fm.ascent - fm.descent) / 2
        return TextLetterReach(above = capHeight(paint) - baseline, below = baseline + fm.descent)
    }

    private fun capHeight(paint: Paint): Float = synchronized(rect) {
        paint.getTextBounds("H", 0, 1, rect)
        rect.height().toFloat()
    }
}
