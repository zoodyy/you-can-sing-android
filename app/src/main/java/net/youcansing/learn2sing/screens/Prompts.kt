package net.youcansing.learn2sing.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Feedback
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.youcansing.learn2sing.community.FeedbackSender
import net.youcansing.learn2sing.core.AppScope
import net.youcansing.learn2sing.core.Defaults
import net.youcansing.learn2sing.i18n.L
import net.youcansing.learn2sing.model.TextLimit
import net.youcansing.learn2sing.model.limited
import net.youcansing.learn2sing.progress.PracticeLog
import net.youcansing.learn2sing.progress.ScoreHistory
import net.youcansing.learn2sing.screens.intro.IntroTutorial
import net.youcansing.learn2sing.ui.TextStyles
import net.youcansing.learn2sing.ui.ToastCenter
import net.youcansing.learn2sing.ui.explain
import net.youcansing.learn2sing.ui.palette
import java.util.UUID

private val isAppActive: Boolean
    get() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

/**
 * How long the app has been open on this install, counted while it is in the foreground:
 * what the rating pop-up waits for. Never less than the practice time the profile
 * carries, so a reinstall doesn't have to start again from nothing.
 */
object AppUsageTime {
    private const val key = "foregroundSeconds"
    private var activeSince: Long? = null

    /** Starts counting. Called each time the app comes to the foreground. */
    fun resume() {
        if (activeSince != null) return
        activeSince = System.currentTimeMillis()
    }

    /** Adds the time since `resume` to the stored count and stops. */
    fun pause() {
        val start = activeSince ?: return
        activeSince = null
        val elapsed = (System.currentTimeMillis() - start) / 1000.0
        if (elapsed <= 0) return
        Defaults.set(key, stored + elapsed)
    }

    /** "Delete Everything": the count starts again from nothing, from now. */
    fun restart() {
        Defaults.remove(key)
        if (activeSince != null) activeSince = System.currentTimeMillis()
    }

    /** Seconds spent in the app, the stretch it is open for right now included. */
    val seconds: Double
        get() {
            val running = activeSince?.let { (System.currentTimeMillis() - it) / 1000.0 } ?: 0.0
            val practised = PracticeLog.all().values.sum()
            return maxOf(stored + running, practised.toDouble())
        }

    private val stored: Double get() = Defaults.double(key) ?: 0.0
}

/**
 * Asks for a rating at the happiest moment the app can find: just after a new personal
 * best (scored above 90%, or a singer's best ever when nothing has been), once the
 * singer has spent five hours in the app, and at most every third of a year. The run
 * only makes the pop-up owed; it goes up a second after the exercise is left.
 *
 * The pop-up itself is the store's own rating sheet (see `ReviewSheet`).
 */
object ReviewPrompt {
    const val requiredUsageSeconds = 5 * 60 * 60.0
    const val minimumGapSeconds = 122 * 24 * 60 * 60.0
    const val greatScore = 90
    private const val lastAskedKey = "reviewPromptLastAsked"

    /** Bumped each time the pop-up should go up; the app shell answers it. */
    var askCount by mutableIntStateOf(0)
        private set

    /** Set by a run that earned the pop-up, until it goes up. Memory only. */
    var isOwed = false
        private set

    private var exerciseScreens = 0
    private var pendingAsk: Job? = null

    private val mayAsk: Boolean
        get() {
            if (AppUsageTime.seconds < requiredUsageSeconds) return false
            val last = Defaults.double(lastAskedKey) ?: return true
            return System.currentTimeMillis() / 1000.0 - last >= minimumGapSeconds
        }

    /** Hears about every run that reached a score, with whether it beat every earlier
     *  one on its exercise. */
    fun runScored(score: Int, isPersonalRecord: Boolean) {
        if (isOwed || !isPersonalRecord || !mayAsk) return
        val isGreat = score > greatScore || ScoreHistory.all().values.flatten().none { it.score > greatScore }
        if (!isGreat) return
        isOwed = true
    }

    fun exerciseScreenAppeared() {
        exerciseScreens += 1
        pendingAsk?.cancel()
        pendingAsk = null
    }

    fun exerciseScreenDisappeared() {
        exerciseScreens = maxOf(exerciseScreens - 1, 0)
        if (!isOwed || exerciseScreens != 0) return
        pendingAsk?.cancel()
        pendingAsk = AppScope.launch {
            delay(1000)
            askIfStillOwed()
        }
    }

    /** "Delete Everything". */
    fun forget() {
        isOwed = false
        pendingAsk?.cancel()
        pendingAsk = null
        Defaults.remove(lastAskedKey)
    }

