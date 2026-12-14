package net.youcansing.learn2sing.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import net.youcansing.learn2sing.core.AppJson
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.upper
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.progress.ScoreHistory
import net.youcansing.learn2sing.store.localizedName
import java.text.Collator
import java.util.UUID

// MARK: - Exercise dates

/** When an exercise came into the library and when it was last changed, as whole seconds
 *  since 1970 — what "Newest First" and "Recently Updated" sort by. */
@Serializable
data class ExerciseTimestamps(val added: Long? = null, val edited: Long? = null)

/** The dates behind the Exercises tab's date orders, kept beside the library. */
object ExerciseDates {
    const val storageKey = "exerciseDates"
    private val serializer = MapSerializer(String.serializer(), ExerciseTimestamps.serializer())

    fun all(): Map<String, ExerciseTimestamps> {
        val element = Defaults.element(storageKey) ?: return emptyMap()
        return runCatching { AppJson.decodeFromJsonElement(serializer, element) }.getOrDefault(emptyMap())
    }

    fun timestamps(id: UUID): ExerciseTimestamps? = all()[id.upper]

    fun markAdded(ids: List<UUID>, at: Long = nowSeconds()) {
        if (ids.isEmpty()) return
        val dates = all().toMutableMap()
        for (id in ids) dates[id.upper] = ExerciseTimestamps(added = at)
        save(dates)
    }

    fun markEdited(id: UUID, at: Long = nowSeconds()) {
        val dates = all().toMutableMap()
        dates[id.upper] = (dates[id.upper] ?: ExerciseTimestamps()).copy(edited = at)
        save(dates)
    }

    fun restore(timestamps: ExerciseTimestamps?, id: UUID) {
        val dates = all().toMutableMap()
        if (dates[id.upper] == timestamps) return
        if (timestamps == null) dates.remove(id.upper) else dates[id.upper] = timestamps
        save(dates)
    }

    fun remove(id: UUID) {
        val dates = all().toMutableMap()
        if (dates.remove(id.upper) == null) return
        save(dates)
    }

    /** Merges restored dates: the earlier of two adds and the later of two edits. */
    fun merge(restored: Map<String, ExerciseTimestamps>) {
        if (restored.isEmpty()) return
        val dates = all().toMutableMap()
        for ((key, remote) in restored) {
            val normalised = key.uppercase()
            val local = dates[normalised] ?: ExerciseTimestamps()
            dates[normalised] = ExerciseTimestamps(
                added = listOfNotNull(local.added, remote.added).minOrNull(),
                edited = listOfNotNull(local.edited, remote.edited).maxOrNull(),
            )
        }
        save(dates)
    }

    private fun nowSeconds() = Math.round(System.currentTimeMillis() / 1000.0)

    private fun save(dates: Map<String, ExerciseTimestamps>) {
        Defaults.setElement(storageKey, AppJson.encodeToJsonElement(serializer, dates))
    }
}

// MARK: - Filters

/**
 * A filter the Exercises tab's list can be narrowed by. Within a group the picks are
 * OR'd, across groups AND'd; Public and Private exclude each other.
 */
enum class ExerciseFilter(val icon: String) {
    Bundled("shippingbox"),
    Community("person.3"),
    Own("person"),
    Public("globe"),
    Private("lock"),
    Favourite("star");

    val label: String
        get() = when (this) {
            Bundled -> L("Bundled Exercises")
            Community -> L("Community Exercises")
            Own -> L("Own Exercises")
            Public -> L("Public Exercises")
            Private -> L("Private Exercises")
            Favourite -> L("Favorites")
        }

    fun matches(exercise: Exercise, isBundled: Boolean, isFavourite: Boolean): Boolean = when (this) {
        Bundled -> isBundled
        Community -> !isBundled && exercise.downloadedFrom != null
        Own -> !isBundled && exercise.downloadedFrom == null
        Public -> exercise.visibility == ExerciseVisibility.Public
        Private -> exercise.visibility == ExerciseVisibility.Private
        Favourite -> isFavourite
    }

    companion object {
        val sourceCases = listOf(Bundled, Community, Own)
        val visibilityCases = listOf(Public, Private)
        val favouriteCases = listOf(Favourite)
    }
}

