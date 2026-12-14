package net.youcansing.learn2sing.screens.community

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.community.CommunityFeed
import net.youcansing.learn2sing.community.CommunityFilter
import net.youcansing.learn2sing.community.CommunitySort
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.community.PublicProfileDoc
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.boolPref
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.profile.BlockedUsers
import net.youcansing.learn2sing.profile.ProfilePictureCodec
import net.youcansing.learn2sing.screens.CommunityRoot
import net.youcansing.learn2sing.screens.ExerciseRoute
import net.youcansing.learn2sing.screens.exercises.SearchField
import net.youcansing.learn2sing.screens.home.routesPopped
import net.youcansing.learn2sing.screens.playback.ExerciseIntroScreen
import net.youcansing.learn2sing.screens.playback.PlaybackScreen
import net.youcansing.learn2sing.screens.profile.ProfilePictureViewer
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.ui.CheckMenuItem
import net.youcansing.learn2sing.ui.ExerciseList
import net.youcansing.learn2sing.ui.ExerciseListRow
import net.youcansing.learn2sing.ui.ExerciseListSection
import net.youcansing.learn2sing.ui.FeedRetryIcon
import net.youcansing.learn2sing.ui.MenuDivider
import net.youcansing.learn2sing.ui.MenuSectionLabel
import net.youcansing.learn2sing.ui.NavStack
import net.youcansing.learn2sing.ui.Route
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.ui.symbol
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

object CommunityTab {
    val nav = NavStack(CommunityRoot)
    var playQueue: List<UUID> = emptyList()

    init {
        nav.listeners += { old, new -> routesPopped(old, new) }
    }

    fun download(exercise: Exercise) {
        val copy = ExerciseStore.downloadCopy(exercise)
        CommunitySync.registerDownload(exercise.id)
        CommunitySync.inheritDifficulty(copy.id, exercise.id)
    }

    fun nextExercise(after: UUID): UUID? {
        val index = playQueue.indexOf(after)
        if (index < 0) return null
        return playQueue.drop(index + 1).firstOrNull { CommunitySync.exercise(it) != null && !BlockedUsers.hides(it) }
    }

    fun dropBlockedRoutes() {
        nav.cutFrom { route ->
            when (route) {
                is ExerciseRoute.Play -> BlockedUsers.hides(route.id)
                is ExerciseRoute.Playback -> BlockedUsers.hides(route.id)
                is ExerciseRoute.User -> BlockedUsers.contains(route.id)
                else -> false
            }
        }
    }
}

@Composable
fun CommunityDestination(route: Route) {
    val nav = CommunityTab.nav
    when (route) {
        CommunityRoot -> CommunityScreen()
        is ExerciseRoute.Play -> CommunitySync.exercise(route.id)?.let { ex ->
            val uploader = CommunitySync.uploaderID(ex.id)
            ExerciseIntroScreen(
                ex, likeID = ex.id, uploaderName = ex.uploaderName,
                onSelectUploader = uploader?.let { { nav.push(ExerciseRoute.User(it, ex.uploaderName)) } },
                onDownload = { CommunityTab.download(ex) },
            ) { nav.push(ExerciseRoute.Playback(route.id)) }
        }
        is ExerciseRoute.Playback -> CommunitySync.exercise(route.id)?.let { ex ->
            PlaybackScreen(
                ex, onScoreExit = { nav.pop(2) },
                onScoreNext = CommunityTab.nextExercise(route.id)?.let { next -> { nav.replaceTop(ExerciseRoute.Play(next), popping = 1) } },
                onScoreDownload = { CommunityTab.download(ex) },
                communityID = ex.id,
            )
        }
        is ExerciseRoute.User -> CommunityUserProfileScreen(route.id, route.name) { id, listed ->
            CommunityTab.playQueue = listed
            nav.push(ExerciseRoute.Play(id))
        }
        else -> {}
    }
}

