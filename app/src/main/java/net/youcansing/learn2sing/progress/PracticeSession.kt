package net.youcansing.learn2sing.progress

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import java.lang.ref.WeakReference

/**
 * What one run adds to the time spent singing. A run played through to the end counts
 * for its full length. One left before that, or still going as the app is closed, counts
 * for as much of it as was played: for the place it had got to, which leaves out pauses
 * and time away from the app just as the full length does.
 *
 * Can be filed as often as anything gives a reason to. Each time adds only what has been
 * played since the last, so a run is never counted for more than it was.
 */
class RunTime {
    /** How far into the run the singer has got, in seconds. null while there is no run to
     *  count: before the first, once one has finished, and for good where the run is a
     *  measurement rather than practice (the delay tests, the try-out). */
    private var position: (() -> Double)? = null

    /** The whole seconds of the run already filed. */
    private var filed = 0

    val isCounted: Boolean get() = position != null

    /** A run starts. */
    fun begin(position: () -> Double) {
        // A run started over without having been left.
        fileSoFar()
        this.position = position
        filed = 0
    }

    /** Files what has been played of the run so far, if one is being counted. */
    fun fileSoFar() {
        val position = position ?: return
        file(position())
    }

    /** The run has played through to the end, and is filed for all of it. */
    fun finish(duration: Double) {
        if (!isCounted) return
        file(duration)
        position = null
    }

    private fun file(played: Double) {
        val seconds = PracticeLog.filedSeconds(played)
        if (seconds <= filed) return
        PracticeLog.add(seconds - filed, PracticeLog.Part.Singing)
        filed = seconds
    }
}

/**
 * Counts time, but only while the singer is active: for `span` after the last sign of
 * them. Worked out from the clock whenever something happens, so the count stops by itself
 * where the last sign runs out however late that is noticed.
 */
class ActiveTime {
    companion object {
        /** How long a sign of the singer lasts. The next one within it starts it over. */
        const val span = 20.0
    }

    var seconds = 0.0
        private set
    var isRunning = false
        private set
    private var activeUntil = 0.0
    private var countedTo = 0.0

    fun copy(): ActiveTime = ActiveTime().also {
        it.seconds = seconds; it.isRunning = isRunning; it.activeUntil = activeUntil; it.countedTo = countedTo
    }

    fun catchUp(now: Double) {
        if (isRunning) seconds += maxOf(0.0, minOf(now, activeUntil) - countedTo)
        countedTo = maxOf(countedTo, now)
    }

    fun stayActive(now: Double) {
        catchUp(now)
        activeUntil = now + span
    }

    fun setRunning(running: Boolean, now: Double) {
        catchUp(now)
        isRunning = running
    }

    fun takeWholeSeconds(): Int {
        val whole = seconds.toInt()
        seconds -= whole
        return whole
    }

    fun dropCount() {
        seconds = 0.0
    }
}

/**
 * Times what a session spends on the screens around its runs, which "Time Spent Singing"
 * adds to the time spent singing (see `PracticeLog.Part`): an exercise's intro screen,
 * the score screen a run ends on, and the review opened from there — the screens marked
 * with `CountsAsPractice`.
 *
 * It starts with the first run of the session, and only counts while the singer is
 * active, which they are for 20 seconds after touching one of these screens and after
 * coming to one from another screen. While a run is on screen nothing is counted here:
 * that time is the run's own (see `RunTime`). A session ends with the app being closed,
 * or with more than `timeout` in the background.
 *
 * Only the total is kept, held in memory and filed once a run is over, once the last of
 * these screens has gone, and as the app goes to the background — never as a run starts.
 */
object PracticeSession {
    /** How long the app may have been in the background and still come back to the
     *  session it was left in, in milliseconds. */
    private const val timeoutMs = 30 * 60 * 1000L

