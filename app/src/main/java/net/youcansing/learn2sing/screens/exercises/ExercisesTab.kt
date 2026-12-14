package net.youcansing.learn2sing.screens.exercises

import net.youcansing.learn2sing.ui.ExerciseLength
import net.youcansing.learn2sing.model.limited
import net.youcansing.learn2sing.model.TextLimit
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.boolPref
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.CategoryHint
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.ExerciseFilter
import net.youcansing.learn2sing.model.ExerciseSort
import net.youcansing.learn2sing.model.FavouriteDisplay
import net.youcansing.learn2sing.model.matches
import net.youcansing.learn2sing.progress.SkillLevelStore
import net.youcansing.learn2sing.screens.ExerciseRoute
import net.youcansing.learn2sing.screens.ExercisesRoot
import net.youcansing.learn2sing.screens.home.routesPopped
import net.youcansing.learn2sing.screens.playback.ExerciseIntroScreen
import net.youcansing.learn2sing.screens.playback.PlaybackScreen
import net.youcansing.learn2sing.store.ExerciseCategoryName
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.store.localizedDetails
import net.youcansing.learn2sing.store.localizedName
import net.youcansing.learn2sing.ui.CheckMenuItem
import net.youcansing.learn2sing.ui.DragHandle
import net.youcansing.learn2sing.ui.ExerciseList
import net.youcansing.learn2sing.ui.ExerciseListRow
import net.youcansing.learn2sing.ui.ExerciseListSection
import net.youcansing.learn2sing.ui.FormCell
import net.youcansing.learn2sing.ui.FormRow
import net.youcansing.learn2sing.ui.MenuDivider
import net.youcansing.learn2sing.ui.MenuSectionLabel
import net.youcansing.learn2sing.ui.NavStack
import net.youcansing.learn2sing.ui.ReorderableTitle
import net.youcansing.learn2sing.ui.Route
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.ui.rememberReorderState
import net.youcansing.learn2sing.ui.reorderableItems
import net.youcansing.learn2sing.ui.symbol
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

/** The Exercises tab's navigation and what its screens share across pushes. */
object ExercisesTab {
    val nav = NavStack(ExercisesRoot)
    const val collapsedCategoriesKey = "exercisesCollapsedCategories"
    var playQueue: List<UUID> = emptyList()
    var pendingNewExercise by mutableStateOf<Exercise?>(null)
    var highlightedExerciseID by mutableStateOf<UUID?>(null)
    var newCategory by mutableStateOf<String?>(null)
    var categoryHint by mutableStateOf<String?>(null)
    var activeFilters by mutableStateOf<Set<ExerciseFilter>>(emptySet())
    /** The lengths the list is held to, in seconds; null for every length. */
    var lengthRange by mutableStateOf<IntRange?>(null)
    var isPickingLength by mutableStateOf(false)
    var searchText by mutableStateOf("")

    val isFilterOn: Boolean get() = activeFilters.isNotEmpty() || lengthRange != null

    fun clearFilters() {
        activeFilters = emptySet()
        lengthRange = null
    }

    init {
        nav.listeners += { old, new ->
            if (new.size == 1) showCategoryHintIfDue()
            val created = pendingNewExercise
            if (new.size == 1 && created != null) {
                pendingNewExercise = null
                ExerciseStore.discardIfUntouched(created)
                if (ExerciseStore.exercise(created.id) != null) {
                    CommunitySync.seedDifficulty(created.id)
                    revealCreatedExercise(created.id)
                }
            }
            routesPopped(old, new)
        }
    }

    fun showCategoryHintIfDue() {
        if (CategoryHint.isDue) categoryHint = CategoryHint.text
    }

    private fun collapsed(): Set<String> =
        stringPref(collapsedCategoriesKey, "").value.split("\n").filter { it.isNotEmpty() }.toSet()

    fun setCollapsed(set: Set<String>) {
        stringPref(collapsedCategoriesKey, "").value = set.sorted().joinToString("\n")
    }

