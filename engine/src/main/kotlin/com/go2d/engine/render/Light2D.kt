package com.go2d.engine.render

import com.go2d.core.json.put
import com.go2d.core.json.putArray

import com.go2d.core.json.JsonValue
import com.go2d.core.math.Color
import com.go2d.core.math.Vector2

enum class LightType { POINT, SPOT, DIRECTIONAL }

/**
 * A 2D light source. Point and spot lights support dynamic shadows generated
 * from [Occluder2D] polygons; directional lights apply globally.
 */
class Light2D(
    var id: String = "light",
    var name: String = "Light",
    var type: LightType = LightType.POINT
) {
    var position: Vector2 = Vector2()
    var color: Color = Color.WHITE.clone()
    var intensity: Float = 1f
    var range: Float = 300f
    var angleDeg: Float = 360f
    var innerAngleDeg: Float = 30f
    var softness: Float = 0.3f
    var castShadows: Boolean = true
    var shadowIntensity: Float = 0.75f
    var shadowOcclusion: Float = 1f
    var normalMapEnabled: Boolean = true
    var flickerEnabled: Boolean = false
    var flickerSpeed: Float = 8f
    var flickerAmount: Float = 0.2f
    var enabled: Boolean = true
    var layerMask: Int = 0xFFFFFFFF.toInt()
    var zIndex: Float = 0f
    var falloff: Falloff = Falloff.QUADRATIC

    /** Runtime-only: flicker multiplier computed by [LightSystem]. */
    var flickerFactor: Float = 1f
    /** Runtime-only: spot direction in radians (editor sets this). */
    var directionRad: Float = 0f

    enum class Falloff(val id: Int) {
        LINEAR(0), QUADRATIC(1), INVERSE_SQUARE(2), CONSTANT(3);

        companion object {
            fun fromId(id: Int) = entries.firstOrNull { it.id == id } ?: QUADRATIC
        }
    }

    fun attenuationAt(distance: Float): Float {
        val t = (distance / range).coerceIn(0f, 1f)
        return when (falloff) {
            Falloff.LINEAR -> 1f - t
            Falloff.QUADRATIC -> (1f - t) * (1f - t)
            Falloff.INVERSE_SQUARE -> 1f / (1f + t * t * 8f)
            Falloff.CONSTANT -> 1f
        }
    }

    fun copy(): Light2D = Light2D(id, name, type).also {
        it.position.set(position)
        it.color = color.clone()
        it.intensity = intensity
        it.range = range
        it.angleDeg = angleDeg
        it.innerAngleDeg = innerAngleDeg
        it.softness = softness
        it.castShadows = castShadows
        it.shadowIntensity = shadowIntensity
        it.shadowOcclusion = shadowOcclusion
        it.normalMapEnabled = normalMapEnabled
        it.flickerEnabled = flickerEnabled
        it.flickerSpeed = flickerSpeed
        it.flickerAmount = flickerAmount
        it.enabled = enabled
        it.layerMask = layerMask
        it.zIndex = zIndex
        it.falloff = falloff
        it.flickerFactor = flickerFactor
        it.directionRad = directionRad
    }

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", id); put("name", name); put("type", type.name)
        put("x", position.x); put("y", position.y)
        put("color", color.toArgb()); put("intensity", intensity); put("range", range)
        put("angleDeg", angleDeg); put("innerAngleDeg", innerAngleDeg); put("softness", softness)
        put("castShadows", castShadows); put("shadowIntensity", shadowIntensity)
        put("shadowOcclusion", shadowOcclusion)
        put("normalMapEnabled", normalMapEnabled)
        put("flickerEnabled", flickerEnabled); put("flickerSpeed", flickerSpeed)
        put("flickerAmount", flickerAmount); put("enabled", enabled)
        put("layerMask", layerMask); put("zIndex", zIndex); put("falloff", falloff.id)
    }

    companion object {
        fun deserialize(obj: JsonValue.Obj): Light2D {
            val light = Light2D(
                obj.str("id") ?: "light",
                obj.str("name") ?: "Light",
                LightType.valueOf(obj.str("type") ?: "POINT")
            )
            light.position.set(obj.num("x")?.toFloat() ?: 0f, obj.num("y")?.toFloat() ?: 0f)
            obj.int("color")?.let { light.color = Color.fromArgb(it) }
            light.intensity = obj.num("intensity")?.toFloat() ?: 1f
            light.range = obj.num("range")?.toFloat() ?: 300f
            light.angleDeg = obj.num("angleDeg")?.toFloat() ?: 360f
            light.innerAngleDeg = obj.num("innerAngleDeg")?.toFloat() ?: 30f
            light.softness = obj.num("softness")?.toFloat() ?: 0.3f
            light.castShadows = obj.bool("castShadows") ?: true
            light.shadowIntensity = obj.num("shadowIntensity")?.toFloat() ?: 0.75f
            light.shadowOcclusion = obj.num("shadowOcclusion")?.toFloat() ?: 1f
            light.normalMapEnabled = obj.bool("normalMapEnabled") ?: true
            light.flickerEnabled = obj.bool("flickerEnabled") ?: false
            light.flickerSpeed = obj.num("flickerSpeed")?.toFloat() ?: 8f
            light.flickerAmount = obj.num("flickerAmount")?.toFloat() ?: 0.2f
            light.enabled = obj.bool("enabled") ?: true
            light.layerMask = obj.int("layerMask") ?: 0xFFFFFFFF.toInt()
            light.zIndex = obj.num("zIndex")?.toFloat() ?: 0f
            light.falloff = Falloff.fromId(obj.int("falloff") ?: 1)
            return light
        }
    }
}

/** Convex or concave polygon that blocks light. */
class Occluder2D(
    var id: String = "occluder",
    var polygon: ArrayList<Vector2> = ArrayList(),
    var enabled: Boolean = true,
    var castShadows: Boolean = true,
    var twoSided: Boolean = true
) {
    fun addPoint(x: Float, y: Float) { polygon.add(Vector2(x, y)) }
    fun copy(): Occluder2D = Occluder2D(id, ArrayList(polygon.map { it.clone() }), enabled, castShadows, twoSided)
    val pointCount: Int get() = polygon.size

    /** Axis-aligned bounds in world space. */
    fun bounds(out: com.go2d.core.math.Rect): com.go2d.core.math.Rect {
        if (polygon.isEmpty()) return out.set(0f, 0f, 0f, 0f)
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (p in polygon) {
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
        }
        return out.set(minX, minY, maxX - minX, maxY - minY)
    }
}

/** A shadow-casting visibility polygon for one light. */
class ShadowPolygon(
    var lightId: String,
    var vertices: ArrayList<Vector2> = ArrayList()
) {
    val pointCount: Int get() = vertices.size
}

/** Baked/real-time light data for the current frame. */
class LightRenderData {
    var ambientColor: Color = Color(0.12f, 0.12f, 0.16f, 1f)
    var ambientIntensity: Float = 1f
    val lights = ArrayList<Light2D>()
    val shadows = ArrayList<ShadowPolygon>()
    var time: Float = 0f

    fun clear() {
        lights.clear()
        shadows.clear()
    }

    fun copy(): LightRenderData {
        val d = LightRenderData()
        d.ambientColor = ambientColor.clone()
        d.ambientIntensity = ambientIntensity
        d.time = time
        lights.forEach { d.lights.add(it.copy()) }
        shadows.forEach { d.shadows.add(ShadowPolygon(it.lightId, ArrayList(it.vertices.map { v -> v.clone() }))) }
        return d
    }
}
