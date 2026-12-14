package net.youcansing.learn2sing.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The score screen's sound, worked out in full before it plays, as iOS does: a tick for
 * each number the count steps through (rising up the major scale towards the landing),
 * a thud and a chord as it lands, and the good news' notes after it — a short flourish,
 * or for a record or 100% a fanfare with sparkles. Stereo, at 48 kHz, with a touch of
 * room on it.
 */
class ScoreSoundtrack(ticks: DoubleArray, landing: Double, score: Int, celebration: Celebration,
                      celebrationDelay: Double) {

    /** What the good news adds after the landing. */
    enum class Celebration { None, Flourish, Record, Perfect }

    val left: FloatArray
    val right: FloatArray
    val frameCount: Int get() = left.size

    init {
        val mix = Mix(landing + celebrationDelay + tail(celebration))
        val steps = tickSteps(ticks.size)
        for ((i, time) in ticks.withIndex()) {
            val next = if (i + 1 < ticks.size) ticks[i + 1] else landing
            val progress = if (landing > 0) min(max(time / landing, 0.0), 1.0) else 1.0
            mix.add(Voice.tick(frequency(steps[i]), ring = min(max((next - time) * 0.7, 0.035), 0.16),
                within = mix.secondsAfter(time)),
                at = time, gain = (0.035 + 0.095 * progress.pow(1.5)).toFloat())
        }
        mix.add(Voice.thud(), at = landing, gain = 0.3f)
        val chord: List<Pair<Int, Float>> = when {
            score < 40 -> listOf(0 to -0.2f, 4 to 0.2f)
            score < 80 -> listOf(0 to -0.25f, 2 to 0.15f, 4 to 0.3f)
            else -> listOf(0 to -0.25f, 2 to 0.15f, 4 to 0.3f, 7 to -0.1f)
        }
        val chordGain = (0.06 + 0.03 * min(max(score, 0), 100) / 100.0).toFloat()
        for ((step, pan) in chord) {
            mix.add(Voice.chime(frequency(step), ring = 0.8, within = mix.secondsAfter(landing)),
                at = landing, gain = chordGain, pan = pan)
        }
        when (celebration) {
            Celebration.None -> {}
            Celebration.Flourish -> addFlourish(landing + celebrationDelay, mix)
            Celebration.Record, Celebration.Perfect -> addFanfare(celebration, landing + celebrationDelay, mix)
        }
        mix.finish()
        Room.apply(mix.left, mix.right, roomMix)
        left = mix.left
        right = mix.right
    }

    companion object {
        const val sampleRate = 48_000.0
        /** How much of the sound is the room's, as iOS's reverb mixes it. */
        const val roomMix = 0.15f

        private const val tonic = 84
        private val majorScale = intArrayOf(0, 2, 4, 5, 7, 9, 11)

        /** The frequency of a step of C major counted from C6, down for negative steps. */
        fun frequency(step: Int): Double {
            val octave = floor(step / 7.0).toInt()
            val midi = tonic + 12 * octave + majorScale[step - 7 * octave]
            return 440 * 2.0.pow((midi - 69) / 12.0)
        }

        /** The scale steps the ticks climb: the early ones in a narrow band an octave
         *  down, the last seven up the scale to the landing. */
        fun tickSteps(count: Int): IntArray {
            val early = max(count - 7, 0)
            return IntArray(count) { i ->
                val fromEnd = count - 1 - i
                if (fromEnd < 7) return@IntArray -1 - fromEnd
                val position = if (early > 1) i.toDouble() / (early - 1) else 1.0
                -12 + min((position * 5).toInt(), 4)
            }
        }

        private fun tail(celebration: Celebration) = when (celebration) {
            Celebration.None, Celebration.Flourish -> 2.2
            Celebration.Record -> 3.2
            Celebration.Perfect -> 3.6
        }

        private fun addFanfare(celebration: Celebration, start: Double, mix: Mix) {
            val perfect = celebration == Celebration.Perfect
            val arpeggio = if (perfect) intArrayOf(0, 2, 4, 7, 9, 11) else intArrayOf(0, 2, 4, 7)
            val spacing = if (perfect) 0.065 else 0.075
            val pans = floatArrayOf(-0.3f, 0.2f, -0.1f, 0.3f, -0.2f, 0.25f)
            for ((i, step) in arpeggio.withIndex()) {
                val isLast = i == arpeggio.size - 1
                val time = start + i * spacing
                mix.add(Voice.chime(frequency(step), ring = if (isLast) 1.1 else 0.35, within = mix.secondsAfter(time)),
                    at = time, gain = if (isLast) 0.14f else 0.11f, pan = pans[i])
            }
            val arrival = start + (arpeggio.size - 1) * spacing
            for ((step, pan) in listOf(0 to -0.35f, 2 to 0.35f, 4 to -0.1f, 7 to 0.1f)) {
                mix.add(Voice.chime(frequency(step), ring = if (perfect) 1.6 else 1.3, within = mix.secondsAfter(arrival)),
                    at = arrival, gain = 0.05f, pan = pan)
            }
            val random = SeededRandom(if (perfect) 100 else 7)
            val sparkles = if (perfect) 16 else 8
            val pentatonic = intArrayOf(7, 8, 9, 11, 12, 14)
            for (i in 0 until sparkles) {
                val time = arrival + 0.08 + i.toDouble() / sparkles * (if (perfect) 1.2 else 0.75) + random.next() * 0.05
                val step = pentatonic[(random.next() * pentatonic.size).toInt() % pentatonic.size]
                mix.add(Voice.chime(frequency(step), ring = 0.12, attack = 0.001, within = mix.secondsAfter(time)),
                    at = time, gain = (0.02 + 0.025 * random.next()).toFloat(),
                    pan = (random.next() * 1.4 - 0.7).toFloat())
            }
        }

        private fun addFlourish(start: Double, mix: Mix) {
            val notes = listOf(
                Triple(-3, 0.14, 0.09f) to -0.2f,
                Triple(0, 0.14, 0.1f) to 0f,
                Triple(2, 0.2, 0.115f) to 0.2f,
            )
            for ((i, note) in notes.withIndex()) {
                val (step, ring, gain) = note.first
                val time = start + i * 0.06
                mix.add(Voice.mallet(frequency(step), ring, within = mix.secondsAfter(time)),
                    at = time, gain = gain, pan = note.second)
            }
        }
    }
}

