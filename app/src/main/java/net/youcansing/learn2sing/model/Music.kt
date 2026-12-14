package net.youcansing.learn2sing.model

import android.graphics.Paint
import android.graphics.Typeface
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.i18n.L
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

// Shared MIDI pitch constants and helpers.

const val hiPitch = 83   // B5
const val loPitch = 24   // C1

private val noteLabels = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

fun pitchName(pitch: Int): String = "${noteLabels[((pitch % 12) + 12) % 12]}${Math.floorDiv(pitch, 12) - 1}"

private const val blackKeyMask = (1 shl 1) or (1 shl 3) or (1 shl 6) or (1 shl 8) or (1 shl 10)

fun isBlack(pitch: Int): Boolean = blackKeyMask and (1 shl (((pitch % 12) + 12) % 12)) != 0

/** Frequency of a MIDI note number (A4 = 69 = 440 Hz). */
fun noteFrequency(midi: Double): Double = 440.0 * 2.0.pow((midi - 69.0) / 12.0)

/** Parse the user's pitch input: a note name ("C3", "f#2", "Eb3") or a plain frequency
 *  in Hz ("130.81"). null when it's neither. */
fun parsePitchInput(text: String): Double? {
    val trimmed = text.trim()
    trimmed.replace(",", ".").toDoubleOrNull()?.let { if (it > 0) return it }
    val letters = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)
    val chars = trimmed.uppercase(Locale.ROOT).toCharArray()
    if (chars.isEmpty()) return null
    var semitone = letters[chars[0]] ?: return null
    var i = 1
    if (i < chars.size && (chars[i] == '#' || chars[i] == '♯')) {
        semitone += 1; i += 1
    } else if (i < chars.size && (chars[i] == 'B' || chars[i] == '♭') && i + 1 < chars.size) {
        semitone -= 1; i += 1
    }
    val octave = String(chars, i, chars.size - i).toIntOrNull() ?: return null
    return noteFrequency(((octave + 1) * 12 + semitone).toDouble())
}

/** "130.8 Hz · C3", with the offset in cents when it isn't spot on. */
fun describePitch(hz: Double): String {
    if (hz <= 0) return ""
    val midi = 69.0 + 12.0 * log2(hz / 440.0)
    val nearest = min(127, max(0, midi.roundToInt()))
    val cents = ((midi - nearest) * 100).roundToInt()
    val note = if (cents == 0) pitchName(nearest) else String.format(Locale.ROOT, "%s %+d¢", pitchName(nearest), cents)
    return String.format(Locale.ROOT, "%.1f Hz · %s", hz, note)
}

/** The plain note name when the frequency sits exactly on a note, otherwise the Hz. */
fun pitchInputText(hz: Double): String {
    if (hz <= 0) return ""
    val midi = 69.0 + 12.0 * log2(hz / 440.0)
    val nearest = Math.rint(midi)
    if (abs(midi - nearest) < 0.005 && nearest.toInt() in 0..127) return pitchName(nearest.toInt())
    return String.format(Locale.ROOT, "%.2f", hz)
}

// MARK: - Scoring

/** Key for the microphone-delay compensation in milliseconds. It only shifts how the
 *  score is computed — playback and visuals are untouched. */
const val microphoneDelayKey = "microphoneDelayMs"

/** The microphone delay expressed in beats at `bpm`. */
fun micDelayBeats(ms: Double, bpm: Double): Double = ms / 1000.0 * bpm / 60.0

/**
 * How long the voice needs to travel from one pitch to another, and what the score
 * therefore lets a note off (Xu & Sun 2002: 89.6 ms + 8.7 ms per semitone).
 */
object PitchTravel {
    const val onsetSeconds = 0.0896
    const val perSemitoneSeconds = 0.0087

    fun seconds(semitones: Int): Double {
        if (semitones == 0) return 0.0
        return onsetSeconds + perSemitoneSeconds * abs(semitones)
    }

