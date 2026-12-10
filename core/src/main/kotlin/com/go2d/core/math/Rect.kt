package com.go2d.core.math

/** Axis-aligned rectangle with float extents. */
class Rect(
    var x: Float = 0f,
    var y: Float = 0f,
    var width: Float = 0f,
    var height: Float = 0f
) {

    val left: Float get() = x
    val top: Float get() = y
    val right: Float get() = x + width
    val bottom: Float get() = y + height
    val centerX: Float get() = x + width * 0.5f
    val centerY: Float get() = y + height * 0.5f
    val center: Vector2 get() = Vector2(centerX, centerY)
    val isEmpty: Boolean get() = width <= 0f || height <= 0f

    fun set(x: Float, y: Float, width: Float, height: Float): Rect {
        this.x = x; this.y = y; this.width = width; this.height = height
        return this
    }

    fun set(other: Rect): Rect = set(other.x, other.y, other.width, other.height)

    fun setPosition(x: Float, y: Float): Rect { this.x = x; this.y = y; return this }
    fun setSize(width: Float, height: Float): Rect { this.width = width; this.height = height; return this }

    fun clone(): Rect = Rect(x, y, width, height)

    fun contains(px: Float, py: Float): Boolean =
        px >= x && px <= x + width && py >= y && py <= y + height

    fun contains(point: Vector2): Boolean = contains(point.x, point.y)

    fun intersects(other: Rect): Boolean =
        x < other.x + other.width && x + width > other.x &&
            y < other.y + other.height && y + height > other.y

    fun intersects(x: Float, y: Float, width: Float, height: Float): Boolean =
        this.x < x + width && this.x + this.width > x &&
            this.y < y + height && this.y + this.height > y

    /** Intersection rectangle, or an empty rect when they do not overlap. */
    fun intersection(other: Rect, out: Rect): Rect {
        val ix = maxOf(x, other.x)
        val iy = maxOf(y, other.y)
        val ir = minOf(right, other.right)
        val ib = minOf(bottom, other.bottom)
        return if (ir <= ix || ib <= iy) out.set(ix, iy, 0f, 0f)
        else out.set(ix, iy, ir - ix, ib - iy)
    }

    fun overlap(other: Rect): Rect {
        val out = Rect()
        intersection(other, out)
        return out
    }

    fun merge(other: Rect): Rect {
        val l = minOf(x, other.x)
        val t = minOf(y, other.y)
        val r = maxOf(right, other.right)
        val b = maxOf(bottom, other.bottom)
        return set(l, t, r - l, b - t)
    }

    fun expand(amount: Float): Rect = set(x - amount, y - amount, width + amount * 2f, height + amount * 2f)

    fun inflate(dx: Float, dy: Float): Rect = set(x - dx, y - dy, width + dx * 2f, height + dy * 2f)

    fun offset(dx: Float, dy: Float): Rect { x += dx; y += dy; return this }

    fun setCenter(cx: Float, cy: Float): Rect {
        x = cx - width * 0.5f
        y = cy - height * 0.5f
        return this
    }

    fun distanceSquared(point: Vector2): Float {
        val dx = maxOf(x - point.x, 0f, point.x - right)
        val dy = maxOf(y - point.y, 0f, point.y - bottom)
        return dx * dx + dy * dy
    }

    fun area(): Float = width * height

    fun toArray(): FloatArray = floatArrayOf(x, y, width, height)

    companion object {
        val ZERO = Rect(0f, 0f, 0f, 0f)

        fun fromMinMax(minX: Float, minY: Float, maxX: Float, maxY: Float): Rect =
            Rect(minX, minY, maxX - minX, maxY - minY)

        fun fromCenterSize(cx: Float, cy: Float, width: Float, height: Float): Rect =
            Rect(cx - width * 0.5f, cy - height * 0.5f, width, height)

        /** Smallest rectangle containing both points. */
        fun boundsOf(ax: Float, ay: Float, bx: Float, by: Float): Rect =
            Rect(minOf(ax, bx), minOf(ay, by), kotlin.math.abs(bx - ax), kotlin.math.abs(by - ay))
    }

    override fun equals(other: Any?): Boolean =
        other is Rect && MathUtils.approx(x, other.x) && MathUtils.approx(y, other.y) &&
            MathUtils.approx(width, other.width) && MathUtils.approx(height, other.height)

    override fun hashCode(): Int = (x.toRawBits() * 31 + y.toRawBits()) * 31 + width.toRawBits()

    override fun toString(): String = "Rect($x, $y, $width, $height)"
}
