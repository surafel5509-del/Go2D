package com.go2d.core.math

import kotlin.math.cos
import kotlin.math.sin

/**
 * 3x3 matrix in row-major order, used for 2D affine transforms:
 *
 * | m00 m01 m02 |
 * | m10 m11 m12 |
 * | m20 m21 m22 |
 *
 * Row 2 is normally (0, 0, 1) for affine transforms.
 */
class Matrix3 {
    var m00 = 1f; var m01 = 0f; var m02 = 0f
    var m10 = 0f; var m11 = 1f; var m12 = 0f
    var m20 = 0f; var m21 = 0f; var m22 = 1f

    fun identity(): Matrix3 {
        m00 = 1f; m01 = 0f; m02 = 0f
        m10 = 0f; m11 = 1f; m12 = 0f
        m20 = 0f; m21 = 0f; m22 = 1f
        return this
    }

    fun set(
        m00: Float, m01: Float, m02: Float,
        m10: Float, m11: Float, m12: Float,
        m20: Float, m21: Float, m22: Float
    ): Matrix3 {
        this.m00 = m00; this.m01 = m01; this.m02 = m02
        this.m10 = m10; this.m11 = m11; this.m12 = m12
        this.m20 = m20; this.m21 = m21; this.m22 = m22
        return this
    }

    fun set(other: Matrix3): Matrix3 = set(
        other.m00, other.m01, other.m02,
        other.m10, other.m11, other.m12,
        other.m20, other.m21, other.m22
    )

    fun clone(): Matrix3 = Matrix3().set(this)

    /** this = a * b */
    fun multiply(a: Matrix3, b: Matrix3): Matrix3 {
        val r00 = a.m00 * b.m00 + a.m01 * b.m10 + a.m02 * b.m20
        val r01 = a.m00 * b.m01 + a.m01 * b.m11 + a.m02 * b.m21
        val r02 = a.m00 * b.m02 + a.m01 * b.m12 + a.m02 * b.m22
        val r10 = a.m10 * b.m00 + a.m11 * b.m10 + a.m12 * b.m20
        val r11 = a.m10 * b.m01 + a.m11 * b.m11 + a.m12 * b.m21
        val r12 = a.m10 * b.m02 + a.m11 * b.m12 + a.m12 * b.m22
        val r20 = a.m20 * b.m00 + a.m21 * b.m10 + a.m22 * b.m20
        val r21 = a.m20 * b.m01 + a.m21 * b.m11 + a.m22 * b.m21
        val r22 = a.m20 * b.m02 + a.m21 * b.m12 + a.m22 * b.m22
        return set(r00, r01, r02, r10, r11, r12, r20, r21, r22)
    }

    fun times(other: Matrix3): Matrix3 = clone().multiply(this, other)

    /** Multiplies this matrix by another in place (this = this * other). */
    fun mul(other: Matrix3): Matrix3 {
        val c = times(other)
        return set(c)
    }

    fun transform(input: Vector2, out: Vector2): Vector2 {
        val x = input.x
        val y = input.y
        out.set(
            m00 * x + m01 * y + m02,
            m10 * x + m11 * y + m12
        )
        return out
    }

    fun transformPoint(input: Vector2): Vector2 {
        val out = Vector2()
        transform(input, out)
        return out
    }

    fun transformDirection(input: Vector2, out: Vector2): Vector2 {
        val x = input.x
        val y = input.y
        out.set(m00 * x + m01 * y, m10 * x + m11 * y)
        return out
    }

    /** Translation component (affine only). */
    val tx: Float get() = m02
    val ty: Float get() = m12

    fun setTranslation(x: Float, y: Float): Matrix3 {
        m02 = x; m12 = y
        return this
    }

    fun translate(x: Float, y: Float): Matrix3 {
        m02 += m00 * x + m01 * y
        m12 += m10 * x + m11 * y
        return this
    }

    fun scale(sx: Float, sy: Float): Matrix3 {
        m00 *= sx; m01 *= sx; m02 *= sx
        m10 *= sy; m11 *= sy; m12 *= sy
        return this
    }

    fun rotate(angleRad: Float): Matrix3 {
        val c = cos(angleRad)
        val s = sin(angleRad)
        val t00 = m00 * c + m01 * s
        val t01 = -m00 * s + m01 * c
        val t10 = m10 * c + m11 * s
        val t11 = -m10 * s + m11 * c
        m00 = t00; m01 = t01; m10 = t10; m11 = t11
        return this
    }

