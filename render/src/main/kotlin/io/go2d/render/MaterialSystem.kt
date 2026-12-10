package io.go2d.render

import io.go2d.core.math.ColorF
import io.go2d.core.scene.BlendMode

/**
 * Material system: data-driven description of how a sprite/surface is drawn.
 * Materials reference a shader from the shader library plus typed property
 * values; the renderer binds them before each draw.
 *
 * The model is pure data (serializable, previewable, reusable) — GL binding
 * happens in [MaterialBinder] which needs a live GL context.
 */

enum class MaterialPropertyType { FLOAT, INT, COLOR, VECTOR2, TEXTURE, BOOL }

sealed class MaterialProperty(val name: String, val type: MaterialPropertyType) {
    class FloatProp(name: String, var value: Float = 0f) : MaterialProperty(name, MaterialPropertyType.FLOAT)
    class IntProp(name: String, var value: Int = 0) : MaterialProperty(name, MaterialPropertyType.INT)
    class ColorProp(name: String, var value: ColorF = ColorF.WHITE.copy()) :
        MaterialProperty(name, MaterialPropertyType.COLOR)

    class Vector2Prop(name: String, var x: Float = 0f, var y: Float = 0f) :
        MaterialProperty(name, MaterialPropertyType.VECTOR2)

    class TextureProp(name: String, var path: String = "") :
        MaterialProperty(name, MaterialPropertyType.TEXTURE)

    class BoolProp(name: String, var value: Boolean = false) :
        MaterialProperty(name, MaterialPropertyType.BOOL)
}

/**
 * A material: shader + blend + property bag + preset identity.
 * Immutable-ish; cloned when instanced per object.
 */
class Material(
    val name: String,
    val shaderName: String = "sprite",
    var blend: BlendMode = BlendMode.NORMAL,
    val properties: MutableList<MaterialProperty> = mutableListOf(),
    var isPreset: Boolean = false,
    var doubleSided: Boolean = false,
    var depthWrite: Boolean = true,
) {
    fun floatProp(name: String): Float? =
        (properties.firstOrNull { it.name == name } as? MaterialProperty.FloatProp)?.value

    fun intProp(name: String): Int? =
        (properties.firstOrNull { it.name == name } as? MaterialProperty.IntProp)?.value

    fun colorProp(name: String): ColorF? =
        (properties.firstOrNull { it.name == name } as? MaterialProperty.ColorProp)?.value

    fun boolProp(name: String): Boolean? =
        (properties.firstOrNull { it.name == name } as? MaterialProperty.BoolProp)?.value

    fun setFloat(name: String, value: Float) {
        val p = properties.firstOrNull { it.name == name } as? MaterialProperty.FloatProp
        if (p != null) p.value = value else properties += MaterialProperty.FloatProp(name, value)
    }

    fun setColor(name: String, value: ColorF) {
        val p = properties.firstOrNull { it.name == name } as? MaterialProperty.ColorProp
        if (p != null) p.value = value else properties += MaterialProperty.ColorProp(name, value)
    }

    fun setTexture(name: String, path: String) {
        val p = properties.firstOrNull { it.name == name } as? MaterialProperty.TextureProp
        if (p != null) p.path = path else properties += MaterialProperty.TextureProp(name, path)
    }

    fun copy(newName: String = name): Material {
        val m = Material(newName, shaderName, blend, isPreset = isPreset, doubleSided = doubleSided, depthWrite = depthWrite)
        properties.forEach { p ->
            m.properties += when (p) {
                is MaterialProperty.FloatProp -> MaterialProperty.FloatProp(p.name, p.value)
                is MaterialProperty.IntProp -> MaterialProperty.IntProp(p.name, p.value)
                is MaterialProperty.ColorProp -> MaterialProperty.ColorProp(p.name, p.value.copy())
                is MaterialProperty.Vector2Prop -> MaterialProperty.Vector2Prop(p.name, p.x, p.y)
                is MaterialProperty.TextureProp -> MaterialProperty.TextureProp(p.name, p.path)
                is MaterialProperty.BoolProp -> MaterialProperty.BoolProp(p.name, p.value)
            }
        }
        return m
    }
}

/**
 * Built-in material presets covering the required shader library.
 * Each preset defines its shader, blend mode and default property values.
 */
object MaterialPresets {

