package net.youcansing.learn2sing.screens.playback

import android.view.HapticFeedbackConstants
import android.view.View
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** The good news a run's score brings, which the score screen says under it. */
sealed class GoodNews {
    data object PersonalRecord : GoodNews()
    data object Perfect : GoodNews()
    data object MatchedRecord : GoodNews()
    data class ShortOfBest(val points: Int) : GoodNews()
    data class Gain(val points: Int) : GoodNews()
    data class TopShare(val percent: Int) : GoodNews()

    /** The news that gets the confetti and the fanfare. */
    val isTriumph: Boolean get() = this == PersonalRecord || this == Perfect

    private val worth: Double
        get() = when (this) {
            PersonalRecord, Perfect, MatchedRecord -> 100.0
            is ShortOfBest -> if (points == 1) 98.0 else 93.0
            is Gain -> 100 - 49 * exp(-(points - smallestGain) / 4.0)
            is TopShare -> (100 - percent).toDouble()
        }

    companion object {
        private val nearMiss = 1..2
        private const val smallestGain = 2
        private const val largestTopShare = 49

        /** What a run scoring `score` has earned, given the scores of the runs before it,
         *  oldest first; the one worth the most when it earned several, or null. */
        fun earned(score: Int, earlier: List<Int>): GoodNews? {
            val best = earlier.maxOrNull()
            if (best != null && score > best) return PersonalRecord
            if (score >= 100) return Perfect
            // A 0% run is a silent or abandoned one, which is never recorded either.
            val last = earlier.lastOrNull()
            if (score <= 0 || best == null || last == null) return null
            val news = ArrayList<GoodNews>()
            if (score == best) news += MatchedRecord
            if (best - score in nearMiss) news += ShortOfBest(best - score)
            if (score - last >= smallestGain) news += Gain(score - last)
            // Runs that scored the same share their place. Rounded up, so that what is
            // said is never better than what was sung.
            val place = 1 + earlier.count { it > score }
            val runs = earlier.size + 1
            val topShare = (100 * place + runs - 1) / runs
            if (topShare <= largestTopShare) news += TopShare(topShare)
            return news.maxByOrNull { it.worth }
        }
    }
}

/** How the score counts up from 0%: quickly at first, slowing into the landing. */
class ScoreCountUp(val score: Int) {
    private val ceiling get() = score + headroom

    /** How long the count takes, from 0% to the score. */
    val duration: Double get() = if (score > 0) timeConstant * ln(ceiling / headroom) else 0.0

    /** The number shown `t` seconds into the count. */
    fun shown(t: Double): Int {
        if (t <= 0 || score <= 0) return 0
        if (t >= duration) return score
        // Short of the score until the very end, rounding aside.
        return min(score - 1, (ceiling * (1 - exp(-t / timeConstant))).toInt())
    }

    /** When the count reaches `n`. */
    fun time(n: Int): Double {
        if (n <= 0) return 0.0
        if (n >= score) return duration
        return timeConstant * ln(ceiling / (ceiling - n))
    }

    companion object {
        const val timeConstant = 0.62
        const val headroom = 2.5
    }
}

/** The kinds of buzz the count gives, which `View.performHapticFeedback` plays. */
enum class RevealHaptic(val constant: Int) {
    Tick(HapticFeedbackConstants.CLOCK_TICK),
    Landing(HapticFeedbackConstants.LONG_PRESS),
    Triumph(HapticFeedbackConstants.CONFIRM),
    Soft(HapticFeedbackConstants.CONTEXT_CLICK);

    fun play(view: View) {
        view.performHapticFeedback(constant)
    }
}

/**
 * The score screen's reveal: the score counting up from 0% from `start` (seconds on
 * [now]'s clock), growing as it goes and landing with a bounce, which the good news, and
 * the confetti for the best of it, then follow.
 */
data class ScoreReveal(val score: Int, val start: Double) {
    val countUp: ScoreCountUp get() = ScoreCountUp(score)
    val landing: Double get() = start + countUp.duration
    val goodNewsPop: Double get() = landing + goodNewsDelay
    val end: Double get() = landing + settleTime

