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
import net.youcansing.learn2sing.model.RepeatLayout
import java.util.UUID

/** Decoded custom-instrument recordings and the metronome click, kept while the app runs
 *  so starting an exercise doesn't decode them again. */
object SampleCache {
    const val rate = 48_000
    private var custom: Pair<UUID, FloatArray>? = null
    private var click: FloatArray? = null
    lateinit var appContext: Context

    @Synchronized
    fun customSamples(instrument: CustomInstrument): FloatArray? {
        custom?.let { if (it.first == instrument.id) return it.second }
        val samples = AudioDecoder.decode(CustomInstrumentStore.file(instrument), rate) ?: return null
        custom = instrument.id to samples
        return samples
    }

    @Synchronized
    fun forgetCustom() { custom = null }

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

    /** Loads whatever Settings ▸ Instruments has picked — a custom recording included,
     *  decoded off the main thread — before an exercise starts. */
    suspend fun prepareSelectedInstrument() {
        val custom = CustomInstrumentStore.selected()
        if (custom == null) {
            setInstrument(Instrument.current)
            return
        }
        val samples = withContext(Dispatchers.IO) { SampleCache.customSamples(custom) }
        if (samples == null) {
            setInstrument(Instrument.Piano)
            return
        }
        NativeAudio.playerSetCustomSample(handle, samples, SampleCache.rate, custom.baseFrequency)
        NativeAudio.playerSetInstrument(handle, 4)
    }

    fun setCustomInstrument(samples: FloatArray, baseFrequency: Double) {
        NativeAudio.playerSetCustomSample(handle, samples, SampleCache.rate, baseFrequency)
        NativeAudio.playerSetInstrument(handle, 4)
    }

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

    fun schedule(notes: List<MIDINote>, bpm: Double, leadIn: Double, preview: Boolean = true,
                 repeatLayout: RepeatLayout = RepeatLayout(), betweenReps: Double = 0.0,
                 onFinish: () -> Unit) {
        val secPerBeat = 60.0 / bpm
        val events = ArrayList<Event>(notes.size * 2 + 2)
        for (note in notes) {
            events += Event((note.beat + leadIn) * secPerBeat, note.pitch, true)
            events += Event((note.beat + note.length + leadIn) * secPerBeat, note.pitch, false)
        }
        if (preview) {
            val firstByRep = HashMap<Int, MIDINote>()
            for (note in notes) {
                val rep = repeatLayout.index(note.beat)
                val existing = firstByRep[rep]
                if (existing != null && existing.beat <= note.beat) continue
                firstByRep[rep] = note
            }
            for ((rep, firstNote) in firstByRep) {
                if (rep >= 1 && betweenReps < 3) continue
                val firstBeat = firstNote.beat + leadIn
                val previewOn = repeatLayout.beat(3.0, rep, firstBeat)
                val previewOff = repeatLayout.beat(1.0, rep, firstBeat)
                if (previewOn >= 0) {
                    events += Event(previewOn * secPerBeat, firstNote.pitch, true)
                    events += Event(previewOff * secPerBeat, firstNote.pitch, false)
                }
            }
        }
        events.sortWith { a, b ->
            if (a.seconds != b.seconds) a.seconds.compareTo(b.seconds)
            else (if (!a.on && b.on) -1 else if (a.on && !b.on) 1 else 0)
        }
        val lastBeat = notes.maxOfOrNull { it.beat + it.length } ?: 0.0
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
