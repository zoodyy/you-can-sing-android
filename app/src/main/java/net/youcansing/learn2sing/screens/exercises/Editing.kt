package net.youcansing.learn2sing.screens.exercises

import android.graphics.Paint
import android.graphics.Typeface
import android.view.Choreographer
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.BackHand
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.audio.AudioRouteManager
import net.youcansing.learn2sing.audio.ExercisePlayer
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.ExerciseDates
import net.youcansing.learn2sing.model.ExerciseLimits
import net.youcansing.learn2sing.model.ExerciseTimestamps
import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.MIDIText
import net.youcansing.learn2sing.model.PatternExtent
import net.youcansing.learn2sing.model.TextLabelBox
import net.youcansing.learn2sing.model.TextLimit
import net.youcansing.learn2sing.model.fitsLength
import net.youcansing.learn2sing.model.fitsTimeline
import net.youcansing.learn2sing.model.fittedTextLabelScales
import net.youcansing.learn2sing.model.hiPitch
import net.youcansing.learn2sing.model.isBlack
import net.youcansing.learn2sing.model.lengthAllowance
import net.youcansing.learn2sing.model.limited
import net.youcansing.learn2sing.model.loPitch
import net.youcansing.learn2sing.model.midiTextBeat
import net.youcansing.learn2sing.model.midiTextChipWidth
import net.youcansing.learn2sing.model.midiTextFontSize
import net.youcansing.learn2sing.model.pitchName
import net.youcansing.learn2sing.model.tempoMax
import net.youcansing.learn2sing.model.tempoMin
import net.youcansing.learn2sing.model.textLabelMargin
import net.youcansing.learn2sing.profile.ProfileSync
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.store.localizedName
import net.youcansing.learn2sing.ui.ChoiceDialog
import net.youcansing.learn2sing.ui.LocalNav
import net.youcansing.learn2sing.ui.PanAxes
import net.youcansing.learn2sing.ui.PanZoomCamera
import net.youcansing.learn2sing.ui.PanZoomLimits
import net.youcansing.learn2sing.ui.PanZoomShot
import net.youcansing.learn2sing.ui.PanZoomScrollIndicators
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.TextInputDialog
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.ToastCenter
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.ui.panZoomTouches
import net.youcansing.learn2sing.visuals.AppAccent
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// The piano-roll editor, a port of iOS's EditingView. Everything about the roll is
// measured in points (dp) at its natural size; the camera (see PanZoomCamera) shows it
// at any zoom, in pixels, so a point of the roll is `zoom` pixels across.

private const val rowH = 22f
/** Must match `editorBeatWidth` in model/Music.kt, which places labels in beats. */
private const val beatW = 52f
private const val pianoW = 52f
private const val beatsPerMeasure = 4
/** Empty measures the grid always offers past the last note. */
private const val freeMeasures = 4
private val totalRows = hiPitch - loPitch + 1
private val gridH = totalRows * rowH
private const val rulerH = 26f
private const val minLength = 0.25
private const val beatEpsilon = 1e-9
/** How many ghost notes may sound at once. */
private const val maxGhostsAtOnce = 5
/** How near an edge (points) a dragging finger starts scrolling the roll that way. */
private const val edgeScrollZone = 44f
/** How far (points) a finger must have come towards an edge before it scrolls. */
private const val edgeScrollSlop = 10f
/** Points a second, at the very edge. */
private const val edgeScrollMaxSpeed = 700f
/** Seconds edge scrolling takes to reach its speed. */
private const val edgeScrollEaseIn = 0.2
private const val rollMaxZoom = 3.0
private const val rollMinZoomAcross = 0.1
private const val rollMinZoomDown = 0.3
/** The closest beat lines are drawn together, in points; further out only the bars. */
private const val closestBeatLines = 8f

private val noteGreen = Color(0xFF34C759)
private val noteRed = Color(0xFFFF3B30)
private val labelOrange = Color(0xFFFF9500)
/** Where a ghost note sounds over a note of its pitch, so only the ghost is heard. */
private val ghostOverNoteColor = Color(0xFF32ADE6)

private enum class Tool { Pen, Text, Erase, Hand, Ghost }
private enum class NoteLayer { Melody, Ghost }
private enum class ResizeEdge { Leading, Trailing }
private enum class Refusal { TooLong, TooManyNotes, TooManyLabels }

/** Notes that may sound `capacity` at a time, and no more. */
private class SoundingLimit(val notes: List<MIDINote>, val capacity: Int)

private class Span(val start: Double, var end: Double)

private sealed class Interaction {
    data object Idle : Interaction()
    data class Creating(val note: MIDINote, val anchor: Double, val layer: NoteLayer) : Interaction()
    data class PendingNote(val pitch: Int, val origin: Double) : Interaction()
    data class Resizing(val id: UUID, val edge: ResizeEdge) : Interaction()
    data class MovingNote(val id: UUID, val grabDX: Double) : Interaction()
    /** In roll points. */
    data class PendingText(val point: Offset) : Interaction()
    data class MovingText(val id: UUID, val grabDX: Double, val moved: Boolean) : Interaction()
    data object DeadSpace : Interaction()
    data class Refused(val refusal: Refusal) : Interaction()
    data object Erasing : Interaction()
}

/** A finger's drag over the roll, in roll points: from where it pressed to where it is. */
private class RollTouch(val start: Offset, val location: Offset) {
    val translation: Offset get() = location - start
}

/** What a press found, to put back should it turn into a pinch or a scroll. */
private class PatternSnapshot(val notes: List<MIDINote>, val ghosts: List<MIDINote>, val texts: List<MIDIText>,
                              val dates: ExerciseTimestamps?)

private class RollPress {
    var isDown = false
    /** Set while fingers move the camera: the tools stay off until they are all up. */
    var toolLocked = false
    var before: PatternSnapshot? = null
    var fingerOnRoll = false
}

private class EditorFlags {
    var rollTouched = false
    var hitLengthLimit = false
    var engineStarted = false
}

/** Scrolls the roll while a dragging finger is held near its edge, once a frame. */
private class RollEdgeScroll {
    /** `start` in roll points; `pressedAt` and `finger` in pixels within the roll's view. */
    class Drag(val start: Offset, val pressedAt: Offset, val finger: Offset)

    var drag: Drag? = null
    /** Set once the roll has been scrolled under the finger, so playback doesn't follow. */
    var steered = false
    var onFrame: ((step: Double, elapsed: Double) -> Unit)? = null
    private var running = false
    private var startedAt: Long? = null
    private var lastTick: Long? = null
    private val callback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            val step = lastTick?.let { (frameTimeNanos - it) / 1e9 } ?: (1.0 / 60)
            val started = startedAt ?: frameTimeNanos.also { startedAt = it }
            lastTick = frameTimeNanos
            onFrame?.invoke(step, (frameTimeNanos - started) / 1e9)
            if (running) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun start() {
        if (running) return
        running = true
        Choreographer.getInstance().postFrameCallback(callback)
    }

    fun stop() {
        if (running) {
            running = false
            Choreographer.getInstance().removeFrameCallback(callback)
        }
        startedAt = null
        lastTick = null
    }

    fun end() {
        stop()
        drag = null
        steered = false
    }
}

/** The whole numbers from `lower` to `upper`, rounded outwards, within `lo`…`hi`. */
private fun wholeSpan(lower: Double, upper: Double, lo: Int, hi: Int): IntRange? {
    if (!lower.isFinite() || !upper.isFinite()) return null
    val first = max(lo, floor(max(lower, (lo - 1).toDouble())).toInt())
    val last = min(hi, ceil(min(upper, (hi + 1).toDouble())).toInt())
    return if (first <= last) first..last else null
}

private val EraserIcon: ImageVector by lazy {
    ImageVector.Builder("Eraser", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(PathParser().parsePathString(
            "M16.24,3.56l4.95,4.94c0.78,0.79 0.78,2.05 0,2.84L12,20.53a4.008,4.008 0 0,1 -5.66,0L2.81,17c-0.78,-0.79 -0.78,-2.05 0,-2.84l10.6,-10.6c0.79,-0.78 2.05,-0.78 2.83,0M4.22,15.58l3.54,3.53c0.78,0.79 2.04,0.79 2.83,0l3.53,-3.53l-4.95,-4.95l-4.95,4.95z"
        ).toNodes(), fill = SolidColor(Color.Black))
    }.build()
}

/** A rectangle drawn in dashes, as iOS's "rectangle.dashed", for the ghost-note tool. */
private val DashedRectangleIcon: ImageVector by lazy {
    ImageVector.Builder("DashedRectangle", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(PathParser().parsePathString(
            "M2,7V5.5A1.5,1.5 0 0,1 3.5,4H5 M8,4H10.5 M13.5,4H16 M19,4H20.5A1.5,1.5 0 0,1 22,5.5V7 M22,10.5V13.5 " +
                "M22,17V18.5A1.5,1.5 0 0,1 20.5,20H19 M16,20H13.5 M10.5,20H8 M5,20H3.5A1.5,1.5 0 0,1 2,18.5V17 M2,13.5V10.5"
        ).toNodes(), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round)
    }.build()
}

