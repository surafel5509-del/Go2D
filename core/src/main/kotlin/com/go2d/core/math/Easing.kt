package com.go2d.core.math

import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/**
 * Standard animation easing curves. All functions take and return normalized
 * time/value in 0..1 (values may overshoot outside the range for elastic/back).
 */
object Easing {
    fun linear(t: Float): Float = t

    fun quadIn(t: Float): Float = t * t
    fun quadOut(t: Float): Float = t * (2f - t)
    fun quadInOut(t: Float): Float =
        if (t < 0.5f) 2f * t * t else -1f + (4f - 2f * t) * t

    fun cubicIn(t: Float): Float = t * t * t
    fun cubicOut(t: Float): Float {
        val u = t - 1f
        return u * u * u + 1f
    }
    fun cubicInOut(t: Float): Float =
        if (t < 0.5f) 4f * t * t * t else (t - 1f) * (2f * t - 2f) * (2f * t - 2f) + 1f

    fun quartIn(t: Float): Float = t * t * t * t
    fun quartOut(t: Float): Float { val u = t - 1f; return 1f - u * u * u * u }
    fun quartInOut(t: Float): Float =
        if (t < 0.5f) 8f * t * t * t * t else 1f - 8f * (t - 1f) * (t - 1f) * (t - 1f) * (t - 1f)

    fun sineIn(t: Float): Float = 1f - cos(t * MathUtils.HALF_PI)
    fun sineOut(t: Float): Float = sin(t * MathUtils.HALF_PI)
    fun sineInOut(t: Float): Float = 0.5f * (1f - cos(MathUtils.PI * t))

    fun expoIn(t: Float): Float = if (t <= 0f) 0f else pow2(10f * (t - 1f))
    fun expoOut(t: Float): Float = if (t >= 1f) 1f else 1f - pow2(-10f * t)
    fun expoInOut(t: Float): Float = when {
        t <= 0f -> 0f
        t >= 1f -> 1f
        t < 0.5f -> 0.5f * pow2(20f * t - 10f)
        else -> 0.5f * (2f - pow2(-20f * t + 10f))
    }

    fun circularIn(t: Float): Float = 1f - kotlin.math.sqrt(1f - t * t)
    fun circularOut(t: Float): Float {
        val u = t - 1f
        return kotlin.math.sqrt(1f - u * u)
    }
    fun circularInOut(t: Float): Float = if (t < 0.5f) {
        0.5f * (1f - kotlin.math.sqrt(1f - 4f * t * t))
    } else {
        0.5f * (kotlin.math.sqrt(-(2f * t - 1f) * (2f * t - 3f) - 1f) + 1f)
    }

    fun backIn(t: Float, s: Float = 1.70158f): Float {
        val u = t - 1f
        return t * t * ((s + 1f) * u + s)
    }
    fun backOut(t: Float, s: Float = 1.70158f): Float {
        val u = t - 1f
        return 1f + (s + 1f) * u * u * u + s * u * u
    }
    fun backInOut(t: Float, s: Float = 1.70158f): Float = when {
        t < 0.5f -> backIn(t * 2f, s * 1.525f) * 0.5f
        else -> backOut(t * 2f - 1f, s * 1.525f) * 0.5f + 0.5f
    }

    fun bounceOut(t: Float): Float {
        val n1 = 7.5625f
        val d1 = 2.75f
        var u = t
        return when {
            u < 1f / d1 -> n1 * u * u
            u < 2f / d1 -> { u -= 1.5f / d1; n1 * u * u + 0.75f }
            u < 2.5f / d1 -> { u -= 2.25f / d1; n1 * u * u + 0.9375f }
            else -> { u -= 2.625f / d1; n1 * u * u + 0.984375f }
        }
    }
    fun bounceIn(t: Float): Float = 1f - bounceOut(1f - t)
    fun bounceInOut(t: Float): Float =
        if (t < 0.5f) bounceIn(t * 2f) * 0.5f else bounceOut(t * 2f - 1f) * 0.5f + 0.5f

    fun elasticIn(t: Float, amplitude: Float = 1f, period: Float = 0.3f): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        val s = period / 4f
        val u = t - 1f
        return -(amplitude * pow2(10f * u) * sin((u - s) * MathUtils.TWO_PI / period))
    }
    fun elasticOut(t: Float, amplitude: Float = 1f, period: Float = 0.3f): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        val s = period / 4f
        return amplitude * pow2(-10f * t) * sin((t - s) * MathUtils.TWO_PI / period) + 1f
    }
    fun elasticInOut(t: Float, amplitude: Float = 1f, period: Float = 0.45f): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        val s = period / 4f
        val u: Float
        return if (t < 0.5f) {
            u = t * 2f - 1f
            -0.5f * (amplitude * pow2(10f * u) * sin((u - s) * MathUtils.TWO_PI / period))
        } else {
            u = t * 2f - 1f
            amplitude * pow2(-10f * u) * sin((u - s) * MathUtils.TWO_PI / period) * 0.5f + 1f
        }
    }

    private fun pow2(exponent: Float): Float = Math.pow(2.0, exponent.toDouble()).toFloat()

    /** Applies an easing curve by name; unknown names fall back to linear. */
    fun apply(name: String, t: Float): Float {
        val k = MathUtils.clamp01(t)
        return when (name.lowercase().replace("_", "").replace("-", "")) {
            "linear" -> linear(k)
            "quadin" -> quadIn(k)
            "quadout" -> quadOut(k)
            "quadinout" -> quadInOut(k)
            "cubicin" -> cubicIn(k)
            "cubicout" -> cubicOut(k)
            "cubicinout" -> cubicInOut(k)
            "quartin" -> quartIn(k)
            "quartout" -> quartOut(k)
            "quartinout" -> quartInOut(k)
            "sinein" -> sineIn(k)
            "sineout" -> sineOut(k)
            "sineinout" -> sineInOut(k)
            "expoin" -> expoIn(k)
            "expoout" -> expoOut(k)
            "expoinout" -> expoInOut(k)
            "circularin" -> circularIn(k)
            "circularout" -> circularOut(k)
            "circularinout" -> circularInOut(k)
            "backin" -> backIn(k)
            "backout" -> backOut(k)
            "backinout" -> backInOut(k)
            "bouncein" -> bounceIn(k)
            "bounceout" -> bounceOut(k)
            "bounceinout" -> bounceInOut(k)
            "elasticin" -> elasticIn(k)
            "elasticout" -> elasticOut(k)
            "elasticinout" -> elasticInOut(k)
            else -> linear(k)
        }
    }
}
