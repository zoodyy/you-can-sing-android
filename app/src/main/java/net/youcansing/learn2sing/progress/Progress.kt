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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.parseUUID
import net.youcansing.learn2sing.core.upper
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.community.PublicIdentifier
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
import kotlin.math.pow
import kotlin.math.roundToLong

/** One completed run of an exercise: when it finished (seconds since 1970) and its score. */
data class ScoreEntry(val date: Double, val score: Int)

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
            ScoreEntry(date, score)
        }
    }

    private fun encode(entries: List<ScoreEntry>): JsonArray = JsonArray(entries.map {
        JsonObject(mapOf("date" to JsonPrimitive(it.date), "score" to JsonPrimitive(it.score)))
    })

    /** Appends a finished run. A 0% score is a silent or abandoned run, never saved. */
    fun record(score: Int, id: UUID, date: Double = System.currentTimeMillis() / 1000.0) {
        if (score <= 0) return
        Defaults.setElement(key(id), encode(entries(id) + ScoreEntry(date, score)))
        syncChanged()
    }

    /** Whether `score` beats every run already recorded (never a first-ever score). */
    fun isPersonalRecord(score: Int, id: UUID): Boolean {
        val best = entries(id).maxOfOrNull { it.score } ?: return false
        return score > best
    }

    fun delete(id: UUID) {
        Defaults.remove(key(id))
        syncChanged()
    }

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

    /** Merges restored histories, keeping what is already on the device. */
    fun merge(histories: Map<String, List<ScoreEntry>>) {
        for ((idString, remote) in histories) {
            val id = parseUUID(idString) ?: continue
            val merged = entries(id).toMutableList()
            val known = merged.map { it.date.roundToLong() }.toSet()
            merged += remote.filter { it.date.roundToLong() !in known }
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
            listOf(JsonPrimitive(it.date.roundToLong()), JsonPrimitive(it.score))
        })

    fun fromDoc(element: JsonElement?): List<ScoreEntry> {
        val values = runCatching { element!!.jsonArray.map { (it as JsonPrimitive).longOrNull ?: it.doubleOrNull!!.toLong() } }
            .getOrNull() ?: return emptyList()
        return (0 until values.size - 1 step 2).map { ScoreEntry(values[it].toDouble(), values[it + 1].toInt()) }
    }
}

// MARK: - Practice log

/** One day of the practice calendar and how many seconds were finished on it. */
data class PracticeDay(val date: LocalDate, val seconds: Int)

/** Practice-time storage: seconds practised per local day, counted from 1 Jan 1970. */
object PracticeLog {
    private const val key = "practiceSeconds"
    private const val keptDays = 400

    var revision by mutableStateOf(0)
        private set

    fun day(date: LocalDate): Long = ChronoUnit.DAYS.between(LocalDate.of(1970, 1, 1), date)

    private fun today(): LocalDate = LocalDate.now(ZoneId.systemDefault())

    fun all(): Map<Long, Int> {
        val obj = Defaults.element(key) as? JsonObject ?: return emptyMap()
        val log = HashMap<Long, Int>()
        for ((k, v) in obj) {
            val day = k.toLongOrNull() ?: continue
            log[day] = (v as? JsonPrimitive)?.intOrNull ?: continue
        }
        return log
    }

    /** Adds a finished run's full length to the day it finished on. */
    fun record(seconds: Double, date: LocalDate = today()) {
        if (seconds <= 0) return
        val log = all().toMutableMap()
        log[day(date)] = (log[day(date)] ?: 0) + Math.round(seconds).toInt()
        save(log)
    }

    /** The last `count` days, oldest first. */
    fun recentDays(count: Int, today: LocalDate = today()): List<PracticeDay> {
        val log = all()
        return (count - 1 downTo 0).map { back ->
            val date = today.minusDays(back.toLong())
            PracticeDay(date, log[day(date)] ?: 0)
        }
    }

    private fun save(log: Map<Long, Int>) {
        val cutoff = day(today()) - keptDays
        val kept = log.filter { it.key > cutoff && it.value > 0 }
        Defaults.setElement(key, JsonObject(kept.entries.associate { it.key.toString() to JsonPrimitive(it.value) }))
        syncChanged()
    }

