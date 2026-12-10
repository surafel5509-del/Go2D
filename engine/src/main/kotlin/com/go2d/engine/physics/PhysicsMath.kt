package com.go2d.engine.physics

import com.go2d.core.math.MathUtils
import com.go2d.core.math.Ray2
import com.go2d.core.math.Vector2
import kotlin.math.max
import kotlin.math.sqrt

/** Contact point + manifold produced by narrowphase. */
class ManifoldPoint {
    var position: Vector2 = Vector2()
    var normal: Vector2 = Vector2()
    var separation: Float = 0f
    var id: Int = 0
}

class Manifold {
    var normal: Vector2 = Vector2(0f, 1f)
    var points: Array<ManifoldPoint> = Array(2) { ManifoldPoint() }
    var pointCount: Int = 0

    fun clear() { pointCount = 0 }
}

object PhysicsMath {

    private val tmpA = Vector2()
    private val tmpB = Vector2()
    private val tmpC = Vector2()
    private val tmpD = Vector2()

    /** World-space AABB of a shape. */
    fun aabbOf(shape: Shape, position: Vector2, angle: Float, out: AABB): AABB {
        if (shape.type == ShapeType.CIRCLE) {
            out.minX = position.x - shape.radius
            out.minY = position.y - shape.radius
            out.maxX = position.x + shape.radius
            out.maxY = position.y + shape.radius
            return out
        }
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (v in shape.vertices) {
            val wx = position.x + v.x * c - v.y * s
            val wy = position.y + v.x * s + v.y * c
            if (wx < minX) minX = wx
            if (wy < minY) minY = wy
            if (wx > maxX) maxX = wx
            if (wy > maxY) maxY = wy
        }
        out.minX = minX; out.minY = minY; out.maxX = maxX; out.maxY = maxY
        return out
    }

    fun aabbOverlap(a: AABB, b: AABB): Boolean =
        a.minX <= b.maxX && a.maxX >= b.minX && a.minY <= b.maxY && a.maxY >= b.minY

    fun expand(aabb: AABB, margin: Float) {
        aabb.minX -= margin; aabb.minY -= margin
        aabb.maxX += margin; aabb.maxY += margin
    }

    /** Narrowphase dispatch. Returns a manifold or null. */
    fun collide(
        shapeA: Shape, posA: Vector2, angleA: Float,
        shapeB: Shape, posB: Vector2, angleB: Float
    ): Manifold? {
        if (shapeA.type == ShapeType.CIRCLE && shapeB.type == ShapeType.CIRCLE) {
            return circleCircle(posA, shapeA.radius, posB, shapeB.radius)
        }
        if (shapeA.type == ShapeType.CIRCLE && shapeB.type == ShapeType.POLYGON) {
            // circlePolygon reports the normal circle -> polygon, which is A -> B.
            return circlePolygon(posA, shapeA.radius, posB, angleB, shapeB)
        }
        if (shapeA.type == ShapeType.POLYGON && shapeB.type == ShapeType.CIRCLE) {
            // circlePolygon(circleB, polyA) reports B -> A; flip to A -> B.
            val m = circlePolygon(posB, shapeB.radius, posA, angleA, shapeA)
            if (m != null) {
                m.normal.mul(-1f)
                for (i in 0 until m.pointCount) m.points[i].normal.mul(-1f)
            }
            return m
        }
        return polygonPolygon(posA, angleA, shapeA, posB, angleB, shapeB)
    }

    fun circleCircle(a: Vector2, radiusA: Float, b: Vector2, radiusB: Float): Manifold? {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val distSq = dx * dx + dy * dy
        val r = radiusA + radiusB
        // Exact touching (dist == r) is treated as a miss: no penetration.
        if (distSq >= r * r) return null
        val dist = sqrt(distSq)
        val m = Manifold()
        if (dist < 1e-6f) {
            m.normal.set(0f, 1f)
            m.points[0].position.set(a.x, a.y + radiusA)
            m.points[0].separation = -r
            m.pointCount = 1
            return m
        }
        val nx = dx / dist
        val ny = dy / dist
        m.normal.set(nx, ny)
        val overlap = r - dist
        m.points[0].position.set(a.x + nx * (radiusA - overlap * 0.5f), a.y + ny * (radiusA - overlap * 0.5f))
        m.points[0].normal.set(nx, ny)
        m.points[0].separation = -overlap
        m.points[0].id = 0
        m.pointCount = 1
        return m
    }

