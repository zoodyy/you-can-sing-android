package net.youcansing.learn2sing.audio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.model.Instrument
import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.soundingNotes
import net.youcansing.learn2sing.model.RepeatLayout

/** The decoded metronome click, kept while the app runs so starting an exercise doesn't
 *  decode it again. */
object SampleCache {
    const val rate = 48_000
    private var click: FloatArray? = null
    lateinit var appContext: Context

    @Synchronized
    fun clickSamples(): FloatArray? {
        click?.let { return it }
        val decoded = runCatching {
            appContext.assets.openFd("sounds/metronome.mp3").use { AudioDecoder.decode(it, rate) }
        }.getOrNull()
        click = decoded
        return decoded
    }
}

/**
 * Plays an exercise's notes on the native synthesiser and tells the screen which beat is
 * being heard — the Kotlin face of the C++ ExercisePlayer, with the iOS player's
 * scheduling (the preview tone before each repetition, note-offs before note-ons).
 */
class ExercisePlayer {
    private val handle = NativeAudio.playerCreate()
    private var finishPoller: Job? = null
    private var onFinish: (() -> Unit)? = null
    private var released = false

    fun begin(): Boolean = NativeAudio.playerBegin(handle, AudioRouteManager.outputDeviceId())

    fun pauseForBackground() = NativeAudio.playerPause(handle)
    fun resumeFromBackground() = NativeAudio.playerResume(handle)

    fun setInstrument(instrument: Instrument) = NativeAudio.playerSetInstrument(handle, instrument.engineKind)

    /** Loads whatever Settings ▸ Instruments has picked before an exercise starts. */
    fun prepareSelectedInstrument() = setInstrument(Instrument.current)

    fun setClickMode(on: Boolean) = NativeAudio.playerSetClickMode(handle, on)

    suspend fun loadClick() {
        val samples = withContext(Dispatchers.IO) { SampleCache.clickSamples() } ?: return
        NativeAudio.playerSetClickSample(handle, samples, SampleCache.rate)
    }

    /** The beat being heard now, or null before the schedule's start reaches the speaker. */
    fun currentBeat(bpm: Double, leadIn: Double): Double? =
        NativeAudio.playerCurrentBeat(handle, bpm, leadIn).takeUnless { it.isNaN() }

    /** The beat that was being heard at `timeNs` (System.nanoTime's clock). */
    fun beatForTime(timeNs: Long, bpm: Double, leadIn: Double): Double? =
        NativeAudio.playerBeatForTime(handle, timeNs, bpm, leadIn).takeUnless { it.isNaN() }

    private class Event(val seconds: Double, val pitch: Int, val on: Boolean)

    /** Plays `notes` with the `ghosts` drawn over them, which sound in their place
     *  wherever the two meet (see `soundingNotes`). */
    fun schedule(notes: List<MIDINote>, bpm: Double, leadIn: Double, preview: Boolean = true,
                 repeatLayout: RepeatLayout = RepeatLayout(), betweenReps: Double = 0.0,
                 ghosts: List<MIDINote> = emptyList(),
                 onFinish: () -> Unit) {
        val secPerBeat = 60.0 / bpm
        val heard = soundingNotes(notes, ghosts)
        val events = ArrayList<Event>(heard.size * 2 + 2)
        for (note in heard) {
            events += Event((note.beat + leadIn) * secPerBeat, note.pitch, true)
            events += Event((note.beat + note.length + leadIn) * secPerBeat, note.pitch, false)
        }
        // Preview the first note of each repetition before it begins: its pitch for two
        // beats, a one-beat pause, then the repetition on time. Heard, never drawn or
        // scored. A first note with ghost notes sounding over its start isn't heard there
        // itself, so what is previewed is what is: those ghost notes, together. And a
        // repetition whose ghost notes come in before its first note begins with them,
        // so that is where the preview's pause ends.
        if (preview) {
            val firstByRep = HashMap<Int, MIDINote>()
            for (note in notes) {
                val rep = repeatLayout.index(note.beat)
                val existing = firstByRep[rep]
                if (existing != null && existing.beat <= note.beat) continue
                firstByRep[rep] = note
            }
            val startByRep = HashMap<Int, Double>()
            for ((rep, note) in firstByRep) startByRep[rep] = note.beat
            for (ghost in ghosts) {
                val rep = repeatLayout.index(ghost.beat)
                val start = startByRep[rep] ?: continue
                if (ghost.beat < start) startByRep[rep] = ghost.beat
            }
            for ((rep, firstNote) in firstByRep) {
                if (rep >= 1 && betweenReps < 3) continue
                val firstBeat = (startByRep[rep] ?: firstNote.beat) + leadIn
                val previewOn = repeatLayout.beat(3.0, rep, firstBeat)
                val previewOff = repeatLayout.beat(1.0, rep, firstBeat)
                val over = ghosts.filter { firstNote.beat >= it.beat - 1e-9 && firstNote.beat < it.beat + it.length - 1e-9 }
                val pitches = if (over.isEmpty()) listOf(firstNote.pitch) else over.map { it.pitch }.toSortedSet().toList()
                if (previewOn >= 0) {
                    for (pitch in pitches) {
                        events += Event(previewOn * secPerBeat, pitch, true)
                        events += Event(previewOff * secPerBeat, pitch, false)
                    }
                }
            }
        }
        events.sortWith { a, b ->
            if (a.seconds != b.seconds) a.seconds.compareTo(b.seconds)
            else (if (!a.on && b.on) -1 else if (a.on && !b.on) 1 else 0)
        }
        val lastBeat = heard.maxOfOrNull { it.beat + it.length } ?: 0.0
        val finishSeconds = (lastBeat + leadIn + 1.0) * secPerBeat
        this.onFinish = onFinish
        NativeAudio.playerSchedule(handle,
            DoubleArray(events.size) { events[it].seconds },
            IntArray(events.size) { events[it].pitch },
            BooleanArray(events.size) { events[it].on },
            finishSeconds)
        startPolling()
    }

    private fun startPolling() {
        finishPoller?.cancel()
        finishPoller = AppScope.launch {
            while (isActive) {
                delay(25)
                if (released) return@launch
                if (NativeAudio.playerPollFinished(handle)) {
                    val callback = onFinish
                    onFinish = null
                    callback?.invoke()
                    return@launch
                }
            }
        }
    }

    fun cancelAll() {
        finishPoller?.cancel()
        finishPoller = null
        onFinish = null
        NativeAudio.playerCancelAll(handle)
    }

    fun stop() {
        cancelAll()
        NativeAudio.playerStop(handle)
    }

    /** Stops and frees the native player; the object can't be used afterwards. */
    fun release() {
        if (released) return
        stop()
        released = true
        NativeAudio.playerDestroy(handle)
    }
}