    /** How much of each note has to be sung on pitch for it to count as fully hit, in
     *  beats, in the order the notes are given. */
    fun requiredBeats(notes: List<MIDINote>, bpm: Double): DoubleArray {
        val required = DoubleArray(notes.size) { max(0.0, notes[it].length) }
        if (bpm <= 0 || notes.size <= 1) return required
        val secPerBeat = 60.0 / bpm
        val order = notes.indices.sortedWith(compareBy { notes[it].beat })
        // Where the run of notes sharing this one's start begins in `order`: the note
        // before it is the one sung before this one. Kept as the walk goes, so a run of
        // notes all starting together doesn't cost their count squared.
        var groupStart = 0
        for (k in 1 until order.size) {
            val i = order[k]
            val note = notes[i]
            if (notes[order[k - 1]].beat < note.beat) groupStart = k
            val p = groupStart - 1
            if (p < 0) continue
            val from = notes[order[p]]
            val semitones = abs(note.pitch - from.pitch)
            if (semitones <= 0) continue
            val rest = max(0.0, note.beat - (from.beat + from.length)) * secPerBeat
            val travel = max(0.0, seconds(semitones) - rest)
            required[i] = max(0.0, required[i] - travel / secPerBeat)
        }
        return required
    }
}

/** How much of a note has to be hit for it to count, as a percentage of its height. */
object ScoreTargetWindow {
    const val storageKey = "scoreTargetWindowPercent"
    const val defaultPercent = 100
    val range = 5..100

    fun clamped(percent: Int): Int = min(range.last, max(range.first, percent))
    fun fraction(percent: Int): Double = clamped(percent) / 100.0
    val percent: Int get() = Defaults.int(storageKey) ?: defaultPercent
}

/** The microphone delay worked out from the singing itself (see the iOS notes). */
object AutoMicDelay {
    const val enabledKey = "automaticMicrophoneDelay"
    const val defaultEnabled = true
    const val minimumScore = 40
    const val establishedKey = "automaticMicrophoneDelayEstablished"

    val isEnabled: Boolean get() = Defaults.bool(enabledKey) ?: defaultEnabled
    val isEstablished: Boolean get() = Defaults.bool(establishedKey) ?: false
    fun markEstablished() = Defaults.set(establishedKey, true)

    const val ceilingMs = 2000.0
    const val floorMs = -100.0

    /** The delays recent runs were scored at, newest last, per microphone and speaker
     *  (see `AudioRouteManager.devicePairKey`). Local to the install like `establishedKey`. */
    const val historyKey = "automaticMicrophoneDelayHistory"

    /** How many of a microphone and speaker's most recent runs the setting averages. */
    const val historyLength = 15

    /** How far a run's delay may sit from the typical one and still count towards the
     *  setting, in milliseconds: through Bluetooth earphones a whole run is now and then
     *  heard a quarter of a second late, and the singer follows the sound. */
    const val outlierToleranceMs = 100.0

    /** Adds a run's delay to `route`'s history and returns the setting that history now
     *  gives, which is what the next run on those devices starts from. */
    fun record(delayMs: Double, route: String): Double {
        val all = history().toMutableMap()
        val recent = ((all[route] ?: emptyList()) + delayMs).takeLast(historyLength)
        all[route] = recent
        Defaults.setElement(historyKey, kotlinx.serialization.json.JsonObject(all.mapValues { (_, delays) ->
            kotlinx.serialization.json.JsonArray(delays.map { kotlinx.serialization.json.JsonPrimitive(it) })
        }))
        return settled(recent) ?: delayMs
    }

    /** The setting `route`'s history gives, or null before any run on those devices. */
    fun settledDelay(route: String): Double? = settled(history()[route] ?: emptyList())