    fun circlePolygon(circlePos: Vector2, radius: Float, polyPos: Vector2, polyAngle: Float, poly: Shape): Manifold? {
        val c = kotlin.math.cos(polyAngle)
        val s = kotlin.math.sin(polyAngle)
        val verts = poly.vertices
        val normals = poly.normals
        val n = verts.size
        if (n < 3) return null

        // World-space vertices.
        val wx = FloatArray(n)
        val wy = FloatArray(n)
        for (i in 0 until n) {
            wx[i] = polyPos.x + verts[i].x * c - verts[i].y * s
            wy[i] = polyPos.y + verts[i].x * s + verts[i].y * c
        }

        // Closest point on the polygon boundary to the circle center.
        var bestDx = 0f
        var bestDy = 0f
        var bestDistSq = Float.MAX_VALUE
        var bestEdge = 0
        for (i in 0 until n) {
            val j = (i + 1) % n
            val ex = wx[j] - wx[i]
            val ey = wy[j] - wy[i]
            val lenSq = ex * ex + ey * ey
            var t = if (lenSq > 1e-12f) {
                ((circlePos.x - wx[i]) * ex + (circlePos.y - wy[i]) * ey) / lenSq
            } else 0f
            t = MathUtils.clamp01(t)
            val qx = wx[i] + ex * t
            val qy = wy[i] + ey * t
            val dx = qx - circlePos.x
            val dy = qy - circlePos.y
            val dSq = dx * dx + dy * dy
            if (dSq < bestDistSq) {
                bestDistSq = dSq
                bestDx = dx
                bestDy = dy
                bestEdge = i
            }
        }

        val m = Manifold()
        val dist = sqrt(bestDistSq)
        val centerInside = testPoint(poly, polyPos, polyAngle, circlePos)
        if (dist > 1e-6f) {
            if (!centerInside && bestDistSq > radius * radius) return null
            // Normal points from the circle toward the polygon surface.
            val nx = bestDx / dist
            val ny = bestDy / dist
            m.normal.set(nx, ny)
            m.points[0].position.set(circlePos.x + bestDx, circlePos.y + bestDy)
            m.points[0].normal.set(nx, ny)
            m.points[0].separation = dist - radius
            m.points[0].id = bestEdge
            m.pointCount = 1
            return m
        }
        // Degenerate: the center lies exactly on an edge. The polygon body is on
        // the inner side of that edge's outward normal.
        val on = normals[bestEdge]
        m.normal.set(-on.x, -on.y)
        m.points[0].position.set(circlePos.x, circlePos.y)
        m.points[0].normal.set(-on.x, -on.y)
        m.points[0].separation = -radius
        m.points[0].id = bestEdge
        m.pointCount = 1
        return m
    }

