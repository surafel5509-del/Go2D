package com.go2d.core.math

/** Ray in 2D, origin + normalized direction. */
class Ray2(
    var origin: Vector2 = Vector2(),
    var direction: Vector2 = Vector2(1f, 0f)
) {
    fun set(origin: Vector2, direction: Vector2): Ray2 {
        this.origin.set(origin)
        this.direction.set(direction)
        return this
    }

    fun clone(): Ray2 = Ray2(origin.clone(), direction.clone())

    fun pointAt(t: Float, out: Vector2): Vector2 = out.set(origin.x + direction.x * t, origin.y + direction.y * t)

    /** Distance from origin to point, or -1 when outside the ray. */
    fun closestPoint(point: Vector2, out: Vector2): Float {
        val dx = point.x - origin.x
        val dy = point.y - origin.y
        val t = dx * direction.x + dy * direction.y
        if (t < 0f) {
            out.set(origin)
            return -1f
        }
        out.set(origin.x + direction.x * t, origin.y + direction.y * t)
        return t
    }
}

/** Result of a ray cast. */
class RaycastHit {
    var hit: Boolean = false
    var point: Vector2 = Vector2()
    var normal: Vector2 = Vector2(0f, 1f)
    var distance: Float = 0f
    var fraction: Float = 0f
    var bodyId: Int = -1
    var fixtureIndex: Int = -1
    var userData: Any? = null

    fun reset(): RaycastHit {
        hit = false
        point.setZero()
        normal.set(0f, 1f)
        distance = 0f
        fraction = 0f
        bodyId = -1
        fixtureIndex = -1
        userData = null
        return this
    }

    fun set(other: RaycastHit): RaycastHit {
        hit = other.hit
        point.set(other.point)
        normal.set(other.normal)
        distance = other.distance
        fraction = other.fraction
        bodyId = other.bodyId
        fixtureIndex = other.fixtureIndex
        userData = other.userData
        return this
    }

    companion object {
        val MISS = RaycastHit()
    }
}

/** Line segment. */
class Segment2(
    var a: Vector2 = Vector2(),
    var b: Vector2 = Vector2()
) {
    fun set(a: Vector2, b: Vector2): Segment2 {
        this.a.set(a); this.b.set(b)
        return this
    }

    fun length(): Float = a.distance(b)

    /** Intersects ray; returns entry distance or -1. */
    fun intersectRay(ray: Ray2, out: RaycastHit): Float {
        val vx = b.x - a.x
        val vy = b.y - a.y
        val dx = ray.direction.x
        val dy = ray.direction.y
        val denom = vx * dy - vy * dx
        if (kotlin.math.abs(denom) < 1e-9f) return -1f
        val sx = ray.origin.x - a.x
        val sy = ray.origin.y - a.y
        val t = (sx * dy - sy * dx) / denom      // along segment [0..1]
        val u = (sx * vy - sy * vx) / denom      // along ray
        if (t < 0f || t > 1f || u < 0f) return -1f
        out.hit = true
        out.fraction = u
        out.distance = u
        out.point.set(ray.origin.x + dx * u, ray.origin.y + dy * u)
        val len = kotlin.math.sqrt(vx * vx + vy * vy)
        out.normal.set(-vy / len, vx / len)
        if (out.normal.dot(ray.direction) > 0f) out.normal.set(vy / len, -vx / len)
        return u
    }
}