/** Two channels being added into, sized for the whole soundtrack. */
private class Mix(seconds: Double) {
    val left = FloatArray(ceil(max(seconds, 0.0) * ScoreSoundtrack.sampleRate).toInt())
    val right = FloatArray(left.size)

    /** How long is left of the soundtrack after `time`, which no voice should outlast. */
    fun secondsAfter(time: Double) = max(left.size / ScoreSoundtrack.sampleRate - time, 0.0)

    fun add(voice: FloatArray, at: Double, gain: Float, pan: Float = 0f) {
        val start = (at * ScoreSoundtrack.sampleRate).roundToInt()
        if (start < 0 || start >= left.size) return
        val frames = min(voice.size, left.size - start)
        if (frames <= 0) return
        // Equal-power panning, with the centre at full level in both.
        val angle = (min(max(pan, -1f), 1f) + 1) * PI / 4
        val centre = sqrt(2.0)
        val l = (gain * cos(angle) * centre).toFloat()
        val r = (gain * sin(angle) * centre).toFloat()
        for (i in 0 until frames) {
            left[start + i] += voice[i] * l
            right[start + i] += voice[i] * r
        }
    }

    /** Kept under a ceiling, so it never clips however much good news there is, and
     *  faded out over the last half second. */
    fun finish() {
        if (left.isEmpty()) return
        var peak = 0f
        for (i in left.indices) peak = max(peak, max(abs(left[i]), abs(right[i])))
        if (peak > ceiling) {
            val scale = ceiling / peak
            for (i in left.indices) { left[i] *= scale; right[i] *= scale }
        }
        val fade = min(left.size, (0.5 * ScoreSoundtrack.sampleRate).toInt())
        for (i in 0 until fade) {
            val g = i.toFloat() / fade
            left[left.size - 1 - i] *= g
            right[right.size - 1 - i] *= g
        }
    }

