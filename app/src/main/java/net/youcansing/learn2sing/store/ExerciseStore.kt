package net.youcansing.learn2sing.store

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import net.youcansing.learn2sing.core.AppJson
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.PrettyJson
import net.youcansing.learn2sing.core.parseUUID
import net.youcansing.learn2sing.core.upper
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.ExerciseBundle
import net.youcansing.learn2sing.model.ExerciseDates
import net.youcansing.learn2sing.model.ExerciseOrigin
import net.youcansing.learn2sing.model.ExerciseVisibility
import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.MIDIText
import net.youcansing.learn2sing.model.RecommendedExercises
import net.youcansing.learn2sing.model.Routine
import net.youcansing.learn2sing.model.SeededGenerator
import net.youcansing.learn2sing.model.clearsMinimumPublicDuration
import net.youcansing.learn2sing.model.contentDuration
import net.youcansing.learn2sing.model.decodeNotes
import net.youcansing.learn2sing.model.decodeTexts
import net.youcansing.learn2sing.model.isSamePublicName
import net.youcansing.learn2sing.model.runDuration
import net.youcansing.learn2sing.progress.ScoreHistory
import net.youcansing.learn2sing.progress.SkillLevel
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

/** The public exercises a backup import made private, by the rule they break. */
data class BackupImportDemotions(
    val tooShort: MutableList<String> = mutableListOf(),
    val nameTaken: MutableList<String> = mutableListOf(),
) {
    val count: Int get() = tooShort.size + nameTaken.size
}

/**
 * Single source of truth for the user's exercises and their patterns — the iOS
 * ExerciseStore, backed by the same keys (`exercises`, `midi_<uuid>`, …) in the app's
 * key-value store. Every list is Compose state, so the screens follow every change.
 */
object ExerciseStore {
    const val noCategoryName = "No Category"

    var exercises by mutableStateOf<List<Exercise>>(emptyList())
        private set
    var categories by mutableStateOf<List<String>>(emptyList())
        private set
    var recentlyPlayed by mutableStateOf<List<UUID>>(emptyList())
        private set
    var playHistory by mutableStateOf<List<UUID>>(emptyList())
        private set
    var routines by mutableStateOf<List<Routine>>(emptyList())
        private set
    var favourites by mutableStateOf<List<UUID>>(emptyList())
        private set
    var recommendationWhitelist by mutableStateOf<Set<UUID>>(emptySet())
        private set
    var autoWhitelistOrigins by mutableStateOf<Set<ExerciseOrigin>>(emptySet())
        private set
    /** Bumped whenever a pattern changes, so screens drawing patterns redraw. */
    var patternRevision by mutableStateOf(0)
        private set

    private var whitelistOverrides: Map<UUID, Boolean> = emptyMap()

    private const val storeKey = "exercises"
    private const val categoriesKey = "categories"
    private const val recentlyPlayedKey = "recentlyPlayed"
    private const val playHistoryKey = "playHistory"
    private const val routinesKey = "routines"
    private const val favouritesKey = "favourites"
    private const val whitelistOverridesKey = "recommendationWhitelistOverrides"
    private const val bundledImportedKey = "didImportBundledExercises"
    private const val offeredBundledKey = "offeredBundledExerciseIDs"
    private const val playHistorySeededKey = "didSeedPlayHistory"
    const val playHistoryLength = 250
    private const val recentPlayHalfLife = 40.0
    private const val recentPlayCost = 5.0

    /** Called after every change to the library or its lists — what the server syncs
     *  listen to, as they listen to the iOS store's `objectWillChange`. */
    private val changeListeners = mutableListOf<() -> Unit>()
    fun addChangeListener(listener: () -> Unit) { changeListeners += listener }
    private fun changed() { changeListeners.forEach { it() } }

    private val patternCache = ConcurrentHashMap<String, List<MIDINote>>()
    private val textCache = ConcurrentHashMap<String, List<MIDIText>>()

    // MARK: - Bundled exercises

    var bundledBundle: ExerciseBundle? = null
        private set
    var bundledExerciseIDs: Set<UUID> = emptySet()
        private set

