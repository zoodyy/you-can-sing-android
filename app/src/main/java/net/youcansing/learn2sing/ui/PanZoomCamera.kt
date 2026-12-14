package net.youcansing.learn2sing.ui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// The view a drawing is seen through, moved by fingers as iOS's scroll views move theirs:
// dragged, pinched (sideways, up and down, or both, by how the fingers lie), flung on with
// the speed it was let go at, and stretched past its edges and springing back. A port of
// iOS's PanZoomCamera, which the review screen and the note editor share.

/** A point in content or screen units. */
data class PanZoomPoint(val x: Double, val y: Double)

/** Which ways something moves or zooms. */
data class PanAxes(val horizontal: Boolean, val vertical: Boolean) {
    val isEmpty: Boolean get() = !horizontal && !vertical
    val isBoth: Boolean get() = horizontal && vertical

    companion object {
        val none = PanAxes(false, false)
        val across = PanAxes(true, false)
        val down = PanAxes(false, true)
        val both = PanAxes(true, true)
    }
}

/** What the camera shows: the content point at the viewport's top left corner, and how
 *  many screen pixels a content unit takes each way. */
data class PanZoomShot(val originX: Double, val originY: Double, val zoomX: Double, val zoomY: Double) {
    /** The content point under a point of the viewport. */
    fun content(x: Double, y: Double) = PanZoomPoint(originX + x / zoomX, originY + y / zoomY)

    fun screenX(contentX: Double) = (contentX - originX) * zoomX
    fun screenY(contentY: Double) = (contentY - originY) * zoomY

    companion object {
        /** The shot at `zoom` that shows the content point `point` at the viewport point `screen`. */
        fun holding(point: PanZoomPoint, screen: PanZoomPoint, zoomX: Double, zoomY: Double) =
            PanZoomShot(point.x - screen.x / zoomX, point.y - screen.y / zoomY, zoomX, zoomY)
    }
}

/** How far the camera may zoom, and the content it may show. */
data class PanZoomLimits(val x: Dimension, val y: Dimension) {
    /**
     * One direction's limits. With a `focus` (a viewport position), the content's ends
     * may each come as far as that point, as the playhead of the review screen goes from
     * the run's first beat to its last; without one, the viewport stays on the content.
     */
    data class Dimension(
        val zoom: ClosedFloatingPointRange<Double>,
        val content: ClosedFloatingPointRange<Double>,
        val focus: Double? = null,
    ) {
        fun origins(zoom: Double, length: Double): ClosedFloatingPointRange<Double> {
            if (focus != null) return (content.start - focus / zoom)..(content.endInclusive - focus / zoom)
            return content.start..max(content.start, content.endInclusive - length / zoom)
        }
    }

    companion object {
        val none = PanZoomLimits(Dimension(1.0..1.0, 0.0..0.0), Dimension(1.0..1.0, 0.0..0.0))
    }
}

private fun Double.clampedTo(range: ClosedFloatingPointRange<Double>) =
    if (range.start > range.endInclusive) range.start else min(max(this, range.start), range.endInclusive)

class PanZoomCamera {
    /** What is shown. Reading it in a draw redraws on every move. */
    var shot by mutableStateOf(PanZoomShot(0.0, 0.0, 1.0, 1.0))
        private set
    /** Whether the scroll indicators are showing: while it moves, and a moment after. */
    var indicatorsShown by mutableStateOf(false)
        private set
    /** Set by the first `jump`: until then the camera shows nothing in particular. */
    var isPlaced = false
        private set
    var viewportWidth = 0.0
        private set
    var viewportHeight = 0.0
        private set
    var limits = PanZoomLimits.none
        private set
    /** Pixels to a point, which the speeds and distances that read as "still" are given in. */
    var density = 1.0

    val isNavigating: Boolean get() = navigation != null
    val isMoving: Boolean get() = motion != null

    // Limits

    fun origins(zoomX: Double, zoomY: Double) =
        limits.x.origins(zoomX, viewportWidth) to limits.y.origins(zoomY, viewportHeight)

