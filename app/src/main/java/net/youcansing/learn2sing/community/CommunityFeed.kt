package net.youcansing.learn2sing.community

import android.util.Log
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.profile.BlockedUsers
import net.youcansing.learn2sing.model.TextLimit
import net.youcansing.learn2sing.model.limited
import java.util.UUID

/** The order the Community tab's list is shown in. The sorting is the server's: the pick
 *  rides along on every fetch as `sortBy` / `sortDirection`. */
enum class CommunitySort(val raw: String) {
    Hot("hot"),
    Newest("newest"),
    RecentlyUpdated("recentlyUpdated"),
    MostLiked("mostLiked"),
    MostPlayed("mostPlayed"),
    MostDownloaded("mostDownloaded"),
    Alphabetical("alphabetical");

    val label: String
        get() = when (this) {
            Hot -> L("Hot")
            Newest -> L("Newest First")
            RecentlyUpdated -> L("Recently Updated")
            MostLiked -> L("Most Liked")
            MostPlayed -> L("Most Played")
            MostDownloaded -> L("Most Downloaded")
            Alphabetical -> L("Alphabetical")
        }

    /** The endpoint's `sortBy` values to try, most likely first. */
    val serverSortBy: List<String>
        get() = when (this) {
            Hot -> listOf("HOT")
            Newest -> listOf("CREATED_AT", "DATE_CREATED_AT")
            RecentlyUpdated -> listOf("UPDATED_AT", "DATE_UPDATED_AT")
            MostLiked -> listOf("LIKED")
            MostPlayed -> listOf("PLAYED")
            MostDownloaded -> listOf("DOWNLOADED")
            Alphabetical -> listOf("NAME")
        }

    fun serverSortDirection(reversed: Boolean): String {
        val flipped = reversed && isReversible
        return if (this == Alphabetical) (if (flipped) "DESC" else "ASC") else (if (flipped) "ASC" else "DESC")
    }

    val isReversible: Boolean get() = this != Hot

    /** `hot` only returns exercises with recent events, so it is topped up with the rest
     *  in this order. */
    val topUpSort: CommunitySort? get() = if (this == Hot) RecentlyUpdated else null

    companion object {
        fun from(raw: String?): CommunitySort? = entries.firstOrNull { it.raw == raw }
    }
}

enum class CommunityFilter(val raw: String, val serverValue: String) {
    Liked("liked", "LIKED"),
    NotLiked("notLiked", "NOT_LIKED");

    val label: String get() = if (this == Liked) L("Liked") else L("Not Liked")
}

/**
 * One list of community exercises read from the server: the query behind it, how far
 * through that query's pages it has read, and the exercises it has pulled down so far.
 * One for the Community tab (CommunitySync.list) and one per uploader profile.
 */
class CommunityFeed(val uploaderID: String?) {
    sealed class PageResult {
        class Page(val records: List<PersistRecord>, val isLast: Boolean) : PageResult()
        data object UnknownSortKey : PageResult()
        data object Failed : PageResult()
    }

    companion object {
        const val pageSize = 30
        private const val maxPages = 300
        const val sortKey = "communitySort"
        const val reversedKey = "communitySortReversed"
        private const val failedPageRetryDelayMs = 3000L

        private val currentSort: CommunitySort get() = CommunitySort.from(Defaults.string(sortKey)) ?: CommunitySort.Hot
        private val currentReversed: Boolean get() = currentSort.isReversible && (Defaults.bool(reversedKey) ?: false)

        fun publicNames(records: List<PersistRecord>): Map<String, String> {
            val names = HashMap<String, String>()
            for (record in records) {
                val userID = record.customId1 ?: continue
                val name = record.customName1 ?: continue
                if (name.isEmpty() || name == userID) continue
                // No longer than the profile screen lets a username be: it is drawn on
                // every row the uploader has.
                names[userID] = name.limited(TextLimit.username)
            }
            return names
        }

        suspend fun fetchPage(storageType: String, sortBy: String, sortDirection: String, page: Int,
                              extraQuery: List<Pair<String, String>>): PageResult {
            val url = Server.url("fetch-public/$storageType", extraQuery + listOf(
                "sortBy" to sortBy,
                "sortDirection" to sortDirection,
                "page" to page.toString(),
                "pageSize" to pageSize.toString(),
            ))
            // Read no further than a page could legitimately weigh: any of the documents on
            // it may have been posted by hand.
            val response = Server.get(url, Server.maxPageBytes) ?: return PageResult.Failed
            if (response.status == 400) return PageResult.UnknownSortKey
            if (!response.isSuccess) {
                Log.w("CommunityFeed", "fetch of $storageType page $page failed with status ${response.status}")
                return PageResult.Failed
            }
            val records = decodeRecords(response.text) ?: return PageResult.Failed
            return PageResult.Page(records.filter { it.storageType == storageType }, records.isEmpty())
        }
    }

