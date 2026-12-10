package com.go2d.engine.render

import com.go2d.core.math.Color
import com.go2d.core.math.MathUtils
import com.go2d.core.math.Random
import com.go2d.core.math.Vector2
import com.go2d.core.util.FastList

/** Where new particles are spawned. */
enum class EmissionShape { POINT, CIRCLE, BOX, RING, CONE }

/** Named particle blend modes. */
enum class ParticleBlend { NORMAL, ADDITIVE, MULTIPLY, SCREEN }

/** Piecewise-linear curve for size/alpha/speed over a particle's life. */
class ParticleCurve {
    val times = ArrayList<Float>()
    val values = ArrayList<Float>()

    fun add(time: Float, value: Float): ParticleCurve {
        val t = MathUtils.clamp01(time)
        var inserted = false
        for (i in times.indices) {
            if (t < times[i]) {
                times.add(i, t); values.add(i, value); inserted = true; break
            }
        }
        if (!inserted) { times.add(t); values.add(value) }
        return this
    }

    fun sample(time: Float): Float {
        if (times.isEmpty()) return 1f
        if (time <= times.first()) return values.first()
        if (time >= times.last()) return values.last()
        for (i in 1 until times.size) {
            if (time <= times[i]) {
                val t = (time - times[i - 1]) / (times[i] - times[i - 1])
                return MathUtils.lerp(values[i - 1], values[i], t)
            }
        }
        return values.last()
    }

    fun copy(): ParticleCurve {
        val c = ParticleCurve()
        c.times.addAll(times); c.values.addAll(values)
        return c
    }

    fun clear() { times.clear(); values.clear() }
}

/**
 * Authoring data for a particle emitter. Serializable and editable in the
 * particle editor.
 */
