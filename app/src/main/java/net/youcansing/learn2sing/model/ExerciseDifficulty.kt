package net.youcansing.learn2sing.model

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * How hard an exercise is to sing, read off the run it plays: 0 is trivial, 100 as hard as
 * the scale goes. A port of the iOS estimate — pace and leaps taken together one step at a
 * time, multiplied by the span the voice works over — with the same fitted constants, so
 * both apps rate the same exercise the same.
 */
object ExerciseDifficulty {
    private const val scale = 1.185
    private const val spanExponent = 0.6
    private const val leapFloor = 1.0
    private const val spanFloor = 2.0
    private const val softCeiling = 85.0
    private const val shortestStep = 0.1
    private const val reachWindow = 6.0
    private const val driftWeight = 0.15
    private const val simultaneousWithin = 0.001
    private const val edgeSlack = 1e-9

    private class Onset(val time: Double, val pitch: Double)

    /** The estimated difficulty, 0-100, or null with fewer than two notes or no tempo. */
    fun rating(exercise: Exercise, pattern: List<MIDINote>): Int? {
        if (exercise.bpm <= 0 || pattern.isEmpty()) return null
        val secondsPerBeat = 60.0 / exercise.bpm
        val played = exercise.timeline(pattern).notes

        val onsets = ArrayList<Onset>()
        val chord = ArrayList<Int>()
        var chordTime = 0.0
        fun closeChord() {
            if (chord.isEmpty()) return
            onsets += Onset(chordTime, chord.sumOf { it.toDouble() } / chord.size)
            chord.clear()
        }
        for (note in played.sortedBy { it.beat }) {
            val time = note.beat * secondsPerBeat
            if (chord.isEmpty() || time - chordTime > simultaneousWithin) {
                closeChord()
                chordTime = time
            }
            chord += note.pitch
        }
        closeChord()
        if (onsets.size <= 1) return null

        var motion = 0.0
        for (i in 1 until onsets.size) {
            val from = onsets[i - 1]
            val to = onsets[i]
            val interval = abs(to.pitch - from.pitch)
            motion += (interval + leapFloor) / max(to.time - from.time, shortestStep)
        }
        motion /= (onsets.size - 1).toDouble()

        val reach = meanReach(onsets)
        val travelled = onsets.maxOf { it.pitch } - onsets.minOf { it.pitch }
        val span = reach + driftWeight * (travelled - reach)

        val raw = scale * motion * (span + spanFloor).pow(spanExponent)
        return soften(raw).roundToInt()
    }

    /** The score a singer of average ability would be expected to get: the server's side
     *  of the same 0-100 scale. */
    fun expectedScore(rating: Int): Int = 100 - min(max(rating, 0), 100)

    private fun meanReach(onsets: List<Onset>): Double {
        val half = reachWindow / 2
        val highs = ArrayList<Int>()
        val lows = ArrayList<Int>()
        var highHead = 0
        var lowHead = 0
        var firstInWindow = 0
        var nextToAdd = 0
        var total = 0.0
        for (onset in onsets) {
            while (nextToAdd < onsets.size && onsets[nextToAdd].time <= onset.time + half + edgeSlack) {
                while (highs.size > highHead && onsets[highs.last()].pitch <= onsets[nextToAdd].pitch) highs.removeAt(highs.size - 1)
                highs += nextToAdd
                while (lows.size > lowHead && onsets[lows.last()].pitch >= onsets[nextToAdd].pitch) lows.removeAt(lows.size - 1)
                lows += nextToAdd
                nextToAdd += 1
            }
            while (onsets[firstInWindow].time < onset.time - half - edgeSlack) firstInWindow += 1
            while (highHead < highs.size && highs[highHead] < firstInWindow) highHead += 1
            while (lowHead < lows.size && lows[lowHead] < firstInWindow) lowHead += 1
            if (highHead >= highs.size || lowHead >= lows.size) continue
            total += onsets[highs[highHead]].pitch - onsets[lows[lowHead]].pitch
        }
        return total / onsets.size
    }

    private fun soften(raw: Double): Double {
        if (raw <= softCeiling) return max(raw, 0.0)
        val headroom = 100 - softCeiling
        return 100 - headroom * exp(-(raw - softCeiling) / headroom)
    }
}
