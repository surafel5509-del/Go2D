package io.go2d.core.particles

import io.go2d.core.math.ColorF
import io.go2d.core.math.MathUtils
import kotlin.math.cos
import kotlin.math.sin

/**
 * CPU particle simulation. The renderer draws the resulting buffers; the
 * simulation itself is pure Kotlin and fully unit-testable.
 */

data class Particle(
    var alive: Boolean = false,
    var x: Float = 0f,
    var y: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var life: Float = 0f,
    var maxLife: Float = 1f,
    var size: Float = 1f,
    var rotation: Float = 0f,
    var angularVelocity: Float = 0f,
    var r: Float = 1f,
    var g: Float = 1f,
    var b: Float = 1f,
    var a: Float = 1f,
) {
    val progress: Float get() = if (maxLife <= 0f) 1f else 1f - (life / maxLife)
    val normalizedLife: Float get() = if (maxLife <= 0f) 1f else life / maxLife
}

/** Gradient stop used for color-over-lifetime. */
data class ColorStop(val time: Float, val color: ColorF)

/**
 * Emitter configuration — all fields are serializable so particle presets can
 * be authored in the particle editor and saved as project JSON.
 */
class EmitterConfig {
    // Emission
    var maxParticles: Int = 256
    var emissionRate: Float = 20f        // particles per second
    var burstCount: Int = 0
    var duration: Float = 0f             // 0 = infinite
    var prewarm: Boolean = false

    // Lifetime
    var lifetimeMin: Float = 0.8f
    var lifetimeMax: Float = 1.6f

    // Shape (emission area)
    var shape: Shape = Shape.POINT
    var shapeWidth: Float = 1f
    var shapeHeight: Float = 1f
    var radius: Float = 0.5f

    // Velocity
    var speedMin: Float = 1f
    var speedMax: Float = 2f
    var direction: Float = 90f           // degrees
    var spread: Float = 25f              // degrees
    var gravityX: Float = 0f
    var gravityY: Float = -9.8f

    // Size over lifetime
    var startSize: Float = 0.3f
    var endSize: Float = 0.05f
    var sizeCurve: String = "linear"     // Easing name

    // Rotation
    var startRotation: Float = 0f
    var rotationRandom: Boolean = true
    var angularVelocityMin: Float = -90f
    var angularVelocityMax: Float = 90f

    // Color over lifetime
    val colorStops = mutableListOf(
        ColorStop(0f, ColorF(1f, 1f, 1f, 1f)),
        ColorStop(1f, ColorF(1f, 1f, 1f, 0f)),
    )

    // Blending / rendering
    var additive: Boolean = false
    var texture: String = "particle_default"
    var worldSpace: Boolean = true

    enum class Shape { POINT, CIRCLE, BOX, EDGE }

    fun copy(): EmitterConfig = EmitterConfig().also { src ->
        // Manual copy keeps it robust without data classes.
        src.maxParticles = maxParticles
        src.emissionRate = emissionRate
        src.burstCount = burstCount
        src.duration = duration
        src.prewarm = prewarm
        src.lifetimeMin = lifetimeMin
        src.lifetimeMax = lifetimeMax
        src.shape = shape
        src.shapeWidth = shapeWidth
        src.shapeHeight = shapeHeight
        src.radius = radius
        src.speedMin = speedMin
        src.speedMax = speedMax
        src.direction = direction
        src.spread = spread
        src.gravityX = gravityX
        src.gravityY = gravityY
        src.startSize = startSize
        src.endSize = endSize
        src.sizeCurve = sizeCurve
        src.startRotation = startRotation
        src.rotationRandom = rotationRandom
        src.angularVelocityMin = angularVelocityMin
        src.angularVelocityMax = angularVelocityMax
        src.colorStops.clear()
        colorStops.forEach { src.colorStops += it.copy() }
        src.additive = additive
        src.texture = texture
        src.worldSpace = worldSpace
    }
}

/** Built-in presets matching the particle editor's preset palette. */
object ParticlePresets {

