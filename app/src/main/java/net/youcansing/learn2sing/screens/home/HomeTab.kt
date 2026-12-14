package net.youcansing.learn2sing.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.Schedule
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.model.RecommendationDifficulty
import net.youcansing.learn2sing.progress.RunSource
import net.youcansing.learn2sing.ui.Durations
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.boolPref
import net.youcansing.learn2sing.core.intPref
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.home.BookLessonLibrary
import net.youcansing.learn2sing.home.BookLessonProgress
import net.youcansing.learn2sing.home.NewForYouFeed
import net.youcansing.learn2sing.home.RecommendationQueue
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.RecommendedExercises
import net.youcansing.learn2sing.profile.BlockedUsers
import net.youcansing.learn2sing.progress.PracticeLog
import net.youcansing.learn2sing.progress.SkillLevelStore
import net.youcansing.learn2sing.screens.ExerciseRoute
import net.youcansing.learn2sing.screens.HomeRoot
import net.youcansing.learn2sing.screens.community.CommunityUserProfileScreen
import net.youcansing.learn2sing.screens.exercises.EditingScreen
import net.youcansing.learn2sing.screens.exercises.ExerciseSettingsScreen
import net.youcansing.learn2sing.screens.playback.ExerciseIntroScreen
import net.youcansing.learn2sing.screens.playback.PlaybackScreen
import net.youcansing.learn2sing.screens.settings.HomeTabSettingsScreen
import net.youcansing.learn2sing.screens.settings.DifficultyRangeScreen
import net.youcansing.learn2sing.store.ExerciseCategoryName
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.ui.DifficultyStars
import net.youcansing.learn2sing.ui.DragHandle
import net.youcansing.learn2sing.ui.ExerciseList
import net.youcansing.learn2sing.ui.ExerciseListRow
import net.youcansing.learn2sing.ui.ExerciseListSection
import net.youcansing.learn2sing.ui.ExerciseRowContent
import net.youcansing.learn2sing.ui.FormCell
import net.youcansing.learn2sing.ui.FormRow
import net.youcansing.learn2sing.ui.ConfirmDialog
import net.youcansing.learn2sing.ui.NavStack
import net.youcansing.learn2sing.ui.QueuePosition
import net.youcansing.learn2sing.ui.ReorderableTitle
import net.youcansing.learn2sing.ui.Route
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.ToastCenter
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.ui.rememberReorderState
import net.youcansing.learn2sing.ui.reorderableItems
import java.util.UUID

/** The Home tab's categories. The English names are their identity in storage. */
object HomeCategories {
    const val recent = "Recent"
    const val routines = "Routines"
    const val favourites = "Favorites"
    const val recommended = "Recommended"
    const val calendar = "Time Spent Singing"
    const val newForYou = "New for You"
    const val bookLessons = "Book Lessons"

    val all = listOf(recommended, newForYou, calendar, bookLessons, routines, favourites, recent)
    private val placedAfter = mapOf(bookLessons to calendar)
    private val renamed = mapOf("Calendar" to calendar, "Favourites" to favourites)

    val calendarRowID: UUID = UUID.fromString("CA1E4DA9-0000-4000-8000-000000000001")
    val recommendationRowID: UUID = UUID.fromString("2EC0DDED-0000-4000-8000-000000000002")
    val newForYouLoadingRowID: UUID = UUID.fromString("10AD1ED0-0000-4000-8000-000000000003")
    val newForYouRetryRowID: UUID = UUID.fromString("5E713D00-0000-4000-8000-000000000004")
    val bookLessonsRowID: UUID = UUID.fromString("B00C1E55-0000-4000-8000-000000000005")

    const val orderKey = "homeCategoryOrder"
    const val hiddenKey = "homeHiddenCategories"
    const val collapsedKey = "homeCollapsedCategories"

    fun parse(raw: String): List<String> {
        val stored = raw.split("\n").filter { it.isNotEmpty() }.map { renamed[it] ?: it }.filter { it in all }
        val order = (stored + all.filter { it !in stored }).toMutableList()
        for ((category, neighbour) in placedAfter) {
            if (category in stored) continue
            val from = order.indexOf(category)
            if (from < 0) continue
            order.removeAt(from)
            val neighbourIndex = order.indexOf(neighbour)
            order.add(if (neighbourIndex >= 0) neighbourIndex + 1 else from, category)
        }
        return order
    }

    fun raw(order: List<String>) = order.joinToString("\n")

    fun parseSet(raw: String): Set<String> =
        raw.split("\n").filter { it.isNotEmpty() }.map { renamed[it] ?: it }.toSet()

    /** The width-to-height ratio the Home cards share with the practice calendar. */
    const val cardAspectRatio = 3.4826f
}

/** The Home tab's navigation and the state its screens share across pushes. */
object HomeTab {
    val nav = NavStack(HomeRoot)

    var pendingNewRoutine by mutableStateOf<net.youcansing.learn2sing.model.Routine?>(null)
    var highlightedRoutineID by mutableStateOf<UUID?>(null)
    var routinePlayOrders by mutableStateOf<Map<UUID, List<UUID>>>(emptyMap())
    private var routineQueueSources = HashMap<UUID, List<UUID>>()
    var isPlayingRecommendedRow = false
    var playQueue: List<UUID> = emptyList()
    /** Where the exercises of `playQueue` are listed, which the score history notes
     *  beside a run started from one of them (see `RunSource`). */
    var playQueueSource: RunSource? = null