class ParticleEmitterConfig(
    var id: String = "emitter",
    var name: String = "Emitter"
) {
    var textureId: String = ""
    var atlasRegion: String = ""
    var lifetime: Float = 1f
    var lifetimeVariance: Float = 0.2f
    var speed: Float = 60f
    var speedVariance: Float = 0.25f
    var directionDeg: Float = -90f
    var spreadDeg: Float = 30f
    var acceleration: Vector2 = Vector2(0f, 0f)
    var gravity: Vector2 = Vector2(0f, 98f)
    var drag: Float = 0f
    var startSize: Float = 12f
    var endSize: Float = 4f
    var sizeVariance: Float = 0.2f
    var startRotationDeg: Float = 0f
    var endRotationDeg: Float = 0f
    var angularVelocityDeg: Float = 0f
    var startColor: Color = Color.WHITE.clone()
    var endColor: Color = Color.WHITE.clone()
    var alphaOverLife: ParticleCurve = ParticleCurve().add(0f, 1f).add(1f, 0f)
    var sizeOverLife: ParticleCurve? = null
    var emissionRate: Float = 40f
    var maxParticles: Int = 128
    var emissionShape: EmissionShape = EmissionShape.POINT
    var emissionRadius: Float = 8f
    var emissionBox: Vector2 = Vector2(16f, 16f)
    var emissionOffset: Vector2 = Vector2()
    var blendMode: BlendMode = BlendMode.ADDITIVE
    var particleBlend: ParticleBlend = ParticleBlend.ADDITIVE
    var layer: Int = 0
    var order: Int = 0
    var localSpace: Boolean = false
    var stretchWithVelocity: Boolean = false
    var oneShot: Boolean = false
    var loops: Int = -1
    var duration: Float = 1f
    var collisionEnabled: Boolean = false
    var collisionBounce: Float = 0.3f
    var collisionKill: Boolean = false
    var worldSpace: Boolean = false
    var seed: Long = 0xC0FFEE
    var velocityInheritance: Float = 0f
    var subEmitters: MutableList<String> = ArrayList()
    var gravityScale: Float = 1f
    var premultiplyAlpha: Boolean = true
    var zIndex: Float = 0f

    fun copy(): ParticleEmitterConfig = ParticleEmitterConfig(id, name).also {
        it.textureId = textureId; it.atlasRegion = atlasRegion
        it.lifetime = lifetime; it.lifetimeVariance = lifetimeVariance
        it.speed = speed; it.speedVariance = speedVariance
        it.directionDeg = directionDeg; it.spreadDeg = spreadDeg
        it.acceleration = acceleration.clone(); it.gravity = gravity.clone()
        it.drag = drag
        it.startSize = startSize; it.endSize = endSize; it.sizeVariance = sizeVariance
        it.startRotationDeg = startRotationDeg; it.endRotationDeg = endRotationDeg
        it.angularVelocityDeg = angularVelocityDeg
        it.startColor = startColor.clone(); it.endColor = endColor.clone()
        it.alphaOverLife = alphaOverLife.copy()
        it.sizeOverLife = sizeOverLife?.copy()
        it.emissionRate = emissionRate; it.maxParticles = maxParticles
        it.emissionShape = emissionShape; it.emissionRadius = emissionRadius
        it.emissionBox = emissionBox.clone(); it.emissionOffset = emissionOffset.clone()
        it.blendMode = blendMode; it.particleBlend = particleBlend
        it.layer = layer; it.order = order
        it.localSpace = localSpace; it.stretchWithVelocity = stretchWithVelocity
        it.oneShot = oneShot; it.loops = loops; it.duration = duration
        it.collisionEnabled = collisionEnabled; it.collisionBounce = collisionBounce
        it.collisionKill = collisionKill; it.worldSpace = worldSpace
        it.seed = seed; it.velocityInheritance = velocityInheritance
        it.subEmitters.addAll(subEmitters)
        it.gravityScale = gravityScale; it.premultiplyAlpha = premultiplyAlpha
        it.zIndex = zIndex
    }

    companion object {
        fun preset(name: String): ParticleEmitterConfig {
            val c = ParticleEmitterConfig(name.lowercase(), name)
            when (name.lowercase()) {
                "fire" -> {
                    c.lifetime = 0.9f; c.lifetimeVariance = 0.4f
                    c.speed = 40f; c.speedVariance = 0.5f
                    c.directionDeg = -90f; c.spreadDeg = 28f
                    c.gravity = Vector2(0f, -60f); c.drag = 1.2f
                    c.startSize = 26f; c.endSize = 2f
                    c.startColor = Color(1f, 0.75f, 0.2f); c.endColor = Color(0.6f, 0.05f, 0.02f)
                    c.emissionRate = 80f; c.maxParticles = 256
                    c.emissionShape = EmissionShape.CIRCLE; c.emissionRadius = 6f
                    c.blendMode = BlendMode.ADDITIVE
                }
                "smoke" -> {
                    c.lifetime = 2.2f; c.lifetimeVariance = 0.4f
                    c.speed = 22f; c.speedVariance = 0.5f
                    c.directionDeg = -90f; c.spreadDeg = 22f
                    c.gravity = Vector2(0f, -14f); c.drag = 0.8f
                    c.startSize = 18f; c.endSize = 60f
                    c.startColor = Color(0.25f, 0.25f, 0.28f, 0.55f); c.endColor = Color(0.55f, 0.55f, 0.6f, 0f)
                    c.emissionRate = 22f; c.maxParticles = 96
                    c.blendMode = BlendMode.NORMAL
                }
                "rain" -> {
                    c.lifetime = 1.4f; c.lifetimeVariance = 0.1f
                    c.speed = 620f; c.speedVariance = 0.15f
                    c.directionDeg = 80f; c.spreadDeg = 6f
                    c.gravity = Vector2(0f, 220f)
                    c.startSize = 2f; c.endSize = 2f
                    c.startColor = Color(0.55f, 0.7f, 1f, 0.7f); c.endColor = Color(0.55f, 0.7f, 1f, 0.7f)
                    c.emissionRate = 160f; c.maxParticles = 400
                    c.emissionShape = EmissionShape.BOX; c.emissionBox = Vector2(500f, 4f)
                    c.blendMode = BlendMode.NORMAL
                }
                "snow" -> {
                    c.lifetime = 4.5f; c.lifetimeVariance = 0.4f
                    c.speed = 38f; c.speedVariance = 0.6f
                    c.directionDeg = 90f; c.spreadDeg = 25f
                    c.gravity = Vector2(0f, 26f)
                    c.startSize = 3f; c.endSize = 2.5f
                    c.startColor = Color(1f, 1f, 1f, 0.95f); c.endColor = Color(1f, 1f, 1f, 0.95f)
                    c.emissionRate = 30f; c.maxParticles = 200
                    c.emissionShape = EmissionShape.BOX; c.emissionBox = Vector2(400f, 4f)
                    c.blendMode = BlendMode.NORMAL
                }
                "sparks" -> {
                    c.lifetime = 0.6f; c.lifetimeVariance = 0.5f
                    c.speed = 240f; c.speedVariance = 0.6f
                    c.directionDeg = 0f; c.spreadDeg = 180f
                    c.gravity = Vector2(0f, 320f)
                    c.startSize = 3f; c.endSize = 1f
                    c.startColor = Color(1f, 0.95f, 0.5f); c.endColor = Color(1f, 0.3f, 0.05f)
                    c.emissionRate = 200f; c.maxParticles = 256
                    c.blendMode = BlendMode.ADDITIVE
                }
                "magic" -> {
                    c.lifetime = 1.4f; c.lifetimeVariance = 0.5f
                    c.speed = 26f; c.speedVariance = 0.7f
                    c.directionDeg = -90f; c.spreadDeg = 180f
                    c.gravity = Vector2(0f, -18f); c.drag = 1.4f
                    c.startSize = 5f; c.endSize = 1f
                    c.startColor = Color(0.7f, 0.4f, 1f, 0.9f); c.endColor = Color(0.2f, 0.9f, 1f, 0f)
                    c.emissionRate = 55f; c.maxParticles = 160
                    c.emissionShape = EmissionShape.RING; c.emissionRadius = 12f
                    c.blendMode = BlendMode.ADDITIVE
                }
                "explosion" -> {
                    c.oneShot = true; c.duration = 0.05f
                    c.lifetime = 0.8f; c.lifetimeVariance = 0.6f
                    c.speed = 220f; c.speedVariance = 0.7f
                    c.directionDeg = 0f; c.spreadDeg = 360f
                    c.gravity = Vector2(0f, 120f); c.drag = 2.2f
                    c.startSize = 20f; c.endSize = 3f
                    c.startColor = Color(1f, 0.8f, 0.3f); c.endColor = Color(0.5f, 0.05f, 0.02f)
                    c.emissionRate = 300f; c.maxParticles = 256
                    c.emissionShape = EmissionShape.CIRCLE; c.emissionRadius = 4f
                    c.blendMode = BlendMode.ADDITIVE
                }
                "dust" -> {
                    c.lifetime = 1.1f; c.lifetimeVariance = 0.5f
                    c.speed = 14f; c.speedVariance = 0.8f
                    c.directionDeg = -90f; c.spreadDeg = 60f
                    c.gravity = Vector2(0f, 6f); c.drag = 1.8f
                    c.startSize = 8f; c.endSize = 16f
                    c.startColor = Color(0.6f, 0.55f, 0.45f, 0.45f); c.endColor = Color(0.6f, 0.55f, 0.45f, 0f)
                    c.emissionRate = 20f; c.maxParticles = 80
                    c.blendMode = BlendMode.NORMAL
                }
                "energy" -> {
                    c.lifetime = 0.7f; c.lifetimeVariance = 0.4f
                    c.speed = 140f; c.speedVariance = 0.5f
                    c.directionDeg = 0f; c.spreadDeg = 360f
                    c.acceleration = Vector2(0f, 0f)
                    c.startSize = 6f; c.endSize = 10f
                    c.startColor = Color(0.3f, 1f, 0.8f); c.endColor = Color(0.1f, 0.4f, 1f)
                    c.emissionRate = 90f; c.maxParticles = 200
                    c.emissionShape = EmissionShape.RING; c.emissionRadius = 20f
                    c.blendMode = BlendMode.ADDITIVE
                }
                else -> { /* custom */ }
            }
            return c
        }
    }
}

