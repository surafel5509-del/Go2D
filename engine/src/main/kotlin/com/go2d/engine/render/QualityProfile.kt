package com.go2d.engine.render

import com.go2d.core.json.put
import com.go2d.core.json.putArray

import com.go2d.core.json.JsonValue

/**
 * Device quality preset. Controls resolution scale, shadows, bloom, particle
 * budget, target FPS and texture compression.
 */
class QualityProfile(
    var id: String = "high",
    var name: String = "High"
) {
    var renderScale: Float = 1f
    var resolutionScale: Float = 1f
    var targetFps: Int = 60
    var supportsHighFps: Boolean = false
    var maxFps: Int = 60
    var vsync: Boolean = true
    var shadowsEnabled: Boolean = true
    var shadowMapSize: Int = 1024
    var maxLights: Int = 16
    var maxShadowRays: Int = 64
    var bloomEnabled: Boolean = true
    var bloomPasses: Int = 3
    var blurRadius: Float = 2.5f
    var blurPasses: Int = 2
    var fxaa: Boolean = true
    var vignette: Boolean = true
    var msaaSamples: Int = 4
    var maxParticles: Int = 2048
    var particleQuality: Float = 1f
    var textureCompression: TextureCompression = TextureCompression.ETC2
    var anisotropicFiltering: Int = 4
    var textureMaxSize: Int = 2048
    var pixelArtSnap: Boolean = false
    var dynamicResolution: Boolean = false
    var adaptiveQuality: Boolean = true
    var logGpuStats: Boolean = false

    enum class TextureCompression { NONE, ETC1, ETC2, ASTC, S3TC }

    fun copy(): QualityProfile = QualityProfile(id, name).also {
        it.renderScale = renderScale; it.resolutionScale = resolutionScale
        it.targetFps = targetFps; it.supportsHighFps = supportsHighFps; it.maxFps = maxFps
        it.vsync = vsync
        it.shadowsEnabled = shadowsEnabled; it.shadowMapSize = shadowMapSize
        it.maxLights = maxLights; it.maxShadowRays = maxShadowRays
        it.bloomEnabled = bloomEnabled; it.bloomPasses = bloomPasses
        it.blurRadius = blurRadius; it.blurPasses = blurPasses
        it.fxaa = fxaa; it.vignette = vignette; it.msaaSamples = msaaSamples
        it.maxParticles = maxParticles; it.particleQuality = particleQuality
        it.textureCompression = textureCompression
        it.anisotropicFiltering = anisotropicFiltering; it.textureMaxSize = textureMaxSize
        it.pixelArtSnap = pixelArtSnap; it.dynamicResolution = dynamicResolution
        it.adaptiveQuality = adaptiveQuality; it.logGpuStats = logGpuStats
    }

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("id", id); put("name", name)
        put("renderScale", renderScale); put("resolutionScale", resolutionScale)
        put("targetFps", targetFps); put("maxFps", maxFps); put("vsync", vsync)
        put("shadowsEnabled", shadowsEnabled); put("shadowMapSize", shadowMapSize)
        put("maxLights", maxLights); put("maxShadowRays", maxShadowRays)
        put("bloomEnabled", bloomEnabled); put("bloomPasses", bloomPasses)
        put("blurRadius", blurRadius); put("blurPasses", blurPasses)
        put("fxaa", fxaa); put("msaaSamples", msaaSamples)
        put("maxParticles", maxParticles); put("particleQuality", particleQuality)
        put("textureCompression", textureCompression.name)
        put("anisotropicFiltering", anisotropicFiltering); put("textureMaxSize", textureMaxSize)
        put("pixelArtSnap", pixelArtSnap); put("dynamicResolution", dynamicResolution)
        put("adaptiveQuality", adaptiveQuality)
    }

    companion object {
        val LOW = QualityProfile("low", "Low").apply {
            renderScale = 0.66f; resolutionScale = 0.75f
            targetFps = 60; maxFps = 60
            shadowsEnabled = false; maxLights = 4; maxShadowRays = 16
            bloomEnabled = false; blurPasses = 1
            fxaa = false; msaaSamples = 0
            maxParticles = 512; particleQuality = 0.5f
            textureCompression = TextureCompression.ETC1
            anisotropicFiltering = 1; textureMaxSize = 1024
            dynamicResolution = true; adaptiveQuality = true
        }

        val MEDIUM = QualityProfile("medium", "Medium").apply {
            renderScale = 0.85f; resolutionScale = 0.9f
            targetFps = 60; maxFps = 60
            shadowsEnabled = true; shadowMapSize = 512; maxLights = 8; maxShadowRays = 32
            bloomEnabled = true; bloomPasses = 2; blurRadius = 2f; blurPasses = 1
            fxaa = true; msaaSamples = 2
            maxParticles = 1024; particleQuality = 0.75f
            textureCompression = TextureCompression.ETC2
            anisotropicFiltering = 2; textureMaxSize = 2048
            dynamicResolution = true; adaptiveQuality = true
        }

        val HIGH = QualityProfile("high", "High").apply {
            renderScale = 1f; resolutionScale = 1f
            targetFps = 60; maxFps = 120; supportsHighFps = true
            shadowsEnabled = true; shadowMapSize = 1024; maxLights = 16; maxShadowRays = 64
            bloomEnabled = true; bloomPasses = 3; blurRadius = 2.5f; blurPasses = 2
            fxaa = true; msaaSamples = 4
            maxParticles = 2048; particleQuality = 1f
            textureCompression = TextureCompression.ASTC
            anisotropicFiltering = 4; textureMaxSize = 4096
            dynamicResolution = false; adaptiveQuality = true
        }

        fun presets(): List<QualityProfile> = listOf(LOW, MEDIUM, HIGH)

        fun byId(id: String): QualityProfile =
            presets().firstOrNull { it.id == id } ?: MEDIUM

        fun deserialize(obj: JsonValue.Obj): QualityProfile {
            val p = QualityProfile(obj.str("id") ?: "custom", obj.str("name") ?: "Custom")
            p.renderScale = obj.num("renderScale")?.toFloat() ?: 1f
            p.resolutionScale = obj.num("resolutionScale")?.toFloat() ?: 1f
            p.targetFps = obj.int("targetFps") ?: 60
            p.maxFps = obj.int("maxFps") ?: 60
            p.vsync = obj.bool("vsync") ?: true
            p.shadowsEnabled = obj.bool("shadowsEnabled") ?: true
            p.shadowMapSize = obj.int("shadowMapSize") ?: 1024
            p.maxLights = obj.int("maxLights") ?: 16
            p.maxShadowRays = obj.int("maxShadowRays") ?: 64
            p.bloomEnabled = obj.bool("bloomEnabled") ?: true
            p.bloomPasses = obj.int("bloomPasses") ?: 3
            p.blurRadius = obj.num("blurRadius")?.toFloat() ?: 2.5f
            p.blurPasses = obj.int("blurPasses") ?: 2
            p.fxaa = obj.bool("fxaa") ?: true
            p.msaaSamples = obj.int("msaaSamples") ?: 4
            p.maxParticles = obj.int("maxParticles") ?: 2048
            p.particleQuality = obj.num("particleQuality")?.toFloat() ?: 1f
            p.textureCompression = TextureCompression.valueOf(obj.str("textureCompression") ?: "ETC2")
            p.anisotropicFiltering = obj.int("anisotropicFiltering") ?: 4
            p.textureMaxSize = obj.int("textureMaxSize") ?: 2048
            p.pixelArtSnap = obj.bool("pixelArtSnap") ?: false
            p.dynamicResolution = obj.bool("dynamicResolution") ?: false
            p.adaptiveQuality = obj.bool("adaptiveQuality") ?: true
            return p
        }
    }
}