    private fun revealCreatedExercise(id: UUID) {
        val exercise = ExerciseStore.exercise(id) ?: return
        val collapsed = collapsed()
        if (exercise.category in collapsed) setCollapsed(collapsed - exercise.category)
        highlightedExerciseID = id
        AppScope.launch {
            delay(3500)
            if (highlightedExerciseID == id) highlightedExerciseID = null
        }
    }

    fun addExercise() {
        clearFilters()
        searchText = ""
        val exercise = ExerciseStore.add(L("New Exercise"))
        pendingNewExercise = exercise
        nav.push(ExerciseRoute.Settings(exercise.id))
    }

    fun addCategory() {
        searchText = ""
        newCategory = addCategoryToStore()
        nav.push(ExerciseRoute.EditCategories)
    }

    fun addCategoryToStore(): String {
        val base = L("New Category")
        var name = base
        var suffix = 2
        while (name in ExerciseStore.categories) {
            name = "$base $suffix"
            suffix += 1
        }
        ExerciseStore.addCategory(name)
        return name
    }

    fun nextExercise(after: UUID): UUID? {
        val index = playQueue.indexOf(after)
        if (index < 0) return null
        return playQueue.drop(index + 1).firstOrNull { next -> ExerciseStore.exercises.any { it.id == next } }
    }

    fun dropStaleRoutes() {
        while (nav.canPop) {
            val id = when (val route = nav.top.route) {
                is ExerciseRoute.Play -> route.id
                is ExerciseRoute.Playback -> route.id
                is ExerciseRoute.Settings -> route.id
                is ExerciseRoute.Edit -> route.id
                else -> return
            }
            if (ExerciseStore.exercise(id) != null) return
            nav.pop()
        }
    }
}

@Composable
fun ExercisesDestination(route: Route) {
    val nav = ExercisesTab.nav
    when (route) {
        ExercisesRoot -> ExercisesScreen()
        is ExerciseRoute.Play -> ExerciseStore.exercise(route.id)?.let { ex ->
            ExerciseIntroScreen(ex, showsFavourite = true, onSettings = { nav.push(ExerciseRoute.Settings(route.id)) }) {
                nav.push(ExerciseRoute.Playback(route.id))
            }
        }
        is ExerciseRoute.Playback -> ExerciseStore.exercise(route.id)?.let { ex ->
            PlaybackScreen(ex, onScoreExit = { nav.pop(2) },
                onScoreNext = ExercisesTab.nextExercise(route.id)?.let { next -> { nav.replaceTop(ExerciseRoute.Play(next), popping = 1) } })
        }
        is ExerciseRoute.Settings -> if (ExerciseStore.exercise(route.id) != null) ExerciseSettingsScreen(route.id)
        is ExerciseRoute.Edit -> ExerciseStore.exercise(route.id)?.let { EditingScreen(it) }
        ExerciseRoute.EditCategories -> ExerciseCategoryEditScreen()
        else -> {}
    }
}

private fun folded(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)

private fun matchesText(text: String, query: String) = folded(text).contains(folded(query))

