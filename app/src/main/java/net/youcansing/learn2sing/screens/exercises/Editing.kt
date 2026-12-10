package net.youcansing.learn2sing.screens.exercises

import android.graphics.Paint
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BackHand
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.audio.AudioRouteManager
import net.youcansing.learn2sing.audio.ExercisePlayer
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.ExerciseDates
import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.MIDIText
import net.youcansing.learn2sing.model.hiPitch
import net.youcansing.learn2sing.model.isBlack
import net.youcansing.learn2sing.model.loPitch
import net.youcansing.learn2sing.model.midiTextBeat
import net.youcansing.learn2sing.model.midiTextChipWidth
import net.youcansing.learn2sing.model.midiTextFontSize
import net.youcansing.learn2sing.model.pitchName
import net.youcansing.learn2sing.profile.ProfileSync
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.store.localizedName
import net.youcansing.learn2sing.ui.ChoiceDialog
import net.youcansing.learn2sing.ui.LocalNav
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.TextInputDialog
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.ToastCenter
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.visuals.AppAccent
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private const val rowH = 22f
private const val beatW = 52f
private const val pianoW = 52f
private const val beatsPerMeasure = 4
private const val freeMeasures = 4
private val totalRows = hiPitch - loPitch + 1
private val gridH = totalRows * rowH
private const val rulerH = 26f
private const val minLength = 0.25
private const val beatEpsilon = 1e-9

private enum class Tool { Pen, Text, Erase, Hand }
private enum class ResizeEdge { Leading, Trailing }

private sealed class Interaction {
    data object Idle : Interaction()
    data class Creating(val note: MIDINote, val anchor: Double) : Interaction()
    data class PendingNote(val pitch: Int, val origin: Double) : Interaction()
    data class Resizing(val id: UUID, val edge: ResizeEdge) : Interaction()
    data class MovingNote(val id: UUID, val grabDX: Double) : Interaction()
    data class PendingText(val point: Offset) : Interaction()
    data class MovingText(val id: UUID, val grabDX: Double, val moved: Boolean) : Interaction()
    data object DeadSpace : Interaction()
    data object Erasing : Interaction()
}

/** An eraser glyph (Material Design Icons' "eraser"), which the Material set lacks. */
private val EraserIcon: ImageVector by lazy {
    ImageVector.Builder("Eraser", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(PathParser().parsePathString(
            "M16.24,3.56l4.95,4.94c0.78,0.79 0.78,2.05 0,2.84L12,20.53a4.008,4.008 0 0,1 -5.66,0L2.81,17c-0.78,-0.79 -0.78,-2.05 0,-2.84l10.6,-10.6c0.79,-0.78 2.05,-0.78 2.83,0M4.22,15.58l3.54,3.53c0.78,0.79 2.04,0.79 2.83,0l3.53,-3.53l-4.95,-4.95l-4.95,4.95z"
        ).toNodes(), fill = androidx.compose.ui.graphics.SolidColor(Color.Black))
    }.build()
}

/**
 * The note editor: a piano roll to draw an exercise's notes on (one sounding at a time),
 * with labels for the syllables, a ruler to set the playhead, and a transport to hear it.
 * Everything is saved as it is drawn; leaving with overlapping notes asks first.
 */