    fun polygonPolygon(
        posA: Vector2, angleA: Float, polyA: Shape,
        posB: Vector2, angleB: Float, polyB: Shape
    ): Manifold? {
        val axes = ArrayList<Vector2>(8)
        worldNormals(polyA, angleA, axes)
        worldNormals(polyB, angleB, axes)

        val centerA = worldCenter(polyA, posA, angleA)
        val centerB = worldCenter(polyB, posB, angleB)
        var bestOverlap = Float.MAX_VALUE
        var bestAxis = Vector2(1f, 0f)

        for (axis in axes) {
            val pa = project(polyA, posA, angleA, axis)
            val pb = project(polyB, posB, angleB, axis)
            val overlap = minOf(pa.second, pb.second) - maxOf(pa.first, pb.first)
            if (overlap < 0f) return null
            if (overlap < bestOverlap) {
                bestOverlap = overlap
                bestAxis.set(axis)
            }
        }
        // Orient the normal from A to B.
        val dir = Vector2(centerB.x - centerA.x, centerB.y - centerA.y)
        if (dir.dot(bestAxis) < 0f) bestAxis.mul(-1f)

        // Candidate contact points: vertices inside the other polygon and
        // edge-edge intersections.
        val candidates = ArrayList<Vector2>(8)
        collectVerticesInside(polyA, posA, angleA, polyB, posB, angleB, candidates)
        collectVerticesInside(polyB, posB, angleB, polyA, posA, angleA, candidates)
        collectEdgeIntersections(polyA, posA, angleA, polyB, posB, angleB, candidates)
        if (candidates.isEmpty()) return null

        // Deduplicate.
        val unique = ArrayList<Vector2>(candidates.size)
        for (p in candidates) {
            var dup = false
            for (q in unique) {
                if (p.distanceSquared(q) < 1e-8f) { dup = true; break }
            }
            if (!dup) unique.add(p)
        }

        // Keep up to two points, chosen to maximize separation for stability.
        val points = if (unique.size <= 2) unique else pickStablePair(unique, bestAxis)

        val m = Manifold()
        m.normal.set(bestAxis)
        m.pointCount = points.size.coerceAtMost(2)
        for (i in 0 until m.pointCount) {
            m.points[i].position.set(points[i])
            m.points[i].normal.set(bestAxis)
            m.points[i].separation = -bestOverlap
            m.points[i].id = i
        }
        return m
    }

    private fun worldNormals(poly: Shape, angle: Float, out: MutableList<Vector2>) {
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        for (n in poly.normals) {
            out.add(Vector2(n.x * c - n.y * s, n.x * s + n.y * c))
        }
    }

    private fun worldCenter(poly: Shape, pos: Vector2, angle: Float): Vector2 {
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        return Vector2(
            pos.x + poly.centroid.x * c - poly.centroid.y * s,
            pos.y + poly.centroid.x * s + poly.centroid.y * c
        )
    }

    private fun project(poly: Shape, pos: Vector2, angle: Float, axis: Vector2): Pair<Float, Float> {
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        var min = Float.MAX_VALUE
        var max = -Float.MAX_VALUE
        for (v in poly.vertices) {
            val wx = pos.x + v.x * c - v.y * s
            val wy = pos.y + v.x * s + v.y * c
            val d = wx * axis.x + wy * axis.y
            if (d < min) min = d
            if (d > max) max = d
        }
        return Pair(min, max)
    }

    private fun collectVerticesInside(
        src: Shape, srcPos: Vector2, srcAngle: Float,
        dst: Shape, dstPos: Vector2, dstAngle: Float,
        out: MutableList<Vector2>
    ) {
        val c = kotlin.math.cos(srcAngle)
        val s = kotlin.math.sin(srcAngle)
        for (v in src.vertices) {
            val wx = srcPos.x + v.x * c - v.y * s
            val wy = srcPos.y + v.x * s + v.y * c
            if (pointInPolygon(wx, wy, dst, dstPos, dstAngle)) out.add(Vector2(wx, wy))
        }
    }

    private fun pointInPolygon(x: Float, y: Float, poly: Shape, pos: Vector2, angle: Float): Boolean {
        val c = kotlin.math.cos(-angle)
        val s = kotlin.math.sin(-angle)
        val dx = x - pos.x
        val dy = y - pos.y
        val lx = dx * c - dy * s
        val ly = dx * s + dy * c
        for (i in poly.vertices.indices) {
            val a = poly.vertices[i]
            val b = poly.vertices[(i + 1) % poly.vertices.size]
            val ex = b.x - a.x
            val ey = b.y - a.y
            if (ex * (ly - a.y) - ey * (lx - a.x) < 0f) return false
        }
        return true
    }