    fun deleteAll() {
        Defaults.remove(key)
        syncChanged()
    }

    /** `[d₀, s₀, d₁, s₁, …]`, oldest first; null when nothing has been practised. */
    fun doc(): List<Long>? {
        val log = all()
        if (log.isEmpty()) return null
        return log.keys.sorted().flatMap { listOf(it, log[it]!!.toLong()) }
    }

    /** Merges a restored log, keeping whichever side recorded more per day. */
    fun merge(doc: List<Long>) {
        val log = all().toMutableMap()
        var i = 0
        while (i + 1 < doc.size) {
            log[doc[i]] = max(log[doc[i]] ?: 0, doc[i + 1].toInt())
            i += 2
        }
        save(log)
    }

    private fun syncChanged() {
        revision += 1
        ProfileSync.scheduleUpload()
    }
}

// MARK: - Skill level

/** One exercise the singer has sung, with what the server rates it at. */
class RatedExercise(val difficulty: Double, val runs: List<ScoreEntry>)

/**
 * How the singer's skill level is worked out (0-100 on the hardness scale the difficulty
 * stars fill along). A port of the iOS estimate with its constants.
 */
object SkillLevel {
    const val starting = 25.0
    const val startingWeight = 2.0
    const val cleanRun = 70.0
    const val scoreGain = 0.5
    const val ceilingScore = 85.0
    const val floorScore = 15.0
    const val settlingPasses = 5
    const val halfLifeDays = 60.0
    const val oldestSay = 0.05
    const val spread = 25.0

    fun hardness(difficulty: Double): Double = 100 - min(max(difficulty, 0.0), 100.0)

    fun level(difficulty: Double, score: Double): Double {
        val reading = hardness(difficulty) + (score - cleanRun) * scoreGain
        return min(max(reading, 0.0), 100.0)
    }

    fun recency(date: Double, now: Double): Double {
        val days = max(0.0, (now - date) / 86_400)
        return max(0.5.pow(days / halfLifeDays), oldestSay)
    }

    private class Reading(val level: Double, val score: Double, val weight: Double)

    fun estimate(rated: List<RatedExercise>, now: Double = System.currentTimeMillis() / 1000.0): Double {
        val readings = ArrayList<Reading>()
        var total = 0.0
        for (exercise in rated) {
            var scoreSum = 0.0
            var scoreWeight = 0.0
            var newest = 0.0
            for (run in exercise.runs) {
                val weight = recency(run.date, now)
                scoreSum += run.score * weight
                scoreWeight += weight
                newest = max(newest, weight)
            }
            if (scoreWeight <= 0) continue
            val score = scoreSum / scoreWeight
            readings += Reading(level(exercise.difficulty, score), score, newest)
            total += newest
        }
        if (total <= 0) return starting

        var settled = readings.sumOf { it.level * it.weight } / total
        repeat(settlingPasses) {
            var sum = 0.0
            var weight = 0.0
            for (reading in readings) {
                if (reading.score >= ceilingScore && reading.level < settled) continue
                if (reading.score <= floorScore && reading.level > settled) continue
                sum += reading.level * reading.weight
                weight += reading.weight
            }
            if (weight <= 0) return@repeat
            val moved = abs(sum / weight - settled)
            settled = sum / weight
            if (moved < 0.05) return blend(settled, total)
        }
        return blend(settled, total)
    }

    private fun blend(settled: Double, total: Double): Double =
        Math.round((starting * startingWeight + settled * total) / (startingWeight + total) * 10) / 10.0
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
    private val publicIDs = HashMap<UUID, UUID>()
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

    private fun updateLevel(new: Double) {
        if (new == level) return
        level = new
        Defaults.set(levelKey, new)
    }

    private fun publicID(id: UUID): UUID = publicIDs.getOrPut(id) { PublicIdentifier.exercise(id) }
}

/** Seconds since 1970 for a date's start-of-day, in the device's zone. */
fun LocalDate.epochSeconds(): Long = atStartOfDay(ZoneId.systemDefault()).toEpochSecond()

fun Double.toInstant(): Instant = Instant.ofEpochMilli((this * 1000).toLong())
