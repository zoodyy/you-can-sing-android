package net.youcansing.learn2sing.screens.exercises

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.community.PublishCheck
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.i18n.LanguageManager
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.ExerciseDates
import net.youcansing.learn2sing.model.ExerciseTimestamps
import net.youcansing.learn2sing.model.ExerciseVisibility
import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.MIDIText
import net.youcansing.learn2sing.model.VocalRange
import net.youcansing.learn2sing.model.clearsMinimumPublicDuration
import net.youcansing.learn2sing.model.contentDuration
import net.youcansing.learn2sing.model.hiPitch
import net.youcansing.learn2sing.model.isSamePublicName
import net.youcansing.learn2sing.model.loPitch
import net.youcansing.learn2sing.model.maxSpeedPerRepeat
import net.youcansing.learn2sing.model.minimumPublicDuration
import net.youcansing.learn2sing.model.timeline
import net.youcansing.learn2sing.profile.AccountBlock
import net.youcansing.learn2sing.profile.UserProfile
import net.youcansing.learn2sing.screens.AppNavigation
import net.youcansing.learn2sing.screens.ExerciseRoute
import net.youcansing.learn2sing.screens.playback.SceneLayout
import net.youcansing.learn2sing.screens.playback.ScenePaints
import net.youcansing.learn2sing.screens.playback.collapsingPreviewCrop
import net.youcansing.learn2sing.screens.playback.drawPlaybackScene
import net.youcansing.learn2sing.screens.settings.SettingsScreenID
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.store.localizedName
import net.youcansing.learn2sing.ui.ButtonRow
import net.youcansing.learn2sing.ui.ChoiceDialog
import net.youcansing.learn2sing.ui.ConfirmDialog
import net.youcansing.learn2sing.ui.Form
import net.youcansing.learn2sing.ui.FormRow
import net.youcansing.learn2sing.ui.LabelRow
import net.youcansing.learn2sing.ui.LocalNav
import net.youcansing.learn2sing.ui.MessageDialog
import net.youcansing.learn2sing.ui.PickerRow
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.SliderRow
import net.youcansing.learn2sing.ui.StepperRow
import net.youcansing.learn2sing.ui.TextFieldRow
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.ToastCenter
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.visuals.RepetitionCounterPosition
import net.youcansing.learn2sing.visuals.VisualSettings
import net.youcansing.learn2sing.visuals.playbackBeatWidth
import net.youcansing.learn2sing.visuals.playbackKeyboardWidth
import java.util.UUID
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** What an open settings screen remembers across the note editor being pushed over it:
 *  the exercise as it was opened, to undo back to. */
private class SettingsSession(
    val openState: Exercise,
    val openNotes: List<MIDINote>,
    val openLabels: List<MIDIText>,
    val openDates: ExerciseTimestamps?,
    val wasWithinLengthRuleOnOpen: Boolean,
)

private val sessions = HashMap<UUID, SettingsSession>()

private fun formattedLength(seconds: Double): String =
    MeasureFormat.getInstance(LanguageManager.language.locale, MeasureFormat.FormatWidth.WIDE)
        .format(Measure(floor(max(0.0, seconds)).toInt(), MeasureUnit.SECOND))