    private fun collectEdgeIntersections(
        polyA: Shape, posA: Vector2, angleA: Float,
        polyB: Shape, posB: Vector2, angleB: Float,
        out: MutableList<Vector2>
    ) {
        val ca = kotlin.math.cos(angleA); val sa = kotlin.math.sin(angleA)
        val cb = kotlin.math.cos(angleB); val sb = kotlin.math.sin(angleB)
        val va = Array(polyA.vertices.size) { i ->
            Vector2(posA.x + polyA.vertices[i].x * ca - polyA.vertices[i].y * sa,
                posA.y + polyA.vertices[i].x * sa + polyA.vertices[i].y * ca)
        }
        val vb = Array(polyB.vertices.size) { i ->
            Vector2(posB.x + polyB.vertices[i].x * cb - polyB.vertices[i].y * sb,
                posB.y + polyB.vertices[i].x * sb + polyB.vertices[i].y * cb)
        }
        for (i in va.indices) {
            val a1 = va[i]; val a2 = va[(i + 1) % va.size]
            for (j in vb.indices) {
                val b1 = vb[j]; val b2 = vb[(j + 1) % vb.size]
                val p = segmentIntersection(a1, a2, b1, b2)
                if (p != null) out.add(p)
            }
        }
    }

    private fun segmentIntersection(a1: Vector2, a2: Vector2, b1: Vector2, b2: Vector2): Vector2? {
        val d1x = a2.x - a1.x; val d1y = a2.y - a1.y
        val d2x = b2.x - b1.x; val d2y = b2.y - b1.y
        val denom = d1x * d2y - d1y * d2x
        if (kotlin.math.abs(denom) < 1e-12f) return null
        val sx = b1.x - a1.x; val sy = b1.y - a1.y
        val t = (sx * d2y - sy * d2x) / denom
        val u = (sx * d1y - sy * d1x) / denom
        if (t < 0f || t > 1f || u < 0f || u > 1f) return null
        return Vector2(a1.x + d1x * t, a1.y + d1y * t)
    }

    private fun pickStablePair(points: List<Vector2>, axis: Vector2): List<Vector2> {
        var bestI = 0
        var bestJ = 1
        var bestDist = -1f
        for (i in points.indices) {
            for (j in i + 1 until points.size) {
                val d = points[i].distanceSquared(points[j])
                if (d > bestDist) { bestDist = d; bestI = i; bestJ = j }
            }
        }
        return listOf(points[bestI], points[bestJ])
    }

    /** Ray vs shape. Returns fraction [0..1] or -1. */
    fun raycast(
        shape: Shape, position: Vector2, angle: Float, ray: Ray2, maxDistance: Float, out: PhysicsRaycastHit
    ): Boolean {
        return when (shape.type) {
            ShapeType.CIRCLE -> rayCircle(shape.radius, position, ray, maxDistance, out)
            ShapeType.POLYGON -> rayPolygon(shape, position, angle, ray, maxDistance, out)
        }
    }

    private fun rayCircle(radius: Float, center: Vector2, ray: Ray2, maxDistance: Float, out: PhysicsRaycastHit): Boolean {
        val ox = ray.origin.x - center.x
        val oy = ray.origin.y - center.y
        val dx = ray.direction.x
        val dy = ray.direction.y
        val a = dx * dx + dy * dy
        if (a < 1e-12f) return false
        val b = 2f * (ox * dx + oy * dy)
        val c = ox * ox + oy * oy - radius * radius
        val disc = b * b - 4f * a * c
        if (disc < 0f) return false
        val sq = sqrt(disc)
        var t = (-b - sq) / (2f * a)
        if (t < 0f) t = (-b + sq) / (2f * a)
        if (t < 0f || t > maxDistance) return false
        out.hit = true
        out.fraction = t / maxDistance
        out.point.set(ray.origin.x + dx * t, ray.origin.y + dy * t)
        val nx = (out.point.x - center.x) / radius
        val ny = (out.point.y - center.y) / radius
        out.normal.set(nx, ny)
        return true
    }

