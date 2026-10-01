package net.youcansing.learn2sing.screens.playback

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import net.youcansing.learn2sing.audio.AudioRouteManager
import net.youcansing.learn2sing.audio.ExercisePlayer
import net.youcansing.learn2sing.audio.PitchDetector
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.community.PublicIdentifier
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.boolPref
import net.youcansing.learn2sing.core.doublePref
import net.youcansing.learn2sing.core.intPref
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.AutoMicDelay
import net.youcansing.learn2sing.model.CategoryHint
import net.youcansing.learn2sing.model.Exercise
import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.MIDIText
import net.youcansing.learn2sing.model.PitchDetection
import net.youcansing.learn2sing.model.RepeatLayout
import net.youcansing.learn2sing.model.ScoreTargetWindow
import net.youcansing.learn2sing.model.VocalRange
import net.youcansing.learn2sing.model.hiPitch
import net.youcansing.learn2sing.model.loPitch
import net.youcansing.learn2sing.model.micDelayBeats
import net.youcansing.learn2sing.model.microphoneDelayKey
import net.youcansing.learn2sing.model.midiTextBeat
import net.youcansing.learn2sing.model.playbackLeadInBeats
import net.youcansing.learn2sing.model.timeline
import net.youcansing.learn2sing.progress.PracticeLog
import net.youcansing.learn2sing.progress.ScoreHistory
import net.youcansing.learn2sing.store.ExerciseStore
import net.youcansing.learn2sing.store.localizedName
import net.youcansing.learn2sing.ui.AppChrome
import net.youcansing.learn2sing.ui.LocalNav
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.visuals.VisualSettings
import net.youcansing.learn2sing.visuals.playbackBeatWidth
import net.youcansing.learn2sing.visuals.playbackKeyboardWidth
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Everything a run keeps between frames, outside Compose's state. */
private class RunState {
    var indicator = SingerIndicator()
    var trail = PitchTrail()
    val scorer = Scorer()
    val claps = ArrayList<Double>()
    val follower = VerticalFollower()
    var lastDrawnBeat: Double? = null
}

private const val warmupClaps = 4
private const val countedClaps = 16
private const val totalClaps = warmupClaps + countedClaps
private const val delayTestPitch = 53

/**
 * The note-scrolling playback screen and what follows it — the score, the review, and for
 * the delay tests their result. The notes play on the native synthesiser; the screen draws
 * the beat that synthesiser says is being heard, so picture and sound stay together.
 */