    /** Where the score history says a run started from a row of `category` came from:
     *  only the categories whose rows open the `Play` route are named. */
    fun runSource(category: String): RunSource? = when (category) {
        HomeCategories.recommended -> RunSource.RecommendedList
        HomeCategories.favourites -> RunSource.Favorites
        HomeCategories.recent -> RunSource.Recent
        else -> null
    }

    init {
        nav.listeners += { old, new ->
            val path = new.drop(1)
            RecommendationQueue.setOpen(isRecommendationOpen(path))
            if (path.isEmpty()) isPlayingRecommendedRow = false
            val created = pendingNewRoutine
            if (path.isEmpty() && created != null) {
                pendingNewRoutine = null
                ExerciseStore.discardRoutineIfUntouched(created)
                if (ExerciseStore.routines.any { it.id == created.id }) revealCreatedRoutine(created.id)
            }
            routesPopped(old, new)
        }
    }

    private fun isRecommendationOpen(path: List<Route>) =
        path.firstOrNull() == ExerciseRoute.RecommendationIntro || (isPlayingRecommendedRow && path.isNotEmpty())

    private fun revealCreatedRoutine(id: UUID) {
        val collapsed = HomeCategories.parseSet(stringPref(HomeCategories.collapsedKey, "").value)
        if (HomeCategories.routines in collapsed) {
            stringPref(HomeCategories.collapsedKey, "").value =
                (collapsed - HomeCategories.routines).sorted().joinToString("\n")
        }
        highlightedRoutineID = id
        AppScope.launch {
            delay(3500)
            if (highlightedRoutineID == id) highlightedRoutineID = null
        }
    }

    // MARK: Routines

    fun routineOrder(routineID: UUID): List<UUID> =
        routinePlayOrders[routineID] ?: ExerciseStore.routines.firstOrNull { it.id == routineID }?.exerciseIDs ?: emptyList()

    fun routineExercises(routineID: UUID): List<Exercise> =
        routineOrder(routineID).mapNotNull { id -> ExerciseStore.exercise(id) }

    private fun routinePlayableIDs(routineID: UUID): List<UUID> =
        ExerciseStore.routines.firstOrNull { it.id == routineID }?.exerciseIDs
            ?.filter { id -> ExerciseStore.exercises.any { it.id == id } } ?: emptyList()

    fun syncRoutineQueue(routineID: UUID) {
        val playable = routinePlayableIDs(routineID)
        val source = routineQueueSources[routineID] ?: return
        if (playable == source) return
        routineQueueSources[routineID] = playable
        val queue = routineOrder(routineID)
        routinePlayOrders = routinePlayOrders + (routineID to if (queue == source) playable else {
            val merged = queue.filter { it in playable }.toMutableList()
            merged += playable.filter { it !in merged }
            merged
        })
    }

    fun addRoutine() {
        val routine = ExerciseStore.addRoutine(L("New Routine")) ?: return
        pendingNewRoutine = routine
        nav.push(ExerciseRoute.Routine(routine.id))
    }

    fun openRoutine(id: UUID) {
        val playable = routinePlayableIDs(id)
        if (playable.isEmpty()) {
            nav.push(ExerciseRoute.Routine(id))
        } else {
            routinePlayOrders = routinePlayOrders + (id to playable)
            routineQueueSources[id] = playable
            nav.push(ExerciseRoute.RoutineIntro(id))
        }
    }

    fun advanceRoutine(id: UUID, after: Int) {
        if (after + 1 < routineExercises(id).size) nav.replaceTop(ExerciseRoute.RoutinePlay(id, after + 1), popping = 1)
        else nav.popToRoot()
    }

    fun skipRoutine(id: UUID, at: Int) = nav.replaceTop(ExerciseRoute.RoutinePlay(id, at + 1))

    // MARK: Recommendations

    val recommendationExercises: List<Exercise>
        get() = RecommendationQueue.order.mapNotNull { ExerciseStore.exercise(it) }

    private val limitScales: Boolean
        get() = boolPref(RecommendedExercises.limitScalesKey, RecommendedExercises.defaultLimitScales).value

    /** How hard what "Recommended" suggests may be (Settings ▸ Home Tab). Read through
     *  the store's versions so a screen showing it follows a change. */
    val difficulty: RecommendationDifficulty
        get() {
            Defaults.version(RecommendationDifficulty.autoKey).intValue
            Defaults.version(RecommendationDifficulty.lowestKey).intValue
            Defaults.version(RecommendationDifficulty.highestKey).intValue
            return RecommendationDifficulty.current
        }

    /** The exercises to suggest, easiest first: enough to fill `minutes` of practice,
     *  within the difficulty range. */
    fun recommendedExercises(minutes: Int = RecommendedExercises.minutes): List<Exercise> = ExerciseStore.recommendedExercises(
        minutes, SkillLevelStore.level, SkillLevelStore.hardness, difficulty, limitScales)

