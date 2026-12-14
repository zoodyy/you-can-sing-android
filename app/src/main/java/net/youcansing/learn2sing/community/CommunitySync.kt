package net.youcansing.learn2sing.community

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import net.youcansing.learn2sing.core.AppJson
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.lower
import net.youcansing.learn2sing.core.numberElement
import net.youcansing.learn2sing.core.parseUUID
import net.youcansing.learn2sing.core.sortedKeys
import net.youcansing.learn2sing.core.upper
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.ExerciseDifficulty
import net.youcansing.learn2sing.model.ExerciseLimits
import net.youcansing.learn2sing.model.ExerciseVisibility
import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.MIDIText
import net.youcansing.learn2sing.model.PatternExtent
import net.youcansing.learn2sing.model.TextLimit
import net.youcansing.learn2sing.model.capped
import net.youcansing.learn2sing.model.decodeNotes
import net.youcansing.learn2sing.model.decodeTexts
import net.youcansing.learn2sing.model.fitsLength
import net.youcansing.learn2sing.model.fitsTimeline
import net.youcansing.learn2sing.model.limited
import net.youcansing.learn2sing.model.limitedToUTF8Bytes
import net.youcansing.learn2sing.model.mostRepeats
import net.youcansing.learn2sing.model.withinLimits
import net.youcansing.learn2sing.profile.AccountBlock
import net.youcansing.learn2sing.profile.BlockedUsers
import net.youcansing.learn2sing.profile.ProfilePictureDoc
import net.youcansing.learn2sing.profile.ProfilePictureStore
import net.youcansing.learn2sing.profile.ProfileSync
import net.youcansing.learn2sing.profile.UserProfile
import net.youcansing.learn2sing.progress.ScoreHistory
import net.youcansing.learn2sing.progress.SkillLevelStore
import net.youcansing.learn2sing.settings.DeleteEverything
import net.youcansing.learn2sing.store.ExerciseStore
import java.util.UUID

/** The document persisted per public exercise: the exercise with its pattern, labels and
 *  ghost notes. A null exercise is a tombstone: what an unshared exercise's record is
 *  written over with before it is deleted. */
class SharedExerciseDoc(
    val userID: String,
    val exercise: Exercise? = null,
    val midi: List<MIDINote> = emptyList(),
    val texts: List<MIDIText>? = null,
    /** The notes played along with `midi` but never sung. Left out when there are none,
     *  and a key of its own, so the versions that predate it read the melody alone. */
    val ghosts: List<MIDINote>? = null,
    val createdAt: Double? = null,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("userID", userID)
        exercise?.let { put("exercise", it.toJson()) }
        put("midi", JsonArray(midi.map { it.toJson() }))
        texts?.let { put("texts", JsonArray(it.map { t -> t.toJson() })) }
        ghosts?.let { put("ghosts", JsonArray(it.map { g -> g.toJson() })) }
        createdAt?.let { put("createdAt", numberElement(it)) }
    }

    /** This document held to what this app could have written: patterns capped, and the
     *  exercise cut to as many repetitions as fit the timeline and the half hour. */
    fun withinLimits(): SharedExerciseDoc {
        val m = midi.capped(ExerciseLimits.notesPerRepetition)
        val t = texts?.capped(ExerciseLimits.labelsPerRepetition)
        val g = ghosts?.capped(ExerciseLimits.ghostsPerRepetition)
        var e = exercise
        if (e != null) {
            val extent = PatternExtent(m, g ?: emptyList(), t ?: emptyList())
            if (!e.fitsTimeline(extent.items)) e = e.copy(repeatCount = mostRepeats(extent.items))
            if (!e.fitsLength(extent, ExerciseLimits.maxDuration)) {
                val base = e
                e = e.copy(repeatCount = ExerciseLimits.furthest(1, base.repeatCount) { repeats ->
                    base.copy(repeatCount = repeats).fitsLength(extent, ExerciseLimits.maxDuration)
                })
            }
            e = e.withinLimits()
        }
        val c = createdAt?.takeIf { it.isFinite() }
        return SharedExerciseDoc(userID, e, m, t, g, c)
    }

    companion object {
        fun fromJson(json: JsonObject): SharedExerciseDoc? {
            val userID = (json["userID"] as? JsonPrimitive)?.content ?: return null
            val exercise = (json["exercise"] as? JsonObject)?.let { runCatching { Exercise.fromJson(it) }.getOrNull() }
            return SharedExerciseDoc(
                userID = userID,
                exercise = exercise,
                midi = decodeNotes(json["midi"]),
                texts = json["texts"]?.let { if (it is JsonArray) decodeTexts(it) else null },
                ghosts = json["ghosts"]?.let { if (it is JsonArray) decodeNotes(it) else null },
                createdAt = (json["createdAt"] as? JsonPrimitive)?.doubleOrNull,
            )
        }
    }
}

/** The document each user keeps under PUBLIC_PROFILE: everything they publish about
 *  themselves. */
@Serializable
data class PublicProfileDoc(
    val userID: String,
    val username: String,
    val description: String? = null,
    val joinedAt: Double? = null,
    val picture: ProfilePictureDoc? = null,
) {
    /** Held to what the profile screen lets anybody write: this is shown to every user who
     *  opens the profile. */
    fun withinLimits(): PublicProfileDoc = copy(
        username = username.limited(TextLimit.username),
        description = description?.limited(TextLimit.profileDescription),
        joinedAt = joinedAt?.takeIf { it.isFinite() },
        picture = picture?.takeIf { it.isWithinLimits },
    )
}

sealed class UsernameClaimResult {
    data object Accepted : UsernameClaimResult()
    data class Taken(val name: String) : UsernameClaimResult()
    data object Blocked : UsernameClaimResult()
    data object Failed : UsernameClaimResult()
}

