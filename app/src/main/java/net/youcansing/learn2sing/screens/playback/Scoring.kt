package net.youcansing.learn2sing.screens.playback

import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.PitchSample
import net.youcansing.learn2sing.model.PitchTravel
import net.youcansing.learn2sing.model.micDelayBeats
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Eases the singer's dot towards the latest pitch so it glides rather than jumps. */
class SingerIndicator {
    private var shown: Double? = null
    private var lastFrame: Double? = null
    private val timeConstant = 0.008

    fun step(target: Double?, time: Double): Double? {
        val last = lastFrame
        lastFrame = time
        if (target == null) {
            shown = null
            return null
        }
        val current = shown
        if (current == null || last == null) {
            shown = target
            return target
        }
        val elapsed = min(0.1, max(0.0, time - last))
        val next = current + (target - current) * (1 - exp(-elapsed / timeConstant))
        shown = next
        return next
    }
}

/** The singer's pitch, frame by frame: what is drawn (pruned as it scrolls off) and the
 *  whole run (kept for the review and the delay recognition). */
class PitchTrail {
    val samples = ArrayList<PitchSample>()
    val recording = ArrayList<PitchSample>()

    fun record(beat: Double, pitch: Double?) {
        val sample = PitchSample(beat, pitch ?: Double.NaN)
        samples += sample
        recording += sample
    }

    fun prune(before: Double) {
        val index = samples.indexOfFirst { it.beat >= before }
        if (index < 0) samples.clear() else if (index > 0) samples.subList(0, index).clear()
    }
}

/** Adds up, per note, how long the singer was within the target window while it played. */
class Scorer {
    var coveredBeats = DoubleArray(0)
        private set
    private var lastBeat: Double? = null
    private var tolerance = 0.0

    fun reset() {
        coveredBeats = DoubleArray(0)
        lastBeat = null
    }

    fun update(beat: Double, notes: List<MIDINote>, singerPitch: Double?, tolerance: Double, noteShift: Double) {
        this.tolerance = tolerance
        val last = lastBeat
        lastBeat = beat
        if (coveredBeats.size != notes.size) coveredBeats = DoubleArray(notes.size)
        if (last == null) return
        val dt = beat - last
        if (dt <= 0 || dt >= 0.5) return
        val pitch = singerPitch ?: return
        for (i in notes.indices) {
            val note = notes[i]
            if (beat >= note.beat + noteShift && beat < note.beat + note.length + noteShift &&
                abs(pitch - note.pitch) <= tolerance) {
                coveredBeats[i] += dt
            }
        }
    }

    fun score(notes: List<MIDINote>, bpm: Double): Int {
        val total = notes.sumOf { max(0.0, it.length) }
        if (total <= 0) return 0
        val required = PitchTravel.requiredBeats(notes, bpm)
        var earned = 0.0
        for (i in notes.indices) {
            val covered = if (i < coveredBeats.size) coveredBeats[i] else 0.0
            val hit = if (required[i] > 0) min(1.0, covered / required[i]) else if (covered > 0) 1.0 else 0.0
            earned += max(0.0, notes[i].length) * hit
        }
        return min(100, max(0, Math.round(earned / total * 100).toInt()))
    }

    fun rescored(samples: List<PitchSample>, notes: List<MIDINote>, noteShift: Double, bpm: Double): Int {
        val replay = Scorer()
        for (sample in samples) {
            replay.update(sample.beat, notes, sample.pitch.takeUnless { it.isNaN() }, tolerance, noteShift)
        }
        return replay.score(notes, bpm)
    }

    /** The microphone delay, in whole ms between `minMs` and `maxMs`, at which this run
     *  would have scored best (the one nearest zero among ties). */
    fun bestDelayMs(samples: List<PitchSample>, notes: List<MIDINote>, bpm: Double, minMs: Double, maxMs: Double): Double? {
        val lowestMs = ceil(minMs).toInt()
        val highestMs = floor(maxMs).toInt()
        val steps = highestMs - lowestMs
        if (steps <= 0 || notes.isEmpty() || bpm <= 0) return null
        val total = notes.sumOf { max(0.0, it.length) }
        if (total <= 0) return null
        val beatsPerMs = micDelayBeats(1.0, bpm)

        val heardBeat = ArrayList<Double>()
        val heardPitch = ArrayList<Double>()
        val heardDt = ArrayList<Double>()
        var previous: Double? = null
        for (sample in samples) {
            val prev = previous
            previous = sample.beat
            if (prev == null || sample.pitch.isNaN()) continue
            val dt = sample.beat - prev
            if (dt <= 0 || dt >= 0.5) continue
            heardBeat += sample.beat
            heardPitch += sample.pitch
            heardDt += dt
        }
        if (heardBeat.isEmpty()) return null

        val required = PitchTravel.requiredBeats(notes, bpm)
        val earned = DoubleArray(steps + 1)
        val change = DoubleArray(steps + 2)
        for (i in notes.indices) {
            val note = notes[i]
            val length = max(0.0, note.length)
            if (length <= 0) continue
            change.fill(0.0)
            for (k in heardBeat.indices) {
                if (abs(heardPitch[k] - note.pitch) > tolerance) continue
                val highest = (heardBeat[k] - note.beat) / beatsPerMs
                val lowest = (heardBeat[k] - note.beat - length) / beatsPerMs
                if (highest < lowestMs || lowest >= highestMs) continue
                val last = min(highestMs, floor(highest).toInt()) - lowestMs
                val first = max(lowestMs, floor(lowest).toInt() + 1) - lowestMs
                if (first > last) continue
                change[first] += heardDt[k]
                change[last + 1] -= heardDt[k]
            }
            var covered = 0.0
            for (k in 0..steps) {
                covered += change[k]
                val hit = if (required[i] > 0) min(1.0, max(0.0, covered) / required[i])
                else if (covered > 1e-9) 1.0 else 0.0
                earned[k] += length * hit
            }
        }
        val most = earned.maxOrNull() ?: 0.0
        var best: Int? = null
        for (k in 0..steps) {
            if (earned[k] < most - 1e-9) continue
            val ms = lowestMs + k
            val kept = best
            if (kept != null && abs(ms) > abs(kept)) continue
            best = ms
        }
        return best?.toDouble()
    }
}

enum class PlaybackMode { Normal, ClapDelayTest, SungDelayTest, PitchDetectionTrial }