    fun init(context: Context) {
        bundledBundle = runCatching {
            val text = context.assets.open("bundled/BundledExercises.json").bufferedReader().use { it.readText() }
            AppJson.decodeFromString(ExerciseBundle.serializer(), text)
        }.getOrNull()
        bundledExerciseIDs = bundledBundle?.exercises?.map { it.id }?.toSet() ?: emptySet()
        Defaults.addGlobalListener { key ->
            if (key.startsWith("midi_") || key.startsWith("miditext_")) {
                patternCache.remove(key)
                textCache.remove(key)
                patternRevision += 1
            }
        }

        autoWhitelistOrigins = RecommendedExercises.storedAutoWhitelist
        load()
        loadCategories()
        recentlyPlayed = loadIDs(recentlyPlayedKey)
        playHistory = loadIDs(playHistoryKey)
        loadRoutines()
        favourites = loadIDs(favouritesKey)
        loadWhitelistOverrides()
        importBundledIfNeeded()
        importNewBundledIfNeeded()
        adoptNoCategory()
        enforceBundledPrivacy()
        seedPlayHistoryIfNeeded()
        refreshRecommendationWhitelist()
    }

    fun isBundled(id: UUID): Boolean = id in bundledExerciseIDs

    private fun enforceBundledPrivacy() {
        var changed = false
        exercises = exercises.map {
            if (it.visibility == ExerciseVisibility.Public && it.id in bundledExerciseIDs) {
                changed = true
                it.copy(visibility = ExerciseVisibility.Private, uploaderName = "")
            } else it
        }
        if (changed) save()
    }

    private fun adoptNoCategory() {
        if (noCategoryName !in categories) {
            categories = categories + noCategoryName
            saveCategories()
        }
        if (exercises.any { it.category.isEmpty() }) {
            exercises = exercises.map { if (it.category.isEmpty()) it.copy(category = noCategoryName) else it }
            save()
        }
    }

    private fun importBundledIfNeeded() {
        if (Defaults.bool(bundledImportedKey) == true) return
        val bundle = bundledBundle ?: return
        importBundle(bundle)
        Defaults.set(bundledImportedKey, true)
        recordOfferedBundled(bundledExerciseIDs)
    }

    private fun importNewBundledIfNeeded() {
        val bundle = bundledBundle ?: return
        val offered = offeredBundledIDs()
        val new = bundle.exercises.filter { it.id !in offered }
        if (new.isEmpty()) return
        val inLibrary = exercises.map { it.id }.toSet()
        val missing = new.filter { it.id !in inLibrary }
        if (missing.isNotEmpty()) importBundle(ExerciseBundle(missing, null, bundle.midi, bundle.texts))
        recordOfferedBundled(new.map { it.id }.toSet())
    }

    private fun offeredBundledIDs(): Set<UUID> {
        val stored = Defaults.stringList(offeredBundledKey)
            ?: return if (Defaults.bool(bundledImportedKey) == true) bundledBeforeOffersWereRecorded else emptySet()
        return stored.mapNotNull { parseUUID(it) }.toSet()
    }

    private fun recordOfferedBundled(ids: Set<UUID>) {
        val offered = offeredBundledIDs() + ids
        Defaults.setStringList(offeredBundledKey, offered.map { it.upper }.sorted())
    }

    private val bundledBeforeOffersWereRecorded: Set<UUID> = listOf(
        "52F6A03F-8B99-4601-820D-E9E8657D8ED3", "A82EC056-B23E-46F6-97EA-A0E960C69C1B",
        "4BFA2CC6-4A87-4C2B-B0D0-688042C23525", "508A4B56-826C-4C7F-8A8A-EC4ADEF48F62",
        "06E2B2D0-7B6B-45C6-98FD-154B166C4B02", "0ECAE354-AEDE-40A4-98EF-7AADECCDC3E4",
        "AB235E23-8BCD-4D78-9468-40F0B6060DAE", "E5B18A98-4953-4DDC-A4A3-F5EE88B58D9F",
        "A9BB1A5C-23D2-40D2-A127-E7797C251BA0", "5C40BDD7-969C-43EA-BC16-E49E7CE3DFE5",
        "636D3030-BD0E-4B90-995E-49D298E897A4", "6B06AD2B-680C-44BD-9372-0E305762F706",
        "996B5E81-F3D8-4448-B26D-D2D94C780240", "14CE8327-CD4C-42F8-8C74-28204356D47B",
        "15863544-5AF3-4E04-BB4C-ACBD986A7CC6", "64B6BD4E-255C-400D-B754-5C81B098F749",
        "A3F82060-9713-424E-8B2A-C8A285E9B9FE", "24C5B25B-D49A-4A0D-9E7C-9E0F72AA8E86",
        "7A76BACA-20D0-4665-B8B8-CA9721C0CF1B",
    ).mapNotNull { parseUUID(it) }.toSet()

    // MARK: - Persistence

    private fun load() {
        val element = Defaults.element(storeKey) as? JsonArray ?: return
        exercises = element.mapNotNull { runCatching { Exercise.fromJson(it.jsonObject) }.getOrNull() }
    }

