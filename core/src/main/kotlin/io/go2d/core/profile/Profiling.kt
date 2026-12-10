package io.go2d.core.profile

import io.go2d.core.events.EngineEvent
import io.go2d.core.events.EventBus

/**
 * Performance monitoring: FPS, frame time, memory, draw calls, CPU/GPU timers.
 * Pure data collection — the editor overlay renders it, the runtime feeds it.
 */

data class FrameSample(
    val frame: Long,
    val frameMs: Float,
    val fps: Int,
    val heapUsedBytes: Long,
    val drawCalls: Int,
    val sprites: Int,
    val entities: Int,
    val physicsMs: Float,
    val scriptMs: Float,
    val renderMs: Float,
)

/** Rolling window statistics for a metric. */
class RollingStat(val windowSize: Int = 120) {
    private val samples = ArrayDeque<Float>(windowSize)

    fun push(value: Float) {
        samples.addLast(value)
        while (samples.size > windowSize) samples.removeFirst()
    }

    val count: Int get() = samples.size
    val last: Float get() = samples.lastOrNull() ?: 0f
    val min: Float get() = samples.minOrNull() ?: 0f
    val max: Float get() = samples.maxOrNull() ?: 0f
    val avg: Float get() = if (samples.isEmpty()) 0f else samples.average().toFloat()
    val p95: Float get() {
        if (samples.isEmpty()) return 0f
        val sorted = samples.sorted()
        val idx = ((sorted.size - 1) * 0.95).toInt()
        return sorted[idx]
    }
}

/**
 * Hierarchical CPU profiler. Sections nest; each [section] call adds to its
 * named bucket. Designed for zero-allocation in steady state (string keys are
 * interned by the caller via [sectionId]).
 */
class Profiler {

    class SectionStat {
        var totalMs: Float = 0f
        var calls: Long = 0
        var maxMs: Float = 0f
        var lastMs: Float = 0f
        val history = RollingStat(240)
    }

    private val stats = HashMap<String, SectionStat>()
    private val stack = ArrayDeque<String>()
    private val startTimes = ArrayDeque<Long>()

    var enabled: Boolean = true
    var onFrame: ((Profiler) -> Unit)? = null

    fun beginFrame() {
        if (!enabled) return
        stats.values.forEach {
            it.history.push(it.lastMs)
            it.lastMs = 0f
        }
    }

    inline fun <T> section(name: String, block: () -> T): T {
        val start = beginSection(name)
        try {
            return block()
        } finally {
            endSection(start)
        }
    }

    fun beginSection(name: String): Long {
        if (!enabled) return 0L
        stack.addLast(name)
        startTimes.addLast(System.nanoTime())
        return System.nanoTime()
    }

    fun endSection(startNanos: Long) {
        if (!enabled) return
        val name = stack.removeLastOrNull() ?: return
        startTimes.removeLastOrNull()
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000f
        val stat = stats.getOrPut(name) { SectionStat() }
        stat.totalMs += elapsedMs
        stat.calls++
        stat.lastMs += elapsedMs
        stat.maxMs = maxOf(stat.maxMs, elapsedMs)
    }

    fun stat(name: String): SectionStat? = stats[name]
    fun stats(): Map<String, SectionStat> = stats
    fun reset() {
        stats.clear()
        stack.clear()
        startTimes.clear()
    }
}

/**
 * Frame monitor: computes FPS / frame-time / memory once per frame and
 * publishes [EngineEvent.FrameStats] for the HUD and console.
 */
class FrameMonitor(private val publishEvents: Boolean = true) {

    var targetFps: Int = 60
    var onSample: ((FrameSample) -> Unit)? = null

    val frameTime = RollingStat(120)
    val fpsStat = RollingStat(120)
    val drawCalls = RollingStat(120)

    var currentFps: Int = 0
        private set
    var currentFrameMs: Float = 0f
        private set
    var frameIndex: Long = 0
        private set

    private var lastNano = 0L
    private var fpsAccumulator = 0f
    private var fpsFrames = 0
    private var heapWarmup = 10

    fun beginFrame() {
        val now = System.nanoTime()
        if (lastNano != 0L) {
            val dtMs = (now - lastNano) / 1_000_000f
            currentFrameMs = dtMs
            frameTime.push(dtMs)
            fpsAccumulator += dtMs
            fpsFrames++
            if (fpsAccumulator >= 250f) {
                currentFps = (fpsFrames * 1000f / fpsAccumulator).toInt()
                fpsStat.push(currentFps.toFloat())
                fpsAccumulator = 0f
                fpsFrames = 0
            }
        }
        lastNano = now
        frameIndex++
    }

    fun endFrame(drawCallsNow: Int, entities: Int, physicsMs: Float = 0f, scriptMs: Float = 0f, renderMs: Float = 0f) {
        drawCalls.push(drawCallsNow.toFloat())
        val heap = usedHeapBytes()
        val sample = FrameSample(
            frame = frameIndex,
            frameMs = currentFrameMs,
            fps = currentFps,
            heapUsedBytes = heap,
            drawCalls = drawCallsNow,
            sprites = drawCallsNow,
            entities = entities,
            physicsMs = physicsMs,
            scriptMs = scriptMs,
            renderMs = renderMs,
        )
        onSample?.invoke(sample)
        if (publishEvents && frameIndex % 30L == 0L) {
            EventBus.publish(EngineEvent.FrameStats(currentFps, currentFrameMs, drawCallsNow, entities))
        }
    }

    fun usedHeapBytes(): Long {
        val rt = Runtime.getRuntime()
        if (heapWarmup > 0) {
            heapWarmup--
            System.gc()
        }
        return rt.totalMemory() - rt.freeMemory()
    }

    fun heapUsedMb(): Float = usedHeapBytes() / (1024f * 1024f)

    fun report(): String = buildString {
        append("fps=").append(currentFps)
        append(" frame=").append(String.format("%.2f", currentFrameMs)).append("ms")
        append(" heap=").append(String.format("%.1f", heapUsedMb())).append("MB")
        append(" draw=").append(drawCalls.last.toInt())
    }
}

/** Adaptive quality tiers mapped to device classes. */
enum class QualityPreset(
    val display: String,
    val maxLights: Int,
    val postProcessing: Boolean,
    val shadowResolution: Int,
    val particleScale: Float,
    val targetFps: Int,
    val textureCompression: Boolean,
) {
    LOW("Low-end", 4, false, 256, 0.5f, 30, true),
    MEDIUM("Mid-range", 8, true, 512, 0.75f, 60, true),
    HIGH("High-end", 16, true, 1024, 1f, 60, false),
    ULTRA("Ultra", 32, true, 2048, 1f, 120, false);

    companion object {
        fun fromName(name: String): QualityPreset =
            entries.firstOrNull { it.name.equals(name, true) } ?: MEDIUM
    }
}

/**
 * Picks a preset from device heuristics (screen size, heap class, cores).
 * Called once at startup; the editor can override it manually.
 */
object QualitySelector {
    fun recommend(
        totalHeapMb: Long,
        cores: Int,
        screenWidthPx: Int,
    ): QualityPreset = when {
        totalHeapMb <= 1024 || cores <= 2 || screenWidthPx <= 720 -> QualityPreset.LOW
        totalHeapMb <= 2048 || cores <= 4 -> QualityPreset.MEDIUM
        totalHeapMb <= 4096 || cores <= 8 -> QualityPreset.HIGH
        else -> QualityPreset.ULTRA
    }
}