@Composable
fun ExerciseSettingsScreen(id: UUID) {
    val nav = LocalNav.current
    val exercise = ExerciseStore.exercise(id) ?: return
    ExerciseStore.patternRevision
    val pattern = ExerciseStore.notes(id)
    val labels = ExerciseStore.texts(id)
    fun update(transform: (Exercise) -> Exercise) {
        val current = ExerciseStore.exercise(id) ?: return
        ExerciseStore.update(transform(current))
    }

    val returning = remember(id) { sessions.containsKey(id) }
    val session = remember(id) {
        sessions.getOrPut(id) {
            SettingsSession(
                exercise, pattern, labels, ExerciseDates.timestamps(id),
                exercise.visibility != ExerciseVisibility.Public || clearsMinimumPublicDuration(exercise.contentDuration(pattern)),
            )
        }
    }

    var isConfirmingDelete by remember { mutableStateOf(false) }
    var warning by remember { mutableStateOf<Pair<String, String>?>(null) }
    var isWarningNoUsername by remember { mutableStateOf(false) }
    var isResolvingTooShort by remember { mutableStateOf(false) }
    var isPublishing by remember { mutableStateOf(false) }

    val contentLength = exercise.contentDuration(pattern)
    val isLongEnough = clearsMinimumPublicDuration(contentLength)

    fun enforcePublicMinimumLength() {
        val ex = ExerciseStore.exercise(id) ?: return
        if (!session.wasWithinLengthRuleOnOpen || ex.visibility != ExerciseVisibility.Public ||
            clearsMinimumPublicDuration(ex.contentDuration(ExerciseStore.notes(id))) || isResolvingTooShort) return
        isResolvingTooShort = true
    }

    fun isPublicNameTaken(): Boolean {
        val ex = ExerciseStore.exercise(id) ?: return false
        return ExerciseStore.exercises.any { it.id != id && it.visibility == ExerciseVisibility.Public && isSamePublicName(it.name, ex.name) }
    }

    fun demoteIfNameTaken() {
        val ex = ExerciseStore.exercise(id) ?: return
        if (ex.visibility != ExerciseVisibility.Public || !isPublicNameTaken()) return
        update { it.copy(visibility = ExerciseVisibility.Private) }
        warning = L("Name Already Public") to L("You already have a public exercise named “%s”. Each of your public exercises needs a unique name, so this one stays private.", ex.name)
    }

    fun meetsPublicRules(): Boolean {
        if (UserProfile.currentUsername.isEmpty()) {
            isWarningNoUsername = true
            return false
        }
        if (!isLongEnough) {
            warning = L("Too Short to Publish") to L("This exercise lasts %1\$s. A public exercise has to last at least %2\$s, counting all of its repetitions together, so this one stays private.",
                formattedLength(contentLength), formattedLength(minimumPublicDuration))
            return false
        }
        if (isPublicNameTaken()) {
            warning = L("Name Already Public") to L("You already have a public exercise named “%s”. Each of your public exercises needs a unique name, so this one stays private.", exercise.name)
            return false
        }
        return true
    }

    fun requestPublic() {
        if (exercise.visibility == ExerciseVisibility.Public || isPublishing) return
        if (AccountBlock.isBlocked) {
            warning = L("Account Blocked") to AccountBlock.message()
            AppScope.launch { CommunitySync.checkPublishing() }
            return
        }
        if (!meetsPublicRules()) return
        isPublishing = true
        AppScope.launch {
            val check = CommunitySync.checkPublishing()
            isPublishing = false
            if (check == PublishCheck.Blocked || AccountBlock.isBlocked) {
                warning = L("Account Blocked") to AccountBlock.message()
            } else if (meetsPublicRules()) {
                update { it.copy(visibility = ExerciseVisibility.Public, uploaderName = UserProfile.currentUsername) }
            }
        }
    }

    LaunchedEffect(Unit) { if (returning) enforcePublicMinimumLength() }
    DisposableEffect(id) {
        onDispose {
            AppScope.launch { CommunitySync.seedDifficulty(id) }
            val ex = ExerciseStore.exercise(id)
            if (ex != null && session.wasWithinLengthRuleOnOpen && ex.visibility == ExerciseVisibility.Public &&
                !clearsMinimumPublicDuration(ex.contentDuration(ExerciseStore.notes(id)))) {
                ExerciseStore.update(ex.copy(visibility = ExerciseVisibility.Private))
            }
            if (nav.routes.none { it == ExerciseRoute.Settings(id) }) sessions.remove(id)
        }
    }

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    Screen(title = exercise.localizedName) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val previewWidth = maxWidth - 40.dp
            val previewSize = min(previewWidth.value, maxHeight.value / 2).dp
            val previewHeight = if (pattern.isEmpty()) 0.dp else previewSize + 12.dp
            val scrollOffset by remember {
                derivedStateOf {
                    if (listState.firstVisibleItemIndex > 0) Float.MAX_VALUE / 4
                    else listState.firstVisibleItemScrollOffset.toFloat()
                }
            }
            Form(state = listState, contentPadding = PaddingValues(top = padding.calculateTopPadding() + previewHeight)) {
                section(L("Name")) {
                    row {
                        var name by remember { mutableStateOf(exercise.name) }
                        TextFieldRow(name, {
                            name = it
                            update { e -> e.copy(name = it) }
                        }, L("Name"), help = L("What this exercise is called in your lists."),
                            modifier = Modifier.onFocusChanged { if (!it.isFocused) demoteIfNameTaken() })
                    }
                }
                section(L("Description")) {
                    row {
                        var details by remember { mutableStateOf(exercise.details) }
                        TextFieldRow(details, {
                            details = it
                            update { e -> e.copy(details = it) }
                        }, L("Shown before the exercise starts"), singleLine = false, minLines = 3,
                            help = L("Your note on what to do, shown on the screen before the exercise starts."))
                    }
                }
                section {
                    row {
                        LabelRow(L("Edit MIDI"), icon = Icons.Filled.Piano,
                            help = L("Opens the note editor, where you draw this exercise's notes and write labels on them.")) {
                            nav.push(ExerciseRoute.Edit(id))
                        }
                    }
                }
                section(L("Pitch")) {
                    row {
                        val s = exercise.pitchShift
                        val unit = if (abs(s) == 1) L("semitone") else L("semitones")
                        StepperRow(L("Transpose"), "${if (s > 0) "+" else ""}$s $unit",
                            onDecrement = { update { it.copy(pitchShift = max(-24, it.pitchShift - 1)) } },
                            onIncrement = { update { it.copy(pitchShift = min(24, it.pitchShift + 1)) } },
                            canDecrement = s > -24, canIncrement = s < 24,
                            help = L("Moves every note of the exercise up or down by this many semitones. 12 is a whole octave."))
                    }
                }
                section(L("Tempo")) {
                    row {
                        SliderRow(
                            value = exercise.bpm.toFloat(),
                            onValueChange = { v -> update { it.copy(bpm = Math.round(v).toDouble()) } },
                            range = 40f..240f,
                            title = L("Tempo"),
                            valueText = L("%d BPM", exercise.bpm.toInt()),
                            help = L("How fast the exercise is played, in beats per minute."),
                            onValueChangeFinished = { enforcePublicMinimumLength() },
                        )
                    }
                }
                section(L("Repetition")) {
                    row {
                        NumberRow(L("Repeat"), exercise.repeatCount.toString(), L("time(s)"),
                            L("How many times the pattern is played in a row."), signed = false,
                            onCommit = { text ->
                                val value = max(1, text.toIntOrNull() ?: exercise.repeatCount)
                                update { it.copy(repeatCount = value, switchDirectionAfter = it.switchDirectionAfter.coerceIn(0, max(0, value - 1))) }
                                enforcePublicMinimumLength()
                            })
                    }
                    if (exercise.repeatCount > 1) {
                        row {
                            NumberRow(L("Transpose per repetition"), exercise.transposePerRepeat.toString(), L("semitone(s)"),
                                L("Each repetition starts this many semitones above the one before it. A negative value works downward."),
                                signed = true, onCommit = { text ->
                                    text.toIntOrNull()?.let { v -> update { it.copy(transposePerRepeat = v) } }
                                })
                        }
                        if (exercise.repeatCount > 2 && exercise.transposePerRepeat != 0) {
                            row {
                                NumberRow(L("Switch transposing direction after"), exercise.switchDirectionAfter.toString(), L("Repetitions"),
                                    L("After this many repetitions the transposing turns around, so the exercise climbs and then comes back down. 0 never turns."),
                                    signed = false, onCommit = { text ->
                                        text.toIntOrNull()?.let { v -> update { it.copy(switchDirectionAfter = v.coerceIn(0, max(0, it.repeatCount - 1))) } }
                                    })
                            }
                        }
                        row {
                            NumberRow(L("Speed up per repetition"), exercise.speedPerRepeat.toString(), L("BPM"),
                                L("Each repetition is played this many BPM faster than the one before it. A negative value slows it down."),
                                signed = true, onCommit = { text ->
                                    text.toIntOrNull()?.let { v -> update { it.copy(speedPerRepeat = v.coerceIn(-maxSpeedPerRepeat, maxSpeedPerRepeat)) } }
                                    enforcePublicMinimumLength()
                                })
                        }
                        row {
                            val between = exercise.beatsBetweenReps
                            NumberRow(L("Time between reps"), if (between == floor(between)) between.toLong().toString() else between.toString(),
                                L("beat(s)"), L("Silent beats left between one repetition and the next, to breathe in."),
                                signed = false, decimal = true, onCommit = { text ->
                                    text.replace(',', '.').toDoubleOrNull()?.let { v -> update { it.copy(beatsBetweenReps = max(0.0, v)) } }
                                    enforcePublicMinimumLength()
                                })
                        }
                    }
                }
                if (!ExerciseStore.isBundled(id)) {
                    section(L("Visibility")) {
                        row {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    PickerRow(
                                        title = L("Visibility"),
                                        options = ExerciseVisibility.entries,
                                        selected = if (isPublishing) ExerciseVisibility.Public else exercise.visibility,
                                        label = { if (it == ExerciseVisibility.Public) L("Public") else L("Private") },
                                        onSelect = { v ->
                                            if (v == ExerciseVisibility.Public) requestPublic()
                                            else update { it.copy(visibility = ExerciseVisibility.Private) }
                                        },
                                        enabled = !isPublishing,
                                        help = L("Public exercises appear on the Community tab. Only an exercise lasting at least %s, counting all of its repetitions together, can be made public.",
                                            formattedLength(minimumPublicDuration)),
                                    )
                                }
                                if (isPublishing) CircularProgressIndicator(Modifier.padding(end = 12.dp).size(18.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                }
                section {
                    row {
                        ButtonRow(L("Delete Exercise"), { isConfirmingDelete = true }, icon = Icons.Filled.Delete,
                            destructive = true, centered = true,
                            help = L("Deletes this exercise, its notes and its scores. This cannot be undone."))
                    }
                }
            }
            if (pattern.isNotEmpty()) {
                Box(Modifier.padding(top = padding.calculateTopPadding()).fillMaxWidth().background(palette.groupedBackground)) {
                    ExercisePlaybackPreview(exercise, pattern, labels, previewWidth, previewSize, scrollOffset)
                }
            }
        }
    }

    if (isConfirmingDelete) {
        ConfirmDialog(L("Delete Exercise?"), L("“%s” and its MIDI pattern will be deleted. This cannot be undone.", exercise.name),
            L("Delete"), destructive = true, onDismiss = { isConfirmingDelete = false }, onConfirm = {
                ToastCenter.suppressNext()
                sessions.remove(id)
                nav.pop()
                AppScope.launch { ExerciseStore.delete(id) }
            })
    }
    warning?.let { (title, message) -> MessageDialog(title, message, onDismiss = { warning = null }) }
    if (isWarningNoUsername) {
        ChoiceDialog(L("Username Needed"),
            L("Exercises on the Community tab are shown with the username of whoever shared them, so you need one before you can make an exercise public. This one stays private in the meantime."),
            listOf(L("Choose a Username") to { AppNavigation.openSettings(SettingsScreenID.Profile) }),
            onDismiss = { isWarningNoUsername = false })
    }
    if (isResolvingTooShort) {
        ChoiceDialog(L("Too Short to Stay Public"),
            L("A public exercise has to last at least %1\$s, counting all of its repetitions together, and your changes bring this one down to %2\$s. Make it private, or undo everything you have changed since you opened its settings.",
                formattedLength(minimumPublicDuration), formattedLength(contentLength)),
            listOf(
                L("Make Private") to { update { it.copy(visibility = ExerciseVisibility.Private) } },
                L("Undo My Changes") to {
                    ExerciseStore.restorePattern(session.openNotes, session.openLabels, id)
                    ExerciseStore.update(session.openState)
                    ExerciseDates.restore(session.openDates, id)
                },
            ),
            onDismiss = { isResolvingTooShort = false }, cancelLabel = null)
    }
}

/** A number typed into a row, as the iOS settings' number fields: committed when the
 *  field loses focus or Done is pressed, with a ± key for signed values. */
@Composable
private fun NumberRow(title: String, value: String, unit: String, help: String, signed: Boolean, decimal: Boolean = false,
                      onCommit: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    FormRow(help = help) {
        Text(title, style = TextStyles.body, color = palette.label, modifier = Modifier.weight(1f))
        if (signed && focused) {
            Text("±", style = TextStyles.title3, color = palette.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        text = if (text.startsWith("-")) text.removePrefix("-") else "-$text"
                    }
                    .explain(L("Turns the number in the field from plus to minus and back, since the number pad has no minus key."))
                    .padding(horizontal = 8.dp))
        }
        BasicTextField(
            value = text,
            onValueChange = { new -> text = new.filter { it.isDigit() || it == '-' || (decimal && (it == '.' || it == ',')) } },
            singleLine = true,
            textStyle = TextStyles.body.copy(color = palette.label, textAlign = TextAlign.End),
            cursorBrush = SolidColor(palette.accent),
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
                imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onCommit(text) }),
            modifier = Modifier
                .width(60.dp)
                .onFocusChanged {
                    if (focused && !it.isFocused) onCommit(text)
                    focused = it.isFocused
                },
        )
        Text(unit, style = TextStyles.body, color = palette.secondaryLabel)
    }
}

