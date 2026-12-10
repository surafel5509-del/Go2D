package com.go2d.core.math

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sign
import kotlin.math.sqrt

/** Shared math helpers used across the engine. */
object MathUtils {
    const val PI = Math.PI.toFloat()
    const val TWO_PI = (Math.PI * 2.0).toFloat()
    const val HALF_PI = (Math.PI * 0.5).toFloat()
    const val DEG2RAD = (Math.PI / 180.0).toFloat()
    const val RAD2DEG = (180.0 / Math.PI).toFloat()
    const val EPSILON = 1e-6f

    fun clamp(value: Float, min: Float, max: Float): Float =
        if (value < min) min else if (value > max) max else value

    fun clamp(value: Int, min: Int, max: Int): Int =
        if (value < min) min else if (value > max) max else value

    fun clamp01(value: Float): Float = clamp(value, 0f, 1f)

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun lerpClamped(a: Float, b: Float, t: Float): Float = lerp(a, b, clamp01(t))

    fun inverseLerp(a: Float, b: Float, value: Float): Float =
        if (abs(b - a) < EPSILON) 0f else clamp01((value - a) / (b - a))

    fun remap(value: Float, inMin: Float, inMax: Float, outMin: Float, outMax: Float): Float =
        lerp(outMin, outMax, inverseLerp(inMin, inMax, value))

    /** Framerate-independent exponential smoothing factor. */
    fun damp(smoothing: Float, dt: Float): Float = 1f - kotlin.math.exp(-smoothing * dt)

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = clamp01((x - edge0) / (edge1 - edge0))
        return t * t * (3f - 2f * t)
    }

    fun smootherstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = clamp01((x - edge0) / (edge1 - edge0))
        return t * t * t * (t * (t * 6f - 15f) + 10f)
    }

    fun moveToward(current: Float, target: Float, maxDelta: Float): Float {
        val d = target - current
        return if (abs(d) <= maxDelta) target else current + sign(d) * maxDelta
    }

    fun angleMoveToward(current: Float, target: Float, maxDelta: Float): Float {
        var delta = angleDelta(current, target)
        if (abs(delta) <= maxDelta) return target
        return current + sign(delta) * maxDelta
    }

    /** Shortest signed angular difference, result in (-PI, PI]. */
    fun angleDelta(from: Float, to: Float): Float {
        var d = (to - from) % TWO_PI
        if (d > PI) d -= TWO_PI
        if (d < -PI) d += TWO_PI
        return d
    }

    fun wrapAngle(angle: Float): Float {
        var a = angle % TWO_PI
        if (a > PI) a -= TWO_PI
        if (a < -PI) a += TWO_PI
        return a
    }

    fun wrap(value: Float, min: Float, max: Float): Float {
        val range = max - min
        if (range <= 0f) return min
        var v = (value - min) % range
        if (v < 0f) v += range
        return v + min
    }

    fun degToRad(degrees: Float): Float = degrees * DEG2RAD
    fun radToDeg(radians: Float): Float = radians * RAD2DEG

    fun isPowerOfTwo(value: Int): Boolean = value > 0 && (value and (value - 1)) == 0

    fun nextPowerOfTwo(value: Int): Int {
        if (value <= 0) return 1
        var v = value - 1
        v = v or (v shr 1)
        v = v or (v shr 2)
        v = v or (v shr 4)
        v = v or (v shr 8)
        v = v or (v shr 16)
        return v + 1
    }

    fun snap(value: Float, grid: Float): Float = if (grid <= 0f) value else round(value / grid) * grid

    fun floorToInt(value: Float): Int = floor(value).toInt()
    fun ceilToInt(value: Float): Int = ceil(value).toInt()
    fun roundToInt(value: Float): Int = round(value).toInt()

    fun sign(value: Float): Float = sign(value)

    fun approx(a: Float, b: Float, epsilon: Float = EPSILON): Boolean = abs(a - b) <= epsilon

    /** Distance from point [p] to segment [a]-[b], plus the closest point. */
    fun distancePointToSegment(p: Vector2, a: Vector2, b: Vector2, outClosest: Vector2): Float {
        val abx = b.x - a.x
        val aby = b.y - a.y
        val lenSq = abx * abx + aby * aby
        if (lenSq < EPSILON) {
            outClosest.set(a)
            return p.distance(a)
        }
        var t = ((p.x - a.x) * abx + (p.y - a.y) * aby) / lenSq
        t = clamp01(t)
        outClosest.set(a.x + abx * t, a.y + aby * t)
        return p.distance(outClosest)
    }

    /** Solves ax^2 + bx + c = 0. Returns the number of real roots written to [out]. */
    fun solveQuadratic(a: Float, b: Float, c: Float, out: FloatArray): Int {
        if (abs(a) < EPSILON) {
            if (abs(b) < EPSILON) return 0
            out[0] = -c / b
            return 1
        }
        val disc = b * b - 4f * a * c
        if (disc < 0f) return 0
        if (disc < EPSILON) {
            out[0] = -b / (2f * a)
            return 1
        }
        val sqrtDisc = sqrt(disc)
        out[0] = (-b - sqrtDisc) / (2f * a)
        out[1] = (-b + sqrtDisc) / (2f * a)
        return 2
    }

    /** Cubic bezier evaluation (used by animation tangents). */
    fun cubicBezier(t: Float, p0: Float, p1: Float, p2: Float, p3: Float): Float {
        val u = 1f - t
        val tt = t * t
        val uu = u * u
        val uuu = uu * u
        val ttt = tt * t
        return uuu * p0 + 3f * uu * t * p1 + 3f * u * tt * p2 + ttt * p3
    }

    /** Derivative of the cubic bezier above. */
    fun cubicBezierDerivative(t: Float, p0: Float, p1: Float, p2: Float, p3: Float): Float {
        val u = 1f - t
        return 3f * u * u * (p1 - p0) + 6f * u * t * (p2 - p1) + 3f * t * t * (p3 - p2)
    }

    /** Greatest common divisor, used by atlas packing and texture tiling. */
    fun gcd(a: Int, b: Int): Int {
        var x = abs(a)
        var y = abs(b)
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return if (x == 0) 1 else x
    }
}
