package net.youcansing.learn2sing.screens.playback

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.filled.KeyboardDoubleArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import net.youcansing.learn2sing.core.doublePref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.MIDIText
import net.youcansing.learn2sing.model.PitchSample
import net.youcansing.learn2sing.model.RepeatLayout
import net.youcansing.learn2sing.model.hiPitch
import net.youcansing.learn2sing.model.loPitch
import net.youcansing.learn2sing.model.micDelayBeats
import net.youcansing.learn2sing.model.microphoneDelayKey
import net.youcansing.learn2sing.store.localizedName
import net.youcansing.learn2sing.ui.RepeatingButton
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.visuals.VisualSettings
import net.youcansing.learn2sing.visuals.playbackBeatWidth
import net.youcansing.learn2sing.visuals.playbackKeyboardWidth
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private class Camera(var playheadBeat: Double, var centerPitch: Double, var horizontalZoom: Double = 1.0,
                     var verticalZoom: Double = 1.0)

private class Content(val firstBeat: Double, val lastBeat: Double, val lowPitch: Double, val highPitch: Double)

/**
 * The run just sung as a still picture: the whole exercise with the singer's pitch drawn
 * over it, dragged around and pinched to zoom (horizontally or vertically, by the angle
 * of the fingers). With `onCalibrationDone` it is the sung delay test, with arrows that
 * slide the singing along until it lines up with the notes.
 */
