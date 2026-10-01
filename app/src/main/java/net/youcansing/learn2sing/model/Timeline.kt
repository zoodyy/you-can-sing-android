package net.youcansing.learn2sing.model

import java.util.Locale
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Where each repetition of an exercise's pattern sits on the timeline. A repetition made
 * to sound faster is squeezed by its `scale` (0.5 is twice the tempo), and every one after
 * it shifts along accordingly.
 */
class RepeatLayout private constructor(
    /** One repetition's length in beats at the exercise's own tempo. */
    val span: Double,
    /** The beat each repetition starts on, ascending. */
    val starts: DoubleArray,
    /** How each repetition's beats are scaled; same count as `starts`. */
    val scales: DoubleArray,
) {
    constructor() : this(0.0, DoubleArray(0), DoubleArray(0))

    val count: Int get() = starts.size

    /** Index of the repetition `beat` falls in, clamped so it can always index a
     *  per-repetition table. */
    fun index(beat: Double): Int {
        var low = 0
        var high = starts.size - 1
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (beat >= starts[mid] - 1e-6) low = mid else high = mid - 1
        }
        return max(0, low)
    }

    /** The beat `beats` beats of room before repetition `rep` begins comes out at. */
    fun beat(beats: Double, before: Int, startingAt: Double): Double {
        val scale = if (before >= 1 && before - 1 < scales.size) scales[before - 1] else 1.0
        return startingAt - beats * scale
    }

    companion object {
        /** `count` repetitions of `span` beats, the `rep`th scaled by `scale(rep)`. */
        fun of(span: Double, count: Int, scale: (Int) -> Double = { 1.0 }): RepeatLayout {
            val n = max(0, count)
            val starts = DoubleArray(n)
            val scales = DoubleArray(n)
            var start = 0.0
            for (rep in 0 until n) {
                val s = scale(rep)
                starts[rep] = start
                scales[rep] = s
                start += span * s
            }
            return RepeatLayout(span, starts, scales)
        }
    }
}

const val maxSpeedPerRepeat = 150
const val repetitionTempoMin = 20.0
const val repetitionTempoMax = 400.0
/** The silent beats playback counts in before the first note. */
const val playbackLeadInBeats = 6.0
/** The shortest an exercise may be and still be shared, in seconds of singing. */
const val minimumPublicDuration = 10.0

fun clearsMinimumPublicDuration(seconds: Double): Boolean = seconds >= minimumPublicDuration - 0.0001

/** Whether two names are the same public name: case and surrounding whitespace don't
 *  tell them apart. */
fun isSamePublicName(a: String, b: String): Boolean =
    a.trim().lowercase(Locale.ROOT) == b.trim().lowercase(Locale.ROOT)

/** Tempo of a repetition (0-based): `speedPerRepeat` faster than the one before it. */
fun Exercise.tempo(rep: Int): Double {
    val raw = bpm + rep * speedPerRepeat.toDouble()
    return min(max(raw, repetitionTempoMin), repetitionTempoMax)
}

fun Exercise.repeatLayout(span: Double): RepeatLayout =
    RepeatLayout.of(span, max(1, repeatCount)) { rep -> if (bpm > 0) bpm / tempo(rep) else 1.0 }

/** Cumulative semitone offset for a repetition, flipping direction once after
 *  `switchDirectionAfter` repetitions. */
fun Exercise.cumulativeTranspose(rep: Int): Int {
    val step = transposePerRepeat
    val switchAfter = switchDirectionAfter
    if (rep <= 0) return 0
    if (switchAfter <= 0) return rep * step
    var offset = 0
    for (r in 1..rep) {
        val direction = if (r >= switchAfter) -1 else 1
        offset += direction * step
    }
    return offset
}

/** An exercise's saved pattern laid out over its repetitions, the way playback plays it. */
data class ExerciseTimeline(
    val notes: List<MIDINote> = emptyList(),
    val texts: List<MIDIText> = emptyList(),
    val repeats: RepeatLayout = RepeatLayout(),
    /** Vertical centre of each repetition, which "follow notes vertically" recentres on. */
    val centers: DoubleArray = DoubleArray(0),
    /** Furthest content from a repetition's centre, in semitones. */
    val maxExtent: Double = 0.0,
)

/** How much clear room a label has either side of its middle, as a multiple of how far its
 *  own text reaches — what a squeezed repetition may spend. */
