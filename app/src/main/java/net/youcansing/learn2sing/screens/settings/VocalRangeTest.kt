package net.youcansing.learn2sing.screens.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowCircleDown
import androidx.compose.material.icons.filled.ArrowCircleUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import net.youcansing.learn2sing.audio.AudioRouteManager
import net.youcansing.learn2sing.audio.PitchDetector
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.VocalRange
import net.youcansing.learn2sing.model.hiPitch
import net.youcansing.learn2sing.model.loPitch
import net.youcansing.learn2sing.model.pitchName
import net.youcansing.learn2sing.screens.playback.MicrophoneNotice
import net.youcansing.learn2sing.ui.PrimaryButton
import net.youcansing.learn2sing.ui.Screen
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import kotlin.math.min

/** The step the test is at; each is a screen with a title of its own, which the
 *  tutorial's statistics tell apart. */
enum class RangePhase { LowIntro, LowRecording, HighIntro, HighRecording, Result }

/** Sing your lowest and highest notes, each held for two seconds, to set a custom range. */
@Composable
fun VocalRangeTestScreen(onFinish: () -> Unit) {
    Screen(title = L("Vocal Range Test"), background = palette.background) { padding ->
        VocalRangeTestContent(onFinish, Modifier.padding(top = padding.calculateTopPadding()))
    }
}

