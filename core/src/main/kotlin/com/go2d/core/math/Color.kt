package com.go2d.core.math

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * RGBA color stored as normalized floats (0..1). Conversion helpers cover the
 * Android ARGB integer representation as well as HSV.
 */
class Color(
    var r: Float = 1f,
    var g: Float = 1f,
    var b: Float = 1f,
    var a: Float = 1f
) {

    fun set(r: Float, g: Float, b: Float, a: Float = 1f): Color {
        this.r = r; this.g = g; this.b = b; this.a = a
        return this
    }

    fun set(other: Color): Color = set(other.r, other.g, other.b, other.a)

    fun setNormalized(r: Float, g: Float, b: Float, a: Float = 1f): Color {
        this.r = MathUtils.clamp01(r)
        this.g = MathUtils.clamp01(g)
        this.b = MathUtils.clamp01(b)
        this.a = MathUtils.clamp01(a)
        return this
    }

    fun clone(): Color = Color(r, g, b, a)

    fun mul(scalar: Float): Color = Color(r * scalar, g * scalar, b * scalar, a)

    fun mul(other: Color): Color = Color(r * other.r, g * other.g, b * other.b, a * other.a)

    fun add(other: Color): Color = Color(r + other.r, g + other.g, b + other.b, a)

    fun lerp(target: Color, t: Float): Color {
        val k = MathUtils.clamp01(t)
        r += (target.r - r) * k
        g += (target.g - g) * k
        b += (target.b - b) * k
        a += (target.a - a) * k
        return this
    }

    fun premultiplied(): Color = Color(r * a, g * a, b * a, a)

    /** Packs to Android ARGB (alpha in the high byte). */
    fun toArgb(): Int {
        val ai = (a * 255f + 0.5f).toInt().coerceIn(0, 255)
        val ri = (r * 255f + 0.5f).toInt().coerceIn(0, 255)
        val gi = (g * 255f + 0.5f).toInt().coerceIn(0, 255)
        val bi = (b * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (ai shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    fun toRgbaInt(): Int {
        val ri = (r * 255f + 0.5f).toInt().coerceIn(0, 255)
        val gi = (g * 255f + 0.5f).toInt().coerceIn(0, 255)
        val bi = (b * 255f + 0.5f).toInt().coerceIn(0, 255)
        val ai = (a * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (ri shl 24) or (gi shl 16) or (bi shl 8) or ai
    }

    fun brightness(): Float = 0.299f * r + 0.587f * g + 0.114f * b

    fun grayscale(): Color {
        val l = brightness()
        return set(l, l, l, a)
    }

    fun inverted(): Color = Color(1f - r, 1f - g, 1f - b, a)

    fun toHsv(out: FloatArray): FloatArray {
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val delta = mx - mn
        val h = when {
            delta < 1e-6f -> 0f
            mx == r -> MathUtils.wrap((g - b) / delta, 0f, 6f) / 6f
            mx == g -> ((b - r) / delta + 2f) / 6f
            else -> ((r - g) / delta + 4f) / 6f
        }
        val s = if (mx <= 0f) 0f else delta / mx
        out[0] = h; out[1] = s; out[2] = mx
        return out
    }

    companion object {
        val WHITE = Color(1f, 1f, 1f, 1f)
        val BLACK = Color(0f, 0f, 0f, 1f)
        val TRANSPARENT = Color(0f, 0f, 0f, 0f)
        val RED = Color(1f, 0f, 0f, 1f)
        val GREEN = Color(0f, 1f, 0f, 1f)
        val BLUE = Color(0f, 0f, 1f, 1f)
        val CYAN = Color(0f, 1f, 1f, 1f)
        val MAGENTA = Color(1f, 0f, 1f, 1f)
        val YELLOW = Color(1f, 1f, 0f, 1f)
        val GRAY = Color(0.5f, 0.5f, 0.5f, 1f)
        val LIGHT_GRAY = Color(0.75f, 0.75f, 0.75f, 1f)
        val DARK_GRAY = Color(0.25f, 0.25f, 0.25f, 1f)
        val CLEAR = Color(0f, 0f, 0f, 0f)

        fun fromArgb(argb: Int): Color {
            val a = ((argb ushr 24) and 0xFF) / 255f
            val r = ((argb shr 16) and 0xFF) / 255f
            val g = ((argb shr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            return Color(r, g, b, a)
        }

        fun fromRgbaInt(rgba: Int): Color {
            val r = ((rgba shr 24) and 0xFF) / 255f
            val g = ((rgba shr 16) and 0xFF) / 255f
            val b = ((rgba shr 8) and 0xFF) / 255f
            val a = (rgba and 0xFF) / 255f
            return Color(r, g, b, a)
        }

        fun fromHsv(h: Float, s: Float, v: Float, a: Float = 1f): Color {
            val hh = MathUtils.wrap(h, 0f, 1f) * 6f
            val i = hh.toInt()
            val f = hh - i
            val p = v * (1f - s)
            val q = v * (1f - s * f)
            val t = v * (1f - s * (1f - f))
            return when (i % 6) {
                0 -> Color(v, t, p, a)
                1 -> Color(q, v, p, a)
                2 -> Color(p, v, t, a)
                3 -> Color(p, q, v, a)
                4 -> Color(t, p, v, a)
                else -> Color(v, p, q, a)
            }
        }

        /** Parses #RRGGBB or #AARRGGBB. Returns null when malformed. */
        fun parse(hex: String): Color? {
            var s = hex.trim()
            if (!s.startsWith("#")) return null
            s = s.substring(1)
            return try {
                when (s.length) {
                    6 -> fromArgb(("FF" + s).toLong(16).toInt())
                    8 -> fromArgb(s.toLong(16).toInt())
                    else -> null
                }
            } catch (_: NumberFormatException) {
                null
            }
        }

        fun lerp(a: Color, b: Color, t: Float): Color = a.clone().lerp(b, t)

        /** Blend [src] over [dst] using standard source-over alpha compositing. */
        fun composite(src: Color, dst: Color): Color {
            val sa = src.a
            val da = dst.a
            val outA = sa + da * (1f - sa)
            if (outA <= 0f) return TRANSPARENT
            val r = (src.r * sa + dst.r * da * (1f - sa)) / outA
            val g = (src.g * sa + dst.g * da * (1f - sa)) / outA
            val b = (src.b * sa + dst.b * da * (1f - sa)) / outA
            return Color(r, g, b, outA)
        }

        fun fromTemperature(kelvin: Float): Color {
            val t = (kelvin / 100f).coerceIn(0f, 120f)
            val r: Float
            val g: Float
            val b: Float
            r = when {
                t <= 66f -> 1f
                else -> 1.2929f * (t - 60f).pow(-0.1332f)
            }
            g = when {
                t <= 66f -> 0.3901f * kotlin.math.ln(t) - 0.6318f
                else -> 1.1299f * (t - 60f).pow(-0.0755f)
            }
            b = when {
                t >= 66f -> 1f
                t <= 19f -> 0f
                else -> 0.5432f * kotlin.math.ln(t - 10f) - 1.1964f
            }
            return Color(MathUtils.clamp01(r), MathUtils.clamp01(g), MathUtils.clamp01(b), 1f)
        }

        private fun Float.pow(e: Float): Float = Math.pow(this.toDouble(), e.toDouble()).toFloat()
    }

    override fun equals(other: Any?): Boolean =
        other is Color && abs(r - other.r) < 1e-6f && abs(g - other.g) < 1e-6f &&
            abs(b - other.b) < 1e-6f && abs(a - other.a) < 1e-6f

    override fun hashCode(): Int = toArgb()

    override fun toString(): String =
        "Color(${(r * 255).roundToInt()}, ${(g * 255).roundToInt()}, ${(b * 255).roundToInt()}, ${(a * 255).roundToInt()})"
}