@Composable
fun EditingScreen(exercise: Exercise) {
    val nav = LocalNav.current
    val id = exercise.id
    val bpm = exercise.bpm
    var notes by remember { mutableStateOf(ExerciseStore.notes(id)) }
    var texts by remember { mutableStateOf(ExerciseStore.texts(id)) }
    val saved = remember { Triple(notes, texts, ExerciseDates.timestamps(id)) }
    var interaction by remember { mutableStateOf<Interaction>(Interaction.Idle) }
    var tool by remember { mutableStateOf(Tool.Pen) }
    var showOverlapWarning by remember { mutableStateOf(false) }
    var editingText by remember { mutableStateOf<Pair<UUID, Boolean>?>(null) }
    val player = remember { ExercisePlayer() }
    var engineStarted by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var playheadBeat by remember { mutableStateOf(0.0) }
    var playStartBeat by remember { mutableStateOf(0.0) }
    var frame by remember { mutableLongStateOf(0L) }
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val density = LocalDensity.current
    val d = density.density

    fun save(newNotes: List<MIDINote>? = null, newTexts: List<MIDIText>? = null) {
        newNotes?.let {
            notes = it
            ExerciseStore.setNotes(it, id)
            if (it != saved.first) ExerciseDates.markEdited(id)
        }
        newTexts?.let {
            texts = it
            ExerciseStore.setTexts(it, id)
            if (it != saved.second) ExerciseDates.markEdited(id)
        }
        ProfileSync.scheduleUpload()
        CommunitySync.scheduleUpload()
    }

    val liveNotes = (interaction as? Interaction.Creating)?.let { notes + it.note } ?: notes
    val inProgressID = (interaction as? Interaction.Creating)?.note?.id

    fun textRect(label: MIDIText) = Rect(Offset((label.beat * beatW).toFloat(), (hiPitch - label.pitch) * rowH),
        Size(midiTextChipWidth(label.text), rowH))
    fun noteRect(note: MIDINote) = Rect(Offset((note.beat * beatW).toFloat(), (hiPitch - note.pitch) * rowH),
        Size((note.length * beatW).toFloat(), rowH))

    var contentEnd = 0.0
    liveNotes.forEach { contentEnd = max(contentEnd, it.beat + it.length) }
    texts.forEach { contentEnd = max(contentEnd, (textRect(it).right / beatW).toDouble()) }
    val contentMeasures = ceil(contentEnd / beatsPerMeasure - 1e-6).toInt()
    val totalBeats = (max(0, contentMeasures) + freeMeasures) * beatsPerMeasure
    val gridW = totalBeats * beatW
    val firstNoteCentre = notes.minByOrNull { it.beat }?.let { it.beat + it.length / 2 }
    fun maxOverhang(text: String): Double {
        val half = (midiTextChipWidth(text) / beatW).toDouble() / 2
        return max(0.0, half - (firstNoteCentre ?: half))
    }
    var leadBeats = 0.0
    texts.forEach { leadBeats = max(leadBeats, -min(0.0, it.beat)) }
    (interaction as? Interaction.MovingText)?.let { moving -> texts.firstOrNull { it.id == moving.id }?.let { leadBeats = max(leadBeats, maxOverhang(it.text)) } }
    val leadW = (leadBeats * beatW).toFloat()
    val contentW = leadW + gridW

    // Keep the grid still when the room in front of it grows or shrinks.
    var lastLeadW by remember { mutableStateOf(leadW) }
    LaunchedEffect(leadW) {
        val delta = (leadW - lastLeadW) * d
        lastLeadW = leadW
        if (delta != 0f) hScroll.scrollTo(max(0, (hScroll.value + delta).toInt()))
    }

    fun displayBeat(): Double {
        if (isPlaying) player.currentBeat(bpm, 0.0)?.let { return playStartBeat + max(0.0, it) }
        return playheadBeat
    }

    fun stopPlayback() {
        player.cancelAll()
        isPlaying = false
        playheadBeat = playStartBeat
    }

    fun startPlayback(from: Double) {
        val clipped = notes.mapNotNull { note ->
            val end = note.beat + note.length
            if (end <= from) return@mapNotNull null
            val beat = max(0.0, note.beat - from)
            note.copy(beat = beat, length = (end - from) - beat)
        }
        if (clipped.isEmpty()) return
        scope.launch {
            if (!engineStarted) {
                AudioRouteManager.configureSession()
                player.begin()
                engineStarted = true
            }
            player.setClickMode(false)
            player.prepareSelectedInstrument()
            playStartBeat = from
            player.schedule(clipped, bpm, 0.0, preview = false) {
                isPlaying = false
                playheadBeat = playStartBeat
            }
            isPlaying = true
        }
    }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        launch { while (true) withFrameNanos { frame = it } }
        while (true) {
            delay(250)
            val viewport = hScroll.viewportSize
            if (viewport <= 0) continue
            val x = (leadW + displayBeat() * beatW).toFloat() * d
            if (x > hScroll.value + viewport - 24 * d || x < hScroll.value) {
                hScroll.animateScrollTo(max(0, (x - viewport * 0.2f).toInt()))
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            player.release()
            if (engineStarted) AudioRouteManager.deactivateSession()
            CommunitySync.seedDifficulty(id)
        }
    }

    val hasOverlappingNotes = run {
        var cursor = Double.NEGATIVE_INFINITY
        var overlapping = false
        for (note in notes.sortedBy { it.beat }) {
            if (note.beat < cursor - beatEpsilon) { overlapping = true; break }
            cursor = max(cursor, note.beat + note.length)
        }
        overlapping
    }

    fun attemptLeave() {
        if (isPlaying) stopPlayback()
        if (hasOverlappingNotes) showOverlapWarning = true else nav.pop()
    }
    BackHandler { attemptLeave() }

    // MARK: Geometry helpers (grid coordinates in dp)

    fun beatValue(x: Float) = ((x - leadW) / beatW).toDouble()
    fun snapped(beats: Double) = floor(beats * 4) / 4
    fun pitchAt(y: Float) = max(loPitch, min(hiPitch, hiPitch - (y / rowH).toInt()))
    fun gridPoint(p: Offset) = Offset(p.x - leadW, p.y)
    fun noteAt(p: Offset): MIDINote? = gridPoint(p).let { g -> notes.lastOrNull { noteRect(it).contains(g) } }
    fun textAt(p: Offset): MIDIText? = gridPoint(p).let { g -> texts.lastOrNull { textRect(it).contains(g) } }
    fun noteSounding(at: Double, excluding: UUID? = null) = notes.firstOrNull {
        it.id != excluding && at >= it.beat - beatEpsilon && at < it.beat + it.length - beatEpsilon
    }
    fun spaceAfter(beat: Double, excluding: UUID? = null): Double =
        (notes.filter { it.id != excluding && it.beat > beat + beatEpsilon }.minOfOrNull { it.beat } ?: Double.POSITIVE_INFINITY) - beat
    fun spaceBefore(beat: Double, excluding: UUID? = null): Double =
        beat - max(0.0, notes.filter { it.id != excluding && it.beat + it.length < beat + beatEpsilon }.maxOfOrNull { it.beat + it.length } ?: 0.0)
    fun freeGaps(excluding: UUID?): List<Pair<Double, Double>> {
        val gaps = ArrayList<Pair<Double, Double>>()
        var cursor = 0.0
        for (note in notes.filter { it.id != excluding }.sortedBy { it.beat }) {
            if (note.beat > cursor + beatEpsilon) gaps += cursor to note.beat
            cursor = max(cursor, note.beat + note.length)
        }
        gaps += cursor to Double.POSITIVE_INFINITY
        return gaps
    }
    fun nextFreeStart(origin: Double): Double? {
        for ((start, end) in freeGaps(null)) {
            val s = max(start, origin)
            if (end - s >= minLength - beatEpsilon) return s
        }
        return null
    }
    fun previousFreeEnd(origin: Double): Double? {
        var result: Double? = null
        for ((start, end) in freeGaps(null)) {
            if (start > origin + beatEpsilon) continue
            val e = min(end, origin)
            if (e - start >= minLength - beatEpsilon) result = e
        }
        return result
    }
    fun placement(desired: Double, length: Double, excluding: UUID?): Double? {
        val fitting = freeGaps(excluding).filter { it.second - it.first >= length - beatEpsilon }
        if (fitting.isEmpty()) return null
        val centre = desired + length / 2
        fun distance(gap: Pair<Double, Double>) = when {
            centre < gap.first -> gap.first - centre
            centre > gap.second -> centre - gap.second
            else -> 0.0
        }
        val gap = fitting.firstOrNull { centre >= it.first && centre <= it.second } ?: fitting.minBy { distance(it) }
        return min(max(desired, gap.first), gap.second - length)
    }
    fun grown(note: MIDINote, anchor: Double, pointer: Double): MIDINote = if (pointer >= anchor) {
        note.copy(beat = anchor, length = min(max(minLength, snapped(pointer - anchor)), spaceAfter(anchor)))
    } else {
        val rightEdge = anchor + minLength
        val leftLimit = rightEdge - spaceBefore(rightEdge)
        val beat = min(max(snapped(pointer), leftLimit), anchor)
        note.copy(beat = beat, length = rightEdge - beat)
    }
    fun resizeEdge(note: MIDINote, x: Float): ResizeEdge? {
        val box = noteRect(note)
        val zone = min(14f, box.width / 3)
        return when {
            x - box.left < zone -> ResizeEdge.Leading
            box.right - x < zone -> ResizeEdge.Trailing
            else -> null
        }
    }
    fun snappedTextCentre(centre: Double): Double =
        noteSounding(centre)?.let { it.beat + it.length / 2 } ?: snapped(centre)

    // MARK: Gestures

    fun penChanged(start: Offset, location: Offset) {
        when (val state = interaction) {
            is Interaction.Idle -> {
                if (beatValue(start.x) < 0) { interaction = Interaction.DeadSpace; return }
                val hit = noteAt(start)
                if (hit != null) {
                    val edge = resizeEdge(hit, gridPoint(start).x)
                    interaction = if (edge != null) Interaction.Resizing(hit.id, edge)
                    else Interaction.MovingNote(hit.id, beatValue(start.x) - hit.beat)
                } else {
                    val s = snapped(beatValue(start.x))
                    interaction = if (noteSounding(s) != null || spaceAfter(s) < minLength) {
                        Interaction.PendingNote(pitchAt(start.y), s)
                    } else Interaction.Creating(MIDINote(pitch = pitchAt(start.y), beat = s, length = minLength), s)
                }
            }
            is Interaction.PendingNote -> {
                val pointer = beatValue(location.x)
                val from = beatValue(start.x)
                if (pointer > from) {
                    val anchor = nextFreeStart(state.origin)
                    if (anchor != null && pointer >= anchor) {
                        interaction = Interaction.Creating(grown(MIDINote(pitch = state.pitch, beat = anchor, length = minLength), anchor, pointer), anchor)
                    }
                } else if (pointer < from) {
                    val end = previousFreeEnd(state.origin)
                    if (end != null && pointer <= end) {
                        val anchor = end - minLength
                        interaction = Interaction.Creating(grown(MIDINote(pitch = state.pitch, beat = anchor, length = minLength), anchor, pointer), anchor)
                    }
                }
            }
            is Interaction.Creating -> interaction = Interaction.Creating(grown(state.note, state.anchor, beatValue(location.x)), state.anchor)
            is Interaction.Resizing -> {
                val i = notes.indexOfFirst { it.id == state.id }
                if (i < 0) return
                val note = notes[i]
                val pointer = beatValue(location.x)
                val updated = when (state.edge) {
                    ResizeEdge.Trailing -> note.copy(length = min(max(minLength, snapped(pointer - note.beat)), spaceAfter(note.beat, note.id)))
                    ResizeEdge.Leading -> {
                        val right = note.beat + note.length
                        val leftLimit = right - spaceBefore(right, note.id)
                        val beat = min(max(snapped(pointer), leftLimit), right - minLength)
                        note.copy(beat = beat, length = right - beat)
                    }
                }
                if (updated != note) save(newNotes = notes.toMutableList().also { it[i] = updated })
            }
            is Interaction.MovingNote -> {
                val i = notes.indexOfFirst { it.id == state.id }
                if (i < 0) return
                val note = notes[i]
                val desired = max(0.0, snapped(beatValue(location.x) - state.grabDX))
                val updated = note.copy(beat = placement(desired, note.length, note.id) ?: note.beat, pitch = pitchAt(location.y))
                if (updated != note) save(newNotes = notes.toMutableList().also { it[i] = updated })
            }
            else -> {}
        }
    }

    fun penEnded() {
        when (val state = interaction) {
            is Interaction.Creating -> save(newNotes = notes + state.note)
            is Interaction.PendingNote -> ToastCenter.show(L("Notes Can't Overlap"), Icons.Filled.Warning)
            else -> {}
        }
        interaction = Interaction.Idle
    }

    fun textChanged(start: Offset, location: Offset) {
        when (val state = interaction) {
            is Interaction.Idle -> {
                val hit = textAt(start)
                interaction = when {
                    hit != null -> Interaction.MovingText(hit.id, beatValue(start.x) - hit.centreBeat, false)
                    beatValue(start.x) < 0 -> Interaction.DeadSpace
                    else -> Interaction.PendingText(start)
                }
            }
            is Interaction.MovingText -> {
                val moved = state.moved || hypot(location.x - start.x, location.y - start.y) > 6
                if (moved) {
                    val i = texts.indexOfFirst { it.id == state.id }
                    if (i >= 0) {
                        val centre = snappedTextCentre(beatValue(location.x) - state.grabDX)
                        val label = texts[i]
                        val updated = label.copy(beat = midiTextBeat(label.text, centre, firstNoteCentre), pitch = pitchAt(location.y))
                        if (updated != label) save(newTexts = texts.toMutableList().also { it[i] = updated })
                    }
                }
                interaction = state.copy(moved = moved)
            }
            else -> {}
        }
    }

    fun textEnded() {
        when (val state = interaction) {
            is Interaction.PendingText -> {
                val centre = snappedTextCentre(beatValue(state.point.x))
                val label = MIDIText(text = "", pitch = pitchAt(state.point.y), beat = midiTextBeat("", centre, firstNoteCentre))
                save(newTexts = texts + label)
                editingText = label.id to true
            }
            is Interaction.MovingText -> if (!state.moved) editingText = state.id to false
            else -> {}
        }
        interaction = Interaction.Idle
    }

    fun eraseAt(location: Offset) {
        val note = noteAt(location)
        if (note != null) save(newNotes = notes.filter { it.id != note.id })
        else textAt(location)?.let { t -> save(newTexts = texts.filter { it.id != t.id }) }
        interaction = Interaction.Erasing
    }

    val onPen by rememberUpdatedState<(Offset, Offset) -> Unit>({ a, b -> penChanged(a, b) })
    val onPenEnd by rememberUpdatedState({ penEnded() })
    val onText by rememberUpdatedState<(Offset, Offset) -> Unit>({ a, b -> textChanged(a, b) })
    val onTextEnd by rememberUpdatedState({ textEnded() })
    val onErase by rememberUpdatedState<(Offset) -> Unit>({ eraseAt(it) })

    val toolHelp = mapOf(
        Tool.Pen to L("Draw notes: drag on the grid to make one, drag a note to move it, or drag its ends to make it longer or shorter."),
        Tool.Text to L("Write a label on the grid, for the syllable to sing. Tap a label to change it, or drag it somewhere else."),
        Tool.Erase to L("Erase notes and labels by dragging across them."),
        Tool.Hand to L("Scroll the grid around without changing anything."),
    )

    Screen(
        title = exercise.localizedName,
        background = Color.Black,
        navigationIcon = {
            IconButton(onClick = { attemptLeave() },
                modifier = Modifier.explain(L("Saves what you drew and goes back to the exercise's settings."))) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, L("Back"), tint = palette.accent)
            }
        },
        actions = {
            listOf(Tool.Pen to Icons.Filled.Draw, Tool.Text to Icons.Filled.TextFields, Tool.Erase to EraserIcon,
                Tool.Hand to Icons.Filled.BackHand).forEach { (t, icon) ->
                Box(
                    Modifier
                        .padding(horizontal = 1.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (tool == t) palette.accent.copy(alpha = 0.2f) else Color.Transparent)
                        .clickable { tool = t }
                        .explain(toolHelp[t])
                        .padding(7.dp),
                ) { Icon(icon, null, tint = palette.accent, modifier = Modifier.size(22.dp)) }
            }
        },
    ) { padding ->
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).background(Color.Black)) {
                // Ruler
                Row(Modifier.fillMaxWidth().height(rulerH.dp)) {
                    Box(Modifier.width(pianoW.dp).height(rulerH.dp).background(Color(0xFF212121)))
                    val rulerPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9 * d; color = android.graphics.Color.GRAY; typeface = Typeface.create(Typeface.DEFAULT, 500, false) } }
                    Canvas(
                        Modifier
                            .weight(1f)
                            .height(rulerH.dp)
                            .pointerInput(leadW, totalBeats) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    fun set(x: Float) {
                                        if (isPlaying) stopPlayback()
                                        val beat = ((x + hScroll.value) / d - leadW) / beatW
                                        playheadBeat = min(totalBeats.toDouble(), max(0.0, snapped(beat.toDouble())))
                                    }
                                    set(down.position.x)
                                    do {
                                        val event = awaitPointerEvent()
                                        event.changes.forEach { set(it.position.x); it.consume() }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                    ) {
                        frame
                        drawRect(Color(0xFF212121))
                        val scrollX = hScroll.value.toFloat()
                        val origin = leadW * d - scrollX
                        drawRect(Color.Black, Offset(origin - leadW * d, 0f), Size(leadW * d, size.height))
                        val first = max(0, ((scrollX / d - leadW) / beatW).toInt())
                        val last = min(totalBeats, (((scrollX + size.width) / d - leadW) / beatW).toInt() + 1)
                        for (beat in first..last) {
                            val x = origin + beat * beatW * d
                            val isBar = beat % beatsPerMeasure == 0
                            drawLine(Color(if (isBar) 0xFF999999 else 0xFF595959), Offset(x, size.height * if (isBar) 0.35f else 0.65f),
                                Offset(x, size.height), 1 * d)
                            if (isBar) drawContext.canvas.nativeCanvas.drawText("${beat / beatsPerMeasure + 1}", x + 3 * d, 10 * d, rulerPaint)
                        }
                        val px = origin + (displayBeat() * beatW * d).toFloat()
                        val marker = Path().apply {
                            moveTo(px - 5 * d, 0f); lineTo(px + 5 * d, 0f); lineTo(px, 8 * d); close()
                        }
                        drawPath(marker, Color.Red)
                        drawLine(Color.Red.copy(alpha = 0.9f), Offset(px, 0f), Offset(px, size.height), 1.5f * d)
                    }
                }
                // Roll
                Row(Modifier.weight(1f).fillMaxWidth().verticalScroll(vScroll)) {
                    PianoKeys(d)
                    Box(Modifier.weight(1f).horizontalScroll(hScroll)) {
                        RollCanvas(
                            d = d, leadW = leadW, contentW = contentW, gridW = gridW, totalBeats = totalBeats,
                            notes = liveNotes, inProgressID = inProgressID, texts = texts,
                            snapLine = run {
                                val moving = interaction as? Interaction.MovingText ?: return@run null
                                val label = texts.firstOrNull { it.id == moving.id } ?: return@run null
                                val note = noteSounding(label.centreBeat) ?: return@run null
                                if (abs(note.beat + note.length / 2 - label.centreBeat) >= beatEpsilon) return@run null
                                val box = noteRect(note)
                                val x = (label.centreBeat * beatW).toFloat()
                                if (label.pitch == note.pitch) Triple(x, box.top + 1, box.bottom - 1)
                                else {
                                    val textMid = textRect(label).center.y
                                    Triple(x, min(textMid, box.center.y), max(textMid, box.center.y))
                                }
                            },
                            playheadX = { leadW + (displayBeat() * beatW).toFloat() },
                            frame = { frame },
                            gestures = if (tool == Tool.Hand) Modifier else Modifier.pointerInput(tool) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    down.consume()
                                    val start = down.position / d
                                    when (tool) {
                                        Tool.Pen -> onPen(start, start)
                                        Tool.Text -> onText(start, start)
                                        Tool.Erase -> onErase(start)
                                        Tool.Hand -> {}
                                    }
                                    do {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        change.consume()
                                        val location = change.position / d
                                        if (change.pressed) when (tool) {
                                            Tool.Pen -> onPen(start, location)
                                            Tool.Text -> onText(start, location)
                                            Tool.Erase -> onErase(location)
                                            Tool.Hand -> {}
                                        }
                                    } while (change.pressed)
                                    when (tool) {
                                        Tool.Pen -> onPenEnd()
                                        Tool.Text -> onTextEnd()
                                        else -> interaction = Interaction.Idle
                                    }
                                }
                            },
                        )
                    }
                }
                // Transport
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF1A1A1A)).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Icon(Icons.Filled.SkipPrevious, L("Go to Start"), tint = Color.White,
                        modifier = Modifier.clickable { if (isPlaying) stopPlayback(); playheadBeat = 0.0 }
                            .explain(L("Puts the playhead back at the beginning.")))
                    Icon(if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (isPlaying) L("Stop") else L("Play"),
                        tint = if (notes.isEmpty()) Color.Gray else Color.White,
                        modifier = Modifier.size(28.dp)
                            .clickable(enabled = notes.isNotEmpty()) { if (isPlaying) stopPlayback() else startPlayback(playheadBeat) }
                            .explain(L("Plays what you have drawn from the playhead, so you can hear it. Nothing is recorded or scored here.")))
                    val b = run { frame; max(0.0, displayBeat()) }
                    Text("${b.toInt() / beatsPerMeasure + 1}.${b.toInt() % beatsPerMeasure + 1}",
                        style = TextStyles.footnote.copy(fontFamily = FontFamily.Monospace), color = Color.Gray,
                        modifier = Modifier.explain(L("Where the playhead stands, as bar and beat.")))
                    Spacer(Modifier.weight(1f))
                    Text(L("%d BPM", bpm.toInt()), style = TextStyles.footnote, color = Color.Gray,
                        modifier = Modifier.explain(L("The exercise's tempo, which is set on its settings screen.")))
                }
            }
        }
    }

    editingText?.let { (textID, isNew) ->
        var confirmed by remember(textID) { mutableStateOf(false) }
        TextInputDialog(
            title = L("Text"),
            message = L("Enter text to place on the grid."),
            initial = texts.firstOrNull { it.id == textID }?.text ?: "",
            placeholder = L("Label"),
            allowsEmpty = true,
            onConfirm = { input ->
                confirmed = true
                val trimmed = input.trim()
                if (trimmed.isEmpty()) save(newTexts = texts.filter { it.id != textID })
                else {
                    val i = texts.indexOfFirst { it.id == textID }
                    if (i >= 0) {
                        val centre = texts[i].centreBeat
                        save(newTexts = texts.toMutableList().also {
                            it[i] = it[i].copy(text = trimmed, beat = midiTextBeat(trimmed, centre, firstNoteCentre))
                        })
                    }
                }
            },
            onDismiss = {
                if (!confirmed && isNew) save(newTexts = texts.filter { it.id != textID })
                editingText = null
            },
        )
    }
    if (showOverlapWarning) {
        ChoiceDialog(
            L("Overlapping Notes"),
            L("The sections marked red are sung at the same time as another note. An exercise can only have one note sounding at a time, so it can't be saved like this.\n\nGo back and fix the red sections, or leave and discard the changes you made in this editor."),
            listOf(L("Leave Without Saving") to {
                ExerciseStore.restorePattern(saved.first, saved.second, id)
                ExerciseDates.restore(saved.third, id)
                ToastCenter.suppressNext()
                nav.pop()
            }),
            onDismiss = { showOverlapWarning = false },
            destructiveIndex = 0,
            cancelLabel = L("Stay in Editor"),
        )
    }
}