    companion object { const val ceiling = 0.5f }
}

/** The sounds the soundtrack is made of. */
private object Voice {
    private val rate = ScoreSoundtrack.sampleRate

    fun tick(frequency: Double, ring: Double, within: Double): FloatArray {
        val out = partials(frequency, ring, attack = 0.0015, amplitudes = floatArrayOf(1f, 0.3f, 0.12f), ringPower = 1.0, within = within)
        addNoise(out, seconds = 0.002, level = 0.12f, seed = frequency.toLong())
        return out
    }

    fun chime(frequency: Double, ring: Double, attack: Double = 0.003, within: Double): FloatArray =
        partials(frequency, ring, attack, floatArrayOf(1f, 0.47f, 0.3f, 0.22f, 0.17f, 0.14f), ringPower = 0.8, within = within)

    fun mallet(frequency: Double, ring: Double, within: Double): FloatArray {
        val out = partials(frequency, ring, attack = 0.002, amplitudes = floatArrayOf(1f, 0f, 0f, 0.25f), ringPower = 1.0, within = within)
        addNoise(out, seconds = 0.003, level = 0.1f, seed = frequency.toLong(), lowPass = 0.25f)
        return out
    }

    /** A low drum: a sine that drops from 230 to 90 Hz in its first hundredths. */
    fun thud(): FloatArray {
        val frames = (0.4 * rate).toInt()
        val high = 230.0
        val low = 90.0
        val sweep = 0.03
        val ring = 0.1
        val out = FloatArray(frames)
        val harmonics = listOf(1.0 to 1f, 2.0 to 0.6f, 3.0 to 0.3f)
        for (i in 0 until frames) {
            val t = i / rate
            val cycles = low * t + (high - low) * sweep * (1 - exp(-t / sweep))
            val turns = cycles - floor(cycles)
            var sample = 0.0
            for ((harmonic, amplitude) in harmonics) {
                sample += amplitude * sin(2 * PI * harmonic * turns) * exp(-sqrt(harmonic) / ring * t)
            }
            out[i] = sample.toFloat()
        }
        applyAttack(out, 0.001)
        addNoise(out, seconds = 0.008, level = 0.3f, seed = 55, lowPass = 0.35f)
        return out
    }

    private fun partials(frequency: Double, ring: Double, attack: Double, amplitudes: FloatArray,
                         ringPower: Double, within: Double): FloatArray {
        val frames = max((min(ring * 6.9, within) * rate).toInt(), 1)
        val out = FloatArray(frames)
        for ((index, amplitude) in amplitudes.withIndex()) {
            if (amplitude <= 0f) continue
            val harmonic = (index + 1).toDouble()
            if (frequency * harmonic >= rate * 0.45) break
            // Stepped along rather than worked out afresh for every sample: a turning
            // phasor for the sine, and a factor a sample for the fall.
            val step = 2 * PI * frequency * harmonic / rate
            val cosStep = cos(step)
            val sinStep = sin(step)
            val fall = exp(-harmonic.pow(ringPower) / ring / rate)
            var c = 1.0
            var s = 0.0
            var level = amplitude.toDouble()
            for (i in 0 until frames) {
                out[i] += (s * level).toFloat()
                val nextC = c * cosStep - s * sinStep
                s = s * cosStep + c * sinStep
                c = nextC
                level *= fall
            }
        }
        applyAttack(out, attack)
        return out
    }