    private fun history(): Map<String, List<Double>> {
        val obj = Defaults.element(historyKey) as? kotlinx.serialization.json.JsonObject ?: return emptyMap()
        return obj.mapValues { (_, value) ->
            (value as? kotlinx.serialization.json.JsonArray)?.mapNotNull {
                (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()
            } ?: emptyList()
        }
    }

    /** The average of `delays` once the ones far off the rest are left out, to the
     *  millisecond. "The rest" is the lower of the two middle values. */
    fun settled(delays: List<Double>): Double? {
        if (delays.isEmpty()) return null
        val typical = delays.sorted()[(delays.size - 1) / 2]
        val kept = delays.filter { abs(it - typical) <= outlierToleranceMs }
        return Math.round(kept.sum() / kept.size).toDouble()
    }

    /** What the delay setting may hold, in milliseconds. */
    val settingRange = 0.0..ceilingMs

    /** Brings a stored delay from before the field held to `settingRange` back inside it. */
    fun holdStoredSettingInRange() {
        if (!Defaults.contains(microphoneDelayKey)) return
        val stored = Defaults.double(microphoneDelayKey) ?: 0.0
        val held = if (stored.isFinite()) stored.coerceIn(settingRange) else 0.0
        if (held != stored) Defaults.set(microphoneDelayKey, held)
    }

    /** The highest delay worth trying on this run: one that still leaves the last note
     *  sounding over something the singer sang. */
    fun maxDelayMs(notes: List<MIDINote>, samples: List<PitchSample>, bpm: Double): Double {
        if (bpm <= 0) return 0.0
        val lastNote = notes.maxWithOrNull(compareBy<MIDINote> { it.beat }.thenBy { it.length }) ?: return 0.0
        val lastSung = samples.lastOrNull { !it.pitch.isNaN() }?.beat ?: return 0.0
        val beats = lastSung - lastNote.beat
        return min(ceilingMs, max(0.0, beats * 60_000 / bpm))
    }
}

/** One estimate from the pitch detector: the beat it was heard at, and the fractional
 *  MIDI pitch — NaN where nothing was detected, which breaks the drawn line. */
data class PitchSample(val beat: Double, val pitch: Double)

// MARK: - Vocal range

enum class VocalRange(val raw: String) {
    Bass("Bass"),
    Baritone("Baritone"),
    Tenor("Tenor"),
    Alto("Alto"),
    MezzoSoprano("Mezzo"),
    Soprano("Soprano"),
    Custom("Custom");

    val typicalRange: Pair<Int, Int>
        get() = when (this) {
            Bass -> 40 to 64
            Baritone -> 45 to 69
            Tenor -> 48 to 72
            Alto -> 53 to 77
            MezzoSoprano -> 57 to 81
            Soprano -> 60 to 84
            Custom -> customRange
        }

    /** Semitones to transpose an exercise spanning [low, high] so it sits within this
     *  voice: never below its lowest note, dropped back down only as far as that allows. */
    fun fitTranspose(low: Int, high: Int): Int {
        val (boundLow, boundHigh) = typicalRange
        val up = max(0, boundLow - low)
        val liftedLow = low + up
        val liftedHigh = high + up
        val over = max(0, liftedHigh - boundHigh)
        val down = min(over, liftedLow - boundLow)
        return up - down
    }

    companion object {
        const val storageKey = "vocalRange"
        const val customLowKey = "vocalRangeCustomLow"
        const val customHighKey = "vocalRangeCustomHigh"
        val customDefault = 45 to 69

        val customRange: Pair<Int, Int>
            get() {
                // On the keys the pickers offer, whatever was stored.
                val low = (Defaults.int(customLowKey) ?: customDefault.first).coerceIn(loPitch, hiPitch)
                val high = (Defaults.int(customHighKey) ?: customDefault.second).coerceIn(loPitch, hiPitch)
                return min(low, high) to max(low, high)
            }

        fun from(raw: String?): VocalRange? = entries.firstOrNull { it.raw == raw }
    }
}

// MARK: - Instruments

enum class Instrument(val raw: String) {
    Piano("Piano"),
    Sine("Sin Wave"),
    Guitar("Guitar"),
    Voice("Voice");

    /** The raw value is what the store and the profile hold, so the sine's misspelt one
     *  stays put and only the screen gets the right word. */
    val title: String get() = if (this == Sine) L("Sine Wave") else L(raw)

    /** The native engine's instrument number. */
    val engineKind: Int
        get() = when (this) {
            Piano -> 0
            Sine -> 1
            Guitar -> 2
            Voice -> 3
        }