    /** The batch held since "Recommended" was last opened, while the queue still holds one. */
    fun heldRecommendation(): List<Exercise>? =
        RecommendationQueue.held(RecommendedExercises.minutes, limitScales, difficulty, ExerciseStore.recommendationWhitelist)
            ?.mapNotNull { ExerciseStore.exercise(it) }?.takeIf { it.isNotEmpty() }

    /** What "Recommended" offers: the batch held from earlier, or a fresh one. */
    fun recommendation(): List<Exercise> = heldRecommendation() ?: recommendedExercises()

    /** What singing `exercises` through once adds to today's square in "Time Spent
     *  Singing": every run's length, rounded the way a finished run files it. */
    fun practiceSeconds(exercises: List<Exercise>): Int =
        exercises.sumOf { ExerciseStore.shownLength(it) ?: ExerciseStore.practiceSeconds(it) }

    /** Hold on to what "Recommended" is showing, as it is opened: the batch already held,
     *  with its chosen time and check marks, or a fresh draw with neither. */
    fun holdRecommendation() {
        val held = heldRecommendation()
        RecommendationQueue.hold((held ?: recommendedExercises()).map { it.id }, RecommendedExercises.minutes, limitScales,
            difficulty, if (held == null) null else RecommendationQueue.targetMinutes, isNew = held == null)
    }

    /** Where the queue screen's start button picks the queue up: the first exercise not
     *  yet sung from it, once any of them has been. */
    val recommendationResumeIndex: Int?
        get() {
            val exercises = recommendationExercises
            val sung = RecommendationQueue.sung
            if (exercises.none { it.id in sung }) return null
            return exercises.indexOfFirst { it.id !in sung }.takeIf { it >= 0 }
        }

    fun openRecommendations() {
        holdRecommendation()
        nav.push(ExerciseRoute.RecommendationIntro)
    }

    /** A new batch for the same time, with the shown exercises counted as sung. */
    fun reloadRecommendations() {
        ExerciseStore.markPassedOver(recommendationExercises.map { it.id })
        val target = RecommendationQueue.targetMinutes
        RecommendationQueue.hold(recommendedExercises(target ?: RecommendedExercises.minutes).map { it.id },
            RecommendedExercises.minutes, limitScales, difficulty, target, isNew = true)
    }

    /** The queue screen's time button: a new batch drawn to fill `minutes`, held along
     *  with that time; the daily practice time stays as it is. */
    fun retargetRecommendations(minutes: Int) {
        RecommendationQueue.hold(recommendedExercises(minutes).map { it.id }, RecommendedExercises.minutes, limitScales,
            difficulty, minutes, isNew = true)
    }

    fun advanceRecommendations(after: Int) {
        if (after + 1 < recommendationExercises.size) nav.replaceTop(ExerciseRoute.RecommendationPlay(after + 1), popping = 1)
        else nav.popToRoot()
    }

    fun skipRecommendations(at: Int) = nav.replaceTop(ExerciseRoute.RecommendationPlay(at + 1))

    // MARK: Exercises

    fun open(id: UUID, asPlay: Boolean) {
        if (ExerciseStore.routines.any { it.id == id }) {
            if (asPlay) openRoutine(id) else nav.push(ExerciseRoute.Routine(id))
        } else {
            nav.push(if (asPlay) ExerciseRoute.Play(id) else ExerciseRoute.Settings(id))
        }
    }

    fun nextExercise(after: UUID): UUID? {
        val index = playQueue.indexOf(after)
        if (index < 0) return null
        return playQueue.drop(index + 1).firstOrNull { next -> ExerciseStore.exercises.any { it.id == next } }
    }

    fun nextCommunityExercise(after: UUID): UUID? {
        val index = playQueue.indexOf(after)
        if (index < 0) return null
        return playQueue.drop(index + 1).firstOrNull { CommunitySync.exercise(it) != null && !BlockedUsers.hides(it) }
    }

    fun dropBlockedRoutes() {
        nav.cutFrom { route ->
            when (route) {
                is ExerciseRoute.CommunityPlay -> BlockedUsers.hides(route.id)
                is ExerciseRoute.CommunityPlayback -> BlockedUsers.hides(route.id)
                is ExerciseRoute.User -> BlockedUsers.contains(route.id)
                else -> false
            }
        }
    }

    /** Pops screens whose exercise (or queue position) no longer exists. */
    fun dropStaleRoutes() {
        while (nav.canPop) {
            val stale = when (val route = nav.top.route) {
                is ExerciseRoute.Play -> ExerciseStore.exercise(route.id) == null
                is ExerciseRoute.Playback -> ExerciseStore.exercise(route.id) == null
                is ExerciseRoute.Settings -> ExerciseStore.exercise(route.id) == null
                is ExerciseRoute.Edit -> ExerciseStore.exercise(route.id) == null
                is ExerciseRoute.RoutinePlay -> route.index >= routineExercises(route.id).size
                is ExerciseRoute.RoutinePlayback -> route.index >= routineExercises(route.id).size
                is ExerciseRoute.RecommendationPlay -> route.index >= recommendationExercises.size
                is ExerciseRoute.RecommendationPlayback -> route.index >= recommendationExercises.size
                is ExerciseRoute.RoutineIntro -> routineExercises(route.id).isEmpty()
                is ExerciseRoute.RecommendationIntro -> recommendationExercises.isEmpty()
                else -> false
            }
            if (!stale) return
            nav.pop()
        }
    }

