package net.youcansing.learn2sing.store

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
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
import net.youcansing.learn2sing.community.PublicIdentifier
import net.youcansing.learn2sing.model.ExerciseLimits
import net.youcansing.learn2sing.model.RecommendationDifficulty
import net.youcansing.learn2sing.model.TextLimit
import net.youcansing.learn2sing.model.capped
import net.youcansing.learn2sing.model.clearsMinimumPublicDuration
import net.youcansing.learn2sing.model.contentDuration
import net.youcansing.learn2sing.model.decodeNotes
import net.youcansing.learn2sing.model.decodeTexts
import net.youcansing.learn2sing.model.fitsTimeline
import net.youcansing.learn2sing.model.isSamePublicName
import net.youcansing.learn2sing.model.limited
import net.youcansing.learn2sing.model.mostRepeats
import net.youcansing.learn2sing.model.runDuration
import net.youcansing.learn2sing.model.scheduledRunDuration
import net.youcansing.learn2sing.model.timeline
import net.youcansing.learn2sing.model.withinLimits
import net.youcansing.learn2sing.progress.PracticeLog
import net.youcansing.learn2sing.progress.ScoreHistory
import net.youcansing.learn2sing.progress.SkillLevel
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.exp
import kotlin.math.max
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
    /** The size of the superseded-bundled file the library was last checked against. */
    private const val supersededCheckedKey = "supersededBundledCheckedBytes"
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
    private val ghostCache = ConcurrentHashMap<String, List<MIDINote>>()

    // MARK: - Bundled exercises

    var bundledBundle: ExerciseBundle? = null
        private set
    var bundledExerciseIDs: Set<UUID> = emptySet()
        private set

    /** Earlier versions of bundled exercises, each file a bundle as it shipped before an
     *  update: a library still holding one of them untouched is brought up to date. */
    private var supersededBundles: List<ExerciseBundle> = emptyList()
    private var supersededBundlesSize = 0

    fun init(context: Context) {
        bundledBundle = runCatching {
            val text = context.assets.open("bundled/BundledExercises.json").bufferedReader().use { it.readText() }
            AppJson.decodeFromString(ExerciseBundle.serializer(), text)
        }.getOrNull()
        bundledExerciseIDs = bundledBundle?.exercises?.map { it.id }?.toSet() ?: emptySet()
        runCatching {
            val bytes = context.assets.open("bundled/SupersededBundledExercises.json").use { it.readBytes() }
            supersededBundlesSize = bytes.size
            supersededBundles = AppJson.decodeFromString(ListSerializer(ExerciseBundle.serializer()), bytes.toString(Charsets.UTF_8))
        }
        Defaults.addGlobalListener { key ->
            if (key.startsWith("midi_") || key.startsWith("miditext_") || key.startsWith("midighost_")) {
                patternCache.remove(key)
                textCache.remove(key)
                ghostCache.remove(key)
                patternRevision += 1
            }
        }
        startFromStorage()
    }

    private fun startFromStorage() {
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
        updateSupersededBundledIfNeeded()
        adoptNoCategory()
        enforceBundledPrivacy()
        holdRunsWithinLimits()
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
        if (missing.isNotEmpty()) {
            // A category that arrives with an update goes in before "No Category", in the
            // order the bundle lists it, rather than at the very end of the user's list.
            var placedCategory = false
            val list = categories.toMutableList()
            for (category in bundle.categories ?: emptyList()) {
                if (category in list || missing.none { it.category == category }) continue
                val at = list.indexOf(noCategoryName).let { if (it < 0) list.size else it }
                list.add(at, category)
                placedCategory = true
            }
            if (placedCategory) {
                categories = list
                saveCategories()
            }
            importBundle(ExerciseBundle(missing, null, bundle.midi, bundle.texts, bundle.ghosts))
        }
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

    /** Brings every bundled exercise the user still has exactly as an earlier version
     *  shipped it up to how it ships now. One the user changed in any way is left alone. */
    private fun updateSupersededBundled(): Boolean {
        var updated = false
        val list = exercises.toMutableList()
        for (old in supersededBundles) {
            for (shipped in old.exercises) {
                val id = shipped.id
                val current = bundledOriginal(id) ?: continue
                val index = list.indexOfFirst { it.id == id }
                if (index < 0) continue
                val placed = list[index].copy(category = shipped.category)
                if (placed != shipped ||
                    !sameNotes(notes(id), old.notes(id) ?: emptyList()) ||
                    !sameNotes(ghosts(id), old.ghostNotes(id) ?: emptyList()) ||
                    !sameTexts(texts(id), old.labels(id) ?: emptyList())) continue
                list[index] = current.copy(category = list[index].category)
                setNotes(bundledNotes(id), id)
                setTexts(bundledTexts(id), id)
                setGhosts(bundledGhosts(id), id)
                updated = true
            }
        }
        if (updated) exercises = list
        return updated
    }

    private fun updateSupersededBundledIfNeeded() {
        if (Defaults.int(supersededCheckedKey) == supersededBundlesSize) return
        if (updateSupersededBundled()) save()
        Defaults.set(supersededCheckedKey, supersededBundlesSize)
    }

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

    /** Cuts the repetitions of any exercise whose whole run would lay out more than
     *  `ExerciseLimits.timelineItems` notes, ghost notes and labels. */
    fun holdRunsWithinLimits() {
        val alwaysFits = mostRepeats(ExerciseLimits.notesPerRepetition + ExerciseLimits.ghostsPerRepetition +
            ExerciseLimits.labelsPerRepetition)
        var changed = false
        val list = exercises.toMutableList()
        for (i in list.indices) {
            if (list[i].repeatCount <= alwaysFits) continue
            val id = list[i].id
            val items = notes(id).size + ghosts(id).size + texts(id).size
            if (list[i].fitsTimeline(items)) continue
            list[i] = list[i].copy(repeatCount = mostRepeats(items)).withinLimits()
            changed = true
        }
        if (changed) {
            exercises = list
            save()
        }
    }

    private fun loadCategories() {
        categories = Defaults.stringList(categoriesKey) ?: emptyList()
    }

    /** Puts the category list back in its stored state, e.g. after another part of the app
     *  rewrote it. */
    fun reloadCategories() = loadCategories()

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

    fun renameCategory(name: String, newNameRaw: String): Boolean {
        val newName = newNameRaw.limited(TextLimit.categoryName)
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
                             difficulty: RecommendationDifficulty, limitScales: Boolean): List<Exercise> {
        val target = minutes * 60.0
        if (target <= 0) return emptyList()
        val pool = exercises.filter { it.id in recommendationWhitelist && difficulty.allows(hardness[it.id], skill) }
        if (pool.isEmpty()) return emptyList()
        // What everything below is pitched at: the singer's level, unless their own
        // difficulty range leaves it outside.
        val centre = difficulty.centre(skill)

        val pressure = recentPlayPressure()
        val leastSung = pool.minOfOrNull { pressure[it.id] ?: 0.0 } ?: 0.0
        val weights = DoubleArray(pool.size) { i ->
            val exercise = pool[i]
            val recency = exp(-recentPlayCost * ((pressure[exercise.id] ?: 0.0) - leastSung))
            max(recency * difficultyWeight(hardness[exercise.id], centre), 1e-9)
        }
        val generator = SeededGenerator(recommendationSeed(pool, minutes, centre))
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
            val left = hardness[l.value.id] ?: centre
            val right = hardness[r.value.id] ?: centre
            if (left == right) l.index.compareTo(r.index) else left.compareTo(right)
        }.map { it.value }
    }

    fun runDuration(exercise: Exercise): Double = exercise.runDuration(notes(exercise.id))

    /** What a finished run of `exercise` adds to the practice calendar, in whole seconds:
     *  the run as playback schedules it, ghost notes ringing past the last sung note
     *  included. */
    fun practiceSeconds(exercise: Exercise): Int {
        val timeline = exercise.timeline(notes(exercise.id), ghosts = ghosts(exercise.id))
        return PracticeLog.filedSeconds(scheduledRunDuration(timeline.notes, timeline.ghosts, exercise.bpm))
    }

    private data class ShownLength(val exercise: Exercise, val notes: Any?, val ghosts: Any?, val seconds: Int?)
    private val shownLengths = HashMap<UUID, ShownLength>()

    /** The length the intro screen and the lists show for `exercise`, in whole seconds, or
     *  null for an exercise with no notes. Remembered against the stored pattern. */
    fun shownLength(exercise: Exercise): Int? {
        val storedNotes = Defaults.element(midiKey(exercise.id))
        val storedGhosts = Defaults.element(midiGhostKey(exercise.id))
        shownLengths[exercise.id]?.let { known ->
            if (known.exercise == exercise && known.notes === storedNotes && known.ghosts === storedGhosts) return known.seconds
        }
        val seconds = if (notes(exercise.id).isEmpty()) null else practiceSeconds(exercise)
        shownLengths[exercise.id] = ShownLength(exercise, storedNotes, storedGhosts, seconds)
        return seconds
    }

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
            .getOrDefault(emptyList()).map { it.withinLimits() }
    }

    private fun saveRoutines() {
        Defaults.setElement(routinesKey, AppJson.encodeToJsonElement(ListSerializer(Routine.serializer()), routines))
        changed()
    }

    fun addRoutine(nameRaw: String): Routine? {
        val name = nameRaw.limited(TextLimit.routineName)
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

    fun renameRoutine(id: UUID, newNameRaw: String) {
        val newName = newNameRaw.limited(TextLimit.routineName)
        if (newName.isEmpty()) return
        val idx = routines.indexOfFirst { it.id == id }
        if (idx < 0 || routines[idx].name == newName) return
        routines = routines.toMutableList().also { it[idx] = it[idx].copy(name = newName) }
        saveRoutines()
    }

    fun setRoutineDetails(id: UUID, newDetailsRaw: String) {
        val newDetails = newDetailsRaw.limited(TextLimit.routineDetails)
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
        val missing = restored.filter { it.id !in known }.map { it.withinLimits() }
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

    private fun isAutomaticallyWhitelisted(exercise: Exercise, offWhitelist: Set<UUID> = bundledOffWhitelist): Boolean {
        val bundled = isBundled(exercise.id)
        if (ExerciseOrigin.of(exercise, bundled) !in autoWhitelistOrigins) return false
        return !bundled || exercise.id !in offWhitelist
    }

    /** The bundled exercises "Recommended" leaves out unless the user ticks them: the
     *  harmonies and the trills, and the scales the YouCanSing account has unchecked. */
    val bundledOffWhitelist: Set<UUID> get() = bundledOffWhitelistBatches.flatten().toSet()

    /** How many batches `bundledOffWhitelist` is made of, which the profile backup stores
     *  with the whitelist so a restore can tell the user's picks from older defaults. */
    val bundledOffWhitelistVersion: Int get() = bundledOffWhitelistBatches.size

    /** `bundledOffWhitelist` as it stood at `version`. */
    fun bundledOffWhitelist(asOf: Int): Set<UUID> = bundledOffWhitelistBatches.take(max(0, asOf)).flatten().toSet()

    private val bundledOffWhitelistBatches: List<List<UUID>> by lazy {
        listOf(
            // 1 (2026-10-06): the harmonies and the trills.
            (bundledBundle?.exercises ?: emptyList()).filter { it.category == "Harmonies" }.map { it.id } +
                listOf(
                    "7A76BACA-20D0-4665-B8B8-CA9721C0CF1B", // Brrrr (lip trill)
                    "C7AFD618-085D-477B-9920-52F0A419F8F5", // Tongue Trill
                    "A0CE38A2-8063-421F-AE07-47359C8B67D9", // Octave Lip Trill
                ).mapNotNull { parseUUID(it) },
            // 2 (2026-11-29): the scales the YouCanSing account has unchecked.
            listOf(
                "EA854D8A-155E-4E43-9F0C-F21B3EF8D9CF", "338EF0D1-5024-4B92-9A63-436334C02E2A",
                "3FF73872-E9AE-41DA-B07F-9B951FAE5B94", "093767F5-1B33-4CFC-8B1B-17E2E82AB2C5",
                "B235F77E-73A2-48BD-84EA-7C6FA7F8F5D7", "DD124C85-281E-490D-9B97-53A40CCC74DA",
                "047F9413-DC44-4019-9A24-EC0449207203", "4DA5E46B-CF64-4898-B26E-C413CAEBC6CC",
                "B4B5568E-D956-4DA7-8C67-60878F594648", "08C7E5E1-FDE3-4276-B692-74EECBCDCA0F",
                "75A4F107-131C-484B-B556-97040B63678F", "A1AD07D9-E47D-4D06-B2F9-99D9107A5654",
                "E8C42F10-9054-411B-9218-30E694C0EFD2", "BC7D4B70-D51A-46D0-A30D-472044D6E4F9",
                "6A9D4A38-813D-4BDC-B691-3FACBF111C02", "D027C4F5-D0AF-4480-B8E0-FEC47D810D51",
                "49D4C556-037F-427C-ABF8-466CC43C7C3C", "E3960E51-3CC7-47CC-A1DB-6D65CBA6A7A7",
                "301428A7-796C-46C8-8825-0A3195D31EE0", "0D326D00-F31A-4690-BCD6-BAA9F9D1073F",
                "2D6EE0BB-3AD5-4822-8C09-C048A3101F1B", "FCE5D009-06F1-47CE-8BB7-550BEAD19AEE",
                "F02B4D4E-43C1-41A6-84D6-64724CAB9DD4", "422FA9F8-C5DC-451C-BFC8-4BC43F9DB6B8",
                "D90A8E75-C650-457A-B954-CE49620D8A64", "7C660F40-59DE-4A37-93E9-4222398ACD60",
                "2C91D688-A6A5-44CC-B458-C855A82E6B70", "0A233AE4-ED2F-42A3-83E4-50CD354B7B00",
                "8E1AAC7C-1B08-4A95-B29D-92B763C91B3E",
            ).mapNotNull { parseUUID(it) },
            // 3 (2026-12-02): the scales the YouCanSing account has unchecked since.
            listOf(
                "091E31E7-3732-4402-9849-39C3EC4800BF", "CC57E406-B8BF-4310-91A9-A917705E6BC5",
                "04056033-03D7-403A-B71A-83BC2404BA5E", "24B0B214-793F-453E-BB96-50828C272112",
                "D23FF25E-89A3-44D2-BCF2-63F2A0AC5FD7", "64A09EDF-8A81-42EC-BE91-D451B27946A4",
                "11C059D4-5003-409A-895F-4B76CBDF72DB", "F478B1A0-CD33-49E4-9B39-858FD9BCFC5D",
                "D644B5CF-4B5F-4F37-8F04-62F5E90F6BF8",
            ).mapNotNull { parseUUID(it) },
        )
    }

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

    /** Rebuilds the overrides from a restored whitelist. `defaultsVersion` is the
     *  `bundledOffWhitelistVersion` the whitelist was saved under: a pick of the user's own
     *  is one the defaults of then disagree with, kept only while it disagrees with today's
     *  as well. */
    fun restoreRecommendationWhitelist(restored: Set<UUID>, defaultsVersion: Int) {
        val offThen = bundledOffWhitelist(defaultsVersion)
        val overrides = HashMap<UUID, Boolean>()
        for (exercise in exercises) {
            val whitelisted = exercise.id in restored
            val automaticThen = isAutomaticallyWhitelisted(exercise, offThen)
            val automaticNow = isAutomaticallyWhitelisted(exercise)
            if (whitelisted != automaticThen && whitelisted != automaticNow) overrides[exercise.id] = whitelisted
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
        val exercise = Exercise(name = name.limited(TextLimit.exerciseName), category = noCategoryName)
        exercises = exercises + exercise
        ExerciseDates.markAdded(listOf(exercise.id))
        save()
        return exercise
    }

    /** Copies a community exercise into the library under a fresh id, in `category` (which
     *  is created if it doesn't exist yet). */
    fun downloadCopy(source: Exercise, category: String = noCategoryName): Exercise {
        addCategory(category)
        val copy = source.copy(
            id = UUID.randomUUID(),
            visibility = ExerciseVisibility.Private,
            downloadedFrom = source.uploaderName,
            uploaderName = "",
            category = category,
        )
        exercises = exercises + copy
        setNotes(notes(source.id), copy.id)
        setTexts(texts(source.id), copy.id)
        setGhosts(ghosts(source.id), copy.id)
        ExerciseDates.markAdded(listOf(copy.id))
        save()
        return copy
    }

    fun discardIfUntouched(created: Exercise) {
        val current = exercise(created.id) ?: return
        if (current != created || notes(created.id).isNotEmpty() || texts(created.id).isNotEmpty() ||
            ghosts(created.id).isNotEmpty()) return
        delete(created.id)
    }

    fun delete(id: UUID) {
        exercises = exercises.filter { it.id != id }
        Defaults.remove(midiKey(id))
        Defaults.remove(midiTextKey(id))
        Defaults.remove(midiGhostKey(id))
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

    /** Writes an edited exercise back by id; only a real change stamps it as edited.
     *  Whatever a screen writes is held to the limits here. */
    fun update(newValueRaw: Exercise) {
        val newValue = newValueRaw.withinLimits()
        val idx = exercises.indexOfFirst { it.id == newValue.id }
        if (idx < 0) return
        if (exercises[idx] != newValue) ExerciseDates.markEdited(newValue.id)
        exercises = exercises.toMutableList().also { it[idx] = newValue }
        save()
    }

    /** What each exercise edited through `stage` was before the first of those edits. */
    private val stagedOriginals = HashMap<UUID, Exercise>()
    private var stagedPublish: kotlinx.coroutines.Job? = null

    /**
     * Takes an edit from the exercise settings screen without saving the library or
     * telling the rest of the app straight away: a keystroke in the name field shouldn't
     * write out every exercise. The edit shows at once on the screen that made it; it is
     * saved and stamped a second after the last one, or by `publishStagedEdits`, whichever
     * comes first. Held to the limits like a write through `update`.
     */
    fun stage(exerciseRaw: Exercise) {
        val held = exerciseRaw.withinLimits()
        val idx = exercises.indexOfFirst { it.id == held.id }
        if (idx < 0 || exercises[idx] == held) return
        if (held.id !in stagedOriginals) stagedOriginals[held.id] = exercises[idx]
        exercises = exercises.toMutableList().also { it[idx] = held }
        stagedPublish?.cancel()
        stagedPublish = net.youcansing.learn2sing.core.AppScope.launch {
            kotlinx.coroutines.delay(1000)
            stagedPublish = null
            publishStagedEdits()
        }
    }

    /** Saves the edits `stage` held back, and stamps each exercise they changed as
     *  edited — not one that is back to how it was, nor one deleted since. Called when the
     *  settings screen goes away or the MIDI editor covers it, before its "Undo My
     *  Changes", and as the app leaves the foreground. */
    fun publishStagedEdits() {
        stagedPublish?.cancel()
        stagedPublish = null
        if (stagedOriginals.isEmpty()) return
        val originals = HashMap(stagedOriginals)
        stagedOriginals.clear()
        for ((id, original) in originals) {
            val current = exercise(id) ?: continue
            if (current != original) ExerciseDates.markEdited(id)
        }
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
    fun bundledGhosts(id: UUID): List<MIDINote> = bundledBundle?.ghostNotes(id) ?: emptyList()

    /** Whether the user has changed a bundled exercise from how it ships — edited its
     *  settings, notes, ghost notes or text labels, or deleted it outright. */
    fun isBundledChanged(id: UUID): Boolean {
        val original = bundledOriginal(id) ?: return false
        val current = exercise(id) ?: return true
        return current != original || !hasShippedPattern(id)
    }

    // MARK: - Rating

    private val ratingIDs = HashMap<UUID, Pair<Boolean, UUID>>()

    /** The public id an exercise's finished runs are posted under, and so the one its
     *  difficulty is read back from. A bundled exercise the user has edited is rated
     *  under an id of this install's own, so its runs stay out of the rating everyone
     *  else's copy shares; put back the way it ships, it goes back to the shared id. */
    fun ratingID(id: UUID): UUID {
        val edited = isBundledEdited(id)
        ratingIDs[id]?.let { (wasEdited, known) -> if (wasEdited == edited) return known }
        val derived = if (edited) PublicIdentifier.editedBundledExercise(id) else PublicIdentifier.exercise(id)
        ratingIDs[id] = edited to derived
        return derived
    }

    /** Whether the user has edited a bundled exercise: anything on its settings screen or
     *  in the MIDI editor. The category doesn't count, and neither does deleting it. */
    fun isBundledEdited(id: UUID): Boolean {
        val original = bundledOriginal(id) ?: return false
        val current = exercise(id) ?: return false
        return current.copy(category = original.category) != original || !hasShippedPattern(id)
    }

    val editedBundledIDs: List<UUID>
        get() = (bundledBundle?.exercises?.map { it.id } ?: emptyList()).filter { isBundledEdited(it) }

    private val shippedPatterns = HashMap<UUID, Pair<List<Any?>, Boolean>>()

    /** Whether a bundled exercise's notes, ghost notes and text labels are the ones it
     *  ships with — compared on what they are, not on their ids or order, since the
     *  profile backup leaves the ids out. Remembered against the stored values. */
    private fun hasShippedPattern(id: UUID): Boolean {
        val stored = listOf(Defaults.element(midiKey(id)), Defaults.element(midiTextKey(id)), Defaults.element(midiGhostKey(id)))
        shippedPatterns[id]?.let { (known, shipped) ->
            if (known.size == stored.size && known.indices.all { known[it] === stored[it] }) return shipped
        }
        val shipped = sameNotes(notes(id), bundledNotes(id)) &&
            sameNotes(ghosts(id), bundledGhosts(id)) &&
            sameTexts(texts(id), bundledTexts(id))
        shippedPatterns[id] = stored to shipped
        return shipped
    }

    /** Whether two lists of notes play the same, whatever ids they carry and in whatever order. */
    private fun sameNotes(a: List<MIDINote>, b: List<MIDINote>): Boolean {
        if (a.size != b.size) return false
        fun content(notes: List<MIDINote>) = notes.map { Triple(it.beat, it.pitch, it.length) }
            .sortedWith(compareBy<Triple<Double, Int, Double>> { it.first }.thenBy { it.second }.thenBy { it.third })
        return content(a) == content(b)
    }

    /** The same for text labels: the same words in the same places. */
    private fun sameTexts(a: List<MIDIText>, b: List<MIDIText>): Boolean {
        if (a.size != b.size) return false
        fun content(texts: List<MIDIText>) = texts.map { Triple(it.beat, it.pitch, it.text) }
            .sortedWith(compareBy<Triple<Double, Int, String>> { it.first }.thenBy { it.second }.thenBy { it.third })
        return content(a) == content(b)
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
        setGhosts(bundledGhosts(id), id)
        addCategory(original.category)
        save()
    }

    /** Puts the library back the way a first launch leaves it: every exercise, pattern,
     *  category, list and score gone, and the bundled exercises imported afresh. */
    fun resetToFirstLaunch() {
        for (exercise in exercises) {
            Defaults.remove(midiKey(exercise.id))
            Defaults.remove(midiTextKey(exercise.id))
            Defaults.remove(midiGhostKey(exercise.id))
        }
        for (key in listOf(storeKey, categoriesKey, recentlyPlayedKey, playHistoryKey, routinesKey,
            favouritesKey, whitelistOverridesKey, bundledImportedKey, offeredBundledKey,
            supersededCheckedKey, playHistorySeededKey, ExerciseDates.storageKey,
            RecommendedExercises.autoWhitelistKey)) {
            Defaults.remove(key)
        }
        ScoreHistory.deleteAll()
        exercises = emptyList()
        categories = emptyList()
        recentlyPlayed = emptyList()
        playHistory = emptyList()
        routines = emptyList()
        favourites = emptyList()
        whitelistOverrides = emptyMap()
        startFromStorage()
        changed()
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
    /** Ghost notes are kept apart from the notes rather than flagged among them, so a
     *  version of the app that has never heard of them plays the melody alone. */
    fun midiGhostKey(id: UUID) = "midighost_${id.upper}"

    fun notes(id: UUID): List<MIDINote> {
        val key = midiKey(id)
        patternCache[key]?.let { return it }
        val decoded = decodeNotes(Defaults.element(key)).capped(ExerciseLimits.notesPerRepetition)
        patternCache[key] = decoded
        return decoded
    }

    fun texts(id: UUID): List<MIDIText> {
        val key = midiTextKey(id)
        textCache[key]?.let { return it }
        val decoded = decodeTexts(Defaults.element(key)).capped(ExerciseLimits.labelsPerRepetition)
        textCache[key] = decoded
        return decoded
    }

    /** The notes drawn with the MIDI editor's ghost tool: played along with the pattern, in
     *  place of it wherever they sound, but never sung or scored. */
    fun ghosts(id: UUID): List<MIDINote> {
        val key = midiGhostKey(id)
        ghostCache[key]?.let { return it }
        val decoded = decodeNotes(Defaults.element(key)).capped(ExerciseLimits.ghostsPerRepetition)
        ghostCache[key] = decoded
        return decoded
    }

    fun setNotes(notes: List<MIDINote>, id: UUID) {
        Defaults.setElement(midiKey(id), JsonArray(notes.map { it.toJson() }))
    }

    fun setTexts(texts: List<MIDIText>, id: UUID) {
        Defaults.setElement(midiTextKey(id), JsonArray(texts.map { it.toJson() }))
    }

    fun setGhosts(ghosts: List<MIDINote>, id: UUID) {
        Defaults.setElement(midiGhostKey(id), JsonArray(ghosts.map { it.toJson() }))
    }

    /** Puts a pattern back the way it was, notes, ghost notes and the labels over them
     *  together. */
    fun restorePattern(notes: List<MIDINote>, texts: List<MIDIText>, ghosts: List<MIDINote>, id: UUID) {
        setNotes(notes, id)
        setTexts(texts, id)
        setGhosts(ghosts, id)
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
        val ghosts = LinkedHashMap<String, List<MIDINote>>()
        for (exercise in library) {
            midi[exercise.id.upper] = notes(exercise.id)
            val t = texts(exercise.id)
            if (t.isNotEmpty()) texts[exercise.id.upper] = t
            val g = ghosts(exercise.id)
            if (g.isNotEmpty()) ghosts[exercise.id.upper] = g
        }
        return ExerciseBundle(library, cats, midi, texts.ifEmpty { null }, ghosts.ifEmpty { null })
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
            val ghostNotes = bundle.ghostNotes(exercise.id)
            if (recordsDates) {
                val existing = list.firstOrNull { it.id == exercise.id }
                if (existing != null) {
                    if (isChanged(existing, exercise, pattern, labels, ghostNotes)) ExerciseDates.markEdited(exercise.id)
                } else added += exercise.id
            }
            list.removeAll { it.id == exercise.id }
            list += exercise
            if (pattern != null) setNotes(pattern, exercise.id)
            if (labels != null) setTexts(labels, exercise.id)
            if (ghostNotes != null) setGhosts(ghostNotes, exercise.id)
        }
        exercises = list
        ExerciseDates.markAdded(added)
        for (category in bundle.categories ?: bundle.exercises.map { it.category }) addCategory(category)
        // A profile or backup written before an update can still carry a bundled exercise
        // the way it shipped then.
        updateSupersededBundled()
        save()
        enforceBundledPrivacy()
        // And either can carry an exercise from before the limits, or a file written by hand.
        holdRunsWithinLimits()
    }

    private fun isChanged(existing: Exercise, imported: Exercise, pattern: List<MIDINote>?, labels: List<MIDIText>?,
                          ghostNotes: List<MIDINote>?): Boolean {
        val placed = existing.copy(category = imported.category)
        return placed != imported ||
            (pattern?.let { it != notes(existing.id) } ?: false) ||
            (labels?.let { it != texts(existing.id) } ?: false) ||
            (ghostNotes?.let { it != ghosts(existing.id) } ?: false)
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
        "Tone", "Scales", "Articulation", "Agility", "Range", "Harmonies", ExerciseStore.noCategoryName,
        "Recent", "Routines", "Favorites", "Recommended", "Time Spent Singing", "New for You", "Book Lessons",
    )

    fun localized(name: String): String = if (name in appProvided) L(name) else name
}