    fun clamped(originX: Double, originY: Double, zoomX: Double, zoomY: Double): PanZoomPoint {
        val (xs, ys) = origins(zoomX, zoomY)
        return PanZoomPoint(originX.clampedTo(xs), originY.clampedTo(ys))
    }

    private fun clampedZoomX(zoom: Double) = zoom.clampedTo(limits.x.zoom)
    private fun clampedZoomY(zoom: Double) = zoom.clampedTo(limits.y.zoom)

    /** The viewport's size and the limits, as they are now. `shiftX/Y` moves what is shown
     *  by that much content, for content that moved under the camera. */
    fun update(width: Double, height: Double, newLimits: PanZoomLimits, shiftX: Double = 0.0, shiftY: Double = 0.0) {
        if (width == viewportWidth && height == viewportHeight && newLimits == limits && shiftX == 0.0 && shiftY == 0.0) return
        if (shiftX != 0.0 || shiftY != 0.0) {
            // Whatever the view was on its way to has moved too.
            stopMotion()
            shot = shot.copy(originX = shot.originX + shiftX, originY = shot.originY + shiftY)
            navigation?.let { it.free = it.free.copy(originX = it.free.originX + shiftX, originY = it.free.originY + shiftY) }
        }
        viewportWidth = width
        viewportHeight = height
        limits = newLimits
        settleIntoLimits()
    }

    private fun settleIntoLimits() {
        if (!isPlaced || navigation != null || viewportWidth <= 0 || viewportHeight <= 0) return
        var settled = shot
        val zx = clampedZoomX(settled.zoomX)
        val zy = clampedZoomY(settled.zoomY)
        if (zx != settled.zoomX || zy != settled.zoomY) {
            val middle = PanZoomPoint(viewportWidth / 2, viewportHeight / 2)
            settled = PanZoomShot.holding(settled.content(middle.x, middle.y), middle, zx, zy)
        }
        val origin = clamped(settled.originX, settled.originY, zx, zy)
        settled = PanZoomShot(origin.x, origin.y, zx, zy)
        if (settled == shot) return
        stopMotion()
        show(settled, indicating = false)
    }

    // Moving it from code

    /** Shows `newShot`, held within the limits, at once. */
    fun jump(to: PanZoomShot) {
        stopMotion()
        isPlaced = true
        val zx = clampedZoomX(to.zoomX)
        val zy = clampedZoomY(to.zoomY)
        val origin = clamped(to.originX, to.originY, zx, zy)
        show(PanZoomShot(origin.x, origin.y, zx, zy), indicating = false)
        // Fingers already on the view go on from wherever it was put.
        navigation?.let { hold(it.centroid, it.zoomAxes) }
    }

    /** Shows `origin` at the zoom there is, as it is, limits or not: for the editor's edge scrolling. */
    fun scroll(toX: Double, toY: Double) {
        show(shot.copy(originX = toX, originY = toY))
    }

    /** Glides sideways to `x`, held within the limits. */
    fun glide(toX: Double) {
        if (navigation != null) return
        val target = clamped(toX, shot.originY, shot.zoomX, shot.zoomY).x
        motion = Motion.Drifting(Drift.Springing(target, 0.0), Drift.Still)
        startTicking()
    }

    /** Stops whatever it was doing on its own; says whether it was doing anything. */
    fun stopMotion(): Boolean {
        val wasMoving = motion != null
        motion = null
        stopTicking()
        return wasMoving
    }

    /** Back within the limits, for a view a touch stopped short of them. */
    fun resumeSettling() {
        if (!isPlaced || navigation != null || motion != null || viewportWidth <= 0 || viewportHeight <= 0) return
        settle(PanZoomPoint(viewportWidth / 2, viewportHeight / 2), 0.0, 0.0,
            clampedZoomX(shot.zoomX), clampedZoomY(shot.zoomY))
    }

    // Fingers