    fun downloadCommunity(exercise: Exercise, category: String) {
        val copy = ExerciseStore.downloadCopy(exercise, category)
        CommunitySync.registerDownload(exercise.id)
        CommunitySync.inheritDifficulty(copy.id, exercise.id)
    }
}

/** The toasts a pop off an editing screen shows, as `ToastCenter.routesPopped` on iOS. */
fun routesPopped(old: List<Route>, new: List<Route>) {
    if (new.size >= old.size) return
    for (route in old.drop(new.size)) {
        when (route) {
            is ExerciseRoute.Settings -> { ToastCenter.show(L("Exercise Saved!")); return }
            is ExerciseRoute.Edit -> { ToastCenter.show(L("MIDI Saved!")); return }
            is ExerciseRoute.Routine -> { ToastCenter.show(L("Routine Saved!")); return }
            else -> continue
        }
    }
}

@Composable
fun HomeDestination(route: Route) {
    val nav = HomeTab.nav
    when (route) {
        HomeRoot -> HomeScreen()
        is ExerciseRoute.Play -> ExerciseStore.exercise(route.id)?.let { ex ->
            ExerciseIntroScreen(ex, onSettings = { nav.push(ExerciseRoute.Settings(route.id)) }) {
                nav.push(ExerciseRoute.Playback(route.id))
            }
        }
        is ExerciseRoute.Playback -> ExerciseStore.exercise(route.id)?.let { ex ->
            PlaybackScreen(
                ex,
                source = HomeTab.playQueueSource,
                onScoreExit = { nav.pop(2) },
                onScoreNext = HomeTab.nextExercise(route.id)?.let { next -> { nav.replaceTop(ExerciseRoute.Play(next), popping = 1) } },
                // Sung from "Recommended" shown as a list, it is sung from the batch the
                // card's queue shows as much as from that queue itself.
                onRunFinished = { if (HomeTab.isPlayingRecommendedRow) RecommendationQueue.markSung(route.id) },
            )
        }
        is ExerciseRoute.Settings -> if (ExerciseStore.exercise(route.id) != null) ExerciseSettingsScreen(route.id)
        is ExerciseRoute.Edit -> ExerciseStore.exercise(route.id)?.let { EditingScreen(it) }
        is ExerciseRoute.Routine -> if (ExerciseStore.routines.any { it.id == route.id }) {
            RoutineEditScreen(route.id) { nav.push(ExerciseRoute.RoutinePicker(route.id)) }
        }
        is ExerciseRoute.RoutineIntro -> ExerciseStore.routines.firstOrNull { it.id == route.id }?.let { routine ->
            val playable = ExerciseStore.routines.firstOrNull { it.id == route.id }?.exerciseIDs
                ?.filter { id -> ExerciseStore.exercises.any { it.id == id } }
            LaunchedEffect(playable) { HomeTab.syncRoutineQueue(route.id) }
            RoutineIntroScreen(
                routine = routine,
                order = HomeTab.routineOrder(route.id),
                onOrderChange = { HomeTab.routinePlayOrders = HomeTab.routinePlayOrders + (route.id to it) },
                onSettings = { nav.push(ExerciseRoute.Routine(route.id)) },
                onSelect = { exerciseID ->
                    val index = HomeTab.routineExercises(route.id).indexOfFirst { it.id == exerciseID }
                    if (index >= 0) nav.push(ExerciseRoute.RoutinePlay(route.id, index))
                },
                onStart = { nav.push(ExerciseRoute.RoutinePlay(route.id, 0)) },
            )
        }
        is ExerciseRoute.RoutinePlay -> {
            val exercises = HomeTab.routineExercises(route.id)
            if (route.index < exercises.size) {
                val ex = exercises[route.index]
                ExerciseIntroScreen(
                    ex,
                    onSettings = { nav.push(ExerciseRoute.Settings(ex.id)) },
                    onSkip = if (route.index + 1 < exercises.size) ({ HomeTab.skipRoutine(route.id, route.index) }) else null,
                    queuePosition = QueuePosition(route.index + 1, exercises.size),
                ) { nav.push(ExerciseRoute.RoutinePlayback(route.id, route.index)) }
            }
        }
        is ExerciseRoute.RoutinePlayback -> {
            val exercises = HomeTab.routineExercises(route.id)
            if (route.index < exercises.size) {
                PlaybackScreen(
                    exercises[route.index],
                    source = RunSource.Routines,
                    scoreExitTitle = if (route.index + 1 < exercises.size)
                        QueuePosition(route.index + 2, exercises.size).title(L("Next")) else L("Exit"),
                    onScoreExit = { HomeTab.advanceRoutine(route.id, route.index) },
                )
            }
        }
        ExerciseRoute.RecommendationIntro -> {
          // Once something has been sung from the queue, the start button carries on from
          // the first exercise left, exactly as tapping that exercise's row would.
          val isResuming = HomeTab.recommendationResumeIndex != null
          ExerciseQueueIntroScreen(
            order = RecommendationQueue.order,
            onOrderChange = { RecommendationQueue.reorder(it) },
            title = ExerciseCategoryName.localized(HomeCategories.recommended),
            startTitle = if (isResuming) L("Continue") else L("Play Recommended Exercises"),
            startHelp = if (isResuming) L("Sings the exercises above one after the other, from the first one without a check mark.")
                else L("Sings the exercises above one after the other, from the top."),
            sung = RecommendationQueue.sung,
            time = QueueTime(HomeTab.practiceSeconds(HomeTab.recommendationExercises), RecommendationQueue.drawnMinutes) {
                HomeTab.retargetRecommendations(it)
            },
            onSelect = { exerciseID ->
                val index = HomeTab.recommendationExercises.indexOfFirst { it.id == exerciseID }
                if (index >= 0) nav.push(ExerciseRoute.RecommendationPlay(index))
            },
            onReload = { HomeTab.reloadRecommendations() },
            onStart = { nav.push(ExerciseRoute.RecommendationPlay(HomeTab.recommendationResumeIndex ?: 0)) },
            actions = {
                IconButton(onClick = { nav.push(ExerciseRoute.HomeTabSettings) },
                    modifier = Modifier.explain(L("Opens the settings these suggestions are made under: how long you practice a day, and which exercises may be picked."))) {
                    Icon(Icons.Filled.Tune, L("Settings"))
                }
            },
          )
        }
        ExerciseRoute.HomeTabSettings -> HomeTabSettingsScreen(
            openCategories = { nav.push(ExerciseRoute.EditCategories) },
            openWhitelist = { nav.push(ExerciseRoute.RecommendationWhitelist) },
            openDifficultyRange = { nav.push(ExerciseRoute.RecommendationDifficulty) },
        )
        ExerciseRoute.RecommendationWhitelist -> RecommendationWhitelistScreen()
        ExerciseRoute.RecommendationDifficulty -> DifficultyRangeScreen()
        ExerciseRoute.PracticeHistory -> PracticeHistoryScreen()
        is ExerciseRoute.RecommendationPlay -> {
            val exercises = HomeTab.recommendationExercises
            if (route.index < exercises.size) {
                val ex = exercises[route.index]
                ExerciseIntroScreen(
                    ex,
                    onSettings = { nav.push(ExerciseRoute.Settings(ex.id)) },
                    onSkip = if (route.index + 1 < exercises.size) ({ HomeTab.skipRecommendations(route.index) }) else null,
                    queuePosition = QueuePosition(route.index + 1, exercises.size),
                ) { nav.push(ExerciseRoute.RecommendationPlayback(route.index)) }
            }
        }
        is ExerciseRoute.RecommendationPlayback -> {
            val exercises = HomeTab.recommendationExercises
            if (route.index < exercises.size) {
                // By id: the queue may be re-indexed by the time the run ends.
                val exerciseID = exercises[route.index].id
                PlaybackScreen(
                    exercises[route.index],
                    source = RunSource.Recommended,
                    scoreExitTitle = if (route.index + 1 < exercises.size)
                        QueuePosition(route.index + 2, exercises.size).title(L("Next")) else L("Exit"),
                    onScoreExit = { HomeTab.advanceRecommendations(route.index) },
                    onRunFinished = { RecommendationQueue.markSung(exerciseID) },
                )
            }
        }
        is ExerciseRoute.RoutinePicker -> if (ExerciseStore.routines.any { it.id == route.id }) RoutineExercisePickerScreen(route.id)
        is ExerciseRoute.CommunityPlay -> CommunitySync.exercise(route.id)?.let { ex ->
            val uploader = CommunitySync.uploaderID(ex.id)
            ExerciseIntroScreen(
                ex,
                likeID = ex.id,
                uploaderName = ex.uploaderName,
                onSelectUploader = uploader?.let { { nav.push(ExerciseRoute.User(it, ex.uploaderName)) } },
                onDownload = { category -> HomeTab.downloadCommunity(ex, category) },
            ) { nav.push(ExerciseRoute.CommunityPlayback(route.id)) }
        }
        is ExerciseRoute.CommunityPlayback -> CommunitySync.exercise(route.id)?.let { ex ->
            PlaybackScreen(
                ex,
                source = RunSource.NewForYou,
                onScoreExit = { nav.pop(2) },
                onScoreNext = HomeTab.nextCommunityExercise(route.id)?.let { next ->
                    { nav.replaceTop(ExerciseRoute.CommunityPlay(next), popping = 1) }
                },
                onScoreDownload = { category -> HomeTab.downloadCommunity(ex, category) },
                communityID = ex.id,
            )
        }
        ExerciseRoute.BookLessons -> BookLessonsScreen { ids, index -> nav.push(ExerciseRoute.BookLesson(ids, index)) }
        is ExerciseRoute.BookLesson -> {
            val lesson = route.ids.getOrNull(route.index)?.let { BookLessonLibrary.shared.lesson(it) }
            if (lesson != null) {
                BookLessonScreen(
                    lesson,
                    onSkip = if (route.index + 1 < route.ids.size) ({
                        nav.replaceTop(ExerciseRoute.BookLesson(route.ids, route.index + 1))
                    }) else null,
                ) {
                    BookLessonProgress.markFinished(lesson.id)
                    nav.pop()
                }
            }
        }
        ExerciseRoute.EditCategories -> HomeCategoryEditScreen()
        is ExerciseRoute.User -> CommunityUserProfileScreen(route.id, route.name) { exerciseID, listed ->
            HomeTab.playQueue = listed
            nav.push(ExerciseRoute.CommunityPlay(exerciseID))
        }
        else -> {}
    }
}

