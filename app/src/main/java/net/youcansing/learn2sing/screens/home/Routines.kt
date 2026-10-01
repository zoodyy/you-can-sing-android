package net.youcansing.learn2sing.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Routine
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.store.localizedName
import net.youcansing.learn2sing.ui.BottomBar
import net.youcansing.learn2sing.ui.DragHandle
import net.youcansing.learn2sing.ui.ExerciseList
import net.youcansing.learn2sing.ui.ExerciseListRow
import net.youcansing.learn2sing.ui.ExerciseListSection
import net.youcansing.learn2sing.ui.FormCell
import net.youcansing.learn2sing.ui.FormRow
import net.youcansing.learn2sing.ui.PatternThumbnail
import net.youcansing.learn2sing.ui.PrimaryButton
import net.youcansing.learn2sing.ui.QueueSkipButton
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.SectionHeader
import net.youcansing.learn2sing.ui.TextFieldRow
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.ui.rememberReorderState
import net.youcansing.learn2sing.ui.reorderableItems
import java.util.UUID

@Composable
private fun RoutineExerciseRowContent(exerciseID: UUID, modifier: Modifier = Modifier) {
    ExerciseStore.patternRevision
    val pattern = ExerciseStore.notes(exerciseID)
    Text(ExerciseStore.exercise(exerciseID)?.localizedName ?: "", style = TextStyles.body, color = palette.label,
        maxLines = 1, modifier = modifier)
    if (pattern.isNotEmpty()) PatternThumbnail(pattern)
}

/** A routine's own screen: its name, description and the exercises it plays. */
@Composable
fun RoutineEditScreen(routineID: UUID, onAddExercises: () -> Unit) {
    val routine = ExerciseStore.routines.firstOrNull { it.id == routineID } ?: return
    var name by rememberSaveable { mutableStateOf(routine.name) }
    var details by rememberSaveable { mutableStateOf(routine.details) }
    var deleting by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState)
    Screen(
        title = L("Edit Routine"),
        actions = {
            IconButton(onClick = { deleting = !deleting },
                modifier = Modifier.explain(L("Swaps the drag handles for delete buttons, to take exercises off this list. They stay in your library."))) {
                Icon(if (deleting) Icons.Filled.Delete else Icons.Outlined.Delete, L("Delete"))
            }
            IconButton(onClick = onAddExercises,
                modifier = Modifier.explain(L("Opens your library, where you check the exercises this list is made of."))) {
                Icon(Icons.Filled.Add, L("Add Exercises"))
            }
        },
    ) { padding ->
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(palette.groupedBackground),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 24.dp)) {
            item { SectionHeader(L("Name")) }
            item {
                FormCell(true, true) {
                    TextFieldRow(name, {
                        name = it
                        ExerciseStore.renameRoutine(routineID, it.trim())
                    }, L("Name"), help = L("What this routine is called on the Home tab."))
                }
            }
            item { SectionHeader(L("Description")) }
            item {
                FormCell(true, true) {
                    TextFieldRow(details, {
                        details = it
                        ExerciseStore.setRoutineDetails(routineID, it)
                    }, L("Shown before the routine starts"), singleLine = false, minLines = 3,
                        help = L("Your note on this routine, shown on the screen before it starts."))
                }
            }
            item { SectionHeader(L("Exercises")) }
            val ids = routine.exerciseIDs
            reorderableItems(reorder, ids, key = { it }, onMove = { from, to ->
                ExerciseStore.moveRoutineExercises(routineID, from, to)
            }) { index, exerciseID, handle, _ ->
                FormCell(isFirst = index == 0, isLast = index == ids.lastIndex) {
                    FormRow(help = L("The exercises this routine plays, in order. Drag by the handle on the right to rearrange them.")) {
                        RoutineExerciseRowContent(exerciseID, Modifier.weight(1f))
                        if (deleting) {
                            IconButton(onClick = { ExerciseStore.removeExercise(exerciseID, routineID) }) {
                                Icon(Icons.Filled.RemoveCircle, L("Remove"), tint = palette.destructive)
                            }
                        } else DragHandle(handle)
                    }
                }
            }
        }
    }
}

/**
 * The screen before a queue of exercises is played: a routine's, or the Home tab's
 * recommendations. Its order can be rearranged, shuffled or trimmed for this run only.
 */