    private fun askIfStillOwed() {
        pendingAsk = null
        if (!isOwed || exerciseScreens != 0 || !isAppActive) return
        isOwed = false
        Defaults.set(lastAskedKey, System.currentTimeMillis() / 1000.0)
        askCount += 1
    }
}

/** A run of a bundled exercise that was walked out of, as the pop-up hears of it. */
data class CancelledRun(
    val exerciseID: UUID,
    /** Its name as stored: what the developer reads. */
    val name: String,
    /** Its name as the singer sees it, in the app's language, for the question. */
    val shownName: String,
    /** Whether the singer has edited it. */
    val isEdited: Boolean,
    /** How far into the run it was left, and how long the whole run is, in seconds. */
    val stoppedAt: Double,
    val length: Double,
)

enum class CancellationAnswer(val sentAs: String) {
    TooHard("It's Too Hard"), TooEasy("It's Too Easy"), SomethingElse("Something Else"),
}

/**
 * Asks, now and then, why a bundled exercise was left before it played out — too hard,
 * too easy, or something else, in the singer's own words — and sends the answer to the
 * developer through the feedback endpoint. Waits 70 days after an answer and 90 after
 * being closed. Goes up a moment after the exercise screen has gone, unless the rating
 * pop-up is owed or something else is up.
 */
object CancellationFeedback {
    const val nextDueKey = "cancellationFeedbackNextDue"
    const val unsentKey = "cancellationFeedbackUnsent"
    const val waitAfterAnswer = 70 * 24 * 60 * 60.0
    const val waitAfterClosing = 90 * 24 * 60 * 60.0
    private const val maxUnsent = 5
    private const val delayMs = 600L

    /** The run being asked about while the question is up. */
    var presented by mutableStateOf<CancelledRun?>(null)
        private set

    private var exerciseScreens = 0
    private var pendingRun: CancelledRun? = null
    private var pendingPresentation: Job? = null
    private var isResending = false

    val isDue: Boolean
        get() {
            val next = Defaults.double(nextDueKey) ?: return true
            return System.currentTimeMillis() / 1000.0 >= next
        }

    fun exerciseScreenAppeared() {
        exerciseScreens += 1
        pendingPresentation?.cancel()
        pendingPresentation = null
        pendingRun = null
    }

    fun exerciseScreenDisappeared(run: CancelledRun?) {
        exerciseScreens = maxOf(exerciseScreens - 1, 0)
        if (run == null || exerciseScreens != 0 || presented != null || !isDue) return
        pendingRun = run
        pendingPresentation?.cancel()
        pendingPresentation = AppScope.launch {
            delay(delayMs)
            presentIfStillWanted()
        }
    }

    fun forget() {
        pendingPresentation?.cancel()
        pendingPresentation = null
        pendingRun = null
    }

    private fun presentIfStillWanted() {
        pendingPresentation = null
        val run = pendingRun ?: return
        pendingRun = null
        if (!isDue || exerciseScreens != 0 || presented != null || !isAppActive ||
            ReviewPrompt.isOwed || OrientationNotice.isPresented || IntroTutorial.isPresented) return
        // The longer wait, written as it goes up: an app closed with the question still
        // up has given no answer, which is what closing it gives.
        Defaults.set(nextDueKey, System.currentTimeMillis() / 1000.0 + waitAfterClosing)
        presented = run
    }

    /** The question has gone, with an answer or closed without one. */
    fun finish(run: CancelledRun, answer: CancellationAnswer?, note: String) {
        presented = null
        val whereToSend = L("You can always send feedback in Settings.")
        if (answer == null) {
            ToastCenter.show(whereToSend, Icons.Outlined.Feedback, seconds = 3.0)
            return
        }
        Defaults.set(nextDueKey, System.currentTimeMillis() / 1000.0 + waitAfterAnswer)
        ToastCenter.show(L("Thank You!"), Icons.Filled.CheckCircle, detail = whereToSend, seconds = 3.0)
        val message = message(run, answer, note)
        AppScope.launch { deliver(message) }
    }

    /** What the developer reads, in English whatever language the app is in. */
    fun message(run: CancelledRun, answer: CancellationAnswer, note: String): String {
        val lines = mutableListOf("Exercise Cancellation pop-up", "", answer.sentAs)
        if (note.isNotEmpty()) lines += listOf("", "User Message:", note)
        lines += listOf("", "---",
            "Cancelled exercise: ${run.name}",
            "Exercise id: ${run.exerciseID.toString().lowercase()}",
            "Stopped after: ${clock(run.stoppedAt)} of ${clock(run.length)}")
        if (run.isEdited) lines += "The user has edited this exercise."
        return lines.joinToString("\n")
    }

