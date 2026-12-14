package net.youcansing.learn2sing.screens.playback

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.audio.ScoreSoundPlayer
import net.youcansing.learn2sing.audio.ScoreSoundtrack
import net.youcansing.learn2sing.ui.AddToExercisesButton
import net.youcansing.learn2sing.ui.AddToExercisesSheet
import net.youcansing.learn2sing.ui.Confetti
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

/** How far the score screen's reveal has got (see [ScoreReveal]). */
private enum class RevealStage {
    /** Up to the landing. */
    Counting,
    /** Landed, and the confetti has gone off if the run earned it. */
    Landed,
    /** The good news is up. */
    Celebrated,
    /** At rest, nothing left to draw. */
    Over,
}

/** The number's place in the window, for the confetti to go off from. Kept out of
 *  Compose's state, as nothing on screen depends on it. */
private class RectBox { var rect = Rect.Zero }

/**
 * The score at the end of a run: the percentage counting up from 0% the first time it
 * shows ([celebrates]), the good news it brings, the history chart, the run's details
 * scrolled to below them, and the way on. A flick right across it exits, as the Exit
 * button does.
 */
@Composable
fun ScoreScreen(
    score: Int,
    history: List<ScoreEntry>,
    /** The good news this run brings, worked out before it was recorded. */
    news: GoodNews?,
    /** The run's details; null while they are still being worked out. */
    statistics: RunStatistics?,
    exitTitle: String,
    /** When set (playing from the Community tab), copies the exercise into the picked
     *  category of the singer's own Exercises tab. */
    onDownload: ((String) -> Unit)?,
    onNext: (() -> Unit)?,
    /** Whether this showing reveals the score: true the first time a run's score
     *  shows; back from the review, it is simply there. */
    celebrates: Boolean,
    /** Told as the reveal starts, so coming back from the review doesn't play it again. */
    onRevealStarted: () -> Unit,
    onReview: () -> Unit,
    onPlayAgain: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = palette.isDark
    fun ramp(percent: Int) = difficultyTint(1 - percent / 100.0, dark)
    val tint = ramp(score)
    val compact = LocalConfiguration.current.screenHeightDp < 500
    val surface = scoreChartSurface()
    val view = LocalView.current
    val reduceMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    var isDownloaded by rememberSaveable { mutableStateOf(false) }
    var isPickingCategory by remember { mutableStateOf(false) }
    var reveal by remember { mutableStateOf<ScoreReveal?>(null) }
    var stage by remember { mutableStateOf(RevealStage.Counting) }
    val scoreFrame = remember { RectBox() }
    val soundOwner = remember { Any() }
    var chartBounds by remember { mutableStateOf(Rect.Zero) }
    var rootOffset by remember { mutableStateOf(Offset.Zero) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val swipe = with(LocalDensity.current) { 60.dp.toPx() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onExit)

    val isPerfect = score >= 100
    val isTriumph = news?.isTriumph == true
    // In the moment before a celebrating screen has set its reveal going, one that
    // hasn't started: the number comes up at 0% rather than showing the score for a
    // frame, and the good news waits with it.
    val numberReveal = reveal
        ?: if (celebrates && score > 0 && stage == RevealStage.Counting) ScoreReveal(score, Double.POSITIVE_INFINITY) else null
    val isNewsOut = numberReveal == null || stage >= RevealStage.Celebrated
    val soundCelebration = when {
        !isTriumph -> if (news == null) ScoreSoundtrack.Celebration.None else ScoreSoundtrack.Celebration.Flourish
        isPerfect -> ScoreSoundtrack.Celebration.Perfect
        else -> ScoreSoundtrack.Celebration.Record
    }

    // Keyed on `celebrates`, so a screen told to celebrate after it came up still counts.
    LaunchedEffect(celebrates) {
        if (!celebrates || score <= 0 || reveal != null || stage != RevealStage.Counting) return@LaunchedEffect
        val started = ScoreReveal.starting(score)
        reveal = started
        ScoreSoundPlayer.play(started, soundCelebration, soundOwner)
        onRevealStarted()
    }
    // The beats that follow the count, picked up from the stage reached whenever it
    // restarts (a tap skips the count to the landing).
    LaunchedEffect(reveal?.start) {
        val r = reveal ?: return@LaunchedEffect
        suspend fun sleepUntil(time: Double) {
            val wait = time - ScoreReveal.now()
            if (wait > 0) delay((wait * 1000).toLong())
        }
        if (stage == RevealStage.Counting) {
            sleepUntil(r.landing)
            // Off the number as it lands: the bang and the landing are one moment.
            if (isTriumph && !reduceMotion && ScoreReveal.now() < r.landing + 0.5) {
                Confetti.burst(scoreFrame.rect, isPerfect, tint)
            }
            stage = RevealStage.Landed
        }
        if (stage == RevealStage.Landed) {
            sleepUntil(r.goodNewsPop)
            stage = RevealStage.Celebrated
            // "Da-dum" for what gets the confetti, a soft tap for the rest of the news.
            if (news != null && ScoreReveal.now() < r.goodNewsPop + 0.5) {
                (if (isTriumph) RevealHaptic.Triumph else RevealHaptic.Soft).play(view)
            }
        }
        if (stage == RevealStage.Celebrated) {
            sleepUntil(r.end)
            stage = RevealStage.Over
        }
    }
    // Under the review, behind another tab, or left: the sound goes with the screen.
    DisposableEffect(Unit) { onDispose { ScoreSoundPlayer.stop(soundOwner) } }

    fun skipCount() {
        val r = reveal ?: return
        if (stage != RevealStage.Counting || ScoreReveal.now() >= r.landing) return
        reveal = r.landingNow()
        ScoreSoundPlayer.landNow(soundOwner)
    }

    val scoreLabel: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.explain(L("How much of the run you sang on pitch. Red is low, green is high."))) {
            Text(L("Score"), style = TextStyles.title2.copy(fontWeight = FontWeight.SemiBold), color = palette.secondaryLabel)
            ScoreNumber(score, numberReveal, isSettled = stage == RevealStage.Over, dark = dark, reduceMotion = reduceMotion,
                modifier = Modifier
                    .onGloballyPositioned { scoreFrame.rect = it.boundsInWindow() }
                    // A tap skips the count to the landing, for whoever doesn't want to wait.
                    .clickable(interactionSource = null, indication = null, onClick = ::skipCount))
        }
    }

    // Popped in a beat after the landing: up from a third of its size with a wobble
    // for a record or a perfect score, a smaller, straighter pop for the rest. Its room
    // is kept from the start, so nothing moves when it arrives.
    val newsProgress by animateFloatAsState(
        if (isNewsOut) 1f else 0f,
        animationSpec = when {
            reduceMotion -> tween(300, easing = LinearOutSlowInEasing)
            isTriumph -> spring(dampingRatio = 0.45f, stiffness = 158f)
            else -> spring(dampingRatio = 0.55f, stiffness = 195f)
        },
        label = "goodNews",
    )
    val goodNews: @Composable () -> Unit = {
        if (news != null) {
            val startScale = if (isTriumph) 0.3f else 0.5f
            val style = TextStyles.title3.copy(fontWeight = FontWeight.Bold, color = ramp(100), textAlign = TextAlign.Center)
            val layer = Modifier.graphicsLayer {
                val p = newsProgress
                val s = if (reduceMotion) 1f else startScale + (1 - startScale) * p
                scaleX = s
                scaleY = s
                rotationZ = if (reduceMotion || !isTriumph) 0f else -12f * (1 - p)
                alpha = p.coerceIn(0f, 1f)
            }
            val (text, help) = goodNewsText(news, rtl)
            if (compact) {
                // Beside the chart there is no room for a second line: it shrinks to fit.
                BasicText(text, style = style, maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize),
                    modifier = layer.explain(help))
            } else {
                Text(text, style = style, modifier = layer.explain(help).padding(horizontal = 16.dp))
            }
        }
    }
    val chart: @Composable (Modifier) -> Unit = { chartModifier ->
        ScoreHistoryChart(history, tint, recordTint = palette.accent, marksNewest = isNewsOut,
            modifier = chartModifier.onGloballyPositioned { chartBounds = it.boundsInRoot() })
    }
    val buttonHeight = 52.dp

    Column(
        modifier
            .fillMaxSize()
            .background(surface)
            .onGloballyPositioned { rootOffset = it.positionInRoot() }
            .pointerInput(chartBounds, rtl) {
                var start: Offset? = null
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { start = it + rootOffset; total = 0f },
                    onDragEnd = {
                        val s = start
                        val back = if (rtl) -total else total
                        if (s != null && !chartBounds.contains(s) && back >= swipe) onExit()
                    },
                ) { _, amount -> total += amount }
            }
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val statusBar = WindowInsets.systemBars.only(WindowInsetsSides.Top).asPaddingValues().calculateTopPadding()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // The first screen is exactly as tall as the scroll view shows, so it is the
            // score and the chart at the size they always had; the details wait below.
            val page = (maxHeight - statusBar).coerceAtLeast(0.dp)
            val isTight = page < 470.dp && news != null && !compact
            val pagePx = with(LocalDensity.current) { page.toPx() }
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = statusBar)) {
                Column(
                    Modifier.fillMaxWidth().height(page),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (isTight) 8.dp else 16.dp),
                ) {
                    if (compact) {
                        Row(Modifier.weight(1f).padding(horizontal = 24.dp).padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                            // Landscape has no row of its own for the news: it goes under the score.
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.widthIn(max = 260.dp)) {
                                scoreLabel()
                                goodNews()
                            }
                            chart(Modifier.weight(1f).fillMaxSize())
                        }
                    } else {
                        Spacer(Modifier.weight(0.15f))
                        scoreLabel()
                        goodNews()
                        chart(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp).padding(top = 16.dp))
                        Spacer(Modifier.weight(0.05f))
                    }
                    DetailsButton { scope.launch { scroll.animateScrollTo(pagePx.toInt()) } }
                }
                RunStatisticsView(statistics, Modifier.padding(horizontal = 24.dp, vertical = 16.dp))
            }
            // Scrolled up, the content runs on under the status bar: faded out there.
            Box(Modifier.fillMaxWidth().height(statusBar).background(Brush.verticalGradient(
                0f to surface, 0.55f to surface.copy(alpha = 0.95f), 1f to surface.copy(alpha = 0f))))
            // Where the scroll view stops above the buttons, a short fade instead of a cut.
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottomFadeHeight)
                .background(Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface))))
        }
        if (!compact) {
            WideButton(L("Review"), Icons.Filled.GraphicEq, filled = false,
                help = L("Opens the run you just sang as a still picture: your pitch drawn over the notes, so you can see where it went."),
                modifier = Modifier.padding(horizontal = 40.dp), onClick = onReview)
        }
        if (onDownload != null) {
            AddToExercisesButton(isDownloaded, Modifier.padding(horizontal = 40.dp)) { isPickingCategory = true }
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
    if (isPickingCategory && onDownload != null) {
        AddToExercisesSheet(
            onPick = { category ->
                isPickingCategory = false
                onDownload(category)
                isDownloaded = true
            },
            onDismiss = { isPickingCategory = false },
        )
    }
}