fun Set<ExerciseFilter>.matches(exercise: Exercise, isBundled: Boolean, isFavourite: Boolean): Boolean {
    for (group in listOf(ExerciseFilter.sourceCases, ExerciseFilter.visibilityCases, ExerciseFilter.favouriteCases)) {
        val picked = group.filter { it in this }
        if (picked.isNotEmpty() && picked.none { it.matches(exercise, isBundled, isFavourite) }) return false
    }
    return true
}

/** Where an exercise came from: every exercise is exactly one of these. */
enum class ExerciseOrigin(val raw: String, val icon: String) {
    Bundled("bundled", "shippingbox"),
    Downloaded("downloaded", "person.3"),
    Created("created", "person");

    val label: String
        get() = when (this) {
            Bundled -> L("Bundled Exercises")
            Downloaded -> L("Downloaded Exercises")
            Created -> L("My Created Exercises")
        }

    companion object {
        fun of(exercise: Exercise, isBundled: Boolean): ExerciseOrigin = when {
            isBundled -> Bundled
            exercise.downloadedFrom != null -> Downloaded
            else -> Created
        }

        fun from(raw: String): ExerciseOrigin? = entries.firstOrNull { it.raw == raw }
    }
}

// MARK: - Sorting

/** The order the Exercises tab lists the library in. */
enum class ExerciseSort(val raw: String, val icon: String) {
    Own("own", "line.3.horizontal"),
    Difficulty("difficulty", "chart.bar"),
    EasiestForMe("easiestForMe", "chart.line.uptrend.xyaxis"),
    /** Longest first, by the length an intro screen shows under the title. */
    Longest("longest", "timer"),
    Newest("newest", "clock"),
    RecentlyUpdated("recentlyUpdated", "arrow.triangle.2.circlepath"),
    Alphabetical("alphabetical", "textformat.abc");

    val label: String
        get() = when (this) {
            Own -> L("Own Sorting")
            Difficulty -> L("Difficulty")
            EasiestForMe -> L("Easiest for Me")
            Longest -> L("Longest")
            Newest -> L("Newest First")
            RecentlyUpdated -> L("Recently Updated")
            Alphabetical -> L("Alphabetical")
        }

    val isReversible: Boolean get() = this != Own
    val canIgnoreCategories: Boolean get() = this != Own

    /** `exercises` in this order, ties keeping the library's order. */
    /** `length` is the store's `shownLength`, asked only by "Longest", the one order that
     *  needs every exercise's pattern read. */
    fun ordered(exercises: List<Exercise>, reversed: Boolean, hardness: Map<UUID, Double>,
                length: (Exercise) -> Int?): List<Exercise> {
        val flipped = reversed && isReversible
        return when (this) {
            Own -> exercises
            Difficulty -> arranged(exercises, exercises.map { hardness[it.id] }, smallestFirst = !flipped)
            EasiestForMe -> arranged(exercises, exercises.map { recentAverageScore(it.id) }, smallestFirst = flipped)
            Longest -> arranged(exercises, exercises.map { length(it)?.toDouble() }, smallestFirst = flipped)
            Newest, RecentlyUpdated -> {
                val dates = ExerciseDates.all()
                val keys = exercises.map { exercise ->
                    val stamps = dates[exercise.id.upper]
                    val date = if (this == Newest) stamps?.added else stamps?.edited ?: stamps?.added
                    date?.toDouble() ?: Double.NEGATIVE_INFINITY
                }
                arranged(exercises, keys, smallestFirst = flipped)
            }
            Alphabetical -> arranged(exercises, alphabeticalRanks(exercises), smallestFirst = !flipped)
        }
    }

