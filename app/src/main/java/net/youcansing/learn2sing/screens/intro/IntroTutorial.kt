package net.youcansing.learn2sing.screens.intro

import net.youcansing.learn2sing.screens.settings.RangePhase
import net.youcansing.learn2sing.profile.IntroTutorialRecord
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.core.stringPref
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.MIDINote
import net.youcansing.learn2sing.model.MIDIText
import net.youcansing.learn2sing.model.RecommendedExercises
import net.youcansing.learn2sing.model.RepeatLayout
import net.youcansing.learn2sing.model.hiPitch
import net.youcansing.learn2sing.model.loPitch
import net.youcansing.learn2sing.model.midiTextBeat
import net.youcansing.learn2sing.screens.playback.SceneLayout
import net.youcansing.learn2sing.screens.playback.ScenePaints
import net.youcansing.learn2sing.screens.playback.drawPlaybackScene
import net.youcansing.learn2sing.screens.settings.VocalRangeTestContent
import net.youcansing.learn2sing.ui.ChoiceDialog
import net.youcansing.learn2sing.ui.Durations
import net.youcansing.learn2sing.ui.HelpBubbleHost
import net.youcansing.learn2sing.ui.HelpCenter
import net.youcansing.learn2sing.ui.L2STheme
import net.youcansing.learn2sing.ui.PrimaryButton
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.palette
import net.youcansing.learn2sing.visuals.AppTheme
import net.youcansing.learn2sing.visuals.SystemAppearance
import net.youcansing.learn2sing.visuals.VisualTemplate
import net.youcansing.learn2sing.visuals.VisualTemplateStore
import net.youcansing.learn2sing.visuals.playbackBeatWidth
import net.youcansing.learn2sing.visuals.playbackKeyboardWidth
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The introduction the app opens with on its first launch, replayable from Settings. */
object IntroTutorial {
    const val seenKey = "didShowIntroTutorial"
    var isPresented by mutableStateOf(false)
        private set

    /** Whether this launch has already asked. Only the launch itself may open the
     *  tutorial: "Delete Everything" clears the flag above so the next launch starts
     *  with it, as a new install does, and asking again later in the same run must
     *  not put it up straight over the Reset screen. */
    private var didAskThisLaunch = false

    /** Whether the tutorial on screen opened by itself, rather than from Settings: the
     *  one the profile's statistics describe (see IntroTutorialRecord), so the only one
     *  whose pages, skips and ending are noted. */
    private var openedByItself = false

    fun presentIfNeeded() {
        if (didAskThisLaunch) return
        didAskThisLaunch = true
        if (Defaults.bool(seenKey) == true) return
        openedByItself = true
        IntroTutorialRecord.noteShown()
        isPresented = true
    }

    /** Settings ▸ Tutorial: plays it again, whenever it is asked for. The statistics
     *  note that it was, the first time, and nothing about how it goes. */
    fun present() {
        openedByItself = false
        IntroTutorialRecord.noteRepeat()
        isPresented = true
    }

    /** The tutorial is showing `page`. */
    fun reached(page: IntroTutorialRecord.Page) {
        if (openedByItself) IntroTutorialRecord.note(page)
    }

    /** `page` has been left with "Skip", or swiped past where that does the same. */
    fun skipped(page: IntroTutorialRecord.Page, bySwipe: Boolean) {
        if (openedByItself) IntroTutorialRecord.noteSkip(page, bySwipe)
    }

    /** Closes it, and remembers it has been shown: `outcome` says whether by "Done" or
     *  by the ✕, and `page` where. */
    fun finish(outcome: IntroTutorialRecord.Outcome, page: IntroTutorialRecord.Page) {
        if (openedByItself) {
            IntroTutorialRecord.noteEnd(outcome, page)
            openedByItself = false
        }
        Defaults.set(seenKey, true)
        isPresented = false
    }
}

private const val slideCount = 6

@Composable
fun IntroTutorialScreen() {
    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
        dismissOnBackPress = false, dismissOnClickOutside = false)) {
        L2STheme {
            IntroTutorialContent()
            HelpBubbleHost()
        }
    }
}