/** The middle of `text` drawn with `paint`, to put at `y` for text centred on it. */
private fun Paint.centredBaseline(y: Float) = y - (descent() + ascent()) / 2

@Composable
fun EditingScreen(exercise: Exercise) {
    val nav = LocalNav.current
    val id = exercise.id
    val density = LocalDensity.current
    val d = density.density

    // As the editor opened, to go back to on leaving without saving.
    val opened = remember {
        object {
            val notes = ExerciseStore.notes(id)
            val texts = ExerciseStore.texts(id)
            val ghosts = ExerciseStore.ghosts(id)
            val dates = ExerciseDates.timestamps(id)
            val bpm = ExerciseStore.exercise(id)?.bpm ?: exercise.bpm
        }
    }
    var notes by remember { mutableStateOf(opened.notes) }
    var texts by remember { mutableStateOf(opened.texts) }
    var ghosts by remember { mutableStateOf(opened.ghosts) }
    var interaction by remember { mutableStateOf<Interaction>(Interaction.Idle) }
    var tool by remember { mutableStateOf(Tool.Pen) }
    var showOverlapWarning by remember { mutableStateOf(false) }
    var showsTempo by remember { mutableStateOf(false) }
    var editingTextID by remember { mutableStateOf<UUID?>(null) }
    var isNewText by remember { mutableStateOf(false) }
    val flags = remember { EditorFlags() }
    val player = remember { ExercisePlayer() }
    var isPlaying by remember { mutableStateOf(false) }
    var playheadBeat by remember { mutableStateOf(0.0) }
    var playStartBeat by remember { mutableStateOf(0.0) }
    var frame by remember { mutableLongStateOf(0L) }
    val camera = remember { PanZoomCamera() }
    camera.density = d.toDouble()
    val edge = remember { RollEdgeScroll() }
    val press = remember { RollPress() }
    val scope = rememberCoroutineScope()
    val pianoPx = pianoW * d

    // Saving, on every change, as iOS does

    fun scheduleServerSync() {
        ProfileSync.scheduleUpload()
        CommunitySync.scheduleUpload()
    }
    fun writeNotes(value: List<MIDINote>) {
        ExerciseStore.setNotes(value, id)
        if (value != opened.notes) ExerciseDates.markEdited(id)
        scheduleServerSync()
    }
    fun writeGhosts(value: List<MIDINote>) {
        ExerciseStore.setGhosts(value, id)
        if (value != opened.ghosts) ExerciseDates.markEdited(id)
        scheduleServerSync()
    }
    fun writeTexts(value: List<MIDIText>) {
        ExerciseStore.setTexts(value, id)
        if (value != opened.texts) ExerciseDates.markEdited(id)
        scheduleServerSync()
    }
    fun setNotesTo(value: List<MIDINote>) {
        if (value == notes) return
        notes = value
        writeNotes(value)
    }
    fun setGhostsTo(value: List<MIDINote>) {
        if (value == ghosts) return
        ghosts = value
        writeGhosts(value)
    }
    /** A label just placed isn't saved until its text is confirmed. */
    fun setTextsTo(value: List<MIDIText>) {
        if (value == texts) return
        texts = value
        val pending = if (isNewText) editingTextID else null
        val committed = value.filter { it.id != pending }
        if (committed != ExerciseStore.texts(id)) writeTexts(committed)
    }

    // What there is

    fun liveNotes(): List<MIDINote> =
        (interaction as? Interaction.Creating)?.takeIf { it.layer == NoteLayer.Melody }?.let { notes + it.note } ?: notes
    fun liveGhosts(): List<MIDINote> =
        (interaction as? Interaction.Creating)?.takeIf { it.layer == NoteLayer.Ghost }?.let { ghosts + it.note } ?: ghosts
    fun inProgressID(): UUID? = (interaction as? Interaction.Creating)?.note?.id
    fun layerNotes(layer: NoteLayer) = if (layer == NoteLayer.Melody) notes else ghosts
    fun replace(note: MIDINote, layer: NoteLayer) {
        val list = layerNotes(layer)
        val i = list.indexOfFirst { it.id == note.id }
        if (i < 0) return
        val updated = list.toMutableList().also { it[i] = note }
        if (layer == NoteLayer.Melody) setNotesTo(updated) else setGhostsTo(updated)
    }

    /** Where a note is on the grid (left of the lead), in roll points. */
    fun noteRect(note: MIDINote) = Rect(Offset((note.beat * beatW).toFloat(), (hiPitch - note.pitch) * rowH),
        Size((note.length * beatW).toFloat(), rowH))
    fun textRect(label: MIDIText) = Rect(Offset((label.beat * beatW).toFloat(), (hiPitch - label.pitch) * rowH),
        Size(midiTextChipWidth(label.text), rowH))

    fun contentEndBeat(): Double {
        var end = 0.0
        for (note in liveNotes() + liveGhosts()) end = max(end, note.beat + note.length)
        for (label in texts) end = max(end, (textRect(label).right / beatW).toDouble())
        return end
    }
    fun totalBeats(): Int {
        val contentMeasures = ceil(contentEndBeat() / beatsPerMeasure - 1e-6).toInt()
        return (max(0, contentMeasures) + freeMeasures) * beatsPerMeasure
    }
    fun gridW() = totalBeats() * beatW.toDouble()
    fun firstNoteCentre(): Double? = notes.minByOrNull { it.beat }?.let { it.beat + it.length / 2 }
    fun maxOverhang(text: String): Double {
        val half = (midiTextChipWidth(text) / beatW).toDouble() / 2
        return max(0.0, half - (firstNoteCentre() ?: half))
    }
    /** Room before beat 0 for labels hanging over the start, while there are any. */
    fun leadBeats(): Double {
        var lead = 0.0
        for (label in texts) lead = max(lead, -min(0.0, label.beat))
        (interaction as? Interaction.MovingText)?.let { moving ->
            texts.firstOrNull { it.id == moving.id }?.let { lead = max(lead, maxOverhang(it.text)) }
        }
        return lead
    }
    fun leadW() = leadBeats() * beatW
    fun contentW() = leadW() + gridW()
    fun limitedExercise() = ExerciseStore.exercise(id) ?: exercise
    fun bpm() = limitedExercise().bpm

    fun textScales(): DoubleArray = fittedTextLabelScales(texts.map { label ->
        val rect = textRect(label)
        TextLabelBox(rect.center.x, rect.center.y, rect.width - 2, rect.height - 6)
    }, textLabelMargin)
    fun drawnTextRect(label: MIDIText, scale: Double): Rect {
        val rect = textRect(label)
        val inset = (rect.width - 2) * (1 - scale.toFloat()) / 2
        return Rect(rect.left + inset, rect.top, rect.right - inset, rect.bottom)
    }

    // Coordinates: points of the roll, the lead included

    fun gridPoint(point: Offset) = Offset((point.x - leadW()).toFloat(), point.y)
    fun noteAt(point: Offset, layer: NoteLayer): MIDINote? {
        val p = gridPoint(point)
        return layerNotes(layer).lastOrNull { noteRect(it).contains(p) }
    }
    fun textAt(point: Offset): MIDIText? {
        val p = gridPoint(point)
        val scales = textScales()
        return texts.indices.lastOrNull { drawnTextRect(texts[it], scales[it]).contains(p) }?.let { texts[it] }
    }
    fun resizeEdge(note: MIDINote, x: Float): ResizeEdge? {
        val box = noteRect(note)
        val zone = min((14 * d / camera.shot.zoomX).toFloat(), box.width / 3)
        return when {
            x - box.left < zone -> ResizeEdge.Leading
            box.right - x < zone -> ResizeEdge.Trailing
            else -> null
        }
    }
    fun pitchAt(y: Float) = max(loPitch, min(hiPitch, hiPitch - (y / rowH).toInt()))
    fun beatValue(x: Float) = (x - leadW()) / beatW
    fun snapped(beats: Double) = floor(beats * 4) / 4
    fun snappedBeat(x: Float) = snapped(beatValue(x))
    fun rollPoint(point: Offset, shot: PanZoomShot): Offset {
        val content = shot.content((point.x - pianoPx).toDouble(), point.y.toDouble())
        return Offset(content.x.toFloat(), content.y.toFloat())
    }

    // Limits: how long the exercise may last, how many things it may hold

    fun showRefusal(refusal: Refusal) {
        val message = when (refusal) {
            Refusal.TooLong -> L("Exercises Can Last Up to %d Minutes", ExerciseLimits.maxDurationMinutes)
            Refusal.TooManyNotes -> L("Too Many Notes")
            Refusal.TooManyLabels -> L("Too Many Labels")
        }
        ToastCenter.show(message, Icons.Filled.Warning)
    }
    fun patternExtent() = PatternExtent(notes, ghosts, texts)
    /** The furthest beat a note may end on and keep the exercise within its length. */
    fun noteEndLimit(): Double {
        val limited = limitedExercise()
        val current = patternExtent()
        val currentEnd = current.end ?: 0.0
        val allowance = limited.lengthAllowance(current)
        val quarters = ExerciseLimits.furthest(floor(currentEnd * 4).toInt(), (ExerciseLimits.patternBeats * 4).toInt()) { quarter ->
            limited.fitsLength(PatternExtent(quarter / 4.0, current.items), allowance)
        }
        return max(currentEnd, quarters / 4.0)
    }
    fun refusalOfNewNote(layer: NoteLayer, start: Double): Refusal? {
        val held = layerNotes(layer).size
        val limit = if (layer == NoteLayer.Melody) ExerciseLimits.notesPerRepetition else ExerciseLimits.ghostsPerRepetition
        if (held >= limit || !limitedExercise().fitsTimeline(patternExtent().items + 1)) return Refusal.TooManyNotes
        if (start + minLength > noteEndLimit() + beatEpsilon) return Refusal.TooLong
        return null
    }
    fun hasRoomForLabel() = texts.size < ExerciseLimits.labelsPerRepetition &&
        limitedExercise().fitsTimeline(patternExtent().items + 1)
    /** `proposed`, or the fastest tempo short of it the exercise still fits its length at. */
    fun slowestFittingTempo(proposed: Double): Double {
        val base = limitedExercise()
        val target = proposed.coerceIn(tempoMin, tempoMax)
        val current = patternExtent()
        val allowance = base.lengthAllowance(current)
        if (base.copy(bpm = target).fitsLength(current, allowance)) return target
        val slowest = ExerciseLimits.furthest(ceil(base.bpm).toInt(), floor(target).toInt()) { value ->
            base.copy(bpm = value.toDouble()).fitsLength(current, allowance)
        }
        showRefusal(Refusal.TooLong)
        return min(base.bpm, slowest.toDouble())
    }

    // Overlap rules: a note sounds alone; ghost notes up to five at once, one a pitch

    fun limits(layer: NoteLayer, pitch: Int, excluding: UUID?): List<SoundingLimit> {
        val others = layerNotes(layer).filter { it.id != excluding }
        return when (layer) {
            NoteLayer.Melody -> listOf(SoundingLimit(others, 1))
            NoteLayer.Ghost -> listOf(SoundingLimit(others, maxGhostsAtOnce),
                SoundingLimit(others.filter { it.pitch == pitch }, 1))
        }
    }
    fun fullSpans(limit: SoundingLimit): List<Span> {
        if (limit.capacity <= 1) return limit.notes.map { Span(it.beat, it.beat + it.length) }
        val edges = limit.notes.flatMap { listOf(it.beat, it.beat + it.length) }.toSortedSet().toList()
        return edges.zipWithNext().mapNotNull { (start, end) ->
            val middle = (start + end) / 2
            val sounding = limit.notes.count { it.beat < middle && it.beat + it.length > middle }
            if (sounding >= limit.capacity) Span(start, end) else null
        }
    }
    fun freeGaps(layer: NoteLayer, pitch: Int, excluding: UUID?): List<Span> {
        val gaps = ArrayList<Span>()
        var cursor = 0.0
        for (span in limits(layer, pitch, excluding).flatMap { fullSpans(it) }.sortedBy { it.start }) {
            if (span.start > cursor + beatEpsilon) gaps += Span(cursor, span.start)
            cursor = max(cursor, span.end)
        }
        gaps += Span(cursor, Double.POSITIVE_INFINITY)
        return gaps
    }
    fun soundingCount(beat: Double, of: List<MIDINote>) =
        of.count { beat >= it.beat - beatEpsilon && beat < it.beat + it.length - beatEpsilon }
    fun soundingCountBefore(beat: Double, of: List<MIDINote>) =
        of.count { it.beat < beat - beatEpsilon && it.beat + it.length > beat - beatEpsilon }
    fun noteSounding(beat: Double, excluding: UUID? = null) = notes.firstOrNull {
        it.id != excluding && beat >= it.beat - beatEpsilon && beat < it.beat + it.length - beatEpsilon
    }
    fun isOccupied(beat: Double, layer: NoteLayer, pitch: Int, excluding: UUID? = null) =
        limits(layer, pitch, excluding).any { soundingCount(beat, it.notes) >= it.capacity }
    fun spaceAfter(beat: Double, layer: NoteLayer, pitch: Int, excluding: UUID? = null): Double {
        val next = limits(layer, pitch, excluding).flatMap { limit ->
            limit.notes.filter { it.beat > beat + beatEpsilon && soundingCount(it.beat, limit.notes) >= limit.capacity }
        }.minOfOrNull { it.beat }
        return (next ?: Double.POSITIVE_INFINITY) - beat
    }
    fun spaceBefore(beat: Double, layer: NoteLayer, pitch: Int, excluding: UUID? = null): Double {
        val previousEnd = limits(layer, pitch, excluding).flatMap { limit ->
            limit.notes.filter {
                val end = it.beat + it.length
                end < beat + beatEpsilon && soundingCountBefore(end, limit.notes) >= limit.capacity
            }
        }.maxOfOrNull { it.beat + it.length }
        return beat - max(0.0, previousEnd ?: 0.0)
    }
    fun nextFreeStart(origin: Double, layer: NoteLayer, pitch: Int): Double? {
        for (gap in freeGaps(layer, pitch, null)) {
            val start = max(gap.start, origin)
            if (gap.end - start >= minLength - beatEpsilon) return start
        }
        return null
    }
    fun previousFreeEnd(origin: Double, layer: NoteLayer, pitch: Int): Double? {
        var result: Double? = null
        for (gap in freeGaps(layer, pitch, null)) {
            if (gap.start > origin + beatEpsilon) continue
            val end = min(gap.end, origin)
            if (end - gap.start >= minLength - beatEpsilon) result = end
        }
        return result
    }
    fun placement(desired: Double, length: Double, layer: NoteLayer, pitch: Int, excluding: UUID?): Double? {
        val fitting = freeGaps(layer, pitch, excluding).filter { it.end - it.start >= length - beatEpsilon }
        if (fitting.isEmpty()) return null
        val centre = desired + length / 2
        fun distance(gap: Span) = when {
            centre < gap.start -> gap.start - centre
            centre > gap.end -> centre - gap.end
            else -> 0.0
        }
        val gap = fitting.firstOrNull { centre >= it.start && centre <= it.end } ?: fitting.minBy { distance(it) }
        return min(max(desired, gap.start), gap.end - length)
    }
    fun hasOverlappingNotes(): Boolean {
        var cursor = Double.NEGATIVE_INFINITY
        for (note in notes.sortedBy { it.beat }) {
            if (note.beat < cursor - beatEpsilon) return true
            cursor = max(cursor, note.beat + note.length)
        }
        return false
    }
    fun snappedTextCentre(centre: Double): Double = noteSounding(centre)?.let { it.beat + it.length / 2 } ?: snapped(centre)
    /** The line from a label to the note it is centred on, while it is dragged there. */
    fun textSnapLine(): Triple<Float, Float, Float>? {
        val moving = interaction as? Interaction.MovingText ?: return null
        val label = texts.firstOrNull { it.id == moving.id } ?: return null
        val note = noteSounding(label.centreBeat) ?: return null
        if (abs(note.beat + note.length / 2 - label.centreBeat) >= beatEpsilon) return null
        val noteBox = noteRect(note).deflate(1f)
        val x = (label.centreBeat * beatW).toFloat()
        if (label.pitch == note.pitch) return Triple(x, noteBox.top, noteBox.bottom)
        val textMid = textRect(label).center.y
        return Triple(x, min(textMid, noteBox.center.y), max(textMid, noteBox.center.y))
    }

    // Playback

    fun displayBeat(): Double {
        if (isPlaying) player.currentBeat(bpm(), 0.0)?.let { return playStartBeat + max(0.0, it) }
        return playheadBeat
    }
    fun stopPlayback() {
        player.cancelAll()
        isPlaying = false
        playheadBeat = playStartBeat
    }
    fun startPlayback(from: Double) {
        fun clipped(list: List<MIDINote>) = list.mapNotNull { note ->
            val end = note.beat + note.length
            if (end <= from) return@mapNotNull null
            val beat = max(0.0, note.beat - from)
            note.copy(beat = beat, length = (end - from) - beat)
        }
        val melody = clipped(notes)
        val ghostNotes = clipped(ghosts)
        if (melody.isEmpty() && ghostNotes.isEmpty()) return
        scope.launch {
            if (!flags.engineStarted) {
                AudioRouteManager.configureSession()
                player.begin()
                flags.engineStarted = true
            }
            player.setClickMode(false)
            player.prepareSelectedInstrument()
            playStartBeat = from
            player.schedule(melody, bpm(), 0.0, preview = false, ghosts = ghostNotes) {
                isPlaying = false
                playheadBeat = playStartBeat
            }
            isPlaying = true
        }
    }
    /** Keeps the playhead on screen while it plays, unless a finger has the roll. */
    fun followPlayhead() {
        if (!isPlaying || camera.viewportWidth <= 0 || edge.steered || camera.isNavigating || camera.isMoving) return
        val shot = camera.shot
        val shown = camera.viewportWidth / shot.zoomX
        val x = leadW() + displayBeat() * beatW
        if (x > shot.originX + shown - 24 * d / shot.zoomX || x < shot.originX) camera.glide(max(0.0, x - shown * 0.2))
    }
    fun setTempo(value: Double) {
        val newValue = slowestFittingTempo(Math.round(value).toDouble())
        if (newValue == bpm()) return
        if (isPlaying) stopPlayback()
        ExerciseStore.exercise(id)?.let { ExerciseStore.stage(it.copy(bpm = newValue)) }
    }

    // Leaving

    fun attemptLeave() {
        if (isPlaying) stopPlayback()
        if (hasOverlappingNotes()) showOverlapWarning = true else nav.pop()
    }
    fun leaveDiscardingChanges() {
        notes = opened.notes
        texts = opened.texts
        ghosts = opened.ghosts
        ExerciseStore.restorePattern(opened.notes, opened.texts, opened.ghosts, id)
        ExerciseStore.exercise(id)?.let { if (it.bpm != opened.bpm) ExerciseStore.stage(it.copy(bpm = opened.bpm)) }
        ExerciseStore.publishStagedEdits()
        ExerciseDates.restore(opened.dates, id)
        ToastCenter.suppressNext()
        nav.pop()
    }
    BackHandler { attemptLeave() }

    // The camera

    fun rollLimits(heightPx: Double, widthPoints: Double): PanZoomLimits {
        val fitRows = if (heightPx > 0) heightPx / (gridH * d) else 1.0
        return PanZoomLimits(
            PanZoomLimits.Dimension(rollMinZoomAcross * d..rollMaxZoom * d, 0.0..widthPoints),
            PanZoomLimits.Dimension(min(1.0, max(rollMinZoomDown, fitRows)) * d..rollMaxZoom * d, 0.0..gridH.toDouble()),
        )
    }
    /** How far down the roll opens: on the notes in the first screenful, or the first one. */
    fun openingOffset(widthPoints: Double, heightPoints: Double): Double {
        val openedNotes = opened.notes + opened.ghosts
        val first = openedNotes.minByOrNull { it.beat } ?: return 0.0
        val lead = opened.texts.fold(0.0) { acc, label -> max(acc, -min(0.0, label.beat)) }
        val screenEnd = (widthPoints - pianoW) / beatW - lead
        val onScreen = openedNotes.filter { it.beat < screenEnd }
        val rows = (onScreen.ifEmpty { listOf(first) }).map { hiPitch - it.pitch }
        val top = rows.min() * rowH.toDouble()
        val bottom = (rows.max() + 1) * rowH.toDouble()
        var offset = (top + bottom - heightPoints) / 2
        if (bottom - top > heightPoints) {
            val firstTop = (hiPitch - first.pitch) * rowH.toDouble()
            val margin = min(rowH.toDouble(), max(0.0, (heightPoints - rowH) / 2))
            offset = min(max(offset, firstTop + rowH + margin - heightPoints), firstTop - margin)
        }
        return min(max(offset, 0.0), max(0.0, gridH - heightPoints))
    }
    fun viewportChanged(widthPx: Int, heightPx: Int) {
        val gridWidth = max(0.0, widthPx - pianoPx.toDouble())
        camera.update(gridWidth, heightPx.toDouble(), rollLimits(heightPx.toDouble(), contentW()))
        if (flags.rollTouched) return
        val placed = camera.isPlaced
        val shot = camera.shot
        camera.jump(PanZoomShot(if (placed) shot.originX else 0.0, openingOffset(widthPx / d.toDouble(), heightPx / d.toDouble()),
            if (placed) shot.zoomX else d.toDouble(), if (placed) shot.zoomY else d.toDouble()))
    }

    // The lead before beat 0 grows and shrinks under labels: the view moves with it.
    val extentNow = leadW() to contentW()
    val lastExtent = remember { arrayOfNulls<Pair<Double, Double>>(1) }
    SideEffect {
        val old = lastExtent[0]
        lastExtent[0] = extentNow
        if (old == null || old == extentNow || camera.viewportWidth <= 0) return@SideEffect
        val shift = extentNow.first - old.first
        if (shift != 0.0 && edge.drag != null) edge.steered = true
        camera.update(camera.viewportWidth, camera.viewportHeight, rollLimits(camera.viewportHeight, extentNow.second), shiftX = shift)
    }

    // Tools

    fun grown(note: MIDINote, anchor: Double, pointer: Double, layer: NoteLayer): MIDINote = if (pointer >= anchor) {
        val wanted = max(minLength, snapped(pointer - anchor))
        val room = max(minLength, noteEndLimit() - anchor)
        if (wanted > room + beatEpsilon) flags.hitLengthLimit = true
        note.copy(beat = anchor, length = minOf(wanted, room, spaceAfter(anchor, layer, note.pitch)))
    } else {
        val rightEdge = anchor + minLength
        val leftLimit = rightEdge - spaceBefore(rightEdge, layer, note.pitch)
        val beat = min(max(snapped(pointer), leftLimit), anchor)
        note.copy(beat = beat, length = rightEdge - beat)
    }

    fun noteChanged(v: RollTouch, layer: NoteLayer) {
        when (val state = interaction) {
            is Interaction.Idle -> {
                if (beatValue(v.start.x) < 0) {
                    interaction = Interaction.DeadSpace
                    return
                }
                val hit = noteAt(v.start, layer)
                if (hit != null) {
                    val edge = resizeEdge(hit, gridPoint(v.start).x)
                    interaction = if (edge != null) Interaction.Resizing(hit.id, edge)
                    else Interaction.MovingNote(hit.id, beatValue(v.start.x) - hit.beat)
                } else {
                    val start = snappedBeat(v.start.x)
                    val pitch = pitchAt(v.start.y)
                    refusalOfNewNote(layer, start)?.let {
                        interaction = Interaction.Refused(it)
                        return
                    }
                    if (isOccupied(start, layer, pitch) || spaceAfter(start, layer, pitch) < minLength) {
                        interaction = Interaction.PendingNote(pitch, start)
                        return
                    }
                    interaction = Interaction.Creating(MIDINote(pitch = pitch, beat = start, length = minLength), start, layer)
                }
            }
            is Interaction.PendingNote -> {
                val pointer = beatValue(v.location.x)
                val from = beatValue(v.start.x)
                if (pointer > from) {
                    val anchor = nextFreeStart(state.origin, layer, state.pitch)
                    if (anchor != null && pointer >= anchor) {
                        if (anchor + minLength > noteEndLimit() + beatEpsilon) {
                            interaction = Interaction.Refused(Refusal.TooLong)
                            return
                        }
                        val note = MIDINote(pitch = state.pitch, beat = anchor, length = minLength)
                        interaction = Interaction.Creating(grown(note, anchor, pointer, layer), anchor, layer)
                    }
                } else if (pointer < from) {
                    val end = previousFreeEnd(state.origin, layer, state.pitch)
                    if (end != null && pointer <= end) {
                        if (end > noteEndLimit() + beatEpsilon) {
                            interaction = Interaction.Refused(Refusal.TooLong)
                            return
                        }
                        val anchor = end - minLength
                        val note = MIDINote(pitch = state.pitch, beat = anchor, length = minLength)
                        interaction = Interaction.Creating(grown(note, anchor, pointer, layer), anchor, layer)
                    }
                }
            }
            is Interaction.Creating -> interaction = Interaction.Creating(
                grown(state.note, state.anchor, beatValue(v.location.x), state.layer), state.anchor, state.layer)
            is Interaction.Resizing -> {
                val note = layerNotes(layer).firstOrNull { it.id == state.id } ?: return
                val pointer = beatValue(v.location.x)
                val updated = when (state.edge) {
                    ResizeEdge.Trailing -> {
                        val wanted = max(minLength, snapped(pointer - note.beat))
                        val room = max(minLength, noteEndLimit() - note.beat)
                        if (wanted > room + beatEpsilon) flags.hitLengthLimit = true
                        note.copy(length = minOf(wanted, room, spaceAfter(note.beat, layer, note.pitch, state.id)))
                    }
                    ResizeEdge.Leading -> {
                        val rightEdge = note.beat + note.length
                        val leftLimit = rightEdge - spaceBefore(rightEdge, layer, note.pitch, state.id)
                        val beat = min(max(snapped(pointer), leftLimit), rightEdge - minLength)
                        note.copy(beat = beat, length = rightEdge - beat)
                    }
                }
                replace(updated, layer)
            }
            is Interaction.MovingNote -> {
                val note = layerNotes(layer).firstOrNull { it.id == state.id } ?: return
                var desired = max(0.0, snapped(beatValue(v.location.x) - state.grabDX))
                val limit = noteEndLimit()
                if (desired + note.length > limit + beatEpsilon) {
                    desired = max(0.0, limit - note.length)
                    flags.hitLengthLimit = true
                }
                val pitch = pitchAt(v.location.y)
                val landing = placement(desired, note.length, layer, pitch, state.id) ?: note.beat
                if (landing + note.length > limit + beatEpsilon) {
                    flags.hitLengthLimit = true
                    return
                }
                replace(note.copy(pitch = pitch, beat = landing), layer)
            }
            else -> {}
        }
    }

    fun noteEnded(layer: NoteLayer) {
        if (flags.hitLengthLimit) {
            flags.hitLengthLimit = false
            showRefusal(Refusal.TooLong)
        }
        when (val state = interaction) {
            is Interaction.Creating ->
                if (state.layer == NoteLayer.Melody) setNotesTo(notes + state.note) else setGhostsTo(ghosts + state.note)
            is Interaction.Refused -> showRefusal(state.refusal)
            is Interaction.PendingNote -> when (layer) {
                NoteLayer.Melody -> ToastCenter.show(L("Notes Can't Overlap"), Icons.Filled.Warning)
                NoteLayer.Ghost -> ToastCenter.show(L("Up to %d Ghost Notes at Once", maxGhostsAtOnce), Icons.Filled.Warning)
            }
            else -> {}
        }
        interaction = Interaction.Idle
    }

    fun textChanged(v: RollTouch) {
        when (val state = interaction) {
            is Interaction.Idle -> {
                val hit = textAt(v.start)
                interaction = when {
                    hit != null -> Interaction.MovingText(hit.id, beatValue(v.start.x) - hit.centreBeat, false)
                    beatValue(v.start.x) < 0 -> Interaction.DeadSpace
                    else -> Interaction.PendingText(v.start)
                }
            }
            is Interaction.MovingText -> {
                val shot = camera.shot
                val moved = hypot(v.translation.x * shot.zoomX, v.translation.y * shot.zoomY) > 6 * d
                if (moved) {
                    val i = texts.indexOfFirst { it.id == state.id }
                    if (i >= 0) {
                        val centre = min(snappedTextCentre(beatValue(v.location.x) - state.grabDX), ExerciseLimits.patternBeats)
                        val label = texts[i]
                        val updated = label.copy(beat = midiTextBeat(label.text, centre, firstNoteCentre()), pitch = pitchAt(v.location.y))
                        setTextsTo(texts.toMutableList().also { it[i] = updated })
                    }
                }
                interaction = state.copy(moved = moved)
            }
            else -> {}
        }
    }

    fun beginEditingText(textID: UUID, isNew: Boolean) {
        isNewText = isNew
        editingTextID = textID
    }

    fun textEnded() {
        when (val state = interaction) {
            is Interaction.PendingText -> {
                if (!hasRoomForLabel()) {
                    showRefusal(Refusal.TooManyLabels)
                } else {
                    val centre = min(snappedTextCentre(beatValue(state.point.x)), ExerciseLimits.patternBeats)
                    val label = MIDIText(text = "", pitch = pitchAt(state.point.y), beat = midiTextBeat("", centre, firstNoteCentre()))
                    beginEditingText(label.id, isNew = true)
                    setTextsTo(texts + label)
                }
            }
            is Interaction.MovingText -> if (!state.moved) beginEditingText(state.id, isNew = false)
            else -> {}
        }
        interaction = Interaction.Idle
    }

    fun commitText(input: String) {
        val textID = editingTextID ?: return
        val trimmed = input.limited(TextLimit.label).trim()
        editingTextID = null
        if (trimmed.isEmpty()) {
            setTextsTo(texts.filter { it.id != textID })
        } else {
            val i = texts.indexOfFirst { it.id == textID }
            if (i >= 0) {
                val centre = texts[i].centreBeat
                setTextsTo(texts.toMutableList().also {
                    it[i] = it[i].copy(text = trimmed, beat = midiTextBeat(trimmed, centre, firstNoteCentre()))
                })
            }
        }
    }

    fun cancelText() {
        val textID = editingTextID
        editingTextID = null
        if (isNewText && textID != null) setTextsTo(texts.filter { it.id != textID })
    }

    fun eraseChanged(v: RollTouch) {
        val ghost = noteAt(v.location, NoteLayer.Ghost)
        val note = if (ghost == null) noteAt(v.location, NoteLayer.Melody) else null
        when {
            ghost != null -> setGhostsTo(ghosts.filter { it.id != ghost.id })
            note != null -> setNotesTo(notes.filter { it.id != note.id })
            else -> textAt(v.location)?.let { label -> setTextsTo(texts.filter { it.id != label.id }) }
        }
        interaction = Interaction.Erasing
    }

    fun applyTool(touch: RollTouch) {
        when (tool) {
            Tool.Pen -> noteChanged(touch, NoteLayer.Melody)
            Tool.Ghost -> noteChanged(touch, NoteLayer.Ghost)
            Tool.Text -> textChanged(touch)
            Tool.Erase -> eraseChanged(touch)
            Tool.Hand -> {}
        }
    }

    // Fingers: the tools, and the camera taking over from them

    fun patternSnapshot() = PatternSnapshot(notes, ghosts, texts, ExerciseDates.timestamps(id))
    /** Puts back whatever the press drew, now that it turned out to move the roll. */
    fun takeBackToolDrag() {
        edge.end()
        flags.hitLengthLimit = false
        press.before?.let { before ->
            press.before = null
            var changed = false
            if (notes != before.notes) { notes = before.notes; writeNotes(before.notes); changed = true }
            if (ghosts != before.ghosts) { ghosts = before.ghosts; writeGhosts(before.ghosts); changed = true }
            if (texts != before.texts) { setTextsTo(before.texts); changed = true }
            if (changed) ExerciseDates.restore(before.dates, id)
        }
        if (interaction != Interaction.Idle) interaction = Interaction.Idle
    }
    fun releaseToolLockIfDone() {
        if (!press.isDown && !press.fingerOnRoll) press.toolLocked = false
    }

    fun edgeScrollAxes(): PanAxes = when (val state = interaction) {
        is Interaction.MovingNote, Interaction.Erasing -> PanAxes.both
        is Interaction.MovingText -> if (state.moved) PanAxes.both else PanAxes.none
        is Interaction.Creating, is Interaction.PendingNote, is Interaction.Resizing -> PanAxes.across
        else -> PanAxes.none
    }
    fun edgeSpeed(distance: Float, pressed: Float, zone: Float): Float {
        if (distance >= zone || pressed - distance < edgeScrollSlop * d) return 0f
        val depth = min(1f, (zone - distance) / zone)
        return edgeScrollMaxSpeed * d * depth * depth
    }
    /** Pixels a second, each way. */
    fun edgeScrollVelocity(): Offset {
        val width = camera.viewportWidth.toFloat()
        val height = camera.viewportHeight.toFloat()
        val drag = edge.drag ?: return Offset.Zero
        if (width <= 0 || height <= 0) return Offset.Zero
        val axes = edgeScrollAxes()
        var vx = 0f
        var vy = 0f
        if (axes.horizontal) {
            val left = pianoPx
            val right = pianoPx + width
            val zone = min(edgeScrollZone * d, width / 4)
            vx = edgeSpeed(right - drag.finger.x, right - drag.pressedAt.x, zone) -
                edgeSpeed(drag.finger.x - left, drag.pressedAt.x - left, zone)
        }
        if (axes.vertical) {
            val zone = min(edgeScrollZone * d, height / 4)
            vy = edgeSpeed(height - drag.finger.y, height - drag.pressedAt.y, zone) -
                edgeSpeed(drag.finger.y, drag.pressedAt.y, zone)
        }
        return Offset(vx, vy)
    }
    fun updateEdgeScroll() {
        if (edgeScrollVelocity() == Offset.Zero) edge.stop() else edge.start()
    }
    fun edgeScrollStep(step: Double, elapsed: Double) {
        val velocity = edgeScrollVelocity()
        val drag = edge.drag
        if (drag == null || velocity == Offset.Zero) {
            edge.stop()
            return
        }
        val seconds = min(step, 1.0 / 60) * min(1.0, elapsed / edgeScrollEaseIn)
        val shot = camera.shot
        val limit = edgeScrollMaxSpeed.toDouble()
        val to = camera.clamped(
            shot.originX + (velocity.x / shot.zoomX).coerceIn(-limit, limit) * seconds,
            shot.originY + (velocity.y / shot.zoomY).coerceIn(-limit, limit) * seconds,
            shot.zoomX, shot.zoomY)
        if (to.x == shot.originX && to.y == shot.originY) return
        edge.steered = true
        camera.scroll(to.x, to.y)
        applyTool(RollTouch(drag.start, rollPoint(drag.finger, camera.shot)))
    }
    edge.onFrame = ::edgeScrollStep

    /** A finger pressed at `pressedAt` (pixels in the roll's view) is now at `finger`. */
    fun rollTouch(pressedAt: Offset, finger: Offset): RollTouch {
        edge.drag?.let { if (it.pressedAt != pressedAt) edge.end() }
        val shot = camera.shot
        val start = edge.drag?.start ?: rollPoint(pressedAt, shot)
        edge.drag = RollEdgeScroll.Drag(start, pressedAt, finger)
        return RollTouch(start, rollPoint(finger, shot))
    }
    fun toolMoved(pressedAt: Offset, finger: Offset) {
        if (press.toolLocked || pressedAt.x < pianoPx || tool == Tool.Hand) return
        flags.rollTouched = true
        if (press.before == null) press.before = patternSnapshot()
        applyTool(rollTouch(pressedAt, finger))
        updateEdgeScroll()
    }
    fun toolLifted(pressedAt: Offset) {
        edge.end()
        if (press.toolLocked || pressedAt.x < pianoPx || tool == Tool.Hand) return
        press.before = null
        when (tool) {
            Tool.Pen -> noteEnded(NoteLayer.Melody)
            Tool.Ghost -> noteEnded(NoteLayer.Ghost)
            Tool.Text -> textEnded()
            Tool.Erase -> interaction = Interaction.Idle
            Tool.Hand -> {}
        }
    }
    fun fingersLifted() {
        edge.end()
        press.before = null
        releaseToolLockIfDone()
    }
    val onToolMoved by rememberUpdatedState(::toolMoved)
    val onToolLifted by rememberUpdatedState(::toolLifted)
    val onFingersLifted by rememberUpdatedState(::fingersLifted)
    val onFollow by rememberUpdatedState(::followPlayhead)

    // Effects

    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        launch { while (true) withFrameNanos { frame = it } }
        while (true) {
            delay(250)
            onFollow()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val stopForBackground by rememberUpdatedState({ if (isPlaying) stopPlayback() })
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) stopForBackground() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        onDispose {
            edge.end()
            edge.onFrame = null
            camera.stopMotion()
            player.release()
            if (flags.engineStarted) AudioRouteManager.deactivateSession()
            ExerciseStore.publishStagedEdits()
            CommunitySync.seedDifficulty(id)
        }
    }

    // What is drawn

    val shownNotes = liveNotes()
    val shownGhosts = liveGhosts()
    val overlaps = remember(shownNotes) { overlapSpans(shownNotes) }
    val ghostCovers = remember(shownNotes, shownGhosts) { ghostCoverSpans(shownNotes, shownGhosts) }
    val labelScales = remember(texts) { textScales() }
    val snapLine = textSnapLine()
    val dimmedID = inProgressID()
    val leadNow = leadW()
    val lastBeatNow = totalBeats()

    val toolHelp = mapOf(
        Tool.Pen to L("Draw notes: drag on the grid to make one, drag a note to move it, or drag its ends to make it longer or shorter."),
        Tool.Text to L("Write a label on the grid, for the syllable to sing. Tap a label to change it, or drag it somewhere else."),
        Tool.Erase to L("Erase notes and labels by dragging across them."),
        Tool.Hand to L("Scroll the grid around without changing anything."),
        Tool.Ghost to L("Draw ghost notes the way you draw notes. They're played but never sung or scored, and while they play over a note only they are heard, so the note can be hidden in a chord. Up to %d can play at once.", maxGhostsAtOnce),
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
                Tool.Hand to Icons.Filled.BackHand, Tool.Ghost to DashedRectangleIcon).forEach { (t, icon) ->
                Box(
                    Modifier
                        .padding(horizontal = 1.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (tool == t) palette.accent.copy(alpha = 0.2f) else Color.Transparent)
                        .clickable { tool = t }
                        .explain(toolHelp[t])
                        .padding(6.dp),
                ) { Icon(icon, null, tint = palette.accent, modifier = Modifier.size(22.dp)) }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).background(Color.Black)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Ruler(camera, d, leadNow, lastBeatNow, { frame }, ::displayBeat) { x ->
                    if (isPlaying) stopPlayback()
                    val shot = camera.shot
                    val beat = (x / shot.zoomX + shot.originX - leadW()) / beatW
                    playheadBeat = min(totalBeats().toDouble(), max(0.0, snapped(beat)))
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .onSizeChanged { viewportChanged(it.width, it.height) }
                        // The tools, which see each touch after the camera below has had it, so a
                        // press that stops the roll gliding, or turns into a pinch, draws nothing.
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                press.fingerOnRoll = true
                                val pressedAt = down.position
                                var tracking = true
                                onToolMoved(pressedAt, pressedAt)
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (tracking) {
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null || !change.pressed) {
                                            tracking = false
                                            // The lift can carry the finger's last stretch of
                                            // movement: the tool hears it before it ends.
                                            if (change != null && change.positionChangedIgnoreConsumed()) {
                                                onToolMoved(pressedAt, change.position)
                                            }
                                            onToolLifted(pressedAt)
                                        } else if (change.positionChangedIgnoreConsumed()) {
                                            onToolMoved(pressedAt, change.position)
                                        }
                                    }
                                    if (event.changes.none { it.pressed }) break
                                }
                                if (tracking) onToolLifted(pressedAt)
                                press.fingerOnRoll = false
                                onFingersLifted()
                            }
                        }
                        .panZoomTouches(
                            camera,
                            oneFingerAxes = { point ->
                                when {
                                    point.x < pianoPx -> PanAxes.down
                                    tool == Tool.Hand -> PanAxes.both
                                    else -> PanAxes.none
                                }
                            },
                            viewportOrigin = Offset(pianoPx, 0f),
                            onPressBegan = { stopped ->
                                press.isDown = true
                                press.toolLocked = stopped
                                if (stopped) takeBackToolDrag()
                            },
                            onPressEnded = {
                                press.isDown = false
                                releaseToolLockIfDone()
                            },
                            onNavigationBegan = {
                                flags.rollTouched = true
                                press.toolLocked = true
                                takeBackToolDrag()
                            },
                        )
                ) {
                    Row(Modifier.fillMaxSize()) {
                        PianoKeys(camera, d)
                        // Clipped, so what is scrolled off the grid's left edge doesn't
                        // draw over the keys.
                        Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
                            RollCanvas(camera, d, leadNow, lastBeatNow, shownNotes, shownGhosts, texts, labelScales,
                                overlaps, ghostCovers, dimmedID, snapLine)
                            Canvas(Modifier.fillMaxSize()) {
                                frame
                                val shot = camera.shot
                                val x = ((leadNow + displayBeat() * beatW - shot.originX) * shot.zoomX).toFloat()
                                if (x < 0 || x > size.width) return@Canvas
                                val top = max(0f, (-shot.originY * shot.zoomY).toFloat())
                                val bottom = min(size.height, ((gridH - shot.originY) * shot.zoomY).toFloat())
                                if (bottom <= top) return@Canvas
                                drawLine(Color.Red.copy(alpha = 0.9f), Offset(x, top), Offset(x, bottom), 1.5f * d)
                            }
                            PanZoomScrollIndicators(camera, Modifier.fillMaxSize())
                        }
                    }
                }
            }
            AnimatedVisibility(visible = showsTempo,
                enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                TempoPanel(bpm(), ::setTempo)
            }
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF1A1A1A)).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Icon(Icons.Filled.SkipPrevious, L("Go to Start"), tint = Color.White,
                    modifier = Modifier.clickable { if (isPlaying) stopPlayback(); playheadBeat = 0.0 }
                        .explain(L("Puts the playhead back at the beginning.")))
                val canPlay = notes.isNotEmpty() || ghosts.isNotEmpty()
                Icon(if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (isPlaying) L("Stop") else L("Play"),
                    tint = if (canPlay) Color.White else Color.Gray,
                    modifier = Modifier.size(28.dp)
                        .clickable(enabled = canPlay) { if (isPlaying) stopPlayback() else startPlayback(playheadBeat) }
                        .explain(L("Plays what you have drawn from the playhead, so you can hear it. Nothing is recorded or scored here.")))
                val b = run { frame; max(0.0, displayBeat()) }
                Text("${b.toInt() / beatsPerMeasure + 1}.${b.toInt() % beatsPerMeasure + 1}",
                    style = TextStyles.footnote.copy(fontFamily = FontFamily.Monospace), color = Color.Gray,
                    modifier = Modifier.explain(L("Where the playhead stands, as bar and beat.")))
                Spacer(Modifier.weight(1f))
                Text(L("%d BPM", bpm().toInt()), style = TextStyles.footnote,
                    color = if (showsTempo) Color.White else Color.Gray,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (showsTempo) palette.accent.copy(alpha = 0.2f) else Color.Transparent)
                        .clickable { showsTempo = !showsTempo }
                        .explain(L("The exercise's tempo, in beats per minute. Tap it to show or hide a slider that changes it."))
                        .padding(horizontal = 8.dp, vertical = 6.dp))
            }
        }
    }

    editingTextID?.let { textID ->
        key(textID) {
            TextInputDialog(
                title = L("Text"),
                message = L("Enter text to place on the grid."),
                initial = texts.firstOrNull { it.id == textID }?.text ?: "",
                placeholder = L("Label"),
                allowsEmpty = true,
                limit = TextLimit.label,
                onConfirm = { input -> commitText(input) },
                onDismiss = { if (editingTextID != null) cancelText() },
            )
        }
    }
    if (showOverlapWarning) {
        ChoiceDialog(
            L("Overlapping Notes"),
            L("The sections marked red are sung at the same time as another note. An exercise can only have one note sounding at a time, so it can't be saved like this.\n\nGo back and fix the red sections, or leave and discard the changes you made in this editor."),
            listOf(L("Leave Without Saving") to { leaveDiscardingChanges() }),
            onDismiss = { showOverlapWarning = false },
            destructiveIndex = 0,
            cancelLabel = L("Stay in Editor"),
        )
    }
}