@Composable
fun VocalRangeTestContent(onFinish: () -> Unit, modifier: Modifier = Modifier, onPhaseChange: (RangePhase) -> Unit = {}) {
    val detector = remember { PitchDetector() }
    var phase by remember { mutableStateOf(RangePhase.LowIntro) }
    val reportPhase by androidx.compose.runtime.rememberUpdatedState(onPhaseChange)
    LaunchedEffect(phase) { reportPhase(phase) }
    var voicedTime by remember { mutableDoubleStateOf(0.0) }
    var displayPitch by remember { mutableStateOf<Double?>(null) }
    var low by remember { mutableStateOf<Double?>(null) }
    var high by remember { mutableStateOf<Double?>(null) }
    var listening by remember { mutableStateOf(false) }
    val samples = remember { ArrayList<Double>() }
    val holdDuration = 2.0
    val pollInterval = 0.05

    fun teardown() {
        if (!listening) return
        listening = false
        detector.stop()
        AudioRouteManager.deactivateSession()
    }

    fun startListening() {
        if (listening) return
        listening = true
        AudioRouteManager.configureSession()
        detector.start()
    }

    fun begin(next: RangePhase) {
        samples.clear()
        voicedTime = 0.0
        displayPitch = null
        phase = next
    }

    LaunchedEffect(phase) {
        if (phase != RangePhase.LowRecording && phase != RangePhase.HighRecording) return@LaunchedEffect
        while (true) {
            delay((pollInterval * 1000).toLong())
            val pitch = detector.currentPitch
            displayPitch = pitch
            if (pitch == null || pitch !in 28.0..95.0) continue
            samples += pitch
            voicedTime += pollInterval
            if (voicedTime < holdDuration) continue
            val sorted = samples.sorted()
            val mid = sorted.size / 2
            val note = if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2 else sorted[mid]
            if (phase == RangePhase.LowRecording) {
                low = note
                begin(RangePhase.HighIntro)
            } else {
                high = note
                val l = low
                val h = high
                if (l != null && h != null && l > h) { low = h; high = l }
                begin(RangePhase.Result)
            }
            break
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (!listening) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_START -> { AudioRouteManager.configureSession(); detector.start() }
                Lifecycle.Event.ON_STOP -> detector.stop()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            teardown()
            detector.release()
        }
    }
    MicrophoneNotice(detector.isMicrophoneDenied)

    run {
        Column(modifier.fillMaxSize().navigationBarsPadding().padding(16.dp)) {
            when (phase) {
                RangePhase.LowIntro -> Intro(L("Lowest Note"),
                    L("When you're ready, sing the lowest note you can and hold it steadily for 2 seconds."), Icons.Filled.ArrowCircleDown) {
                    startListening(); begin(RangePhase.LowRecording)
                }
                RangePhase.HighIntro -> Intro(L("Highest Note"),
                    L("Now sing the highest note you can and hold it steadily for 2 seconds."), Icons.Filled.ArrowCircleUp) {
                    startListening(); begin(RangePhase.HighRecording)
                }
                RangePhase.LowRecording, RangePhase.HighRecording -> Recording(
                    if (phase == RangePhase.LowRecording) L("Sing your lowest note") else L("Sing your highest note"),
                    (voicedTime / holdDuration).toFloat(), displayPitch)
                RangePhase.Result -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    Spacer(Modifier.weight(1f))
                    Text(L("Your Vocal Range"), style = TextStyles.title2.copy(fontWeight = FontWeight.SemiBold), color = palette.secondaryLabel)
                    val l = low
                    val h = high
                    Text(if (l != null && h != null) "${pitchName(Math.round(l).toInt())} – ${pitchName(Math.round(h).toInt())}" else "—",
                        style = TextStyle(fontSize = 56.sp, fontWeight = FontWeight.Bold), color = palette.accent, textAlign = TextAlign.Center,
                        modifier = Modifier.explain(L("The lowest and the highest note you managed. Exercises are moved up or down to fit between them.")))
                    Spacer(Modifier.weight(1f))
                    PrimaryButton(L("Save"), {
                        if (l != null && h != null) {
                            Defaults.set(VocalRange.customLowKey, Math.round(l).toInt().coerceIn(loPitch, hiPitch))
                            Defaults.set(VocalRange.customHighKey, Math.round(h).toInt().coerceIn(loPitch, hiPitch))
                            Defaults.set(VocalRange.storageKey, VocalRange.Custom.raw)
                        }
                        teardown()
                        onFinish()
                    }, Modifier.fillMaxWidth(), help = L("Keeps this range as your own, under “Custom” in the Voice settings."))
                    TextButton(onClick = {
                        low = null
                        high = null
                        begin(RangePhase.LowIntro)
                    }, modifier = Modifier.explain(L("Throws this result away and runs the test again from the start."))) {
                        Text(L("Try Again"), color = palette.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun Intro(title: String, instruction: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onStart: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        // Centred in what the Start button leaves, and scrollable where that isn't enough room.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                Icon(icon, null, tint = palette.accent, modifier = Modifier.size(52.dp))
                Text(title, style = TextStyles.largeTitle, color = palette.label, textAlign = TextAlign.Center)
                Text(instruction, style = TextStyles.body, color = palette.secondaryLabel, textAlign = TextAlign.Center)
            }
        }
        PrimaryButton(L("Start"), onStart, Modifier.fillMaxWidth(),
            help = L("Starts listening. Sing the note asked for and hold it until the ring has gone all the way round."))
    }
}

@Composable
private fun Recording(prompt: String, progress: Float, pitch: Double?) {
    val animated by animateFloatAsState(min(1f, progress), tween(50), label = "ring")
    val accent = palette.accent
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(32.dp)) {
        Spacer(Modifier.weight(1f))
        Text(prompt, style = TextStyles.title2.copy(fontWeight = FontWeight.SemiBold), color = palette.label, textAlign = TextAlign.Center)
        Box(Modifier.size(220.dp).explain(L("The note the app hears you singing. The ring fills as you hold it, and moves on once it is full.")),
            contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 12.dp.toPx()
                val inset = stroke / 2
                drawArc(Color.Gray.copy(alpha = 0.25f), 0f, 360f, false, Offset(inset, inset), Size(size.width - stroke, size.height - stroke), style = Stroke(stroke))
                drawArc(accent, -90f, 360f * animated, false, Offset(inset, inset), Size(size.width - stroke, size.height - stroke),
                    style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(pitch?.let { pitchName(Math.round(it).toInt()) } ?: "—", style = TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Bold), color = palette.label)
                Text(if (pitch == null) L("Listening…") else L("Hold it"), style = TextStyles.subheadline, color = palette.secondaryLabel)
            }
        }
        Spacer(Modifier.weight(1f))
        Text(L("Keep singing until the ring fills."), style = TextStyles.footnote, color = palette.secondaryLabel)
    }
}
