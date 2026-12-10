package com.go2d.engine.render

import com.go2d.core.math.Color
import com.go2d.core.math.Ray2
import com.go2d.core.math.RaycastHit
import com.go2d.core.math.Rect
import com.go2d.core.math.Segment2
import com.go2d.core.math.Vector2

/**
 * Computes per-frame 2D lighting data: light list plus, for shadow-casting
 * point/spot lights, a visibility polygon built by ray casting to occluder
 * vertices. The renderer draws each light additively, masked by its shadow
 * polygon.
 */
class LightSystem {
    val lights = ArrayList<Light2D>(16)
    val occluders = ArrayList<Occluder2D>(16)
    var ambientColor: Color = Color(0.12f, 0.12f, 0.16f, 1f)
    var ambientIntensity: Float = 1f
    var shadowsEnabled: Boolean = true
    var shadowMapResolution: Int = 1024
    var maxShadowRays: Int = 64
    var flickerTime: Float = 0f

    private val data = LightRenderData()
    private val tmpRay = Ray2()
    private val tmpHit = RaycastHit()
    private val bounds = Rect()

    fun addLight(light: Light2D): LightSystem { lights.add(light); return this }
    fun removeLight(id: String): Boolean { return lights.removeAll { it.id == id } }
    fun clearLights() = lights.clear()

    fun addOccluder(occluder: Occluder2D): LightSystem { occluders.add(occluder); return this }
    fun removeOccluder(id: String): Boolean { return occluders.removeAll { it.id == id } }
    fun clearOccluders() = occluders.clear()

    fun update(dt: Float) {
        flickerTime += dt
        for (light in lights) {
            if (light.flickerEnabled) {
                val n = (kotlin.math.sin(flickerTime * light.flickerSpeed) *
                    kotlin.math.sin(flickerTime * light.flickerSpeed * 2.3f + 1.7f))
                light.intensity = light.intensity.coerceAtLeast(0f) // keep authored intensity; flicker applied at render
                light.flickerFactor = 1f - light.flickerAmount * (0.5f + 0.5f * n)
            } else {
                light.flickerFactor = 1f
            }
        }
    }

    /** Computes lighting data for [viewBounds]. */
    fun compute(viewBounds: Rect, time: Float): LightRenderData {
        data.clear()
        data.ambientColor = ambientColor.clone()
        data.ambientIntensity = ambientIntensity
        data.time = time
        for (light in lights) {
            if (!light.enabled) continue
            val copy = light.copy()
            copy.intensity = light.intensity * light.flickerFactor
            data.lights.add(copy)
        }
        if (shadowsEnabled) {
            val segments = buildSegments(viewBounds)
            for (light in data.lights) {
                if (!light.castShadows) continue
                if (light.type == LightType.DIRECTIONAL) {
                    data.shadows.add(ShadowPolygon(light.id, rectanglePolygon(viewBounds)))
                    continue
                }
                val poly = visibilityPolygon(light, segments, viewBounds)
                if (poly.size >= 3) data.shadows.add(ShadowPolygon(light.id, poly))
            }
        }
        return data
    }

    private fun buildSegments(viewBounds: Rect): ArrayList<Segment2> {
        val out = ArrayList<Segment2>(64)
        // View bounds act as occluders so light is clipped to the visible area.
        val l = viewBounds.left; val t = viewBounds.top
        val r = viewBounds.right; val b = viewBounds.bottom
        out.add(Segment2(Vector2(l, t), Vector2(r, t)))
        out.add(Segment2(Vector2(r, t), Vector2(r, b)))
        out.add(Segment2(Vector2(r, b), Vector2(l, b)))
        out.add(Segment2(Vector2(l, b), Vector2(l, t)))
        for (occ in occluders) {
            if (!occ.enabled || !occ.castShadows) continue
            val pts = occ.polygon
            if (pts.size < 2) continue
            for (i in pts.indices) {
                val a = pts[i]
                val b = pts[(i + 1) % pts.size]
                out.add(Segment2(a.clone(), b.clone()))
            }
        }
        return out
    }

