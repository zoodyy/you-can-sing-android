package net.youcansing.learn2sing.screens.playback

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.ArrowCircleDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.boolPref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.progress.ScoreEntry
import net.youcansing.learn2sing.ui.ChoiceDialog
import net.youcansing.learn2sing.ui.ScoreHistoryChart
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.difficultyTint
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.ui.scoreChartSurface

/** The score at the end of a run: the percentage, a personal record, the history chart,
 *  and the way on. A flick right across it exits, as the Exit button does. */
@Composable
fun ScoreScreen(
    score: Int,
    history: List<ScoreEntry>,
    isPersonalRecord: Boolean,
    exitTitle: String,
    onDownload: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onReview: () -> Unit,
    onPlayAgain: () -> Unit,
    onExit: () -> Unit,
) {
    val dark = palette.isDark
    fun ramp(percent: Int) = difficultyTint(1 - percent / 100.0, dark)
    val tint = ramp(score)
    val compact = LocalConfiguration.current.screenHeightDp < 500
    var isDownloaded by rememberSaveable { mutableStateOf(false) }
    var chartBounds by remember { mutableStateOf(Rect.Zero) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val swipe = with(LocalDensity.current) { 60.dp.toPx() }
    BackHandler(onBack = onExit)

    val scoreLabel: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.explain(L("How much of the run you sang on pitch. Red is low, green is high."))) {
            Text(L("Score"), style = TextStyles.title2.copy(fontWeight = FontWeight.SemiBold), color = palette.secondaryLabel)
            Text("$score%", style = TextStyle(fontSize = 80.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.SansSerif),
                color = tint)
        }
    }
    val recordLabel: @Composable () -> Unit = {
        if (isPersonalRecord) Text(L("Personal Record!"), style = TextStyles.title3.copy(fontWeight = FontWeight.Bold), color = ramp(100),
            modifier = Modifier.explain(L("Your highest score on this exercise so far. This run beat your previous best.")))
    }
    val chart: @Composable (Modifier) -> Unit = { modifier ->
        ScoreHistoryChart(history, tint, modifier.onGloballyPositioned { chartBounds = it.boundsInRoot() })
    }
    val buttonHeight = 52.dp

    Column(
        Modifier
            .fillMaxSize()
            .background(scoreChartSurface())
            .pointerInput(chartBounds, rtl) {
                var start: androidx.compose.ui.geometry.Offset? = null
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { start = it; total = 0f },
                    onDragEnd = {
                        val s = start
                        val back = if (rtl) -total else total
                        if (s != null && !chartBounds.contains(s) && back >= swipe) onExit()
                    },
                ) { _, amount -> total += amount }
            }
            .systemBarsPadding()
            .padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (compact) {
            Row(Modifier.weight(1f).padding(horizontal = 24.dp).padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    scoreLabel()
                    recordLabel()
                }
                chart(Modifier.weight(1f).fillMaxSize())
            }
        } else {
            Spacer(Modifier.weight(0.15f))
            scoreLabel()
            recordLabel()
            chart(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp).padding(top = 16.dp))
            Spacer(Modifier.weight(0.05f))
            WideButton(L("Review"), Icons.Filled.GraphicEq, filled = false,
                help = L("Opens the run you just sang as a still picture: your pitch drawn over the notes, so you can see where it went."),
                modifier = Modifier.padding(horizontal = 40.dp), onClick = onReview)
        }
        if (onDownload != null) {
            WideButton(if (isDownloaded) L("Added to Exercises") else L("Download"),
                if (isDownloaded) Icons.Filled.Check else Icons.Outlined.ArrowCircleDown, filled = false,
                enabled = !isDownloaded,
                help = L("Copies this exercise into your own library, where you can change it and keep your scores for it."),
                modifier = Modifier.padding(horizontal = 40.dp)) {
                onDownload()
                isDownloaded = true
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 40.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SquareButton(Icons.Filled.Replay, L("Play Again"), L("Sings this exercise again from the beginning."), buttonHeight, onPlayAgain)
            if (compact) {
                SquareButton(Icons.Filled.GraphicEq, L("Review"),
                    L("Opens the run you just sang as a still picture: your pitch drawn over the notes, so you can see where it went."),
                    buttonHeight, onReview)
            }
            if (onNext != null) {
                ActionButton(L("Next"), L("Opens the exercise listed after this one."), buttonHeight, Modifier.weight(1f), onNext)
            }
            ActionButton(exitTitle, L("Finishes with this exercise. Flicking right across the screen does the same."),
                buttonHeight, Modifier.weight(1f), onExit)
        }
    }
}