@Composable
private fun IntroTutorialContent() {
    var slide by remember { mutableIntStateOf(0) }
    var movingBack by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var minutes by remember { mutableIntStateOf(RecommendedExercises.minutes) }
    // The step the range test on the first slide is at, which tells that slide's pages
    // apart for the statistics.
    var rangePhase by remember { mutableStateOf(RangePhase.LowIntro) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun keepMinutes() = Defaults.set(RecommendedExercises.minutesKey, minutes)
    fun move(to: Int) {
        if (to !in 0 until slideCount) return
        // The range test starts again from its first page whenever the tutorial comes
        // back to it; said ahead of the slide changing, so the page noted on the way
        // back isn't the step the test was left at.
        if (to == 0) rangePhase = RangePhase.LowIntro
        movingBack = to < slide
        slide = to
    }
    fun advance() = move(slide + 1)
    /** The page on screen, as the profile's statistics name it. */
    val page = when (slide) {
        0 -> when (rangePhase) {
            RangePhase.LowIntro -> IntroTutorialRecord.Page.LowestNote
            RangePhase.LowRecording -> IntroTutorialRecord.Page.SingLowestNote
            RangePhase.HighIntro -> IntroTutorialRecord.Page.HighestNote
            RangePhase.HighRecording -> IntroTutorialRecord.Page.SingHighestNote
            RangePhase.Result -> IntroTutorialRecord.Page.VocalRange
        }
        1 -> IntroTutorialRecord.Page.PracticeGoal
        2 -> IntroTutorialRecord.Page.Theme
        3 -> IntroTutorialRecord.Page.Exercises
        4 -> IntroTutorialRecord.Page.Customise
        else -> IntroTutorialRecord.Page.Stuck
    }
    LaunchedEffect(page) { IntroTutorial.reached(page) }
    var lastSlideBounds by remember { mutableStateOf(IntRect.Zero) }

    Column(Modifier.fillMaxSize().background(palette.groupedBackground).systemBarsPadding()) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp)) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(palette.tertiaryFill).clickable { leaving = true },
                contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, L("Close"), tint = palette.secondaryLabel, modifier = Modifier.size(18.dp))
            }
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(slideCount) { index ->
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (index == slide) palette.accent else palette.fill))
                }
            }
        }
        AnimatedContent(
            targetState = slide,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onGloballyPositioned {
                    val p = it.positionInWindow()
                    lastSlideBounds = IntRect(IntOffset(p.x.toInt(), p.y.toInt()), it.size)
                }
                .pointerInput(slide) {
                    var total = 0f
                    detectHorizontalDragGestures(onDragStart = { total = 0f }, onDragEnd = {
                        if (abs(total) < 50.dp.toPx()) return@detectHorizontalDragGestures
                        val towardsTrailing = if (rtl) -total else total
                        if (towardsTrailing < 0) {
                            if (slide < slideCount - 1) {
                                // On the range test, which has no filled button below it, a
                                // swipe does what "Skip" does, counted as a skip of its own kind.
                                if (slide == 0) IntroTutorial.skipped(page, bySwipe = true)
                                if (slide == 1) keepMinutes()
                                advance()
                            }
                        } else move(slide - 1)
                    }) { _, amount -> total += amount }
                }
                .then(if (slide == slideCount - 1) Modifier.pointerInput(Unit) {
                    // The last slide's point: press and hold anywhere.
                    awaitEachGesture {
                        val down = awaitFirstDown(pass = PointerEventPass.Initial)
                        val released = withTimeoutOrNull(400L) {
                            var done = false
                            while (!done) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                done = event.changes.none { it.pressed }
                            }
                            true
                        }
                        if (released == null) {
                            val at = down.position
                            HelpCenter.show(L("Exactly like that 👍🙂‍↕️👍"), IntRect(
                                IntOffset(lastSlideBounds.left + at.x.toInt(), lastSlideBounds.top + at.y.toInt()), IntSize.Zero))
                        }
                    }
                } else Modifier),
            transitionSpec = {
                val direction = if (movingBack) -1 else 1
                (slideInHorizontally(tween(250)) { it * direction } + fadeIn(tween(250))) togetherWith
                    (slideOutHorizontally(tween(250)) { -it * direction } + fadeOut(tween(250)))
            },
            label = "slide",
        ) { current ->
            when (current) {
                0 -> VocalRangeTestContent(onFinish = { advance() }, onPhaseChange = { rangePhase = it })
                1 -> SlideBody {
                    SlideHeader(Icons.Filled.CalendarMonth, L("Daily practice goal"), L("How long do you want to sing?"))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        MinutesStep(Icons.Filled.Remove, minutes > RecommendedExercises.minutesRange.first) { minutes -= RecommendedExercises.minutesStep }
                        Text(Durations.practice(minutes * 60), style = TextStyle(fontSize = 52.sp, fontWeight = FontWeight.Bold),
                            color = palette.label, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        MinutesStep(Icons.Filled.Add, minutes < RecommendedExercises.minutesRange.last) { minutes += RecommendedExercises.minutesStep }
                    }
                }
                2 -> SlideBody {
                    SlideHeader(Icons.Filled.Contrast, L("Theme"), L("Pick a look."))
                    ThemeChoice()
                }
                3 -> SlideBody {
                    SlideHeader(Icons.AutoMirrored.Filled.LibraryBooks, L("Exercises"), L("Three ways to fill your library."))
                    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        InfoRow(Icons.Filled.Inventory2, L("Sing the exercises the app comes with."))
                        InfoRow(Icons.Filled.Groups, L("Download more from the Community tab."))
                        InfoRow(Icons.Filled.EditNote, L("Write your own, and publish them."))
                    }
                }
                4 -> SlideBody {
                    SlideHeader(Icons.Filled.Tune, L("Make it yours"),
                        L("Change what your Home tab, playback screen and more show, how they look and how they are arranged."))
                }
                else -> SlideBody {
                    SlideHeader(Icons.Filled.TouchApp, L("Stuck?"), L("Press and hold anything to see what it does."))
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
            when (slide) {
                0 -> Text(L("Skip"), style = TextStyles.headline, color = palette.secondaryLabel,
                    modifier = Modifier.clickable { IntroTutorial.skipped(page, bySwipe = false); advance() }.padding(16.dp))
                1 -> PrimaryButton(L("Continue"), { keepMinutes(); advance() }, Modifier.fillMaxWidth())
                2, 3, 4 -> PrimaryButton(L("Continue"), { advance() }, Modifier.fillMaxWidth())
                else -> PrimaryButton(L("Done"), { IntroTutorial.finish(IntroTutorialRecord.Outcome.Completed, page) }, Modifier.fillMaxWidth())
            }
        }
    }
    if (leaving) {
        ChoiceDialog(L("Skip Tutorial?"),
            L("Essential features rely on things like your vocal range. Press and hold almost anything for a short explanation. You can watch it again in Settings."),
            listOf(L("Skip") to { IntroTutorial.finish(IntroTutorialRecord.Outcome.Cancelled, page) }),
            onDismiss = { leaving = false }, cancelLabel = L("Keep Watching"))
    }
}