    /**
     * Visibility polygon around [light]: for every occluder vertex, cast three
     * rays (to the vertex and ±epsilon) and keep the nearest hit.
     */
    fun visibilityPolygon(light: Light2D, segments: List<Segment2>, viewBounds: Rect): ArrayList<Vector2> {
        val px = light.position.x
        val py = light.position.y
        val range = light.range
        val angles = ArrayList<Float>(128)
        val epsilon = 0.0001f

        for (seg in segments) {
            for (p in listOf(seg.a, seg.b)) {
                val base = kotlin.math.atan2(p.y - py, p.x - px)
                angles.add(base - epsilon)
                angles.add(base)
                angles.add(base + epsilon)
            }
        }
        if (angles.isEmpty()) {
            return circlePolygon(px, py, range, 32)
        }
        angles.sort()
        val result = ArrayList<Vector2>(angles.size)
        val maxRays = maxShadowRays.coerceAtMost(angles.size)
        val step = angles.size.toFloat() / maxRays
        for (i in 0 until maxRays) {
            val angle = angles[(i * step).toInt().coerceIn(0, angles.size - 1)]
            val dir = Vector2(kotlin.math.cos(angle), kotlin.math.sin(angle))
            tmpRay.set(Vector2(px, py), dir)
            var nearest = range
            var hit = false
            for (seg in segments) {
                tmpHit.reset()
                val t = seg.intersectRay(tmpRay, tmpHit)
                if (t >= 0f && t < nearest) {
                    nearest = t
                    hit = true
                }
            }
            if (!hit) nearest = range
            result.add(Vector2(px + dir.x * nearest, py + dir.y * nearest))
        }
        // Clip spot lights to their cone.
        if (light.type == LightType.SPOT && light.angleDeg < 360f) {
            clipToCone(result, light, viewBounds)
        }
        return result
    }

    private fun clipToCone(poly: ArrayList<Vector2>, light: Light2D, viewBounds: Rect) {
        val half = Math.toRadians((light.angleDeg * 0.5f).toDouble())
        val dirAngle = light.directionRad
        val minA = dirAngle - half.toFloat()
        val maxA = dirAngle + half.toFloat()
        val out = ArrayList<Vector2>(poly.size)
        for (p in poly) {
            var a = kotlin.math.atan2(p.y - light.position.y, p.x - light.position.x)
            a = normalizeAngle(a)
            val rel = normalizeAngle(a - dirAngle)
            if (kotlin.math.abs(rel) <= half.toFloat()) out.add(p)
            else {
                // Clamp to cone boundary at the same radius.
                val clamped = dirAngle + rel.coerceIn(-half.toFloat(), half.toFloat())
                val r = light.position.distance(p).coerceAtMost(light.range)
                out.add(Vector2(light.position.x + kotlin.math.cos(clamped) * r,
                    light.position.y + kotlin.math.sin(clamped) * r))
            }
        }
        poly.clear()
        poly.addAll(out)
    }

    private fun normalizeAngle(a: Float): Float {
        var r = a
        while (r > Math.PI) r -= com.go2d.core.math.MathUtils.TWO_PI
        while (r < -Math.PI) r += com.go2d.core.math.MathUtils.TWO_PI
        return r
    }

    private fun rectanglePolygon(rect: Rect): ArrayList<Vector2> = arrayListOf(
        Vector2(rect.left, rect.top), Vector2(rect.right, rect.top),
        Vector2(rect.right, rect.bottom), Vector2(rect.left, rect.bottom)
    )

    private fun circlePolygon(x: Float, y: Float, radius: Float, segments: Int): ArrayList<Vector2> {
        val out = ArrayList<Vector2>(segments)
        for (i in 0 until segments) {
            val a = i.toFloat() / segments * com.go2d.core.math.MathUtils.TWO_PI
            out.add(Vector2(x + kotlin.math.cos(a) * radius, y + kotlin.math.sin(a) * radius))
        }
        return out
    }

    /** True when [point] is lit by [light] (inside range and not occluded). */
    fun isPointLit(point: Vector2, light: Light2D, viewBounds: Rect): Boolean {
        val dist = light.position.distance(point)
        if (dist > light.range) return false
        if (light.type == LightType.SPOT) {
            val dir = Vector2(point.x - light.position.x, point.y - light.position.y).normalized()
            val facing = dir.dot(Vector2.fromAngle(light.directionRad))
            val half = Math.cos(Math.toRadians((light.angleDeg * 0.5f).toDouble())).toFloat()
            if (facing < half) return false
        }
        if (!light.castShadows) return true
        // Ray from light to point: blocked if it intersects an occluder segment first.
        val dir = Vector2(point.x - light.position.x, point.y - light.position.y)
        val len = dir.length()
        if (len < 1e-5f) return true
        dir.mul(1f / len)
        tmpRay.set(light.position, dir)
        for (occ in occluders) {
            if (!occ.enabled || !occ.castShadows) continue
            val pts = occ.polygon
            for (i in pts.indices) {
                val seg = Segment2(pts[i], pts[(i + 1) % pts.size])
                tmpHit.reset()
                val t = seg.intersectRay(tmpRay, tmpHit)
                if (t >= 0f && t < len - 1e-4f) return false
            }
        }
        return true
    }

    fun lightCount(): Int = lights.size
    fun occluderCount(): Int = occluders.size
}
