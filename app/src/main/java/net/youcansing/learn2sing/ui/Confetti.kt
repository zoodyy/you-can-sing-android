package net.youcansing.learn2sing.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * The confetti a personal record or a perfect score bursts into, over everything the app
 * shows, as iOS's: a flash and a ring where the number landed, then a few hundred pieces
 * thrown up and out that tumble and sway down off the bottom of the screen.
 */
object Confetti {
    internal val bursts = mutableStateListOf<ConfettiBurst>()
    /** Where the overlay sits in the window, and how big it is, in pixels. */
    internal var stage = Rect.Zero
    internal var density = 1f

    /** Bursts from `source` (in window pixels): gold among the colours for a perfect score. */
    fun burst(source: Rect, perfect: Boolean, flash: Color) {
        if (!ValueAnimator.areAnimatorsEnabled() || stage.width <= 0 || stage.height <= 0) return
        val d = density
        val local = source.translate(-stage.left, -stage.top)
        val origin = if (local.isEmpty) Offset(stage.width / 2 / d, stage.height * 0.3f / d)
        else Offset(local.center.x / d, local.center.y / d)
        val floor = max(stage.width, stage.height) / d
        bursts += ConfettiBurst(origin, Size(local.width / d, local.height / d), perfect, flash, floor.toDouble())
    }
}

/** Draws the bursts under way. Put over everything else, filling the window. */
@Composable
fun ConfettiOverlay() {
    val density = LocalDensity.current.density
    var frame by remember { mutableLongStateOf(0L) }
    val active = Confetti.bursts.isNotEmpty()
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (Confetti.bursts.isNotEmpty()) {
            withFrameNanos { now ->
                frame = now
                Confetti.bursts.removeAll { (now - it.start) / 1e9 > it.lifetime }
            }
        }
    }
    Canvas(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                val p = it.positionInWindow()
                Confetti.stage = Rect(p.x, p.y, p.x + it.size.width, p.y + it.size.height)
                Confetti.density = density
            }
    ) {
        if (!active) return@Canvas
        val now = frame
        val d = density
        val stageSize = Size(size.width / d, size.height / d)
        for (burst in Confetti.bursts) {
            val age = (now - burst.start) / 1e9
            val origin = Offset(burst.origin.x * d, burst.origin.y * d)
            burst.flash(age)?.let { flash ->
                drawCircle(
                    Brush.radialGradient(listOf(burst.flash.copy(alpha = flash.glowOpacity.toFloat()), burst.flash.copy(alpha = 0f)),
                        center = origin, radius = (flash.glowRadius * d).toFloat()),
                    radius = (flash.glowRadius * d).toFloat(), center = origin,
                )
                drawCircle(burst.flash.copy(alpha = flash.ringOpacity.toFloat()), radius = (flash.ringRadius * d).toFloat(),
                    center = origin, style = Stroke(width = (flash.ringWidth * d).toFloat()))
            }
            for (piece in burst.pieces) {
                if (age <= piece.delay) continue
                val pose = piece.pose(age - piece.delay, stageSize) ?: continue
                withTransform({
                    translate((pose.x * d).toFloat(), (pose.y * d).toFloat())
                    rotate((pose.angle * 180 / PI).toFloat(), pivot = Offset.Zero)
                    scale(1f, pose.narrowing.toFloat(), pivot = Offset.Zero)
                }) {
                    val w = (piece.width * d).toFloat()
                    val h = (piece.height * d).toFloat()
                    drawRoundRect(if (pose.showsFront) piece.front else piece.back, Offset(-w / 2, -h / 2), Size(w, h),
                        CornerRadius((piece.cornerRadius * d).toFloat()))
                }
            }
        }
    }
}

/** One burst: where it came from, its pieces, and how long until the last has fallen. */
class ConfettiBurst(val origin: Offset, spread: Size, perfect: Boolean, val flash: Color, floor: Double) {
    val id: UUID = UUID.randomUUID()
    val start = System.nanoTime()
    val pieces: List<ConfettiPiece>
    val lifetime: Double

    init {
        val count = if (perfect) 360 else 260
        val random = Random.Default
        pieces = List(count) {
            val gold = perfect && random.nextDouble() < 0.55
            val colours = if (gold) ConfettiPiece.gold else ConfettiPiece.rainbow
            ConfettiPiece.thrown(origin, spread, colours[random.nextInt(colours.size)], random)
        }.sortedBy { it.depth }
        lifetime = (pieces.maxOfOrNull { it.delay + it.timeToPass(floor) } ?: 0.0) + 0.1
    }

    class Flash(val glowRadius: Double, val glowOpacity: Double, val ringRadius: Double, val ringWidth: Double, val ringOpacity: Double)

    /** The flash and ring of the first half second, or null after it. */
    fun flash(age: Double): Flash? {
        val duration = 0.5
        if (age < 0 || age >= duration) return null
        val progress = age / duration
        val spread = 1 - (1 - progress).pow(3)
        val fade = (1 - progress) * (1 - progress)
        return Flash(40 + 120 * spread, 0.35 * fade, 24 + 230 * spread, 2 + 12 * (1 - progress), 0.6 * fade)
    }
}

