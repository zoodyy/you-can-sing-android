package net.youcansing.learn2sing.model

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

// What every field in the app may hold (the iOS InputLimits.swift and ExerciseLimits.swift).
//
// None of these limits is meant to be met by anybody using the app the way it is meant to
// be used: each sits far past anything a name, a message or an exercise needs. They are
// there so that nothing typed, and nothing another user publishes, can grow large enough to
// bring the app down. A public exercise is opened on other people's phones, so an
// exercise's limits are held twice: where it is typed, and again wherever one is read back
// in (see `Exercise.withinLimits` and the decoders that call it).

/** The longest each kind of text may be, in characters (Unicode scalars, as iOS counts). */
object TextLimit {
    const val exerciseName = 100
    const val exerciseDetails = 2000
    const val categoryName = 50
    const val label = 40
    const val routineName = exerciseName
    const val routineDetails = exerciseDetails
    const val username = 40
    const val profileDescription = 1000
    const val feedbackMessage = 5000
    const val email = 254
    const val reportMessage = 2000
    const val templateName = 50
    const val search = 100
    /** The profile description as uploaded, in UTF-8 bytes. */
    const val uploadedDescriptionBytes = 1500
}

/** This string cut to at most `limit` code points, never splitting a character. */
fun String.limited(limit: Int): String {
    if (codePointCount(0, length) <= limit) return this
    val iterator = java.text.BreakIterator.getCharacterInstance()
    iterator.setText(this)
    var kept = 0
    var end = 0
    var start = iterator.first()
    var next = iterator.next()
    while (next != java.text.BreakIterator.DONE) {
        val size = codePointCount(start, next)
        if (kept + size > limit) break
        kept += size
        end = next
        start = next
        next = iterator.next()
    }
    return substring(0, end)
}

/** This string cut to at most `limit` UTF-8 bytes, never splitting a character. */
fun String.limitedToUTF8Bytes(limit: Int): String {
    if (toByteArray(Charsets.UTF_8).size <= limit) return this
    val iterator = java.text.BreakIterator.getCharacterInstance()
    iterator.setText(this)
    var kept = 0
    var end = 0
    var start = iterator.first()
    var next = iterator.next()
    while (next != java.text.BreakIterator.DONE) {
        val size = substring(start, next).toByteArray(Charsets.UTF_8).size
        if (kept + size > limit) break
        kept += size
        end = next
        start = next
        next = iterator.next()
    }
    return substring(0, end)
}

fun <T> List<T>.capped(limit: Int): List<T> = if (size > limit) take(max(0, limit)) else this

/** What an exercise may hold: the settings on its settings screen, the notes and labels of
 *  its pattern, and how long and how full a run of it gets. The one limit a user is
 *  expected to meet is `maxDuration`; the rest only keep the app safe. */
object ExerciseLimits {
    val repeatCount = 1..1000
    val transposePerRepeat = -24..24
    val pitchShift = -24..24
    val speedPerRepeat = -150..150
    const val beatsBetweenRepsMax = 100.0

    const val notesPerRepetition = 2000
    const val ghostsPerRepetition = 2000
    const val labelsPerRepetition = 1000
    /** Notes, ghost notes and labels a whole run may hold, every repetition counted. */
    const val timelineItems = 100_000
    val pitch = 0..127
    const val patternBeats = 7200.0
    const val shortestNote = 1.0 / 64
    const val labelLead = 16.0

    /** The longest a run of an exercise may last, in seconds, as the intro screen shows it. */
    const val maxDuration = 30.0 * 60
    const val maxDurationMinutes = 30
    const val durationSlack = 0.0005

    /** The whole number between `from` (taken to fit) and `to` that lies furthest towards
     *  `to` while `fits` still holds; `to` itself when it fits. */
    fun furthest(from: Int, to: Int, fits: (Int) -> Boolean): Int {
        if (from == to || fits(to)) return to
        var good = from
        var bad = to
        while (abs(bad - good) > 1) {
            val middle = good + (bad - good) / 2
            if (fits(middle)) good = middle else bad = middle
        }
        return good
    }
}

/** The tempos `bpm` can be set to: the settings screen's Tempo slider and the MIDI editor's
 *  both span this. */
const val tempoMin = 40.0
const val tempoMax = 240.0

private fun Int.clampedTo(range: IntRange) = coerceIn(range.first, range.last)

/** This exercise with every setting brought inside `ExerciseLimits` and every text inside
 *  `TextLimit`. The category is left as it is. */
