package net.youcansing.learn2sing.profile

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import net.youcansing.learn2sing.community.DeviceIdentifier
import net.youcansing.learn2sing.community.Server
import net.youcansing.learn2sing.community.ServerDelete
import net.youcansing.learn2sing.community.decodeRecords
import net.youcansing.learn2sing.core.AppJson
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.sortedKeys
import net.youcansing.learn2sing.core.upper
import net.youcansing.learn2sing.home.BookLessonProgress
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.ExerciseBundle
import net.youcansing.learn2sing.model.ExerciseDates
import net.youcansing.learn2sing.model.MIDIText
import net.youcansing.learn2sing.model.Routine
import net.youcansing.learn2sing.progress.PracticeLog
import net.youcansing.learn2sing.progress.ScoreHistory
import net.youcansing.learn2sing.progress.SkillLevelStore
import net.youcansing.learn2sing.store.ExerciseStore
import java.util.UUID

/** Everything the backup carries that lives on the main thread, captured in one go. */
class ProfileSnapshot(
    val exercises: List<Exercise>,
    val categories: List<String>,
    val routines: List<Routine>,
    val favourites: List<UUID>,
    val settings: UserSettings,
    val skillLevel: Double,
    val finishedLessons: List<String>,
) {
    companion object {
        fun capture(): ProfileSnapshot {
            val (exercises, categories) = ExerciseStore.orderedLibrary()
            return ProfileSnapshot(exercises, categories, ExerciseStore.routines, ExerciseStore.favourites,
                UserSettings.capturingCurrent(), SkillLevelStore.level, BookLessonProgress.finished)
        }
    }
}

fun UserProfile.filled(snapshot: ProfileSnapshot): UserProfile {
    val midi = LinkedHashMap<String, List<net.youcansing.learn2sing.model.MIDINote>>()
    val texts = LinkedHashMap<String, List<MIDIText>>()
    for (exercise in snapshot.exercises) {
        val key = exercise.id.upper
        midi[key] = ExerciseStore.notes(exercise.id)
        val labels = ExerciseStore.texts(exercise.id)
        if (labels.isNotEmpty()) texts[key] = labels
    }
    val histories = ScoreHistory.all().mapValues { (_, entries) ->
        entries.sortedBy { it.date }.flatMap { listOf(Math.round(it.date), it.score.toLong()) }
    }
    val libraryIDs = snapshot.exercises.map { it.id.upper }.toSet()
    val dates = ExerciseDates.all().filterKeys { it in libraryIDs }
    return copy(
        exercises = ExerciseBundle(snapshot.exercises, snapshot.categories, midi, texts.ifEmpty { null }),
        routines = snapshot.routines,
        favourites = snapshot.favourites,
        scores = histories.ifEmpty { null },
        practice = PracticeLog.doc(),
        settings = snapshot.settings,
        skillLevel = snapshot.skillLevel,
        finishedLessons = snapshot.finishedLessons.ifEmpty { null },
        exerciseDates = dates.ifEmpty { null },
    )
}

/**
 * Keeps this device's private backup (the PROFILE document, keyed by the device id) up to
 * date, and restores the library from it on a fresh install — the iOS ProfileSync, with
 * its coalescing, its held-back reorders and its stale-file guard.
 */
object ProfileSync {
    private const val restoredKey = "didAttemptProfileRestore"
    private const val profileType = "PROFILE"
    private const val maxUploadBytes = 4_000_000
    private const val editDelayMs = 3000L
    private const val reorderDelayMs = 120_000L

    private var started = false
    private var readyToUpload = false
    private var debounce: Job? = null
    private var changedSinceSnapshot = false

    private class PreparedProfile(val body: String, val content: String, val deviceID: String, val readStaleFile: Boolean)
    private class UploadJob(val snapshot: ProfileSnapshot, val urgent: Boolean)

    private var lastUploaded: PreparedProfile? = null
    private var lastUploadFailed = false
    private var pending: UploadJob? = null
    private var pendingAdoption: ProfileSnapshot? = null
    private var worker: Job? = null
    private var heldReorder: PreparedProfile? = null
    private var heldReorderIsDue = false
    private var reorderTimer: Job? = null
    private var generation = 0

    suspend fun start() {
        if (started) return
        started = true
        ExerciseStore.addChangeListener { scheduleUpload() }
        Defaults.addGlobalListener { AppScope.launch { scheduleUpload() } }
        restoreIfNeeded()
        stampJoinDateIfNeeded()
        readyToUpload = true
        scheduleUpload()
    }

    private fun stampJoinDateIfNeeded() {
        val profile = UserProfile.load()
        if (profile.joinedAt != null) return
        profile.copy(joinedAt = System.currentTimeMillis() / 1000.0).save()
    }

    fun scheduleUpload() {
        if (!readyToUpload) return
        changedSinceSnapshot = true
        debounce?.cancel()
        debounce = AppScope.launch {
            delay(editDelayMs)
            takeSnapshot()
        }
    }