/** The beats the grid draws across a view `widthPx` wide at `zoom`: all of them, or more to fill it. */
private fun shownBeats(widthPx: Float, zoom: Double, lead: Double, totalBeats: Int): Int {
    val fill = ceil((widthPx / zoom - lead) / beatW)
    return max(totalBeats, if (fill.isFinite()) min(fill, Int.MAX_VALUE.toDouble()).toInt() else 0)
}

@Composable
private fun Ruler(camera: PanZoomCamera, d: Float, lead: Double, totalBeats: Int, frame: () -> Long,
                  displayBeat: () -> Double, onSeek: (Float) -> Unit) {
    val paint = remember(d) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9 * d
            color = android.graphics.Color.GRAY
            typeface = Typeface.create(Typeface.DEFAULT, 500, false)
        }
    }
    val seek by rememberUpdatedState(onSeek)
    Row(Modifier.fillMaxWidth().height(rulerH.dp)) {
        Box(Modifier.width(pianoW.dp).fillMaxHeight().background(Color(0xFF212121)))
        Canvas(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clipToBounds()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        seek(down.position.x)
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { if (it.pressed) seek(it.position.x); it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            frame()
            val shot = camera.shot
            drawRect(Color(0xFF212121))
            val zoom = shot.zoomX
            val beatPx = (beatW * zoom).toFloat()
            val ox = ((lead - shot.originX) * zoom).toFloat()
            drawRect(Color.Black, Offset(ox - (lead * zoom).toFloat(), 0f), Size((lead * zoom).toFloat(), size.height))
            val beatTicks = beatPx >= closestBeatLines * d
            var numberEvery = 1
            while (numberEvery * beatsPerMeasure * beatPx < 22 * d) numberEvery *= 2
            val shownFrom = (shot.originX - lead) / beatW
            val shownTo = shownFrom + size.width / zoom / beatW
            val lastBeat = shownBeats(size.width, zoom, lead, totalBeats)
            wholeSpan(shownFrom, shownTo, 0, lastBeat)?.forEach { beat ->
                val x = ox + beat * beatPx
                val isBar = beat % beatsPerMeasure == 0
                if (!isBar && !beatTicks) return@forEach
                drawLine(Color(if (isBar) 0xFF999999 else 0xFF595959), Offset(x, size.height * if (isBar) 0.35f else 0.65f),
                    Offset(x, size.height), 1 * d)
                if (isBar && (beat / beatsPerMeasure) % numberEvery == 0) {
                    drawContext.canvas.nativeCanvas.drawText("${beat / beatsPerMeasure + 1}", x + 3 * d, 1 * d - paint.ascent(), paint)
                }
            }
            val px = ox + (displayBeat() * beatPx).toFloat()
            val marker = Path().apply {
                moveTo(px - 5 * d, 0f); lineTo(px + 5 * d, 0f); lineTo(px, 8 * d); close()
            }
            drawPath(marker, Color.Red)
            drawLine(Color.Red.copy(alpha = 0.9f), Offset(px, 0f), Offset(px, size.height), 1.5f * d)
        }
    }
}