enum class PublishCheck { Allowed, Blocked, Unanswered }

/** The like/download/play tallies, this user's own likes and downloads, and the server's
 *  difficulties — published on their own so a heart can fill without the lists rebuilding. */
class CommunityCounts {
    var likeCounts by mutableStateOf<Map<UUID, Int>>(emptyMap())
    var downloadCounts by mutableStateOf<Map<UUID, Int>>(emptyMap())
    var playCounts by mutableStateOf<Map<UUID, Int>>(emptyMap())
    var difficulties by mutableStateOf<Map<UUID, Double>>(emptyMap())
    var likedExerciseIDs by mutableStateOf<Set<UUID>>(emptySet())
    var downloadedExerciseIDs by mutableStateOf<Set<UUID>>(emptySet())
}

/** A fetched document with the hash of the JSON it came from. */
class FetchedDoc(val doc: SharedExerciseDoc, val source: Int)

/**
 * Connects the Community tab to the server: uploads this device's public exercises and
 * public profile, tallies events, keeps the difficulties, and turns fetched pages into
 * the exercises the lists show. The iOS CommunitySync, ported call for call.
 */
object CommunitySync {
    const val publicProfileType = "PUBLIC_PROFILE"
    const val sharedExerciseType = "SHARED_EXERCISE"
    private const val cachedPatternIDsKey = "communityPatternIDs"
    private const val uploadedExerciseIDsKey = "communityUploadedExerciseIDs"
    private const val likeCountsKey = "communityLikeCounts"
    private const val downloadCountsKey = "communityDownloadCounts"
    private const val playCountsKey = "communityPlayCounts"
    private const val difficultiesKey = "communityDifficulties"
    private const val difficultyFetchWidth = 4
    private const val shareDatesKey = "communityShareDates"
    private const val seededDifficultyIDsKey = "communitySeededDifficulties"
    private const val seededDifficultyScoresKey = "communitySeededDifficultyScores"
    private const val pendingDifficultySeedsKey = "communityPendingDifficultySeeds"
    private const val inheritedDifficultyEstimatesKey = "communityInheritedDifficultyEstimates"
    private val seedUserIDs = listOf(
        "22222222-2222-2222-2222-222222222222",
        "33333333-3333-3333-3333-333333333333",
        "44444444-4444-4444-4444-444444444444",
    )
    private const val maxProfileBytes = 60_000
    /** The most a fetched public profile record may hold before it isn't decoded at all. */
    private const val maxPublicProfileBytes = 200_000
    /** A shared-exercise document bigger than any this app could write isn't decoded. */
    private const val maxSharedExerciseBytes = 1_000_000

    val counts = CommunityCounts()
    lateinit var list: CommunityFeed
        private set

    private val fetchedExercises = HashMap<UUID, Exercise>()
    private val fetchedUploaderIDs = HashMap<UUID, String>()
    var shareDates by mutableStateOf<Map<UUID, Double>>(emptyMap())
        private set

    private val likeGenerations = HashMap<UUID, Int>()
    private val pendingLikes = HashSet<UUID>()
    private var seededDifficultyIDs = HashSet<UUID>()
    private var seededDifficultyScores = HashMap<UUID, Int>()
    private var pendingDifficultySeeds = HashMap<UUID, Int>()
    private var inheritedDifficultyEstimates = HashMap<UUID, Int>()
    private var isUploadingSeeds = false
    private var seedUploadRequested = false

    private var started = false
    private var readyToUpload = false
    private var uploadJob: Job? = null
    private val uploadMutex = Mutex()
    private val lastUploadedBodies = HashMap<String, String>()
    private var lastUploadedProfile: String? = null
    private var hasFetched = false
    private val uploaderNames = HashMap<String, String>()
    private val decodedDocs = HashMap<String, Pair<Int, SharedExerciseDoc>>()
    private val cachedPatternSources = HashMap<UUID, Int>()