    /** The app went to the background: send what is outstanding now. */
    fun appDidEnterBackground() {
        if (!readyToUpload) return
        if (!(changedSinceSnapshot || heldReorder != null || lastUploadFailed || pending != null || worker != null)) return
        debounce?.cancel()
        takeSnapshot(urgent = true)
    }

    fun appDidBecomeActive() {
        if (lastUploadFailed) scheduleUpload()
    }

    fun suspendUploads() {
        readyToUpload = false
        debounce?.cancel()
        generation += 1
        pending = null
        pendingAdoption = null
        changedSinceSnapshot = false
        dropHeldReorder()
    }

    fun resumeUploads() {
        if (!started) return
        pendingAdoption = ProfileSnapshot.capture()
        readyToUpload = true
        startWorker()
    }

    suspend fun deleteBackup(): Boolean {
        lastUploaded = null
        worker?.join()
        return ServerDelete.storage(DeviceIdentifier.uuidString, profileType)
    }

    private fun takeSnapshot(urgent: Boolean = false) {
        if (!readyToUpload) return
        changedSinceSnapshot = false
        pending = UploadJob(ProfileSnapshot.capture(), urgent || pending?.urgent == true)
        startWorker()
    }

    private fun startWorker() {
        if (worker != null) return
        worker = AppScope.launch {
            try {
                work()
            } finally {
                worker = null
            }
        }
    }

    private suspend fun work() {
        while (true) {
            val adoption = pendingAdoption
            val job = pending
            val held = heldReorder
            when {
                adoption != null -> {
                    pendingAdoption = null
                    adopt(adoption)
                }
                job != null -> {
                    pending = null
                    process(job)
                }
                heldReorderIsDue && held != null -> {
                    dropHeldReorder()
                    upload(held)
                }
                else -> return
            }
        }
    }

    private suspend fun process(job: UploadJob) {
        val generation = generation
        val prepared = prepare(job.snapshot, writingFile = true) ?: return
        if (generation != this.generation) return
        if (prepared.readStaleFile) {
            if (pending == null) pending = job
            return
        }
        if (prepared.body == lastUploaded?.body) {
            dropHeldReorder()
            return
        }
        val last = lastUploaded
        if (!job.urgent && last != null && prepared.content == last.content) {
            hold(prepared)
            return
        }
        dropHeldReorder()
        upload(prepared)
    }

    private suspend fun upload(prepared: PreparedProfile) {
        val generation = generation
        val accepted = send(prepared)
        if (generation != this.generation) return
        lastUploadFailed = !accepted
        if (accepted) lastUploaded = prepared
    }

    private suspend fun adopt(snapshot: ProfileSnapshot) {
        val generation = generation
        val prepared = prepare(snapshot, writingFile = false) ?: return
        if (generation != this.generation) return
        lastUploaded = prepared
        lastUploadFailed = false
    }

    private fun hold(prepared: PreparedProfile) {
        if (prepared.body == heldReorder?.body) return
        heldReorder = prepared
        heldReorderIsDue = false
        reorderTimer?.cancel()
        reorderTimer = AppScope.launch {
            delay(reorderDelayMs)
            heldReorderIsDue = true
            startWorker()
        }
    }

    private fun dropHeldReorder() {
        heldReorder = null
        heldReorderIsDue = false
        reorderTimer?.cancel()
        reorderTimer = null
    }

    private suspend fun prepare(snapshot: ProfileSnapshot, writingFile: Boolean): PreparedProfile? =
        withContext(Dispatchers.Default) {
            val (stored, writes) = UserProfile.loadCountingWrites()
            val profile = stored.filled(snapshot)
            val wrote = !writingFile || profile.saveUnlessWrittenSince(writes)
            val body = uploadBody(profile) ?: return@withContext null
            val content = arrangementFree(profile)
            PreparedProfile(body, content, profile.deviceID, !wrote)
        }

    private suspend fun send(prepared: PreparedProfile): Boolean {
        val url = Server.url("persist/${prepared.deviceID}/$profileType", listOf("customId1" to prepared.deviceID))
        val response = Server.post(url, prepared.body) ?: return false
        if (!response.isSuccess) {
            Log.w("ProfileSync", "upload failed with status ${response.status}")
            return false
        }
        return true
    }

    /** The profile as the backup document: compact, key-sorted, pattern ids left out. */
    private fun encode(profile: UserProfile): String {
        val element = AppJson.encodeToJsonElement(UserProfile.serializer(), profile).jsonObject
        return AppJson.encodeToString(JsonElement.serializer(), sortedKeys(withoutPatternIDs(element)))
    }

