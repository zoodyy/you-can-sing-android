package net.youcansing.learn2sing.progress

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.longOrNull
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.parseUUID
import net.youcansing.learn2sing.core.upper
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.profile.ProfileSync
import net.youcansing.learn2sing.store.ExerciseStore
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * One completed run of an exercise: when it finished (seconds since 1970), the score it
 * earned, and where it was started from, as `RunSource` names it — there for the
 * developer's statistics, which the profile document carries it to, and read by nothing
 * in the app. null for the runs recorded before it was noted. Kept as the bare name, so a
 * history holding a place some later version added still decodes.
 */
data class ScoreEntry(val date: Double, val score: Int, val source: String? = null) {
    /** The whole second the run finished in: how the profile document dates it, and as
     *  fine as the date of a run restored from there gets. */
    val second: Long get() = date.roundToLong()
}

/**
 * The place in the app a run was started from: a tab, or a category or card of the Home
 * tab. The score history notes it beside every run it records and the profile document
 * carries it as `scoreSources`, for the developer's statistics and nothing else. A run
 * keeps the place it was started from through the score screen's Play Again and Next.
 * The raw values are what the document stores, in English whatever the app is shown in,
 * and they are never changed.
 */
enum class RunSource(val raw: String) {
    /** The Home tab's Recommended card: its queue screen, from the top, Continue, or a row. */
    Recommended("Recommended"),
    /** A row of Recommended while Settings ▸ Home Tab shows it as a list. */
    RecommendedList("Recommended List"),
    /** New for You, along with the uploader's profile its "Created by" line opens. */
    NewForYou("New for You"),
    Routines("Routines"),
    Favorites("Favorites"),
    Recent("Recent"),
    Exercises("Exercises"),
    /** The Community tab, an uploader's profile opened there included. */
    Community("Community"),
}

/** Every finished run's score per exercise, kept under `scores_<uuid>`. */
object ScoreHistory {
    private const val keyPrefix = "scores_"

    fun key(id: UUID) = keyPrefix + id.upper

    /** Bumped on every change, so the screens drawing scores can observe them. */
    var revision by mutableStateOf(0)
        private set

    fun entries(id: UUID): List<ScoreEntry> = decode(Defaults.element(key(id)))