    fun fire(): EmitterConfig = EmitterConfig().apply {
        maxParticles = 300
        emissionRate = 60f
        lifetimeMin = 0.5f
        lifetimeMax = 1.1f
        shape = EmitterConfig.Shape.BOX
        shapeWidth = 0.6f
        shapeHeight = 0.15f
        speedMin = 1.5f
        speedMax = 3f
        direction = 90f
        spread = 18f
        gravityY = 2.5f
        startSize = 0.45f
        endSize = 0.08f
        colorStops.clear()
        colorStops += ColorStop(0f, ColorF(1f, 0.9f, 0.3f, 1f))
        colorStops += ColorStop(0.4f, ColorF(1f, 0.5f, 0.1f, 0.9f))
        colorStops += ColorStop(1f, ColorF(0.6f, 0.1f, 0.02f, 0f))
        additive = true
    }

    fun smoke(): EmitterConfig = EmitterConfig().apply {
        maxParticles = 200
        emissionRate = 25f
        lifetimeMin = 1.5f
        lifetimeMax = 3f
        shape = EmitterConfig.Shape.CIRCLE
        radius = 0.3f
        speedMin = 0.4f
        speedMax = 1f
        direction = 90f
        spread = 30f
        gravityY = 0.6f
        startSize = 0.4f
        endSize = 1.4f
        colorStops.clear()
        colorStops += ColorStop(0f, ColorF(0.5f, 0.5f, 0.5f, 0.7f))
        colorStops += ColorStop(1f, ColorF(0.35f, 0.35f, 0.35f, 0f))
    }

    fun rain(): EmitterConfig = EmitterConfig().apply {
        maxParticles = 600
        emissionRate = 220f
        lifetimeMin = 1f
        lifetimeMax = 1.4f
        shape = EmitterConfig.Shape.BOX
        shapeWidth = 16f
        shapeHeight = 0.2f
        speedMin = 12f
        speedMax = 16f
        direction = 270f
        spread = 4f
        gravityY = -6f
        startSize = 0.06f
        endSize = 0.05f
        startRotation = 0f
        rotationRandom = false
        angularVelocityMin = 0f
        angularVelocityMax = 0f
        colorStops.clear()
        colorStops += ColorStop(0f, ColorF(0.6f, 0.75f, 1f, 0.8f))
        colorStops += ColorStop(1f, ColorF(0.6f, 0.75f, 1f, 0.5f))
    }

    fun snow(): EmitterConfig = EmitterConfig().apply {
        maxParticles = 400
        emissionRate = 60f
        lifetimeMin = 4f
        lifetimeMax = 7f
        shape = EmitterConfig.Shape.BOX
        shapeWidth = 16f
        shapeHeight = 0.2f
        speedMin = 0.6f
        speedMax = 1.2f
        direction = 270f
        spread = 12f
        gravityY = -0.4f
        startSize = 0.1f
        endSize = 0.07f
        angularVelocityMin = -40f
        angularVelocityMax = 40f
        colorStops.clear()
        colorStops += ColorStop(0f, ColorF(1f, 1f, 1f, 0.9f))
        colorStops += ColorStop(1f, ColorF(0.9f, 0.95f, 1f, 0.4f))
    }

    fun sparks(): EmitterConfig = EmitterConfig().apply {
        maxParticles = 150
        burstCount = 40
        emissionRate = 0f
        lifetimeMin = 0.3f
        lifetimeMax = 0.8f
        shape = EmitterConfig.Shape.POINT
        speedMin = 4f
        speedMax = 9f
        direction = 90f
        spread = 180f
        gravityY = -12f
        startSize = 0.08f
        endSize = 0.01f
        angularVelocityMin = -360f
        angularVelocityMax = 360f
        colorStops.clear()
        colorStops += ColorStop(0f, ColorF(1f, 1f, 0.7f, 1f))
        colorStops += ColorStop(0.5f, ColorF(1f, 0.7f, 0.2f, 1f))
        colorStops += ColorStop(1f, ColorF(1f, 0.3f, 0f, 0f))
        additive = true
    }