    companion object {
        const val storageKey = "exercisesSort"
        const val reversedKey = "exercisesSortReversed"
        const val ignoresCategoriesKey = "exercisesSortIgnoresCategories"
        const val recentScoreCount = 5

        fun from(raw: String?): ExerciseSort = entries.firstOrNull { it.raw == raw } ?: Own

        private fun arranged(exercises: List<Exercise>, keys: List<Double?>, smallestFirst: Boolean): List<Exercise> =
            exercises.indices.sortedWith { i, j ->
                val left = keys[i]
                val right = keys[j]
                when {
                    left != null && right != null && left != right ->
                        if (smallestFirst) left.compareTo(right) else right.compareTo(left)
                    left != null && right == null -> -1
                    left == null && right != null -> 1
                    else -> i.compareTo(j)
                }
            }.map { exercises[it] }

        private fun recentAverageScore(id: UUID): Double? {
            val recent = ScoreHistory.entries(id).sortedByDescending { it.date }.take(recentScoreCount)
            if (recent.isEmpty()) return null
            return recent.sumOf { it.score }.toDouble() / recent.size
        }

        private fun alphabeticalRanks(exercises: List<Exercise>): List<Double?> {
            val collator = Collator.getInstance(LanguageManager.language.locale).apply { strength = Collator.SECONDARY }
            val names = exercises.map { it.localizedName }
            val byName = names.indices.sortedWith { i, j ->
                val result = compareNumeric(collator, names[i], names[j])
                if (result != 0) result else i.compareTo(j)
            }
            val ranks = arrayOfNulls<Double>(names.size)
            var rank = 0.0
            for ((position, index) in byName.withIndex()) {
                if (position > 0 && compareNumeric(collator, names[byName[position - 1]], names[index]) != 0) rank += 1
                ranks[index] = rank
            }
            return ranks.toList()
        }

        /** Compares with digit runs as numbers, so "Scale 10" comes after "Scale 9". */
        private fun compareNumeric(collator: Collator, a: String, b: String): Int {
            val partsA = Regex("\\d+|\\D+").findAll(a).map { it.value }.toList()
            val partsB = Regex("\\d+|\\D+").findAll(b).map { it.value }.toList()
            for (k in 0 until minOf(partsA.size, partsB.size)) {
                val x = partsA[k]
                val y = partsB[k]
                val nx = x.toBigIntegerOrNull()
                val ny = y.toBigIntegerOrNull()
                val result = if (nx != null && ny != null) nx.compareTo(ny) else collator.compare(x, y)
                if (result != 0) return result
            }
            return partsA.size.compareTo(partsB.size)
        }
    }
}

/** How the Exercises tab shows the favourites, from Settings ▸ Exercises Tab. */
object FavouriteDisplay {
    const val marksKey = "exercisesMarkFavourites"
    const val onTopKey = "exercisesFavouritesOnTop"
    const val defaultMarks = true
    const val defaultOnTop = true

    val marks: Boolean get() = Defaults.bool(marksKey) ?: defaultMarks
    val onTop: Boolean get() = Defaults.bool(onTopKey) ?: defaultOnTop

    fun holdsOnTop(marks: Boolean, onTop: Boolean): Boolean = marks && onTop
}

/** The one-off hint the Exercises tab points at a category name, after five finished runs. */
object CategoryHint {
    const val runsBeforeShowing = 5
    private const val finishedRunsKey = "finishedExerciseRuns"
    private const val shownKey = "didShowCategoryHint"

    val text: String get() = L("Press and hold any category name to rearrange your categories, rename them, or add new ones.")

    fun recordFinishedExercise() {
        if (Defaults.bool(shownKey) == true) return
        Defaults.set(finishedRunsKey, (Defaults.int(finishedRunsKey) ?: 0) + 1)
    }

    val isDue: Boolean
        get() = Defaults.bool(shownKey) != true && (Defaults.int(finishedRunsKey) ?: 0) >= runsBeforeShowing

    fun markShown() = Defaults.set(shownKey, true)
}

/** Settings for the Home tab's "Recommended" category and its calendar. */
object RecommendedExercises {
    const val minutesKey = "recommendedPracticeMinutes"
    const val defaultMinutes = 10
    val minutesRange = 5..180
    const val minutesStep = 5
    /** The lengths the queue's own time button may ask for, in minutes: down to a single
     *  minute, up to the setting's longest. */
    val queueMinutesRange = 1..minutesRange.last

    val minutes: Int get() = Defaults.int(minutesKey) ?: defaultMinutes

    const val asListKey = "recommendationsAsList"
    const val defaultAsList = false
    const val limitScalesKey = "recommendationsLimitScales"
    const val defaultLimitScales = true
    const val scalesCategory = "Scales"
    const val autoWhitelistKey = "recommendationAutoWhitelist"