@Composable
private fun HomeScreen() {
    val nav = HomeTab.nav
    val orderRaw by stringPref(HomeCategories.orderKey, "")
    val hiddenRaw by stringPref(HomeCategories.hiddenKey, "")
    var collapsedRaw by stringPref(HomeCategories.collapsedKey, "")
    val practiceMinutes by intPref(RecommendedExercises.minutesKey, RecommendedExercises.defaultMinutes)
    val asList by boolPref(RecommendedExercises.asListKey, RecommendedExercises.defaultAsList)
    val limitScales by boolPref(RecommendedExercises.limitScalesKey, RecommendedExercises.defaultLimitScales)
    val newForYouCount by intPref(NewForYouFeed.countKey, NewForYouFeed.defaultCount)
    var isDragging by remember { mutableStateOf(false) }
    var routinePendingDelete by remember { mutableStateOf<net.youcansing.learn2sing.model.Routine?>(null) }

    val categories = HomeCategories.parse(orderRaw)
    val hidden = HomeCategories.parseSet(hiddenRaw)
    val collapsed = HomeCategories.parseSet(collapsedRaw)
    val visible = categories.filter { it !in hidden }

    // Read so the list follows every change it depends on.
    val exercises = ExerciseStore.exercises
    val routines = ExerciseStore.routines
    val favourites = ExerciseStore.favourites
    ExerciseStore.patternRevision
    val skill = SkillLevelStore.level
    val hardness = SkillLevelStore.hardness
    val whitelist = ExerciseStore.recommendationWhitelist
    val heldOrder = RecommendationQueue.order
    val playHistory = ExerciseStore.playHistory

    val difficulty = HomeTab.difficulty
    val recommended = remember(exercises, practiceMinutes, skill, hardness, limitScales, difficulty, whitelist, playHistory) {
        HomeTab.recommendedExercises(practiceMinutes)
    }
    val recommendation = remember(recommended, heldOrder, practiceMinutes, limitScales, difficulty, whitelist) {
        RecommendationQueue.held(practiceMinutes, limitScales, difficulty, whitelist)
            ?.mapNotNull { id -> exercises.firstOrNull { it.id == id } }
            ?.takeIf { it.isNotEmpty() } ?: recommended
    }
    // What singing the whole suggestion through once adds to today's square.
    val recommendationSeconds = remember(recommendation, ExerciseStore.patternRevision) { HomeTab.practiceSeconds(recommendation) }
    // The category most of the suggestion belongs to, passing over "Scales" unless the
    // batch is nothing but scales: the app ships with so many that they would be the
    // card's name more often than not.
    val recommendedCategory = remember(recommendation, ExerciseStore.categories) {
        val counts = recommendation.groupingBy { it.category }.eachCount().toMutableMap()
        if (counts.size > 1) counts.remove(RecommendedExercises.scalesCategory)
        val order = ExerciseStore.categories
        counts.entries.maxWithOrNull(compareBy<Map.Entry<String, Int>> { it.value }
            .thenByDescending { order.indexOf(it.key).let { i -> if (i < 0) Int.MAX_VALUE else i } })?.key
    }

    fun placeholder(id: UUID, content: ExerciseRowContent, name: String = "") =
        ExerciseListRow(exercise = Exercise(id = id, name = name), pattern = emptyList(), content = content)

    fun exerciseRow(e: Exercise) = ExerciseListRow(e, ExerciseStore.notes(e.id))

    val lessonsFinished = BookLessonProgress.finished
    val newForYouCandidates = NewForYouFeed.candidates
    val newForYouRows: List<ExerciseListRow> = run {
        val picked = NewForYouFeed.exercises(skill, newForYouCount)
        when {
            picked.isNotEmpty() -> picked.map {
                ExerciseListRow(it, ExerciseStore.notes(it.id), uploaderName = it.uploaderName, showsSettings = false)
            }
            NewForYouFeed.isFetching || (!NewForYouFeed.hasLoaded && !NewForYouFeed.didFail) ->
                listOf(placeholder(HomeCategories.newForYouLoadingRowID, ExerciseRowContent.Loading))
            NewForYouFeed.didFail -> listOf(placeholder(HomeCategories.newForYouRetryRowID,
                ExerciseRowContent.Retry(L("These exercises come from the community and didn't load. Tap to try again."))))
            else -> emptyList()
        }
    }
    @Suppress("UNUSED_EXPRESSION") newForYouCandidates

    fun rows(category: String): List<ExerciseListRow> = when (category) {
        HomeCategories.recent -> ExerciseStore.recentlyPlayed.mapNotNull { id -> exercises.firstOrNull { it.id == id } }
            .take(5).map(::exerciseRow)
        HomeCategories.routines -> routines.map {
            ExerciseListRow(Exercise(id = it.id, name = it.name), emptyList(), swipeActionTitle = L("Edit"),
                swipeActionIcon = Icons.Filled.Edit, showsDelete = true)
        }
        HomeCategories.favourites -> favourites.mapNotNull { id -> exercises.firstOrNull { it.id == id } }.map(::exerciseRow)
        HomeCategories.recommended -> if (asList) recommendation.map(::exerciseRow)
            else recommendedCategory?.let { listOf(placeholder(HomeCategories.recommendationRowID, ExerciseRowContent.Card("recommendation"), it)) } ?: emptyList()
        HomeCategories.calendar -> listOf(placeholder(HomeCategories.calendarRowID, ExerciseRowContent.Card("calendar", selectable = false)))
        HomeCategories.newForYou -> newForYouRows
        HomeCategories.bookLessons -> BookLessonProgress.recommended?.let {
            listOf(placeholder(HomeCategories.bookLessonsRowID, ExerciseRowContent.Card("bookLessons"), it.title))
        } ?: emptyList()
        else -> emptyList()
    }
    @Suppress("UNUSED_EXPRESSION") lessonsFinished

    val sections = visible.map { category ->
        val items = rows(category)
        val isCollapsed = category in collapsed
        ExerciseListSection(
            category = category,
            isCollapsed = isCollapsed,
            totalCount = items.size,
            items = if (isCollapsed) emptyList() else items,
            showsCount = false,
            showsAdd = category == HomeCategories.routines,
            addHelp = if (category == HomeCategories.routines) L("Makes a new routine: your own list of exercises, sung one after the other.") else null,
            nameIcon = if (category == HomeCategories.favourites) Icons.Filled.Star else null,
            allowsReorder = category == HomeCategories.routines || category == HomeCategories.favourites,
        )
    }

    LaunchedEffect(Unit) { NewForYouFeed.refreshIfNeeded() }
    LaunchedEffect(exercises.size) { HomeTab.dropStaleRoutes() }
    LaunchedEffect(BlockedUsers.users) { HomeTab.dropBlockedRoutes() }

    Screen(
        title = L("Home"),
        titleContent = {
            ReorderableTitle(L("Home"), isDragging, net.youcansing.learn2sing.ui.TabTitleMenu(
                L("Home Tab Settings"), net.youcansing.learn2sing.screens.settings.SettingsScreenID.HomeTab,
                L("Opens a menu with this tab's settings and “Edit Categories”, where you reorder the categories and hide the ones you don't use."),
                editCategories = { HomeTab.nav.push(ExerciseRoute.EditCategories) }))
        },
    ) { padding ->
        ExerciseList(
            sections = sections,
            contentPadding = padding,
            onSelect = { id, category ->
                when (id) {
                    HomeCategories.recommendationRowID -> { HomeTab.openRecommendations(); return@ExerciseList }
                    HomeCategories.bookLessonsRowID -> { nav.push(ExerciseRoute.BookLessons); return@ExerciseList }
                    HomeCategories.newForYouRetryRowID -> { AppScope.launch { NewForYouFeed.refresh() }; return@ExerciseList }
                }
                HomeTab.playQueue = rows(category).map { it.id }
                HomeTab.playQueueSource = HomeTab.runSource(category)
                if (category == HomeCategories.recommended) HomeTab.holdRecommendation()
                if (category == HomeCategories.newForYou) {
                    nav.push(ExerciseRoute.CommunityPlay(id))
                    return@ExerciseList
                }
                HomeTab.open(id, asPlay = true)
                // Said once the row has opened, since opening it clears the say of
                // whatever row opened the last one.
                if (category == HomeCategories.recommended) HomeTab.isPlayingRecommendedRow = true
            },
            onSettings = { HomeTab.open(it, asPlay = false) },
            onDelete = { id -> routinePendingDelete = ExerciseStore.routines.firstOrNull { it.id == id } },
            onToggleCollapse = { category ->
                collapsedRaw = (if (category in collapsed) collapsed - category else collapsed + category).sorted().joinToString("\n")
            },
            onHeaderLongPress = { nav.push(ExerciseRoute.EditCategories) },
            onAdd = { HomeTab.addRoutine() },
            onMove = { id, category, before ->
                when (category) {
                    HomeCategories.favourites -> ExerciseStore.moveFavourite(id, before)
                    HomeCategories.routines -> ExerciseStore.moveRoutine(id, before)
                }
            },
            onDragChange = { isDragging = it },
            movesStayInSection = true,
            highlightedID = HomeTab.highlightedRoutineID,
            cardContent = { row ->
                when ((row.content as? ExerciseRowContent.Card)?.kind) {
                    "calendar" -> PracticeCalendarCard(PracticeLog.recentDays(PracticeCalendar.dayCount), practiceMinutes,
                        onExpand = { if (nav.top.route != ExerciseRoute.PracticeHistory) nav.push(ExerciseRoute.PracticeHistory) })
                    "recommendation" -> RecommendationCard(row.exercise.name, recommendationSeconds, skill)
                    "bookLessons" -> BookLessonsCard(row.exercise.name, BookLessonProgress.finishedCount,
                        BookLessonLibrary.shared.lessons.size)
                }
            },
        )
    }

    routinePendingDelete?.let { routine ->
        ConfirmDialog(
            title = L("Delete Routine?"),
            message = L("“%s” will be deleted. Its exercises stay in your library. This cannot be undone.", routine.name),
            confirmLabel = L("Delete"),
            destructive = true,
            onConfirm = { ExerciseStore.deleteRoutine(routine.id) },
            onDismiss = { routinePendingDelete = null },
        )
    }
}