@Composable
private fun PianoKeys(camera: PanZoomCamera, d: Float) {
    val paint = remember(d) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.RIGHT; typeface = Typeface.create(Typeface.DEFAULT, 500, false) }
    }
    Canvas(Modifier.width(pianoW.dp).fillMaxHeight()) {
        val shot = camera.shot
        val zoom = shot.zoomY
        val keyH = (rowH * zoom).toFloat()
        val top = (-shot.originY * zoom).toFloat()
        // Every key named while there is room; further out only the Cs.
        val namesAll = keyH >= 12 * d
        paint.textSize = (if (namesAll) 9f else min(9f, max(6f, keyH / d - 1))) * d
        val shownFrom = shot.originY / rowH
        val shownTo = shownFrom + size.height / zoom / rowH
        wholeSpan(shownFrom, shownTo, 0, totalRows - 1)?.forEach { row ->
            val pitch = hiPitch - row
            val y = top + row * keyH
            drawRect(if (isBlack(pitch)) Color(0xFF141414) else Color(0xFFE0E0E0), Offset(0f, y), Size(size.width, keyH))
            drawLine(Color.Gray.copy(alpha = 0.3f), Offset(0f, y + keyH), Offset(size.width, y + keyH), 0.5f * d)
            if (!namesAll && pitch % 12 != 0) return@forEach
            paint.color = if (isBlack(pitch)) android.graphics.Color.WHITE else android.graphics.Color.BLACK
            drawContext.canvas.nativeCanvas.drawText(pitchName(pitch), size.width - 4 * d, paint.centredBaseline(y + keyH / 2), paint)
        }
        drawLine(Color.Gray.copy(alpha = 0.5f), Offset(size.width - 0.5f * d, max(0f, top)),
            Offset(size.width - 0.5f * d, min(size.height, top + (gridH * zoom).toFloat())), 1 * d)
    }
}

