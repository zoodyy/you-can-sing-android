package net.youcansing.learn2sing.screens.playback

import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.PitchSample
import net.youcansing.learn2sing.model.PitchTravel
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * What the score screen's "Run Details" say about a finished run, worked out from the
 * recorded pitch line as iOS does: where the singer sat on the notes while holding them,
 * the average shape of the line across a note, and how fast the voice moved between
 * notes. Nothing of it is kept once the screen is left.
 */
class RunStatistics(
    /** Where the held notes were sung, on average, in cents off their centres; null when
     *  no note was sung clearly enough to measure. */
    val averageCents: Double?,
    val measuredNotes: Int,
    val noteCount: Int,
    /** The line averaged across a note, start to end, in cents; null where too few notes
     *  had a line there. */
    val averagePath: List<Double?>,
    val noteChanges: NoteChanges?,
) {
    class NoteChanges(
        val semitonesPerSecond: Double,
        val secondsPerChange: Double,
        val upwardSemitonesPerSecond: Double?,
        val downwardSemitonesPerSecond: Double?,
        val count: Int,
    )

    companion object {
        const val pathPoints = 40
        /** A note held further off than this is taken for one not sung at all. */
        const val sungGateCents = 150.0
        const val minimumHeldSeconds = 0.04
        const val pathClampCents = 300.0
        const val pathMinimumShare = 0.25
        const val longestRestSeconds = 0.25
        const val longestBreakSeconds = 0.12
        /** The share of a change measured, from 10% to 90% of the way. */
        const val measuredShare = 0.8

        fun measure(samples: List<PitchSample>, unsorted: List<MIDINote>, bpm: Double, noteShift: Double): RunStatistics {
            val notes = unsorted.sortedBy { it.beat }
            if (bpm <= 0 || notes.isEmpty()) {
                return RunStatistics(null, 0, notes.size, List(pathPoints) { null }, null)
            }
            val line = MeasuredLine(samples, noteShift, bpm)
            val required = PitchTravel.requiredBeats(notes, bpm)
            val held = arrayOfNulls<Double>(notes.size)
            var centsTotal = 0.0
            var heldTotal = 0.0
            for ((i, note) in notes.withIndex()) {
                val end = note.beat + note.length
                val hold = line.hold(note, end - required[i], end,
                    min(minimumHeldSeconds, required[i] * line.secondsPerBeat / 2)) ?: continue
                if (abs(hold.first) > sungGateCents) continue
                held[i] = note.pitch + hold.first / 100
                centsTotal += hold.first * hold.second
                heldTotal += hold.second
            }
            val measured = notes.indices.filter { held[it] != null }
            return RunStatistics(
                averageCents = if (heldTotal > 0) centsTotal / heldTotal else null,
                measuredNotes = measured.size,
                noteCount = notes.size,
                averagePath = averagePath(measured.map { notes[it] }, line),
                noteChanges = noteChanges(notes, held, required, line),
            )
        }

        private fun averagePath(notes: List<MIDINote>, line: MeasuredLine): List<Double?> {
            val sums = DoubleArray(pathPoints)
            val counts = IntArray(pathPoints)
            for (note in notes) {
                for ((k, value) in line.path(note, pathPoints, pathClampCents).withIndex()) {
                    if (value == null) continue
                    sums[k] += value
                    counts[k] += 1
                }
            }
            val needed = max(1, ceil(notes.size * pathMinimumShare).toInt())
            return List(pathPoints) { if (counts[it] >= needed) sums[it] / counts[it] else null }
        }

        private class Move(val up: Boolean, val semitones: Double, val seconds: Double)

        private fun noteChanges(notes: List<MIDINote>, held: Array<Double?>, required: DoubleArray, line: MeasuredLine): NoteChanges? {
            val moves = ArrayList<Move>()
            for (k in 1 until notes.size) {
                val before = notes[k - 1]
                val after = notes[k]
                val from = held[k - 1] ?: continue
                val to = held[k] ?: continue
                if (before.pitch == after.pitch) continue
                val rest = (after.beat - (before.beat + before.length)) * line.secondsPerBeat
                if (rest > longestRestSeconds || abs(to - from) < 0.5) continue
                val leaving = before.beat + before.length - required[k - 1]
                val seconds = line.moveSeconds(from, to, leaving, after.beat + after.length, longestBreakSeconds) ?: continue
                moves += Move(to > from, abs(to - from) * measuredShare, seconds)
            }
            if (moves.isEmpty()) return null
            fun speed(chosen: List<Move>): Double? {
                val seconds = chosen.sumOf { it.seconds }
                if (chosen.isEmpty() || seconds <= 0) return null
                return chosen.sumOf { it.semitones } / seconds
            }
            val overall = speed(moves) ?: return null
            val meanSeconds = moves.sumOf { it.seconds } / moves.size
            return NoteChanges(overall, meanSeconds / measuredShare, speed(moves.filter { it.up }),
                speed(moves.filter { !it.up }), moves.size)
        }
    }
}

