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

/** Lay this exercise's repetitions out over a pattern `span` beats long. `items` is how
 *  many notes, ghost notes and labels each repetition lays out, which caps how many
 *  repetitions there are (see `playedRepeatCount`). */
fun Exercise.repeatLayout(span: Double, items: Int = 0): RepeatLayout =
    RepeatLayout.of(span, playedRepeatCount(items)) { rep -> if (bpm > 0) bpm / tempo(rep) else 1.0 }

/** Cumulative semitone offset for a repetition, flipping direction once after
 *  `switchDirectionAfter` repetitions. Counted out rather than walked, with the settings
 *  held inside their limits first so the product can't overflow. */
fun Exercise.cumulativeTranspose(rep: Int): Int {
    val step = transposePerRepeat.coerceIn(ExerciseLimits.transposePerRepeat.first, ExerciseLimits.transposePerRepeat.last)
    val switchAfter = max(0, switchDirectionAfter)
    val r = min(rep, ExerciseLimits.repeatCount.last)
    if (r <= 0) return 0
    if (switchAfter <= 0) return r * step
    // The first `switchAfter` repetitions (including the untransposed one at r == 0) go
    // in the initial direction; from there on it's reversed.
    val forward = min(r, switchAfter - 1)
    val back = r - forward
    return (forward - back) * step
}

/** An exercise's saved pattern laid out over its repetitions, the way playback plays it. */
data class ExerciseTimeline(
    val notes: List<MIDINote> = emptyList(),
    val texts: List<MIDIText> = emptyList(),
    /** The ghost notes played along with it, expanded identically too. Never sung or
     *  scored: they are only heard — in place of `notes` wherever they sound (see
     *  `soundingNotes`) — and drawn faintly. */
    val ghosts: List<MIDINote> = emptyList(),
    val repeats: RepeatLayout = RepeatLayout(),
    /** Vertical centre of each repetition, which playback recentres on. */
    val centers: DoubleArray = DoubleArray(0),
    /** Furthest content from a repetition's centre (a note, a ghost note or a label), in
     *  semitones. */
    val maxExtent: Double = 0.0,
)

/** Where each note of `pattern` lies from `label`'s middle, nearest first: how many beats
 *  to its side and how many rows above or below. A note whose beats the middle sits in is
 *  left out (see `MIDIText.noteFitScale`). */
private fun noteGaps(label: MIDIText, pattern: List<MIDINote>): List<MIDIText.NoteGap> {
    val centre = label.centreBeat
    val gaps = ArrayList<MIDIText.NoteGap>()
    for (note in pattern) {
        val beats = when {
            note.beat + note.length <= centre -> centre - (note.beat + note.length)
            note.beat >= centre -> note.beat - centre
            else -> continue
        }
        gaps += MIDIText.NoteGap(beats, note.pitch - label.pitch)
    }
    gaps.sortBy { it.beats }
    return gaps
}

/** Expand `pattern` (and the `labels` written over it, and the `ghosts` played along with
 *  it) into the timeline this exercise plays: every repetition in its place, at its own
 *  tempo and transposition, finally moved to fit `vocalRange` (or left where it is for
 *  null). */