    private class Navigation(var centroid: PanZoomPoint, var free: PanZoomShot, val zoomAxes: PanAxes,
                             val baseX: Double, val baseY: Double)

    private var navigation: Navigation? = null

    fun beginNavigation(centroid: PanZoomPoint, zoomAxes: PanAxes) {
        stopMotion()
        hold(centroid, zoomAxes)
    }

    /** Fingers were added or lifted: what is under them now stays under them. */
    fun rebaseNavigation(centroid: PanZoomPoint, zoomAxes: PanAxes) {
        if (navigation == null) return
        hold(centroid, zoomAxes)
    }

    private fun hold(centroid: PanZoomPoint, zoomAxes: PanAxes) {
        navigation = Navigation(centroid, unbanded(shot, centroid, zoomAxes), zoomAxes, shot.zoomX, shot.zoomY)
    }

    /** The fingers' middle is at `centroid`, and they are `scale` times as far apart as last time. */
    fun navigate(centroid: PanZoomPoint, scale: Double) {
        val navigation = navigation ?: return
        val held = navigation.free.content(navigation.centroid.x, navigation.centroid.y)
        var zx = navigation.free.zoomX
        var zy = navigation.free.zoomY
        if (navigation.zoomAxes.horizontal) zx = (zx * scale).clampedTo(freeZooms)
        if (navigation.zoomAxes.vertical) zy = (zy * scale).clampedTo(freeZooms)
        navigation.free = PanZoomShot.holding(held, centroid, zx, zy)
        navigation.centroid = centroid
        show(banded(navigation, centroid))
    }

    /** The last finger went up, moving at `velocity` (pixels a second). */
    fun endNavigation(velocityX: Double, velocityY: Double) {
        val navigation = navigation ?: return
        this.navigation = null
        val (zx, zy) = settledZoom(shot.zoomX, shot.zoomY, navigation)
        settle(navigation.centroid, velocityX, velocityY, zx, zy)
    }

    private fun settledZoom(zx: Double, zy: Double, navigation: Navigation): Pair<Double, Double> {
        if (!navigation.zoomAxes.isBoth) return clampedZoomX(zx) to clampedZoomY(zy)
        val scale = (zx / navigation.baseX).clampedTo(uniformScales(navigation.baseX, navigation.baseY))
        return clampedZoomX(navigation.baseX * scale) to clampedZoomY(navigation.baseY * scale)
    }

    /** The scales both ways can zoom by together, from `base`, and stay within their limits. */
    private fun uniformScales(baseX: Double, baseY: Double): ClosedFloatingPointRange<Double> {
        val low = max(limits.x.zoom.start / baseX, limits.y.zoom.start / baseY)
        val high = min(limits.x.zoom.endInclusive / baseX, limits.y.zoom.endInclusive / baseY)
        return min(low, high)..high
    }

    // Rubber band

    private fun banded(navigation: Navigation, centroid: PanZoomPoint): PanZoomShot {
        val (zx, zy) = bandedZoom(navigation.free.zoomX, navigation.free.zoomY, navigation.zoomAxes,
            navigation.baseX, navigation.baseY)
        val shown = PanZoomShot.holding(navigation.free.content(centroid.x, centroid.y), centroid, zx, zy)
        val (xs, ys) = origins(zx, zy)
        return PanZoomShot(banded(shown.originX, xs, zx, viewportWidth), banded(shown.originY, ys, zy, viewportHeight), zx, zy)
    }

    private fun unbanded(shown: PanZoomShot, centroid: PanZoomPoint, zoomAxes: PanAxes): PanZoomShot {
        val (xs, ys) = origins(shown.zoomX, shown.zoomY)
        val held = PanZoomShot(unbanded(shown.originX, xs, shown.zoomX, viewportWidth),
            unbanded(shown.originY, ys, shown.zoomY, viewportHeight), shown.zoomX, shown.zoomY)
        val (zx, zy) = unbandedZoom(shown.zoomX, shown.zoomY, zoomAxes)
        return PanZoomShot.holding(held.content(centroid.x, centroid.y), centroid, zx, zy)
    }

