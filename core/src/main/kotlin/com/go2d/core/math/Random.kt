package com.go2d.core.math

/**
 * Deterministic, seedable pseudo random generator (xorshift128). Determinism
 * matters for reproducible physics, particle effects and headless tests.
 */
class Random(seed: Long = System.nanoTime()) {
    private var s0: Long = (seed and 0x1L.inv()) or 1L
    private var s1: Long = (seed * 6364136223846793005L + 1442695040888963407L) or 1L
    private var s2: Long = (seed xor java.lang.Long.parseUnsignedLong("9E3779B97F4A7C15", 16)) or 1L
    private var s3: Long = (seed * 0x2545F4914F6CDD1DL) or 1L
    private var extra = 0L

    init {
        // Warm up to avoid poor initial states.
        repeat(8) { nextLong() }
    }

    fun setSeed(seed: Long) {
        s0 = seed or 1L
        s1 = (seed * 6364136223846793005L + 1442695040888963407L) or 1L
        s2 = (seed xor java.lang.Long.parseUnsignedLong("9E3779B97F4A7C15", 16)) or 1L
        s3 = (seed * 0x2545F4914F6CDD1DL) or 1L
        repeat(8) { nextLong() }
    }

    fun nextInt(): Int = (nextLong() ushr 32).toInt()

    /** Uniform int in [from, until). */
    fun nextInt(from: Int, until: Int): Int {
        if (until <= from) return from
        val range = (until - from).toLong() and 0xFFFFFFFFL
        return from + ((nextLong() ushr 33) % range).toInt()
    }

    /** Uniform int in [0, until). */
    fun nextInt(until: Int): Int = if (until <= 0) 0 else nextInt(0, until)

    fun nextFloat(): Float = ((nextLong() ushr 40).toInt() and 0xFFFFFF) / 16777216f

    /** Uniform float in [min, max). */
    fun nextFloat(min: Float, max: Float): Float = min + nextFloat() * (max - min)

    fun nextDouble(): Double = nextFloat().toDouble()

    fun nextBoolean(): Boolean = (nextLong() and 1L) != 0L

    /** Approximately normal distribution (sum of 3 uniforms). */
    fun nextGaussian(): Double {
        val u1 = (nextFloat() + 1e-6).toDouble()
        val u2 = nextFloat().toDouble()
        return kotlin.math.sqrt(-2.0 * kotlin.math.ln(u1)) * kotlin.math.cos(2.0 * Math.PI * u2)
    }

    fun nextLong(): Long {
        var s1 = this.s1
        val s0 = this.s0
        val result = s0 + s3
        val t = s1 shl 23
        this.s2 = this.s2 xor s0
        this.s3 = this.s3 xor s1
        this.s1 = this.s1 xor s2
        this.s0 = this.s0 xor s3
        this.s2 = this.s2 xor t
        this.s3 = (this.s3 shl 41) or (this.s3 ushr 23)
        this.s3 = this.s3 xor result
        this.s1 = s1
        return result
    }

    companion object {
        /** Convenience uniform float in [0,1). */
        fun float(rng: Random = default): Float = rng.nextFloat()

        private val default = Random(0x5EEDL)
    }
}

/** Shared deterministic generator for engine systems. */
object EngineRandom {
    val random = Random(0xC0FFEE)

    fun reset(seed: Long = 0xC0FFEE) = random.setSeed(seed)
    fun float(): Float = random.nextFloat()
    fun range(min: Float, max: Float): Float = random.nextFloat(min, max)
    fun int(from: Int, until: Int): Int = random.nextInt(from, until)
    fun chance(p: Float): Boolean = random.nextFloat() < p
}