@Composable
private fun RollCanvas(
    camera: PanZoomCamera, d: Float, lead: Double, totalBeats: Int,
    notes: List<MIDINote>, ghosts: List<MIDINote>, texts: List<MIDIText>, labelScales: DoubleArray,
    overlaps: Map<UUID, List<Span>>, ghostCovers: Map<UUID, List<Span>>, dimmedID: UUID?,
    snapLine: Triple<Float, Float, Float>?,
) {
    val namePaint = remember(d) { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, 500, false) } }
    val textPaint = remember(d) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            color = labelOrange.toArgb()
            typeface = Typeface.create(Typeface.DEFAULT, 600, false)
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val shot = camera.shot
        val zoomX = shot.zoomX
        val zoomY = shot.zoomY
        fun screenX(x: Double) = ((x + lead - shot.originX) * zoomX).toFloat()
        fun screenY(y: Double) = ((y - shot.originY) * zoomY).toFloat()
        fun screen(rect: Rect) = Rect(screenX(rect.left.toDouble()), screenY(rect.top.toDouble()),
            screenX(rect.right.toDouble()), screenY(rect.bottom.toDouble()))
        fun noteRect(note: MIDINote) = Rect(Offset((note.beat * beatW).toFloat(), (hiPitch - note.pitch) * rowH),
            Size((note.length * beatW).toFloat(), rowH))
        val corner = (3 * min(zoomX, zoomY)).toFloat()
        val smallCorner = (2 * min(zoomX, zoomY)).toFloat()

        // The room before beat 0 that labels hang into.
        drawRect(Color.Black, Offset(screenX(-lead), screenY(0.0)), Size((lead * zoomX).toFloat(), (gridH * zoomY).toFloat()))
        val visibleLeft = shot.originX - lead
        val visibleTop = shot.originY
        val visibleRight = visibleLeft + size.width / zoomX
        val visibleBottom = visibleTop + size.height / zoomY
        val visible = Rect(visibleLeft.toFloat(), visibleTop.toFloat(), visibleRight.toFloat(), visibleBottom.toFloat())
        val lastBeat = shownBeats(size.width, zoomX, lead, totalBeats)
        val left = max(0.0, visibleLeft)
        val right = min(lastBeat * beatW.toDouble(), visibleRight)
        val rows = wholeSpan(visibleTop / rowH, visibleBottom / rowH, 0, totalRows - 1)
        if (rows != null && right > left) {
            for (row in rows) {
                val pitch = hiPitch - row
                drawRect(if (isBlack(pitch)) Color(0xFF1A1A1A) else Color(0xFF2B2B2B),
                    Offset(screenX(left), screenY(row * rowH.toDouble())),
                    Size(((right - left) * zoomX).toFloat(), (rowH * zoomY).toFloat()))
            }
            for (row in rows.first..(rows.last + 1)) {
                val y = screenY(row * rowH.toDouble())
                drawLine(Color(0xFF383838), Offset(screenX(left), y), Offset(screenX(right), y), 0.5f * d)
            }
        }
        val beatLines = beatW * zoomX >= closestBeatLines * d
        wholeSpan(visibleLeft / beatW, visibleRight / beatW, 0, lastBeat)?.forEach { beat ->
            val isBar = beat % 4 == 0
            if (!isBar && !beatLines) return@forEach
            val x = screenX(beat * beatW.toDouble())
            drawLine(Color(if (isBar) 0xFF737373 else 0xFF404040), Offset(x, screenY(0.0)), Offset(x, screenY(gridH.toDouble())),
                (if (isBar) 1.5f else 0.5f) * d)
        }

        val nameSize = (8 * zoomY / d).coerceIn(8.0, 11.0).toFloat() * d
        namePaint.textSize = nameSize
        fun fitsName(box: Rect) = box.width > 20 * d && box.height >= nameSize
        for (note in notes) {
            val rect = noteRect(note)
            if (!rect.overlaps(visible)) continue
            val inner = screen(rect.deflate(1f))
            val dimmed = note.id == dimmedID
            drawRoundRect(noteGreen.copy(alpha = if (dimmed) 0.6f else 0.88f), inner.topLeft, inner.size, CornerRadius(corner))
            drawRoundRect(noteGreen, inner.topLeft, inner.size, CornerRadius(corner), style = Stroke(1 * d))
            fun mark(spans: List<Span>, colour: Color) {
                for (span in spans) {
                    val x0 = max(inner.left, screenX(span.start * beatW))
                    val x1 = min(inner.right, screenX(span.end * beatW))
                    if (x1 <= x0) continue
                    drawRoundRect(colour, Offset(x0, inner.top), Size(x1 - x0, inner.height), CornerRadius(smallCorner))
                }
            }
            ghostCovers[note.id]?.let { mark(it, ghostOverNoteColor.copy(alpha = if (dimmed) 0.6f else 0.95f)) }
            overlaps[note.id]?.let {
                mark(it, noteRed.copy(alpha = if (dimmed) 0.7f else 0.95f))
                drawRoundRect(noteRed, inner.topLeft, inner.size, CornerRadius(corner), style = Stroke(1.5f * d))
            }
            if (fitsName(inner)) {
                namePaint.color = android.graphics.Color.BLACK
                drawContext.canvas.nativeCanvas.drawText(pitchName(note.pitch), inner.left + 3 * d, namePaint.centredBaseline(inner.center.y), namePaint)
            }
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf(3 * d, 2 * d))
        for (ghost in ghosts) {
            val box = noteRect(ghost)
            if (!box.overlaps(visible)) continue
            val inner = screen(box.deflate(1f))
            val dimmed = ghost.id == dimmedID
            // Filled only where no note of its pitch is drawn under it.
            val under = Path()
            for (note in notes) if (note.pitch == ghost.pitch) under.addRect(screen(noteRect(note).deflate(1f)))
            clipPath(under, ClipOp.Difference) {
                drawRoundRect(noteGreen.copy(alpha = if (dimmed) 0.18f else 0.3f), inner.topLeft, inner.size, CornerRadius(corner))
            }
            drawRoundRect(noteGreen.copy(alpha = 0.9f), inner.topLeft, inner.size, CornerRadius(corner),
                style = Stroke(1 * d, pathEffect = dash))
            val named = notes.any {
                it.pitch == ghost.pitch && ghost.beat >= it.beat - beatEpsilon && ghost.beat < it.beat + it.length - beatEpsilon
            }
            if (fitsName(inner) && !named) {
                namePaint.color = Color.White.copy(alpha = 0.75f).toArgb()
                drawContext.canvas.nativeCanvas.drawText(pitchName(ghost.pitch), inner.left + 3 * d, namePaint.centredBaseline(inner.center.y), namePaint)
            }
        }
        snapLine?.let { (x, top, bottom) ->
            drawLine(AppAccent, Offset(screenX(x.toDouble()), screenY(top.toDouble())), Offset(screenX(x.toDouble()), screenY(bottom.toDouble())),
                2 * d, cap = StrokeCap.Round)
        }
        val textZoom = min(zoomX, zoomY).toFloat()
        texts.forEachIndexed { i, label ->
            val scale = labelScales.getOrElse(i) { 1.0 }
            val rect = labelRect(label, scale)
            if (!rect.overlaps(visible)) return@forEachIndexed
            val box = screen(rect)
            val chip = screen(Rect(rect.left + 1, rect.top + 3, rect.right - 1, rect.bottom - 3))
            drawRoundRect(labelOrange.copy(alpha = 0.22f), chip.topLeft, chip.size, CornerRadius(corner))
            drawRoundRect(labelOrange.copy(alpha = 0.6f), chip.topLeft, chip.size, CornerRadius(corner), style = Stroke(1 * d))
            textPaint.textSize = midiTextFontSize * scale.toFloat() * textZoom
            drawContext.canvas.nativeCanvas.drawText(label.text.ifEmpty { " " }, box.center.x, textPaint.centredBaseline(box.center.y), textPaint)
        }
    }
}