/**
 * The exercise as it will play, drawn above its settings with every setting applied, and
 * shrinking to the band its notes are in as the form scrolls up. Drag it sideways to look
 * further along.
 */
@Composable
fun ExercisePlaybackPreview(exercise: Exercise, pattern: List<MIDINote>, labels: List<MIDIText>,
                            width: androidx.compose.ui.unit.Dp, fullHeight: androidx.compose.ui.unit.Dp, scrollOffset: Float) {
    val vocalRangeRaw by stringPref(VocalRange.storageKey, "")
    val timeline = remember(exercise, pattern, labels, vocalRangeRaw) {
        exercise.timeline(pattern, labels, VocalRange.from(vocalRangeRaw))
    }
    val visuals = remember { VisualSettings.current.copy(showRepetitionCounter = true, repetitionCounterPosition = RepetitionCounterPosition.BottomRight) }
    val density = LocalDensity.current
    val d = density.density
    val paints = remember(d) { ScenePaints(d, visuals.textFont) }
    val widthPx = with(density) { width.toPx() }
    val heightPx = with(density) { fullHeight.toPx() }
    val keyboardWidth = if (visuals.showKeyboard) playbackKeyboardWidth * d else 0f
    val beatPx = (playbackBeatWidth * d * visuals.horizontalZoom).toFloat()
    val playheadX = widthPx / 3
    val rowHeight = run {
        val base = (heightPx / (hiPitch - loPitch + 1) * visuals.verticalZoom).toFloat()
        if (!visuals.followNotesVertically || timeline.maxExtent <= 0) base
        else min(base, ((heightPx / 2) / (timeline.maxExtent + 1)).toFloat())
    }
    var first = Double.POSITIVE_INFINITY
    var last = Double.NEGATIVE_INFINITY
    timeline.notes.forEach { first = min(first, it.beat); last = max(last, it.beat + it.length) }
    timeline.texts.forEach { first = min(first, it.centreBeat); last = max(last, it.centreBeat) }
    if (first > last) { first = 0.0; last = 0.0 }
    fun clamped(beat: Double) = min(max(beat, first), last)
    val framedBeat = (timeline.notes.minOfOrNull { it.beat } ?: first) + (playheadX - keyboardWidth) / beatPx
    var draggedBeat by remember { mutableStateOf<Double?>(null) }
    val beat = clamped(draggedBeat ?: framedBeat)

    fun centerPitch(at: Double): Double {
        val centers = timeline.centers
        if (!visuals.followNotesVertically || centers.isEmpty()) return (hiPitch + loPitch) / 2.0
        val index = min(centers.size - 1, timeline.repeats.index(at))
        val previous = centers[max(0, index - 1)]
        val t = min(max(at - timeline.repeats.starts[index], 0.0), 1.0)
        return previous + (centers[index] - previous) * (t * t * (3 - 2 * t))
    }

    val (bandTop, bandBottom) = if (visuals.followNotesVertically && timeline.centers.isNotEmpty()) {
        val half = ((timeline.maxExtent + 1.5) * rowHeight).toFloat()
        heightPx / 2 - half to heightPx / 2 + half
    } else {
        val center = (hiPitch + loPitch) / 2.0
        fun y(pitch: Double) = (heightPx / 2 - (pitch - center) * rowHeight).toFloat()
        val pitches = timeline.notes.map { it.pitch.toDouble() } + timeline.texts.map { it.pitch.toDouble() }
        if (pitches.isEmpty()) 0f to heightPx else y(pitches.max() + 1.5) to y(pitches.min() - 1.5)
    }
    val (cropTop, cropBottom) = collapsingPreviewCrop(heightPx, bandTop, bandBottom, scrollOffset, 44 * d)
    val visibleHeight = with(density) { (heightPx - cropTop - cropBottom).toDp() }
    val totalReps = max(1, exercise.repeatCount)

    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(width, visibleHeight)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
                .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                .pointerInput(timeline) {
                    var anchor = 0.0
                    var moved = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { anchor = beat; moved = 0f },
                    ) { change, amount ->
                        change.consume()
                        moved += amount
                        draggedBeat = clamped(anchor - moved / beatPx)
                    }
                }
                .explain(L("This exercise as it will play, with the settings below already applied. Drag it sideways to look further along."))
        ) {
            Canvas(Modifier.cropped(widthPx.toInt(), heightPx.toInt(), cropTop)) {
                val layout = SceneLayout(size, keyboardWidth, rowHeight, beatPx, playheadX, centerPitch(beat))
                val repetition = if (totalReps > 1 && timeline.repeats.count > 0)
                    (min(totalReps - 1, timeline.repeats.index(beat)) + 1) to totalReps else null
                drawPlaybackScene(layout, beat, timeline.notes, timeline.texts, Path(), null, visuals, paints, d,
                    repetition, cropTop, cropBottom, 0f, timeline.repeats)
            }
        }
    }
}

private fun Modifier.cropped(widthPx: Int, heightPx: Int, top: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(widthPx, heightPx))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, -top.toInt()) }
}