@Composable
fun PlaybackScreen(
    exercise: Exercise,
    mode: PlaybackMode = PlaybackMode.Normal,
    onDelayTestExit: (() -> Unit)? = null,
    scoreExitTitle: String = L("Exit"),
    onScoreExit: (() -> Unit)? = null,
    onScoreNext: (() -> Unit)? = null,
    onScoreDownload: (() -> Unit)? = null,
    communityID: UUID? = null,
    onTrialExit: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
) {
    val nav = LocalNav.current
    val dismiss: () -> Unit = onBack ?: { nav.pop() }
    val player = remember { ExercisePlayer() }
    val detector = remember { PitchDetector() }
    val run = remember { RunState() }
    var micDelayMs by doublePref(microphoneDelayKey, 0.0)
    val vocalRangeRaw by stringPref(VocalRange.storageKey, "")
    val bpm = if (mode == PlaybackMode.ClapDelayTest) 160.0 else exercise.bpm
    val leadIn = playbackLeadInBeats
    val playsExercise = mode != PlaybackMode.ClapDelayTest

    val loaded = remember(exercise.id) {
        if (!playsExercise) {
            val ns = ArrayList<MIDINote>()
            val ts = ArrayList<MIDIText>()
            val clap = L("*clap*")
            for (i in 0 until totalClaps) {
                ns += MIDINote(pitch = delayTestPitch, beat = i.toDouble(), length = 0.1)
                ts += MIDIText(text = clap, pitch = delayTestPitch + 3, beat = midiTextBeat(clap, i.toDouble()))
            }
            net.youcansing.learn2sing.model.ExerciseTimeline(ns, ts)
        } else {
            val pattern = if (mode == PlaybackMode.PitchDetectionTrial) ExerciseStore.bundledNotes(exercise.id) else ExerciseStore.notes(exercise.id)
            val labels = if (mode == PlaybackMode.PitchDetectionTrial) ExerciseStore.bundledTexts(exercise.id) else ExerciseStore.texts(exercise.id)
            exercise.timeline(pattern, labels, VocalRange.from(vocalRangeRaw))
        }
    }
    val notes = loaded.notes
    val texts = loaded.texts
    val repeatLayout = loaded.repeats

    var finalScore by remember { mutableStateOf<Int?>(null) }
    var isPersonalRecord by remember { mutableStateOf(false) }
    var isReviewing by remember { mutableStateOf(false) }
    var isCalibrating by remember { mutableStateOf(false) }
    var delayResultMs by remember { mutableStateOf<Double?>(null) }
    var runDelayMs by remember { mutableStateOf<Double?>(null) }
    var trialDetection by remember { mutableStateOf(PitchDetection.current) }
    var asksForPitchDetection by remember { mutableStateOf(false) }
    var showsPitchPrompt by remember { mutableStateOf(false) }
    var runGeneration by remember { mutableStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            player.release()
            detector.release()
            AudioRouteManager.deactivateSession()
        }
    }

    val runDuration = ((notes.maxOfOrNull { it.beat + it.length } ?: 0.0) + leadIn + 1.0) * (60.0 / bpm)

    fun teardownAudio() {
        player.stop()
        detector.stop()
        AudioRouteManager.deactivateSession()
    }

    fun recogniseDelay(played: Int): Int {
        runDelayMs = null
        if (!AutoMicDelay.isEnabled) return played
        val lookAhead = detector.lookAheadMs
        val recording = run.trail.recording
        val best = run.scorer.bestDelayMs(recording, notes, bpm, AutoMicDelay.floorMs + lookAhead,
            AutoMicDelay.maxDelayMs(notes, recording, bpm)) ?: return played
        val found = run.scorer.rescored(recording, notes, micDelayBeats(best, bpm), bpm)
        val delay = best - lookAhead
        val adopt = found >= played && (found > AutoMicDelay.minimumScore || !AutoMicDelay.isEstablished)
        val saves = adopt && delay >= 0
        if (saves) micDelayMs = delay
        if (adopt && !saves) runDelayMs = delay
        if ((if (saves) found else played) > AutoMicDelay.minimumScore) AutoMicDelay.markEstablished()
        return if (adopt) found else played
    }

    fun measuredDelayMs(): Double {
        val secPerBeat = 60.0 / bpm
        val offsets = run.claps.mapNotNull { clapBeat ->
            val tick = Math.rint(clapBeat)
            if (tick < warmupClaps || tick > totalClaps - 1) return@mapNotNull null
            val offset = clapBeat - tick
            if (abs(offset) > 0.5) null else offset * secPerBeat
        }
        if (offsets.isEmpty()) return 0.0
        return max(0.0, offsets.average() * 1000.0 + detector.lineLatencyMs)
    }

    fun runPlayedOut() {
        when (mode) {
            PlaybackMode.ClapDelayTest -> {
                for (time in detector.drainClaps()) {
                    player.beatForTime(time, bpm, leadIn)?.let { run.claps += it }
                }
                val ms = Math.round(measuredDelayMs()).toDouble()
                teardownAudio()
                micDelayMs = ms
                delayResultMs = ms
            }
            PlaybackMode.SungDelayTest -> {
                teardownAudio()
                isCalibrating = true
            }
            PlaybackMode.Normal -> {
                teardownAudio()
                val score = recogniseDelay(run.scorer.score(notes, bpm))
                ExerciseStore.markPlayed(exercise.id)
                PracticeLog.record(runDuration)
                CategoryHint.recordFinishedExercise()
                isPersonalRecord = ScoreHistory.isPersonalRecord(score, exercise.id)
                ScoreHistory.record(score, exercise.id)
                asksForPitchDetection = score > 0 && PitchDetectionPrompt.isDue
                CommunitySync.registerPlay(communityID ?: PublicIdentifier.exercise(exercise.id), score)
                finalScore = score
            }
            PlaybackMode.PitchDetectionTrial -> {
                run.trail = PitchTrail()
                run.lastDrawnBeat = null
                run.follower.reset()
                player.schedule(notes, bpm, leadIn, preview = true, repeatLayout = repeatLayout,
                    betweenReps = exercise.beatsBetweenReps) { runPlayedOut() }
            }
        }
    }
    val currentPlayedOut by rememberUpdatedState(::runPlayedOut)

    val showsRunCanvas = delayResultMs == null && (isCalibrating || finalScore == null || isReviewing)
    val visuals = remember(runGeneration) { VisualSettings.current }
    DisposableEffect(visuals.hideTabBar && showsRunCanvas) {
        val hide = visuals.hideTabBar && showsRunCanvas
        if (hide) AppChrome.hideTabBar()
        onDispose { if (hide) AppChrome.showTabBar() }
    }

    val result = delayResultMs
    val score = finalScore
    when {
        result != null -> DelayResultScreen(result) { onDelayTestExit?.invoke() ?: dismiss() }
        isCalibrating -> ExerciseReviewScreen(exercise, notes, texts, run.trail.recording, bpm, repeatLayout,
            detector.lookAheadMs, onCalibrationDone = { ms ->
                val delay = Math.round(ms).toDouble()
                micDelayMs = delay
                delayResultMs = delay
            }, onClose = dismiss)
        score != null && isReviewing -> ExerciseReviewScreen(exercise, notes, texts, run.trail.recording, bpm, repeatLayout,
            detector.lookAheadMs, scoredDelayMs = runDelayMs) { isReviewing = false }
        score != null -> {
            ScoreScreen(
                score = score,
                history = remember(score) { ScoreHistory.entries(exercise.id) },
                isPersonalRecord = isPersonalRecord,
                exitTitle = scoreExitTitle,
                onDownload = onScoreDownload,
                onNext = onScoreNext,
                onReview = { isReviewing = true },
                onPlayAgain = {
                    run.trail = PitchTrail()
                    run.indicator = SingerIndicator()
                    runGeneration += 1
                    finalScore = null
                },
                onExit = { onScoreExit?.invoke() ?: dismiss() },
            )
            LaunchedEffect(Unit) {
                if (!asksForPitchDetection) return@LaunchedEffect
                delay(800)
                asksForPitchDetection = false
                PitchDetectionPrompt.markShown()
                showsPitchPrompt = true
            }
        }
        else -> PlaybackRun(
            exercise = exercise,
            mode = mode,
            player = player,
            detector = detector,
            run = run,
            notes = notes,
            texts = texts,
            repeatLayout = repeatLayout,
            centers = loaded.centers,
            maxExtent = loaded.maxExtent,
            bpm = bpm,
            leadIn = leadIn,
            visuals = visuals,
            trialDetection = trialDetection,
            onTrialDetection = { trialDetection = it; detector.use(it) },
            onTrialExit = { onTrialExit?.invoke() ?: dismiss() },
            onBack = dismiss,
            onPlayedOut = { currentPlayedOut() },
        )
    }
    if (showsPitchPrompt) PitchDetectionPromptSheet { showsPitchPrompt = false }
}