    fun all(): List<Material> = listOf(
        standard(),
        pixelArt(),
        water(),
        fire(),
        dissolve(),
        outline(),
        glow(),
        distortion(),
        retroCrt(),
        gradient(),
        lighting(),
        additiveParticle(),
        multiplyShadow(),
        grayscale(),
        hurtFlash(),
    )

    fun byName(name: String): Material? = all().firstOrNull { it.name == name }

    fun standard() = Material("Standard", "sprite", BlendMode.NORMAL, isPreset = true).apply {
        setColor("u_tint", ColorF.WHITE)
    }

    fun pixelArt() = Material("Pixel Art", "pixel_art", BlendMode.NORMAL, isPreset = true).apply {
        properties += MaterialProperty.Vector2Prop("u_gridSize", 256f, 144f)
        properties += MaterialProperty.FloatProp("u_outline", 0f)
        setColor("u_outlineColor", ColorF(0.1f, 0.1f, 0.15f, 1f))
    }

    fun water() = Material("Water", "water", BlendMode.NORMAL, isPreset = true).apply {
        properties += MaterialProperty.FloatProp("u_time", 0f)
        properties += MaterialProperty.FloatProp("u_amplitude", 0.05f)
        properties += MaterialProperty.FloatProp("u_frequency", 4f)
        properties += MaterialProperty.FloatProp("u_shimmer", 0.35f)
        setColor("u_deepColor", ColorF(0.05f, 0.2f, 0.45f, 0.9f))
        setColor("u_shallowColor", ColorF(0.25f, 0.55f, 0.75f, 0.9f))
    }

    fun fire() = Material("Fire", "fire", BlendMode.ADDITIVE, isPreset = true).apply {
        properties += MaterialProperty.FloatProp("u_time", 0f)
        setColor("u_hotColor", ColorF(1f, 0.95f, 0.6f, 1f))
        setColor("u_midColor", ColorF(1f, 0.45f, 0.1f, 0.9f))
        setColor("u_coldColor", ColorF(0.4f, 0.05f, 0f, 0f))
    }

    fun dissolve() = Material("Dissolve", "dissolve", BlendMode.NORMAL, isPreset = true).apply {
        properties += MaterialProperty.FloatProp("u_progress", 0f)
        properties += MaterialProperty.FloatProp("u_edgeWidth", 0.08f)
        setColor("u_edgeColor", ColorF(1f, 0.6f, 0.15f, 1f))
    }

    fun outline() = Material("Outline", "outline", BlendMode.NORMAL, isPreset = true).apply {
        properties += MaterialProperty.FloatProp("u_outlineWidth", 2f)
        properties += MaterialProperty.FloatProp("u_filled", 0f)
        setColor("u_outlineColor", ColorF(0.05f, 0.05f, 0.1f, 1f))
        properties += MaterialProperty.Vector2Prop("u_texel", 1f / 128f, 1f / 128f)
    }

    fun glow() = Material("Glow", "glow", BlendMode.ADDITIVE, isPreset = true).apply {
        properties += MaterialProperty.FloatProp("u_glowRadius", 6f)
        properties += MaterialProperty.FloatProp("u_glowIntensity", 0.8f)
        setColor("u_glowColor", ColorF(0.4f, 0.8f, 1f, 1f))
        properties += MaterialProperty.Vector2Prop("u_texel", 1f / 128f, 1f / 128f)
    }

    fun distortion() = Material("Distortion", "distortion", BlendMode.NORMAL, isPreset = true).apply {
        properties += MaterialProperty.FloatProp("u_time", 0f)
        properties += MaterialProperty.FloatProp("u_amount", 0.02f)
        properties += MaterialProperty.FloatProp("u_speed", 1.5f)
        properties += MaterialProperty.Vector2Prop("u_direction", 0f, 0f)
    }

    fun retroCrt() = Material("Retro CRT", "retro_crt", BlendMode.NORMAL, isPreset = true).apply {
        properties += MaterialProperty.FloatProp("u_time", 0f)
        properties += MaterialProperty.FloatProp("u_scanlineIntensity", 0.25f)
        properties += MaterialProperty.FloatProp("u_aberration", 1.5f)
        properties += MaterialProperty.FloatProp("u_flicker", 1f)
        properties += MaterialProperty.Vector2Prop("u_resolution", 1280f, 720f)
    }

