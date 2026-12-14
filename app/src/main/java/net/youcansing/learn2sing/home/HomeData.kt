package net.youcansing.learn2sing.home

import android.content.Context
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import net.youcansing.learn2sing.community.CommunityFeed
import net.youcansing.learn2sing.community.CommunitySort
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.community.PersistRecord
import net.youcansing.learn2sing.community.PublicIdentifier
import net.youcansing.learn2sing.core.AppJson
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.encodeSorted
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.RecommendationDifficulty
import net.youcansing.learn2sing.model.UUIDSerializer
import net.youcansing.learn2sing.profile.BlockedUsers
import net.youcansing.learn2sing.profile.ProfileSync
import net.youcansing.learn2sing.progress.SkillLevel
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// MARK: - Book lessons

@Serializable
data class BookLessonSource(val kind: String, val title: String, val url: String) {
    val isShareAlike: Boolean get() = kind != "nidcd"
}

@Serializable
data class BookLesson(
    val id: String,
    val topic: String,
    val title: String,
    val paragraphs: List<String>,
    val sources: List<BookLessonSource>,
)

@Serializable
data class BookLessonTopic(val id: String, val name: String)

@Serializable
data class BookLessonLibrary(
    val topics: List<BookLessonTopic> = emptyList(),
    val lessons: List<BookLesson> = emptyList(),
    val recommendedOrder: List<String> = emptyList(),
) {
    val ordered: List<BookLesson> by lazy {
        recommendedOrder.mapNotNull { lesson(it) } + lessons.filter { it.id !in recommendedOrder }
    }

    fun lesson(id: String): BookLesson? = lessons.firstOrNull { it.id == id }
    fun topic(id: String): BookLessonTopic? = topics.firstOrNull { it.id == id }
    fun lessons(topic: String): List<BookLesson> = ordered.filter { it.topic == topic }

    companion object {
        var shared = BookLessonLibrary()
            private set

        fun init(context: Context) {
            shared = runCatching {
                val text = context.assets.open("bundled/BookLessons.json").bufferedReader().use { it.readText() }
                AppJson.decodeFromString(serializer(), text)
            }.getOrDefault(BookLessonLibrary())
        }
    }
}

/** Which lessons the user has finished; once all are, the round starts over. */
object BookLessonProgress {
    private const val finishedKey = "finishedBookLessons"

    var finished by mutableStateOf<List<String>>(emptyList())
        private set

    private val library get() = BookLessonLibrary.shared

    fun init() {
        finished = Defaults.stringList(finishedKey) ?: emptyList()
    }

    fun isFinished(id: String) = id in finished

    val finishedCount: Int get() = library.lessons.count { it.id in finished }

    val unfinished: List<BookLesson>
        get() {
            val left = library.ordered.filter { it.id !in finished }
            return left.ifEmpty { library.ordered }
        }

    val recommended: BookLesson? get() = unfinished.firstOrNull()

    fun markFinished(id: String) {
        if (library.lesson(id) == null || id in finished) return
        finished = finished + id
        startNextRoundIfComplete()
        save()
    }

    fun clear() {
        if (finished.isEmpty()) return
        finished = emptyList()
        save()
    }

    fun merge(restored: List<String>) {
        val missing = restored.filter { library.lesson(it) != null && it !in finished }
        if (missing.isEmpty()) return
        finished = finished + missing
        startNextRoundIfComplete()
        save()
    }

    private fun startNextRoundIfComplete() {
        if (library.lessons.isEmpty() || !library.lessons.all { it.id in finished }) return
        finished = emptyList()
    }

    private fun save() {
        Defaults.setStringList(finishedKey, finished)
        ProfileSync.scheduleUpload()
    }
}

// MARK: - Recommendation queue

/**
 * The batch of recommended exercises the user is working through, held for twenty
 * minutes after they leave it so coming back finds the same batch. Changing how long a
 * day is, the scale limit or the difficulty range lets go of it once it is closed, and so
 * does taking one of its exercises off the whitelist.
 *
 * A batch the queue screen's time button put together to fill a time of its own keeps
 * that time for as long as it is held. It also remembers which of its exercises have been
 * sung through from it, which the queue screen checks off; every new batch starts with none.
 */
object RecommendationQueue {
    const val holdDurationSeconds = 20 * 60.0
    private const val storageKey = "heldRecommendation"

    var order by mutableStateOf<List<UUID>>(emptyList())
        private set

    /** The exercises of the batch played through to the end from "Recommended". */
    var sung by mutableStateOf<Set<UUID>>(emptySet())
        private set

    /** The time the queue screen's time button put the batch together to fill, in
     *  minutes, or null for a batch filling the daily practice time. */
    var targetMinutes by mutableStateOf<Int?>(null)
        private set

    private var isOpen = false
    private var closedAt: Double? = null
    private var leftForegroundAt: Double? = null
    private var minutes = 0
    private var limitScales = false
    /** The difficulty range as the setting stood, not the difficulties Auto works out of
     *  it: those move with the singer's level, which is no reason to let go of a batch. */
    private var difficulty: RecommendationDifficulty = RecommendationDifficulty.Auto
    private var expiry: Job? = null

