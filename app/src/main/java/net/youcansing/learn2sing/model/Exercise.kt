package net.youcansing.learn2sing.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import net.youcansing.learn2sing.core.lower
import net.youcansing.learn2sing.core.numberElement
import net.youcansing.learn2sing.core.parseUUID
import java.util.UUID
import kotlin.math.roundToLong

/** Whether an exercise stays in the user's own library or also appears on the
 *  Community tab. The raw values are what the documents carry. */
enum class ExerciseVisibility(val raw: String) {
    Private("private"),
    Public("public");

    companion object {
        fun from(raw: String?): ExerciseVisibility = entries.firstOrNull { it.raw == raw } ?: Private
    }
}

/**
 * One exercise and every setting it plays with. The same document the iOS app writes, key
 * for key, so a backup file or a community upload moves between the two apps unchanged.
 */
@Serializable(with = ExerciseSerializer::class)
data class Exercise(
    val id: UUID = UUID.randomUUID(),
    val name: String,
    /** Shown on the intro screen before playback. */
    val details: String = "",
    /** The group it belongs to in the list ("" = none). */
    val category: String = "",
    /** Transposes all notes by this many semitones. */
    val pitchShift: Int = 0,
    /** Playback tempo in beats per minute. */
    val bpm: Double = 120.0,
    /** How many times the pattern is played back. */
    val repeatCount: Int = 1,
    /** Semitones to shift up each repetition (negative = down). */
    val transposePerRepeat: Int = 0,
    /** Flip the transpose direction after this many repetitions (0 = never). */
    val switchDirectionAfter: Int = 0,
    /** BPM added to each repetition's tempo (negative = slower). */
    val speedPerRepeat: Int = 0,
    /** Silent beats inserted between repetitions. */
    val beatsBetweenReps: Double = 0.0,
    val visibility: ExerciseVisibility = ExerciseVisibility.Private,
    /** The profile username stamped when made public. */
    val uploaderName: String = "",
    /** Set when copied in from the Community tab, to the uploader it came from (which may
     *  itself be ""). null means the user created it. */
    val downloadedFrom: String? = null,
) {
    fun toJson(): JsonObject = buildJsonObject {
        // Lowercase, as the iOS app writes it into every community request body.
        put("id", id.lower)
        put("name", name)
        put("details", details)
        put("category", category)
        put("pitchShift", pitchShift)
        put("bpm", numberElement(bpm))
        put("repeatCount", repeatCount)
        put("transposePerRepeat", transposePerRepeat)
        put("switchDirectionAfter", switchDirectionAfter)
        put("speedPerRepeat", speedPerRepeat)
        put("beatsBetweenReps", numberElement(beatsBetweenReps))
        put("visibility", visibility.raw)
        put("uploaderName", uploaderName)
        // Omitted when null, so an exercise the user made uploads exactly the document
        // it always did.
        downloadedFrom?.let { put("downloadedFrom", it) }
    }

    companion object {
        /** Hand-written so documents written before a field existed still decode, and the
         *  legacy `speed` (a percentage of 120 BPM) still reads as a tempo. */
        fun fromJson(json: JsonObject): Exercise {
            fun str(key: String) = (json[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
            fun intValue(key: String) = (json[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }
            fun dbl(key: String) = (json[key] as? JsonPrimitive)?.doubleOrNull
            val name = str("name") ?: throw SerializationException("exercise without a name")
            val bpm = dbl("bpm") ?: dbl("speed")?.let { (120.0 * it / 100.0).roundToLong().toDouble() } ?: 120.0
            // Whatever a document says, the exercise that comes out of it keeps to the
            // limits: a public one is decoded on other people's phones.
            return Exercise(
                id = parseUUID(str("id")) ?: UUID.randomUUID(),
                name = name,
                details = str("details") ?: "",
                category = str("category") ?: "",
                pitchShift = intValue("pitchShift") ?: 0,
                bpm = bpm,
                repeatCount = intValue("repeatCount") ?: 1,
                transposePerRepeat = intValue("transposePerRepeat") ?: 0,
                switchDirectionAfter = intValue("switchDirectionAfter") ?: 0,
                speedPerRepeat = intValue("speedPerRepeat") ?: 0,
                beatsBetweenReps = dbl("beatsBetweenReps") ?: 0.0,
                visibility = ExerciseVisibility.from(str("visibility")),
                uploaderName = str("uploaderName") ?: "",
                downloadedFrom = str("downloadedFrom"),
            ).withinLimits()
        }
    }
}

object ExerciseSerializer : KSerializer<Exercise> {
    override val descriptor: SerialDescriptor = JsonObject.serializer().descriptor
    override fun deserialize(decoder: Decoder): Exercise =
        Exercise.fromJson((decoder as JsonDecoder).decodeJsonElement().jsonObject)
    override fun serialize(encoder: Encoder, value: Exercise) =
        (encoder as JsonEncoder).encodeJsonElement(value.toJson())
}

/** One note of a pattern: its MIDI pitch, where it starts and how long it lasts, in beats. */
@Serializable(with = MIDINoteSerializer::class)
data class MIDINote(
    val id: UUID = UUID.randomUUID(),
    val pitch: Int,
    val beat: Double,
    val length: Double,
) {
    fun toJson(withID: Boolean = true): JsonObject = buildJsonObject {
        if (withID) put("id", id.lower)
        put("pitch", pitch)
        put("beat", numberElement(beat))
        put("length", numberElement(length))
    }

    companion object {
        /** Held to a MIDI note and a place in the pattern whatever the document says. */
        fun fromJson(json: JsonObject) = MIDINote(
            id = parseUUID((json["id"] as? JsonPrimitive)?.content) ?: UUID.randomUUID(),
            pitch = json["pitch"]!!.jsonPrimitive.let { it.intOrNull ?: it.double.coerceIn(-1e9, 1e9).toInt() },
            beat = json["beat"]!!.jsonPrimitive.double,
            length = json["length"]!!.jsonPrimitive.double,
        ).withinLimits()
    }
}

object MIDINoteSerializer : KSerializer<MIDINote> {
    override val descriptor: SerialDescriptor = JsonObject.serializer().descriptor
    override fun deserialize(decoder: Decoder) =
        MIDINote.fromJson((decoder as JsonDecoder).decodeJsonElement().jsonObject)
    override fun serialize(encoder: Encoder, value: MIDINote) =
        (encoder as JsonEncoder).encodeJsonElement(value.toJson())
}

/**
 * A free-floating text label on the grid. It shares the note coordinates (a `pitch` row,
 * a `beat`) so it scrolls in lockstep with the notes.
 */
@Serializable(with = MIDITextSerializer::class)
data class MIDIText(
    val id: UUID = UUID.randomUUID(),
    val text: String,
    val pitch: Int,
    /** The label's left edge, in beats. */
    val beat: Double,
    /** Where each note around this label lies from its middle, nearest first, leaving out
     *  a note whose beats the middle sits in. Set by `Exercise.timeline`, together with
     *  `tempoScale`, for a screen to keep the text clear of notes a faster repetition
     *  squeezes in on it (see `noteFitScale`). Never stored. */
    val noteGaps: List<NoteGap> = emptyList(),
    /** How far the repetition this label is drawn in squeezes the written beats: 1 at the
     *  written tempo. Set by `Exercise.timeline`; never stored either. */
    val tempoScale: Double = 1.0,
) {
    /** One note as `noteGaps` lists it: how far its nearer end is from the label's
     *  middle, in beats at the written tempo, and how many rows above the label's row it
     *  is (negative below). */
    data class NoteGap(val beats: Double, val rows: Int)

    /** Where the label sits on the timeline: its middle, which is what it is placed,
     *  dragged and drawn by. */
    val centreBeat: Double get() = beat + midiTextHalfWidth(text)

    fun withCentreBeat(centre: Double) = copy(beat = centre - midiTextHalfWidth(text))

    fun toJson(withID: Boolean = true): JsonObject = buildJsonObject {
        if (withID) put("id", id.lower)
        put("text", text)
        put("pitch", pitch)
        put("beat", numberElement(beat))
    }

    companion object {
        fun fromJson(json: JsonObject) = MIDIText(
            id = parseUUID((json["id"] as? JsonPrimitive)?.content) ?: UUID.randomUUID(),
            text = json["text"]!!.jsonPrimitive.content,
            pitch = json["pitch"]!!.jsonPrimitive.let { it.intOrNull ?: it.double.coerceIn(-1e9, 1e9).toInt() },
            beat = json["beat"]!!.jsonPrimitive.double,
        ).withinLimits()
    }
}

object MIDITextSerializer : KSerializer<MIDIText> {
    override val descriptor: SerialDescriptor = JsonObject.serializer().descriptor
    override fun deserialize(decoder: Decoder) =
        MIDIText.fromJson((decoder as JsonDecoder).decodeJsonElement().jsonObject)
    override fun serialize(encoder: Encoder, value: MIDIText) =
        (encoder as JsonEncoder).encodeJsonElement(value.toJson())
}

/** Decodes a stored array of notes, skipping any entry that doesn't decode. */
fun decodeNotes(element: JsonElement?): List<MIDINote> =
    runCatching { element!!.jsonArray.mapNotNull { runCatching { MIDINote.fromJson(it.jsonObject) }.getOrNull() } }
        .getOrDefault(emptyList())

fun decodeTexts(element: JsonElement?): List<MIDIText> =
    runCatching { element!!.jsonArray.mapNotNull { runCatching { MIDIText.fromJson(it.jsonObject) }.getOrNull() } }
        .getOrDefault(emptyList())

/**
 * An ordered list of exercises the user assembles on the Home tab. Keyed by id — names are
 * free-form — and an exercise can be in any number of routines.
 */
@Serializable
data class Routine(
    @Serializable(with = UUIDSerializer::class) val id: UUID = UUID.randomUUID(),
    val name: String,
    /** Shown on the routine's intro screen, like an exercise's details. */
    val details: String = "",
    val exerciseIDs: List<@Serializable(with = UUIDSerializer::class) UUID> = emptyList(),
) {
    /** This routine with its texts cut to their limits, as the iOS decoder holds them. */
    fun withinLimits(): Routine {
        val held = copy(name = name.limited(TextLimit.routineName), details = details.limited(TextLimit.routineDetails))
        return if (held == this) this else held
    }
}

/** UUIDs as the iOS app encodes them: upper-case strings, read case-insensitively. */
object UUIDSerializer : KSerializer<UUID> {
    override val descriptor: SerialDescriptor =
        kotlinx.serialization.descriptors.PrimitiveSerialDescriptor("UUID", kotlinx.serialization.descriptors.PrimitiveKind.STRING)
    override fun deserialize(decoder: Decoder): UUID =
        parseUUID(decoder.decodeString()) ?: throw SerializationException("bad UUID")
    override fun serialize(encoder: Encoder, value: UUID) =
        encoder.encodeString(value.toString().uppercase())
}

/**
 * The on-disk format for export/import and the library the profile carries: the exercise
 * list plus each one's pattern keyed by the exercise's UUID string (upper case, as the
 * iOS app writes it).
 */
@Serializable
data class ExerciseBundle(
    val exercises: List<Exercise>,
    /** The category display order at export time. */
    val categories: List<String>? = null,
    val midi: Map<String, List<MIDINote>> = emptyMap(),
    /** Text labels per exercise UUID string. */
    val texts: Map<String, List<MIDIText>>? = null,
    /** Ghost notes per exercise UUID string, for the exercises that have any. Optional so
     *  bundles written before the ghost tool existed still decode. */
    val ghosts: Map<String, List<MIDINote>>? = null,
) {
    /** The pattern for `id`, looked up whichever case its key was written in. */
    fun notes(id: UUID): List<MIDINote>? = lookup(midi, id)

    fun labels(id: UUID): List<MIDIText>? = texts?.let { lookup(it, id) }

    fun ghostNotes(id: UUID): List<MIDINote>? = ghosts?.let { lookup(it, id) }

    /** This bundle with any repeated exercise id dropped, keeping the first of each. */
    val deduplicated: ExerciseBundle
        get() {
            val seen = HashSet<UUID>()
            return copy(exercises = exercises.filter { seen.add(it.id) })
        }

    /** This bundle narrowed to `ids`, carrying their patterns, texts and ghost notes and only the
     *  categories those exercises belong to. */
    fun filtered(ids: Set<UUID>): ExerciseBundle {
        val kept = exercises.filter { it.id in ids }
        val keys = kept.map { it.id.toString().lowercase() }.toSet()
        return ExerciseBundle(
            exercises = kept,
            categories = categories?.filter { category -> kept.any { it.category == category } },
            midi = midi.filterKeys { it.lowercase() in keys },
            texts = texts?.filterKeys { it.lowercase() in keys },
            ghosts = ghosts?.filterKeys { it.lowercase() in keys },
        )
    }

    companion object {
        private fun <T> lookup(map: Map<String, T>, id: UUID): T? =
            map[id.toString().uppercase()] ?: map[id.toString()] ?: map.entries.firstOrNull {
                it.key.equals(id.toString(), ignoreCase = true)
            }?.value
    }
}