    fun save() {
        Defaults.setElement(storeKey, JsonArray(exercises.map { it.toJson() }))
        refreshRecommendationWhitelist()
        changed()
    }

    private fun loadCategories() {
        categories = Defaults.stringList(categoriesKey) ?: emptyList()
    }

    private fun saveCategories() {
        Defaults.setStringList(categoriesKey, categories)
        changed()
    }

    private fun loadIDs(key: String): List<UUID> = Defaults.stringList(key)?.mapNotNull { parseUUID(it) } ?: emptyList()

    private fun saveIDs(key: String, ids: List<UUID>) {
        Defaults.setStringList(key, ids.map { it.upper })
    }

    // MARK: - Categories

    fun addCategory(name: String) {
        if (name.isEmpty() || name in categories) return
        categories = categories + name
        saveCategories()
    }

    fun moveCategory(from: Int, to: Int) {
        val list = categories.toMutableList()
        if (from !in list.indices) return
        val item = list.removeAt(from)
        list.add(to.coerceIn(0, list.size), item)
        categories = list
        saveCategories()
    }

    fun renameCategory(name: String, newName: String): Boolean {
        if (name == noCategoryName || newName.isEmpty() || newName == name || newName in categories) return false
        val idx = categories.indexOf(name)
        if (idx < 0) return false
        categories = categories.toMutableList().also { it[idx] = newName }
        saveCategories()
        if (exercises.any { it.category == name }) {
            exercises = exercises.map { if (it.category == name) it.copy(category = newName) else it }
            save()
        }
        return true
    }

    /** Moves a dragged exercise into `category`, just before `targetID` (or at the end). */
    fun moveExercise(id: UUID, category: String, before: UUID?, favouritesFirst: Boolean) {
        if (id == before) return
        val list = exercises.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        if (from < 0) return
        val moved = list.removeAt(from).copy(category = category)
        val isFavourite = id in favourites
        val to = before?.let { target -> list.indexOfFirst { it.id == target } } ?: -1
        if (before != null && to >= 0) {
            val sameGroup = !favouritesFirst || (before in favourites) == isFavourite
            val at = if (sameGroup) to else groupEdge(list, category, isFavourite) ?: to
            list.add(at, moved)
        } else {
            val lastInCategory = list.indexOfLast { it.category == category }
            if (lastInCategory >= 0) list.add(lastInCategory + 1, moved) else list.add(moved)
        }
        exercises = list
        save()
    }

    private fun groupEdge(list: List<Exercise>, category: String, favourite: Boolean): Int? {
        if (favourite) {
            val last = list.indexOfLast { it.category == category && it.id in favourites }
            return if (last >= 0) last + 1 else null
        }
        val first = list.indexOfFirst { it.category == category && it.id !in favourites }
        return if (first >= 0) first else null
    }

    fun deleteCategory(name: String) {
        if (name == noCategoryName) return
        categories = categories.filter { it != name }
        saveCategories()
        if (exercises.any { it.category == name }) {
            exercises = exercises.map { if (it.category == name) it.copy(category = noCategoryName) else it }
            save()
        }
    }

    // MARK: - Recently played & play history

    fun markPlayed(id: UUID) {
        recentlyPlayed = (listOf(id) + recentlyPlayed.filter { it != id }).take(20)
        saveIDs(recentlyPlayedKey, recentlyPlayed)
        addToPlayHistory(listOf(id))
        changed()
    }

    fun markPassedOver(ids: List<UUID>) = addToPlayHistory(ids)

    private fun addToPlayHistory(ids: List<UUID>) {
        if (ids.isEmpty()) return
        playHistory = (ids.reversed() + playHistory).take(playHistoryLength)
        saveIDs(playHistoryKey, playHistory)
    }

    private fun seedPlayHistoryIfNeeded() {
        if (Defaults.bool(playHistorySeededKey) == true) return
        Defaults.set(playHistorySeededKey, true)
        if (playHistory.isNotEmpty() || recentlyPlayed.isEmpty()) return
        val runs = exercises.flatMap { exercise -> ScoreHistory.entries(exercise.id).map { exercise.id to it.date } }
        playHistory = runs.sortedByDescending { it.second }.take(playHistoryLength).map { it.first }
        saveIDs(playHistoryKey, playHistory)
    }

    // MARK: - Recommendations