    var storedAutoWhitelist: Set<ExerciseOrigin>
        get() {
            val raw = Defaults.string(autoWhitelistKey) ?: return ExerciseOrigin.entries.toSet()
            return raw.split("\n").mapNotNull { ExerciseOrigin.from(it) }.toSet()
        }
        set(value) {
            Defaults.set(autoWhitelistKey, value.map { it.raw }.sorted().joinToString("\n"))
        }
}

/** A random number generator that replays the same draw from the same seed (SplitMix64). */
class SeededGenerator(seed: Long) {
    private var state = seed

    fun next(): Long {
        state += -0x61c8864680b583ebL // 0x9E3779B97F4A7C15
        var z = state
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L // 0xBF58476D1CE4E5B9
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L // 0x94D049BB133111EB
        return z xor (z ushr 31)
    }

    /** A double in 0 until `upper`, drawn the way Swift's `Double.random(in:using:)` does:
     *  the low 53 bits of the next value, scaled into the range. */
    fun nextDouble(upper: Double): Double {
        val unit = (next() and ((1L shl 53) - 1)).toDouble() * (1.0 / (1L shl 53))
        return upper * unit
    }
}


/** How hard the exercises the Home tab's "Recommended" category suggests may be: worked out
 *  from the singer's level, or a range they set themselves. */
sealed class RecommendationDifficulty {
    data object Auto : RecommendationDifficulty()
    data class Custom(val lowest: Int, val highest: Int) : RecommendationDifficulty()

    /** The range of difficulties allowed, on the 0–100 scale. */
    fun bounds(skill: Double): ClosedFloatingPointRange<Double> {
        val top = scale.last.toDouble()
        return when (this) {
            is Auto -> {
                // A level is always on the scale, so Auto's range always holds it.
                val level = if (skill.isFinite()) skill.coerceIn(0.0, top) else 0.0
                0.0..kotlin.math.min(level + autoHeadroom, top)
            }
            is Custom -> lowest.toDouble()..highest.toDouble()
        }
    }

    /** What the draw is pitched at: the singer's level, unless the range leaves it outside. */
    fun centre(skill: Double): Double {
        val level = if (skill.isFinite()) skill else 0.0
        val b = bounds(skill)
        return level.coerceIn(b.start, b.endInclusive)
    }

    /** Whether an exercise of `hardness` may be suggested; one with no difficulty yet always may. */
    fun allows(hardness: Double?, skill: Double): Boolean {
        if (hardness == null) return true
        return hardness in bounds(skill)
    }

    companion object {
        const val autoKey = "recommendationDifficultyAuto"
        const val defaultAuto = true
        const val lowestKey = "recommendationDifficultyLowest"
        const val highestKey = "recommendationDifficultyHighest"
        const val pointsPerStar = 20.0
        /** How far above the singer's level Auto reaches: a star and a half. */
        const val autoHeadroom = 1.5 * pointsPerStar
        const val step = 10
        val scale = 0..100

        val current: RecommendationDifficulty
            get() = resolved(Defaults.bool(autoKey) ?: defaultAuto, Defaults.int(lowestKey), Defaults.int(highestKey))

        fun resolved(auto: Boolean, lowest: Int?, highest: Int?): RecommendationDifficulty {
            if (auto) return Auto
            val (low, high) = sanitized((lowest ?: scale.first).toDouble(), (highest ?: scale.last).toDouble())
            return Custom(low, high)
        }

        /** Both ends snapped to the step, on the scale, and at least a step apart. */
        fun sanitized(lowest: Double, highest: Double): Pair<Int, Int> {
            fun snapped(value: Double): Int {
                if (!value.isFinite()) return scale.first
                val steps = Math.rint(value / step)
                return (steps.toInt() * step).coerceIn(scale.first, scale.last)
            }
            val low = kotlin.math.min(snapped(lowest), scale.last - step)
            return low to kotlin.math.max(snapped(highest), low + step)
        }

        /** The range a custom setting starts from: Auto's own, snapped. */
        fun startingCustom(skill: Double): Pair<Int, Int> {
            val b = Auto.bounds(skill)
            return sanitized(b.start, b.endInclusive)
        }
    }
}