@Composable
private fun ExercisesScreen() {
    val nav = ExercisesTab.nav
    var collapsedRaw by stringPref(ExercisesTab.collapsedCategoriesKey, "")
    var sortRaw by stringPref(ExerciseSort.storageKey, ExerciseSort.Own.raw)
    var isReversed by boolPref(ExerciseSort.reversedKey, false)
    var isIgnoringCategories by boolPref(ExerciseSort.ignoresCategoriesKey, false)
    val marksFavourites by boolPref(FavouriteDisplay.marksKey, FavouriteDisplay.defaultMarks)
    val favouritesOnTop by boolPref(FavouriteDisplay.onTopKey, FavouriteDisplay.defaultOnTop)
    var isDragging by remember { mutableStateOf(false) }
    val sort = ExerciseSort.from(sortRaw)
    val holdsFavouritesOnTop = sort == ExerciseSort.Own && FavouriteDisplay.holdsOnTop(marksFavourites, favouritesOnTop)
    val ignoresCategories = sort.canIgnoreCategories && isIgnoringCategories
    val collapsed = collapsedRaw.split("\n").filter { it.isNotEmpty() }.toSet()
    val activeFilters = ExercisesTab.activeFilters
    val query = ExercisesTab.searchText.trim()
    val isSearching = query.isNotEmpty()
    val lengthRange = ExercisesTab.lengthRange
    val isFilterOn = ExercisesTab.isFilterOn
    val isFiltering = isFilterOn || isSearching

    val exercisesAll = ExerciseStore.exercises
    val categories = ExerciseStore.categories
    val favourites = ExerciseStore.favourites.toSet()
    ExerciseStore.patternRevision
    val hardness = SkillLevelStore.hardness

    fun matchesQuery(e: Exercise) = matchesText(e.name, query) || matchesText(e.details, query) ||
        matchesText(e.localizedName, query) || matchesText(e.localizedDetails, query)
    fun categoryMatches(category: String) = category.isNotEmpty() &&
        (matchesText(category, query) || matchesText(ExerciseCategoryName.localized(category), query))
    fun rows(list: List<Exercise>): List<ExerciseListRow> {
        val arranged = if (holdsFavouritesOnTop) list.filter { it.id in favourites } + list.filter { it.id !in favourites } else list
        return arranged.map { ExerciseListRow(it, ExerciseStore.notes(it.id), isFavourite = marksFavourites && it.id in favourites) }
    }

    fun matchesLength(e: Exercise): Boolean {
        val range = lengthRange ?: return true
        return ExerciseStore.shownLength(e)?.let { it in range } ?: false
    }
    val filtered = if (!isFilterOn) exercisesAll else exercisesAll.filter {
        activeFilters.matches(it, ExerciseStore.isBundled(it.id), it.id in favourites) && matchesLength(it)
    }
    val revision = ExerciseStore.patternRevision
    val exercises = remember(filtered, sort, isReversed, hardness, revision) {
        sort.ordered(filtered, isReversed, hardness, ExerciseStore::shownLength)
    }
    val sections: List<ExerciseListSection> = if (ignoresCategories) {
        val listed = if (isSearching) exercises.filter { matchesQuery(it) || (it.category in categories && categoryMatches(it.category)) } else exercises
        if (listed.isEmpty()) emptyList() else listOf(ExerciseListSection("", false, listed.size, rows(listed)))
    } else buildList {
        for (category in categories) {
            val inCategory = exercises.filter { it.category == category }
            val catMatches = isSearching && categoryMatches(category)
            val items = if (isSearching && !catMatches) inCategory.filter { matchesQuery(it) } else inCategory
            if (items.isEmpty() && isFiltering && !catMatches) continue
            val isCollapsed = !isSearching && category in collapsed
            add(ExerciseListSection(category, isCollapsed, items.size, if (isCollapsed) emptyList() else rows(items),
                showsChevron = !isSearching))
        }
        val uncategorized = exercises.filter { (it.category.isEmpty() || it.category !in categories) && (!isSearching || matchesQuery(it)) }
        if (uncategorized.isNotEmpty()) add(ExerciseListSection("", false, uncategorized.size, rows(uncategorized)))
    }

    LaunchedEffect(Unit) { ExercisesTab.showCategoryHintIfDue() }
    LaunchedEffect(exercisesAll.size) { ExercisesTab.dropStaleRoutes() }
    LaunchedEffect(categories) {
        val kept = collapsed.intersect(categories.toSet())
        if (kept != collapsed) ExercisesTab.setCollapsed(kept)
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = if (query.isEmpty()) 1 else 0)

    if (ExercisesTab.isPickingLength) {
        val lengths = exercisesAll.mapNotNull { ExerciseStore.shownLength(it) }
        val span = if (lengths.isEmpty()) 0..0 else lengths.min()..lengths.max()
        ExerciseLengthSheet(lengthRange, span, sections.sumOf { it.totalCount },
            onChange = { ExercisesTab.lengthRange = it }, onDismiss = { ExercisesTab.isPickingLength = false })
    }

    Screen(
        title = L("Exercises"),
        titleContent = {
            ReorderableTitle(L("Exercises"), isDragging, net.youcansing.learn2sing.ui.TabTitleMenu(
                L("Exercises Tab Settings"), net.youcansing.learn2sing.screens.settings.SettingsScreenID.ExercisesTab,
                L("Opens a menu with this tab's settings and “Edit Categories”, where you add, rename, reorder and delete your categories."),
                editCategories = { ExercisesTab.nav.push(ExerciseRoute.EditCategories) }))
        },
        navigationIcon = { AddMenu() },
        actions = {
            FilterMenu()
            SortMenu(sort, { sortRaw = it.raw }, isReversed, { isReversed = it }, isIgnoringCategories, { isIgnoringCategories = it },
                FavouriteDisplay.holdsOnTop(marksFavourites, favouritesOnTop))
        },
    ) { padding ->
        val searchField: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
            item(key = "search") { SearchField(ExercisesTab.searchText, { ExercisesTab.searchText = it }, L("Exercises, Descriptions")) }
        }
        // The empty states live in the same list as the search field, so typing that empties the list
        // doesn't swap the field for a new one (which would drop focus and keystrokes).
        val emptyState: (androidx.compose.foundation.lazy.LazyListScope.() -> Unit)? = when {
            sections.isNotEmpty() -> null
            isSearching -> emptyStateItem(L("No Results for “%s”", query), L("Check the spelling or try a new search."))
            isFilterOn -> emptyStateItem(L("No Matching Exercises"), L("No exercise matches the selected filters."),
                L("Clear Filters"), Icons.Filled.FilterList) { ExercisesTab.clearFilters() }
            else -> null
        }
        ExerciseList(
            sections = sections,
            state = listState,
            contentPadding = padding,
            header = searchField,
            onSelect = { id, _ ->
                ExercisesTab.playQueue = sections.flatMap { s -> s.items.map { it.id } }
                nav.push(ExerciseRoute.Play(id))
            },
            onSettings = { nav.push(ExerciseRoute.Settings(it)) },
            onToggleCollapse = { category ->
                if (query.isEmpty()) collapsedRaw = (if (category in collapsed) collapsed - category else collapsed + category)
                    .sorted().joinToString("\n")
            },
            onHeaderLongPress = { nav.push(ExerciseRoute.EditCategories) },
            onMove = if (sort == ExerciseSort.Own) ({ id, category, before ->
                ExerciseStore.moveExercise(id, category, before, holdsFavouritesOnTop)
            }) else null,
            onDragChange = { isDragging = it },
            highlightedID = ExercisesTab.highlightedExerciseID,
            categoryHint = ExercisesTab.categoryHint,
            onCategoryHintShown = {
                CategoryHint.markShown()
                ExercisesTab.categoryHint = null
            },
            footer = emptyState,
        )
    }
}