/** Runtime particle state. */
class Particle {
    var active: Boolean = false
    var position: Vector2 = Vector2()
    var velocity: Vector2 = Vector2()
    var life: Float = 0f
    var maxLife: Float = 1f
    var size: Float = 1f
    var rotation: Float = 0f
    var angularVelocity: Float = 0f
    var color: Color = Color.WHITE.clone()
    var alpha: Float = 1f
    var seed: Float = 0f
    var bounced: Boolean = false

    fun reset() {
        active = false
        position.setZero(); velocity.setZero()
        life = 0f; maxLife = 1f; size = 1f; rotation = 0f
        angularVelocity = 0f; color.set(1f, 1f, 1f, 1f); alpha = 1f
        seed = 0f; bounced = false
    }
}

/**
 * CPU particle emitter with pooling and deterministic emission. Supports
 * emission shapes, curves, gravity, drag, velocity inheritance and simple
 * world collision via a callback.
 */
class ParticleEmitter(
    var config: ParticleEmitterConfig,
    var position: Vector2 = Vector2(),
    var rotationDeg: Float = 0f
) {
    private val particles = ArrayList<Particle>(config.maxParticles.coerceAtMost(4096))
    private val rng = Random(config.seed)
    var emitting: Boolean = true
    var elapsed: Float = 0f
    var emitAccumulator: Float = 0f
    var loopCount: Int = 0
    var finished: Boolean = false
    var activeCount: Int = 0
        private set

    init {
        repeat(config.maxParticles.coerceAtMost(4096)) { particles.add(Particle()) }
    }

    fun reset() {
        for (p in particles) p.reset()
        rng.setSeed(config.seed)
        emitting = true
        elapsed = 0f; emitAccumulator = 0f; loopCount = 0; finished = false
        activeCount = 0
    }

    fun burst(count: Int) {
        for (i in 0 until count) spawn()
    }

    fun update(dt: Float, collisionCallback: ((Particle, Vector2) -> Unit)? = null, spawnBudget: Int = Int.MAX_VALUE) {
        if (!emitting) {
            // Keep simulating existing particles.
        } else if (config.oneShot) {
            burst(config.maxParticles.coerceAtMost(256))
            emitting = false
            finished = true
        } else {
            elapsed += dt
            if (config.loops >= 0 && loopCount >= config.loops && elapsed >= config.duration) {
                emitting = false
                finished = true
            }
            emitAccumulator += dt * config.emissionRate
            var spawned = 0
            while (emitAccumulator >= 1f) {
                emitAccumulator -= 1f
                if (activeCount + spawned < config.maxParticles && activeCount + spawned < spawnBudget) {
                    if (spawn()) spawned++
                }
            }
        }

        var active = 0
        for (p in particles) {
            if (!p.active) continue
            p.life += dt
            if (p.life >= p.maxLife) {
                p.active = false
                continue
            }
            val t = p.life / p.maxLife
            // velocity integration
            val accelX = config.acceleration.x + config.gravity.x * config.gravityScale
            val accelY = config.acceleration.y + config.gravity.y * config.gravityScale
            p.velocity.x += accelX * dt
            p.velocity.y += accelY * dt
            if (config.drag > 0f) {
                val d = kotlin.math.exp(-config.drag * dt)
                p.velocity.x *= d; p.velocity.y *= d
            }
            p.position.x += p.velocity.x * dt
            p.position.y += p.velocity.y * dt
            p.rotation += MathUtils.degToRad(p.angularVelocity) * dt
            p.alpha = config.alphaOverLife.sample(t)
            val sizeT = config.sizeOverLife?.sample(t) ?: (1f - t)
            p.size = MathUtils.lerp(config.startSize, config.endSize, sizeT)
            p.color.set(
                MathUtils.lerp(config.startColor.r, config.endColor.r, t),
                MathUtils.lerp(config.startColor.g, config.endColor.g, t),
                MathUtils.lerp(config.startColor.b, config.endColor.b, t),
                MathUtils.lerp(config.startColor.a, config.endColor.a, t)
            )
            if (config.collisionEnabled && collisionCallback != null && !p.bounced) {
                collisionCallback(p, p.position)
            }
            active++
        }
        activeCount = active
    }

    private fun spawn(): Boolean {
        val p = particles.firstOrNull { !it.active } ?: return false
        p.reset()
        p.active = true
        p.seed = rng.nextFloat()
        p.maxLife = (config.lifetime * (1f + (rng.nextFloat() * 2f - 1f) * config.lifetimeVariance)).coerceAtLeast(0.02f)
        p.life = 0f
        p.size = config.startSize * (1f + (rng.nextFloat() * 2f - 1f) * config.sizeVariance)
        val spread = MathUtils.degToRad(config.spreadDeg)
        val base = MathUtils.degToRad(config.directionDeg) + rotationDeg * MathUtils.DEG2RAD
        val angle = base + (rng.nextFloat() * 2f - 1f) * spread * 0.5f
        val speed = config.speed * (1f + (rng.nextFloat() * 2f - 1f) * config.speedVariance)
        p.velocity.set(kotlin.math.cos(angle) * speed, kotlin.math.sin(angle) * speed)
        val spawn = sampleEmissionShape()
        p.position.set(position.x + spawn.x + config.emissionOffset.x, position.y + spawn.y + config.emissionOffset.y)
        p.rotation = config.startRotationDeg + (rng.nextFloat() * 2f - 1f) * 20f
        p.angularVelocity = config.angularVelocityDeg
        p.color.set(config.startColor)
        return true
        p.alpha = config.alphaOverLife.sample(0f)
        p.bounced = false
    }

    private fun sampleEmissionShape(): Vector2 {
        return when (config.emissionShape) {
            EmissionShape.POINT -> Vector2()
            EmissionShape.CIRCLE -> {
                val a = rng.nextFloat() * MathUtils.TWO_PI
                val r = rng.nextFloat() * config.emissionRadius
                Vector2(kotlin.math.cos(a) * r, kotlin.math.sin(a) * r)
            }
            EmissionShape.RING -> {
                val a = rng.nextFloat() * MathUtils.TWO_PI
                Vector2(kotlin.math.cos(a) * config.emissionRadius, kotlin.math.sin(a) * config.emissionRadius)
            }
            EmissionShape.BOX -> Vector2(
                (rng.nextFloat() * 2f - 1f) * config.emissionBox.x * 0.5f,
                (rng.nextFloat() * 2f - 1f) * config.emissionBox.y * 0.5f
            )
            EmissionShape.CONE -> {
                val a = MathUtils.degToRad(config.directionDeg) + (rng.nextFloat() * 2f - 1f) * MathUtils.degToRad(config.spreadDeg) * 0.5f
                val r = rng.nextFloat() * config.emissionRadius
                Vector2(kotlin.math.cos(a) * r, kotlin.math.sin(a) * r)
            }
        }
    }

    fun draw(batch: SpriteBatch) {
        for (p in particles) {
            if (!p.active) continue
            val draw = SpriteDraw()
            draw.textureId = config.textureId
            draw.u = 0f; draw.v = 0f; draw.u2 = 1f; draw.v2 = 1f
            draw.x = p.position.x
            draw.y = p.position.y
            val stretch = if (config.stretchWithVelocity) (1f + p.velocity.length() * 0.002f) else 1f
            draw.width = p.size * stretch
            draw.height = p.size / stretch
            draw.rotationDeg = MathUtils.radToDeg(p.rotation)
            draw.color = p.color
            draw.alpha = p.alpha
            draw.layer = config.layer
            draw.order = config.order
            draw.shaderId = "sprite"
            draw.blendMode = config.blendMode
            draw.emission = if (config.blendMode == BlendMode.ADDITIVE) 1f else 0f
            batch.draw(draw)
        }
    }
}