    private fun decode(element: JsonElement?): List<ScoreEntry> {
        val array = element as? JsonArray ?: return emptyList()
        return array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val date = (obj["date"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            val score = (obj["score"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            val source = (obj["source"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ScoreEntry(date, score, source)
        }
    }

    private fun encode(entries: List<ScoreEntry>): JsonArray = JsonArray(entries.map {
        val fields = linkedMapOf<String, JsonElement>("date" to JsonPrimitive(it.date), "score" to JsonPrimitive(it.score))
        it.source?.let { source -> fields["source"] = JsonPrimitive(source) }
        JsonObject(fields)
    })

    /** Appends a finished run, noting where it was started from. A 0% score is a silent
     *  or abandoned run, not a real attempt, so it is never saved. */
    fun record(score: Int, id: UUID, source: RunSource?, date: Double = System.currentTimeMillis() / 1000.0) {
        if (score <= 0) return
        Defaults.setElement(key(id), encode(entries(id) + ScoreEntry(date, score, source?.raw)))
        syncChanged()
    }

    fun delete(id: UUID) {
        Defaults.remove(key(id))
        syncChanged()
    }

    /** Wipes every recorded score, including any left by exercises no longer in the
     *  library. Settings ▸ Reset ▸ Scores. */
    fun deleteAll() {
        for (key in Defaults.keys()) if (key.startsWith(keyPrefix)) Defaults.remove(key)
        syncChanged()
    }

    /** Every recorded history, keyed by exercise UUID string. */
    fun all(): Map<String, List<ScoreEntry>> {
        val result = HashMap<String, List<ScoreEntry>>()
        for (key in Defaults.keys()) {
            if (!key.startsWith(keyPrefix)) continue
            val idString = key.removePrefix(keyPrefix)
            if (parseUUID(idString) == null) continue
            val saved = decode(Defaults.element(key))
            if (saved.isNotEmpty()) result[idString] = saved
        }
        return result
    }

    /** Merges restored histories, keeping what is already on the device. A run takes
     *  seconds to sing, so the second it finished in tells two apart. The restored runs
     *  come with where they were started from, so the profile uploaded after a reinstall
     *  still says so. */
    fun merge(histories: Map<String, List<ScoreEntry>>) {
        for ((idString, remote) in histories) {
            val id = parseUUID(idString) ?: continue
            val merged = entries(id).toMutableList()
            val known = merged.map { it.second }.toSet()
            merged += remote.filter { it.second !in known }
            merged.sortBy { it.date }
            Defaults.setElement(key(id), encode(merged))
        }
        revision += 1
    }

    private fun syncChanged() {
        revision += 1
        SkillLevelStore.recompute()
        ProfileSync.scheduleUpload()
    }

    /** A history as the profile document carries it: `[t₀, s₀, t₁, s₁, …]`. */
    fun doc(entries: List<ScoreEntry>): JsonArray = JsonArray(
        entries.sortedBy { it.date }.flatMap {
            listOf(JsonPrimitive(it.second), JsonPrimitive(it.score))
        })

    /** The runs a document's history holds, oldest first, each with where it was started
     *  from as `sources` (the document's `scoreSources` for the same exercise) has it. */
    fun fromDoc(element: JsonElement?, sources: JsonElement? = null): List<ScoreEntry> {
        val values = runCatching { element!!.jsonArray.map { (it as JsonPrimitive).longOrNull ?: it.doubleOrNull!!.toLong() } }
            .getOrNull() ?: return emptyList()
        val named = sourcesFromDoc(sources)
        return (0 until values.size - 1 step 2).map {
            ScoreEntry(values[it].toDouble(), values[it + 1].toInt(), named[values[it].toString()])
        }
    }

    /**
     * Where the runs of a history were started from, as the profile document carries it
     * beside the history: `{"1796246120": "Recommended", …}`, the second each run finished
     * in to the place. Only the runs that know their place are in it; null when none does.
     */
    fun sourcesDoc(entries: List<ScoreEntry>): JsonObject? {
        val sources = LinkedHashMap<String, JsonElement>()
        for (entry in entries) entry.source?.let { sources[entry.second.toString()] = JsonPrimitive(it) }
        return if (sources.isEmpty()) null else JsonObject(sources)
    }

    /** Read leniently: whatever is there in a shape this version doesn't know says
     *  nothing, since a document that fails to decode would cost the whole restore. */
    private fun sourcesFromDoc(element: JsonElement?): Map<String, String> {
        val obj = element as? JsonObject ?: return emptyMap()
        return obj.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { k to it } }.toMap()
    }
}

// MARK: - Practice log

/** One day of the practice calendar and how many seconds were practised on it, singing
 *  and on the screens around it together. */
data class PracticeDay(val date: LocalDate, val seconds: Int)

/**
 * Practice-time storage: seconds per local day, counted from 1 Jan 1970. Two times are
 * kept for each day, apart from one another: what was spent singing, and what was spent
 * on the screens around the runs (see `Part`). What "Time Spent Singing" draws, and
 * measures against the daily goal, is the two added up; the profile document carries each.
 */
object PracticeLog {
    /** The two times the log keeps for a day. */
    enum class Part(val key: String) {
        /** Spent singing, on the playback screen. A run played to the end counts for its
         *  full length, one left before that for as much of it as was played (`RunTime`). */
        Singing("practiceSeconds"),
        /** Spent on the screens around the runs while the singer was active on them: an
         *  exercise's intro, the score a run ends on and the review opened from there. */
        NonPlayback("nonPlaybackSeconds"),
    }

    /** How much history is kept, which is also as far back as the Time Spent Singing
     *  screen can look. Not for ever, since the whole log rides in the profile document. */
    private const val keptDays = 400

    var revision by mutableStateOf(0)
        private set

    fun day(date: LocalDate): Long = ChronoUnit.DAYS.between(LocalDate.of(1970, 1, 1), date)

    fun date(day: Long): LocalDate = LocalDate.of(1970, 1, 1).plusDays(day)

    private fun today(): LocalDate = LocalDate.now(ZoneId.systemDefault())

    /** One part of the log: the seconds it has for each day, keyed by day number. */
    fun seconds(part: Part): Map<Long, Int> {
        val obj = Defaults.element(part.key) as? JsonObject ?: return emptyMap()
        val log = HashMap<Long, Int>()
        for ((k, v) in obj) {
            val day = k.toLongOrNull() ?: continue
            log[day] = (v as? JsonPrimitive)?.intOrNull ?: continue
        }
        return log
    }

    /** The whole log, both parts together. */
    fun all(): Map<Long, Int> {
        val log = HashMap<Long, Int>()
        for (part in Part.entries) for ((day, seconds) in seconds(part)) log[day] = (log[day] ?: 0) + seconds
        return log
    }

    /** The log as it is drawn: `all()`, with what PracticeSession has counted today and
     *  not filed yet, so a screen come back to from a run shows its time straight away. */
    private fun shown(): Map<Long, Int> {
        // Read, so whatever draws the log is drawn again as it changes.
        @Suppress("UNUSED_VARIABLE") val observed = revision
        val log = all().toMutableMap()
        val unfiled = PracticeSession.unfiledSeconds
        if (unfiled > 0) log[day(today())] = (log[day(today())] ?: 0) + unfiled
        return log
    }

    /** Adds `seconds` to one part of the day `date` falls on. */
    fun add(seconds: Int, part: Part, date: LocalDate = today()) {
        if (seconds <= 0) return
        val log = seconds(part).toMutableMap()
        log[day(date)] = (log[day(date)] ?: 0) + seconds
        save(log, part)
    }

    /** What a run `seconds` long adds: the log keeps whole seconds, so each run is
     *  rounded on its own before it goes in. */
    fun filedSeconds(seconds: Double): Int = if (seconds > 0) Math.round(seconds).toInt() else 0

    /** The last `count` days, oldest first. */
    fun recentDays(count: Int, today: LocalDate = today()): List<PracticeDay> {
        val log = shown()
        return (count - 1 downTo 0).map { back ->
            val date = today.minusDays(back.toLong())
            PracticeDay(date, log[day(date)] ?: 0)
        }
    }

    /** Every day from `start` through `end`, oldest first, the empty ones included —
     *  what the Time Spent Singing screen draws for the range picked on it. */
    fun days(start: LocalDate, end: LocalDate): List<PracticeDay> {
        val log = shown()
        val days = ArrayList<PracticeDay>()
        var date = start
        while (!date.isAfter(end)) {
            days += PracticeDay(date, log[day(date)] ?: 0)
            date = date.plusDays(1)
        }
        return days
    }

    /** The first day anything was practised on, or null before the first run. */
    fun firstDay(): LocalDate? = all().filter { it.value > 0 }.keys.minOrNull()?.let { date(it) }

    private fun save(log: Map<Long, Int>, part: Part) {
        val cutoff = day(today()) - keptDays
        val kept = log.filter { it.key > cutoff && it.value > 0 }
        Defaults.setElement(part.key, JsonObject(kept.entries.associate { it.key.toString() to JsonPrimitive(it.value) }))
        logChanged()
    }

    /** Wipes every recorded day, and what has been counted towards today without being
     *  filed yet. Settings ▸ Reset ▸ Home ▸ Clear Practice Time. */
    fun deleteAll() {
        PracticeSession.dropUnfiled()
        for (part in Part.entries) Defaults.remove(part.key)
        logChanged()
    }

    /** One part as the profile document carries it: `[d₀, s₀, d₁, s₁, …]`, oldest first;
     *  null when it has nothing in it yet. */
    fun doc(part: Part): List<Long>? {
        val log = seconds(part)
        if (log.isEmpty()) return null
        return log.keys.sorted().flatMap { listOf(it, log[it]!!.toLong()) }
    }

    /** Merges one part of a restored log, keeping whichever side recorded more per day. */
    fun merge(doc: List<Long>, part: Part) {
        val log = seconds(part).toMutableMap()
        var i = 0
        while (i + 1 < doc.size) {
            log[doc[i]] = max(log[doc[i]] ?: 0, doc[i + 1].toInt())
            i += 2
        }
        save(log, part)
    }

    /** Bumped by PracticeSession as its unfiled count changes the drawn log. */
    fun shownChanged() { revision += 1 }

    private fun logChanged() {
        revision += 1
        ProfileSync.scheduleUpload()
    }
}

// MARK: - Skill level

/** One exercise the singer has sung, with what the server rates it at. */
class RatedExercise(val difficulty: Double, val runs: List<ScoreEntry>)

/**
 * How the singer's skill level is worked out (0-100 on the hardness scale the difficulty
 * stars fill along). A port of the iOS estimate with its constants: readings are averaged
 * per exercise, each counting for how recently it was last sung (`ageWeights`), and held
 * against what the singer's older runs say — or against `starting` without any — at
 * `startingWeight` exercises.
 */
object SkillLevel {
    const val starting = 25.0
    const val startingWeight = 2.0
    const val cleanRun = 70.0
    const val scoreGain = 0.5
    const val ceilingScore = 92.0
    const val floorScore = 15.0
    const val settlingPasses = 5
    const val spread = 25.0

    /** What a run counts for by how many calendar days ago it was sung, each step up to
     *  and including its day: in full today, nearly in full for two weeks, a quarter up
     *  to two months, and next to nothing after that. */
    val ageWeights = listOf(0 to 1.0, 14 to 0.95, 60 to 0.25, 120 to 0.002)

    /** What a run older than the last of `ageWeights` counts for. */
    const val oldestWeight = 0.001

    /** How many days back a run counts as recent: an exercise sung since is one the
     *  level is read from; runs from before go into the background it is held against. */
    const val recentDays = 60

    fun hardness(difficulty: Double): Double = 100 - min(max(difficulty, 0.0), 100.0)

    fun level(difficulty: Double, score: Double): Double {
        val reading = hardness(difficulty) + (score - cleanRun) * scoreGain
        return min(max(reading, 0.0), 100.0)
    }

    /** The calendar days `ageWeights` counts in, turned into moments once per estimate. */
    private class RunAges(now: Double, zone: ZoneId) {
        private val steps: List<Pair<Double, Double>>
        private val recentStart: Double

        init {
            val today = Instant.ofEpochMilli((now * 1000).toLong()).atZone(zone).toLocalDate()
            fun start(daysAgo: Int) = today.minusDays(daysAgo.toLong()).atStartOfDay(zone).toEpochSecond().toDouble()
            steps = ageWeights.map { (days, weight) -> start(days) to weight }
            recentStart = start(recentDays)
        }

        /** What a run sung at `date` counts for; one dated in the future counts as today's. */
        fun weight(date: Double): Double = steps.firstOrNull { date >= it.first }?.second ?: oldestWeight

        fun isRecent(date: Double) = date >= recentStart
    }

    private class Reading(val level: Double, val score: Double, val weight: Double)

    fun estimate(rated: List<RatedExercise>, now: Double = System.currentTimeMillis() / 1000.0,
                 zone: ZoneId = ZoneId.systemDefault()): Double {
        val ages = RunAges(now, zone)
        // What the app knew of the singer before the last `recentDays`, held against a
        // beginner's level by how many exercises it covers.
        val older = rated.map { exercise -> RatedExercise(exercise.difficulty, exercise.runs.filter { !ages.isRecent(it.date) }) }
        val olderReadings = readings(older, ages)
        val background = blend(starting, settled(olderReadings), olderReadings.size)
        // And every exercise sung since, held against that, counted in exercises.
        val recent = rated.count { exercise -> exercise.runs.any { ages.isRecent(it.date) } }
        val level = blend(background, settled(readings(rated, ages)), recent)
        return Math.round(level * 10) / 10.0
    }

    private fun readings(rated: List<RatedExercise>, ages: RunAges): List<Reading> = rated.mapNotNull { exercise ->
        var scoreSum = 0.0
        var scoreWeight = 0.0
        var newest = 0.0
        for (run in exercise.runs) {
            val weight = ages.weight(run.date)
            scoreSum += run.score * weight
            scoreWeight += weight
            newest = max(newest, weight)
        }
        if (scoreWeight <= 0) return@mapNotNull null
        val score = scoreSum / scoreWeight
        Reading(level(exercise.difficulty, score), score, newest)
    }

    /** The weighted average of `readings`, with the runs that ran out of scale taken as
     *  the bounds they are. null when there is nothing to average. */
    private fun settled(readings: List<Reading>): Double? {
        val total = readings.sumOf { it.weight }
        if (total <= 0) return null
        var settled = readings.sumOf { it.level * it.weight } / total
        for (pass in 0 until settlingPasses) {
            var sum = 0.0
            var weight = 0.0
            for (reading in readings) {
                if (reading.score >= ceilingScore && reading.level < settled) continue
                if (reading.score <= floorScore && reading.level > settled) continue
                sum += reading.level * reading.weight
                weight += reading.weight
            }
            if (weight <= 0) break
            val moved = abs(sum / weight - settled)
            settled = sum / weight
            if (moved < 0.05) break
        }
        return settled
    }

    /** `level`, read from `count` exercises, held against `prior` at `startingWeight`. */
    private fun blend(prior: Double, level: Double?, count: Int): Double {
        if (level == null || count <= 0) return prior
        return (prior * startingWeight + level * count) / (startingWeight + count)
    }
}

/**
 * The singer's skill level as the app carries it around, worked out whenever the scores
 * or the server's difficulties change, and how hard each exercise in the library is.
 */
object SkillLevelStore {
    private const val levelKey = "skillLevel"

    var level by mutableDoubleStateOf(SkillLevel.starting)
        private set

    var hardness by mutableStateOf<Map<UUID, Double>>(emptyMap())
        private set

    private var restoredLevel: Double? = null
    private var started = false

    fun init() {
        level = Defaults.double(levelKey) ?: SkillLevel.starting
    }

    fun start() {
        started = true
        recompute()
    }

    fun recompute() {
        if (!started) return
        val difficulties = CommunitySync.counts.difficulties
        val map = HashMap<UUID, Double>()
        for (exercise in ExerciseStore.exercises) {
            val difficulty = difficulties[publicID(exercise.id)] ?: continue
            map[exercise.id] = SkillLevel.hardness(difficulty)
        }
        hardness = map

        val histories = ScoreHistory.all()
        val rated = ArrayList<RatedExercise>()
        for ((idString, runs) in histories) {
            if (runs.isEmpty()) continue
            val id = parseUUID(idString) ?: continue
            // An exercise sung from the Community tab is scored under the public id it
            // was listed by; everything in the library under a private one.
            val difficulty = difficulties[publicID(id)] ?: difficulties[id] ?: continue
            rated += RatedExercise(difficulty, runs)
        }
        if (histories.isEmpty()) {
            updateLevel(restoredLevel ?: SkillLevel.starting)
            return
        }
        if (rated.isEmpty()) return
        updateLevel(SkillLevel.estimate(rated))
    }

    fun adopt(restored: Double) {
        if (Defaults.contains(levelKey)) return
        restoredLevel = min(max(restored, 0.0), 100.0)
        updateLevel(restoredLevel ?: SkillLevel.starting)
    }

    /** "Delete Everything": a new singer's level, with no restored one held over. Nothing
     *  is written — a fresh install has no level on file until it has sung something. */
    fun forget() {
        restoredLevel = null
        level = SkillLevel.starting
        Defaults.remove(levelKey)
        recompute()
    }

    private fun updateLevel(new: Double) {
        if (new == level) return
        level = new
        Defaults.set(levelKey, new)
    }

    /** The id the server rates an exercise under: an edited bundled exercise has one of
     *  its own (see `ExerciseStore.ratingID`). */
    private fun publicID(id: UUID): UUID = ExerciseStore.ratingID(id)
}

/** Seconds since 1970 for a date's start-of-day, in the device's zone. */
fun LocalDate.epochSeconds(): Long = atStartOfDay(ZoneId.systemDefault()).toEpochSecond()

fun Double.toInstant(): Instant = Instant.ofEpochMilli((this * 1000).toLong())