@Composable
fun RecommendationCard(category: String, seconds: Int, skill: Double) {
    HomeCard(
        icon = Icons.Filled.PlayCircle,
        help = L("Tap to sing everything the app suggests for you today, one exercise after another. The time is what singing them all adds to today's “Time Spent Singing”, and the stars are your own level, which the suggestions are pitched at."),
    ) { height ->
        Text(ExerciseCategoryName.localized(category), style = TextStyles.title2.copy(fontWeight = FontWeight.SemiBold),
            color = palette.label, textAlign = TextAlign.Center, maxLines = 2)
        // How long singing the whole suggestion through takes, written the way the
        // calendar's bubble writes a day.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(height * 0.03f)) {
            val size = (height.value * 0.11f).sp
            Icon(Icons.Filled.Schedule, null, tint = palette.secondaryLabel, modifier = Modifier.size(height * 0.12f))
            Text(Durations.practice(seconds), style = TextStyles.subheadline.copy(fontSize = size, fontWeight = FontWeight.SemiBold),
                color = palette.secondaryLabel, maxLines = 1)
        }
        DifficultyStars(skill / 100, starSize = (height.value * 0.15f).dp)
    }
}

@Composable
fun BookLessonsCard(title: String, finished: Int, total: Int) {
    HomeCard(
        icon = Icons.AutoMirrored.Filled.MenuBook,
        help = L("Tap to open the book lessons: short reads about singing. The card names the lesson recommended next and shows how many you have finished."),
    ) { height ->
        Text(L(title), style = TextStyles.title2.copy(fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
            color = palette.label, textAlign = TextAlign.Center, maxLines = 2)
        val fraction = if (total > 0) finished.toFloat() / total else 0f
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.width(height * 0.7f).height(height * 0.06f).clip(CircleShape).background(palette.fill)) {
                Box(Modifier.fillMaxWidth(fraction).height(height * 0.06f).clip(CircleShape).background(palette.accent))
            }
            Text("$finished/$total", style = TextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                color = palette.secondaryLabel)
        }
    }
}