private fun folded(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)

private fun matches(text: String, query: String) = folded(text).contains(folded(query))

/** A stable row id for an uploader in the search results (FNV-1a of their public id):
 *  not from the username, which two uploaders can share, and two rows with one id would
 *  confuse the list. */
private fun userRowID(uploaderID: String): UUID {
    val bytes = ByteArray(16)
    var offset = 0
    for (seed in longArrayOf(-0x340d631b7bdddcdbL, -0x61c8864680b583ebL)) {
        var hash = seed
        for (byte in "community.user:$uploaderID".toByteArray()) {
            hash = (hash xor (byte.toLong() and 0xFF)) * 0x100000001b3L
        }
        for (k in 0 until 8) bytes[offset + k] = (hash ushr (56 - 8 * k)).toByte()
        offset += 8
    }
    val buffer = java.nio.ByteBuffer.wrap(bytes)
    return UUID(buffer.long, buffer.long)
}

/** Hands the search field's text to the feed 0.4 s after the typing stops. */
@Composable
private fun CommunitySearchTerm(text: String, list: CommunityFeed) {
    LaunchedEffect(text) {
        delay(400)
        list.setSearchTerm(text)
    }
}

@Composable
private fun CommunityScreen() {
    val nav = CommunityTab.nav
    val list = CommunitySync.list
    var searchText by rememberSaveable { mutableStateOf("") }
    val sortRaw by stringPref(CommunityFeed.sortKey, CommunitySort.Hot.raw)
    val reversedRaw by boolPref(CommunityFeed.reversedKey, false)
    val sort = CommunitySort.from(sortRaw) ?: CommunitySort.Hot
    val reversed = sort.isReversible && reversedRaw
    val query = searchText.trim()
    val isSearching = query.isNotEmpty()
    ExerciseStore.patternRevision
    val exercises = list.exercises

    fun rows(list: List<Exercise>) = list.map { ExerciseListRow(it, ExerciseStore.notes(it.id), uploaderName = it.uploaderName) }
    val users = HashMap<UUID, Pair<String, String>>()
    val sections: List<ExerciseListSection> = if (!isSearching) {
        val r = rows(exercises)
        if (r.isEmpty()) emptyList() else listOf(ExerciseListSection("", false, r.size, r))
    } else buildList {
        val uploaders = LinkedHashMap<String, String>()
        for (exercise in exercises) {
            if (exercise.uploaderName.isEmpty() || !matches(exercise.uploaderName, query)) continue
            val id = list.uploaderIDs[exercise.id] ?: continue
            uploaders[id] = exercise.uploaderName
        }
        if (uploaders.isNotEmpty()) {
            // By name, and by id where two share one, so those two don't trade places
            // from one keystroke to the next.
            val collator = java.text.Collator.getInstance()
            val userRows = uploaders.entries.sortedWith(compareBy<Map.Entry<String, String>, String>(collator) { it.value }.thenBy { it.key }).map { (id, name) ->
                val rowID = userRowID(id)
                users[rowID] = id to name
                ExerciseListRow(Exercise(id = rowID, name = name), emptyList())
            }
            add(ExerciseListSection("Users", false, userRows.size, userRows, showsCount = false, showsChevron = false, displayName = L("Users")))
        }
        val exerciseMatches = rows(exercises.filter { matches(it.name, query) || matches(it.details, query) })
        if (exerciseMatches.isNotEmpty()) add(ExerciseListSection("Exercises", false, exerciseMatches.size, exerciseMatches,
            showsCount = false, showsChevron = false, displayName = L("Exercises")))
    }

    LaunchedEffect(Unit) { list.refreshIfNeeded() }
    LaunchedEffect(isSearching) { list.setNeedsFullList(isSearching, CommunityFeed.FullListNeed.Search) }
    CommunitySearchTerm(searchText, list)
    var lastSort by remember { mutableStateOf(sort to reversed) }
    LaunchedEffect(sort, reversed) {
        if (lastSort != (sort to reversed)) {
            lastSort = sort to reversed
            list.refresh()
        }
    }
    LaunchedEffect(BlockedUsers.users) { CommunityTab.dropBlockedRoutes() }

    val searchField: LazyListScope.() -> Unit = {
        item(key = "search") { SearchField(searchText, { searchText = it }, L("Users, Exercises, Descriptions")) }
    }

    Screen(
        title = L("Community"),
        titleContent = {
            net.youcansing.learn2sing.ui.ReorderableTitle(L("Community"), false, net.youcansing.learn2sing.ui.TabTitleMenu(
                L("Profile Settings"), net.youcansing.learn2sing.screens.settings.SettingsScreenID.Profile,
                L("Opens a menu with your profile settings, where you choose the username, picture and description others see.")))
        },
        actions = {
            CommunityFilterMenu(list)
            CommunitySortMenu()
        },
    ) { padding ->
        // The empty state is the list's footer rather than a list of its own, so the search field
        // stays the same field while typing empties and refills the list.
        val isEmpty = sections.isEmpty()
        ExerciseList(
            sections = sections,
            contentPadding = padding,
            header = searchField,
            onSelect = { id, _ ->
                val uploader = users[id]
                if (uploader != null) nav.push(ExerciseRoute.User(uploader.first, uploader.second))
                else {
                    CommunityTab.playQueue = sections.flatMap { s -> s.items.map { it.id } }.filter { users[it] == null }
                    nav.push(ExerciseRoute.Play(id))
                }
            },
            // Resolved by the exercise, exactly as the intro screen's "Created by" line
            // is, rather than by the name on it: two uploaders can go by one name.
            onSelectUploader = { exerciseID ->
                val uploaderID = list.uploaderIDs[exerciseID] ?: CommunitySync.uploaderID(exerciseID)
                if (uploaderID != null) {
                    val name = list.exercises.firstOrNull { it.id == exerciseID }?.uploaderName ?: ""
                    nav.push(ExerciseRoute.User(uploaderID, name))
                }
            },
            onRefresh = { list.refresh() },
            onLoadMore = if (isSearching || isEmpty) null else ({ AppScope.launch { list.loadNextPage() } }),
            loadMoreThreshold = CommunityFeed.pageSize,
            showsLoadMoreSpinner = !isSearching && !isEmpty && list.hasMorePages,
            footer = if (isEmpty) communityEmptyState(list, searchText) {
                EmptyMessage(Icons.Filled.Groups, L("No Community Exercises"),
                    L("Public exercises shared by all users appear here. Pull down to refresh."))
            } else null,
        )
    }
}