    fun magic(): EmitterConfig = EmitterConfig().apply {
        maxParticles = 250
        emissionRate = 45f
        lifetimeMin = 0.7f
        lifetimeMax = 1.4f
        shape = EmitterConfig.Shape.CIRCLE
        radius = 0.4f
        speedMin = 0.8f
        speedMax = 2f
        direction = 90f
        spread = 360f
        gravityY = 1.2f
        startSize = 0.18f
        endSize = 0.02f
        angularVelocityMin = -180f
        angularVelocityMax = 180f
        colorStops.clear()
        colorStops += ColorStop(0f, ColorF(0.6f, 0.4f, 1f, 1f))
        colorStops += ColorStop(0.5f, ColorF(0.3f, 0.7f, 1f, 0.9f))
        colorStops += ColorStop(1f, ColorF(0.1f, 0.2f, 0.9f, 0f))
        additive = true
    }

    fun explosion(): EmitterConfig = EmitterConfig().apply {
        maxParticles = 400
        burstCount = 120
        emissionRate = 0f
        lifetimeMin = 0.4f
        lifetimeMax = 1f
        shape = EmitterConfig.Shape.CIRCLE
        radius = 0.2f
        speedMin = 5f
        speedMax = 14f
        direction = 0f
        spread = 360f
        gravityY = -4f
        startSize = 0.5f
        endSize = 0.05f
        colorStops.clear()
        colorStops += ColorStop(0f, ColorF(1f, 0.95f, 0.6f, 1f))
        colorStops += ColorStop(0.3f, ColorF(1f, 0.5f, 0.1f, 0.95f))
        colorStops += ColorStop(1f, ColorF(0.2f, 0.1f, 0.05f, 0f))
        additive = true
    }

    fun dust(): EmitterConfig = EmitterConfig().apply {
        maxParticles = 120
        emissionRate = 18f
        lifetimeMin = 0.6f
        lifetimeMax = 1.2f
        shape = EmitterConfig.Shape.BOX
        shapeWidth = 1f
        shapeHeight = 0.1f
        speedMin = 0.5f
        speedMax = 1.4f
        direction = 60f
        spread = 50f
        gravityY = -1f
        startSize = 0.25f
        endSize = 0.6f
        colorStops.clear()
        colorStops += ColorStop(0f, ColorF(0.75f, 0.7f, 0.6f, 0.6f))
        colorStops += ColorStop(1f, ColorF(0.7f, 0.65f, 0.55f, 0f))
    }

    fun energy(): EmitterConfig = EmitterConfig().apply {
        maxParticles = 350
        emissionRate = 80f
        lifetimeMin = 0.5f
        lifetimeMax = 1f
        shape = EmitterConfig.Shape.CIRCLE
        radius = 0.5f
        speedMin = 2f
        speedMax = 5f
        direction = 0f
        spread = 360f
        gravityY = 0f
        startSize = 0.14f
        endSize = 0f
        colorStops.clear()
        colorStops += ColorStop(0f, ColorF(0.4f, 1f, 0.9f, 1f))
        colorStops += ColorStop(1f, ColorF(0f, 0.4f, 1f, 0f))
        additive = true
    }

    fun all(): Map<String, () -> EmitterConfig> = mapOf(
        "fire" to ::fire,
        "smoke" to ::smoke,
        "rain" to ::rain,
        "snow" to ::snow,
        "sparks" to ::sparks,
        "magic" to ::magic,
        "explosion" to ::explosion,
        "dust" to ::dust,
        "energy" to ::energy,
    )

    fun create(name: String): EmitterConfig = all()[name]?.invoke() ?: dust()
}

/**
 * Particle system: fixed-capacity pool, deterministic RNG (seeded), so
 * replays and tests are reproducible.
 */