    private fun applyAttack(out: FloatArray, seconds: Double) {
        val rise = min((seconds * rate).toInt(), out.size)
        for (i in 0 until rise) out[i] *= i.toFloat() / rise
    }

    /** A click of filtered noise at the start, which is what makes a strike sound struck. */
    private fun addNoise(out: FloatArray, seconds: Double, level: Float, seed: Long, lowPass: Float = 1f) {
        val frames = min((seconds * 3 * rate).toInt(), out.size)
        val random = SeededRandom(seed)
        var filtered = 0f
        for (i in 0 until frames) {
            val white = (random.next() * 2 - 1).toFloat()
            filtered += lowPass * (white - filtered)
            val fall = exp(-i / (seconds * rate)).toFloat()
            out[i] += level * filtered * fall
        }
    }
}

/** SplitMix64, so the noise and the sparkles come out the same every time, as on iOS. */
private class SeededRandom(seed: Long) {
    private var state = seed + -0x61c8864680b583ebL

    fun next(): Double {
        state += -0x61c8864680b583ebL
        var z = state
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        z = z xor (z ushr 31)
        return (z ushr 11).toDouble() / (1L shl 53).toDouble()
    }
}

/**
 * A small room around the sound (Freeverb's combs and all-passes), mixed in at `mix`:
 * iOS puts its sound through the system's medium-room reverb.
 */
private object Room {
    private val combTuning = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
    private val allPassTuning = intArrayOf(556, 441, 341, 225)
    private const val spread = 23
    private const val feedback = 0.84f
    private const val damp = 0.2f
    private const val inputGain = 0.015f
    private const val wetScale = 3f

    fun apply(left: FloatArray, right: FloatArray, mix: Float) {
        if (left.isEmpty() || mix <= 0f) return
        val scale = ScoreSoundtrack.sampleRate / 44_100.0
        val wetLeft = run(left, right, scale, 0)
        val wetRight = run(left, right, scale, spread)
        for (i in left.indices) {
            left[i] = left[i] * (1 - mix) + wetLeft[i] * wetScale * mix
            right[i] = right[i] * (1 - mix) + wetRight[i] * wetScale * mix
        }
        // The room's own tail is cut at the end too, so it can't click.
        val fade = min(left.size, (0.2 * ScoreSoundtrack.sampleRate).toInt())
        for (i in 0 until fade) {
            val g = i.toFloat() / fade
            left[left.size - 1 - i] *= g
            right[right.size - 1 - i] *= g
        }
    }

    private fun run(left: FloatArray, right: FloatArray, scale: Double, offset: Int): FloatArray {
        val out = FloatArray(left.size)
        val combs = combTuning.map { FloatArray(((it + offset) * scale).toInt()) }
        val combIndex = IntArray(combs.size)
        val combStore = FloatArray(combs.size)
        val allPasses = allPassTuning.map { FloatArray(((it + offset) * scale).toInt()) }
        val allPassIndex = IntArray(allPasses.size)
        for (i in left.indices) {
            val input = (left[i] + right[i]) * inputGain
            var sum = 0f
            for (c in combs.indices) {
                val buffer = combs[c]
                val k = combIndex[c]
                val output = buffer[k]
                combStore[c] = output * (1 - damp) + combStore[c] * damp
                buffer[k] = input + combStore[c] * feedback
                combIndex[c] = if (k + 1 == buffer.size) 0 else k + 1
                sum += output
            }
            for (a in allPasses.indices) {
                val buffer = allPasses[a]
                val k = allPassIndex[a]
                val stored = buffer[k]
                val output = -sum + stored
                buffer[k] = sum + stored * 0.5f
                allPassIndex[a] = if (k + 1 == buffer.size) 0 else k + 1
                sum = output
            }
            out[i] = sum
        }
        return out
    }
}
