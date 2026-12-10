package com.go2d.core.math

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mutable 2D single-precision vector.
 *
 * Mutability is deliberate: this type sits on the hot path of the engine
 * (physics integration, particle simulation, animation sampling). Callers that
 * need value semantics use [clone] or the static helpers.
 */
class Vector2(var x: Float = 0f, var y: Float = 0f) {

    inline fun set(x: Float, y: Float): Vector2 {
        this.x = x
        this.y = y
        return this
    }

    inline fun set(other: Vector2): Vector2 = set(other.x, other.y)

    inline fun setZero(): Vector2 = set(0f, 0f)

    inline fun clone(): Vector2 = Vector2(x, y)

    inline operator fun plus(other: Vector2): Vector2 = Vector2(x + other.x, y + other.y)

    inline operator fun minus(other: Vector2): Vector2 = Vector2(x - other.x, y - other.y)

    inline operator fun times(scalar: Float): Vector2 = Vector2(x * scalar, y * scalar)

    inline operator fun div(scalar: Float): Vector2 {
        val inv = if (scalar != 0f) 1f / scalar else 0f
        return Vector2(x * inv, y * inv)
    }

    inline operator fun unaryMinus(): Vector2 = Vector2(-x, -y)

    inline fun add(other: Vector2): Vector2 = set(x + other.x, y + other.y)

    inline fun add(x: Float, y: Float): Vector2 = set(this.x + x, this.y + y)

    inline fun sub(other: Vector2): Vector2 = set(x - other.x, y - other.y)

    inline fun mul(scalar: Float): Vector2 = set(x * scalar, y * scalar)

    inline fun scale(scalar: Float): Vector2 = mul(scalar)

    inline fun dot(other: Vector2): Float = x * other.x + y * other.y

    /** 2D scalar cross product (z component of the 3D cross product). */
    inline fun cross(other: Vector2): Float = x * other.y - y * other.x

    inline fun lengthSquared(): Float = x * x + y * y

    inline fun length(): Float = sqrt(lengthSquared())

    inline fun distanceSquared(other: Vector2): Float {
        val dx = x - other.x
        val dy = y - other.y
        return dx * dx + dy * dy
    }

    inline fun distance(other: Vector2): Float = sqrt(distanceSquared(other))

    /** Normalizes in place. Returns false when the vector is zero-length. */
    inline fun normalize(): Boolean {
        val len = length()
        if (len < EPSILON) {
            setZero()
            return false
        }
        val inv = 1f / len
        x *= inv
        y *= inv
        return true
    }

    inline fun normalized(): Vector2 = clone().apply { normalize() }

    /** Perpendicular (left-hand) vector. */
    inline fun perpendicular(): Vector2 = Vector2(-y, x)

    /** Rotates the vector in place by [angleRad] radians. */
    inline fun rotate(angleRad: Float): Vector2 {
        val c = cos(angleRad)
        val s = sin(angleRad)
        val nx = x * c - y * s
        val ny = x * s + y * c
        return set(nx, ny)
    }

    inline fun rotated(angleRad: Float): Vector2 = clone().rotate(angleRad)

    /** Angle of the vector in radians, in (-PI, PI]. */
    inline fun angle(): Float = atan2(y, x)

    /** Angle from this vector to [other] in radians. */
    inline fun angleTo(other: Vector2): Float {
        val d = lengthSquared() * other.lengthSquared()
        if (d < EPSILON) return 0f
        var c = dot(other) / sqrt(d)
        c = c.coerceIn(-1f, 1f)
        val sign = if (cross(other) < 0f) -1f else 1f
        return sign * acos(c)
    }

    inline fun lerp(target: Vector2, t: Float): Vector2 =
        set(x + (target.x - x) * t, y + (target.y - y) * t)

    inline fun lerpClamped(target: Vector2, t: Float): Vector2 = lerp(target, t.coerceIn(0f, 1f))

    /** Linear interpolation between two vectors without allocating. */
    inline fun interpolate(a: Vector2, b: Vector2, t: Float): Vector2 =
        set(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

    inline fun clampLength(maxLength: Float): Vector2 {
        val lenSq = lengthSquared()
        if (lenSq > maxLength * maxLength && lenSq > 0f) {
            val s = maxLength / sqrt(lenSq)
            return mul(s)
        }
        return this
    }

    inline fun reflect(normal: Vector2): Vector2 {
        val d = 2f * dot(normal)
        return set(x - d * normal.x, y - d * normal.y)
    }

    inline fun projectOn(normal: Vector2): Vector2 {
        val lenSq = normal.lengthSquared()
        if (lenSq < EPSILON) return setZero()
        val s = dot(normal) / lenSq
        return set(normal.x * s, normal.y * s)
    }

    inline fun isZero(epsilon: Float = EPSILON): Boolean = abs(x) <= epsilon && abs(y) <= epsilon

    inline fun isFinite(): Boolean = x.isFinite() && y.isFinite()

    /** Component-wise minimum / maximum. */
    inline fun min(other: Vector2): Vector2 = Vector2(min(x, other.x), min(y, other.y))
    inline fun max(other: Vector2): Vector2 = Vector2(max(x, other.x), max(y, other.y))

    inline fun abs(): Vector2 = Vector2(abs(x), abs(y))

    override fun equals(other: Any?): Boolean =
        other is Vector2 && abs(x - other.x) < EPSILON && abs(y - other.y) < EPSILON

    override fun hashCode(): Int = (x.toRawBits() * 31 + y.toRawBits())

    override fun toString(): String = "($x, $y)"

    companion object {
        const val EPSILON = 1e-6f

        val ZERO = Vector2(0f, 0f)
        val ONE = Vector2(1f, 1f)
        val UP = Vector2(0f, 1f)
        val DOWN = Vector2(0f, -1f)
        val LEFT = Vector2(-1f, 0f)
        val RIGHT = Vector2(1f, 0f)

        fun fromAngle(angleRad: Float, length: Float = 1f): Vector2 =
            Vector2(cos(angleRad) * length, sin(angleRad) * length)

        fun lerp(a: Vector2, b: Vector2, t: Float): Vector2 =
            Vector2(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

        fun distance(a: Vector2, b: Vector2): Float = a.distance(b)

        fun min(a: Vector2, b: Vector2): Vector2 = a.min(b)
        fun max(a: Vector2, b: Vector2): Vector2 = a.max(b)

        /** Determinant / 2D cross product. */
        fun cross(a: Vector2, b: Vector2): Float = a.cross(b)

        fun angleBetween(a: Vector2, b: Vector2): Float = a.angleTo(b)
    }
}