    /** The same reveal, moved so that it lands now: a tap skips the count. */
    fun landingNow() = ScoreReveal(score, now() - countUp.duration)

    fun shown(at: Double) = countUp.shown(at - start)

    /** How big the number is drawn: swelling towards the landing, then bouncing. */
    fun scale(at: Double): Double {
        val t = at - start
        val duration = countUp.duration
        if (t >= duration) return 1 + landingBounce(t - duration)
        val progress = max(t, 0.0) / duration
        return startScale + (1 - startScale) * progress.pow(1.5) + tickBeat(t)
    }

    /** A small kick as each number comes in, once they come slowly enough to see. */
    private fun tickBeat(t: Double): Double {
        val count = countUp
        val n = count.shown(t)
        if (n <= 0) return 0.0
        val shownAt = count.time(n)
        val wait = shownAt - count.time(n - 1)
        val strength = min(max((wait - 0.05) / 0.15, 0.0), 1.0)
        return 0.07 * strength * exp(-(t - shownAt) / 0.07)
    }

    private fun landingBounce(t: Double): Double {
        if (t >= settleTime) return 0.0
        val height = 0.10 + 0.12 * score / 100.0
        return height * bounce(t)
    }

    /** The glow behind the number: warming up into the landing, flaring as it lands. */
    fun glow(at: Double): Double {
        val t = at - landing
        if (t < 0) {
            val warmUp = 0.8
            if (t <= -warmUp) return 0.0
            val x = 1 + t / warmUp
            return 0.3 * x * x
        }
        if (t >= settleTime) return 0.0
        return exp(-t / 0.35) * (1 - t / settleTime)
    }

    /** When the soundtrack ticks: at the numbers the count steps to, no closer together
     *  than a tick slot. */
    val tickTimes: DoubleArray
        get() {
            val count = countUp
            val times = ArrayList<Double>()
            var lastSlot = -1.0
            for (n in 1 until max(score, 1)) {
                val time = count.time(n)
                val slot = kotlin.math.floor(time / tickSlot)
                if (slot > lastSlot) {
                    times += time
                    lastSlot = slot
                }
            }
            return times.toDoubleArray()
        }

    /** The buzz for the count stepping from `old` to `new`, or null. */
    fun feedback(old: Int, new: Int): RevealHaptic? {
        if (new <= old) return null
        if (new >= score) return RevealHaptic.Landing
        val count = countUp
        if (old != 0 && kotlin.math.floor(count.time(new) / tickSlot) <= kotlin.math.floor(count.time(old) / tickSlot)) return null
        return RevealHaptic.Tick
    }

    companion object {
        const val leadIn = 0.3
        const val goodNewsDelay = 0.2
        const val settleTime = 1.2
        const val startScale = 0.5
        const val tickSlot = 0.05

        /** The clock reveals are timed on: the one Compose's frames are stamped with. */
        fun now(): Double = System.nanoTime() / 1e9

        /** A reveal starting after the lead-in. */
        fun starting(score: Int) = ScoreReveal(score, now() + leadIn)

        /** How long a reveal of `score` takes, from the screen coming up to it settling. */
        fun length(score: Int) = leadIn + ScoreCountUp(score).duration + settleTime

        private const val bounceDamping = 0.35
        private val bounceNaturalFrequency = 2 * PI / 0.32
        private val bounceDecay = bounceDamping * bounceNaturalFrequency
        private val bounceFrequency = bounceNaturalFrequency * sqrt(1 - bounceDamping * bounceDamping)
        private val bouncePeak: Double = run {
            val peakTime = atan(bounceFrequency / bounceDecay) / bounceFrequency
            exp(-bounceDecay * peakTime) * sin(bounceFrequency * peakTime)
        }

        private fun bounce(t: Double) = exp(-bounceDecay * t) * sin(bounceFrequency * t) / bouncePeak
    }
}