    /** The time the batch was put together to fill, in minutes. */
    val drawnMinutes: Int get() = targetMinutes ?: minutes

    @Serializable
    private data class Stored(
        val order: List<@Serializable(with = UUIDSerializer::class) UUID> = emptyList(),
        val isOpen: Boolean = false,
        val closedAt: Double? = null,
        val leftForegroundAt: Double? = null,
        val minutes: Int = 0,
        val limitScales: Boolean = false,
        val targetMinutes: Int? = null,
        val sung: List<@Serializable(with = UUIDSerializer::class) UUID>? = null,
        val difficultyLowest: Int? = null,
        val difficultyHighest: Int? = null,
    ) {
        val storedDifficulty: RecommendationDifficulty
            get() = if (difficultyLowest != null && difficultyHighest != null)
                RecommendationDifficulty.Custom(difficultyLowest, difficultyHighest) else RecommendationDifficulty.Auto
    }

    private fun now() = System.currentTimeMillis() / 1000.0

    fun init() {
        Defaults.string(storageKey)?.let { text ->
            runCatching { AppJson.decodeFromString(Stored.serializer(), text) }.getOrNull()?.let {
                order = it.order
                isOpen = it.isOpen
                closedAt = it.closedAt
                leftForegroundAt = it.leftForegroundAt
                minutes = it.minutes
                limitScales = it.limitScales
                difficulty = it.storedDifficulty
                targetMinutes = it.targetMinutes
                sung = it.sung?.toSet() ?: emptySet()
            }
        }
        if (isOpen || leftForegroundAt != null) {
            if (isOpen) {
                isOpen = false
                closedAt = leftForegroundAt ?: now()
            }
            leftForegroundAt = null
            save()
        }
        scheduleExpiry()
    }

    fun reorder(newOrder: List<UUID>) {
        order = newOrder
        save()
    }

    fun held(minutes: Int, limitScales: Boolean, difficulty: RecommendationDifficulty, whitelist: Set<UUID>): List<UUID>? {
        if (order.isEmpty()) return null
        if (isOpen) return order
        val closedAt = closedAt ?: return null
        if (now() >= closedAt + holdDurationSeconds || minutes != this.minutes ||
            limitScales != this.limitScales || difficulty != this.difficulty || !order.all { it in whitelist }) return null
        return order
    }

    /**
     * Hold on to `batch`, drawn under `minutes`, `limitScales` and `difficulty` and put
     * together to fill `targetMinutes` (null: `minutes` itself). `isNew` is false only
     * for the batch already held, opened again, which keeps what has been sung of it.
     */
    fun hold(batch: List<UUID>, minutes: Int, limitScales: Boolean, difficulty: RecommendationDifficulty,
             targetMinutes: Int?, isNew: Boolean) {
        this.minutes = minutes
        this.limitScales = limitScales
        this.difficulty = difficulty
        this.targetMinutes = targetMinutes
        if (isNew) sung = emptySet()
        if (order != batch) order = batch
        save()
    }

    /** A run of `id` played through to the end from a screen opened from "Recommended":
     *  checked off on the queue screen, if it is in the batch. */
    fun markSung(id: UUID) {
        if (id !in order || id in sung) return
        sung = sung + id
        save()
    }

    fun setOpen(open: Boolean) {
        if (open == isOpen) return
        isOpen = open
        closedAt = if (open) null else now()
        save()
        scheduleExpiry()
    }

    fun forget() {
        isOpen = false
        closedAt = null
        order = emptyList()
        targetMinutes = null
        sung = emptySet()
        save()
        scheduleExpiry()
    }

    fun leftForeground() {
        if (!isOpen || leftForegroundAt != null) return
        leftForegroundAt = now()
        save()
    }

    fun becameActive() {
        if (leftForegroundAt != null) {
            leftForegroundAt = null
            save()
        }
        expireIfDue()
    }

    private fun scheduleExpiry() {
        expiry?.cancel()
        val closedAt = closedAt
        if (isOpen || closedAt == null || order.isEmpty()) return
        val due = closedAt + holdDurationSeconds
        expiry = AppScope.launch {
            delay(max(0.0, (due - now()) * 1000).toLong())
            expireIfDue()
        }
    }

    private fun expireIfDue() {
        val closedAt = closedAt
        if (isOpen || closedAt == null || order.isEmpty() || now() < closedAt + holdDurationSeconds) return
        this.closedAt = null
        order = emptyList()
        targetMinutes = null
        sung = emptySet()
        save()
    }

    private fun save() {
        Defaults.set(storageKey, encodeSorted(Stored.serializer(),
            Stored(order, isOpen, closedAt, leftForegroundAt, minutes, limitScales, targetMinutes,
                sung.takeIf { it.isNotEmpty() }?.sortedBy { it.toString().uppercase() },
                (difficulty as? RecommendationDifficulty.Custom)?.lowest,
                (difficulty as? RecommendationDifficulty.Custom)?.highest)))
    }
}