private fun textHeadroom(label: MIDIText, pattern: List<MIDINote>): Double {
    val centre = label.centreBeat
    val reach = midiTextReach(label.text)
    if (reach <= 0) return Double.POSITIVE_INFINITY
    var headroom = Double.POSITIVE_INFINITY
    for (note in pattern) {
        val gap = when {
            note.beat + note.length <= centre -> centre - (note.beat + note.length)
            note.beat >= centre -> note.beat - centre
            else -> continue
        }
        if (gap < reach) continue
        headroom = min(headroom, gap / reach)
    }
    return headroom
}

/** Expand `pattern` (and the labels over it) into the timeline this exercise plays: every
 *  repetition in its place, at its own tempo and transposition, finally moved to fit
 *  `vocalRange` (or left where it is for null). */
fun Exercise.timeline(pattern: List<MIDINote>, labels: List<MIDIText> = emptyList(),
                      vocalRange: VocalRange? = null): ExerciseTimeline {
    val patternEnd = pattern.maxOfOrNull { it.beat + it.length } ?: 0.0
    val span = ceil(patternEnd) + max(0.0, beatsBetweenReps)
    val layout = repeatLayout(span)
    val repeats = layout.count

    val expanded = ArrayList<MIDINote>(pattern.size * repeats)
    val expandedTexts = ArrayList<MIDIText>(labels.size * repeats)
    val headroom = labels.map { textHeadroom(it, pattern) }
    for (rep in 0 until repeats) {
        val transpose = cumulativeTranspose(rep)
        val start = layout.starts[rep]
        val scale = layout.scales[rep]
        for (note in pattern) {
            expanded += MIDINote(
                id = UUID.randomUUID(),
                pitch = note.pitch + pitchShift + transpose,
                beat = start + note.beat * scale,
                length = note.length * scale,
            )
        }
        for ((i, label) in labels.withIndex()) {
            val moved = label.copy(id = UUID.randomUUID(), pitch = label.pitch + pitchShift + transpose)
                .withCentreBeat(start + label.centreBeat * scale)
            expandedTexts += moved.copy(fontScale = min(1.0, headroom[i] * scale))
        }
    }

    var vocalShift = 0
    if (vocalRange != null && expanded.isNotEmpty()) {
        val lo = expanded.minOf { it.pitch }
        val hi = expanded.maxOf { it.pitch }
        vocalShift = vocalRange.fitTranspose(lo, hi)
        if (vocalShift != 0) {
            for (i in expanded.indices) expanded[i] = expanded[i].copy(pitch = expanded[i].pitch + vocalShift)
            for (i in expandedTexts.indices) expandedTexts[i] = expandedTexts[i].copy(pitch = expandedTexts[i].pitch + vocalShift)
        }
    }

    var centers = DoubleArray(0)
    var maxExtent = 0.0
    if (pattern.isNotEmpty()) {
        val pMin = pattern.minOf { it.pitch }
        val pMax = pattern.maxOf { it.pitch }
        val baseMid = (pMin + pMax) / 2.0
        centers = DoubleArray(repeats) { rep ->
            baseMid + (pitchShift + cumulativeTranspose(rep) + vocalShift)
        }
        val contentMax = max(pMax.toDouble(), labels.maxOfOrNull { it.pitch.toDouble() } ?: Double.NEGATIVE_INFINITY)
        val contentMin = min(pMin.toDouble(), labels.minOfOrNull { it.pitch.toDouble() } ?: Double.POSITIVE_INFINITY)
        maxExtent = max(contentMax - baseMid, baseMid - contentMin)
    }
    return ExerciseTimeline(expanded, expandedTexts, layout, centers, maxExtent)
}

/** How long this exercise's music lasts, in seconds: every repetition at its tempo and the
 *  silence between them, without the count-in. */
fun Exercise.contentDuration(pattern: List<MIDINote>): Double {
    if (bpm <= 0 || pattern.isEmpty()) return 0.0
    val patternEnd = pattern.maxOf { it.beat + it.length }
    val layout = repeatLayout(ceil(patternEnd) + max(0.0, beatsBetweenReps))
    val lastStart = if (layout.count > 0) layout.starts[layout.count - 1] else 0.0
    val lastScale = if (layout.count > 0) layout.scales[layout.count - 1] else 1.0
    val lastBeat = lastStart + patternEnd * lastScale
    return lastBeat * (60.0 / bpm)
}

/** How long a full run takes, in seconds: lead-in, the music, and the beat after it. */
fun Exercise.runDuration(pattern: List<MIDINote>): Double {
    if (bpm <= 0 || pattern.isEmpty()) return 0.0
    return contentDuration(pattern) + (playbackLeadInBeats + 1.0) * (60.0 / bpm)
}