    /** The exercises "Recommended" suggests, easiest first, adding up to at least
     *  `minutes` of practice (see the iOS notes on how the draw is weighted). */
    fun recommendedExercises(minutes: Int, skill: Double, hardness: Map<UUID, Double>,
                             limitScales: Boolean): List<Exercise> {
        val target = minutes * 60.0
        if (target <= 0) return emptyList()
        val pool = exercises.filter { it.id in recommendationWhitelist }
        if (pool.isEmpty()) return emptyList()

        val pressure = recentPlayPressure()
        val leastSung = pool.minOfOrNull { pressure[it.id] ?: 0.0 } ?: 0.0
        val weights = DoubleArray(pool.size) { i ->
            val exercise = pool[i]
            val recency = exp(-recentPlayCost * ((pressure[exercise.id] ?: 0.0) - leastSung))
            max(recency * difficultyWeight(hardness[exercise.id], skill), 1e-9)
        }
        val generator = SeededGenerator(recommendationSeed(pool, minutes, skill))
        val batch = ArrayList<Exercise>()
        var length = 0.0
        var drawn = 0
        var scales = 0
        val heldScales = ArrayList<Exercise>()
        fun isScale(e: Exercise) = limitScales && e.category == RecommendedExercises.scalesCategory
        fun hasRoomForScale() = (scales + 1) * 3 <= batch.size + 1

        while (length < target) {
            val next: Exercise
            if (heldScales.isNotEmpty() && (hasRoomForScale() || drawn == pool.size)) {
                next = heldScales.removeAt(0)
            } else if (drawn < pool.size) {
                val total = weights.sum()
                var draw = generator.nextDouble(total)
                var chosen = weights.indexOfLast { it > 0 }.let { if (it < 0) weights.size - 1 else it }
                for (index in weights.indices) {
                    draw -= weights[index]
                    if (draw < 0) { chosen = index; break }
                }
                weights[chosen] = 0.0
                drawn += 1
                if (isScale(pool[chosen]) && !hasRoomForScale()) {
                    heldScales += pool[chosen]
                    continue
                }
                next = pool[chosen]
            } else break
            batch += next
            if (isScale(next)) scales += 1
            length += runDuration(next)
        }
        return batch.withIndex().sortedWith { l, r ->
            val left = hardness[l.value.id] ?: skill
            val right = hardness[r.value.id] ?: skill
            if (left == right) l.index.compareTo(r.index) else left.compareTo(right)
        }.map { it.value }
    }

    fun runDuration(exercise: Exercise): Double = exercise.runDuration(notes(exercise.id))

    private fun recentPlayPressure(): Map<UUID, Double> {
        val pressure = HashMap<UUID, Double>()
        for ((place, id) in playHistory.withIndex()) {
            pressure[id] = (pressure[id] ?: 0.0) + 0.5.pow(place / recentPlayHalfLife)
        }
        return pressure
    }

    private fun difficultyWeight(hardness: Double?, skill: Double): Double {
        if (hardness == null) return exp(-0.5)
        val distance = (hardness - skill) / SkillLevel.spread
        return exp(-distance * distance / 2)
    }

    private fun recommendationSeed(pool: List<Exercise>, minutes: Int, skill: Double): Long {
        var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
        fun mix(value: Long) {
            hash = (hash xor value) * 0x100000001b3L
        }
        fun mixID(id: UUID) {
            val bytes = ByteBuffer.allocate(16).putLong(id.mostSignificantBits).putLong(id.leastSignificantBits).array()
            for (b in bytes) mix((b.toInt() and 0xFF).toLong())
        }
        for (exercise in pool) mixID(exercise.id)
        for (id in playHistory) mixID(id)
        mix(minutes.toLong())
        mix((skill * 10).roundToLong())
        return hash
    }

    // MARK: - Routines

    private fun loadRoutines() {
        val element = Defaults.element(routinesKey) ?: return
        routines = runCatching { AppJson.decodeFromJsonElement(ListSerializer(Routine.serializer()), element) }
            .getOrDefault(emptyList())
    }

    private fun saveRoutines() {
        Defaults.setElement(routinesKey, AppJson.encodeToJsonElement(ListSerializer(Routine.serializer()), routines))
        changed()
    }

    fun addRoutine(name: String): Routine? {
        if (name.isEmpty()) return null
        val routine = Routine(name = name)
        routines = routines + routine
        saveRoutines()
        return routine
    }

    fun discardRoutineIfUntouched(created: Routine) {
        if (routines.firstOrNull { it.id == created.id } != created) return
        deleteRoutine(created.id)
    }

    fun deleteRoutine(id: UUID) {
        routines = routines.filter { it.id != id }
        saveRoutines()
    }

    fun renameRoutine(id: UUID, newName: String) {
        if (newName.isEmpty()) return
        val idx = routines.indexOfFirst { it.id == id }
        if (idx < 0 || routines[idx].name == newName) return
        routines = routines.toMutableList().also { it[idx] = it[idx].copy(name = newName) }
        saveRoutines()
    }

