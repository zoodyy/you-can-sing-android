package net.youcansing.learn2sing.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import net.youcansing.learn2sing.screens.playback.ScoreReveal
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Plays the score screen's soundtrack in step with the count it belongs to, as iOS's
 * ScoreSoundPlayer does: worked out off the main thread while the count's lead-in runs,
 * then started so that its first tick is heard with the first number. A tap that skips
 * the count plays the landing at once. One soundtrack at a time; the screen that started
 * it (its `owner`) is the only one that can stop it.
 */
object ScoreSoundPlayer {
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0
    private var owner: Any? = null
    private var landing: ScoreSoundtrack? = null
    private var landingRecipe: Pair<Int, ScoreSoundtrack.Celebration>? = null
    private var holds = false
    private var playing: Playing? = null

    /** What the output adds before a sample is heard, when the system won't say. */
    private const val fallbackLatency = 0.05
    /** The screen draws a number a little after the frame it is stamped with. */
    private const val displayLag = 0.015

    private class Playing(val track: AudioTrack) {
        @Volatile var cancelled = false
    }

    fun play(reveal: ScoreReveal, celebration: ScoreSoundtrack.Celebration, owner: Any) {
        stop()
        if (!ScoreSounds.isEnabled) return
        holds = true
        this.owner = owner
        landingRecipe = reveal.score to celebration
        val token = generation
        val ticks = reveal.tickTimes
        val landingTime = reveal.countUp.duration
        val score = reveal.score
        val start = reveal.start
        Thread {
            val soundtrack = ScoreSoundtrack(ticks, landingTime, score, celebration, ScoreReveal.goodNewsDelay)
            main.post { schedule(soundtrack, start, token) }
            val landing = ScoreSoundtrack(DoubleArray(0), 0.0, score, celebration, ScoreReveal.goodNewsDelay)
            main.post { if (token == generation) this.landing = landing }
        }.apply { name = "ScoreSoundtrack" }.start()
    }

    /** The count was skipped: the landing, and whatever good news follows it, now. */
    fun landNow(owner: Any) {
        val recipe = landingRecipe
        if (!holds || this.owner !== owner || recipe == null) return
        generation += 1
        val token = generation
        landing?.let {
            schedule(it, null, token)
            return
        }
        stopTrack()
        Thread {
            val landing = ScoreSoundtrack(DoubleArray(0), 0.0, recipe.first, recipe.second, ScoreReveal.goodNewsDelay)
            main.post { schedule(landing, null, token) }
        }.start()
    }

    /** Stops the sound — only `owner`'s, when one is named. */
    fun stop(owner: Any? = null) {
        if (owner != null && owner !== this.owner) return
        generation += 1
        this.owner = null
        landing = null
        landingRecipe = null
        if (!holds) return
        holds = false
        stopTrack()
    }

    private fun stopTrack() {
        val current = playing ?: return
        playing = null
        current.cancelled = true
        runCatching {
            current.track.pause()
            current.track.flush()
        }
    }

    /** Plays `soundtrack` with its start heard at `start` (on [ScoreReveal.now]'s clock),
     *  leaving out what should already have been heard; with no `start`, all of it now. */
    private fun schedule(soundtrack: ScoreSoundtrack, start: Double?, token: Int) {
        if (token != generation || !holds) return
        stopTrack()
        val rate = ScoreSoundtrack.sampleRate.toInt()
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
                .setAudioFormat(AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(max(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_FLOAT), 4096 * 8))
                .build()
        }.getOrNull() ?: return
        // The time until the first sample has to go out, which is made up with silence
        // in front of it; when that is already past, the part that should have been
        // heard by now is left out, so what follows still falls on its numbers.
        val lead = if (start == null) 0.0 else start - ScoreReveal.now() + displayLag - latency(track)
        val silence = max(0, (lead * rate).roundToInt())
        val skipped = if (lead < 0) min(soundtrack.frameCount, (-lead * rate).roundToInt()) else 0
        val frames = soundtrack.frameCount - skipped
        if (frames <= 0) {
            track.release()
            return
        }
        val data = FloatArray((silence + frames) * 2)
        for (i in 0 until frames) {
            data[(silence + i) * 2] = soundtrack.left[skipped + i]
            data[(silence + i) * 2 + 1] = soundtrack.right[skipped + i]
        }
        val now = Playing(track)
        playing = now
        runCatching { track.play() }.onFailure {
            playing = null
            track.release()
            return
        }
        Thread {
            var offset = 0
            while (offset < data.size && !now.cancelled) {
                val written = runCatching {
                    track.write(data, offset, min(8192, data.size - offset), AudioTrack.WRITE_BLOCKING)
                }.getOrDefault(-1)
                if (written <= 0) break
                offset += written
            }
            // What was written plays out before the track goes.
            val total = data.size / 2
            while (!now.cancelled && runCatching { track.playbackHeadPosition }.getOrDefault(total) < total) {
                Thread.sleep(50)
            }
            runCatching { track.release() }
            main.post { soundtrackEnded(token, now) }
        }.apply { name = "ScoreSoundWriter" }.start()
    }

    private fun soundtrackEnded(token: Int, ended: Playing) {
        if (playing === ended) playing = null
        if (token != generation) return
        main.postDelayed({ if (token == generation) stop() }, 1000)
    }

    /** How long a sample written now takes to be heard: the system's own figure where it
     *  gives one (as ExoPlayer reads it), otherwise a typical one. */
    private fun latency(track: AudioTrack): Double = runCatching {
        val ms = AudioTrack::class.java.getMethod("getLatency").invoke(track) as Int
        if (ms in 1..2000) ms / 1000.0 else fallbackLatency
    }.getOrDefault(fallbackLatency)
}