    fun gradient() = Material("Gradient", "gradient", BlendMode.NORMAL, isPreset = true).apply {
        properties += MaterialProperty.FloatProp("u_angle", 1.5708f)
        properties += MaterialProperty.FloatProp("u_offset", 0f)
        setColor("u_colorA", ColorF(0.2f, 0.4f, 1f, 1f))
        setColor("u_colorB", ColorF(0.9f, 0.3f, 0.7f, 1f))
    }

    fun lighting() = Material("Lighting", "lighting", BlendMode.NORMAL, isPreset = true).apply {
        properties += MaterialProperty.FloatProp("u_ambient", 0.2f)
        properties += MaterialProperty.FloatProp("u_lightRadius", 6f)
        properties += MaterialProperty.FloatProp("u_hasNormalMap", 0f)
        setColor("u_lightColor", ColorF(1f, 0.95f, 0.85f))
        properties += MaterialProperty.TextureProp("u_normalMap", "")
    }

    fun additiveParticle() = Material("Additive Particle", "sprite", BlendMode.ADDITIVE, isPreset = true)

    fun multiplyShadow() = Material("Multiply Shadow", "sprite", BlendMode.MULTIPLY, isPreset = true)

    fun grayscale() = Material("Grayscale", "sprite", BlendMode.NORMAL, isPreset = true).apply {
        // Uses tint as a desaturation control via engine-side conversion.
        setFloat("u_desaturate", 1f)
    }

    fun hurtFlash() = Material("Hurt Flash", "sprite", BlendMode.ADDITIVE, isPreset = true).apply {
        setColor("u_tint", ColorF(1f, 0.3f, 0.3f, 1f))
        setFloat("u_flash", 1f)
    }
}

/**
 * Binds material properties to a compiled shader just before drawing.
 * Caches uniform locations indirectly through ShaderProgram.
 */
class MaterialBinder(private val shaderLibrary: ShaderLibrary) {

    var time = 0f

    /**
     * Prepares GL state for [material]. Returns the shader to use, or null
     * if the material's shader is unavailable (caller falls back to default).
     */
    fun bind(material: Material): com.badlogic.gdx.graphics.glutils.ShaderProgram? {
        val shader = shaderLibrary.get(material.shaderName) ?: return null
        if (!shader.isCompiled) return null
        shader.bind()

        for (prop in material.properties) {
            when (prop) {
                is MaterialProperty.FloatProp -> {
                    val v = if (prop.name == "u_time") time else prop.value
                    shader.setUniformf(prop.name, v)
                }
                is MaterialProperty.IntProp -> shader.setUniformi(prop.name, prop.value)
                is MaterialProperty.ColorProp ->
                    shader.setUniformf(prop.name, prop.value.r, prop.value.g, prop.value.b, prop.value.a)
                is MaterialProperty.Vector2Prop -> shader.setUniformf(prop.name, prop.x, prop.y)
                is MaterialProperty.BoolProp -> shader.setUniformi(prop.name, if (prop.value) 1 else 0)
                is MaterialProperty.TextureProp -> {
                    // Texture units >= 1 are bound by the caller (renderer).
                    shader.setUniformi(prop.name, 1)
                }
            }
        }
        return shader
    }

    fun update(delta: Float) {
        time += delta
    }
}

/**
 * Material library: registry of presets + user materials with search and
 * save/load support (materials serialize through the project JSON layer).
 */
class MaterialLibrary {
    private val materials = LinkedHashMap<String, Material>()

    init {
        MaterialPresets.all().forEach { materials[it.name] = it }
    }

    val all: List<Material> get() = materials.values.toList()

    fun get(name: String): Material? = materials[name]

    fun register(material: Material): Material {
        materials[material.name] = material
        return material
    }

    fun remove(name: String): Boolean {
        val m = materials[name] ?: return false
        if (m.isPreset) return false // presets are immutable
        materials.remove(name)
        return true
    }

    fun search(query: String): List<Material> {
        val q = query.trim()
        if (q.isEmpty()) return all
        return materials.values.filter { it.name.contains(q, true) }
    }

    fun cloneAs(name: String, sourceName: String): Material? {
        val src = materials[sourceName] ?: return null
        val copy = src.copy(name)
        copy.isPreset = false
        materials[name] = copy
        return copy
    }
}