    fun setRoutineDetails(id: UUID, newDetails: String) {
        val idx = routines.indexOfFirst { it.id == id }
        if (idx < 0 || routines[idx].details == newDetails) return
        routines = routines.toMutableList().also { it[idx] = it[idx].copy(details = newDetails) }
        saveRoutines()
    }

    fun moveRoutineExercises(id: UUID, from: Int, to: Int) {
        val idx = routines.indexOfFirst { it.id == id }
        if (idx < 0) return
        val ids = routines[idx].exerciseIDs.toMutableList()
        if (from !in ids.indices) return
        val item = ids.removeAt(from)
        ids.add(to.coerceIn(0, ids.size), item)
        routines = routines.toMutableList().also { it[idx] = it[idx].copy(exerciseIDs = ids) }
        saveRoutines()
    }

    fun moveRoutine(id: UUID, before: UUID?) {
        if (id == before) return
        val list = routines.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        if (from < 0) return
        val moved = list.removeAt(from)
        val to = before?.let { target -> list.indexOfFirst { it.id == target } } ?: -1
        if (to >= 0) list.add(to, moved) else list.add(moved)
        routines = list
        saveRoutines()
    }

    fun toggleExercise(exerciseID: UUID, routineID: UUID) {
        val idx = routines.indexOfFirst { it.id == routineID }
        if (idx < 0) return
        val ids = routines[idx].exerciseIDs
        val updated = if (exerciseID in ids) ids.filter { it != exerciseID } else ids + exerciseID
        routines = routines.toMutableList().also { it[idx] = it[idx].copy(exerciseIDs = updated) }
        saveRoutines()
    }

    fun removeExercise(exerciseID: UUID, routineID: UUID) {
        val idx = routines.indexOfFirst { it.id == routineID }
        if (idx < 0) return
        routines = routines.toMutableList().also {
            it[idx] = it[idx].copy(exerciseIDs = it[idx].exerciseIDs.filter { e -> e != exerciseID })
        }
        saveRoutines()
    }

    fun mergeRoutines(restored: List<Routine>) {
        val known = routines.map { it.id }.toSet()
        val missing = restored.filter { it.id !in known }
        if (missing.isEmpty()) return
        routines = routines + missing
        saveRoutines()
    }

    // MARK: - Favourites

    private fun saveFavourites() {
        saveIDs(favouritesKey, favourites)
        changed()
    }

    fun moveFavourite(id: UUID, before: UUID?) {
        if (id == before || id !in favourites) return
        val list = favourites.toMutableList()
        list.remove(id)
        val to = before?.let { list.indexOf(it) } ?: -1
        if (to >= 0) list.add(to, id) else list.add(id)
        favourites = list
        saveFavourites()
    }

    fun toggleFavourite(exerciseID: UUID) {
        favourites = if (exerciseID in favourites) favourites.filter { it != exerciseID } else favourites + exerciseID
        saveFavourites()
    }

    fun mergeFavourites(restored: List<UUID>) {
        val missing = restored.filter { it !in favourites }
        if (missing.isEmpty()) return
        favourites = favourites + missing
        saveFavourites()
    }

    // MARK: - Recommendation whitelist

    private fun isAutomaticallyWhitelisted(exercise: Exercise): Boolean =
        ExerciseOrigin.of(exercise, isBundled(exercise.id)) in autoWhitelistOrigins

    private fun refreshRecommendationWhitelist() {
        val updated = exercises.filter { whitelistOverrides[it.id] ?: isAutomaticallyWhitelisted(it) }.map { it.id }.toSet()
        if (updated != recommendationWhitelist) recommendationWhitelist = updated
    }