/** A label's chip as drawn, narrowed by `scale` where it is fitted between its neighbours. */
private fun labelRect(label: MIDIText, scale: Double): Rect {
    val rect = Rect(Offset((label.beat * beatW).toFloat(), (hiPitch - label.pitch) * rowH), Size(midiTextChipWidth(label.text), rowH))
    val inset = (rect.width - 2) * (1 - scale.toFloat()) / 2
    return Rect(rect.left + inset, rect.top, rect.right - inset, rect.bottom)
}

@Composable
private fun TempoPanel(bpm: Double, onChange: (Double) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF1A1A1A))) {
        Row(
            Modifier.fillMaxWidth().explain(L("How fast the exercise is played, in beats per minute."))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.DirectionsWalk, null, tint = Color.Gray, modifier = Modifier.size(20.dp))
            Slider(
                value = bpm.toFloat(),
                onValueChange = { onChange(it.toDouble()) },
                valueRange = tempoMin.toFloat()..tempoMax.toFloat(),
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = palette.accent,
                    inactiveTrackColor = Color(0xFF3A3A3C), activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
                modifier = Modifier.weight(1f),
            )
            Icon(Icons.AutoMirrored.Filled.DirectionsRun, null, tint = Color.Gray, modifier = Modifier.size(20.dp))
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color(0xFF333333)))
    }
}