    private fun clock(seconds: Double): String {
        val whole = Math.round(maxOf(0.0, seconds)).toInt()
        return String.format(java.util.Locale.ROOT, "%d:%02d", whole / 60, whole % 60)
    }

    private suspend fun send(message: String): Boolean = FeedbackSender.send("Feedback", "Exercises", message, "")

    private suspend fun deliver(message: String) {
        if (send(message)) return
        val unsent = (Defaults.stringList(unsentKey) ?: emptyList()) + message
        Defaults.setStringList(unsentKey, unsent.takeLast(maxUnsent))
    }

    /** Sends again what the server didn't take before. Called each time the app comes
     *  to the foreground. */
    fun resendUnsent() {
        if (isResending) return
        val unsent = Defaults.stringList(unsentKey)?.takeIf { it.isNotEmpty() } ?: return
        isResending = true
        AppScope.launch {
            for (message in unsent) {
                if (!send(message)) continue
                val left = (Defaults.stringList(unsentKey) ?: emptyList()).toMutableList()
                left.remove(message)
                if (left.isEmpty()) Defaults.remove(unsentKey) else Defaults.setStringList(unsentKey, left)
            }
            isResending = false
        }
    }
}

/** The dimmed screen and the card on it, while the question is up. */
@Composable
fun CancellationFeedbackOverlay() {
    val run = CancellationFeedback.presented ?: return
    var showing by remember(run) { mutableStateOf(false) }
    var answered by remember(run) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LaunchedEffect(run) { showing = true }
    fun finish(answer: CancellationAnswer?, note: String) {
        if (answered) return
        answered = true
        focus.clearFocus()
        showing = false
        AppScope.launch {
            delay(200)
            CancellationFeedback.finish(run, answer, note)
        }
    }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(showing, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f))
                // A tap beside the card puts the keyboard away and does nothing else.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { focus.clearFocus() })
        }
        AnimatedVisibility(showing, Modifier.fillMaxSize(),
            enter = fadeIn(tween(250)) + scaleIn(tween(250), initialScale = 1.08f),
            exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 1.08f)) {
            Box(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
                contentAlignment = Alignment.Center) {
                CancellationFeedbackCard(run.shownName, ::finish)
            }
        }
    }
}