@Composable
fun ExerciseReviewScreen(
    exercise: Exercise,
    notes: List<MIDINote>,
    texts: List<MIDIText>,
    samples: List<PitchSample>,
    bpm: Double,
    repeatLayout: RepeatLayout,
    lookAheadMs: Double = 0.0,
    scoredDelayMs: Double? = null,
    onCalibrationDone: ((Double) -> Unit)? = null,
    onClose: () -> Unit,
) {
    val micDelayMs by doublePref(microphoneDelayKey, 0.0)
    val visuals = remember { VisualSettings.current }
    var calibrationMs by remember { mutableStateOf<Double?>(null) }
    val delayMs = calibrationMs ?: scoredDelayMs ?: micDelayMs
    val lineShift = micDelayBeats(delayMs + lookAheadMs, bpm)
    var camera by remember { mutableStateOf<Camera?>(null) }
    var cameraTick by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val d = density.density
    val paints = remember(d) { ScenePaints(d, visuals.textFont) }
    val safeTop = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() } + 64 * d
    val canvasSize = remember { FloatArray(2) }

    BackHandler(onBack = onClose)

    val keyboardWidth = if (visuals.showKeyboard) playbackKeyboardWidth * d else 0f
    fun playheadX(width: Float) = width / 3
    fun beatWidth(zoom: Double) = (playbackBeatWidth * d * visuals.horizontalZoom * zoom).toFloat()
    fun rowHeight(height: Float, zoom: Double) = (height / (hiPitch - loPitch + 1) * visuals.verticalZoom * zoom).toFloat()
    fun centerY(height: Float, safeBottom: Float) = (height + safeTop - safeBottom) / 2

    fun measureContent(): Content {
        var first = Double.POSITIVE_INFINITY
        var last = Double.NEGATIVE_INFINITY
        notes.forEach { first = min(first, it.beat); last = max(last, it.beat + it.length) }
        texts.forEach { first = min(first, it.centreBeat); last = max(last, it.centreBeat) }
        samples.firstOrNull { !it.pitch.isNaN() }?.let { first = min(first, it.beat - lineShift) }
        samples.lastOrNull { !it.pitch.isNaN() }?.let { last = max(last, it.beat - lineShift) }
        if (first > last) { first = 0.0; last = 0.0 }
        var low = Double.POSITIVE_INFINITY
        var high = Double.NEGATIVE_INFINITY
        notes.forEach { low = min(low, it.pitch.toDouble()); high = max(high, it.pitch.toDouble()) }
        texts.forEach { low = min(low, it.pitch.toDouble()); high = max(high, it.pitch.toDouble()) }
        samples.forEach { if (!it.pitch.isNaN()) { low = min(low, it.pitch); high = max(high, it.pitch) } }
        if (low > high) { low = (hiPitch + loPitch) / 2.0; high = low }
        return Content(first, last, low, high)
    }

    fun clamp(cam: Camera, content: Content) {
        cam.playheadBeat = min(max(cam.playheadBeat, content.firstBeat), content.lastBeat)
        cam.centerPitch = min(max(cam.centerPitch, content.lowPitch), content.highPitch)
    }

    fun resolvedCamera(width: Float, content: Content): Camera {
        val cam = camera ?: run {
            val pitches = notes.map { it.pitch }
            val center = if (pitches.isNotEmpty()) (pitches.min() + pitches.max()) / 2.0 else (content.lowPitch + content.highPitch) / 2
            val firstNote = notes.minOfOrNull { it.beat } ?: content.firstBeat
            Camera(firstNote + (playheadX(width) - keyboardWidth) / beatWidth(1.0), center)
        }
        clamp(cam, content)
        return cam
    }

    fun pitchAt(beat: Double): Double? {
        if (samples.isEmpty()) return null
        val target = beat + lineShift
        var lo = 0
        var hi = samples.size - 1
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (samples[mid].beat < target) lo = mid + 1 else hi = mid
        }
        var nearest = samples[lo]
        if (lo > 0 && abs(samples[lo - 1].beat - target) < abs(nearest.beat - target)) nearest = samples[lo - 1]
        if (abs(nearest.beat - target) >= 0.1 || nearest.pitch.isNaN()) return null
        return nearest.pitch
    }

    val safeBottom = 0f
    val gestures = Modifier.pointerInput(samples, notes) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var axisHorizontal: Boolean? = null
            do {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2) {
                    if (axisHorizontal == null) {
                        val a = pressed[0].position
                        val b = pressed[1].position
                        axisHorizontal = abs(b.x - a.x) >= abs(b.y - a.y)
                    }
                    val zoom = event.calculateZoom()
                    val centroid = event.calculateCentroid()
                    if (zoom != 1f && zoom > 0) {
                        val content = measureContent()
                        val cam = resolvedCamera(canvasSize[0], content)
                        if (axisHorizontal == true) {
                            val offset = centroid.x - playheadX(canvasSize[0])
                            val anchor = cam.playheadBeat + offset / beatWidth(cam.horizontalZoom)
                            val base = beatWidth(1.0)
                            cam.horizontalZoom = (cam.horizontalZoom * zoom).coerceIn((6 * d / base).toDouble(), (400 * d / base).toDouble())
                            cam.playheadBeat = anchor - offset / beatWidth(cam.horizontalZoom)
                        } else {
                            val offset = centroid.y - centerY(canvasSize[1], safeBottom)
                            val anchor = cam.centerPitch - offset / rowHeight(canvasSize[1], cam.verticalZoom)
                            val base = rowHeight(canvasSize[1], 1.0)
                            cam.verticalZoom = (cam.verticalZoom * zoom).coerceIn((3 * d / base).toDouble(), (90 * d / base).toDouble())
                            cam.centerPitch = anchor + offset / rowHeight(canvasSize[1], cam.verticalZoom)
                        }
                        clamp(cam, content)
                        camera = cam
                        cameraTick++
                    }
                    pressed.forEach { if (it.positionChanged()) it.consume() }
                } else if (pressed.size == 1 && axisHorizontal == null) {
                    val pan = event.calculatePan()
                    if (pan != Offset.Zero) {
                        val content = measureContent()
                        val cam = resolvedCamera(canvasSize[0], content)
                        cam.playheadBeat -= pan.x / beatWidth(cam.horizontalZoom)
                        cam.centerPitch += pan.y / rowHeight(canvasSize[1], cam.verticalZoom)
                        clamp(cam, content)
                        camera = cam
                        cameraTick++
                        pressed.forEach { it.consume() }
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .explain(L("The whole exercise with the pitch you sang drawn over it. Drag to move around, pinch to zoom."))
                    .then(gestures)
            ) {
                cameraTick
                canvasSize[0] = size.width
                canvasSize[1] = size.height
                val content = measureContent()
                val cam = resolvedCamera(size.width, content)
                val layout = SceneLayout(size, keyboardWidth, rowHeight(size.height, cam.verticalZoom),
                    beatWidth(cam.horizontalZoom), playheadX(size.width), cam.centerPitch, centerY(size.height, safeBottom))
                val beat = cam.playheadBeat
                val leftBeat = beat + (layout.pianoW - layout.playheadX) / layout.beatPx - 2.0
                val rightBeat = beat + (size.width - layout.playheadX) / layout.beatPx + 2.0
                val r = min(layout.rowH * 0.85f, 11 * d)
                val shifted = ArrayList<PitchSample>()
                for (sample in samples) {
                    val sampleBeat = sample.beat - lineShift
                    if (sampleBeat < leftBeat) continue
                    if (sampleBeat > rightBeat) break
                    shifted += PitchSample(sampleBeat, sample.pitch)
                }
                val trail = trailPath(shifted, layout, beat, r, size.height)
                val totalReps = max(1, exercise.repeatCount)
                val repetition = if (totalReps > 1 && repeatLayout.count > 0)
                    (min(totalReps - 1, repeatLayout.index(beat)) + 1) to totalReps else null
                drawPlaybackScene(layout, beat, notes, texts, trail, pitchAt(beat), visuals, paints, d,
                    repetition, safeTop, safeBottom, safeTop - 10 * d, repeatLayout)
            }
            ReviewTopBar(exercise.localizedName, onClose,
                trailing = onCalibrationDone?.let { done ->
                    {
                        Text(L("Done"), style = TextStyles.headline, color = net.youcansing.learn2sing.ui.palette.accent,
                            modifier = Modifier
                                .explain(L("Saves the offset below as your microphone delay and closes the test."))
                                .clip(RoundedCornerShape(16.dp))
                                .background(barBacking())
                                .clickable { done(Math.round(delayMs).toDouble()) }
                                .padding(horizontal = 14.dp, vertical = 8.dp))
                    }
                })
        }
        if (onCalibrationDone != null) {
            Column(
                Modifier.fillMaxWidth().background(Color.Black).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(L("Line your singing up with the notes, then tap Done."), style = TextStyles.footnote,
                    color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
                fun nudge(ms: Double) {
                    calibrationMs = (delayMs + ms).coerceIn(0.0, 2000.0)
                }
                androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        NudgeButton(Icons.Filled.KeyboardDoubleArrowLeft, L("%d ms earlier", 50)) { nudge(50.0) }
                        NudgeButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, L("%d ms earlier", 1)) { nudge(1.0) }
                        Text(L("%d ms", Math.round(delayMs).toInt()), style = TextStyles.headline, color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(min = 76.dp)
                                .explain(L("How far your singing is being moved to line it up. The arrows shift it: the double ones in big steps, the single ones a millisecond at a time.")))
                        NudgeButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, L("%d ms later", 1)) { nudge(-1.0) }
                        NudgeButton(Icons.Filled.KeyboardDoubleArrowRight, L("%d ms later", 50)) { nudge(-50.0) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NudgeButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onStep: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.14f))) {
        RepeatingButton(onStep, true) {
            Icon(icon, label, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

/** The bar over the playback and review canvases: back, the title, an action — drawn in
 *  the system's colours over a translucent backing, as the iOS bar floats over the scene. */
@Composable
fun ReviewTopBar(title: String, onBack: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(WindowInsets.statusBars.asPaddingValues())
            .height(56.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(barBacking())
                .clickable(onClick = onBack)
                .explain(L("Goes back to where you came from, leaving the exercise as it is.")),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, L("Back"), tint = net.youcansing.learn2sing.ui.palette.label) }
        Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(title, style = TextStyles.headline.copy(fontWeight = FontWeight.SemiBold), color = net.youcansing.learn2sing.ui.palette.label,
                maxLines = 1, textAlign = TextAlign.Center,
                modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(barBacking()).padding(horizontal = 12.dp, vertical = 6.dp))
        }
        Box(Modifier.widthIn(min = 44.dp), contentAlignment = Alignment.Center) { trailing?.invoke() }
    }
}

/** The translucent material behind the bar's controls. */
@Composable
fun barBacking(): Color = net.youcansing.learn2sing.ui.palette.material.copy(alpha = 0.75f)