    companion object {
        const val storageKey = "selectedInstrument"
        fun from(raw: String?): Instrument? = entries.firstOrNull { it.raw == raw }

        /** The instrument currently chosen in Settings (defaults to piano). */
        val current: Instrument get() = from(Defaults.string(storageKey)) ?: Piano

        /**
         * Earlier versions also let the user upload a recording to play the notes with:
         * its file went into files/Instruments, the list of them into
         * "customInstruments", and picking one stored "custom:<id>" as the instrument.
         * That is gone, so whatever they left behind is deleted, and a selection naming
         * one goes back to the default.
         */
        fun removeUploadedInstruments(filesDir: java.io.File) {
            if (Defaults.string(storageKey)?.startsWith("custom:") == true) Defaults.remove(storageKey)
            val listKey = "customInstruments"
            if (!Defaults.contains(listKey)) return
            Defaults.remove(listKey)
            runCatching { java.io.File(filesDir, "Instruments").deleteRecursively() }
        }
    }
}

/**
 * How the singer's pitch line trades delay against steadiness: the "Pitch detection"
 * setting on Settings ▸ Voice.
 */
enum class PitchDetection(val raw: String, val engineValue: Int) {
    Fastest("fastest", 0),
    Balanced("balanced", 1),
    MostAccurate("accurate", 2);

    val lookAheadSeconds: Double
        get() = when (this) {
            Fastest -> 0.0
            Balanced -> 0.02
            MostAccurate -> 0.08
        }

    val extraDelayMs: Double get() = lookAheadSeconds * 1000

    val title: String
        get() = when (this) {
            Fastest -> L("Fastest, jittery")
            Balanced -> L("Balanced delay and accuracy")
            MostAccurate -> L("Slowest, most accurate")
        }

    val help: String
        get() = when (this) {
            Fastest -> L("Draws your pitch as soon as it is heard, about 15 ms after you sing it. Consonants and mouth sounds show up in the line as jumps and short wrong notes.")
            Balanced -> L("Draws your pitch about 35 ms after you sing it. Short wrong readings, and most of the slide a consonant puts at the start and end of a syllable, are left out.")
            MostAccurate -> L("Draws your pitch about 95 ms after you sing it. The line stays on the note you are holding through consonants such as “t”, “k” and “s”, and wrong readings are left out.")
        }

    val shortTitle: String
        get() = when (this) {
            Fastest -> L("Fastest")
            Balanced -> L("Balanced")
            MostAccurate -> L("Slowest")
        }

    /** What the one-off question marks the choice as, if anything. */
    val recommendation: Pair<String, Boolean>?
        get() = when (this) {
            Fastest -> null
            Balanced -> L("Recommended") to true
            MostAccurate -> L("Not Recommended") to false
        }

    companion object {
        const val storageKey = "pitchDetection"
        val defaultValue = Balanced
        fun from(raw: String?): PitchDetection? = entries.firstOrNull { it.raw == raw }
        val current: PitchDetection get() = from(Defaults.string(storageKey)) ?: defaultValue
    }
}

// MARK: - Text label geometry

/** The size the labels are written at. */
const val midiTextFontSize = 12f
/** The editor's beat width, in dp: what a label's width is converted to beats by. */
const val editorBeatWidth = 52f
/** Gap between a text label's edge and the text inside it. */
const val textChipPadding = 5f

private object TextWidths {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = midiTextFontSize
        typeface = Typeface.create(Typeface.DEFAULT, 600, false)
    }
    private val widths = HashMap<String, Float>()

    fun width(text: String): Float = synchronized(widths) {
        widths.getOrPut(text) { paint.measureText(text) }
    }
}

/** How wide the chip around `text` is drawn, in dp. */
fun midiTextChipWidth(text: String): Float =
    max(editorBeatWidth * 0.5f, TextWidths.width(text) + textChipPadding * 2)

/** Half the room a label reading `text` takes, in beats. */
fun midiTextHalfWidth(text: String): Double = (midiTextChipWidth(text) / editorBeatWidth).toDouble() / 2

/** How far `text` reaches either side of its middle, in beats. */
fun midiTextReach(text: String): Double =
    ((TextWidths.width(text) + textChipPadding * 2) / editorBeatWidth).toDouble() / 2

/** The start beat that puts `text`'s middle on `centre`, hanging off the front of the
 *  timeline only as far as staying centred on the first note carries it. */
fun midiTextBeat(centring: String, centre: Double, firstNoteCentre: Double? = null): Double {
    val half = midiTextHalfWidth(centring)
    return max(centre, min(half, firstNoteCentre ?: half)) - half
}
