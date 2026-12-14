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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.key
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import net.youcansing.learn2sing.audio.ScoreSoundPlayer
import net.youcansing.learn2sing.progress.countsAsPractice
import net.youcansing.learn2sing.screens.HeadphonesNotice
import net.youcansing.learn2sing.screens.HeadphonesNoticeDialog
import net.youcansing.learn2sing.audio.AudioRouteManager
import net.youcansing.learn2sing.audio.ExercisePlayer
import net.youcansing.learn2sing.audio.ExerciseSpeaker
import net.youcansing.learn2sing.audio.PitchDetector
import net.youcansing.learn2sing.community.CommunitySync
import net.youcansing.learn2sing.community.PublicIdentifier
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
    /** How much of the run has been played, for the practice time (see `PracticeSession`). */
    val runTime = net.youcansing.learn2sing.progress.RunTime()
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
    onScoreDownload: ((String) -> Unit)? = null,
    communityID: UUID? = null,
    /** Where the run was started from, kept with its score. */
    source: net.youcansing.learn2sing.progress.RunSource? = null,
    /** Called once a run has played through to the end. */
    onRunFinished: (() -> Unit)? = null,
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
            val ghosts = if (mode == PlaybackMode.PitchDetectionTrial) emptyList() else ExerciseStore.ghosts(exercise.id)
            exercise.timeline(pattern, labels, ghosts, VocalRange.from(vocalRangeRaw))
        }
    }
    val notes = loaded.notes
    val texts = loaded.texts
    val repeatLayout = loaded.repeats

    var finalScore by remember { mutableStateOf<Int?>(null) }
    /** The good news the score brings, worked out before the run joins the history. */
    var goodNews by remember { mutableStateOf<GoodNews?>(null) }
    /** Set once the score screen has started revealing this run's score, so it reveals
     *  it only the first time it comes up. Cleared by every run that finishes. */
    var hasRevealedScore by remember { mutableStateOf(false) }
    /** Counts the runs finished here, which gives each one's score screen its own identity. */
    var finishedRuns by remember { mutableStateOf(0) }
    /** What the score screen shows below its chart, once worked out; never saved. */
    var runStatistics by remember { mutableStateOf<RunStatistics?>(null) }
    var showsHeadphonesNotice by remember { mutableStateOf(false) }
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

    // Exactly the span the player schedules, a ghost note left ringing included.
    val runDuration = net.youcansing.learn2sing.model.scheduledRunDuration(notes, loaded.ghosts, bpm)

    fun teardownAudio() {
        player.stop()
        detector.stop()
        AudioRouteManager.deactivateSession()
    }

    /** Works the microphone delay out from the run that has just played and adopts it,
     *  returning the score at the delay adopted. The delay joins the history of the
     *  `devices` the run was heard and sung through, and the setting becomes what that
     *  history settles on. */
    fun recogniseDelay(played: Int, devices: String): Int {
        runDelayMs = null
        if (!AutoMicDelay.isEnabled) return played
        val lookAhead = detector.lookAheadMs
        val recording = run.trail.recording
        val best = run.scorer.bestDelayMs(recording, notes, bpm, AutoMicDelay.floorMs + lookAhead,
            AutoMicDelay.maxDelayMs(notes, recording, bpm)) ?: return played
        val found = run.scorer.rescored(recording, notes, micDelayBeats(best, bpm), bpm)
        val delay = best - lookAhead
        val adopt = found >= played && (found > AutoMicDelay.minimumScore || !AutoMicDelay.isEstablished)
        val records = adopt && delay >= 0
        if (adopt) runDelayMs = delay
        if (records) {
            val settled = AutoMicDelay.record(delay, devices)
            if (settled != micDelayMs) micDelayMs = settled
        }
        // Established is about the delays the setting is made of, so an early delay,
        // which never joins them, is judged on what the setting scored.
        if ((if (records) found else played) > AutoMicDelay.minimumScore) AutoMicDelay.markEstablished()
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
                // The devices the run was heard and sung through, read while the
                // session is still the run's own.
                val devices = AudioRouteManager.devicePairKey()
                teardownAudio()
                val score = recogniseDelay(run.scorer.score(notes, bpm), devices)
                ExerciseStore.markPlayed(exercise.id)
                onRunFinished?.invoke()
                net.youcansing.learn2sing.progress.PracticeSession.runFinished(run.runTime, runDuration)
                CategoryHint.recordFinishedExercise()
                // Asked before saving: once this run is in the history, it ties with
                // itself and nothing is ever a record.
                goodNews = GoodNews.earned(score, ScoreHistory.entries(exercise.id).map { it.score })
                ScoreHistory.record(score, exercise.id, source)
                net.youcansing.learn2sing.screens.ReviewPrompt.runScored(score, goodNews == GoodNews.PersonalRecord)
                asksForPitchDetection = score > 0 && PitchDetectionPrompt.isDue
                // A bundled exercise the singer has edited counts under an id of its own,
                // so its scores stay out of the rating everyone else's copy shares.
                CommunitySync.registerPlay(communityID ?: ExerciseStore.ratingID(exercise.id), score)
                // Whatever an earlier run left is not this one's.
                runStatistics = null
                hasRevealedScore = false
                finishedRuns += 1
                finalScore = score
            }
            PlaybackMode.PitchDetectionTrial -> {
                run.trail = PitchTrail()
                run.lastDrawnBeat = null
                run.follower.reset()
                player.schedule(notes, bpm, leadIn, preview = true, repeatLayout = repeatLayout,
                    betweenReps = exercise.beatsBetweenReps, ghosts = loaded.ghosts) { runPlayedOut() }
            }
        }
    }
    val currentPlayedOut by rememberUpdatedState(::runPlayedOut)

    /** The score screen's Play Again: drops the last run's line and starts a new one. */
    fun playAgain() {
        // Before the run sets the audio up for itself.
        ScoreSoundPlayer.stop()
        run.trail = PitchTrail()
        run.indicator = SingerIndicator()
        runStatistics = null
        runGeneration += 1
        finalScore = null
    }

    // Counts the run towards the practice time as it is played; the rating pop-up
    // holds off until the singer has left the exercise.
    DisposableEffect(runGeneration) {
        if (mode == PlaybackMode.Normal) run.runTime.begin {
            val beat = player.currentBeat(bpm, leadIn) ?: run.lastDrawnBeat ?: -leadIn
            min(max(0.0, (beat + leadIn) * 60 / bpm), runDuration)
        }
        net.youcansing.learn2sing.progress.PracticeSession.runAppeared(run.runTime)
        onDispose { net.youcansing.learn2sing.progress.PracticeSession.runDisappeared(run.runTime) }
    }
    // The run on screen as the question about an exercise left half way hears of it,
    // when leaving now would be walking out of it: a normal run of a bundled exercise
    // past its count-in and not played out yet. Read as the screen goes.
    fun walkedOutRun(): net.youcansing.learn2sing.screens.CancelledRun? {
        if (mode != PlaybackMode.Normal || finalScore != null || communityID != null || !ExerciseStore.isBundled(exercise.id)) return null
        val beat = run.lastDrawnBeat ?: return null
        if (beat < 0) return null
        return net.youcansing.learn2sing.screens.CancelledRun(
            exerciseID = exercise.id,
            name = exercise.name,
            shownName = exercise.localizedName,
            isEdited = ExerciseStore.isBundledEdited(exercise.id),
            stoppedAt = min((beat + leadIn) * 60 / bpm, runDuration),
            length = runDuration,
        )
    }
    // Run, score and review are all one screen to these: only leaving the exercise
    // lets an owed rating pop-up or the question about a run walked out of go up.
    DisposableEffect(Unit) {
        net.youcansing.learn2sing.screens.ReviewPrompt.exerciseScreenAppeared()
        net.youcansing.learn2sing.screens.CancellationFeedback.exerciseScreenAppeared()
        onDispose {
            net.youcansing.learn2sing.screens.ReviewPrompt.exerciseScreenDisappeared()
            net.youcansing.learn2sing.screens.CancellationFeedback.exerciseScreenDisappeared(walkedOutRun())
        }
    }

    val showsRunCanvas = delayResultMs == null && (isCalibrating || finalScore == null || isReviewing)
    val visuals = remember(runGeneration) { VisualSettings.current }
    // Hidden for as long as the exercise is drawn across the whole screen.
    DisposableEffect(showsRunCanvas) {
        val hide = showsRunCanvas
        if (hide) AppChrome.hideTabBar()
        onDispose { if (hide) AppChrome.showTabBar() }
    }

    val result = delayResultMs
    val score = finalScore
    when {
        result != null -> DelayResultScreen(result) { onDelayTestExit?.invoke() ?: dismiss() }
        isCalibrating -> ExerciseReviewScreen(exercise, notes, texts, run.trail.recording, bpm, repeatLayout,
            detector.lookAheadMs, ghosts = loaded.ghosts, onCalibrationDone = { ms ->
                val delay = Math.round(ms).toDouble()
                micDelayMs = delay
                delayResultMs = delay
            }, onClose = dismiss)
        score != null && isReviewing -> Box(countsAsPractice(finishedRuns)) {
            ExerciseReviewScreen(exercise, notes, texts, run.trail.recording, bpm, repeatLayout,
                detector.lookAheadMs, scoredDelayMs = runDelayMs, ghosts = loaded.ghosts,
                repetitionCenters = loaded.centers) { isReviewing = false }
        }
        score != null -> key(finishedRuns) {
            // Read as the screen comes up, for the question below to wait on.
            val reveals = remember { !hasRevealedScore }
            ScoreScreen(
                score = score,
                history = remember(score) { ScoreHistory.entries(exercise.id) },
                news = goodNews,
                statistics = runStatistics,
                exitTitle = scoreExitTitle,
                onDownload = onScoreDownload,
                onNext = onScoreNext,
                celebrates = !hasRevealedScore,
                onRevealStarted = { hasRevealedScore = true },
                onReview = { isReviewing = true },
                onPlayAgain = {
                    // Held back by the advice to sing with headphones the one time it
                    // is due, as the intro screen's Start is.
                    if (HeadphonesNotice.isDue) showsHeadphonesNotice = true else playAgain()
                },
                onExit = { onScoreExit?.invoke() ?: dismiss() },
                modifier = countsAsPractice(finishedRuns),
            )
            if (showsHeadphonesNotice) HeadphonesNoticeDialog {
                showsHeadphonesNotice = false
                playAgain()
            }
            // The pitch detection question, a moment after the score has been counted up
            // and celebrated, and only while this screen is still up.
            LaunchedEffect(Unit) {
                if (!asksForPitchDetection) return@LaunchedEffect
                delay(((if (reveals) ScoreReveal.length(score) else 0.0) + 0.8).times(1000).toLong())
                if (!asksForPitchDetection || showsHeadphonesNotice) return@LaunchedEffect
                asksForPitchDetection = false
                PitchDetectionPrompt.markShown()
                showsPitchPrompt = true
            }
            // Worked out off the main thread once the screen is up, the way the run was
            // scored: the line moved back by the same delay and look-ahead.
            LaunchedEffect(Unit) {
                if (mode != PlaybackMode.Normal || runStatistics != null) return@LaunchedEffect
                val shift = micDelayBeats((runDelayMs ?: micDelayMs) + detector.lookAheadMs, bpm)
                val samples = run.trail.recording.toList()
                runStatistics = withContext(Dispatchers.Default) { RunStatistics.measure(samples, notes, bpm, shift) }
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
            ghosts = loaded.ghosts,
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
    ghosts: List<MIDINote>,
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
    val timelineSpan = remember(notes, ghosts) { PlaybackTimeline.span(notes, ghosts) }
    var isPaused by remember { mutableStateOf(false) }
    var pausedForNotice by remember { mutableStateOf(false) }
    var frame by remember { mutableLongStateOf(0L) }
    var micDelayMs by doublePref(microphoneDelayKey, 0.0)
    var pausedForOrientation by remember { mutableStateOf(false) }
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
        // The device the exercise is heard through, for the profile's statistics:
        // noted again on a resume, after which the singer may be on other devices.
        if (mode == PlaybackMode.Normal) ExerciseSpeaker.recordCurrent()
        player.resumeFromBackground()
        detector.start()
        isPaused = false
    }

    LaunchedEffect(Unit) {
        // Never under the system's question about the microphone: every way in asks
        // before opening this screen, so this only catches one that doesn't, and starts
        // nothing until the question is answered.
        if (net.youcansing.learn2sing.core.MicrophonePermission.needsAsking) {
            kotlinx.coroutines.suspendCancellableCoroutine { waiting ->
                net.youcansing.learn2sing.core.MicrophonePermission.askIfNeeded {
                    if (waiting.isActive) waiting.resumeWith(Result.success(Unit))
                }
            }
        }
        run.lastDrawnBeat = null
        AudioRouteManager.configureSession()
        // While the delay is recognised, the setting is what the recent runs on these
        // devices settled on, so a run on the speaker starts from the speaker's delay
        // rather than from whatever the earphones last left.
        if ((mode == PlaybackMode.Normal || mode == PlaybackMode.PitchDetectionTrial) && AutoMicDelay.isEnabled) {
            AutoMicDelay.settledDelay(AudioRouteManager.devicePairKey())?.let { if (it != micDelayMs) micDelayMs = it }
        }
        // The device the exercise is heard through; the delay tests and Try It Out are
        // measurements, not exercises.
        if (mode == PlaybackMode.Normal) ExerciseSpeaker.recordCurrent()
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
            betweenReps = exercise.beatsBetweenReps, ghosts = ghosts) { onPlayedOut() }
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

    // Held still while the question the first turn into landscape asks is up, as for
    // the microphone notice: the clap test, with no pause to borrow, plays on.
    val orientationQuestionUp = net.youcansing.learn2sing.screens.OrientationNotice.isPresented
    LaunchedEffect(orientationQuestionUp) {
        if (orientationQuestionUp) {
            if (playsExercise && !isPaused) {
                pause()
                pausedForOrientation = true
            }
        } else if (pausedForOrientation) {
            pausedForOrientation = false
            if (isPaused) resume()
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
                if (repeatLayout.count > 0 && centers.isNotEmpty()) {
                    val idx = min(centers.size - 1, repeatLayout.index(beat))
                    centerPitch = run.follower.step(centers[idx], VerticalFollower.playbackFactor)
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
                val tolerance = (targetHalf + 1.25 * d) / baseRowH
                val noteShift = micDelayBeats(micDelayMs + detector.lookAheadMs, bpm)
                if (mode == PlaybackMode.Normal) run.scorer.update(beat, notes, singerPitch, tolerance, noteShift)

                val totalReps = max(1, repeatLayout.count)
                val repetition = if (playsExercise && totalReps > 1 && repeatLayout.count > 0)
                    (min(totalReps - 1, repeatLayout.index(beat)) + 1) to totalReps else null

                val timeline = if (visuals.showTimeline) PlaybackTimelineMark(PlaybackTimeline.progress(beat, timelineSpan)) else null
                drawPlaybackScene(layout, beat, notes, texts, trail, singerPitch, visuals, paints, d,
                    repetition, safeTop, safeBottom, playheadTop, repeatLayout, ghosts = ghosts, timeline = timeline)
            }
            if (visuals.showTimeline) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .padding(bottom = with(density) { safeBottom.toDp() })
                    .height(PlaybackTimeline.touchHeight.dp)
                    .explain(L("Shows how far through the exercise you are. You can turn it off in Settings under Visuals.")))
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