/** The search field at the top of a list, as SwiftUI's `.searchable` drawer. */
@Composable
fun SearchField(text: String, onChange: (String) -> Unit, prompt: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.tertiaryFill)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Filled.Search, null, tint = palette.secondaryLabel, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) Text(prompt, style = TextStyles.body, color = palette.secondaryLabel, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            BasicTextField(text, { onChange(it.limited(TextLimit.search)) }, singleLine = true, textStyle = TextStyles.body.copy(color = palette.label),
                cursorBrush = SolidColor(palette.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth())
        }
        if (text.isNotEmpty()) {
            Icon(Icons.Filled.Cancel, L("Clear"), tint = palette.tertiaryLabel,
                modifier = Modifier.size(18.dp).clip(RoundedCornerShape(9.dp)).clickable { onChange("") })
        }
    }
}

private fun emptyStateItem(title: String, message: String, action: String? = null,
                           icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Filled.Search,
                           onAction: () -> Unit = {}): androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
    item(key = "empty-state") {
        Column(Modifier.fillMaxWidth().padding(top = 100.dp, start = 32.dp, end = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = palette.secondaryLabel, modifier = Modifier.size(48.dp))
            Text(title, style = TextStyles.title2, color = palette.label, textAlign = TextAlign.Center)
            Text(message, style = TextStyles.subheadline, color = palette.secondaryLabel, textAlign = TextAlign.Center)
            action?.let { TextButton(onClick = onAction) { Text(it, color = palette.accent) } }
        }
    }
}