@Composable
private fun SlideBody(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterVertically)) {
        content()
    }
}

@Composable
private fun SlideHeader(icon: ImageVector, title: String, subtitle: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, tint = palette.accent, modifier = Modifier.size(52.dp))
        Text(title, style = TextStyles.largeTitle, color = palette.label, textAlign = TextAlign.Center)
        Text(subtitle, style = TextStyles.body, color = palette.secondaryLabel, textAlign = TextAlign.Center)
    }
}

@Composable
private fun MinutesStep(icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(54.dp).clip(CircleShape).background(palette.tertiaryFill).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = if (enabled) palette.accent else palette.tertiaryLabel)
    }
}

@Composable
private fun InfoRow(icon: ImageVector, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = palette.accent, modifier = Modifier.width(30.dp))
        Text(text, style = TextStyles.body, color = palette.label)
    }
}

@Composable
private fun ThemeChoice() {
    var themeRaw by stringPref(AppTheme.storageKey, AppTheme.System.raw)
    val selectedDark = AppTheme.from(themeRaw).forcesDark ?: SystemAppearance.isDark
    fun choose(theme: AppTheme) {
        val oldDark = AppTheme.current.isDark
        themeRaw = theme.raw
        val newDark = theme == AppTheme.Dark
        if (oldDark == newDark) return
        if (VisualTemplateStore.appearanceChange(oldDark, newDark) == VisualTemplateStore.AppearanceChange.Apply) {
            VisualTemplateStore.applyStandard(newDark)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for (theme in listOf(AppTheme.Light, AppTheme.Dark)) {
            val dark = theme == AppTheme.Dark
            val template = VisualTemplateStore.standard(dark) ?: continue
            val selected = dark == selectedDark
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (dark) androidx.compose.ui.graphics.Color(0xFF1C1C1E) else androidx.compose.ui.graphics.Color.White)
                    .border(if (selected) 3.dp else 1.dp, if (selected) palette.accent else palette.separator, RoundedCornerShape(18.dp))
                    .clickable { choose(theme) }
                    .padding(9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                PlaybackLookPreview(template, Modifier.fillMaxWidth().aspectRatio(0.62f).clip(RoundedCornerShape(10.dp)))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (selected) Icon(Icons.Filled.CheckCircle, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Text(L(theme.raw), style = TextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        color = if (dark) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color.Black)
                }
            }
        }
    }
}