    fun init() {
        list = CommunityFeed(null)
        Defaults.remove("communityExercises")
        Defaults.remove("communityUploaderNames")
        if (Defaults.string(CommunityFeed.sortKey) == "oldest") {
            Defaults.set(CommunityFeed.sortKey, CommunitySort.Newest.raw)
            Defaults.set(CommunityFeed.reversedKey, true)
        }
        counts.likeCounts = storedCounts(likeCountsKey)
        counts.downloadCounts = storedCounts(downloadCountsKey)
        counts.playCounts = storedCounts(playCountsKey)
        counts.difficulties = (Defaults.element(difficultiesKey) as? JsonObject)?.mapNotNull { (k, v) ->
            val id = parseUUID(k) ?: return@mapNotNull null
            val value = (v as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            id to value
        }?.toMap() ?: emptyMap()
        shareDates = (Defaults.element(shareDatesKey) as? JsonObject)?.mapNotNull { (k, v) ->
            val id = parseUUID(k) ?: return@mapNotNull null
            val value = (v as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
            id to value
        }?.toMap() ?: emptyMap()
        seededDifficultyIDs = (Defaults.stringList(seededDifficultyIDsKey) ?: emptyList()).mapNotNull { parseUUID(it) }.toHashSet()
        seededDifficultyScores = HashMap(storedCounts(seededDifficultyScoresKey))
        pendingDifficultySeeds = HashMap(storedCounts(pendingDifficultySeedsKey))
        inheritedDifficultyEstimates = HashMap(storedCounts(inheritedDifficultyEstimatesKey))
    }

    private fun storedCounts(key: String): Map<UUID, Int> =
        (Defaults.element(key) as? JsonObject)?.mapNotNull { (k, v) ->
            val id = parseUUID(k) ?: return@mapNotNull null
            val value = (v as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() } ?: return@mapNotNull null
            id to value
        }?.toMap() ?: emptyMap()

    /** Called once at launch, after ProfileSync has restored the library. */
    suspend fun start() {
        if (started) return
        started = true
        val profile = UserProfile.load()
        counts.likedExerciseIDs = (profile.likedExercises ?: emptyList()).mapNotNull { parseUUID(it) }.toSet()
        counts.downloadedExerciseIDs = (profile.downloadedExercises ?: emptyList()).mapNotNull { parseUUID(it) }.toSet()
        ExerciseStore.addChangeListener { scheduleUpload() }
        ProfilePictureStore.restoreIfNeeded()
        readyToUpload = true
        scheduleUpload()
        AppScope.launch {
            refreshRecommendationDifficulties()
            // After the fetch, so an edited bundled exercise whose own id the server has
            // rated already is left to that rating.
            seedEditedBundledDifficulties()
        }
        AppScope.launch { uploadDifficultySeeds() }
        list.refresh()
    }

    /** Request an upload soon: a burst of edits coalesces into one, three seconds on. */
    fun scheduleUpload() {
        if (!readyToUpload) return
        uploadJob?.cancel()
        uploadJob = AppScope.launch {
            delay(3000)
            upload()
        }
    }

    fun suspendUploads() {
        readyToUpload = false
        uploadJob?.cancel()
        uploadJob = null
    }

    fun resumeUploads() {
        if (!started) return
        readyToUpload = true
    }

    fun profileFeed(uploaderID: String) = CommunityFeed(uploaderID)

    fun exercise(publicExerciseID: UUID): Exercise? = fetchedExercises[publicExerciseID]

    fun uploaderID(publicExerciseID: UUID): String? = fetchedUploaderIDs[publicExerciseID]

    // MARK: - Upload

    private suspend fun upload() = uploadMutex.withLock {
        uploadSharedExercises()
        uploadPublicProfile()
    }

    private suspend fun uploadSharedExercises() {
        // Held while a "Delete Everything" still owes the server the exercises this user
        // shared: the retry takes down every one it finds under their id.
        if (!readyToUpload || DeleteEverything.isTakingDownSharedExercises) return
        val userID = PublicIdentifier.user
        val publicExercises = ExerciseStore.exercises.filter { it.visibility == ExerciseVisibility.Public }
        val onServer = (Defaults.stringList(uploadedExerciseIDsKey) ?: emptyList()).toMutableSet()

        for (exercise in publicExercises) {
            val idString = exercise.id.upper
            val t = ExerciseStore.texts(exercise.id)
            val g = ExerciseStore.ghosts(exercise.id)
            val shared = exercise.copy(id = PublicIdentifier.exercise(exercise.id))
            val doc = SharedExerciseDoc(userID, shared, ExerciseStore.notes(exercise.id),
                t.ifEmpty { null }, g.ifEmpty { null }, shareDate(shared.id))
            val body = AppJson.encodeToString(JsonElement.serializer(), sortedKeys(doc.toJson()))
            if (body == lastUploadedBodies[idString]) {
                onServer += idString
                continue
            }
            if (post(body, shared.id.lower, userID, exercise.name, exercise.details)) {
                lastUploadedBodies[idString] = body
                onServer += idString
            }
        }
        val publicIDs = publicExercises.map { it.id.upper }.toSet()
        for (idString in onServer.toList() - publicIDs) {
            if (deleteSharedExercise(PublicIdentifier.exerciseID(idString))) {
                lastUploadedBodies.remove(idString)
                onServer.remove(idString)
            }
        }
        Defaults.setStringList(uploadedExerciseIDsKey, onServer.sorted())
    }

    /** Takes one shared exercise off the server: its record is first written over with a
     *  tombstone, which already takes it off everyone's Community tab, and then deleted by
     *  that id, which takes the row itself away. Done once the tombstone is in; the delete
     *  only tidies up. */
    private suspend fun deleteSharedExercise(publicExerciseID: String): Boolean {
        val entityID = publicExerciseID.lowercase()
        if (!tombstone(entityID)) return false
        ServerDelete.storage(entityID, sharedExerciseType)
        val id = parseUUID(publicExerciseID) ?: return true
        counts.likeCounts = counts.likeCounts - id
        counts.downloadCounts = counts.downloadCounts - id
        counts.playCounts = counts.playCounts - id
        persistCounts()
        if (shareDates.containsKey(id)) {
            shareDates = shareDates - id
            persistShareDates()
        }
        return true
    }

    /** Writes one shared exercise's record over with a document with no exercise in it,
     *  which every version of the app skips, and no name or description for a search to
     *  match. Its `customId1` is the exercise's own id, so a delete by that id finds this
     *  one row and nothing else this user has shared. */
    private suspend fun tombstone(entityID: String): Boolean {
        val body = AppJson.encodeToString(JsonElement.serializer(), sortedKeys(SharedExerciseDoc(PublicIdentifier.user).toJson()))
        return post(body, entityID, entityID, "", "")
    }

    private fun shareDate(publicExerciseID: UUID): Double? {
        shareDates[publicExerciseID]?.let { return it }
        if (!hasFetched) return null
        val now = System.currentTimeMillis() / 1000.0
        shareDates = shareDates + (publicExerciseID to now)
        persistShareDates()
        return now
    }

    private suspend fun post(body: String, publicExerciseID: String, userID: String,
                             exerciseName: String, description: String): Boolean {
        val url = Server.url("persist/$publicExerciseID/$sharedExerciseType", listOf(
            "customId1" to userID,
            "customName" to exerciseName,
            // Only the start of a long description: all of it is in the body, and this
            // copy, for the server's search, has to fit in the request's first line.
            "description" to description.limitedToUTF8Bytes(TextLimit.uploadedDescriptionBytes),
            "customId2" to publicExerciseID,
        ))
        val response = Server.post(url, body) ?: return false
        if (response.isSuccess) return true
        Log.w("CommunitySync", "upload of $publicExerciseID failed with status ${response.status}")
        AccountBlock.daysLeft(response.text)?.let { AccountBlock.record(it, announce = true) }
        return false
    }

    private suspend fun uploadPublicProfile() {
        if (!readyToUpload) return
        val username = UserProfile.load().username
        if (username.isEmpty()) return
        claimUsername(username)
    }

    suspend fun claimUsername(username: String): UsernameClaimResult {
        if (!ProfilePictureStore.isResolved) return UsernameClaimResult.Failed
        val doc = publicProfileDoc(username, UserProfile.load())
        val body = encode(doc)
        if (body == lastUploadedProfile) return UsernameClaimResult.Accepted
        val result = postPublicProfile(doc, body)
        if (result is UsernameClaimResult.Accepted) lastUploadedProfile = body
        return result
    }

    suspend fun checkPublishing(): PublishCheck {
        ProfilePictureStore.restoreIfNeeded()
        if (!ProfilePictureStore.isResolved) return PublishCheck.Unanswered
        val stored = UserProfile.load()
        val doc = publicProfileDoc(stored.username, stored)
        val body = encode(doc)
        return when (postPublicProfile(doc, body, announcingBlock = false)) {
            is UsernameClaimResult.Accepted -> {
                lastUploadedProfile = body
                PublishCheck.Allowed
            }
            is UsernameClaimResult.Taken -> PublishCheck.Allowed
            is UsernameClaimResult.Blocked -> PublishCheck.Blocked
            is UsernameClaimResult.Failed -> PublishCheck.Unanswered
        }
    }

    private fun publicProfileDoc(username: String, stored: UserProfile) = PublicProfileDoc(
        userID = PublicIdentifier.user,
        username = username,
        description = stored.profileDescription ?: "",
        joinedAt = if (stored.joinDatePublic == true) stored.joinedAt else null,
        picture = ProfilePictureStore.document,
    )

    private fun encode(doc: PublicProfileDoc): String =
        AppJson.encodeToString(JsonElement.serializer(), sortedKeys(AppJson.encodeToJsonElement(PublicProfileDoc.serializer(), doc)))

    private suspend fun postPublicProfile(doc: PublicProfileDoc, body: String,
                                          announcingBlock: Boolean = true): UsernameClaimResult {
        val userID = PublicIdentifier.user
        if (body.toByteArray().size > maxProfileBytes) {
            Log.w("CommunitySync", "public profile of ${body.length} bytes not sent; over budget")
            return UsernameClaimResult.Failed
        }
        val url = Server.url("persist/$userID/$publicProfileType", listOf(
            "customId1" to userID,
            "customName" to doc.username,
        ))
        val response = Server.post(url, body) ?: return UsernameClaimResult.Failed
        if (response.isSuccess) {
            rememberOwnName(doc.username, userID)
            AccountBlock.lift()
            // Under the same id, so it has replaced the one a "Delete Everything" couldn't
            // take down, name, description and picture included.
            DeleteEverything.publicProfileReplaced()
            return UsernameClaimResult.Accepted
        }
        AccountBlock.daysLeft(response.text)?.let {
            lastUploadedProfile = null
            AccountBlock.record(it, announce = announcingBlock)
            return UsernameClaimResult.Blocked
        }
        if (response.status == 412) return UsernameClaimResult.Taken(rejectedName(response.text) ?: doc.username)
        Log.w("CommunitySync", "public profile upload failed with status ${response.status}")
        return UsernameClaimResult.Failed
    }

    private fun rejectedName(body: String): String? {
        val marker = body.indexOf("name.not.unique#")
        if (marker < 0) return null
        val name = body.substring(marker + "name.not.unique#".length).takeWhile { it !in "\"}\n" }.trim()
        return name.ifEmpty { null }
    }

    // MARK: - Delete

    suspend fun deletePublicProfile(): Boolean {
        lastUploadedProfile = null
        uploaderNames.remove(PublicIdentifier.user)
        return ServerDelete.storage(PublicIdentifier.user, publicProfileType)
    }

    /** Takes down every exercise this user has shared. One delete by their id does it
     *  where the server has that delete; otherwise each one found listed under their id,
     *  and each one this install remembers sharing, is tombstoned and deleted on its own. */
    suspend fun deleteAllSharedExercises(): Boolean {
        val userID = PublicIdentifier.user
        if (ServerDelete.storage(userID, sharedExerciseType)) {
            forgetUploadedExercises()
            return true
        }
        val listed = liveSharedExerciseIDs(userID) ?: return false
        val remembered = (Defaults.stringList(uploadedExerciseIDsKey) ?: emptyList())
            .map { PublicIdentifier.exerciseID(it).lowercase() }
        var allGone = true
        for (id in (listed + remembered).toSortedSet()) {
            if (!deleteSharedExercise(id)) allGone = false
        }
        if (allGone) forgetUploadedExercises()
        return allGone
    }

    private fun forgetUploadedExercises() {
        lastUploadedBodies.clear()
        Defaults.remove(uploadedExerciseIDsKey)
    }

    /** The public ids of every live shared exercise listed under `userID`, read page by
     *  page; null when the listing couldn't be read to its end. */
    private suspend fun liveSharedExerciseIDs(userID: String): List<String>? {
        var sortKeys = CommunitySort.Newest.serverSortBy
        val ids = ArrayList<String>()
        var page = 0
        while (page < maxListingPages) {
            val sortBy = sortKeys.firstOrNull() ?: return null
            when (val result = CommunityFeed.fetchPage(sharedExerciseType, sortBy, "DESC", page, emptyList())) {
                is CommunityFeed.PageResult.Failed -> return null
                is CommunityFeed.PageResult.UnknownSortKey -> {
                    sortKeys = sortKeys.drop(1)
                    ids.clear()
                    page = 0
                }
                is CommunityFeed.PageResult.Page -> {
                    if (result.isLast) return ids
                    for (record in result.records) {
                        if (record.customId1?.lowercase() != userID.lowercase()) continue
                        val doc = runCatching { SharedExerciseDoc.fromJson(AppJson.parseToJsonElement(record.jsonData).jsonObject) }
                            .getOrNull() ?: continue
                        if (doc.exercise == null) continue
                        ids += record.entityId.lowercase()
                    }
                    page += 1
                }
            }
        }
        return null
    }

    private const val maxListingPages = 300

    /** The keys the community fetch writes patterns under, which a "Delete Everything"
     *  leaves to the fetch that wrote them. */
    val cachedPatternKeys: Set<String>
        get() {
            val ids = (Defaults.stringList(cachedPatternIDsKey) ?: emptyList()).mapNotNull { parseUUID(it) }
            return (listOf(cachedPatternIDsKey) + ids.flatMap {
                listOf(ExerciseStore.midiKey(it), ExerciseStore.midiTextKey(it), ExerciseStore.midiGhostKey(it))
            }).toSet()
        }

    /** After a "Delete Everything": fetch the difficulties and the community list again. */
    fun refreshAfterWipe() {
        AppScope.launch { refreshRecommendationDifficulties() }
        AppScope.launch { list.refresh() }
    }

    suspend fun deleteAllEvents(): Boolean {
        val deleted = ServerDelete.allEvents(PublicIdentifier.user)
        counts.likedExerciseIDs = emptySet()
        counts.downloadedExerciseIDs = emptySet()
        counts.likeCounts = emptyMap()
        counts.downloadCounts = emptyMap()
        counts.playCounts = emptyMap()
        persistCounts()
        saveProfileSets()
        return deleted
    }

    fun forgetLocalState() {
        counts.likeCounts = emptyMap()
        counts.downloadCounts = emptyMap()
        counts.playCounts = emptyMap()
        counts.difficulties = emptyMap()
        counts.likedExerciseIDs = emptySet()
        counts.downloadedExerciseIDs = emptySet()
        shareDates = emptyMap()
        seededDifficultyIDs.clear()
        seededDifficultyScores.clear()
        pendingDifficultySeeds.clear()
        inheritedDifficultyEstimates.clear()
        lastUploadedBodies.clear()
        lastUploadedProfile = null
        uploaderNames.clear()
        persistCounts()
        persistDifficulties()
        persistShareDates()
        persistDifficultySeeds()
        Defaults.remove(uploadedExerciseIDsKey)
    }

    suspend fun publicProfile(userID: String): PublicProfileDoc? {
        if (BlockedUsers.contains(userID)) return null
        val fetch = fetchPublicProfile(userID)
        if (fetch !is ProfileFetch.Answered || BlockedUsers.contains(userID)) return null
        return fetch.doc
    }

    sealed class ProfileFetch {
        data class Answered(val doc: PublicProfileDoc?) : ProfileFetch()
        data object Failed : ProfileFetch()
    }

    suspend fun fetchPublicProfile(userID: String): ProfileFetch {
        // Another user's document: read no more of it than a profile weighs.
        val response = Server.get(Server.url("fetch-private/$userID/$publicProfileType"), Server.maxProfileBytes)
            ?: return ProfileFetch.Failed
        if (!response.isSuccess) {
            Log.w("CommunitySync", "profile fetch failed with status ${response.status}")
            return ProfileFetch.Failed
        }
        val records = decodeRecords(response.text) ?: return ProfileFetch.Failed
        val record = records.firstOrNull { it.storageType == publicProfileType } ?: return ProfileFetch.Answered(null)
        if (record.jsonData.toByteArray(Charsets.UTF_8).size > maxPublicProfileBytes) return ProfileFetch.Answered(null)
        val doc = runCatching { AppJson.decodeFromString(PublicProfileDoc.serializer(), record.jsonData) }.getOrNull()
        return ProfileFetch.Answered(doc?.withinLimits())
    }

    // MARK: - Likes, downloads & plays

    suspend fun refreshSummary(publicExerciseID: UUID) {
        val generation = likeGenerations[publicExerciseID]
        val before = Triple(counts.likeCounts[publicExerciseID], counts.downloadCounts[publicExerciseID],
            counts.playCounts[publicExerciseID])
        val summary = fetchEventSummary(publicExerciseID) ?: return
        val after = Triple(counts.likeCounts[publicExerciseID], counts.downloadCounts[publicExerciseID],
            counts.playCounts[publicExerciseID])
        if (generation != likeGenerations[publicExerciseID] || publicExerciseID in pendingLikes || before != after) return
        applySummary(publicExerciseID, summary)
    }

    private fun applySummary(id: UUID, summary: EventSummary) {
        counts.likeCounts = counts.likeCounts + (id to summary.totalLikes)
        counts.downloadCounts = counts.downloadCounts + (id to summary.totalDownloads)
        counts.playCounts = counts.playCounts + (id to summary.totalPlays)
        persistCounts()
    }

    suspend fun refreshDifficulty(publicExerciseID: UUID) {
        val value = fetchDifficulty(publicExerciseID) ?: return
        if (counts.difficulties[publicExerciseID] == value) return
        counts.difficulties = counts.difficulties + (publicExerciseID to value)
        persistDifficulties()
        SkillLevelStore.recompute()
    }

    suspend fun refreshRecommendationDifficulties() {
        val scored = ScoreHistory.all().keys.mapNotNull { parseUUID(it) }.toSet()
        val wanted = ExerciseStore.exercises
            .filter { it.id in ExerciseStore.recommendationWhitelist || it.id in scored }
            .map { ExerciseStore.ratingID(it.id) }
        apply(fetchDifficulties(wanted))
        SkillLevelStore.recompute()
    }

    suspend fun refreshDifficulties(publicExerciseIDs: List<UUID>) {
        if (publicExerciseIDs.isEmpty()) return
        if (!apply(fetchDifficulties(publicExerciseIDs))) return
        SkillLevelStore.recompute()
    }

    private fun apply(fetched: Map<UUID, Double>): Boolean {
        var changed = false
        val map = counts.difficulties.toMutableMap()
        for ((id, value) in fetched) {
            if (map[id] != value) {
                map[id] = value
                changed = true
            }
        }
        if (changed) {
            counts.difficulties = map
            persistDifficulties()
        }
        return changed
    }

    private suspend fun fetchDifficulties(ids: List<UUID>): Map<UUID, Double> = coroutineScope {
        val iterator = ids.iterator()
        val lock = Mutex()
        val fetched = HashMap<UUID, Double>()
        (0 until difficultyFetchWidth).map {
            async {
                while (true) {
                    val id = lock.withLock { if (iterator.hasNext()) iterator.next() else null } ?: break
                    val value = fetchDifficulty(id)
                    if (value != null) lock.withLock { fetched[id] = value }
                }
            }
        }.awaitAll()
        fetched
    }

    fun toggleLike(publicExerciseID: UUID) {
        val liked = publicExerciseID !in counts.likedExerciseIDs
        val generation = (likeGenerations[publicExerciseID] ?: 0) + 1
        likeGenerations[publicExerciseID] = generation
        pendingLikes += publicExerciseID
        applyLike(liked, publicExerciseID)
        AppScope.launch {
            persistCounts()
            saveProfileSets()
            settleLike(liked, publicExerciseID, generation)
        }
    }

    private fun applyLike(liked: Boolean, id: UUID) {
        counts.likedExerciseIDs = if (liked) counts.likedExerciseIDs + id else counts.likedExerciseIDs - id
        counts.likeCounts = counts.likeCounts + (id to maxOf(0, (counts.likeCounts[id] ?: 0) + if (liked) 1 else -1))
    }

    private suspend fun settleLike(liked: Boolean, id: UUID, generation: Int) {
        val posted = if (liked) postEvent(UserEventType.AddLike, id) else deleteLike(id)
        if (likeGenerations[id] != generation) return
        if (!posted) {
            pendingLikes -= id
            applyLike(!liked, id)
            persistCounts()
            saveProfileSets()
            return
        }
        val summary = fetchEventSummary(id)
        if (likeGenerations[id] != generation) return
        pendingLikes -= id
        summary?.let { applySummary(id, it) }
    }

    private suspend fun deleteLike(id: UUID): Boolean {
        val exerciseID = id.lower
        val userID = PublicIdentifier.user
        val likes = ServerDelete.events(userID, exerciseID, UserEventType.AddLike)
        val removals = ServerDelete.events(userID, exerciseID, UserEventType.RemoveLike)
        return likes && removals
    }

    fun deletePlayEvents(exerciseIDs: List<UUID>) {
        if (exerciseIDs.isEmpty()) return
        // A bundled exercise's runs can sit under two ids: the shared one, for runs sung as
        // it ships, and this install's own, for runs sung after the user edited it.
        val publicIDs = exerciseIDs.flatMap { id ->
            if (ExerciseStore.isBundled(id)) listOf(PublicIdentifier.exercise(id), PublicIdentifier.editedBundledExercise(id))
            else listOf(PublicIdentifier.exercise(id))
        }
        counts.playCounts = counts.playCounts - publicIDs.toSet()
        persistCounts()
        AppScope.launch {
            val userID = PublicIdentifier.user
            for (id in publicIDs) ServerDelete.events(userID, id.lower, UserEventType.AddPlay)
        }
    }

    fun registerDownload(publicExerciseID: UUID) {
        if (publicExerciseID in counts.downloadedExerciseIDs) return
        counts.downloadedExerciseIDs = counts.downloadedExerciseIDs + publicExerciseID
        counts.downloadCounts = counts.downloadCounts + (publicExerciseID to (counts.downloadCounts[publicExerciseID] ?: 0) + 1)
        persistCounts()
        saveProfileSets()
        AppScope.launch { postEvent(UserEventType.AddDownload, publicExerciseID) }
    }

    // MARK: - Estimated difficulty

    /** Estimates an exercise's difficulty from its notes. A bundled exercise is left out
     *  while it is the way it ships; once edited, it is rated under an id of this
     *  install's own and estimated like any other exercise. */
    fun seedDifficulty(exerciseID: UUID) {
        if (ExerciseStore.isBundled(exerciseID) && !ExerciseStore.isBundledEdited(exerciseID)) return
        val exercise = ExerciseStore.exercise(exerciseID) ?: return
        val rating = ExerciseDifficulty.rating(exercise, ExerciseStore.notes(exerciseID)) ?: return
        val score = ExerciseDifficulty.expectedScore(rating)
        val publicExerciseID = seedID(exerciseID)
        inheritedDifficultyEstimates[exerciseID]?.let { inherited ->
            if (inherited == score) return
            inheritedDifficultyEstimates.remove(exerciseID)
            persistDifficultySeeds()
        }
        val estimated = exerciseID in seededDifficultyIDs
        if (estimated && seededDifficultyScores[exerciseID] == score) return
        if (!estimated && counts.difficulties[publicExerciseID] != null) return

        val replaced = seededDifficultyScores[exerciseID]?.toDouble()
        seededDifficultyIDs += exerciseID
        seededDifficultyScores[exerciseID] = score
        pendingDifficultySeeds[exerciseID] = score
        persistDifficultySeeds()

        val cached = counts.difficulties[publicExerciseID]
        if (cached == null || cached == replaced) {
            counts.difficulties = counts.difficulties + (publicExerciseID to score.toDouble())
            persistDifficulties()
            SkillLevelStore.recompute()
        }
        AppScope.launch { uploadDifficultySeeds() }
    }

    private suspend fun uploadDifficultySeeds() {
        seedUploadRequested = true
        if (isUploadingSeeds) return
        isUploadingSeeds = true
        try {
            while (seedUploadRequested) {
                seedUploadRequested = false
                for ((exerciseID, score) in HashMap(pendingDifficultySeeds)) {
                    val publicExerciseID = seedID(exerciseID)
                    val entityID = publicExerciseID.lower
                    var posted = true
                    for (userID in seedUserIDs) {
                        val cleared = ServerDelete.events(userID, entityID, UserEventType.AddPlay)
                        val wrote = postEvent(UserEventType.AddPlay, publicExerciseID, userID, score)
                        posted = posted && cleared && wrote
                    }
                    if (!posted || pendingDifficultySeeds[exerciseID] != score) continue
                    pendingDifficultySeeds.remove(exerciseID)
                    persistDifficultySeeds()
                }
            }
        } finally {
            isUploadingSeeds = false
        }
    }

    /** The public id an exercise's estimate rows are posted under: its own, or for a
     *  bundled exercise always the edited one, so an estimate still pending when it is put
     *  back the way it ships never reaches the id everyone shares. */
    private fun seedID(exerciseID: UUID): UUID =
        if (ExerciseStore.isBundled(exerciseID)) PublicIdentifier.editedBundledExercise(exerciseID)
        else PublicIdentifier.exercise(exerciseID)

    /** Estimates every edited bundled exercise, at launch: the edits that never went
     *  through the settings screen or the editor (restored, imported, or made before). */
    private fun seedEditedBundledDifficulties() {
        for (id in ExerciseStore.editedBundledIDs) seedDifficulty(id)
    }

    fun inheritDifficulty(copyID: UUID, publicSourceID: UUID) {
        val copy = ExerciseStore.exercise(copyID) ?: return
        val rating = ExerciseDifficulty.rating(copy, ExerciseStore.notes(copyID)) ?: return
        val estimate = ExerciseDifficulty.expectedScore(rating)
        counts.difficulties[publicSourceID]?.let { inherit(it, copyID, estimate) }
        AppScope.launch {
            val fetched = fetchDifficulty(publicSourceID)
            if (fetched != null) {
                inherit(fetched, copyID, estimate)
            } else if (counts.difficulties[publicSourceID] == null) {
                seedDifficulty(copyID)
                return@launch
            }
            uploadDifficultySeeds()
        }
    }

    private fun inherit(difficulty: Double, copyID: UUID, estimate: Int) {
        val score = Math.round(difficulty).toInt()
        if (copyID in seededDifficultyIDs) {
            if (inheritedDifficultyEstimates[copyID] == null || seededDifficultyScores[copyID] == score) return
        }
        seededDifficultyIDs += copyID
        seededDifficultyScores[copyID] = score
        pendingDifficultySeeds[copyID] = score
        inheritedDifficultyEstimates[copyID] = estimate
        persistDifficultySeeds()
        counts.difficulties = counts.difficulties + (PublicIdentifier.exercise(copyID) to score.toDouble())
        persistDifficulties()
        SkillLevelStore.recompute()
    }

    fun registerPlay(publicExerciseID: UUID, score: Int) {
        if (score <= 0) return
        counts.playCounts = counts.playCounts + (publicExerciseID to (counts.playCounts[publicExerciseID] ?: 0) + 1)
        persistCounts()
        AppScope.launch { postEvent(UserEventType.AddPlay, publicExerciseID, customValue = score) }
    }

    private suspend fun postEvent(event: UserEventType, publicExerciseID: UUID,
                                  userID: String = PublicIdentifier.user, customValue: Int? = null): Boolean {
        val exerciseID = publicExerciseID.lower
        val query = customValue?.let { listOf("customValue" to it.toString()) } ?: emptyList()
        val response = Server.post(Server.url("user-event/$userID/$exerciseID/${event.raw}", query)) ?: return false
        if (!response.isSuccess) {
            Log.w("CommunitySync", "${event.raw} on $exerciseID failed with status ${response.status}")
            return false
        }
        return true
    }

    // MARK: - Persistence

    private fun persistCounts() {
        fun store(map: Map<UUID, Int>, key: String) =
            Defaults.setElement(key, JsonObject(map.entries.associate { it.key.lower to JsonPrimitive(it.value) }))
        store(counts.likeCounts, likeCountsKey)
        store(counts.downloadCounts, downloadCountsKey)
        store(counts.playCounts, playCountsKey)
    }

    private fun persistDifficulties() {
        Defaults.setElement(difficultiesKey,
            JsonObject(counts.difficulties.entries.associate { it.key.lower to JsonPrimitive(it.value) }))
    }

    private fun persistDifficultySeeds() {
        Defaults.setStringList(seededDifficultyIDsKey, seededDifficultyIDs.map { it.lower }.sorted())
        fun store(map: Map<UUID, Int>, key: String) =
            Defaults.setElement(key, JsonObject(map.entries.associate { it.key.lower to JsonPrimitive(it.value) }))
        store(seededDifficultyScores, seededDifficultyScoresKey)
        store(pendingDifficultySeeds, pendingDifficultySeedsKey)
        store(inheritedDifficultyEstimates, inheritedDifficultyEstimatesKey)
    }

    private fun persistShareDates() {
        Defaults.setElement(shareDatesKey, JsonObject(shareDates.entries.associate { it.key.lower to JsonPrimitive(it.value) }))
    }

    private fun saveProfileSets() {
        val profile = UserProfile.load().copy(
            likedExercises = counts.likedExerciseIDs.map { it.lower }.sorted(),
            downloadedExercises = counts.downloadedExerciseIDs.map { it.lower }.sorted(),
        )
        profile.save()
        ProfileSync.scheduleUpload()
    }

    fun rememberFetchedNames(names: Map<String, String>) {
        if (names.isEmpty()) return
        uploaderNames.putAll(names)
    }

    private fun rememberOwnName(name: String, userID: String) {
        if (name.isEmpty()) return
        uploaderNames[userID] = name
        list.relabel(mapOf(userID to name))
    }

    @Serializable
    private data class EventSummary(val totalLikes: Int = 0, val totalDownloads: Int = 0, val totalPlays: Int = 0)

    @Serializable
    private data class EventAverage(val calculatedValue: Double? = null)

    private suspend fun fetchEventSummary(id: UUID): EventSummary? {
        val response = Server.get(Server.url("event-summary/${id.lower}")) ?: return null
        if (!response.isSuccess) return null
        return runCatching { AppJson.decodeFromString(EventSummary.serializer(), response.text) }.getOrNull()
    }

    private suspend fun fetchDifficulty(publicExerciseID: UUID): Double? {
        val response = Server.get(Server.url("event-average/${publicExerciseID.lower}/EXERCISE_DIFFICULTY")) ?: return null
        if (!response.isSuccess) return null
        return runCatching { AppJson.decodeFromString(EventAverage.serializer(), response.text) }.getOrNull()?.calculatedValue
    }

    /** One document per record; tombstones and documents that fail to decode are skipped. */
    fun decodeDocs(records: List<PersistRecord>): List<FetchedDoc> {
        val docs = ArrayList<FetchedDoc>(records.size)
        for (record in records) {
            val source = record.jsonData.hashCode()
            val cached = decodedDocs[record.entityId]
            if (cached != null && cached.first == source) {
                docs += FetchedDoc(cached.second, source)
                continue
            }
            // A document bigger than any this app could write isn't decoded at all.
            if (record.jsonData.length > maxSharedExerciseBytes) continue
            val doc = runCatching { SharedExerciseDoc.fromJson(AppJson.parseToJsonElement(record.jsonData).jsonObject) }
                .getOrNull()?.withinLimits() ?: continue
            decodedDocs[record.entityId] = source to doc
            docs += FetchedDoc(doc, source)
        }
        return docs
    }

    /** Turns a feed's documents into the exercises it lists, caching their patterns. */
    fun applyFetched(docs: List<FetchedDoc>, entityIDs: Set<String>, isComplete: Boolean): Pair<List<Exercise>, Map<UUID, String>> {
        val seen = HashSet<UUID>()
        val fetched = ArrayList<Exercise>()
        val cachedIDs = ArrayList<String>()
        val uploaders = HashMap<UUID, String>()
        val likes = HashMap<UUID, Int>()
        val downloads = HashMap<UUID, Int>()
        val plays = HashMap<UUID, Int>()
        val dates = HashMap<UUID, Double>()
        for (fetchedDoc in docs) {
            val doc = fetchedDoc.doc
            var exercise = doc.exercise ?: continue
            if (exercise.visibility != ExerciseVisibility.Public || !seen.add(exercise.id)) continue
            uploaderNames[doc.userID]?.let { exercise = exercise.copy(uploaderName = it) }
            uploaders[exercise.id] = doc.userID
            fetched += exercise
            fetchedExercises[exercise.id] = exercise
            fetchedUploaderIDs[exercise.id] = doc.userID
            counts.likeCounts[exercise.id]?.let { likes[exercise.id] = it }
            counts.downloadCounts[exercise.id]?.let { downloads[exercise.id] = it }
            counts.playCounts[exercise.id]?.let { plays[exercise.id] = it }
            doc.createdAt?.let { dates[exercise.id] = it }
            cachedIDs += exercise.id.upper
            if (cachedPatternSources[exercise.id] == fetchedDoc.source) continue
            ExerciseStore.setNotes(doc.midi, exercise.id)
            val texts = doc.texts
            if (texts != null) ExerciseStore.setTexts(texts, exercise.id) else Defaults.remove(ExerciseStore.midiTextKey(exercise.id))
            val ghosts = doc.ghosts
            if (ghosts != null) ExerciseStore.setGhosts(ghosts, exercise.id) else Defaults.remove(ExerciseStore.midiGhostKey(exercise.id))
            cachedPatternSources[exercise.id] = fetchedDoc.source
        }
        val cached = (Defaults.stringList(cachedPatternIDsKey) ?: emptyList()).toSet()
        if (isComplete) {
            for (idString in cached - cachedIDs.toSet()) {
                val id = parseUUID(idString) ?: continue
                Defaults.remove(ExerciseStore.midiKey(id))
                Defaults.remove(ExerciseStore.midiTextKey(id))
                Defaults.remove(ExerciseStore.midiGhostKey(id))
                cachedPatternSources.remove(id)
            }
            Defaults.setStringList(cachedPatternIDsKey, cachedIDs)
            decodedDocs.keys.retainAll(entityIDs)
            counts.likeCounts = likes
            counts.downloadCounts = downloads
            counts.playCounts = plays
        } else {
            Defaults.setStringList(cachedPatternIDsKey, (cached + cachedIDs).sorted())
        }
        shareDates = shareDates + dates
        hasFetched = true
        persistCounts()
        persistShareDates()
        return fetched to uploaders
    }
}