@Composable
private fun AddMenu() {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true },
            modifier = Modifier.explain(L("Makes an empty exercise and opens its settings, or adds a category to sort your exercises into."))) {
            Icon(Icons.Filled.Add, L("Add"))
        }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(text = { Text(L("New Exercise")) }, leadingIcon = { Icon(Icons.Filled.MusicNote, null) },
                onClick = { open = false; ExercisesTab.addExercise() })
            DropdownMenuItem(text = { Text(L("New Category")) }, leadingIcon = { Icon(Icons.Filled.CreateNewFolder, null) },
                onClick = { open = false; ExercisesTab.addCategory() })
        }
    }
}

@Composable
private fun FilterMenu() {
    var open by remember { mutableStateOf(false) }
    val active = ExercisesTab.activeFilters
    fun toggle(filter: ExerciseFilter) {
        ExercisesTab.activeFilters = if (filter in active) active - filter else {
            (if (filter in ExerciseFilter.visibilityCases) active - ExerciseFilter.visibilityCases.toSet() else active) + filter
        }
    }
    Box {
        IconButton(onClick = { open = true },
            modifier = Modifier.explain(L("Narrows the list to where the exercises came from, to the ones you have shared, to your favorites, or to a range of lengths. The button is filled in while a filter is on."))) {
            Icon(if (ExercisesTab.isFilterOn) Icons.Filled.FilterAlt else Icons.Filled.FilterList, L("Filter"))
        }
        DropdownMenu(open, { open = false }) {
            MenuSectionLabel(L("Source"))
            ExerciseFilter.sourceCases.forEach { CheckMenuItem(it.label, it in active, symbol(it.icon)) { toggle(it) } }
            MenuDivider()
            MenuSectionLabel(L("Visibility"))
            ExerciseFilter.visibilityCases.forEach { CheckMenuItem(it.label, it in active, symbol(it.icon)) { toggle(it) } }
            MenuDivider()
            ExerciseFilter.favouriteCases.forEach { CheckMenuItem(it.label, it in active, symbol(it.icon)) { toggle(it) } }
            MenuDivider()
            val range = ExercisesTab.lengthRange
            DropdownMenuItem(
                text = {
                    Column {
                        Text(L("Length"))
                        if (range != null) Text(ExerciseLength.text(range), style = TextStyles.footnote, color = palette.secondaryLabel)
                    }
                },
                // Laid out as the rows above: the place a check mark would take kept
                // free, the symbol at the end.
                leadingIcon = { androidx.compose.foundation.layout.Spacer(Modifier.padding(12.dp)) },
                trailingIcon = { Icon(symbol("timer"), null) },
                onClick = { open = false; ExercisesTab.isPickingLength = true })
            if (ExercisesTab.isFilterOn) {
                MenuDivider()
                DropdownMenuItem(text = { Text(L("Clear Filters"), color = palette.destructive) },
                    leadingIcon = { Icon(Icons.Filled.Cancel, null, tint = palette.destructive) },
                    onClick = { ExercisesTab.clearFilters(); open = false })
            }
        }
    }
}

@Composable
private fun SortMenu(sort: ExerciseSort, onSort: (ExerciseSort) -> Unit, isReversed: Boolean, onReversed: (Boolean) -> Unit,
                     ignoresCategories: Boolean, onIgnores: (Boolean) -> Unit, favouritesOnTop: Boolean) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true },
            modifier = Modifier.explain(if (favouritesOnTop)
                L("Sets the order the exercises come in, within each category or in one list with “Ignore Categories”. Only “Own Sorting” lets you drag exercises into place, and keeps favorites at the top.")
            else L("Sets the order the exercises come in, within each category or in one list with “Ignore Categories”. Only “Own Sorting” lets you drag exercises into place."))) {
            Icon(Icons.AutoMirrored.Filled.Sort, L("Sort"))
        }
        DropdownMenu(open, { open = false }) {
            MenuSectionLabel(L("Sort By"))
            ExerciseSort.entries.forEach { CheckMenuItem(it.label, it == sort, symbol(it.icon)) { onSort(it) } }
            if (sort.isReversible) {
                MenuDivider()
                CheckMenuItem(L("Reverse Order"), isReversed, Icons.Filled.SwapVert) { onReversed(!isReversed) }
            }
            if (sort.canIgnoreCategories) {
                MenuDivider()
                CheckMenuItem(L("Ignore Categories"), ignoresCategories, Icons.Filled.FormatListBulleted) { onIgnores(!ignoresCategories) }
            }
        }
    }
}