    private fun rayPolygon(
        poly: Shape, position: Vector2, angle: Float, ray: Ray2, maxDistance: Float, out: PhysicsRaycastHit
    ): Boolean {
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        val verts = poly.vertices
        var bestT = Float.MAX_VALUE
        var bestNx = 0f
        var bestNy = 0f
        for (i in verts.indices) {
            val a = verts[i]
            val b = verts[(i + 1) % verts.size]
            val ax = position.x + a.x * c - a.y * s
            val ay = position.y + a.x * s + a.y * c
            val bx = position.x + b.x * c - b.y * s
            val by = position.y + b.x * s + b.y * c
            val ex = bx - ax
            val ey = by - ay
            val denom = ex * ray.direction.y - ey * ray.direction.x
            if (kotlin.math.abs(denom) < 1e-9f) continue
            val sx = ray.origin.x - ax
            val sy = ray.origin.y - ay
            val t = (sx * ey - sy * ex) / denom
            val u = (sx * ray.direction.y - sy * ray.direction.x) / denom
            if (t >= 0f && t <= maxDistance && u >= 0f && u <= 1f && t < bestT) {
                bestT = t
                val len = sqrt(ex * ex + ey * ey)
                var nx = -ey / len
                var ny = ex / len
                if (nx * ray.direction.x + ny * ray.direction.y > 0f) { nx = -nx; ny = -ny }
                bestNx = nx; bestNy = ny
            }
        }
        if (bestT == Float.MAX_VALUE) return false
        out.hit = true
        out.fraction = bestT / maxDistance
        out.point.set(ray.origin.x + ray.direction.x * bestT, ray.origin.y + ray.direction.y * bestT)
        out.normal.set(bestNx, bestNy)
        return true
    }

    /** Point-in-shape test. */
    fun testPoint(shape: Shape, position: Vector2, angle: Float, point: Vector2): Boolean {
        if (shape.type == ShapeType.CIRCLE) {
            return point.distanceSquared(position) <= shape.radius * shape.radius
        }
        val c = kotlin.math.cos(-angle)
        val s = kotlin.math.sin(-angle)
        val dx = point.x - position.x
        val dy = point.y - position.y
        val lx = dx * c - dy * s
        val ly = dx * s + dy * c
        // Inside when on the inner side of every edge (CCW winding).
        for (i in shape.vertices.indices) {
            val a = shape.vertices[i]
            val b = shape.vertices[(i + 1) % shape.vertices.size]
            val ex = b.x - a.x
            val ey = b.y - a.y
            if (ex * (ly - a.y) - ey * (lx - a.x) < 0f) return false
        }
        return true
    }

    /** Distance from point to shape surface (negative inside). */
    fun distanceTo(shape: Shape, position: Vector2, angle: Float, point: Vector2, outNormal: Vector2): Float {
        if (shape.type == ShapeType.CIRCLE) {
            val d = point.distance(position)
            if (d > 1e-6f) outNormal.set((point.x - position.x) / d, (point.y - position.y) / d)
            else outNormal.set(0f, 1f)
            return d - shape.radius
        }
        var best = Float.MAX_VALUE
        var bestN = Vector2(0f, 1f)
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        for (i in shape.vertices.indices) {
            val a = shape.vertices[i]
            val b = shape.vertices[(i + 1) % shape.vertices.size]
            val ax = position.x + a.x * c - a.y * s
            val ay = position.y + a.x * s + a.y * c
            val bx = position.x + b.x * c - b.y * s
            val by = position.y + b.x * s + b.y * c
            val closest = Vector2()
            val dist = MathUtils.distancePointToSegment(point, Vector2(ax, ay), Vector2(bx, by), closest)
            if (dist < best) {
                best = dist
                bestN.set(closest.x - point.x, closest.y - point.y)
                if (bestN.lengthSquared() > 1e-9f) bestN.normalize() else bestN.set(0f, 1f)
            }
        }
        outNormal.set(bestN)
        val sign = if (testPoint(shape, position, angle, point)) -1f else 1f
        return best * sign
    }
}