@Composable
fun EmptyMessage(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, message: String,
                 action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, tint = palette.secondaryLabel, modifier = Modifier.size(48.dp))
        Text(title, style = TextStyles.title2, color = palette.label, textAlign = TextAlign.Center)
        Text(message, style = TextStyles.subheadline, color = palette.secondaryLabel, textAlign = TextAlign.Center)
        action?.let { TextButton(onClick = onAction) { Text(it, color = palette.accent) } }
    }
}

/** What an empty community list shows under its search field: no results, loading, a retry, or [empty]. */
private fun communityEmptyState(list: CommunityFeed, searchText: String,
                                empty: @Composable () -> Unit): LazyListScope.() -> Unit = {
    item(key = "empty-state") {
        Box(Modifier.fillMaxWidth().padding(top = 120.dp), contentAlignment = Alignment.Center) {
            when {
                searchText.isNotBlank() -> EmptyMessage(Icons.Filled.Search, L("No Results for “%s”", searchText.trim()),
                    L("Check the spelling or try a new search."))
                list.isFetching -> CircularProgressIndicator(Modifier.size(28.dp), color = palette.secondaryLabel)
                list.didFail -> Box(Modifier.clickable { AppScope.launch { list.refresh() } }.padding(16.dp)) {
                    FeedRetryIcon(L("The community list didn't load. Tap to try again."))
                }
                list.activeFilter != null -> EmptyMessage(Icons.Filled.FilterList, L("No Matching Exercises"),
                    L("No public exercise matches the selected filters."), L("Clear Filters")) { list.setFilter(null) }
                else -> empty()
            }
        }
    }
}