@Composable
fun ExerciseQueueIntroScreen(
    order: List<UUID>,
    onOrderChange: (List<UUID>) -> Unit,
    title: String,
    heading: Pair<String, String>? = null,
    startTitle: String = L("Start Routine"),
    onSelect: ((UUID) -> Unit)? = null,
    onReload: (() -> Unit)? = null,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    onStart: () -> Unit,
) {
    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState)
    Screen(title = title, actions = actions) { padding ->
        Column(Modifier.fillMaxSize()) {
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth().background(palette.groupedBackground),
                contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 16.dp)) {
                heading?.let { (name, rawDetails) ->
                    item {
                        val details = rawDetails.trim()
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .explain(L("The name and description of this routine, as written on its edit screen."))
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(name, style = TextStyles.largeTitle, color = palette.label)
                            Text(details.ifEmpty { L("No description.") }, style = TextStyles.body, color = palette.secondaryLabel)
                        }
                    }
                }
                item {
                    SectionHeader(L("Exercise Queue")) {
                        IconButton(onClick = { onOrderChange(order.shuffled()) },
                            modifier = Modifier.size(32.dp).explain(L("Puts the exercises below in a random order for this run only."))) {
                            Icon(Icons.Filled.Shuffle, L("Shuffle Exercises"), tint = palette.accent)
                        }
                    }
                }
                reorderableItems(reorder, order, key = { it }, onMove = { from, to ->
                    val moved = order.toMutableList()
                    moved.add(to, moved.removeAt(from))
                    onOrderChange(moved)
                }) { index, exerciseID, handle, _ ->
                    FormCell(isFirst = index == 0, isLast = index == order.lastIndex) {
                        FormRow(
                            onClick = onSelect?.let { { it(exerciseID) } },
                            help = L("Tap to start here instead of at the top. Drag to reorder, or swipe left to leave it out. This is for this run only, and the list itself is left as it is."),
                        ) {
                            RoutineExerciseRowContent(exerciseID, Modifier.weight(1f))
                            IconButton(onClick = { onOrderChange(order.filter { it != exerciseID }) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Filled.RemoveCircle, L("Remove"), tint = palette.destructive.copy(alpha = 0.8f))
                            }
                            DragHandle(handle)
                        }
                    }
                }
            }
            BottomBar {
                if (onReload != null) {
                    QueueSkipButton(L("Reload Recommendations"),
                        L("Puts together a new list in place of this one. The exercises shown now count as sung, so they are less likely to be picked again."),
                        onReload, icon = Icons.Filled.Refresh)
                }
                PrimaryButton(startTitle, onStart, Modifier.weight(1f), enabled = order.isNotEmpty(),
                    help = L("Sings the exercises above one after the other, from the top."))
            }
        }
    }
}

@Composable
fun RoutineIntroScreen(
    routine: Routine,
    order: List<UUID>,
    onOrderChange: (List<UUID>) -> Unit,
    onSettings: () -> Unit,
    onSelect: ((UUID) -> Unit)? = null,
    onStart: () -> Unit,
) {
    ExerciseQueueIntroScreen(
        order = order,
        onOrderChange = onOrderChange,
        title = routine.name,
        heading = routine.name to routine.details,
        onSelect = onSelect,
        onStart = onStart,
        actions = {
            IconButton(onClick = onSettings,
                modifier = Modifier.explain(L("Opens this routine's own screen, where its name, description and exercises are kept."))) {
                Icon(Icons.Filled.Tune, L("Edit Routine"))
            }
        },
    )
}

/** The library with a tick per exercise: what a routine or the whitelist is made of. */
@Composable
fun ExerciseMultiPickerScreen(selectedIDs: Set<UUID>?, onToggle: (UUID) -> Unit, title: String = L("Add Exercises")) {
    var collapsed by rememberSaveable { mutableStateOf(setOf<String>()) }
    ExerciseStore.patternRevision
    val exercises = ExerciseStore.exercises
    val categories = ExerciseStore.categories
    fun rows(list: List<net.youcansing.learn2sing.model.Exercise>) = list.map {
        ExerciseListRow(it, ExerciseStore.notes(it.id), isSelected = selectedIDs?.contains(it.id))
    }
    val sections = buildList {
        for (category in categories) {
            val items = exercises.filter { it.category == category }
            val isCollapsed = category in collapsed
            add(ExerciseListSection(category, isCollapsed, items.size, if (isCollapsed) emptyList() else rows(items)))
        }
        val uncategorized = exercises.filter { it.category.isEmpty() || it.category !in categories }
        if (uncategorized.isNotEmpty()) add(ExerciseListSection("", false, uncategorized.size, rows(uncategorized)))
    }
    Screen(title = title) { padding ->
        ExerciseList(
            sections = sections,
            contentPadding = padding,
            onSelect = { id, _ -> onToggle(id) },
            onToggleCollapse = { category -> collapsed = if (category in collapsed) collapsed - category else collapsed + category },
        )
    }
}

@Composable
fun RoutineExercisePickerScreen(routineID: UUID) {
    ExerciseMultiPickerScreen(
        selectedIDs = ExerciseStore.routines.firstOrNull { it.id == routineID }?.exerciseIDs?.toSet() ?: emptySet(),
        onToggle = { ExerciseStore.toggleExercise(it, routineID) },
    )
}

@Composable
fun RecommendationWhitelistScreen() {
    ExerciseMultiPickerScreen(
        selectedIDs = ExerciseStore.recommendationWhitelist,
        onToggle = { ExerciseStore.toggleWhitelisted(it) },
        title = L("Whitelisted Exercises"),
    )
}