/** A Home card: a big round icon at the start, its content centred beside it. */
@Composable
private fun HomeCard(icon: androidx.compose.ui.graphics.vector.ImageVector, help: String,
                     content: @Composable (androidx.compose.ui.unit.Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(HomeCategories.cardAspectRatio).explain(help).padding(vertical = 4.dp)) {
        val height = maxHeight
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = palette.accent, modifier = Modifier.size(height * 0.72f))
            Column(
                Modifier.weight(1f).padding(horizontal = height * 0.18f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(height * 0.06f),
            ) { content(height) }
        }
    }
}

/** Long-press a Home header: the categories, in order, each with an eye to hide it. */
@Composable
fun HomeCategoryEditScreen() {
    var orderRaw by stringPref(HomeCategories.orderKey, "")
    var hiddenRaw by stringPref(HomeCategories.hiddenKey, "")
    val categories = HomeCategories.parse(orderRaw)
    val hidden = HomeCategories.parseSet(hiddenRaw)
    fun canToggle(category: String) = category in hidden || categories.count { it !in hidden } > 1
    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState)
    Screen(title = L("Edit Categories")) { padding ->
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(palette.groupedBackground),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = padding.calculateTopPadding() + 18.dp, bottom = 24.dp)) {
            reorderableItems(reorder, categories, key = { it }, onMove = { from, to ->
                val moved = categories.toMutableList()
                moved.add(to, moved.removeAt(from))
                orderRaw = HomeCategories.raw(moved)
            }) { index, category, handle, _ ->
                val isHidden = category in hidden
                FormCell(isFirst = index == 0, isLast = index == categories.lastIndex) {
                    FormRow(help = L("Drag by the handle on the right to set the order these categories come in on the Home tab. The eye takes one off the tab, or puts it back; the last one left cannot be hidden.")) {
                        Text(ExerciseCategoryName.localized(category), style = TextStyles.body,
                            color = if (isHidden) palette.secondaryLabel else palette.label, modifier = Modifier.weight(1f))
                        IconButton(enabled = canToggle(category), onClick = {
                            hiddenRaw = (if (isHidden) hidden - category else hidden + category).sorted().joinToString("\n")
                        }) {
                            Icon(if (isHidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                if (isHidden) L("Show %s", ExerciseCategoryName.localized(category)) else L("Hide %s", ExerciseCategoryName.localized(category)),
                                tint = if (canToggle(category)) palette.accent else palette.tertiaryLabel)
                        }
                        DragHandle(handle)
                    }
                }
            }
        }
    }
}