/** Where each note is sung over by another, merged into stretches. */
private fun overlapSpans(all: List<MIDINote>): Map<UUID, List<Span>> {
    val result = HashMap<UUID, List<Span>>()
    all.forEachIndexed { i, note ->
        val spans = stretches(note, all.filterIndexed { j, _ -> j != i })
        if (spans.isNotEmpty()) result[note.id] = spans
    }
    return result
}

/** Where a ghost note of its pitch sounds over each note, so only the ghost is heard there. */
private fun ghostCoverSpans(notes: List<MIDINote>, ghosts: List<MIDINote>): Map<UUID, List<Span>> {
    val result = HashMap<UUID, List<Span>>()
    for (note in notes) {
        val spans = stretches(note, ghosts.filter { it.pitch == note.pitch })
        if (spans.isNotEmpty()) result[note.id] = spans
    }
    return result
}

private fun stretches(note: MIDINote, others: List<MIDINote>): List<Span> {
    val spans = ArrayList<Span>()
    for (other in others) {
        val start = max(note.beat, other.beat)
        val end = min(note.beat + note.length, other.beat + other.length)
        if (end - start > beatEpsilon) spans += Span(start, end)
    }
    val merged = ArrayList<Span>()
    for (span in spans.sortedBy { it.start }) {
        val last = merged.lastOrNull()
        if (last != null && span.start <= last.end + beatEpsilon) last.end = max(last.end, span.end) else merged += Span(span.start, span.end)
    }
    return merged
}