    private fun banded(value: Double, range: ClosedFloatingPointRange<Double>, zoom: Double, span: Double): Double = when {
        value < range.start -> range.start - rubberBand((range.start - value) * zoom, span) / zoom
        value > range.endInclusive -> range.endInclusive + rubberBand((value - range.endInclusive) * zoom, span) / zoom
        else -> value
    }

    private fun unbanded(value: Double, range: ClosedFloatingPointRange<Double>, zoom: Double, span: Double): Double = when {
        value < range.start -> range.start - stretch((range.start - value) * zoom, span) / zoom
        value > range.endInclusive -> range.endInclusive + stretch((value - range.endInclusive) * zoom, span) / zoom
        else -> value
    }

    private fun bandedZoom(fx: Double, fy: Double, zoomAxes: PanAxes, baseX: Double, baseY: Double): Pair<Double, Double> = when {
        zoomAxes.isBoth || zoomAxes.isEmpty -> {
            val scale = band(fx / baseX, uniformScales(baseX, baseY))
            baseX * scale to baseY * scale
        }
        zoomAxes.horizontal -> band(fx, limits.x.zoom) to baseY
        else -> baseX to band(fy, limits.y.zoom)
    }

    private fun unbandedZoom(sx: Double, sy: Double, zoomAxes: PanAxes): Pair<Double, Double> = when {
        zoomAxes.isBoth || zoomAxes.isEmpty -> {
            val scale = unband(1.0, uniformScales(sx, sy))
            sx * scale to sy * scale
        }
        zoomAxes.horizontal -> unband(sx, limits.x.zoom) to sy
        else -> sx to unband(sy, limits.y.zoom)
    }

    private fun band(zoom: Double, range: ClosedFloatingPointRange<Double>): Double = when {
        zoom > range.endInclusive -> range.endInclusive * exp(rubberBand(ln(zoom / range.endInclusive), zoomGive))
        zoom < range.start -> range.start / exp(rubberBand(ln(range.start / zoom), zoomGive))
        else -> zoom
    }

    private fun unband(zoom: Double, range: ClosedFloatingPointRange<Double>): Double = when {
        zoom > range.endInclusive -> range.endInclusive * exp(stretch(ln(zoom / range.endInclusive), zoomGive))
        zoom < range.start -> range.start / exp(stretch(ln(range.start / zoom), zoomGive))
        else -> zoom
    }

    // Motion

    private sealed class Drift {
        data object Still : Drift()
        data class Coasting(val velocity: Double) : Drift()
        data class Springing(val target: Double, val velocity: Double) : Drift()
    }

    private sealed class Motion {
        data class Drifting(val x: Drift, val y: Drift) : Motion()
        data class Rezoom(val from: PanZoomShot, val to: PanZoomShot, val anchor: PanZoomPoint,
                          val remaining: Double, val velocity: Double) : Motion()
    }

    private var motion: Motion? = null

    private fun settle(centroid: PanZoomPoint, velocityX: Double, velocityY: Double, zx: Double, zy: Double) {
        val current = shot
        if (abs(zx - current.zoomX) > current.zoomX * 0.0001 || abs(zy - current.zoomY) > current.zoomY * 0.0001) {
            val target = PanZoomShot.holding(current.content(centroid.x, centroid.y), centroid, zx, zy)
            val origin = clamped(target.originX, target.originY, zx, zy)
            motion = Motion.Rezoom(current, PanZoomShot(origin.x, origin.y, zx, zy), centroid, 1.0, 0.0)
        } else {
            val (xs, ys) = origins(current.zoomX, current.zoomY)
            val x = drift(current.originX, xs, -velocityX / current.zoomX, current.zoomX)
            val y = drift(current.originY, ys, -velocityY / current.zoomY, current.zoomY)
            motion = if (x == Drift.Still && y == Drift.Still) null else Motion.Drifting(x, y)
        }
        if (motion != null) startTicking()
    }