private val bottomFadeHeight = 12.dp

/** What the good news says, and its explanation. */
private fun goodNewsText(news: GoodNews, rtl: Boolean): Pair<String, String> {
    // Kept the way round it is written, in a sentence read from right to left.
    fun percent(points: Int, sign: String = ""): String {
        val written = "$sign$points%"
        return if (rtl) "\u2066$written\u2069" else written
    }
    return when (news) {
        GoodNews.PersonalRecord -> L("Personal Record!") to
            L("Your highest score on this exercise so far. This run beat your previous best.")
        GoodNews.Perfect -> L("Perfect!") to
            L("The highest possible score. You sang the whole run on pitch.")
        GoodNews.MatchedRecord -> L("Matched your record!") to
            L("The same score as your best run of this exercise so far. One percent more is a new record.")
        is GoodNews.ShortOfBest -> L("%s short of your best!", percent(news.points)) to
            L("How close this run came to your highest score on this exercise so far.")
        is GoodNews.Gain -> L("%s vs last time!", percent(news.points, "+")) to
            L("How much higher you scored than the last time you sang this exercise.")
        is GoodNews.TopShare -> L("Top %s of your runs!", percent(news.percent)) to
            L("How this run ranks among all your runs of this exercise. Top 10% means it is one of the best tenth of them, so the lower the number, the better.")
    }
}