class ParticleSystem(
    val config: EmitterConfig = EmitterConfig(),
    seed: Long = 0L,
) {
    val particles = Array(config.maxParticles.coerceAtLeast(1)) { Particle() }

    private var rngState = if (seed == 0L) 0x9E3779B97F4A7C15UL.toLong() else seed
    private var emitAccumulator = 0f
    private var elapsed = 0f
    private var burstRemaining = 0
    var playing: Boolean = true
    var x: Float = 0f
    var y: Float = 0f

    val activeCount: Int get() = particles.count { it.alive }

    fun restart() {
        particles.forEach { it.alive = false }
        emitAccumulator = 0f
        elapsed = 0f
        burstRemaining = config.burstCount
        if (config.prewarm) {
            val total = config.duration.takeIf { it > 0f } ?: config.lifetimeMax * 2f
            var t = 0f
            val step = 1f / 60f
            while (t < total) {
                update(step)
                t += step
            }
        }
    }

    fun burst() {
        burstRemaining += config.burstCount
    }

    fun update(dt: Float) {
        if (playing) {
            elapsed += dt
            emit(dt)
        }

        for (p in particles) {
            if (!p.alive) continue
            p.life -= dt
            if (p.life <= 0f) {
                p.alive = false
                continue
            }
            p.vx += config.gravityX * dt
            p.vy += config.gravityY * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.rotation += p.angularVelocity * dt

            val t = p.progress
            p.size = MathUtils.lerp(config.startSize, config.endSize, t)
            applyColor(p, t)
        }
    }

    private fun emit(dt: Float) {
        // Continuous emission.
        if (config.emissionRate > 0f && (config.duration <= 0f || elapsed <= config.duration)) {
            emitAccumulator += config.emissionRate * dt
            while (emitAccumulator >= 1f) {
                emitAccumulator -= 1f
                spawnOne()
            }
        }
        // Burst.
        while (burstRemaining > 0) {
            burstRemaining--
            spawnOne()
        }
    }

    private fun spawnOne() {
        val p = particles.firstOrNull { !it.alive } ?: return
        p.alive = true
        p.maxLife = lerpRandom(config.lifetimeMin, config.lifetimeMax)
        p.life = p.maxLife

        when (config.shape) {
            EmitterConfig.Shape.POINT -> { p.x = x; p.y = y }
            EmitterConfig.Shape.CIRCLE -> {
                val angle = nextFloat() * MathUtils.TAU.toFloat()
                val r = kotlin.math.sqrt(nextFloat()) * config.radius
                p.x = x + cos(angle) * r
                p.y = y + sin(angle) * r
            }
            EmitterConfig.Shape.BOX -> {
                p.x = x + (nextFloat() - 0.5f) * config.shapeWidth
                p.y = y + (nextFloat() - 0.5f) * config.shapeHeight
            }
            EmitterConfig.Shape.EDGE -> {
                p.x = x + (nextFloat() - 0.5f) * config.shapeWidth
                p.y = y
            }
        }

        val dirRad = MathUtils.toRadians(config.direction + (nextFloat() - 0.5f) * 2f * config.spread)
        val speed = lerpRandom(config.speedMin, config.speedMax)
        p.vx = cos(dirRad) * speed
        p.vy = sin(dirRad) * speed

        p.size = config.startSize
        p.rotation = if (config.rotationRandom) nextFloat() * 360f else config.startRotation
        p.angularVelocity = lerpRandom(config.angularVelocityMin, config.angularVelocityMax)
        applyColor(p, 0f)
    }

    private fun applyColor(p: Particle, t: Float) {
        val stops = config.colorStops
        if (stops.isEmpty()) return
        val clamped = MathUtils.clamp(t, 0f, 1f)
        var a = stops.first()
        var b = stops.last()
        for (i in 0 until stops.size - 1) {
            if (clamped >= stops[i].time && clamped <= stops[i + 1].time) {
                a = stops[i]
                b = stops[i + 1]
                break
            }
        }
        val span = (b.time - a.time).takeIf { it > 0f } ?: 1f
        val localT = MathUtils.clamp((clamped - a.time) / span, 0f, 1f)
        p.r = MathUtils.lerp(a.color.r, b.color.r, localT)
        p.g = MathUtils.lerp(a.color.g, b.color.g, localT)
        p.b = MathUtils.lerp(a.color.b, b.color.b, localT)
        p.a = MathUtils.lerp(a.color.a, b.color.a, localT)
    }

    private fun lerpRandom(min: Float, max: Float): Float = min + nextFloat() * (max - min)

    /** xorshift64* — deterministic, fast, no allocation. */
    fun nextFloat(): Float {
        var x = rngState
        x = x xor (x shr 12)
        x = x xor (x shl 25)
        x = x xor (x shr 27)
        rngState = x
        val result = (x * 0x2545F4914F6CDD1DL) shl 1
        return ((result ushr 40) and 0xFFFFFF).toFloat() / 0x1000000f
    }

    fun clear() {
        particles.forEach { it.alive = false }
    }
}