fun Exercise.withinLimits(): Exercise {
    val repeats = repeatCount.clampedTo(ExerciseLimits.repeatCount)
    val limited = copy(
        name = name.limited(TextLimit.exerciseName),
        details = details.limited(TextLimit.exerciseDetails),
        uploaderName = uploaderName.limited(TextLimit.username),
        downloadedFrom = downloadedFrom?.limited(TextLimit.username),
        pitchShift = pitchShift.clampedTo(ExerciseLimits.pitchShift),
        bpm = if (bpm.isFinite()) bpm.coerceIn(tempoMin, tempoMax) else 120.0,
        repeatCount = repeats,
        transposePerRepeat = transposePerRepeat.clampedTo(ExerciseLimits.transposePerRepeat),
        switchDirectionAfter = switchDirectionAfter.coerceIn(0, repeats - 1),
        speedPerRepeat = speedPerRepeat.clampedTo(ExerciseLimits.speedPerRepeat),
        beatsBetweenReps = if (beatsBetweenReps.isFinite()) beatsBetweenReps.coerceIn(0.0, ExerciseLimits.beatsBetweenRepsMax) else 0.0,
    )
    return if (limited == this) this else limited
}

/** How many repetitions a run actually plays: `repeatCount`, held inside its limit, and to
 *  as many as keep the run within `ExerciseLimits.timelineItems`. */
fun Exercise.playedRepeatCount(items: Int): Int {
    val repeats = repeatCount.clampedTo(ExerciseLimits.repeatCount)
    if (items <= 0) return repeats
    return min(repeats, mostRepeats(items))
}

/** The most repetitions of a pattern laying out `items` things that keep a run within
 *  `ExerciseLimits.timelineItems`: at least one. */
fun mostRepeats(items: Int): Int {
    if (items <= 0) return ExerciseLimits.repeatCount.last
    return max(1, min(ExerciseLimits.repeatCount.last, ExerciseLimits.timelineItems / items))
}

fun MIDINote.withinLimits(): MIDINote {
    val held = copy(
        pitch = pitch.clampedTo(ExerciseLimits.pitch),
        beat = if (beat.isFinite()) beat.coerceIn(0.0, ExerciseLimits.patternBeats) else 0.0,
        length = if (length.isFinite()) length.coerceIn(ExerciseLimits.shortestNote, ExerciseLimits.patternBeats) else ExerciseLimits.shortestNote,
    )
    return if (held == this) this else held
}

fun MIDIText.withinLimits(): MIDIText {
    val held = copy(
        text = text.limited(TextLimit.label),
        pitch = pitch.clampedTo(ExerciseLimits.pitch),
        beat = if (beat.isFinite()) beat.coerceIn(-ExerciseLimits.labelLead, ExerciseLimits.patternBeats) else 0.0,
    )
    return if (held == this) this else held
}

// MARK: - How long a run lasts

/** What `Exercise.runLength` needs to know about a pattern to time a run of it. */
data class PatternExtent(
    /** Where the last note or ghost note ends, in beats; null when there are none. */
    val end: Double?,
    /** The notes, ghost notes and labels one repetition lays out. */
    val items: Int,
) {
    constructor(notes: List<MIDINote>, ghosts: List<MIDINote>, labels: List<MIDIText>) : this(
        end = (notes.asSequence() + ghosts.asSequence()).map { it.beat + it.length }.maxOrNull(),
        items = notes.size + ghosts.size + labels.size,
    )
}

/** How long a run of this exercise lasts, in seconds, over a pattern of `extent`: the
 *  count-in, every repetition at its own tempo and the beat waited at the end. */
fun Exercise.runLength(extent: PatternExtent): Double {
    if (bpm <= 0) return 0.0
    var lastBeat = 0.0
    val end = extent.end
    if (end != null) {
        val patternEnd = max(0.0, end)
        val layout = repeatLayout(ceil(patternEnd) + max(0.0, beatsBetweenReps), extent.items)
        val lastStart = if (layout.count > 0) layout.starts[layout.count - 1] else 0.0
        val lastScale = if (layout.count > 0) layout.scales[layout.count - 1] else 1.0
        lastBeat = lastStart + patternEnd * lastScale
    }
    return (lastBeat + playbackLeadInBeats + 1) * (60 / bpm)
}

/** Whether a run over `extent` keeps within `allowance` seconds. */
fun Exercise.fitsLength(extent: PatternExtent, allowance: Double): Boolean =
    runLength(extent) <= allowance + ExerciseLimits.durationSlack

/** How long a change to this exercise may leave it: the half hour, or longer for an
 *  exercise that already was. */
fun Exercise.lengthAllowance(extent: PatternExtent): Double = max(ExerciseLimits.maxDuration, runLength(extent))

/** Whether `repeatCount` repetitions of a pattern laying out `items` things stay within
 *  `ExerciseLimits.timelineItems`. */
fun Exercise.fitsTimeline(items: Int): Boolean =
    repeatCount.clampedTo(ExerciseLimits.repeatCount) <= mostRepeats(items)