@Composable
private fun CancellationFeedbackCard(exerciseName: String, finish: (CancellationAnswer?, String) -> Unit) {
    var tellingMore by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val trimmed = note.trim()
    val shape = RoundedCornerShape(30.dp)
    Box(Modifier.widthIn(max = 360.dp).fillMaxWidth().shadow(24.dp, shape).background(if (palette.isDark) palette.cell else palette.background, shape)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 30.dp)
                .explain(L("Your answer helps me improve the exercises. It's optional, and I only ask now and then.")),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(L("Help Me Improve This App"), style = TextStyles.headline, color = palette.label, textAlign = TextAlign.Center)
                Text(L("What made you stop “%s”?", exerciseName), style = TextStyles.subheadline,
                    color = palette.secondaryLabel, textAlign = TextAlign.Center)
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DifficultyChoice(L("It's Too Hard"), L("Lets me know this exercise was too hard for you. It's sent right away."),
                    Modifier.weight(1f)) { finish(CancellationAnswer.TooHard, trimmed) }
                DifficultyChoice(L("It's Too Easy"), L("Lets me know this exercise was too easy for you. It's sent right away."),
                    Modifier.weight(1f)) { finish(CancellationAnswer.TooEasy, trimmed) }
            }
            val fieldShape = RoundedCornerShape(14.dp)
            if (tellingMore) {
                val focusRequester = remember { FocusRequester() }
                LaunchedEffect(Unit) { focusRequester.requestFocus() }
                Box(Modifier.fillMaxWidth().background(palette.tertiaryFill, fieldShape).padding(12.dp)
                    .explain(L("Optional. Why you stopped, or anything else you'd like to tell me about the app."))) {
                    if (note.isEmpty()) Text(L("Tell me more, or share any other feedback (optional)"),
                        style = TextStyles.body, color = palette.tertiaryLabel)
                    BasicTextField(note, { note = it.limited(TextLimit.feedbackMessage) },
                        Modifier.fillMaxWidth().heightIn(min = 66.dp, max = 132.dp).focusRequester(focusRequester),
                        textStyle = TextStyles.body.copy(color = palette.label), cursorBrush = SolidColor(palette.accent))
                }
                Box(Modifier.fillMaxWidth().background(palette.accent, fieldShape).clickable { finish(CancellationAnswer.SomethingElse, trimmed) }
                    .padding(vertical = 14.dp, horizontal = 12.dp)
                    .explain(L("Sends me your answer, along with anything you wrote above.")), contentAlignment = Alignment.Center) {
                    Text(L("Send"), style = TextStyles.headline, color = Color.White, textAlign = TextAlign.Center)
                }
            } else {
                Box(Modifier.fillMaxWidth().background(palette.tertiaryFill, fieldShape).clickable { tellingMore = true }
                    .padding(vertical = 14.dp, horizontal = 12.dp)
                    .explain(L("Lets you tell me in your own words why you stopped, or share any other feedback about the app.")),
                    contentAlignment = Alignment.Center) {
                    Text(L("Something Else"), style = TextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.label, textAlign = TextAlign.Center)
                }
            }
        }
        // The way out without an answer, in the card's corner.
        Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(44.dp).clickable { finish(null, "") }
            .explain(L("Closes this without sending anything.")), contentAlignment = Alignment.Center) {
            Box(Modifier.size(30.dp).background(palette.tertiaryFill, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, L("Close"), tint = palette.secondaryLabel, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun DifficultyChoice(label: String, help: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.fillMaxHeight().background(palette.accent.copy(alpha = 0.15f), shape).clickable(onClick = onClick)
        .padding(vertical = 14.dp, horizontal = 8.dp).explain(help), contentAlignment = Alignment.Center) {
        Text(label, style = TextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold), color = palette.accent, textAlign = TextAlign.Center)
    }
}

/**
 * The question the app asks the first time it turns from portrait into landscape: whether
 * that was meant, with the lock for either orientation right there, or leaving it free.
 * Whichever is picked, the question never comes back. Phones only: a tablet or an
 * unfolded foldable is there to be turned. Only a turn the phone makes counts, and the
 * question waits for the turn to finish, going up only if the phone is still on its side.
 */
object OrientationNotice {
    const val answeredKey = "orientationNoticeAnswered"

    var isPresented by mutableStateOf(false)
        private set

    private var pendingCheck: Job? = null
    private var lastLandscape: Boolean? = null

    /** Whether a turn into landscape would ask now. */
    fun isDue(isPhone: Boolean): Boolean = isPhone &&
        net.youcansing.learn2sing.settings.OrientationLock.current == net.youcansing.learn2sing.settings.OrientationLock.None &&
        Defaults.bool(answeredKey) != true

    /** Records that there is nothing left to ask: each answer, and the lock's picker in
     *  Settings, whose use shows the setting is known. */
    fun markAnswered() = Defaults.set(answeredKey, true)

    /** Hears the app's orientation as it is laid out; a change from portrait into
     *  landscape is a turn. The first one heard is how the app started, and no turn. */
    fun orientationChanged(isLandscape: Boolean, isPhone: Boolean, stillLandscape: () -> Boolean) {
        val previous = lastLandscape
        lastLandscape = isLandscape
        if (previous != false || !isLandscape) return
        if (!isDue(isPhone) || isPresented) return
        pendingCheck?.cancel()
        pendingCheck = AppScope.launch {
            delay(500)
            if (!isDue(isPhone) || isPresented || !isAppActive || !stillLandscape()) return@launch
            isPresented = true
        }
    }

    /** Applies the lock picked, if any, which turns the app upright straight away for
     *  "Lock to Portrait", stored where the picker in Settings stores it. */
    fun answer(lock: net.youcansing.learn2sing.settings.OrientationLock?) {
        markAnswered()
        if (lock != null) {
            Defaults.set(net.youcansing.learn2sing.settings.OrientationLock.storageKey, lock.raw)
            net.youcansing.learn2sing.settings.OrientationLock.applyCurrent()
        }
        isPresented = false
    }
}

@Composable
fun OrientationNoticeOverlay() {
    if (!OrientationNotice.isPresented) return
    var showing by remember { mutableStateOf(false) }
    var answered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { showing = true }
    fun answer(lock: net.youcansing.learn2sing.settings.OrientationLock?) {
        if (answered) return
        answered = true
        showing = false
        AppScope.launch {
            delay(200)
            OrientationNotice.answer(lock)
        }
    }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(showing, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {})
        }
        AnimatedVisibility(showing, Modifier.fillMaxSize(),
            enter = fadeIn(tween(250)) + scaleIn(tween(250), initialScale = 1.08f),
            exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 1.08f)) {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), contentAlignment = Alignment.Center) {
                val shape = RoundedCornerShape(30.dp)
                Column(Modifier.widthIn(max = 360.dp).fillMaxWidth().shadow(24.dp, shape)
                    .background(if (palette.isDark) palette.cell else palette.background, shape).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.fillMaxWidth()
                        .explain(L("Unless it's locked, the app turns with your phone. The lock is also in Settings under Visuals.")),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(L("Did You Mean to Rotate?"), style = TextStyles.headline, color = palette.label, textAlign = TextAlign.Center)
                        Text(L("You can change this later in Settings."), style = TextStyles.subheadline,
                            color = palette.secondaryLabel, textAlign = TextAlign.Center)
                    }
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LockButton(false, L("Lock to Portrait"), L("Keeps the app upright, however you hold your phone."), Modifier.weight(1f)) {
                            answer(net.youcansing.learn2sing.settings.OrientationLock.Portrait)
                        }
                        LockButton(true, L("Lock to Landscape"), L("Keeps the app sideways, however you hold your phone."), Modifier.weight(1f)) {
                            answer(net.youcansing.learn2sing.settings.OrientationLock.Landscape)
                        }
                    }
                    val buttonShape = RoundedCornerShape(14.dp)
                    Box(Modifier.fillMaxWidth().background(palette.tertiaryFill, buttonShape).clickable { answer(null) }
                        .padding(vertical = 14.dp, horizontal = 12.dp)
                        .explain(L("Lets the app keep turning with your phone, without asking again.")), contentAlignment = Alignment.Center) {
                        Text(L("Don't Show Again"), style = TextStyles.headline, color = palette.label, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** A lock button: a phone upright or on its side with a padlock on its screen, and the
 *  lock's name under it. */
@Composable
private fun LockButton(landscape: Boolean, title: String, help: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.fillMaxHeight().background(palette.accent.copy(alpha = 0.15f), shape).clickable(onClick = onClick)
        .padding(vertical = 14.dp, horizontal = 6.dp).explain(help),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val accent = palette.accent
        androidx.compose.foundation.Canvas(Modifier.size(56.dp)) {
            val length = size.minDimension
            val line = maxOf(2.dp.toPx(), length * 0.05f)
            val w = if (landscape) length else length * 0.54f
            val h = if (landscape) length * 0.54f else length
            val left = (size.width - w) / 2
            val top = (size.height - h) / 2
            drawRoundRect(accent, topLeft = androidx.compose.ui.geometry.Offset(left + line / 2, top + line / 2),
                size = androidx.compose.ui.geometry.Size(w - line, h - line),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(length * 0.12f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(line))
            // The island, along the edge that is the top.
            val island = length * 0.15f
            if (landscape) drawRoundRect(accent, topLeft = androidx.compose.ui.geometry.Offset(left + line + length * 0.06f, size.height / 2 - island / 2),
                size = androidx.compose.ui.geometry.Size(line, island), cornerRadius = androidx.compose.ui.geometry.CornerRadius(line / 2))
            else drawRoundRect(accent, topLeft = androidx.compose.ui.geometry.Offset(size.width / 2 - island / 2, top + line + length * 0.06f),
                size = androidx.compose.ui.geometry.Size(island, line), cornerRadius = androidx.compose.ui.geometry.CornerRadius(line / 2))
        }
        Box(Modifier.size(0.dp))
        Text(title, style = TextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold), color = palette.accent, textAlign = TextAlign.Center)
    }
}

/**
 * The advice to sing with headphones, given once, the first time an exercise is started
 * while its sound would come out of a speaker: played out loud, the exercise reaches the
 * microphone along with the singer. Its one button puts it away for good.
 */
object HeadphonesNotice {
    const val dismissedKey = "headphonesNoticeDismissed"

    /** Whether a run started now has to wait for the advice. */
    val isDue: Boolean
        get() = Defaults.bool(dismissedKey) != true &&
            net.youcansing.learn2sing.core.MicrophonePermission.isGranted &&
            !net.youcansing.learn2sing.audio.AudioRouteManager.playsIntoHeadphones
}

/** Puts the headphones advice up; its only button puts it away for good and then calls
 *  `onDismiss`, which starts the run the tap was asking for. */
@Composable
fun HeadphonesNoticeDialog(onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = {},
        title = { Text(L("Headphones")) },
        text = { Text(L("I recommend wearing headphones in one ear, with the other free to hear yourself, so your phone's sound doesn't confuse the pitch detection.")) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                Defaults.set(HeadphonesNotice.dismissedKey, true)
                onDismiss()
            }) { Text(L("Don't Show Again")) }
        },
        properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
    )
}
