package com.go2d.engine.render

import com.go2d.core.json.put
import com.go2d.core.json.putArray
import com.go2d.core.json.add

import com.go2d.core.json.JsonValue
import com.go2d.core.math.Color

/**
 * 2D material: texture + tint/opacity + emission + normal map + blend + shader.
 * Materials are assets (`.go2d.material`) and can be previewed in the editor.
 */
class Material(
    var id: String = "material",
    var name: String = "Material"
) {
    var baseTextureId: String = ""
    var normalMapId: String = ""
    var tint: Color = Color.WHITE.clone()
    var opacity: Float = 1f
    var emissionColor: Color = Color.BLACK.clone()
    var emissionIntensity: Float = 0f
    var roughness: Float = 1f
    var metallic: Float = 0f
    var blendMode: BlendMode = BlendMode.NORMAL
    var shaderId: String = "sprite"
    var shaderParams: LinkedHashMap<String, Float> = LinkedHashMap()
    var normalScale: Float = 1f
    var uvScrollX: Float = 0f
    var uvScrollY: Float = 0f
    var uvScaleX: Float = 1f
    var uvScaleY: Float = 1f
    var visible: Boolean = true
    var castShadows: Boolean = true
    var receiveShadows: Boolean = true
    var zIndex: Float = 0f

    val emission: Float get() = emissionIntensity

    fun setParam(name: String, value: Float) { shaderParams[name] = value }
    fun param(name: String, default: Float = 0f): Float = shaderParams[name] ?: default
    fun hasParam(name: String): Boolean = shaderParams.containsKey(name)

    fun copy(): Material = Material(id, name).also {
        it.baseTextureId = baseTextureId
        it.normalMapId = normalMapId
        it.tint = tint.clone()
        it.opacity = opacity
        it.emissionColor = emissionColor.clone()
        it.emissionIntensity = emissionIntensity
        it.roughness = roughness
        it.metallic = metallic
        it.blendMode = blendMode
        it.shaderId = shaderId
        it.shaderParams.putAll(shaderParams)
        it.normalScale = normalScale
        it.uvScrollX = uvScrollX; it.uvScrollY = uvScrollY
        it.uvScaleX = uvScaleX; it.uvScaleY = uvScaleY
        it.visible = visible
        it.castShadows = castShadows
        it.receiveShadows = receiveShadows
        it.zIndex = zIndex
    }

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", id); put("name", name)
        put("baseTextureId", baseTextureId); put("normalMapId", normalMapId)
        putArray("tint") {
            add(JsonValue.Num(tint.r.toDouble())); add(JsonValue.Num(tint.g.toDouble()))
            add(JsonValue.Num(tint.b.toDouble())); add(JsonValue.Num(tint.a.toDouble()))
        }
        put("opacity", opacity)
        putArray("emissionColor") {
            add(JsonValue.Num(emissionColor.r.toDouble())); add(JsonValue.Num(emissionColor.g.toDouble()))
            add(JsonValue.Num(emissionColor.b.toDouble())); add(JsonValue.Num(emissionColor.a.toDouble()))
        }
        put("emissionIntensity", emissionIntensity)
        put("roughness", roughness); put("metallic", metallic)
        put("blendMode", blendMode.name); put("shaderId", shaderId)
        put("normalScale", normalScale)
        put("uvScrollX", uvScrollX); put("uvScrollY", uvScrollY)
        put("uvScaleX", uvScaleX); put("uvScaleY", uvScaleY)
        put("visible", visible); put("castShadows", castShadows); put("receiveShadows", receiveShadows)
        put("zIndex", zIndex)
        putArray("shaderParams") {
            for ((k, v) in shaderParams) {
                add(JsonValue.Obj().apply { put("name", k); put("value", v) })
            }
        }
    }

    companion object {
        /** Reads a color stored either as a 4-float array or as a legacy ARGB int. */
        private fun readColor(obj: JsonValue.Obj, key: String): Color? {
            val arr = obj.arr(key) ?: return null
            if (arr.items.size < 4) return null
            val r = (arr.items[0] as? JsonValue.Num)?.value?.toFloat() ?: return null
            val g = (arr.items[1] as? JsonValue.Num)?.value?.toFloat() ?: return null
            val b = (arr.items[2] as? JsonValue.Num)?.value?.toFloat() ?: return null
            val a = (arr.items[3] as? JsonValue.Num)?.value?.toFloat() ?: return null
            return Color(r, g, b, a)
        }

        fun deserialize(obj: JsonValue.Obj): Material {
            val m = Material(obj.str("id") ?: "material", obj.str("name") ?: "Material")
            m.baseTextureId = obj.str("baseTextureId") ?: ""
            m.normalMapId = obj.str("normalMapId") ?: ""
            readColor(obj, "tint")?.let { m.tint = it } ?: obj.int("tint")?.let { m.tint = Color.fromArgb(it) }
            m.opacity = obj.num("opacity")?.toFloat() ?: 1f
            readColor(obj, "emissionColor")?.let { m.emissionColor = it } ?: obj.int("emissionColor")?.let { m.emissionColor = Color.fromArgb(it) }
            m.emissionIntensity = obj.num("emissionIntensity")?.toFloat() ?: 0f
            m.roughness = obj.num("roughness")?.toFloat() ?: 1f
            m.metallic = obj.num("metallic")?.toFloat() ?: 0f
            m.blendMode = BlendMode.fromName(obj.str("blendMode") ?: "NORMAL")
            m.shaderId = obj.str("shaderId") ?: "sprite"
            m.normalScale = obj.num("normalScale")?.toFloat() ?: 1f
            m.uvScrollX = obj.num("uvScrollX")?.toFloat() ?: 0f
            m.uvScrollY = obj.num("uvScrollY")?.toFloat() ?: 0f
            m.uvScaleX = obj.num("uvScaleX")?.toFloat() ?: 1f
            m.uvScaleY = obj.num("uvScaleY")?.toFloat() ?: 1f
            m.visible = obj.bool("visible") ?: true
            m.castShadows = obj.bool("castShadows") ?: true
            m.receiveShadows = obj.bool("receiveShadows") ?: true
            m.zIndex = obj.num("zIndex")?.toFloat() ?: 0f
            obj.arr("shaderParams")?.items?.forEach { item ->
                val o = item.asObject() ?: return@forEach
                m.shaderParams[o.str("name") ?: return@forEach] = o.num("value")?.toFloat() ?: 0f
            }
            return m
        }

        fun preset(name: String): Material = when (name.lowercase()) {
            "sprite" -> Material("sprite", "Sprite").apply {
                blendMode = BlendMode.NORMAL; shaderId = "sprite"
            }
            "pixel_art" -> Material("pixel_art", "Pixel Art").apply {
                blendMode = BlendMode.NORMAL; shaderId = "pixel_art"
                shaderParams["u_pixelSize"] = 1f
            }
            "additive" -> Material("additive", "Additive Glow").apply {
                blendMode = BlendMode.ADDITIVE; shaderId = "glow"; emissionIntensity = 1f
            }
            "lighting" -> Material("lighting", "Lit Sprite").apply {
                blendMode = BlendMode.NORMAL; shaderId = "lighting"
            }
            "water" -> Material("water", "Water").apply { shaderId = "water" }
            "fire" -> Material("fire", "Fire").apply { shaderId = "fire"; blendMode = BlendMode.ADDITIVE }
            "dissolve" -> Material("dissolve", "Dissolve").apply { shaderId = "dissolve" }
            "crt" -> Material("crt", "CRT").apply { shaderId = "crt" }
            "gradient" -> Material("gradient", "Gradient").apply { shaderId = "gradient" }
            "distortion" -> Material("distortion", "Distortion").apply { shaderId = "distortion" }
            else -> Material(name.lowercase(), name)
        }
    }
}