@Composable
private fun CommunityFilterMenu(list: CommunityFeed) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true },
            modifier = Modifier.explain(L("Narrows the list to the exercises you have liked, or to the ones you have not. The button is filled in while a filter is on."))) {
            Icon(if (list.activeFilter == null) Icons.Filled.FilterList else Icons.Filled.FilterAlt, L("Filter"))
        }
        DropdownMenu(open, { open = false }) {
            MenuSectionLabel(L("Likes"))
            CommunityFilter.entries.forEach { filter ->
                CheckMenuItem(filter.label, list.activeFilter == filter,
                    if (filter == CommunityFilter.Liked) Icons.Filled.FilterAlt else Icons.Filled.FilterList) {
                    list.setFilter(if (list.activeFilter == filter) null else filter)
                }
            }
            if (list.activeFilter != null) {
                MenuDivider()
                DropdownMenuItem(text = { Text(L("Clear Filters"), color = palette.destructive) },
                    leadingIcon = { Icon(Icons.Filled.Cancel, null, tint = palette.destructive) },
                    onClick = { list.setFilter(null); open = false })
            }
        }
    }
}

@Composable
private fun CommunitySortMenu() {
    var open by remember { mutableStateOf(false) }
    var sortRaw by stringPref(CommunityFeed.sortKey, CommunitySort.Hot.raw)
    var reversed by boolPref(CommunityFeed.reversedKey, false)
    val sort = CommunitySort.from(sortRaw) ?: CommunitySort.Hot
    val icons = mapOf(CommunitySort.Hot to "flame", CommunitySort.Newest to "clock", CommunitySort.RecentlyUpdated to "arrow.triangle.2.circlepath",
        CommunitySort.MostLiked to "heart", CommunitySort.MostPlayed to "play.circle", CommunitySort.MostDownloaded to "arrow.down.circle",
        CommunitySort.Alphabetical to "textformat.abc")
    Box {
        IconButton(onClick = { open = true },
            modifier = Modifier.explain(L("Sets the order the exercises come in. “Reverse Order” turns whichever order is picked around."))) {
            Icon(Icons.AutoMirrored.Filled.Sort, L("Sort"))
        }
        DropdownMenu(open, { open = false }) {
            MenuSectionLabel(L("Sort By"))
            CommunitySort.entries.forEach { option ->
                CheckMenuItem(option.label, option == sort, symbol(icons[option] ?: "")) { sortRaw = option.raw }
            }
            if (sort.isReversible) {
                MenuDivider()
                CheckMenuItem(L("Reverse Order"), reversed, Icons.Filled.SwapVert) { reversed = !reversed }
            }
        }
    }
}

/** One uploader's public exercises, with their picture and what they wrote about
 *  themselves above. */
