package net.youcansing.learn2sing.audio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.model.Instrument
import net.youcansing.learn2sing.model.MIDINote

/** Plays a short C–E–G sample of an instrument on the Instruments screen. Custom
 *  recordings go through the same synthesiser the exercises use, so the sample sounds
 *  exactly like playback will. */
object InstrumentPreviewPlayer {
    private const val bpm = 150.0
    private val notes = listOf(
        MIDINote(pitch = 60, beat = 0.0, length = 0.9),
        MIDINote(pitch = 64, beat = 1.0, length = 0.9),
        MIDINote(pitch = 67, beat = 2.0, length = 0.9),
    )

    /** The instrument (raw value or custom selection tag) playing now. */
    var playing by mutableStateOf<String?>(null)
        private set

    private var synth: ExercisePlayer? = null
    private var started = false
    private var generation = 0

    fun isPlaying(instrument: Instrument) = playing == instrument.raw
    fun isPlaying(instrument: CustomInstrument) = playing == CustomInstrumentStore.selectionTag(instrument.id)

    private fun player(): ExercisePlayer {
        val existing = synth
        if (existing != null && started) return existing
        val player = existing ?: ExercisePlayer().also { synth = it }
        AudioRouteManager.configurePlaybackSession()
        player.begin()
        started = true
        return player
    }

    fun play(instrument: Instrument) {
        silence()
        val player = player()
        player.setClickMode(false)
        player.setInstrument(instrument)
        playing = instrument.raw
        val token = generation
        player.schedule(notes, bpm, 0.0, preview = false) { finish(token) }
    }

    fun play(instrument: CustomInstrument) {
        silence()
        playing = CustomInstrumentStore.selectionTag(instrument.id)
        val token = generation
        AppScope.launch {
            val samples = withContext(Dispatchers.IO) { SampleCache.customSamples(instrument) }
            if (token != generation) return@launch
            if (samples == null) {
                playing = null
                return@launch
            }
            val player = player()
            player.setClickMode(false)
            player.setCustomInstrument(samples, instrument.baseFrequency)
            player.schedule(notes, bpm, 0.0, preview = false) { finish(token) }
        }
    }

    private fun silence() {
        generation += 1
        synth?.cancelAll()
        playing = null
    }

    fun stop() {
        silence()
        if (started) {
            synth?.stop()
            started = false
            AudioRouteManager.deactivateSession()
        }
        SampleCache.forgetCustom()
    }

    private fun finish(token: Int) {
        if (generation == token) playing = null
    }
}