// MARK: - New for You

/** Community exercises by other users, picked near the user's skill level for the Home
 *  tab's "New for You" category. */
object NewForYouFeed {
    const val pageCount = 2
    val candidateTarget = pageCount * CommunityFeed.pageSize
    const val countKey = "newForYouCount"
    const val defaultCount = 3
    val countRange = 1..25
    private const val minimumSpinnerMs = 500L

    val count: Int get() = clamped(Defaults.int(countKey) ?: defaultCount)

    fun clamped(count: Int): Int = min(max(count, countRange.first), countRange.last)

    private var fetchedCandidates by mutableStateOf<List<Exercise>>(emptyList())

    val candidates: List<Exercise> by derivedStateOf {
        val blocked = BlockedUsers.ids
        if (blocked.isEmpty()) fetchedCandidates
        else fetchedCandidates.filter { e -> CommunitySync.uploaderID(e.id)?.let { it !in blocked } ?: true }
    }

    var isFetching by mutableStateOf(false)
        private set
    var hasLoaded by mutableStateOf(false)
        private set
    var didFail by mutableStateOf(false)
        private set

    suspend fun refreshIfNeeded() {
        if (hasLoaded || isFetching) return
        refresh()
    }

    /**
     * The fetch belongs to the feed, not to the screen that asked for it: it runs in the app's
     * scope, so leaving Home mid-fetch doesn't cut it off with the feed still marked as fetching.
     */
    suspend fun refresh() {
        AppScope.async { performRefresh() }.await()
    }

    private suspend fun performRefresh() {
        if (isFetching) return
        isFetching = true
        didFail = false
        val started = System.currentTimeMillis()
        val fetched = fetchCandidates()
        val remaining = minimumSpinnerMs - (System.currentTimeMillis() - started)
        if (remaining > 0) delay(remaining)
        if (fetched != null) {
            fetchedCandidates = fetched
            hasLoaded = true
        }
        isFetching = false
        didFail = fetched == null
    }

    private suspend fun fetchCandidates(): List<Exercise>? {
        val mine = PublicIdentifier.user
        val query = listOf("userId" to mine)
        var records = readPages(CommunitySort.Hot, emptyList(), query) ?: return null
        val topUp = CommunitySort.Hot.topUpSort
        if (records.size < candidateTarget && topUp != null) {
            records = readPages(topUp, records, query) ?: return null
        }
        val entityIDs = records.map { it.entityId }.toSet()
        CommunitySync.rememberFetchedNames(CommunityFeed.publicNames(records))
        val docs = CommunitySync.decodeDocs(records).filter { it.doc.userID != mine }
        val (exercises, _) = CommunitySync.applyFetched(docs, entityIDs, isComplete = false)
        val unrated = exercises.map { it.id }.filter { CommunitySync.counts.difficulties[it] == null }
        CommunitySync.refreshDifficulties(unrated)
        return exercises
    }

    private suspend fun readPages(sort: CommunitySort, earlier: List<PersistRecord>,
                                  query: List<Pair<String, String>>): List<PersistRecord>? {
        val records = earlier.toMutableList()
        val entityIDs = records.map { it.entityId }.toHashSet()
        val mine = PublicIdentifier.user
        val sortBy = sort.serverSortBy.toMutableList()
        var page = 0
        while (page < pageCount && records.size < candidateTarget) {
            val sortKey = sortBy.firstOrNull() ?: return null
            when (val result = CommunityFeed.fetchPage(CommunitySync.sharedExerciseType, sortKey,
                sort.serverSortDirection(false), page, query)) {
                is CommunityFeed.PageResult.Failed -> return null
                is CommunityFeed.PageResult.UnknownSortKey -> {
                    if (sortBy.size <= 1) return null
                    sortBy.removeAt(0)
                }
                is CommunityFeed.PageResult.Page -> {
                    for (record in result.records) {
                        if (record.customId1 == mine || !entityIDs.add(record.entityId)) continue
                        records += record
                    }
                    if (result.isLast) return records
                    page += 1
                }
            }
        }
        return records
    }

    fun exercises(level: Double, count: Int): List<Exercise> {
        val n = clamped(count)
        val difficulties = CommunitySync.counts.difficulties
        val list = candidates
        val rated = ArrayList<Pair<Int, Double>>()
        val unrated = ArrayList<Int>()
        list.forEachIndexed { rank, exercise ->
            val difficulty = difficulties[exercise.id]
            if (difficulty == null) unrated += rank
            else rated += rank to abs(SkillLevel.hardness(difficulty) - level)
        }
        rated.sortWith(compareBy<Pair<Int, Double>> { it.second }.thenBy { it.first })
        val picked = rated.take(n).map { it.first }.toMutableList()
        picked += unrated.take(n - picked.size)
        return picked.sorted().map { list[it] }
    }
}