@Composable
private fun PianoKeys(d: Float) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9 * d; textAlign = Paint.Align.RIGHT; typeface = Typeface.create(Typeface.DEFAULT, 500, false) } }
    Canvas(Modifier.width(pianoW.dp).height(gridH.dp)) {
        for (row in 0 until totalRows) {
            val pitch = hiPitch - row
            val y = row * rowH * d
            drawRect(if (isBlack(pitch)) Color(0xFF141414) else Color(0xFFE0E0E0), Offset(0f, y), Size(pianoW * d, rowH * d))
            drawLine(Color.Gray.copy(alpha = 0.3f), Offset(0f, y + rowH * d), Offset(pianoW * d, y + rowH * d), 0.5f * d)
            paint.color = if (isBlack(pitch)) android.graphics.Color.WHITE else android.graphics.Color.BLACK
            drawContext.canvas.nativeCanvas.drawText(pitchName(pitch), (pianoW - 4) * d, y + rowH * d / 2 + 3 * d, paint)
        }
        drawLine(Color.Gray.copy(alpha = 0.5f), Offset((pianoW - 0.5f) * d, 0f), Offset((pianoW - 0.5f) * d, gridH * d), 1 * d)
    }
}

@Composable
private fun RollCanvas(
    d: Float, leadW: Float, contentW: Float, gridW: Float, totalBeats: Int,
    notes: List<MIDINote>, inProgressID: UUID?, texts: List<MIDIText>,
    snapLine: Triple<Float, Float, Float>?, playheadX: () -> Float, frame: () -> Long, gestures: Modifier,
) {
    val notePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8 * d; color = android.graphics.Color.BLACK; typeface = Typeface.create(Typeface.DEFAULT, 500, false) } }
    val textPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = midiTextFontSize * d; textAlign = Paint.Align.CENTER; color = Color(0xFFFF9500).toArgb(); typeface = Typeface.create(Typeface.DEFAULT, 600, false) } }
    val overlaps = remember(notes) { overlapSpans(notes) }
    Canvas(Modifier.width(contentW.dp).height(gridH.dp).then(gestures)) {
        drawRect(Color.Black, Offset.Zero, Size(leadW * d, gridH * d))
        val ox = leadW * d
        for (row in 0 until totalRows) {
            val pitch = hiPitch - row
            drawRect(if (isBlack(pitch)) Color(0xFF1A1A1A) else Color(0xFF2B2B2B), Offset(ox, row * rowH * d), Size(gridW * d, rowH * d))
        }
        for (row in 0..totalRows) {
            val y = row * rowH * d
            drawLine(Color(0xFF383838), Offset(ox, y), Offset(ox + gridW * d, y), 0.5f * d)
        }
        for (beat in 0..totalBeats) {
            val x = ox + beat * beatW * d
            val isBar = beat % 4 == 0
            drawLine(Color(if (isBar) 0xFF737373 else 0xFF404040), Offset(x, 0f), Offset(x, gridH * d), (if (isBar) 1.5f else 0.5f) * d)
        }
        val green = Color(0xFF34C759)
        for (note in notes) {
            val left = ox + (note.beat * beatW).toFloat() * d + 1 * d
            val top = (hiPitch - note.pitch) * rowH * d + 1 * d
            val width = (note.length * beatW).toFloat() * d - 2 * d
            val height = rowH * d - 2 * d
            val dimmed = note.id == inProgressID
            drawRoundRect(green.copy(alpha = if (dimmed) 0.6f else 0.88f), Offset(left, top), Size(width, height), CornerRadius(3 * d))
            drawRoundRect(green, Offset(left, top), Size(width, height), CornerRadius(3 * d), style = Stroke(1 * d))
            overlaps[note.id]?.let { spans ->
                for ((start, end) in spans) {
                    val x0 = max(left, ox + (start * beatW).toFloat() * d)
                    val x1 = min(left + width, ox + (end * beatW).toFloat() * d)
                    if (x1 <= x0) continue
                    drawRoundRect(Color.Red.copy(alpha = if (dimmed) 0.7f else 0.95f), Offset(x0, top), Size(x1 - x0, height), CornerRadius(2 * d))
                }
                drawRoundRect(Color.Red, Offset(left, top), Size(width, height), CornerRadius(3 * d), style = Stroke(1.5f * d))
            }
            if (width > 20 * d) drawContext.canvas.nativeCanvas.drawText(pitchName(note.pitch), left + 3 * d, top + height / 2 + 3 * d, notePaint)
        }
        snapLine?.let { (x, top, bottom) ->
            drawLine(AppAccent, Offset(ox + x * d, top * d), Offset(ox + x * d, bottom * d), 2 * d, cap = StrokeCap.Round)
        }
        val orange = Color(0xFFFF9500)
        for (label in texts) {
            val left = ox + (label.beat * beatW).toFloat() * d + 1 * d
            val top = (hiPitch - label.pitch) * rowH * d + 3 * d
            val width = midiTextChipWidth(label.text) * d - 2 * d
            val height = rowH * d - 6 * d
            drawRoundRect(orange.copy(alpha = 0.22f), Offset(left, top), Size(width, height), CornerRadius(3 * d))
            drawRoundRect(orange.copy(alpha = 0.6f), Offset(left, top), Size(width, height), CornerRadius(3 * d), style = Stroke(1 * d))
            val m = textPaint.fontMetrics
            drawContext.canvas.nativeCanvas.drawText(label.text.ifEmpty { " " }, left + width / 2, top + height / 2 - (m.ascent + m.descent) / 2, textPaint)
        }
        frame()
        val px = playheadX() * d
        if (px >= 0 && px <= size.width) drawLine(Color.Red.copy(alpha = 0.9f), Offset(px, 0f), Offset(px, size.height), 1.5f * d)
    }
}

private fun overlapSpans(all: List<MIDINote>): Map<UUID, List<Pair<Double, Double>>> {
    val result = HashMap<UUID, List<Pair<Double, Double>>>()
    for ((i, a) in all.withIndex()) {
        val spans = ArrayList<Pair<Double, Double>>()
        for ((j, b) in all.withIndex()) {
            if (i == j) continue
            val start = max(a.beat, b.beat)
            val end = min(a.beat + a.length, b.beat + b.length)
            if (end - start > beatEpsilon) spans += start to end
        }
        if (spans.isEmpty()) continue
        val merged = ArrayList<Pair<Double, Double>>()
        for (span in spans.sortedBy { it.first }) {
            val last = merged.lastOrNull()
            if (last != null && span.first <= last.second + beatEpsilon) merged[merged.size - 1] = last.first to max(last.second, span.second)
            else merged += span
        }
        result[a.id] = merged
    }
    return result
}