    private fun withoutPatternIDs(profile: JsonObject): JsonObject {
        val bundle = profile["exercises"] as? JsonObject ?: return profile
        fun stripped(map: JsonElement?): JsonElement? = (map as? JsonObject)?.let { obj ->
            JsonObject(obj.mapValues { (_, list) ->
                JsonArray((list as? JsonArray ?: JsonArray(emptyList())).map { item ->
                    (item as? JsonObject)?.let { JsonObject(it - "id") } ?: item
                })
            })
        }
        val newBundle = bundle.toMutableMap()
        stripped(bundle["midi"])?.let { newBundle["midi"] = it }
        stripped(bundle["texts"])?.let { newBundle["texts"] = it }
        return JsonObject(profile + ("exercises" to JsonObject(newBundle)))
    }

    private class DatedRun(val exerciseID: String, val date: Long, val score: Long)

    private fun uploadBody(profile: UserProfile): String? {
        val runs = (profile.scores ?: emptyMap()).flatMap { (id, values) ->
            (0 until values.size - 1 step 2).map { DatedRun(id, values[it], values[it + 1]) }
        }.sortedByDescending { it.date }.toMutableList()
        val base = encode(profile.copy(scores = null)).toByteArray().size
        val budget = maxUploadBytes - base
        if (budget <= 0) {
            Log.w("ProfileSync", "profile is $base bytes before its scores, too large to upload")
            return null
        }
        while (true) {
            val kept = runs.groupBy { it.exerciseID }.mapValues { (_, list) ->
                list.sortedBy { it.date }.flatMap { listOf(it.date, it.score) }
            }
            val body = encode(profile.copy(scores = kept.ifEmpty { null }))
            val cost = body.toByteArray().size - base
            if (cost <= budget) return body
            val fitting = (runs.size.toLong() * budget / cost).toInt()
            val remove = runs.size - minOf(fitting, runs.size - 1)
            repeat(remove) { runs.removeAt(runs.size - 1) }
        }
    }

    /** The document with every arrangement taken out — the categories exercises sit in,
     *  the order of every list — so a change that only moves things can be told apart. */
    private fun arrangementFree(profile: UserProfile): String {
        val bundle = profile.exercises?.let { b ->
            b.copy(
                exercises = b.exercises.map { it.copy(category = "") }.sortedBy { it.id.upper },
                categories = b.categories?.sorted(),
            )
        }
        return encode(profile.copy(
            exercises = bundle,
            favourites = profile.favourites?.sortedBy { it.upper },
            routines = profile.routines?.map { it.copy(exerciseIDs = it.exerciseIDs.sortedBy { id -> id.upper }) }
                ?.sortedBy { it.id.upper },
        ))
    }

    private suspend fun restoreIfNeeded() {
        if (Defaults.bool(restoredKey) == true) return
        val response = Server.get(Server.url("fetch-private/${DeviceIdentifier.uuidString}/$profileType")) ?: return
        when {
            response.isSuccess -> {
                decodeProfile(response.text)?.let { apply(it) }
                Defaults.set(restoredKey, true)
            }
            response.status == 404 -> Defaults.set(restoredKey, true)
            else -> Log.w("ProfileSync", "restore failed with status ${response.status}")
        }
    }

    private fun decodeProfile(text: String): UserProfile? {
        decodeRecords(text)?.firstOrNull()?.let { record ->
            return runCatching { AppJson.decodeFromString(UserProfile.serializer(), record.jsonData) }.getOrNull()
        }
        return runCatching { AppJson.decodeFromString(UserProfile.serializer(), text) }.getOrNull()
    }

    private fun apply(remote: UserProfile) {
        var profile = UserProfile.load()
        if (profile.username.isEmpty()) profile = profile.copy(username = remote.username)
        if (profile.profileDescription == null) profile = profile.copy(profileDescription = remote.profileDescription)
        if (profile.joinDatePublic == null) profile = profile.copy(joinDatePublic = remote.joinDatePublic)
        if (profile.joinedAt == null) profile = profile.copy(joinedAt = remote.joinedAt)
        profile = profile.copy(exercises = remote.exercises, likedExercises = remote.likedExercises)
        profile.save()
        remote.blockedUntil?.let { AccountBlock.restore(it) }
        BlockedUsers.merge(remote.blockedUsers)
        remote.exercises?.let { ExerciseStore.importBundle(it, recordsDates = false) }
        remote.exerciseDates?.let { ExerciseDates.merge(it) }
        remote.routines?.let { ExerciseStore.mergeRoutines(it) }
        remote.favourites?.let { ExerciseStore.mergeFavourites(it) }
        remote.finishedLessons?.let { BookLessonProgress.merge(it) }
        remote.scores?.let { scores ->
            ScoreHistory.merge(scores.mapValues { (_, values) ->
                ScoreHistory.fromDoc(JsonArray(values.map { JsonPrimitive(it) }))
            })
        }
        remote.practice?.let { PracticeLog.merge(it) }
        remote.skillLevel?.let { SkillLevelStore.adopt(it) }
        remote.settings?.apply()
    }
}