    private val time = ActiveTime()
    private var hasStartedRun = false
    private val screens = ArrayList<WeakReference<Any>>()
    private val runs = ArrayList<WeakReference<RunTime>>()
    private var leftAt: Long? = null

    /** Seconds since the device started, less what it spent asleep. */
    private val now: Double get() = SystemClock.uptimeMillis() / 1000.0

    private fun liveScreens(): List<Any> { screens.removeAll { it.get() == null }; return screens.mapNotNull { it.get() } }
    private fun liveRuns(): List<RunTime> { runs.removeAll { it.get() == null }; return runs.mapNotNull { it.get() } }

    /** What has been counted and not been filed yet. */
    val unfiledSeconds: Int
        get() {
            val copy = time.copy()
            copy.catchUp(now)
            return copy.seconds.toInt()
        }

    // Screens

    fun screenAppeared(screen: Any) {
        endSessionIfLeftTooLong()
        if (liveScreens().none { it === screen }) screens += WeakReference(screen)
        stayActive()
    }

    fun screenDisappeared(screen: Any) {
        screens.removeAll { it.get() === screen || it.get() == null }
        update()
        if (liveScreens().isEmpty() && liveRuns().isEmpty()) file()
    }

    /** The singer touched a counted screen. */
    fun touched() {
        if (!time.isRunning) return
        time.stayActive(now)
    }

    // Runs

    fun runAppeared(run: RunTime) {
        endSessionIfLeftTooLong()
        if (run.isCounted) hasStartedRun = true
        if (liveRuns().none { it === run }) runs += WeakReference(run)
        update()
    }

    fun runFinished(run: RunTime, duration: Double) {
        run.finish(duration)
        file()
    }

    fun runDisappeared(run: RunTime) {
        run.fileSoFar()
        runs.removeAll { it.get() === run || it.get() == null }
        stayActive()
        file()
    }

    // The app

    /** Files everything there is, before the backup is sent: the app may never come back
     *  to the front to do it. */
    fun appDidEnterBackground() {
        liveRuns().forEach { it.fileSoFar() }
        file()
        leftAt = System.currentTimeMillis()
        update()
    }

    fun appDidBecomeActive() {
        endSessionIfLeftTooLong()
        update()
    }

    private fun endSessionIfLeftTooLong() {
        val left = leftAt ?: return
        leftAt = null
        if (System.currentTimeMillis() - left <= timeoutMs) return
        hasStartedRun = liveRuns().any { it.isCounted }
    }

    private fun stayActive() {
        time.stayActive(now)
        update()
    }

    private fun update() {
        time.setRunning(hasStartedRun && leftAt == null && liveRuns().isEmpty() && liveScreens().isNotEmpty(), now)
    }

    private fun file() {
        time.catchUp(now)
        PracticeLog.add(time.takeWholeSeconds(), PracticeLog.Part.NonPlayback)
    }

    /** Forgets what hasn't been filed, along with the log it would have gone into. */
    fun dropUnfiled() {
        time.catchUp(now)
        time.dropCount()
    }

    /** "Delete Everything": the session starts over too, as on a new install. */
    fun forget() {
        dropUnfiled()
        hasStartedRun = false
        update()
    }
}

/**
 * Counts the time spent on this screen, while the singer is active on it, towards the
 * Home tab's "Time Spent Singing" (see `PracticeSession`). `subject` is what the screen
 * shows: another one is another screen, even where Compose keeps the same composable.
 * Returns the modifier that hears the screen's touches without taking part in them.
 */
@Composable
fun countsAsPractice(subject: Any?, counts: Boolean = true): Modifier {
    if (!counts) return Modifier
    val screen = remember { Any() }
    DisposableEffect(screen) {
        PracticeSession.screenAppeared(screen)
        onDispose { PracticeSession.screenDisappeared(screen) }
    }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(subject) {
        if (first[0]) first[0] = false else PracticeSession.screenAppeared(screen)
    }
    return Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial)
                PracticeSession.touched()
            }
        }
    }
}