/** At the foot of the first screen: says there is more below, and scrolls to it. */
@Composable
private fun DetailsButton(onClick: () -> Unit) {
    Row(
        Modifier
            .padding(bottom = bottomFadeHeight / 2)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .explain(L("Scrolls down to the details of the run you just sang. They are not kept once you leave this screen."))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(L("Run Details"), style = TextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold), color = palette.secondaryLabel)
        Icon(Icons.Filled.KeyboardArrowDown, null, tint = palette.secondaryLabel, modifier = Modifier.size(16.dp))
    }
}

/**
 * The score in its colour on the red-to-green ramp: counting up while [reveal] plays,
 * growing as it goes and glowing as it lands, then standing at the score. Every digit
 * gets the same width, so the number doesn't shuffle sideways as it counts.
 */
@Composable
private fun ScoreNumber(score: Int, reveal: ScoreReveal?, isSettled: Boolean, dark: Boolean, reduceMotion: Boolean,
                        modifier: Modifier = Modifier) {
    val view = LocalView.current
    var now by remember { mutableDoubleStateOf(ScoreReveal.now()) }
    if (reveal != null) {
        LaunchedEffect(reveal, isSettled) {
            if (isSettled) {
                now = ScoreReveal.now()
                return@LaunchedEffect
            }
            while (true) withFrameNanos { now = it / 1e9 }
        }
    }
    val shown = reveal?.shown(now) ?: score
    val lastShown = remember { intArrayOf(shown) }
    if (reveal != null) {
        SideEffect {
            val old = lastShown[0]
            if (shown != old) {
                lastShown[0] = shown
                reveal.feedback(old, shown)?.play(view)
            }
        }
    }
    val colour = difficultyTint(1 - shown / 100.0, dark)
    val glow = reveal?.glow(now) ?: 0.0
    val scale = if (reveal == null || reduceMotion) 1f else reveal.scale(now).toFloat()
    val density = LocalDensity.current.density
    val style = remember(colour, glow) {
        TextStyle(
            fontSize = 80.sp, fontFamily = roundedFamily(700), color = colour,
            shadow = if (glow > 0) Shadow(colour.copy(alpha = (0.65 * glow).toFloat()), Offset.Zero,
                ((4 + 22 * glow) * density).toFloat()) else null,
        )
    }
    val measurer = rememberTextMeasurer()
    val digitWidth = remember(style.fontFamily) {
        ('0'..'9').maxOf { measurer.measure(it.toString(), style.copy(shadow = null)).size.width }
    }
    val digitDp = with(LocalDensity.current) { digitWidth.toDp() }
    val label = "$score%"
    // Laid out left to right whatever the app's direction, as the number reads.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clearAndSetSemantics { contentDescription = label },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (c in "$shown%") {
                if (c.isDigit()) {
                    Box(Modifier.width(digitDp), contentAlignment = Alignment.Center) {
                        Text(c.toString(), style = style, maxLines = 1, softWrap = false)
                    }
                } else {
                    Text(c.toString(), style = style, maxLines = 1, softWrap = false)
                }
            }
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
            // Calls neither back, deliberately: the singer comes back from Settings to
            // the run still paused where they left it, and picks it up with the play
            // button.
            L("Open Settings") to {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