fun Exercise.timeline(pattern: List<MIDINote>, labels: List<MIDIText> = emptyList(),
                      ghosts: List<MIDINote> = emptyList(),
                      vocalRange: VocalRange? = null): ExerciseTimeline {
    // A ghost note left ringing past the last note is part of the repetition too, so the
    // next one doesn't start on top of it.
    val patternEnd = max(pattern.maxOfOrNull { it.beat + it.length } ?: 0.0,
        ghosts.maxOfOrNull { it.beat + it.length } ?: 0.0)
    val span = ceil(patternEnd) + max(0.0, beatsBetweenReps)
    // Never more repetitions than keep the whole run inside `ExerciseLimits.timelineItems`.
    val layout = repeatLayout(span, pattern.size + ghosts.size + labels.size)
    val repeats = layout.count
    val shift = pitchShift.coerceIn(ExerciseLimits.pitchShift.first, ExerciseLimits.pitchShift.last)

    val expanded = ArrayList<MIDINote>(pattern.size * repeats)
    val expandedTexts = ArrayList<MIDIText>(labels.size * repeats)
    val expandedGhosts = ArrayList<MIDINote>(ghosts.size * repeats)
    // How far each label is from the notes around it, which is what says how far it has
    // to shrink in a squeezed repetition. Measured once: the gaps are the pattern's own.
    val gaps = labels.map { noteGaps(it, pattern) }
    for (rep in 0 until repeats) {
        val transpose = cumulativeTranspose(rep)
        val start = layout.starts[rep]
        val scale = layout.scales[rep]
        fun placed(note: MIDINote) = MIDINote(
            id = UUID.randomUUID(),
            pitch = note.pitch + shift + transpose,
            beat = start + note.beat * scale,
            length = note.length * scale,
        )
        for (note in pattern) expanded += placed(note)
        for (note in ghosts) expandedGhosts += placed(note)
        for ((i, label) in labels.withIndex()) {
            val moved = label.copy(id = UUID.randomUUID(), pitch = label.pitch + shift + transpose)
                .withCentreBeat(start + label.centreBeat * scale)
            // How far it shrinks to keep clear of the notes a squeeze brings closer depends
            // on how many pixels the screen drawing it gives a beat, so that's left to the
            // screen; the label carries what it needs to work it out.
            expandedTexts += moved.copy(noteGaps = gaps[i], tempoScale = scale)
        }
    }

    // Measured on the notes alone, since those are what the voice has to reach; the
    // labels and ghost notes move with them.
    var vocalShift = 0
    if (vocalRange != null && expanded.isNotEmpty()) {
        val lo = expanded.minOf { it.pitch }
        val hi = expanded.maxOf { it.pitch }
        vocalShift = vocalRange.fitTranspose(lo, hi)
    }
    // Last, everything is kept on a MIDI note: settings well inside their own limits can
    // still carry a run off the keyboard, and such a run plays its far end at the edge of
    // the keyboard rather than not at all.
    val keyLow = ExerciseLimits.pitch.first
    val keyHigh = ExerciseLimits.pitch.last
    for (i in expanded.indices) {
        val n = expanded[i]
        val p = (n.pitch + vocalShift).coerceIn(keyLow, keyHigh)
        if (p != n.pitch) expanded[i] = n.copy(pitch = p)
    }
    for (i in expandedTexts.indices) {
        val t = expandedTexts[i]
        val p = (t.pitch + vocalShift).coerceIn(keyLow, keyHigh)
        if (p != t.pitch) expandedTexts[i] = t.copy(pitch = p)
    }
    for (i in expandedGhosts.indices) {
        val n = expandedGhosts[i]
        val p = (n.pitch + vocalShift).coerceIn(keyLow, keyHigh)
        if (p != n.pitch) expandedGhosts[i] = n.copy(pitch = p)
    }

    var centers = DoubleArray(0)
    var maxExtent = 0.0
    if (pattern.isNotEmpty()) {
        val pMin = pattern.minOf { it.pitch }
        val pMax = pattern.maxOf { it.pitch }
        val baseMid = (pMin + pMax) / 2.0
        centers = DoubleArray(repeats) { rep ->
            (baseMid + (shift + cumulativeTranspose(rep) + vocalShift)).coerceIn(keyLow.toDouble(), keyHigh.toDouble())
        }
        var contentMax = pMax.toDouble()
        var contentMin = pMin.toDouble()
        for (label in labels) {
            contentMax = max(contentMax, label.pitch.toDouble())
            contentMin = min(contentMin, label.pitch.toDouble())
        }
        for (ghost in ghosts) {
            contentMax = max(contentMax, ghost.pitch.toDouble())
            contentMin = min(contentMin, ghost.pitch.toDouble())
        }
        maxExtent = max(contentMax - baseMid, baseMid - contentMin)
    }
    return ExerciseTimeline(expanded, expandedTexts, expandedGhosts, layout, centers, maxExtent)
}