/** The recorded line, moved back by the delay the score allowed for, ready to measure. */
private class MeasuredLine(samples: List<PitchSample>, noteShift: Double, bpm: Double) {
    val beats = DoubleArray(samples.size) { samples[it].beat - noteShift }
    /** NaN where nothing was heard. */
    val pitches = DoubleArray(samples.size) { samples[it].pitch }
    val secondsPerBeat = 60 / bpm

    private fun pitch(j: Int): Double? = pitches[j].takeIf { !it.isNaN() }

    fun index(atOrAfter: Double): Int {
        var low = 0
        var high = beats.size
        while (low < high) {
            val mid = (low + high) / 2
            if (beats[mid] < atOrAfter) low = mid + 1 else high = mid
        }
        return low
    }

    /** The median of where the line sat on `note` between two beats, in cents, and how
     *  long it was there; null when it wasn't there long enough. */
    fun hold(note: MIDINote, start: Double, end: Double, atLeast: Double): Pair<Double, Double>? {
        val cents = ArrayList<Double>()
        var seconds = 0.0
        for (j in index(start) until index(end)) {
            if (j <= 0) continue
            val pitch = pitch(j) ?: continue
            val step = beats[j] - beats[j - 1]
            if (step <= 0 || step >= longestStep) continue
            cents += (pitch - note.pitch) * 100
            seconds += step * secondsPerBeat
        }
        if (cents.isEmpty() || seconds < atLeast) return null
        cents.sort()
        val middle = cents.size / 2
        val median = if (cents.size % 2 == 0) (cents[middle - 1] + cents[middle]) / 2 else cents[middle]
        return median to seconds
    }

    /** The line across `note`, in `points` equal parts from its start to its end. */
    fun path(note: MIDINote, points: Int, clamp: Double): List<Double?> {
        if (note.length <= 0 || beats.size <= 1) return List(points) { null }
        val integral = DoubleArray(points)
        val covered = DoubleArray(points)
        val count = points.toDouble()
        fun cents(pitch: Double) = min(clamp, max(-clamp, (pitch - note.pitch) * 100))
        val first = max(1, index(note.beat))
        val last = min(beats.size - 1, index(note.beat + note.length))
        for (j in first..last) {
            val p0 = pitch(j - 1) ?: continue
            val p1 = pitch(j) ?: continue
            val t0 = (beats[j - 1] - note.beat) / note.length
            val t1 = (beats[j] - note.beat) / note.length
            if (t1 <= t0 || beats[j] - beats[j - 1] >= longestStep || t1 <= 0 || t0 >= 1) continue
            val c0 = cents(p0)
            val c1 = cents(p1)
            val firstPoint = max(0, (t0 * count).toInt())
            val lastPoint = min(points - 1, (t1 * count).toInt())
            for (k in firstPoint..lastPoint) {
                val a = max(k / count, t0)
                val b = min((k + 1) / count, t1)
                if (b <= a) continue
                val middle = (a + b) / 2
                integral[k] += (c0 + (c1 - c0) * (middle - t0) / (t1 - t0)) * (b - a)
                covered[k] += b - a
            }
        }
        val enough = 0.3 / count
        return List(points) { if (covered[it] >= enough) integral[it] / covered[it] else null }
    }

    /** How long the voice took from 10% to 90% of the way from `from` to `to`, looked
     *  for between two beats; null when the line broke for too long on the way. */
    fun moveSeconds(from: Double, to: Double, start: Double, end: Double, longestBreak: Double): Double? {
        val distance = to - from
        if (distance == 0.0) return null
        fun progress(j: Int): Double? = pitch(j)?.let { (it - from) / distance }
        val lower = index(start)
        val upper = index(end)
        if (lower >= upper) return null
        val arrived = (lower until upper).firstOrNull { (progress(it) ?: 0.0) >= 0.9 } ?: return null
        val left = (lower until arrived).lastOrNull { progress(it)?.let { p -> p <= 0.1 } ?: false } ?: return null
        var broken = 0.0
        for (j in (left + 1)..arrived) {
            val step = beats[j] - beats[j - 1]
            if (step < 0 || step >= longestStep) return null
            if (pitch(j) == null || pitch(j - 1) == null) broken += step * secondsPerBeat
        }
        if (broken > longestBreak) return null
        fun crossing(share: Double, a: Int, b: Int): Double {
            val pa = progress(a)
            val pb = progress(b)
            if (pa == null || pb == null || pb == pa) return beats[a]
            val along = min(1.0, max(0.0, (share - pa) / (pb - pa)))
            return beats[a] + along * (beats[b] - beats[a])
        }
        val next = ((left + 1)..arrived).firstOrNull { pitch(it) != null } ?: return null
        val previous = (left until arrived).lastOrNull { pitch(it) != null } ?: return null
        val seconds = (crossing(0.9, previous, arrived) - crossing(0.1, left, next)) * secondsPerBeat
        return if (seconds > 0 && seconds <= 1) seconds else null
    }

    companion object {
        /** A gap in the samples longer than this (in beats) is a break, not a step. */
        const val longestStep = 0.5
    }
}