    private val isWholeCommunity get() = uploaderID == null

    private var fetchedExercises by mutableStateOf<List<Exercise>>(emptyList())

    /** The fetched exercises less those of blocked users. */
    val exercises: List<Exercise> by derivedStateOf {
        val blocked = BlockedUsers.ids
        val all = fetchedExercises
        if (blocked.isEmpty()) all
        else all.filter { e -> uploaderIDs[e.id]?.let { it !in blocked } ?: true }
    }

    var isFetching by mutableStateOf(false)
        private set
    var didFail by mutableStateOf(false)
        private set
    var hasMorePages by mutableStateOf(false)
        private set
    var isLoadingPage by mutableStateOf(false)
        private set
    var activeFilter by mutableStateOf<CommunityFilter?>(null)
        private set
    var activeSearchTerm by mutableStateOf("")
        private set
    var uploaderIDs by mutableStateOf<Map<UUID, String>>(emptyMap())
        private set

    private var refreshGeneration = 0
    private var activeFetches = 0

    private class FeedStage(var sortBy: MutableList<String>, val sortDirection: String, var page: Int = 0)

    private class Feed(val query: List<Pair<String, String>>, val stages: List<FeedStage>, var stageIndex: Int = 0) {
        val isExhausted get() = stageIndex >= stages.size
        fun finishStage() { stageIndex += 1 }
    }

    private var feed: Feed? = null
        set(value) {
            field = value
            hasMorePages = value?.let { !it.isExhausted } ?: false
        }

    private fun feedChanged() { hasMorePages = feed?.let { !it.isExhausted } ?: false }

    private var loadedDocs = ArrayList<FetchedDoc>()
    private var loadedEntityIDs = HashSet<String>()
    private var lastPageFailure: Long? = null
    private var wantsAnotherPage = false
    enum class FullListNeed { Search, Profile }
    private val fullListNeeds = HashSet<FullListNeed>()
    private var isFullLoading = false

    suspend fun refreshIfNeeded() {
        if (feed != null) return
        refresh()
    }

    fun setFilter(filter: CommunityFilter?) {
        if (filter == activeFilter) return
        activeFilter = filter
        AppScope.launch { refresh() }
    }

    fun setSearchTerm(term: String) {
        val trimmed = term.trim()
        if (trimmed == activeSearchTerm) return
        activeSearchTerm = trimmed
        AppScope.launch { refresh() }
    }

    /** Runs in the app's scope, so a screen going away doesn't cut the fetch off half-way. */
    suspend fun refresh() {
        AppScope.async {
            performRefresh()
            loadPendingPage()
            AppScope.launch { continueFullLoad() }
        }.await()
    }

    private suspend fun performRefresh() {
        activeFetches += 1
        isFetching = true
        try {
            refreshGeneration += 1
            val generation = refreshGeneration
            val sort = currentSort
            val reversed = currentReversed
            val previousFeed = feed
            val previousDocs = loadedDocs
            val previousIDs = loadedEntityIDs
            lastPageFailure = null
            feed = makeFeed(sort, reversed)
            loadedDocs = ArrayList()
            loadedEntityIDs = HashSet()
            val records = nextRecords(generation)
            if (records == null) {
                if (generation == refreshGeneration) {
                    feed = previousFeed
                    loadedDocs = previousDocs
                    loadedEntityIDs = previousIDs
                    didFail = true
                }
                return
            }
            if (generation != refreshGeneration) return
            didFail = false
            append(records)
        } finally {
            activeFetches -= 1
            isFetching = activeFetches > 0
        }
    }

    private fun makeFeed(sort: CommunitySort, reversed: Boolean): Feed {
        val query = buildList {
            add("userId" to PublicIdentifier.user)
            uploaderID?.let { add("customId1" to it) }
            activeFilter?.let { add("filter" to it.serverValue) }
            if (activeSearchTerm.isNotEmpty()) add("searchTerm" to activeSearchTerm)
        }
        val ranked = FeedStage(sort.serverSortBy.toMutableList(), sort.serverSortDirection(reversed))
        val topUp = sort.topUpSort ?: return Feed(query, listOf(ranked))
        val leftovers = FeedStage(topUp.serverSortBy.toMutableList(), topUp.serverSortDirection(false))
        return Feed(query, listOf(ranked, leftovers))
    }