/** Manages all active emitters with a shared particle budget. */
class ParticleSystem(var maxParticles: Int = 2048) {
    val emitters = ArrayList<ParticleEmitter>(16)
    var totalActive: Int = 0
        private set

    fun addEmitter(emitter: ParticleEmitter): ParticleEmitter {
        emitters.add(emitter)
        return emitter
    }

    fun createEmitter(config: ParticleEmitterConfig, position: Vector2): ParticleEmitter =
        addEmitter(ParticleEmitter(config, position))

    fun removeEmitter(emitter: ParticleEmitter) { emitters.remove(emitter) }
    fun clear() = emitters.clear()

    fun update(dt: Float, collisionCallback: ((Particle, Vector2) -> Unit)? = null) {
        var total = 0
        val previousTotal = totalActive
        val iterator = emitters.iterator()
        while (iterator.hasNext()) {
            val e = iterator.next()
            // Reserve room for the other emitters so the global budget holds.
            val others = (previousTotal - e.activeCount).coerceAtLeast(0)
            val allowed = (maxParticles - others).coerceAtLeast(0)
            e.update(dt, collisionCallback, allowed)
            total += e.activeCount
            if (e.finished && e.activeCount == 0 && e.config.oneShot) iterator.remove()
        }
        totalActive = total
    }

    fun draw(batch: SpriteBatch) {
        for (e in emitters) e.draw(batch)
    }

    fun emittersAt(position: Vector2, radius: Float): List<ParticleEmitter> =
        emitters.filter { it.position.distance(position) <= radius }

    fun stats(): String = "ParticleSystem(emitters=${emitters.size}, active=$totalActive, budget=$maxParticles)"
}