    private fun drift(value: Double, range: ClosedFloatingPointRange<Double>, velocity: Double, zoom: Double): Drift = when {
        value < range.start -> Drift.Springing(range.start, velocity)
        value > range.endInclusive -> Drift.Springing(range.endInclusive, velocity)
        abs(velocity) * zoom < slowestGlide * density -> Drift.Still
        else -> Drift.Coasting(velocity)
    }

    private fun step(seconds: Double) {
        when (val motion = motion ?: return) {
            is Motion.Rezoom -> {
                val (remaining, velocity) = spring(motion.remaining, motion.velocity, 0.0, seconds)
                if (abs(remaining) < 0.001 && abs(velocity) < 0.01) {
                    this.motion = null
                    show(motion.to)
                } else {
                    val progress = 1 - remaining
                    val from = motion.from
                    val to = motion.to
                    val zx = from.zoomX * (to.zoomX / from.zoomX).pow(progress)
                    val zy = from.zoomY * (to.zoomY / from.zoomY).pow(progress)
                    val start = from.content(motion.anchor.x, motion.anchor.y)
                    val end = to.content(motion.anchor.x, motion.anchor.y)
                    val held = PanZoomPoint(start.x + (end.x - start.x) * progress, start.y + (end.y - start.y) * progress)
                    this.motion = motion.copy(remaining = remaining, velocity = velocity)
                    show(PanZoomShot.holding(held, motion.anchor, zx, zy))
                }
            }
            is Motion.Drifting -> {
                val current = shot
                val (xs, ys) = origins(current.zoomX, current.zoomY)
                val (x, nextX) = advance(motion.x, current.originX, xs, current.zoomX, seconds)
                val (y, nextY) = advance(motion.y, current.originY, ys, current.zoomY, seconds)
                this.motion = if (x == Drift.Still && y == Drift.Still) null else Motion.Drifting(x, y)
                show(current.copy(originX = nextX, originY = nextY))
            }
        }
    }

    private fun advance(drift: Drift, value: Double, range: ClosedFloatingPointRange<Double>, zoom: Double,
                        seconds: Double): Pair<Drift, Double> {
        when (drift) {
            Drift.Still -> return drift to value
            is Drift.Coasting -> {
                // Exactly as far as the speed, shed at the scroll view's rate, carries it.
                val rate = ln(decelerationRate) * 1000
                val decay = exp(rate * seconds)
                val next = value + drift.velocity * (decay - 1) / rate
                val slower = drift.velocity * decay
                val after = when {
                    // Carried into an edge: past it a little, and back.
                    next < range.start -> Drift.Springing(range.start, slower)
                    next > range.endInclusive -> Drift.Springing(range.endInclusive, slower)
                    abs(slower) * zoom < 5 * density -> Drift.Still
                    else -> Drift.Coasting(slower)
                }
                return after to next
            }
            is Drift.Springing -> {
                val (position, velocity) = spring(value, drift.velocity, drift.target, seconds)
                if (abs(position - drift.target) * zoom < 0.2 * density && abs(velocity) * zoom < 5 * density) {
                    return Drift.Still to drift.target
                }
                return Drift.Springing(drift.target, velocity) to position
            }
        }
    }

    private fun show(newShot: PanZoomShot, indicating: Boolean = true) {
        if (newShot == shot) return
        shot = newShot
        if (indicating) flashIndicators()
    }

    // Ticking, once a frame while it moves on its own