    private fun loadWhitelistOverrides() {
        val obj = Defaults.element(whitelistOverridesKey) as? JsonObject ?: return
        whitelistOverrides = obj.mapNotNull { (key, value) ->
            val id = parseUUID(key) ?: return@mapNotNull null
            val flag = (value as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: return@mapNotNull null
            id to flag
        }.toMap()
    }

    private fun saveWhitelistOverrides() {
        Defaults.setElement(whitelistOverridesKey,
            JsonObject(whitelistOverrides.entries.associate { it.key.upper to JsonPrimitive(it.value) }))
    }

    fun updateAutoWhitelistOrigins(origins: Set<ExerciseOrigin>) {
        if (origins == autoWhitelistOrigins) return
        autoWhitelistOrigins = origins
        RecommendedExercises.storedAutoWhitelist = origins
        refreshRecommendationWhitelist()
        changed()
    }

    fun resetRecommendationWhitelist() {
        Defaults.remove(RecommendedExercises.autoWhitelistKey)
        autoWhitelistOrigins = RecommendedExercises.storedAutoWhitelist
        whitelistOverrides = emptyMap()
        saveWhitelistOverrides()
        refreshRecommendationWhitelist()
        changed()
    }

    fun restoreRecommendationWhitelist(restored: Set<UUID>) {
        val overrides = HashMap<UUID, Boolean>()
        for (exercise in exercises) {
            val whitelisted = exercise.id in restored
            if (whitelisted != isAutomaticallyWhitelisted(exercise)) overrides[exercise.id] = whitelisted
        }
        if (overrides == whitelistOverrides) return
        whitelistOverrides = overrides
        saveWhitelistOverrides()
        refreshRecommendationWhitelist()
        changed()
    }

    fun toggleWhitelisted(exerciseID: UUID) {
        val exercise = exercises.firstOrNull { it.id == exerciseID } ?: return
        val whitelisted = exerciseID !in recommendationWhitelist
        whitelistOverrides = if (whitelisted == isAutomaticallyWhitelisted(exercise)) {
            whitelistOverrides - exerciseID
        } else {
            whitelistOverrides + (exerciseID to whitelisted)
        }
        saveWhitelistOverrides()
        refreshRecommendationWhitelist()
        changed()
    }

    // MARK: - Exercise mutation

    fun exercise(id: UUID): Exercise? = exercises.firstOrNull { it.id == id }

    fun add(name: String): Exercise {
        val exercise = Exercise(name = name, category = noCategoryName)
        exercises = exercises + exercise
        ExerciseDates.markAdded(listOf(exercise.id))
        save()
        return exercise
    }

    /** Copies a community exercise into the library under a fresh id. */
    fun downloadCopy(source: Exercise): Exercise {
        val copy = source.copy(
            id = UUID.randomUUID(),
            visibility = ExerciseVisibility.Private,
            downloadedFrom = source.uploaderName,
            uploaderName = "",
            category = noCategoryName,
        )
        exercises = exercises + copy
        setNotes(notes(source.id), copy.id)
        setTexts(texts(source.id), copy.id)
        ExerciseDates.markAdded(listOf(copy.id))
        save()
        return copy
    }

    fun discardIfUntouched(created: Exercise) {
        val current = exercise(created.id) ?: return
        if (current != created || notes(created.id).isNotEmpty() || texts(created.id).isNotEmpty()) return
        delete(created.id)
    }

    fun delete(id: UUID) {
        exercises = exercises.filter { it.id != id }
        Defaults.remove(midiKey(id))
        Defaults.remove(midiTextKey(id))
        ScoreHistory.delete(id)
        ExerciseDates.remove(id)
        if (id in recentlyPlayed) {
            recentlyPlayed = recentlyPlayed.filter { it != id }
            saveIDs(recentlyPlayedKey, recentlyPlayed)
        }
        if (id in playHistory) {
            playHistory = playHistory.filter { it != id }
            saveIDs(playHistoryKey, playHistory)
        }
        if (routines.any { id in it.exerciseIDs }) {
            routines = routines.map { it.copy(exerciseIDs = it.exerciseIDs.filter { e -> e != id }) }
            saveRoutines()
        }
        if (id in favourites) {
            favourites = favourites.filter { it != id }
            saveFavourites()
        }
        if (whitelistOverrides.containsKey(id)) {
            whitelistOverrides = whitelistOverrides - id
            saveWhitelistOverrides()
        }
        save()
    }

    /** Writes an edited exercise back by id; only a real change stamps it as edited. */
    fun update(newValue: Exercise) {
        val idx = exercises.indexOfFirst { it.id == newValue.id }
        if (idx < 0) return
        if (exercises[idx] != newValue) ExerciseDates.markEdited(newValue.id)
        exercises = exercises.toMutableList().also { it[idx] = newValue }
        save()
    }

    // MARK: - Reset

    val ownExerciseIDs: List<UUID>
        get() = exercises.filter { !isBundled(it.id) && it.downloadedFrom == null }.map { it.id }

    val downloadedExerciseIDs: List<UUID>
        get() = exercises.filter { !isBundled(it.id) && it.downloadedFrom != null }.map { it.id }

    fun deleteOwnExercises() = ownExerciseIDs.forEach { delete(it) }
    fun deleteDownloadedExercises() = downloadedExerciseIDs.forEach { delete(it) }

    fun bundledOriginal(id: UUID): Exercise? = bundledBundle?.exercises?.firstOrNull { it.id == id }
    fun bundledNotes(id: UUID): List<MIDINote> = bundledBundle?.notes(id) ?: emptyList()
    fun bundledTexts(id: UUID): List<MIDIText> = bundledBundle?.labels(id) ?: emptyList()

    fun isBundledChanged(id: UUID): Boolean {
        val original = bundledOriginal(id) ?: return false
        val current = exercise(id) ?: return true
        return current != original || !sameNotes(notes(id), bundledNotes(id)) || !sameTexts(texts(id), bundledTexts(id))
    }

    private fun sameNotes(a: List<MIDINote>, b: List<MIDINote>) = a.size == b.size && a.zip(b).all { (x, y) ->
        x.id == y.id && x.pitch == y.pitch && x.beat == y.beat && x.length == y.length
    }

    private fun sameTexts(a: List<MIDIText>, b: List<MIDIText>) = a.size == b.size && a.zip(b).all { (x, y) ->
        x.id == y.id && x.text == y.text && x.pitch == y.pitch && x.beat == y.beat
    }

    val changedBundledIDs: List<UUID>
        get() = (bundledBundle?.exercises?.map { it.id } ?: emptyList()).filter { isBundledChanged(it) }

    fun revertBundled(id: UUID) {
        val original = bundledOriginal(id) ?: return
        val wasChanged = isBundledChanged(id)
        val idx = exercises.indexOfFirst { it.id == id }
        if (idx >= 0) {
            exercises = exercises.toMutableList().also { it[idx] = original }
            if (wasChanged) ExerciseDates.markEdited(id)
        } else {
            exercises = exercises + original
            ExerciseDates.markAdded(listOf(id))
        }
        setNotes(bundledNotes(id), id)
        setTexts(bundledTexts(id), id)
        addCategory(original.category)
        save()
    }

    fun revertAllBundled() = (bundledBundle?.exercises?.map { it.id } ?: emptyList()).forEach { revertBundled(it) }

    fun clearFavourites() {
        if (favourites.isEmpty()) return
        favourites = emptyList()
        saveFavourites()
    }

    fun clearRoutines() {
        if (routines.isEmpty()) return
        routines = emptyList()
        saveRoutines()
    }

    fun clearPlayHistory() {
        recentlyPlayed = emptyList()
        saveIDs(recentlyPlayedKey, recentlyPlayed)
        playHistory = emptyList()
        saveIDs(playHistoryKey, playHistory)
        changed()
    }

    // MARK: - Pattern access

    fun midiKey(id: UUID) = "midi_${id.upper}"
    fun midiTextKey(id: UUID) = "miditext_${id.upper}"

    fun notes(id: UUID): List<MIDINote> {
        val key = midiKey(id)
        patternCache[key]?.let { return it }
        val decoded = decodeNotes(Defaults.element(key))
        patternCache[key] = decoded
        return decoded
    }

    fun texts(id: UUID): List<MIDIText> {
        val key = midiTextKey(id)
        textCache[key]?.let { return it }
        val decoded = decodeTexts(Defaults.element(key))
        textCache[key] = decoded
        return decoded
    }

    fun setNotes(notes: List<MIDINote>, id: UUID) {
        Defaults.setElement(midiKey(id), JsonArray(notes.map { it.toJson() }))
    }

    fun setTexts(texts: List<MIDIText>, id: UUID) {
        Defaults.setElement(midiTextKey(id), JsonArray(texts.map { it.toJson() }))
    }

    fun restorePattern(notes: List<MIDINote>, texts: List<MIDIText>, id: UUID) {
        setNotes(notes, id)
        setTexts(texts, id)
    }

    // MARK: - Export / Import

    /** The exercises in list order (grouped by category, in the user's order, then the
     *  uncategorized) and the categories that export carries. */
    fun orderedLibrary(ids: Set<UUID>? = null): Pair<List<Exercise>, List<String>> {
        val byCategory = exercises.groupBy { it.category }
        val ordered = categories.flatMap { byCategory[it] ?: emptyList() }.toMutableList()
        val known = categories.toSet()
        ordered += exercises.filter { it.category !in known }
        val result = if (ids != null) ordered.filter { it.id in ids } else ordered
        return result to exportedCategories(result)
    }

    private fun exportedCategories(exported: List<Exercise>): List<String> {
        val occupied = exercises.map { it.category }.toSet()
        val exportedFrom = exported.map { it.category }.toSet()
        return categories.filter { it !in occupied || it in exportedFrom }
    }

    fun exportBundle(ids: Set<UUID>? = null): ExerciseBundle {
        val (library, cats) = orderedLibrary(ids)
        val midi = LinkedHashMap<String, List<MIDINote>>()
        val texts = LinkedHashMap<String, List<MIDIText>>()
        for (exercise in library) {
            midi[exercise.id.upper] = notes(exercise.id)
            val t = texts(exercise.id)
            if (t.isNotEmpty()) texts[exercise.id.upper] = t
        }
        return ExerciseBundle(library, cats, midi, texts.ifEmpty { null })
    }

    fun exportData(ids: Set<UUID>? = null): String =
        PrettyJson.encodeToString(ExerciseBundle.serializer(), exportBundle(ids))

    /** Imports a backup file's exercises; the file has no say in what is shared. */
    fun importBackup(source: ExerciseBundle): BackupImportDemotions {
        val demotions = BackupImportDemotions()
        val importedIDs = source.exercises.map { it.id }.toSet()
        val heldNames = exercises.filter { it.visibility == ExerciseVisibility.Public && it.id !in importedIDs }
            .map { it.name }.toMutableList()
        val renamed = ArrayList<Int>()
        val list = source.exercises.toMutableList()
        for (i in list.indices) {
            val id = list[i].id
            val existing = exercise(id)
            if (existing == null) {
                list[i] = list[i].copy(visibility = ExerciseVisibility.Private, uploaderName = "")
                continue
            }
            list[i] = list[i].copy(visibility = existing.visibility, uploaderName = existing.uploaderName)
            if (existing.visibility != ExerciseVisibility.Public) continue
            val pattern = source.notes(id) ?: notes(id)
            if (clearsMinimumPublicDuration(existing.contentDuration(notes(id))) &&
                !clearsMinimumPublicDuration(list[i].contentDuration(pattern))) {
                list[i] = list[i].copy(visibility = ExerciseVisibility.Private)
                demotions.tooShort += list[i].name
            } else if (isSamePublicName(existing.name, list[i].name)) {
                heldNames += existing.name
            } else {
                renamed += i
            }
        }
        for (i in renamed) {
            val name = list[i].name
            if (heldNames.any { isSamePublicName(it, name) }) {
                list[i] = list[i].copy(visibility = ExerciseVisibility.Private)
                demotions.nameTaken += name
            } else heldNames += name
        }
        importBundle(source.copy(exercises = list))
        return demotions
    }

    /** Merges `bundle` into the library by id, restoring patterns too. */
    fun importBundle(bundle: ExerciseBundle, recordsDates: Boolean = true) {
        val added = ArrayList<UUID>()
        val list = exercises.toMutableList()
        for (incoming in bundle.exercises) {
            val exercise = if (incoming.category.isEmpty()) incoming.copy(category = noCategoryName) else incoming
            val pattern = bundle.notes(exercise.id)
            val labels = bundle.labels(exercise.id)
            if (recordsDates) {
                val existing = list.firstOrNull { it.id == exercise.id }
                if (existing != null) {
                    if (isChanged(existing, exercise, pattern, labels)) ExerciseDates.markEdited(exercise.id)
                } else added += exercise.id
            }
            list.removeAll { it.id == exercise.id }
            list += exercise
            if (pattern != null) setNotes(pattern, exercise.id)
            if (labels != null) setTexts(labels, exercise.id)
        }
        exercises = list
        ExerciseDates.markAdded(added)
        for (category in bundle.categories ?: bundle.exercises.map { it.category }) addCategory(category)
        save()
        enforceBundledPrivacy()
    }

    private fun isChanged(existing: Exercise, imported: Exercise, pattern: List<MIDINote>?, labels: List<MIDIText>?): Boolean {
        val placed = existing.copy(category = imported.category)
        return placed != imported ||
            (pattern?.let { !sameNotes(it, notes(existing.id)) } ?: false) ||
            (labels?.let { !sameTexts(it, texts(existing.id)) } ?: false)
    }

    // MARK: - Decoding helpers for documents

    fun decodeBundle(text: String): ExerciseBundle? =
        runCatching { AppJson.decodeFromString(ExerciseBundle.serializer(), text) }.getOrNull()
}

/** The name to display: translated for the exercises that shipped with the app, left as
 *  the user wrote it for everything else. */
val Exercise.localizedName: String get() = if (ExerciseStore.isBundled(id)) L(name) else name
val Exercise.localizedDetails: String get() = if (ExerciseStore.isBundled(id)) L(details) else details

/** The categories the app creates itself, stored in English and translated on display. */
object ExerciseCategoryName {
    val appProvided: Set<String> = setOf(
        "Tone", "Scales", "Articulation", "Agility", "Range", ExerciseStore.noCategoryName,
        "Recent", "Routines", "Favorites", "Recommended", "Time Spent Singing", "New for You", "Book Lessons",
    )

    fun localized(name: String): String = if (name in appProvided) L(name) else name
}