@Composable
fun CommunityUserProfileScreen(uploaderID: String, username: String, onPlay: (UUID, List<UUID>) -> Unit) {
    val list = remember(uploaderID) { CommunitySync.profileFeed(uploaderID) }
    var searchText by rememberSaveable { mutableStateOf("") }
    var profile by remember { mutableStateOf<PublicProfileDoc?>(null) }
    var isReporting by remember { mutableStateOf(false) }
    val sortRaw by stringPref(CommunityFeed.sortKey, CommunitySort.Hot.raw)
    val reversedRaw by boolPref(CommunityFeed.reversedKey, false)
    val report = CommunityReport.Profile(uploaderID, username)
    ExerciseStore.patternRevision
    val rows = list.exercises.map { ExerciseListRow(it, ExerciseStore.notes(it.id)) }
    val sections = if (rows.isEmpty()) emptyList() else listOf(ExerciseListSection("", false, rows.size, rows))

    LaunchedEffect(Unit) { list.refreshIfNeeded() }
    LaunchedEffect(uploaderID) { profile = CommunitySync.publicProfile(uploaderID) }
    DisposableEffect(list) {
        list.setNeedsFullList(true, CommunityFeed.FullListNeed.Profile)
        onDispose { list.setNeedsFullList(false, CommunityFeed.FullListNeed.Profile) }
    }
    CommunitySearchTerm(searchText, list)
    var lastSort by remember { mutableStateOf(sortRaw to reversedRaw) }
    LaunchedEffect(sortRaw, reversedRaw) {
        if (lastSort != (sortRaw to reversedRaw)) {
            lastSort = sortRaw to reversedRaw
            list.refresh()
        }
    }

    val header: LazyListScope.() -> Unit = {
        item(key = "search") { SearchField(searchText, { searchText = it }, L("Exercises, Descriptions")) }
        if (searchText.isEmpty()) item(key = "profile") { CommunityProfileHeader(profile) }
    }

    Screen(
        title = username,
        actions = {
            if (!report.isOwn) {
                IconButton(onClick = { isReporting = true }, modifier = Modifier.explain(report.buttonHelp)) {
                    Icon(Icons.Filled.Flag, L("Report"))
                }
            }
            CommunityFilterMenu(list)
            CommunitySortMenu()
        },
    ) { padding ->
        val isEmpty = sections.isEmpty()
        ExerciseList(
            sections = sections,
            contentPadding = padding,
            header = header,
            onSelect = { id, _ -> onPlay(id, sections.flatMap { s -> s.items.map { it.id } }) },
            onRefresh = { list.refresh() },
            onLoadMore = if (isEmpty) null else ({ AppScope.launch { list.loadNextPage() } }),
            loadMoreThreshold = CommunityFeed.pageSize,
            footer = if (isEmpty) communityEmptyState(list, searchText) {
                EmptyMessage(Icons.Filled.AccountCircle, L("No Public Exercises"), L("%s has no public exercises right now.", username))
            } else null,
        )
    }
    if (isReporting) CommunityReportSheet(report) { isReporting = false }
}

@Composable
private fun CommunityProfileHeader(profile: PublicProfileDoc?) {
    val thumb = remember(profile?.picture?.thumb) { ProfilePictureCodec.image(profile?.picture?.thumb) }
    var expanded by remember { mutableStateOf<ImageBitmap?>(null) }
    val description = profile?.description?.trim() ?: ""
    val joined = profile?.joinedAt
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ProfileAvatar(thumb, 56.dp, Modifier
            .clickable(enabled = profile?.picture != null) { expanded = ProfilePictureCodec.image(profile?.picture?.full) }
            .explain(L("This user's picture. Tap it to see it at full size.")))
        Column(Modifier.weight(1f).explain(L("What this user wrote about themselves, and when they started using the app if they chose to show it.")),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (description.isNotEmpty()) Text(description, style = TextStyles.subheadline, color = palette.label)
            if (joined != null) {
                Text(L("Joined %s", net.youcansing.learn2sing.ui.relativeTime(joined)), style = TextStyles.footnote, color = palette.secondaryLabel)
            }
        }
    }
    expanded?.let { ProfilePictureViewer(it) { expanded = null } }
}

/** A round profile picture, or the empty person when there is none. */
@Composable
fun ProfileAvatar(image: ImageBitmap?, side: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(side).clip(CircleShape).background(palette.fill), contentAlignment = Alignment.Center) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Filled.AccountCircle, null, tint = palette.secondaryLabel, modifier = Modifier.fillMaxSize())
    }
}
