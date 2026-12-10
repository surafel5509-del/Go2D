package io.go2d.core.math

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Shared math constants and helpers used across the engine. */
object MathUtils {
    const val PI = kotlin.math.PI
    const val TAU = PI * 2.0
    const val DEG_TO_RAD = PI / 180.0
    const val RAD_TO_DEG = 180.0 / PI
    const val EPSILON = 1e-6

    fun clamp(value: Double, min: Double, max: Double): Double =
        if (value < min) min else if (value > max) max else value

    fun clamp(value: Float, min: Float, max: Float): Float =
        if (value < min) min else if (value > max) max else value

    fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t
    fun lerp(from: Double, to: Double, t: Double): Double = from + (to - from) * t

    /** Linear interpolation between angles taking the short way around the circle. */
    fun lerpAngle(from: Float, to: Float, t: Float): Float {
        var delta = (to - from) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return from + delta * t
    }

    fun toDegrees(radians: Double): Double = radians * RAD_TO_DEG
    fun toRadians(degrees: Double): Double = degrees * DEG_TO_RAD
    fun toDegrees(radians: Float): Float = (radians * RAD_TO_DEG).toFloat()
    fun toRadians(degrees: Float): Float = (degrees * DEG_TO_RAD).toFloat()

    fun nextPowerOfTwo(value: Int): Int {
        var v = value - 1
        v = v or (v shr 1)
        v = v or (v shr 2)
        v = v or (v shr 4)
        v = v or (v shr 8)
        v = v or (v shr 16)
        return v + 1
    }

    fun isPowerOfTwo(value: Int): Boolean = value > 0 && (value and (value - 1)) == 0

    fun round(value: Float): Int = floor(value + 0.5f).toInt()

    fun approach(current: Float, target: Float, maxDelta: Float): Float = when {
        abs(target - current) <= maxDelta -> target
        target > current -> current + maxDelta
        else -> current - maxDelta
    }

    /** Exponential smoothing factor independent of frame rate (semi-implicit). */
    fun expDamp(current: Float, target: Float, lambda: Float, dt: Float): Float =
        lerp(current, target, 1f - kotlin.math.exp(-lambda * dt))

    /** Smoothly moves [current] toward [target] with critical damping. */
    fun smoothDamp(
        current: Float, target: Float, refVelocity: FloatArray,
        smoothTime: Float, maxSpeed: Float, dt: Float,
    ): Float {
        val omega = 2f / max(smoothTime, 0.0001f)
        val x = omega * dt
        val exp = 1f / (1f + x + 0.48f * x * x + 0.235f * x * x * x)
        var change = current - target
        val maxChange = maxSpeed * smoothTime
        change = clamp(change, -maxChange, maxChange)
        val target2 = current - change
        val temp = (refVelocity[0] + omega * change) * dt
        refVelocity[0] = (refVelocity[0] - omega * temp) * exp
        var output = target2 + (change + temp) * exp
        if ((target - current > 0f) == (output > target)) {
            output = target
            refVelocity[0] = (output - target) / dt
        }
        return output
    }

    fun distance(x1: Float, y1: Float, x2: Float, y2: Float): Float = hypot(x2 - x1, y2 - y1)

    fun angleBetween(x1: Float, y1: Float, x2: Float, y2: Float): Float =
        atan2((y2 - y1).toDouble(), (x2 - x1).toDouble()).toFloat()
}

/**
 * Mutable 2D vector. Go2D's math types are deliberately allocation-light:
 * they are mutated in place during gameplay to avoid per-frame GC pressure.
 */
class Vec2(var x: Float = 0f, var y: Float = 0f) {

    fun set(x: Float, y: Float): Vec2 {
        this.x = x
        this.y = y
        return this
    }

    fun set(other: Vec2): Vec2 = set(other.x, other.y)

    fun add(x: Float, y: Float): Vec2 {
        this.x += x
        this.y += y
        return this
    }

    fun add(other: Vec2): Vec2 = add(other.x, other.y)

    fun sub(x: Float, y: Float): Vec2 {
        this.x -= x
        this.y -= y
        return this
    }

    fun sub(other: Vec2): Vec2 = sub(other.x, other.y)

    fun scale(s: Float): Vec2 {
        x *= s
        y *= s
        return this
    }

    fun mulAdd(other: Vec2, s: Float): Vec2 {
        x += other.x * s
        y += other.y * s
        return this
    }

    fun dot(other: Vec2): Float = x * other.x + y * other.y
    fun dot(ox: Float, oy: Float): Float = x * ox + y * oy

