package com.go2d.engine.render

import com.go2d.core.math.MathUtils

/**
 * Post-processing effect descriptor. Each effect is one or more shader passes
 * over the current frame buffer.
 */
class PostEffect(
    val name: String,
    val shaderId: String,
    val passes: Int = 1,
    val params: LinkedHashMap<String, Float> = LinkedHashMap(),
    val blendMode: BlendMode = BlendMode.NORMAL
) {
    fun set(name: String, value: Float) { params[name] = value }
    fun get(name: String, default: Float = 0f): Float = params[name] ?: default
    fun has(name: String): Boolean = params.containsKey(name)

    fun copy(): PostEffect = PostEffect(name, shaderId, passes, LinkedHashMap(params), blendMode)

    companion object {
        fun gaussianBlur(radius: Float = 2f, passes: Int = 2): PostEffect =
            PostEffect("Gaussian Blur", "blur", passes, LinkedHashMap(
                mapOf(
                    "radius" to radius,
                    "glowColor" to 1f,
                    "texelSize" to 1f
                )
            ))

        fun bloom(threshold: Float = 0.75f, intensity: Float = 0.9f, radius: Float = 3f): PostEffect =
            PostEffect("Bloom", "bloom", 3, LinkedHashMap(
                mapOf(
                    "radius" to radius,
                    "glowColor" to intensity,
                    "threshold" to threshold,
                    "intensity" to intensity
                )
            ))

        fun colorGrading(
            brightness: Float = 0f,
            contrast: Float = 1f,
            saturation: Float = 1f,
            temperature: Float = 0f,
            tint: Float = 0f
        ): PostEffect = PostEffect(
            "Color Grading", "color_grade", 1,
            LinkedHashMap(
                mapOf(
                    "brightness" to brightness,
                    "contrast" to contrast,
                    "saturation" to saturation,
                    "temperature" to temperature,
                    "tint" to tint
                )
            )
        )

        fun vignette(strength: Float = 0.35f, radius: Float = 0.85f): PostEffect =
            PostEffect("Vignette", "vignette", 1, LinkedHashMap(mapOf("strength" to strength, "radius" to radius)))

        fun fxaa(): PostEffect = PostEffect("FXAA", "fxaa", 1)

        fun crt(curvature: Float = 0.12f, scanline: Float = 0.25f): PostEffect =
            PostEffect("CRT", "crt", 1, LinkedHashMap(mapOf("curvature" to curvature, "scanline" to scanline)))

        fun distortion(amount: Float = 0.02f): PostEffect =
            PostEffect("Distortion", "distortion", 1, LinkedHashMap(mapOf("distortion" to amount)))
    }
}

/**
 * Ordered post-processing pipeline. [render] returns the sequence of passes a
 * platform renderer must execute; the last pass targets the screen.
 */
class PostPipeline {
    private val effects = ArrayList<PostEffect>()
    var enabled: Boolean = true
    var hdr: Boolean = false
    var renderScale: Float = 1f

    fun add(effect: PostEffect): PostPipeline {
        effects.add(effect)
        return this
    }

    fun insert(index: Int, effect: PostEffect): PostPipeline {
        effects.add(MathUtils.clamp(index, 0, effects.size), effect)
        return this
    }

    fun remove(index: Int): PostEffect? = if (index in effects.indices) effects.removeAt(index) else null

    fun clear() = effects.clear()
    fun effects(): List<PostEffect> = effects.toList()
    fun size(): Int = effects.size

    fun has(name: String): Boolean = effects.any { it.name == name }

    /**
     * Expands the pipeline into the passes a renderer must run: one pass per
     * effect, in order. Multi-pass effects declare [PostEffect.passes] so the
     * renderer can re-run the same shader with different parameters; the
     * pipeline itself keeps one entry per effect.
     */
    fun buildPasses(): List<PostPass> {
        val out = ArrayList<PostPass>(effects.size)
        effects.forEachIndexed { ei, effect ->
            out.add(PostPass(ei, 0, effect.shaderId, effect.params, effect.blendMode, effect.name))
        }
        return out
    }

    fun serialize(): String {
        val sb = StringBuilder()
        sb.append("pipeline:").append(if (enabled) 1 else 0).append(':').append(renderScale).append('\n')
        for (e in effects) {
            sb.append(e.name).append('|').append(e.shaderId).append('|').append(e.passes)
            for ((k, v) in e.params) sb.append('|').append(k).append('=').append(v)
            sb.append('\n')
        }
        return sb.toString()
    }

    data class PostPass(
        val effectIndex: Int,
        val passIndex: Int,
        val shaderId: String,
        val params: Map<String, Float>,
        val blendMode: BlendMode,
        val name: String
    )

    companion object {
        fun standard(quality: QualityProfile): PostPipeline {
            val p = PostPipeline()
            p.renderScale = quality.renderScale
            if (quality.bloomEnabled) p.add(PostEffect.bloom(radius = quality.blurRadius, intensity = 0.8f))
            p.add(PostEffect.colorGrading())
            if (quality.vignette) p.add(PostEffect.vignette())
            if (quality.fxaa) p.add(PostEffect.fxaa())
            return p
        }

        fun empty(): PostPipeline = PostPipeline()
    }
}