/** How long this exercise's music lasts, in seconds: every repetition at its tempo and the
 *  silence between them, without the count-in. Ghost notes are left out: they are played
 *  rather than sung, so they can't carry an exercise over the minimum either. */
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

/** How long a run lasts as playback schedules it, in seconds: the silent lead-in, `notes`
 *  and `ghosts` (an expanded timeline's) played out to whichever ends last, and the beat
 *  waited at the end. What a finished run adds to the practice calendar. Unlike
 *  `runDuration` it counts a ghost note left ringing past the last sung one. */
fun scheduledRunDuration(notes: List<MIDINote>, ghosts: List<MIDINote>, bpm: Double): Double {
    val lastBeat = max(notes.maxOfOrNull { it.beat + it.length } ?: 0.0,
        ghosts.maxOfOrNull { it.beat + it.length } ?: 0.0)
    return (lastBeat + playbackLeadInBeats + 1.0) * (60.0 / bpm)
}

// MARK: - What is heard

/**
 * What an exercise sounds like, as the notes to play: every ghost note, and the notes of
 * `melody` wherever no ghost note is sounding. A ghost note over part of a note silences
 * that part and nothing more, so a note the ghosts cover the first half of is heard for its
 * second half, struck again where they stop. Only the sound changes: the notes are still
 * what is sung and scored, silenced or not.
 *
 * Ghost notes of one pitch that overlap are played as a single note, since the player lets
 * go of every voice of a pitch at the first note-off and would cut the longer of them
 * short. Ones that only touch stay two notes, struck twice.
 */
fun soundingNotes(melody: List<MIDINote>, ghosts: List<MIDINote>): List<MIDINote> {
    if (ghosts.isEmpty()) return melody
    val slack = 1e-9
    val covered = mergedSpans(ghosts, joiningTouching = true)
    val heard = ArrayList<MIDINote>(melody.size + ghosts.size)
    fun play(note: MIDINote, start: Double, end: Double) {
        if (end - start <= slack) return
        heard += MIDINote(pitch = note.pitch, beat = start, length = end - start)
    }
    // The covered stretches are in order and apart, so the first one a note can meet is
    // found by bisection.
    fun firstSpan(endingAfter: Double): Int {
        var low = 0
        var high = covered.size
        while (low < high) {
            val middle = (low + high) / 2
            if (covered[middle].second > endingAfter) high = middle else low = middle + 1
        }
        return low
    }
    for (note in melody) {
        var start = note.beat
        val end = note.beat + note.length
        var index = firstSpan(start)
        while (index < covered.size && covered[index].first < end) {
            play(note, start, covered[index].first)
            start = covered[index].second
            index += 1
        }
        play(note, start, end)
    }
    for ((pitch, sameNote) in ghosts.groupBy { it.pitch }) {
        for ((s, e) in mergedSpans(sameNote, joiningTouching = false)) {
            heard += MIDINote(pitch = pitch, beat = s, length = e - s)
        }
    }
    return heard
}

/** The stretches of the timeline `notes` sound over, in order, with the notes that overlap
 *  — and, with `joiningTouching`, the ones that butt up against each other — folded into
 *  one. */
private fun mergedSpans(notes: List<MIDINote>, joiningTouching: Boolean): List<Pair<Double, Double>> {
    val slack = 1e-9
    val spans = ArrayList<Pair<Double, Double>>()
    for (note in notes.sortedBy { it.beat }) {
        val end = note.beat + note.length
        val last = spans.lastOrNull()
        val joins = last != null && if (joiningTouching) note.beat <= last.second + slack else note.beat < last.second - slack
        if (joins) {
            spans[spans.size - 1] = last!!.first to max(last.second, end)
        } else {
            spans += note.beat to end
        }
    }
    return spans
}