    fun cross(other: Vec2): Float = x * other.y - y * other.x

    fun len(): Float = hypot(x, y)
    fun len2(): Float = x * x + y * y

    fun limit(max: Float): Vec2 {
        val len2 = len2()
        if (len2 > max * max) {
            val inv = max / sqrt(len2)
            x *= inv
            y *= inv
        }
        return this
    }

    fun nor(): Vec2 {
        val len = len()
        if (len != 0f) {
            x /= len
            y /= len
        }
        return this
    }

    fun rotate(degrees: Float): Vec2 {
        val rad = MathUtils.toRadians(degrees)
        val cos = cos(rad)
        val sin = sin(rad)
        val nx = x * cos - y * sin
        val ny = x * sin + y * cos
        x = nx
        y = ny
        return this
    }

    fun angle(): Float = MathUtils.angleBetween(0f, 0f, x, y)

    fun distanceTo(other: Vec2): Float = MathUtils.distance(x, y, other.x, other.y)
    fun distanceTo(ox: Float, oy: Float): Float = MathUtils.distance(x, y, ox, oy)

    fun lerp(target: Vec2, t: Float): Vec2 {
        x = MathUtils.lerp(x, target.x, t)
        y = MathUtils.lerp(y, target.y, t)
        return this
    }

    fun isZero(epsilon: Float = 1e-6f): Boolean =
        abs(x) <= epsilon && abs(y) <= epsilon

    fun copy(): Vec2 = Vec2(x, y)

    override fun equals(other: Any?): Boolean =
        other is Vec2 && other.x == x && other.y == y

    override fun hashCode(): Int = 31 * x.hashCode() + y.hashCode()

    override fun toString(): String = "($x, $y)"
}

/** Axis-aligned rectangle with mutable bounds. */
class Rect(
    var x: Float = 0f,
    var y: Float = 0f,
    var width: Float = 0f,
    var height: Float = 0f,
) {
    val left: Float get() = x
    val right: Float get() = x + width
    val top: Float get() = y + height
    val bottom: Float get() = y
    val centerX: Float get() = x + width / 2f
    val centerY: Float get() = y + height / 2f

    fun set(x: Float, y: Float, width: Float, height: Float): Rect {
        this.x = x
        this.y = y
        this.width = width
        this.height = height
        return this
    }

    fun set(other: Rect): Rect = set(other.x, other.y, other.width, other.height)

    fun contains(px: Float, py: Float): Boolean =
        px >= x && px <= x + width && py >= y && py <= y + height

    fun contains(other: Rect): Boolean =
        other.x >= x && other.right <= right && other.y >= y && other.top <= top

    fun overlaps(other: Rect): Boolean =
        x < other.right && right > other.x && y < other.top && top > other.y

    fun merge(other: Rect): Rect {
        val nx = min(x, other.x)
        val ny = min(y, other.y)
        val nr = max(right, other.right)
        val nt = max(top, other.top)
        return set(nx, ny, nr - nx, nt - ny)
    }

    fun grow(amount: Float): Rect = set(x - amount, y - amount, width + amount * 2, height + amount * 2)

    fun copy(): Rect = Rect(x, y, width, height)

    override fun equals(other: Any?): Boolean =
        other is Rect && other.x == x && other.y == y && other.width == width && other.height == height

    override fun hashCode(): Int {
        var result = x.hashCode()
        result = 31 * result + y.hashCode()
        result = 31 * result + width.hashCode()
        result = 31 * result + height.hashCode()
        return result
    }

    override fun toString(): String = "Rect($x, $y, $width x $height)"
}

/** 2D camera state (position, zoom, rotation) with smooth-follow helpers. */
class Camera2D {
    val position = Vec2()
    var zoom: Float = 1f
    var rotationDegrees: Float = 0f

    /** Half-extent of the visible world rectangle at zoom = 1. */
    var viewportWidth: Float = 16f
    var viewportHeight: Float = 9f

    val visibleWidth: Float get() = viewportWidth * zoom
    val visibleHeight: Float get() = viewportHeight * zoom

    val left: Float get() = position.x - visibleWidth / 2f
    val right: Float get() = position.x + visibleWidth / 2f
    val bottom: Float get() = position.y - visibleHeight / 2f
    val top: Float get() = position.y + visibleHeight / 2f

    fun lookAt(x: Float, y: Float) {
        position.set(x, y)
    }