private const val previewRepeats = 4
private const val previewSpan = 4.5
private val previewMotif = listOf(60 to 0.0, 62 to 0.75, 64 to 1.5, 62 to 2.25, 60 to 3.0)
private val previewNotes = (0 until previewRepeats).flatMap { k ->
    previewMotif.map { (pitch, beat) -> MIDINote(pitch = pitch, beat = k * previewSpan + beat, length = 0.6) }
}
private val previewTexts by lazy {
    (0 until previewRepeats).map { MIDIText(text = "La", pitch = 68, beat = midiTextBeat("La", it * previewSpan + 0.3)) }
}
private const val previewCentre = (60 + 64) / 2.0
private const val previewBeat = previewSpan + 2.25
private fun previewSinger(beat: Double) = previewCentre + 1.6 * sin(beat * 1.9)

/** A still of a template's playback look, for the theme cards. */
@Composable
private fun PlaybackLookPreview(template: VisualTemplate, modifier: Modifier) {
    val density = LocalDensity.current
    val d = density.density
    val settings = template.settings
    val paints = remember(d, settings.textFont) { ScenePaints(d, settings.textFont) }
    Canvas(modifier) {
        val rowH = (size.height / (hiPitch - loPitch + 1) * settings.verticalZoom).toFloat()
        val beatPx = (playbackBeatWidth * d * settings.horizontalZoom).toFloat()
        val layout = SceneLayout(size, if (settings.showKeyboard) playbackKeyboardWidth * d else 0f, rowH, beatPx, size.width / 3,
            previewCentre)
        val spanPx = max(0f, layout.playheadX - layout.pianoW)
        val steps = max(2, (spanPx / (2 * d)).toInt())
        val beats = spanPx / layout.beatPx
        val dotR = min(rowH * 0.85f, 11 * d)
        val trail = Path()
        for (i in 0..steps) {
            val sample = previewBeat - beats * (1 - i.toDouble() / steps)
            val y = min(max(layout.y(previewSinger(sample)), dotR), size.height - dotR)
            val x = layout.x(sample, previewBeat)
            if (i == 0) trail.moveTo(x, y) else trail.lineTo(x, y)
        }
        drawPlaybackScene(layout, previewBeat, previewNotes, previewTexts, trail, previewSinger(previewBeat), settings, paints, d,
            repeatLayout = RepeatLayout.of(previewSpan, previewRepeats))
    }
    @Suppress("UNUSED_EXPRESSION") Offset.Zero
}