    private var ticking = false
    private var lastTick: Long? = null
    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!ticking) return
            val seconds = lastTick?.let { (frameTimeNanos - it) / 1e9 } ?: (1.0 / 60)
            lastTick = frameTimeNanos
            // A hitch slows the motion down rather than jumping it.
            step(min(max(seconds, 0.0), 1.0 / 30))
            if (motion == null) stopTicking() else Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun startTicking() {
        if (ticking) return
        ticking = true
        lastTick = null
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun stopTicking() {
        if (!ticking) return
        ticking = false
        lastTick = null
        Choreographer.getInstance().removeFrameCallback(frame)
    }

    // Scroll indicators

    private val main = Handler(Looper.getMainLooper())
    private var lastMoved = 0L
    private var checkPending = false

    private fun flashIndicators() {
        lastMoved = SystemClock.uptimeMillis()
        if (!indicatorsShown) indicatorsShown = true
        if (!checkPending) checkIndicators(indicatorLingerMs)
    }

    private fun checkIndicators(delayMs: Long) {
        checkPending = true
        main.postDelayed({
            checkPending = false
            val still = SystemClock.uptimeMillis() - lastMoved
            if (still >= indicatorLingerMs - 10 && navigation == null && motion == null) {
                indicatorsShown = false
            } else {
                checkIndicators(max(50L, indicatorLingerMs - still))
            }
        }, delayMs)
    }

    companion object {
        private val freeZooms = 0.0001..10_000.0
        /** How far past a zoom limit a pinch gets, as a factor, at the most. */
        private val zoomGive = ln(1.35)
        /** The scroll view's normal deceleration, a share of the speed kept each millisecond. */
        private const val decelerationRate = 0.998
        private const val springRate = 13.0
        /** Slower than this (points a second) at the release, and it stays where it is. */
        private const val slowestGlide = 40.0
        private const val indicatorLingerMs = 500L

        /** A critically damped spring towards `target`, `seconds` on. */
        private fun spring(value: Double, velocity: Double, target: Double, seconds: Double): Pair<Double, Double> {
            val rate = springRate
            val offset = value - target
            val push = velocity + rate * offset
            val decay = exp(-rate * seconds)
            return (target + (offset + push * seconds) * decay) to ((velocity - rate * push * seconds) * decay)
        }
    }
}

/** How far a stretch of `stretch` past an edge is drawn, on a view `span` long. */
private fun rubberBand(stretch: Double, span: Double): Double {
    if (span <= 0) return 0.0
    return (1 - 1 / (stretch * 0.55 / span + 1)) * span
}

/** The stretch a view drawn `drawn` past an edge stands for: `rubberBand` the other way. */
private fun stretch(drawn: Double, span: Double): Double {
    if (span <= 0) return 0.0
    val given = min(drawn / span, 0.99)
    return (1 / (1 - given) - 1) * span / 0.55
}

/** The thin bars along the bottom and the right edge that show where the view is in the
 *  content, while it moves and a moment after. */
@Composable
fun PanZoomScrollIndicators(camera: PanZoomCamera, modifier: Modifier = Modifier) {
    val shown = camera.indicatorsShown
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 100 else 300), label = "indicators")
    Canvas(modifier.graphicsLayer { this.alpha = alpha }) {
        if (alpha <= 0f) return@Canvas
        val shot = camera.shot
        val limits = camera.limits
        val d = density
        val thickness = 3 * d
        val inset = 3 * d
        val shortest = 30 * d
        val seenW = size.width / shot.zoomX
        val seenH = size.height / shot.zoomY
        val wide = limits.x.content.endInclusive - limits.x.content.start
        val tall = limits.y.content.endInclusive - limits.y.content.start
        val across = wide > seenW + 0.5
        val down = tall > seenH + 0.5
        val colour = Color.White.copy(alpha = 0.45f)
        if (across) {
            val track = size.width - inset * 2 - (if (down) thickness + inset else 0f)
            val length = min(track, max(shortest, (track * seenW / wide).toFloat()))
            val progress = ((shot.originX - limits.x.content.start) / (wide - seenW)).coerceIn(0.0, 1.0).toFloat()
            drawRoundRect(colour, Offset(inset + (track - length) * progress, size.height - inset - thickness),
                Size(length, thickness), CornerRadius(thickness / 2))
        }
        if (down) {
            val track = size.height - inset * 2 - (if (across) thickness + inset else 0f)
            val length = min(track, max(shortest, (track * seenH / tall).toFloat()))
            val progress = ((shot.originY - limits.y.content.start) / (tall - seenH)).coerceIn(0.0, 1.0).toFloat()
            drawRoundRect(colour, Offset(size.width - inset - thickness, inset + (track - length) * progress),
                Size(thickness, length), CornerRadius(thickness / 2))
        }
    }
}