@Composable
private fun WideButton(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, filled: Boolean, help: String,
                       modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (filled) palette.accent else palette.accent.copy(alpha = 0.15f))
            .clickable(enabled = enabled, onClick = onClick)
            .explain(help)
            .padding(14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (filled) Color.White else palette.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(title, style = TextStyles.headline, color = if (filled) Color.White else palette.accent)
    }
}

@Composable
private fun SquareButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, help: String,
                         size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.accent)
            .clickable(onClick = onClick)
            .explain(help),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Color.White) }
}

@Composable
private fun ActionButton(title: String, help: String, height: androidx.compose.ui.unit.Dp, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.accent)
            .clickable(onClick = onClick)
            .explain(help)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(title, style = TextStyles.headline, color = Color.White, maxLines = 1, textAlign = TextAlign.Center) }
}

/** The delay tests' result: the measured microphone delay, now the setting. */
@Composable
fun DelayResultScreen(delayMs: Double, onExit: () -> Unit) {
    val cyan = Color(0xFF32D2FF)
    BackHandler(onBack = onExit)
    Column(
        Modifier.fillMaxSize().background(Color.Black).systemBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Text(L("Microphone Delay"), style = TextStyles.title2.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = 0.7f))
        Text(L("%d ms", delayMs.toInt()), style = TextStyle(fontSize = 80.sp, fontWeight = FontWeight.Bold), color = cyan,
            modifier = Modifier.explain(L("How long your microphone takes to hear you. Your scores are worked out with this taken off, and you can change it in Settings under Audio.")))
        Text(L("Your microphone delay setting has been updated."), style = TextStyles.subheadline,
            color = Color.White.copy(alpha = 0.6f), textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp).padding(horizontal = 40.dp))
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 40.dp)
                .padding(bottom = 50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(cyan.copy(alpha = 0.25f))
                .clickable(onClick = onExit)
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) { Text(L("Done"), style = TextStyles.headline, color = Color.White) }
    }
}

/** What a screen that listens says when microphone access is off — once a launch, unless
 *  told not to again. */
object MicrophoneNoticeState {
    const val dismissedKey = "microphoneNoticeDismissed"
    var wasShownThisLaunch = false
}

@Composable
fun MicrophoneNotice(isDenied: Boolean, onShow: () -> Unit = {}, onDismiss: () -> Unit = {}) {
    var presented by remember { mutableStateOf(false) }
    val dismissedForGood by boolPref(MicrophoneNoticeState.dismissedKey, false)
    androidx.compose.runtime.LaunchedEffect(isDenied) {
        if (!isDenied || dismissedForGood || MicrophoneNoticeState.wasShownThisLaunch) return@LaunchedEffect
        MicrophoneNoticeState.wasShownThisLaunch = true
        presented = true
        onShow()
    }
    if (!presented) return
    val context = LocalContext.current
    ChoiceDialog(
        title = L("Microphone Access Is Off"),
        message = L("Every exercise still plays, but Learn2Sing can't hear you sing. Without the microphone, no line follows your voice, runs aren't scored, and the vocal range and microphone delay tests can't measure anything. You can allow access in Settings at any time."),
        choices = listOf(
            L("Open Settings") to {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                onDismiss()
            },
            L("Don't Show Again") to {
                Defaults.set(MicrophoneNoticeState.dismissedKey, true)
                onDismiss()
            },
            L("OK") to { onDismiss() },
        ),
        onDismiss = { presented = false },
        cancelLabel = null,
    )
}