@Composable
private fun PlaybackRun(
    exercise: Exercise,
    mode: PlaybackMode,
    player: ExercisePlayer,
    detector: PitchDetector,
    run: RunState,
    notes: List<MIDINote>,
    texts: List<MIDIText>,
    repeatLayout: RepeatLayout,
    centers: DoubleArray,
    maxExtent: Double,
    bpm: Double,
    leadIn: Double,
    visuals: VisualSettings,
    trialDetection: PitchDetection,
    onTrialDetection: (PitchDetection) -> Unit,
    onTrialExit: () -> Unit,
    onBack: () -> Unit,
    onPlayedOut: () -> Unit,
) {
    val playsExercise = mode != PlaybackMode.ClapDelayTest
    var isPaused by remember { mutableStateOf(false) }
    var pausedForNotice by remember { mutableStateOf(false) }
    var frame by remember { mutableLongStateOf(0L) }
    val micDelayMs by doublePref(microphoneDelayKey, 0.0)
    val targetPercent by intPref(ScoreTargetWindow.storageKey, ScoreTargetWindow.defaultPercent)
    val density = LocalDensity.current
    val d = density.density
    val paints = remember(d, visuals) { ScenePaints(d, visuals.textFont) }
    val statusTop = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() }
    val safeTop = statusTop + 56 * d
    val playheadTop = statusTop + 54 * d
    val safeBottom = if (AppChrome.isTabBarHidden)
        with(density) { WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx() } else 0f

    fun pause() {
        player.pauseForBackground()
        detector.stop()
        isPaused = true
    }

    fun resume() {
        AudioRouteManager.configureSession()
        player.resumeFromBackground()
        detector.start()
        isPaused = false
    }

    LaunchedEffect(Unit) {
        run.lastDrawnBeat = null
        AudioRouteManager.configureSession()
        run.follower.reset()
        player.begin()
        if (playsExercise) {
            player.setClickMode(false)
            player.prepareSelectedInstrument()
        } else {
            player.loadClick()
            player.setClickMode(true)
        }
        run.scorer.reset()
        run.claps.clear()
        detector.detectClaps = mode == PlaybackMode.ClapDelayTest
        player.schedule(notes, bpm, leadIn, preview = playsExercise, repeatLayout = repeatLayout,
            betweenReps = exercise.beatsBetweenReps) { onPlayedOut() }
        if (mode == PlaybackMode.PitchDetectionTrial) detector.use(trialDetection)
        detector.start()
    }

    // Redraw every frame the display shows, as a TimelineView(.animation) does.
    LaunchedEffect(isPaused) {
        if (isPaused) return@LaunchedEffect
        while (true) withFrameNanos { frame = it }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    player.pauseForBackground()
                    detector.stop()
                }
                Lifecycle.Event.ON_START -> if (!isPaused) {
                    AudioRouteManager.configureSession()
                    player.resumeFromBackground()
                    detector.start()
                }
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        val interruption = { if (!isPaused) pause() }
        AudioRouteManager.interruptionListeners += interruption
        onDispose {
            lifecycle.removeObserver(observer)
            AudioRouteManager.interruptionListeners -= interruption
        }
    }

    MicrophoneNotice(
        isDenied = detector.isMicrophoneDenied,
        onShow = {
            if (playsExercise && !isPaused) {
                pause()
                pausedForNotice = true
            }
        },
        onDismiss = {
            if (pausedForNotice) {
                pausedForNotice = false
                if (isPaused) resume()
            }
        },
    )

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(Modifier.fillMaxSize()) {
                frame
                val beat = player.currentBeat(bpm, leadIn) ?: run.lastDrawnBeat ?: -leadIn
                val singerPitch = run.indicator.step(detector.currentPitch, System.nanoTime() / 1e9)
                run.lastDrawnBeat = beat

                val baseRowH = size.height / (hiPitch - loPitch + 1)
                var rowH = (baseRowH * visuals.verticalZoom).toFloat()
                val beatPx = (playbackBeatWidth * d * visuals.horizontalZoom).toFloat()
                val pianoW = if (visuals.showKeyboard) playbackKeyboardWidth * d else 0f
                val playheadX = size.width / 3
                var centerPitch = (hiPitch + loPitch) / 2.0
                var centerY = size.height / 2
                if (visuals.followNotesVertically && repeatLayout.count > 0 && centers.isNotEmpty()) {
                    val idx = min(centers.size - 1, repeatLayout.index(beat))
                    centerPitch = run.follower.step(centers[idx], 0.08)
                    centerY = (size.height + safeTop - safeBottom) / 2
                    val usableHalf = (size.height - safeTop - safeBottom) / 2
                    if (maxExtent > 0) rowH = min(rowH, (usableHalf / (maxExtent + 1)).toFloat())
                }
                val layout = SceneLayout(size, pianoW, rowH, beatPx, playheadX, centerPitch, centerY)

                run.trail.record(beat, singerPitch)
                run.trail.prune(beat - ((playheadX - pianoW) / beatPx))
                val r = min(rowH * 0.85f, 11 * d)
                val trail = trailPath(run.trail.samples, layout, beat, r, size.height)

                val targetHalf = (baseRowH - 2 * d) / 2 * ScoreTargetWindow.fraction(targetPercent).toFloat()
                val tolerance = ((targetHalf + 1.25 * d) / baseRowH).toDouble()
                val noteShift = micDelayBeats(micDelayMs + detector.lookAheadMs, bpm)
                if (mode == PlaybackMode.Normal) run.scorer.update(beat, notes, singerPitch, tolerance, noteShift)

                val totalReps = max(1, exercise.repeatCount)
                val repetition = if (playsExercise && totalReps > 1 && repeatLayout.count > 0)
                    (min(totalReps - 1, repeatLayout.index(beat)) + 1) to totalReps else null

                drawPlaybackScene(layout, beat, notes, texts, trail, singerPitch, visuals, paints, d,
                    repetition, safeTop, safeBottom, playheadTop, repeatLayout)
            }
            ReviewTopBar(exercise.localizedName, onBack, trailing = if (playsExercise) ({
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(barBacking())
                        .clickable { if (isPaused) resume() else pause() }
                        .explain(L("Pauses the exercise. Tap again to carry on from where you stopped.")),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        if (isPaused) L("Resume") else L("Pause"), tint = net.youcansing.learn2sing.ui.palette.accent)
                }
            }) else null)
        }
        if (mode == PlaybackMode.PitchDetectionTrial) {
            PitchDetectionTrialPanel(trialDetection, onTrialDetection, onTrialExit)
        }
    }
    BackHandler(onBack = onBack)
}