    /** Snaps the camera so world pixels stay crisp when zoom is an integer. */
    fun snapToPixels(pixelsPerUnit: Float = 32f) {
        val unit = zoom * pixelsPerUnit
        if (unit > 0f) {
            position.x = MathUtils.round(position.x * unit) / unit
            position.y = MathUtils.round(position.y * unit) / unit
        }
    }

    fun isVisible(x: Float, y: Float, margin: Float = 0f): Boolean =
        x >= left - margin && x <= right + margin && y >= bottom - margin && y <= top + margin

    fun isVisible(rect: Rect, margin: Float = 0f): Boolean =
        rect.right >= left - margin && rect.x <= right + margin &&
            rect.top >= bottom - margin && rect.y <= top + margin

    /** Moves the camera toward [target] using frame-rate independent smoothing. */
    fun follow(targetX: Float, targetY: Float, smoothing: Float, dt: Float) {
        if (smoothing <= 0f) {
            position.set(targetX, targetY)
        } else {
            val t = 1f - kotlin.math.exp(-smoothing * dt)
            position.x = MathUtils.lerp(position.x, targetX, t)
            position.y = MathUtils.lerp(position.y, targetY, t)
        }
    }
}

/** Easing functions used by animation, UI transitions and camera moves. */
object Easing {
    fun linear(t: Float): Float = t

    fun easeInQuad(t: Float): Float = t * t
    fun easeOutQuad(t: Float): Float = t * (2f - t)
    fun easeInOutQuad(t: Float): Float =
        if (t < 0.5f) 2f * t * t else -1f + (4f - 2f) * t

    fun easeInCubic(t: Float): Float = t * t * t
    fun easeOutCubic(t: Float): Float {
        val u = t - 1f
        return u * u * u + 1f
    }
    fun easeInOutCubic(t: Float): Float =
        if (t < 0.5f) 4f * t * t * t else (t - 1f) * (2f * t - 2f) * (2f * t - 2f) + 1f

    fun easeInQuart(t: Float): Float = t * t * t * t
    fun easeOutQuart(t: Float): Float {
        val u = t - 1f
        return 1f - u * u * u * u
    }

    fun easeOutSine(t: Float): Float = kotlin.math.sin(t * (MathUtils.PI / 2.0)).toFloat()
    fun easeInSine(t: Float): Float = 1f - kotlin.math.cos(t * (MathUtils.PI / 2.0)).toFloat()
    fun easeInOutSine(t: Float): Float =
        (-0.5f * (kotlin.math.cos(MathUtils.PI * t) - 1f)).toFloat()

    fun easeOutExpo(t: Float): Float =
        if (t >= 1f) 1f else 1f - 2f.pow(-10f * t)

    fun easeInExpo(t: Float): Float = if (t <= 0f) 0f else 2f.pow(10f * (t - 1f))

    fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        return 1f + c3 * (t - 1f).pow(3) + c1 * (t - 1f).pow(2)
    }

    fun easeInBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        return c3 * t * t * t - c1 * t * t
    }

    fun easeOutElastic(t: Float): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        val c4 = ((2f * MathUtils.PI) / 3f).toFloat()
        return 2f.pow(-10f * t) * kotlin.math.sin((t * 10f - 0.75f) * c4) + 1f
    }

    fun easeOutBounce(t: Float): Float {
        val n1 = 7.5625f
        val d1 = 2.75f
        var tt = t
        return when {
            tt < 1f / d1 -> n1 * tt * tt
            tt < 2f / d1 -> { tt -= 1.5f / d1; n1 * tt * tt + 0.75f }
            tt < 2.5f / d1 -> { tt -= 2.25f / d1; n1 * tt * tt + 0.9375f }
            else -> { tt -= 2.625f / d1; n1 * tt * tt + 0.984375f }
        }
    }

    fun easeInOutExpo(t: Float): Float = when {
        t <= 0f -> 0f
        t >= 1f -> 1f
        t < 0.5f -> 2f.pow(20f * t - 10f) / 2f
        else -> (2f - 2f.pow(-20f * t + 10f)) / 2f
    }

    /** Named lookup used by the animation editor. */
    fun byName(name: String): (Float) -> Float = when (name) {
        "linear" -> ::linear
        "easeInQuad" -> ::easeInQuad
        "easeOutQuad" -> ::easeOutQuad
        "easeInOutQuad" -> ::easeInOutQuad
        "easeInCubic" -> ::easeInCubic
        "easeOutCubic" -> ::easeOutCubic
        "easeInOutCubic" -> ::easeInOutCubic
        "easeInQuart" -> ::easeInQuart
        "easeOutQuart" -> ::easeOutQuart
        "easeInSine" -> ::easeInSine
        "easeOutSine" -> ::easeOutSine
        "easeInOutSine" -> ::easeInOutSine
        "easeInExpo" -> ::easeInExpo
        "easeOutExpo" -> ::easeOutExpo
        "easeInOutExpo" -> ::easeInOutExpo
        "easeInBack" -> ::easeInBack
        "easeOutBack" -> ::easeOutBack
        "easeOutElastic" -> ::easeOutElastic
        "easeOutBounce" -> ::easeOutBounce
        else -> ::linear
    }

    val NAMES: List<String> = listOf(
        "linear",
        "easeInQuad", "easeOutQuad", "easeInOutQuad",
        "easeInCubic", "easeOutCubic", "easeInOutCubic",
        "easeInQuart", "easeOutQuart",
        "easeInSine", "easeOutSine", "easeInOutSine",
        "easeInExpo", "easeOutExpo", "easeInOutExpo",
        "easeInBack", "easeOutBack", "easeOutElastic", "easeOutBounce",
    )
}