/** Long-press a category header: rename, reorder, add and delete categories. */
@Composable
fun ExerciseCategoryEditScreen() {
    val categories = ExerciseStore.categories
    var deleting by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState)
    val focus = remember { HashMap<String, FocusRequester>() }
    val newCategory = ExercisesTab.newCategory
    LaunchedEffect(newCategory) {
        val name = newCategory ?: return@LaunchedEffect
        val index = categories.indexOf(name)
        if (index >= 0) listState.animateScrollToItem(index)
        delay(300)
        runCatching { focus[name]?.requestFocus() }
        ExercisesTab.newCategory = null
    }
    Screen(
        title = L("Edit Categories"),
        actions = {
            IconButton(onClick = { deleting = !deleting },
                modifier = Modifier.explain(L("Swaps the drag handles for delete buttons. Deleting a category keeps its exercises and moves them to “No Category”."))) {
                Icon(if (deleting) Icons.Filled.Delete else Icons.Outlined.Delete, L("Delete"))
            }
            IconButton(onClick = { ExercisesTab.newCategory = ExercisesTab.addCategoryToStore() },
                modifier = Modifier.explain(L("Adds another category and hands it the keyboard, ready to be named."))) {
                Icon(Icons.Filled.Add, L("New Category"))
            }
        },
    ) { padding ->
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(palette.groupedBackground),
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 18.dp, bottom = 24.dp)) {
            reorderableItems(reorder, categories, key = { it }, onMove = { from, to -> ExerciseStore.moveCategory(from, to) }) { index, category, handle, _ ->
                val count = ExerciseStore.exercises.count { it.category == category }
                FormCell(isFirst = index == 0, isLast = index == categories.lastIndex) {
                    FormRow(help = L("Tap the name to rename the category, and drag by the handle on the right to reorder it. The number is how many exercises it holds.")) {
                        if (category == ExerciseStore.noCategoryName) {
                            Text(ExerciseCategoryName.localized(category), style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
                        } else {
                            val requester = focus.getOrPut(category) { FocusRequester() }
                            CategoryNameField(category, isNew = category == newCategory, requester, Modifier.weight(1f))
                        }
                        Text("($count)", style = TextStyles.body, color = palette.secondaryLabel)
                        if (deleting && category != ExerciseStore.noCategoryName) {
                            IconButton(onClick = { ExerciseStore.deleteCategory(category) }) {
                                Icon(Icons.Filled.RemoveCircle, L("Delete"), tint = palette.destructive)
                            }
                        } else if (!deleting) DragHandle(handle)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryNameField(category: String, isNew: Boolean, requester: FocusRequester, modifier: Modifier) {
    val displayName = ExerciseCategoryName.localized(category)
    var name by remember(category) { mutableStateOf(if (isNew) "" else displayName) }
    var hadFocus by remember { mutableStateOf(false) }
    fun commit() {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty() && trimmed != displayName) {
            if (ExerciseStore.renameCategory(category, trimmed)) {
                val collapsed = stringPref(ExercisesTab.collapsedCategoriesKey, "").value.split("\n").filter { it.isNotEmpty() }.toSet()
                if (category in collapsed) ExercisesTab.setCollapsed(collapsed - category + trimmed)
                return
            }
        }
        name = displayName
    }
    Box(modifier) {
        if (name.isEmpty()) Text(L("Name"), style = TextStyles.body, color = palette.tertiaryLabel)
        BasicTextField(
            value = name,
            onValueChange = { name = it.limited(TextLimit.categoryName) },
            singleLine = true,
            textStyle = TextStyles.body.copy(color = palette.label),
            cursorBrush = SolidColor(palette.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(requester)
                .onFocusChanged {
                    if (hadFocus && !it.isFocused) commit()
                    hadFocus = it.isFocused
                },
        )
    }
}