    /** Builds an affine TRS matrix: translation * rotation * scale. */
    fun setTransform(position: Vector2, rotationRad: Float, scale: Vector2): Matrix3 {
        val c = cos(rotationRad)
        val s = sin(rotationRad)
        m00 = c * scale.x; m01 = -s * scale.y; m02 = position.x
        m10 = s * scale.x; m11 = c * scale.y; m12 = position.y
        m20 = 0f; m21 = 0f; m22 = 1f
        return this
    }

    fun setTransform(position: Vector2, rotationRad: Float, scale: Float): Matrix3 =
        setTransform(position, rotationRad, Vector2(scale, scale))

    /** Orthographic projection matrix mapping [0..w]x[0..h] to clip space. */
    fun setOrtho(left: Float, right: Float, bottom: Float, top: Float, near: Float = -1f, far: Float = 1f): Matrix3 {
        val w = right - left
        val h = top - bottom
        val d = far - near
        val sx = if (w != 0f) 2f / w else 0f
        val sy = if (h != 0f) 2f / h else 0f
        val sz = if (d != 0f) -2f / d else 0f
        return set(
            sx, 0f, -(right + left) / w,
            0f, sy, -(top + bottom) / h,
            0f, 0f, sz
        )
    }

    fun determinant(): Float =
        m00 * (m11 * m22 - m12 * m21) - m01 * (m10 * m22 - m12 * m20) + m02 * (m10 * m21 - m11 * m20)

    /** Inverse of a 2D affine matrix. Returns false if singular. */
    fun invert(): Boolean {
        val det = m00 * (m11 * m22 - m12 * m21) - m01 * (m10 * m22 - m12 * m20) + m02 * (m10 * m21 - m11 * m20)
        if (kotlin.math.abs(det) < 1e-12f) return false
        val invDet = 1f / det
        val r00 = (m11 * m22 - m12 * m21) * invDet
        val r01 = (m02 * m21 - m01 * m22) * invDet
        val r02 = (m01 * m12 - m02 * m11) * invDet
        val r10 = (m12 * m20 - m10 * m22) * invDet
        val r11 = (m00 * m22 - m02 * m20) * invDet
        val r12 = (m02 * m10 - m00 * m12) * invDet
        val r20 = (m10 * m21 - m11 * m20) * invDet
        val r21 = (m01 * m20 - m00 * m21) * invDet
        val r22 = (m00 * m11 - m01 * m10) * invDet
        return set(r00, r01, r02, r10, r11, r12, r20, r21, r22).let { true }
    }

    fun inverted(): Matrix3 = clone().apply { if (!invert()) identity() }

    /** Extracts 2D translation, rotation and scale (uniform or axis scale). */
    fun decompose(outPosition: Vector2, outRotation: FloatArray, outScale: Vector2): Boolean {
        outPosition.set(m02, m12)
        outScale.set(kotlin.math.sqrt(m00 * m00 + m10 * m10), kotlin.math.sqrt(m01 * m01 + m11 * m11))
        if (kotlin.math.abs(m00) > 1e-12f || kotlin.math.abs(m10) > 1e-12f) {
            outRotation[0] = kotlin.math.atan2(m10, m00)
        } else {
            outRotation[0] = kotlin.math.atan2(-m01, m11)
        }
        return true
    }

    /** Extracts the full 3x3 float array (row-major) for uniform buffers. */
    fun toFloatArray(): FloatArray = floatArrayOf(
        m00, m01, m02,
        m10, m11, m12,
        m20, m21, m22
    )

    fun transpose(): Matrix3 {
        var t: Float
        t = m01; m01 = m10; m10 = t
        t = m02; m02 = m20; m20 = t
        t = m12; m12 = m21; m21 = t
        return this
    }

    companion object {
        val IDENTITY = Matrix3()

        fun translation(x: Float, y: Float): Matrix3 = Matrix3().setTranslation(x, y)

        fun rotation(angleRad: Float): Matrix3 {
            val m = Matrix3()
            val c = cos(angleRad)
            val s = sin(angleRad)
            m.m00 = c; m.m01 = -s
            m.m10 = s; m.m11 = c
            return m
        }

        fun scale(sx: Float, sy: Float): Matrix3 = Matrix3().scale(sx, sy)

        fun ortho(left: Float, right: Float, bottom: Float, top: Float): Matrix3 =
            Matrix3().setOrtho(left, right, bottom, top)

        fun trs(position: Vector2, rotationRad: Float, scale: Vector2): Matrix3 =
            Matrix3().setTransform(position, rotationRad, scale)
    }

    override fun toString(): String =
        "Matrix3[$m00 $m01 $m02; $m10 $m11 $m12; $m20 $m21 $m22]"
}