/** Color in RGBA with float components in [0, 1]. */
class ColorF(
    var r: Float = 1f,
    var g: Float = 1f,
    var b: Float = 1f,
    var a: Float = 1f,
) {
    fun set(r: Float, g: Float, b: Float, a: Float = 1f): ColorF {
        this.r = r
        this.g = g
        this.b = b
        this.a = a
        return this
    }

    fun set(other: ColorF): ColorF = set(other.r, other.g, other.b, other.a)

    /** Parses #RGB, #RRGGBB or #RRGGBBAA hex strings. */
    fun setHex(hex: String): ColorF {
        var s = hex.removePrefix("#")
        if (s.length == 3) s = s.map { "$it$it" }.joinToString("")
        val value = s.toLong(16)
        return when (s.length) {
            6 -> set(
                ((value shr 16) and 0xFF) / 255f,
                ((value shr 8) and 0xFF) / 255f,
                (value and 0xFF) / 255f,
                1f,
            )
            8 -> set(
                ((value shr 24) and 0xFF) / 255f,
                ((value shr 16) and 0xFF) / 255f,
                ((value shr 8) and 0xFF) / 255f,
                (value and 0xFF) / 255f,
            )
            else -> throw IllegalArgumentException("Invalid hex color: $hex")
        }
    }

    fun toHex(includeAlpha: Boolean = false): String {
        fun c(v: Float): Int = (MathUtils.clamp(v, 0f, 1f) * 255f).roundToInt()
        return if (includeAlpha) {
            String.format("#%02X%02X%02X%02X", c(r), c(g), c(b), c(a))
        } else {
            String.format("#%02X%02X%02X", c(r), c(g), c(b))
        }
    }

    fun mul(other: ColorF): ColorF {
        r *= other.r
        g *= other.g
        b *= other.b
        a *= other.a
        return this
    }

    fun copy(): ColorF = ColorF(r, g, b, a)

    override fun equals(other: Any?): Boolean =
        other is ColorF && other.r == r && other.g == g && other.b == b && other.a == a

    override fun hashCode(): Int {
        var result = r.hashCode()
        result = 31 * result + g.hashCode()
        result = 31 * result + b.hashCode()
        result = 31 * result + a.hashCode()
        return result
    }

    override fun toString(): String = "rgba($r, $g, $b, $a)"

    companion object {
        val WHITE = ColorF(1f, 1f, 1f, 1f)
        val BLACK = ColorF(0f, 0f, 0f, 1f)
        val RED = ColorF(1f, 0f, 0f, 1f)
        val GREEN = ColorF(0f, 1f, 0f, 1f)
        val BLUE = ColorF(0f, 0f, 1f, 1f)
        val YELLOW = ColorF(1f, 1f, 0f, 1f)
        val MAGENTA = ColorF(1f, 0f, 1f, 1f)
        val CYAN = ColorF(0f, 1f, 1f, 1f)
        val TRANSPARENT = ColorF(0f, 0f, 0f, 0f)
    }
}

/** Linear interpolation helpers for common numeric containers. */
object Interpolation {
    fun floatArray(from: FloatArray, to: FloatArray, t: Float, out: FloatArray): FloatArray {
        for (i in from.indices) out[i] = MathUtils.lerp(from[i], to[i], t)
        return out
    }
}
