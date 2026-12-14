package net.youcansing.learn2sing.screens.playback

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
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
import net.youcansing.learn2sing.ui.AppChrome
import net.youcansing.learn2sing.ui.PanAxes
import net.youcansing.learn2sing.ui.PanZoomCamera
import net.youcansing.learn2sing.ui.PanZoomLimits
import net.youcansing.learn2sing.ui.PanZoomPoint
import net.youcansing.learn2sing.ui.PanZoomShot
import net.youcansing.learn2sing.ui.RepeatingButton
import net.youcansing.learn2sing.ui.panZoomTouches
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.visuals.VisualSettings
import net.youcansing.learn2sing.visuals.playbackBeatWidth
import net.youcansing.learn2sing.visuals.playbackKeyboardWidth
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private class Content(val beats: ClosedFloatingPointRange<Double>, val lowPitch: Double, val highPitch: Double)

/**
 * The run just sung as a still picture: the whole exercise with the singer's pitch drawn
 * over it, dragged around and pinched to zoom (sideways, up and down, or both, by how the
 * fingers lie), with a timeline along the foot that a drag jumps along — moving up and
 * down as playback did there. With `onCalibrationDone` it is the sung delay test, with
 * arrows that slide the singing along until it lines up with the notes.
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
    ghosts: List<MIDINote> = emptyList(),
    /** The centres playback moved to, one a repetition, which the timeline follows. */
    repetitionCenters: DoubleArray = DoubleArray(0),
    onCalibrationDone: ((Double) -> Unit)? = null,
    onClose: () -> Unit,
) {
    val micDelayMs by doublePref(microphoneDelayKey, 0.0)
    val visuals = remember { VisualSettings.current }
    var calibrationMs by remember { mutableStateOf<Double?>(null) }
    val delayMs = calibrationMs ?: scoredDelayMs ?: micDelayMs
    val lineShift = micDelayBeats(delayMs + lookAheadMs, bpm)
    val showsTimeline = onCalibrationDone == null
    val camera = remember { PanZoomCamera() }
    val cameraTouched = remember { booleanArrayOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val d = density.density
    camera.density = d.toDouble()
    val paints = remember(d) { ScenePaints(d, visuals.textFont) }
    val safeTop = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() } + 64 * d
    // Under the tab bar's place, which the review has to itself, the system's bar.
    val safeBottom = if (onCalibrationDone == null && AppChrome.isTabBarHidden)
        with(density) { WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx() } else 0f
    val canvasSize = remember { FloatArray(2) }
    val contentCache = remember { arrayOfNulls<Pair<Double, Content>>(1) }
    val centerTrack = remember(samples) { arrayOfNulls<PlaybackCenterTrack>(1) }

    BackHandler(onBack = onClose)

    val keyboardWidth = if (visuals.showKeyboard) playbackKeyboardWidth * d else 0f
    fun playheadX(width: Float) = width / 3
    fun beatWidth(zoom: Double) = playbackBeatWidth * d * visuals.horizontalZoom * zoom
    fun rowHeight(height: Float, zoom: Double) = height / (hiPitch - loPitch + 1) * visuals.verticalZoom * zoom
    fun centerY(height: Float) = (height + safeTop - safeBottom) / 2
    fun rowsDown(pitch: Double) = hiPitch - pitch

    fun measureContent(): Content {
        contentCache[0]?.let { (shift, content) -> if (shift == lineShift) return content }
        var first = Double.POSITIVE_INFINITY
        var last = Double.NEGATIVE_INFINITY
        for (note in notes + ghosts) { first = min(first, note.beat); last = max(last, note.beat + note.length) }
        texts.forEach { first = min(first, it.centreBeat); last = max(last, it.centreBeat) }
        samples.firstOrNull { !it.pitch.isNaN() }?.let { first = min(first, it.beat - lineShift) }
        samples.lastOrNull { !it.pitch.isNaN() }?.let { last = max(last, it.beat - lineShift) }
        if (first > last) { first = 0.0; last = 0.0 }
        var low = Double.POSITIVE_INFINITY
        var high = Double.NEGATIVE_INFINITY
        for (note in notes + ghosts) { low = min(low, note.pitch.toDouble()); high = max(high, note.pitch.toDouble()) }
        texts.forEach { low = min(low, it.pitch.toDouble()); high = max(high, it.pitch.toDouble()) }
        samples.forEach { if (!it.pitch.isNaN()) { low = min(low, it.pitch); high = max(high, it.pitch) } }
        if (low > high) { low = (hiPitch + loPitch) / 2.0; high = low }
        return Content(first..last, low, high).also { contentCache[0] = lineShift to it }
    }

    fun focusPoint(width: Float, height: Float) = PanZoomPoint(playheadX(width).toDouble(), centerY(height).toDouble())
    /** The beat at the playhead and the pitch at the centre, in `shot`. */
    fun focus(shot: PanZoomShot, width: Float, height: Float): Pair<Double, Double> {
        val point = focusPoint(width, height)
        val content = shot.content(point.x, point.y)
        return content.x to hiPitch - content.y
    }
    fun shot(beat: Double, pitch: Double, zoomX: Double, zoomY: Double, width: Float, height: Float) =
        PanZoomShot.holding(PanZoomPoint(beat, rowsDown(pitch)), focusPoint(width, height), zoomX, zoomY)

    fun framedFocus(width: Float, content: Content): Pair<Double, Double> {
        val firstNote = (notes + ghosts).minOfOrNull { it.beat } ?: content.beats.start
        val lead = (playheadX(width) - keyboardWidth) / beatWidth(1.0)
        val playhead = min(max(firstNote + lead, content.beats.start), content.beats.endInclusive)
        PlaybackCenterTrack.center(playhead, samples, repeatLayout, repetitionCenters)?.let { return playhead to it }
        val pitches = notes.map { it.pitch }
        val center = if (pitches.isNotEmpty()) (pitches.min() + pitches.max()) / 2.0 else (content.lowPitch + content.highPitch) / 2
        return playhead to center
    }
    fun framedShot(width: Float, height: Float, content: Content): PanZoomShot {
        val (beat, pitch) = framedFocus(width, content)
        return shot(beat, pitch, beatWidth(1.0), rowHeight(height, 1.0), width, height)
    }
    fun displayedShot(shot: PanZoomShot, width: Float, height: Float, content: Content) =
        if (camera.isPlaced) shot else framedShot(width, height, content)

    fun limits(width: Float, height: Float, content: Content): PanZoomLimits {
        val focus = focusPoint(width, height)
        val playbackX = beatWidth(1.0)
        val playbackY = rowHeight(height, 1.0)
        return PanZoomLimits(
            PanZoomLimits.Dimension(min(6.0 * d, playbackX)..max(400.0 * d, playbackX),
                content.beats, focus.x),
            PanZoomLimits.Dimension(min(3.0 * d, playbackY)..max(90.0 * d, playbackY),
                rowsDown(content.highPitch)..rowsDown(content.lowPitch), focus.y),
        )
    }

    fun cameraFocus(): Pair<Double, Double>? {
        if (!camera.isPlaced || canvasSize[0] <= 0 || canvasSize[1] <= 0) return null
        return focus(camera.shot, canvasSize[0], canvasSize[1])
    }

    fun placeCamera(kept: Pair<Double, Double>? = null) {
        val width = canvasSize[0]
        val height = canvasSize[1]
        if (width <= 0 || height <= 0) return
        val content = measureContent()
        camera.update(width.toDouble(), height.toDouble(), limits(width, height, content))
        if (!cameraTouched[0]) {
            camera.jump(framedShot(width, height, content))
        } else if (kept != null) {
            camera.jump(shot(kept.first, kept.second, camera.shot.zoomX, camera.shot.zoomY, width, height))
        }
    }
    // The delay test slides the sung line, and the run's ends with it.
    LaunchedEffect(lineShift, safeBottom) { placeCamera(cameraFocus()) }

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

    fun timelineProgress(shot: PanZoomShot): Double {
        val width = canvasSize[0]
        val height = canvasSize[1]
        if (width <= 0 || height <= 0) return 0.0
        val content = measureContent()
        val beat = focus(displayedShot(shot, width, height, content), width, height).first
        return PlaybackTimeline.progress(beat, content.beats)
    }

    fun jump(fraction: Double) {
        val width = canvasSize[0]
        val height = canvasSize[1]
        if (width <= 0 || height <= 0) return
        val content = measureContent()
        val current = displayedShot(camera.shot, width, height, content)
        val beats = content.beats
        val beat = beats.start + min(max(fraction, 0.0), 1.0) * (beats.endInclusive - beats.start)
        val track = centerTrack[0] ?: PlaybackCenterTrack(samples, repeatLayout, repetitionCenters).also { centerTrack[0] = it }
        val pitch = track.center(beat) ?: focus(current, width, height).second
        cameraTouched[0] = true
        // Held over the run's beats and pitches by the camera's own limits.
        camera.jump(shot(beat, pitch, current.zoomX, current.zoomY, width, height))
    }

    fun scrub(x: Float) {
        val (start, end) = PlaybackTimeline.ends(canvasSize[0], keyboardWidth, d)
        if (end <= start) return
        isScrubbing = true
        jump(((x - start) / (end - start)).toDouble())
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged {
                        val kept = cameraFocus()
                        canvasSize[0] = it.width.toFloat()
                        canvasSize[1] = it.height.toFloat()
                        placeCamera(kept)
                    }
                    .explain(if (showsTimeline)
                        L("The whole exercise with the pitch you sang drawn over it. Drag to move around, pinch to zoom, or drag along the timeline at the bottom to jump to any point.")
                    else L("The whole exercise with the pitch you sang drawn over it. Drag to move around, pinch to zoom."))
                    // One finger moves the view anywhere on it: there's nothing to draw with here.
                    .panZoomTouches(camera, oneFingerAxes = { PanAxes.both },
                        onNavigationBegan = { cameraTouched[0] = true })
            ) {
                val content = measureContent()
                val shown = displayedShot(camera.shot, size.width, size.height, content)
                val (beat, pitch) = focus(shown, size.width, size.height)
                val layout = SceneLayout(size, keyboardWidth, shown.zoomY.toFloat(), shown.zoomX.toFloat(),
                    playheadX(size.width), pitch, centerY(size.height))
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
                val totalReps = max(1, repeatLayout.count)
                val repetition = if (totalReps > 1 && repeatLayout.count > 0)
                    (min(totalReps - 1, repeatLayout.index(beat)) + 1) to totalReps else null
                val timeline = if (showsTimeline)
                    PlaybackTimelineMark(PlaybackTimeline.progress(beat, content.beats), showsHandle = isScrubbing) else null
                drawPlaybackScene(layout, beat, notes, texts, trail, pitchAt(beat), visuals, paints, d,
                    repetition, safeTop, safeBottom, safeTop - 10 * d, repeatLayout, ghosts = ghosts, timeline = timeline)
            }
            // Beside the drawing rather than inside it, so a finger on the bar is the bar's
            // alone: neither the drawing's drag nor the hold that explains it gets it.
            if (showsTimeline) {
                TimelineStrip(
                    camera, progressOf = ::timelineProgress, onScrub = ::scrub, onEnd = { isScrubbing = false },
                    onJump = ::jump,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = with(density) { safeBottom.toDp() }),
                )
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
                        Text(L("%d ms", Math.round(delayMs).toInt()), style = TextStyles.headline.copy(fontFeatureSettings = "tnum"),
                            color = Color.White, textAlign = TextAlign.Center,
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

/** The strip along the timeline a drag jumps along, with its value for accessibility.
 *  Reads the camera itself, so a move redraws this rather than the whole screen. */
@Composable
private fun TimelineStrip(camera: PanZoomCamera, progressOf: (PanZoomShot) -> Double, onScrub: (Float) -> Unit,
                          onEnd: () -> Unit, onJump: (Double) -> Unit, modifier: Modifier) {
    val label = L("Timeline")
    val progress = progressOf(camera.shot)
    val percent = (progress * 100).roundToInt()
    Box(
        modifier
            .fillMaxWidth()
            .height(PlaybackTimeline.touchHeight.dp)
            .semantics {
                contentDescription = label
                stateDescription = "$percent%"
                progressBarRangeInfo = ProgressBarRangeInfo(progress.toFloat(), 0f..1f)
                setProgress { value -> onJump(value.toDouble()); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    onScrub(down.position.x)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (change.positionChanged()) onScrub(change.position.x)
                        change.consume()
                    }
                    onEnd()
                }
            }
    )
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