/**
 * The fingers on a drawing, for its camera: one finger drags along `oneFingerAxes` of where
 * it lands (none leaves it to the drawing's own touches), two or more drag and pinch —
 * sideways only, up and down only, or both together, by how the first two lie when they
 * land. A second finger can still take over from a first that didn't move the drawing,
 * within a quarter second or ten points of travel. The view is flung on when let go.
 *
 * `viewportOrigin` is where the camera's viewport starts within this element.
 */
fun Modifier.panZoomTouches(
    camera: PanZoomCamera,
    oneFingerAxes: (Offset) -> PanAxes,
    viewportOrigin: Offset = Offset.Zero,
    onPressBegan: (stoppedMotion: Boolean) -> Unit = {},
    onPressEnded: () -> Unit = {},
    onNavigationBegan: () -> Unit = {},
): Modifier = composed {
    val axesFor by rememberUpdatedState(oneFingerAxes)
    val origin by rememberUpdatedState(viewportOrigin)
    val pressBegan by rememberUpdatedState(onPressBegan)
    val pressEnded by rememberUpdatedState(onPressEnded)
    val navigationBegan by rememberUpdatedState(onNavigationBegan)
    pointerInput(camera) {
        val d = density
        val takeOverWindowMs = 250L
        val takeOverTravel = 10 * d
        val shortestSpread = 8 * d
        val oneWayPinchTolerance = PI / 12
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val fingers = LinkedHashMap<PointerId, Offset>()
            val ignored = HashSet<PointerId>()
            fingers[down.id] = down.position
            val landedAt = down.uptimeMillis
            val landing = down.position
            var strayed = 0f
            var axes = axesFor(landing)
            pressBegan(camera.stopMotion())
            var active = false
            var zoomAxes = PanAxes.both
            var centroid = landing
            var lastMidpoint = landing
            var lastSpread = 0f
            var path = Offset.Zero
            val samples = ArrayList<Pair<Long, Offset>>()

            fun viewport(point: Offset) = PanZoomPoint((point.x - origin.x).toDouble(), (point.y - origin.y).toDouble())
            fun midpoint(): Offset {
                if (fingers.isEmpty()) return lastMidpoint
                var x = 0f
                var y = 0f
                for (p in fingers.values) { x += p.x; y += p.y }
                return Offset(x / fingers.size, y / fingers.size)
            }
            fun spread(): Float {
                if (fingers.size < 2) return 0f
                val middle = midpoint()
                var total = 0f
                for (p in fingers.values) {
                    val dx = p.x - middle.x
                    val dy = p.y - middle.y
                    total += when {
                        zoomAxes.isBoth -> hypot(dx, dy)
                        zoomAxes.horizontal -> abs(dx)
                        else -> abs(dy)
                    }
                }
                return total / fingers.size
            }
            fun settlePinch() {
                if (fingers.size != 2) {
                    zoomAxes = PanAxes.both
                    return
                }
                val (a, b) = fingers.values.toList()
                // 0 for fingers side by side, a right angle for one above the other.
                val angle = atan2(abs(b.y - a.y).toDouble(), abs(b.x - a.x).toDouble())
                zoomAxes = when {
                    angle <= oneWayPinchTolerance -> PanAxes.across
                    angle >= PI / 2 - oneWayPinchTolerance -> PanAxes.down
                    else -> PanAxes.both
                }
            }
            fun begin(from: Offset?, time: Long) {
                settlePinch()
                val start = from ?: midpoint()
                centroid = start
                lastMidpoint = start
                lastSpread = spread()
                path = Offset.Zero
                samples.clear()
                samples += time to Offset.Zero
                active = true
                navigationBegan()
                camera.beginNavigation(viewport(start), zoomAxes)
                camera.navigate(viewport(centroid), 1.0)
            }
            fun track(time: Long) {
                val point = midpoint()
                val spread = spread()
                val dx = if (axes.horizontal) point.x - lastMidpoint.x else 0f
                val dy = if (axes.vertical) point.y - lastMidpoint.y else 0f
                centroid += Offset(dx, dy)
                path += Offset(dx, dy)
                val scale = if (fingers.size >= 2 && lastSpread >= shortestSpread && spread >= shortestSpread)
                    (spread / lastSpread).toDouble() else 1.0
                lastMidpoint = point
                lastSpread = spread
                samples += time to path
                samples.removeAll { time - it.first > 150 }
                camera.navigate(viewport(centroid), scale)
            }
            fun rebase() {
                settlePinch()
                val point = midpoint()
                centroid = point
                lastMidpoint = point
                lastSpread = spread()
                camera.rebaseNavigation(viewport(centroid), zoomAxes)
            }
            fun velocity(time: Long): Offset {
                val last = samples.lastOrNull() ?: return Offset.Zero
                if (time - last.first >= 50) return Offset.Zero
                val first = samples.firstOrNull { last.first - it.first <= 80 } ?: return Offset.Zero
                val span = (last.first - first.first) / 1000f
                if (span <= 0.01f) return Offset.Zero
                return (last.second - first.second) / span
            }

            var ended = false
            try {
                while (fingers.isNotEmpty()) {
                    val event = awaitPointerEvent()
                    val time = event.changes.maxOfOrNull { it.uptimeMillis } ?: landedAt
                    // Fingers that land
                    for (change in event.changes) {
                        if (!change.changedToDownIgnoreConsumed() || change.id in fingers || change.id in ignored) continue
                        if (!active) {
                            val mayTakeOver = !axes.isEmpty || time - landedAt <= takeOverWindowMs || strayed <= takeOverTravel
                            if (!mayTakeOver) {
                                // Too late: the first finger is the screen's, and this one plays no part.
                                ignored += change.id
                                continue
                            }
                            fingers[change.id] = change.position
                            if (fingers.size >= 2) {
                                axes = PanAxes.both
                                begin(null, time)
                            }
                        } else {
                            fingers[change.id] = change.position
                            axes = PanAxes.both
                            rebase()
                        }
                    }
                    // Fingers that move
                    var moved = false
                    for (change in event.changes) {
                        if (change.id !in fingers || !change.pressed) continue
                        if (change.positionChangedIgnoreConsumed()) moved = true
                        fingers[change.id] = change.position
                    }
                    if (moved) {
                        if (!active) {
                            val first = fingers.values.first()
                            strayed = max(strayed, (first - landing).getDistance())
                            // One finger that moves the drawing moves it from where it landed,
                            // so none of the way it has come already is lost.
                            if (fingers.size == 1 && !axes.isEmpty && strayed > 0) {
                                begin(landing, landedAt)
                                track(time)
                            }
                        } else {
                            track(time)
                        }
                    }
                    if (active) event.changes.forEach { if (it.id in fingers && it.positionChangedIgnoreConsumed()) it.consume() }
                    // Fingers that lift
                    var lifted = false
                    for (change in event.changes) {
                        if (change.id in fingers && change.changedToUpIgnoreConsumed()) {
                            fingers.remove(change.id)
                            lifted = true
                        }
                    }
                    if (lifted) {
                        if (fingers.isNotEmpty()) {
                            if (active) rebase()
                        } else {
                            if (active) {
                                val v = velocity(time)
                                camera.endNavigation(v.x.toDouble(), v.y.toDouble())
                            }
                            ended = true
                            pressEnded()
                            camera.resumeSettling()
                        }
                    }
                }
            } finally {
                if (!ended) {
                    if (active) camera.endNavigation(0.0, 0.0)
                    pressEnded()
                    camera.resumeSettling()
                }
            }
        }
    }
}
