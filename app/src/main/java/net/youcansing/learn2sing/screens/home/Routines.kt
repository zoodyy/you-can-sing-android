package net.youcansing.learn2sing.screens.home

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import net.youcansing.learn2sing.model.limited
import net.youcansing.learn2sing.model.TextLimit
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.UnfoldMore
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.model.RecommendedExercises
import net.youcansing.learn2sing.ui.Durations
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.RemoveCircleOutline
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
import androidx.compose.ui.Modifier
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
private fun RoutineExerciseRowContent(exerciseID: UUID, modifier: Modifier = Modifier, isSung: Boolean = false) {
    ExerciseStore.patternRevision
    val pattern = ExerciseStore.notes(exerciseID)
    // On the recommendation queue an exercise already sung from it wears a check mark
    // right after its name, where a Community row has its uploader's name.
    androidx.compose.foundation.layout.Row(modifier, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(ExerciseStore.exercise(exerciseID)?.localizedName ?: "", style = TextStyles.body, color = palette.label,
            maxLines = 1, modifier = Modifier.weight(1f, fill = false))
        if (isSung) Icon(Icons.Filled.Check, L("Already sung"), tint = palette.secondaryLabel, modifier = Modifier.size(16.dp))
    }
    if (pattern.isNotEmpty()) PatternThumbnail(pattern)
}

/** What the time button on the recommendation card's queue screen works with. */
class QueueTime(
    /** How long singing the queue through once takes, in seconds. */
    val seconds: Int,
    /** The time the queue was put together to fill, in minutes. */
    val targetMinutes: Int,
    /** Put a new queue together to fill this many minutes. */
    val onRetarget: (Int) -> Unit,
)

/** The button beside the recommendation queue's heading: how long the queue takes,
 *  written as the Home tab's card writes it. A tap opens a wheel of other times to put
 *  the queue together to fill instead. */
@Composable
private fun QueueTimeButton(time: QueueTime) {
    var picking by remember { mutableStateOf(false) }
    val length = Durations.practice(time.seconds)
    androidx.compose.foundation.layout.Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable { picking = true }
            .semantics(mergeDescendants = true) {
                contentDescription = L("Queue Length")
                stateDescription = length
            }
            .explain(L("How long the exercises below take. Tap to choose another time, and a new list is put together to fill it. Your daily practice goal stays as it is."))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Filled.Schedule, null, tint = palette.accent, modifier = Modifier.size(16.dp))
        Text(length, style = TextStyles.subheadline, color = palette.accent)
        Icon(Icons.Filled.UnfoldMore, null, tint = palette.accent, modifier = Modifier.size(14.dp))
    }
    if (picking) QueueTargetPicker(time.targetMinutes, time.onRetarget) { picking = false }
}

/** The time to put the queue together to fill, a whole number of minutes up to three
 *  hours. The queue is put together anew each time the choice changes, so there is
 *  nothing to confirm. */
@Composable
private fun QueueTargetPicker(minutes: Int, onChange: (Int) -> Unit, onDismiss: () -> Unit) {
    val range = RecommendedExercises.queueMinutesRange
    var chosen by remember { mutableStateOf(minutes.coerceIn(range.first, range.last)) }
    val locale = LanguageManager.language.locale
    val format = android.icu.text.MeasureFormat.getInstance(locale, android.icu.text.MeasureFormat.FormatWidth.SHORT)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(L("Target Time"), modifier = Modifier.explain(L("Turn the wheel and a new list is put together to fill that time. It only applies to the list on this screen, and your daily practice goal stays as it is.")))
        },
        text = {
            net.youcansing.learn2sing.ui.WheelPicker(
                values = range.toList(), selected = chosen,
                label = { format.format(android.icu.util.Measure(it, android.icu.util.MeasureUnit.MINUTE)) },
                onSelect = { chosen = it; onChange(it) },
            )
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(L("Done")) } },
    )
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
                    TextFieldRow(name, { typed ->
                        val held = typed.limited(TextLimit.routineName)
                        name = held
                        ExerciseStore.renameRoutine(routineID, held.trim())
                    }, L("Name"), help = L("What this routine is called on the Home tab."))
                }
            }
            item { SectionHeader(L("Description")) }
            item {
                FormCell(true, true) {
                    TextFieldRow(details, { typed ->
                        val held = typed.limited(TextLimit.routineDetails)
                        details = held
                        ExerciseStore.setRoutineDetails(routineID, held)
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
    startHelp: String = L("Sings the exercises above one after the other, from the top."),
    /** The queued exercises already sung from this queue, checked off in their rows. */
    sung: Set<UUID> = emptySet(),
    /** The time button beside the queue's heading; only the recommendation queue has one. */
    time: QueueTime? = null,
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
                    SectionHeader(L("Exercise Queue"), besideText = time?.let { t -> { QueueTimeButton(t) } }) {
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
                        net.youcansing.learn2sing.ui.SwipeActionRow(
                            onAction = { onOrderChange(order.filter { it != exerciseID }) },
                            title = L("Remove"), icon = Icons.Filled.RemoveCircleOutline,
                        ) {
                            val isSung = exerciseID in sung
                            FormRow(
                                onClick = onSelect?.let { { it(exerciseID) } },
                                help = if (isSung) L("The check mark means you already sang this exercise from this list. Tap to start here, drag to reorder, or swipe left to leave it out.")
                                    else L("Tap to start here instead of at the top. Drag to reorder, or swipe left to leave it out. This is for this run only, and the list itself is left as it is."),
                            ) {
                                RoutineExerciseRowContent(exerciseID, Modifier.weight(1f), isSung)
                                DragHandle(handle)
                            }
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
                PrimaryButton(startTitle, onStart, Modifier.weight(1f), enabled = order.isNotEmpty(), help = startHelp)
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