/** A piece of confetti, in points: thrown with a speed and spin, slowed by the air, then
 *  falling at its own pace, swaying and tumbling (which flashes its paler back). */
class ConfettiPiece(
    val width: Double, val height: Double, val cornerRadius: Double, private val reach: Double, val depth: Double,
    val front: Color, val back: Color, val delay: Double,
    private val startX: Double, private val startY: Double, private val dx: Double, private val dy: Double,
    private val drag: Double, private val fallSpeed: Double,
    private val sway: Double, private val swayRate: Double, private val swayPhase: Double,
    private val spin: Double, private val spinKick: Double, private val spinPhase: Double,
    private val tumble: Double, private val tumbleKick: Double, private val tumblePhase: Double,
) {
    class Pose(val x: Double, val y: Double, val angle: Double, val narrowing: Double, val showsFront: Boolean)

    private fun carried(t: Double) = (1 - exp(-drag * t)) / drag
    private fun height(t: Double) = startY + fallSpeed * t + (dy - fallSpeed) * carried(t)

    /** When the piece has fallen past `floor`. */
    fun timeToPass(floor: Double): Double {
        var t = 0.0
        while (t < 20 && height(t) - reach <= floor) t += 0.05
        return t
    }

    fun pose(t: Double, size: Size): Pose? {
        val y = height(t)
        if (y - reach >= size.height) return null
        val carried = carried(t)
        val slowed = 1 - exp(-drag * t)
        val x = startX + dx * carried + sway * sin(swayRate * t + swayPhase) * slowed
        if (x + reach <= 0 || x - reach >= size.width || y + reach <= 0) return null
        val facing = cos(tumblePhase + tumble * t + tumbleKick * carried)
        return Pose(x, y, spinPhase + spin * t + spinKick * carried, max(abs(facing), 0.08), facing >= 0)
    }

    companion object {
        /** Hue, saturation, brightness. */
        val rainbow = listOf(
            Triple(0.969, 0.82, 1.00), Triple(0.097, 1.00, 1.00), Triple(0.133, 1.00, 1.00),
            Triple(0.375, 0.74, 0.78), Triple(0.492, 1.00, 0.78), Triple(0.553, 0.78, 0.90),
            Triple(0.587, 1.00, 1.00), Triple(0.669, 0.60, 0.84), Triple(0.778, 0.63, 0.87),
        )
        val gold = listOf(
            Triple(0.142, 0.96, 1.00), Triple(0.128, 1.00, 1.00), Triple(0.103, 0.86, 0.96), Triple(0.135, 0.50, 1.00),
        )

        fun thrown(origin: Offset, spread: Size, colour: Triple<Double, Double, Double>, random: Random): ConfettiPiece {
            fun any(from: Double, to: Double) = from + random.nextDouble() * (to - from)
            val depth = any(0.0, 1.0)
            val scale = 0.7 + 0.55 * depth
            val width: Double
            val height: Double
            val cornerRadius: Double
            val reach: Double
            val sinks: Double
            val shape = any(0.0, 1.0)
            when {
                shape < 0.6 -> {
                    width = any(9.0, 12.0) * scale; height = any(5.5, 7.0) * scale
                    cornerRadius = 1.2; reach = width / 2; sinks = 1.0
                }
                shape < 0.82 -> {
                    width = any(3.0, 4.0) * scale; height = any(12.0, 16.0) * scale
                    cornerRadius = 1.0; reach = height / 2; sinks = 1.12
                }
                else -> {
                    val d = any(6.5, 8.5) * scale
                    width = d; height = d; cornerRadius = d / 2; reach = d / 2; sinks = 1.22
                }
            }
            val angle = any(-PI, PI)
            val speed = (350 + 1100 * any(0.0, 1.0).pow(0.6)) * (0.75 + 0.35 * depth)
            val lift = 380.0
            val shade = 0.82 + 0.18 * depth
            val (hue, saturation, brightness) = colour
            fun either() = if (random.nextBoolean()) 1.0 else -1.0
            fun color(b: Double) = Color.hsv((hue * 360).toFloat(), saturation.toFloat(), b.coerceIn(0.0, 1.0).toFloat())
            return ConfettiPiece(
                width = width, height = height, cornerRadius = cornerRadius, reach = reach, depth = depth,
                front = color(brightness * shade), back = color(brightness * shade * 0.7),
                delay = any(0.0, 1.0).pow(2) * 0.08,
                startX = origin.x + any(-0.35, 0.35) * spread.width, startY = origin.y + any(-0.2, 0.2) * spread.height,
                dx = cos(angle) * speed, dy = sin(angle) * speed - lift,
                drag = any(2.4, 3.4), fallSpeed = (210 + 150 * depth) * sinks,
                sway = any(6.0, 18.0), swayRate = any(2.5, 5.5), swayPhase = any(0.0, 2 * PI),
                spin = any(0.8, 3.0) * either(), spinKick = any(4.0, 14.0) * either(), spinPhase = any(0.0, 2 * PI),
                tumble = any(3.5, 10.0), tumbleKick = any(6.0, 18.0), tumblePhase = any(0.0, 2 * PI),
            )
        }
    }
}