    private suspend fun nextRecords(generation: Int): List<PersistRecord>? {
        val new = ArrayList<PersistRecord>()
        while (new.size < pageSize) {
            if (generation != refreshGeneration || feed?.isExhausted != false) break
            val records = advanceFeed(generation) ?: return if (new.isEmpty()) null else new
            new += records
        }
        return new
    }

    private suspend fun advanceFeed(generation: Int): List<PersistRecord>? {
        val feed = feed ?: return emptyList()
        if (feed.isExhausted) return emptyList()
        val stage = feed.stages[feed.stageIndex]
        val sortKey = stage.sortBy.firstOrNull()
        if (sortKey == null || stage.page >= maxPages) {
            feed.finishStage()
            feedChanged()
            return emptyList()
        }
        val result = fetchPage(CommunitySync.sharedExerciseType, sortKey, stage.sortDirection, stage.page, feed.query)
        if (generation != refreshGeneration) return null
        return when (result) {
            is PageResult.Failed -> null
            is PageResult.UnknownSortKey -> {
                if (stage.sortBy.size <= 1) return null
                stage.sortBy.removeAt(0)
                emptyList()
            }
            is PageResult.Page -> {
                val listed = read(result.records)
                if (result.isLast) feed.finishStage() else stage.page += 1
                feedChanged()
                listed
            }
        }
    }

    private fun read(records: List<PersistRecord>): List<PersistRecord> {
        val new = records.filter { it.entityId !in loadedEntityIDs }
        loadedEntityIDs.addAll(new.map { it.entityId })
        return new
    }

    suspend fun loadNextPage() {
        val feed = feed ?: return
        if (feed.isExhausted) return
        if (isFetching) {
            wantsAnotherPage = true
            return
        }
        if (isLoadingPage) return
        lastPageFailure?.let { if (System.currentTimeMillis() - it < failedPageRetryDelayMs) return }
        isLoadingPage = true
        try {
            val generation = refreshGeneration
            val records = nextRecords(generation)
            lastPageFailure = if (records == null) System.currentTimeMillis() else null
            if (records == null || records.isEmpty() || generation != refreshGeneration) return
            append(records)
        } finally {
            isLoadingPage = false
            loadPendingPage()
        }
    }

    private fun loadPendingPage() {
        if (!wantsAnotherPage) return
        wantsAnotherPage = false
        AppScope.launch { loadNextPage() }
    }

    private fun append(records: List<PersistRecord>) {
        CommunitySync.rememberFetchedNames(publicNames(records))
        loadedDocs.addAll(CommunitySync.decodeDocs(records))
        val isComplete = isWholeCommunity && (feed?.isExhausted ?: false) &&
            activeFilter == null && activeSearchTerm.isEmpty()
        val (applied, uploaders) = CommunitySync.applyFetched(loadedDocs, loadedEntityIDs, isComplete)
        uploaderIDs = uploaders
        fetchedExercises = if (uploaderID != null) applied.filter { uploaders[it.id] == uploaderID } else applied
    }

    fun relabel(names: Map<String, String>) {
        var changed = false
        val relabelled = fetchedExercises.map { exercise ->
            val userID = uploaderIDs[exercise.id] ?: return@map exercise
            val name = names[userID] ?: return@map exercise
            if (exercise.uploaderName == name) return@map exercise
            changed = true
            exercise.copy(uploaderName = name)
        }
        if (changed) fetchedExercises = relabelled
    }

    fun setNeedsFullList(needed: Boolean, need: FullListNeed) {
        if (needed) {
            if (!fullListNeeds.add(need)) return
            AppScope.launch { continueFullLoad() }
        } else {
            fullListNeeds.remove(need)
        }
    }

    private suspend fun continueFullLoad() {
        if (fullListNeeds.isEmpty() || isFullLoading) return
        isFullLoading = true
        try {
            while (fullListNeeds.isNotEmpty() && !isFetching && feed?.isExhausted == false) {
                val loaded = loadedEntityIDs.size
                loadNextPage()
                if (loadedEntityIDs.size == loaded) return
            }
        } finally {
            isFullLoading = false
        }
    }
}
