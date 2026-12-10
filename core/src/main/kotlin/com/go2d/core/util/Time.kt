package com.go2d.core.util

import kotlin.math.max
import kotlin.math.min

/** Monotonic stopwatch. */
class Stopwatch {
    private var startNs = System.nanoTime()
    private var accumulatedNs = 0L
    private var running = true

    fun start() { startNs = System.nanoTime(); running = true }
    fun stop() { if (running) { accumulatedNs += System.nanoTime() - startNs; running = false } }
    fun reset() { startNs = System.nanoTime(); accumulatedNs = 0L; running = true }

    fun elapsedNs(): Long =
        accumulatedNs + (if (running) System.nanoTime() - startNs else 0L)

    fun elapsedMs(): Double = elapsedNs() / 1_000_000.0
    fun elapsedSeconds(): Double = elapsedNs() / 1_000_000_000.0

    companion object {
        fun startNew(): Stopwatch = Stopwatch()
    }
}

/**
 * Frame clock with a fixed-timestep accumulator, time scaling, frame limiting
 * and spike clamping. This is the engine's authoritative time source.
 */
class Clock(
    val fixedDelta: Float = 1f / 60f,
    var timeScale: Float = 1f,
    var maxFrameDelta: Float = 0.25f
) {
    var frameTime: Float = 0f
        private set
    var deltaTime: Float = 0f
        private set
    var fixedTime: Float = 0f
        private set
    var elapsed: Float = 0f
        private set
    var frameCount: Long = 0
        private set
    var fixedSteps: Int = 0
        private set
    var accumulator: Float = 0f
        private set

    private var lastNs = System.nanoTime()

    /** Advances the clock; returns the number of fixed steps to run. */
    fun update(): Int {
        val now = System.nanoTime()
        var dt = (now - lastNs) / 1_000_000_000f
        lastNs = now
        if (dt > maxFrameDelta) dt = maxFrameDelta
        if (dt < 0f) dt = 0f
        frameTime = dt
        deltaTime = dt * timeScale
        elapsed += deltaTime
        frameCount++
        accumulator += deltaTime
        var steps = 0
        val maxSteps = 8
        while (accumulator >= fixedDelta && steps < maxSteps) {
            fixedTime += fixedDelta
            accumulator -= fixedDelta
            fixedSteps++
            steps++
        }
        if (steps >= maxSteps) accumulator = 0f
        return steps
    }

    /** Updates using an explicit delta (editor preview, tests, replays). */
    fun advance(dtSeconds: Float): Int {
        var dt = dtSeconds.coerceIn(0f, maxFrameDelta)
        frameTime = dt
        deltaTime = dt * timeScale
        elapsed += deltaTime
        frameCount++
        accumulator += deltaTime
        var steps = 0
        while (accumulator >= fixedDelta && steps < 8) {
            fixedTime += fixedDelta
            accumulator -= fixedDelta
            fixedSteps++
            steps++
        }
        return steps
    }

    fun reset() {
        lastNs = System.nanoTime()
        frameTime = 0f; deltaTime = 0f; fixedTime = 0f; elapsed = 0f
        frameCount = 0; fixedSteps = 0; accumulator = 0f
    }
}

/**
 * Lightweight job scheduler. This is the engine's coroutine-style async layer
 * for the JVM core: jobs are data, updated once per frame, and never allocate
 * closures during gameplay. The Android layer uses the same contract on top of
 * kotlinx.coroutines for IO work.
 */
interface Job {
    val id: Int
    val isDone: Boolean
    fun update(dt: Float): Boolean
    fun cancel()
}

class Scheduler {
    private val jobs = FastList<Job>(32)
    private var nextId = 1
    var updateCount: Int = 0
        private set

    fun schedule(delaySeconds: Float, action: () -> Unit): Job {
        return add(DelayedJob(nextId++, delaySeconds) { action() })
    }

    /** Repeats [action] every [intervalSeconds] until cancelled. */
    fun every(intervalSeconds: Float, action: () -> Unit): Job {
        return add(IntervalJob(nextId++, intervalSeconds) { action() })
    }

    fun after(seconds: Float, action: () -> Unit): Job = schedule(seconds, action)

    fun add(job: Job): Job {
        jobs.add(job)
        return job
    }

    fun update(dt: Float) {
        updateCount++
        var i = 0
        while (i < jobs.size) {
            val job = jobs[i]
            if (job.isDone || job.update(dt)) {
                jobs.swapRemove(i)
                continue
            }
            i++
        }
    }

    fun cancelAll() {
        for (i in 0 until jobs.size) jobs[i].cancel()
        jobs.clear()
    }

    fun clearFinished() {
        var i = 0
        while (i < jobs.size) {
            if (jobs[i].isDone) jobs.swapRemove(i) else i++
        }
    }

    private inner class DelayedJob(
        override val id: Int,
        private var remaining: Float,
        private val action: () -> Unit
    ) : Job {
        private var fired = false
        override var isDone = false
            private set

        override fun update(dt: Float): Boolean {
            if (isDone) return true
            remaining -= dt
            if (remaining <= 0f) {
                isDone = true
                fired = true
                try { action() } catch (t: Throwable) { Logger.e("Scheduler", "Job failed", t) }
            }
            return isDone
        }

        override fun cancel() { isDone = true }
        override fun toString() = "DelayedJob($id, remaining=$remaining, fired=$fired)"
    }

    private inner class IntervalJob(
        override val id: Int,
        private val interval: Float,
        private val action: () -> Unit
    ) : Job {
        private var acc = 0f
        override var isDone = false
            private set

        override fun update(dt: Float): Boolean {
            if (isDone) return true
            acc += dt
            if (acc >= interval) {
                acc -= interval
                try { action() } catch (t: Throwable) { Logger.e("Scheduler", "Job failed", t) }
            }
            return false
        }

        override fun cancel() { isDone = true }
    }
}

/** FPS counter with smoothed and percentile statistics. */
class FPSCounter(private val windowSize: Int = 120) {
    private val samples = RingBuffer<Float>(windowSize)
    var current: Float = 0f
        private set
    var average: Float = 0f
        private set
    var min: Float = Float.MAX_VALUE
        private set
    var max: Float = 0f
        private set
    var frameTimeMs: Float = 0f
        private set

    fun sample(dtSeconds: Float) {
        val fps = if (dtSeconds > 1e-6f) 1f / dtSeconds else 0f
        samples.add(fps)
        current = fps
        frameTimeMs = dtSeconds * 1000f
        var sum = 0f
        var lo = Float.MAX_VALUE
        var hi = 0f
        for (i in 0 until samples.size) {
            val v = samples.get(i) ?: continue
            sum += v
            if (v < lo) lo = v
            if (v > hi) hi = v
        }
        if (samples.size > 0) {
            average = sum / samples.size
            min = if (lo == Float.MAX_VALUE) 0f else lo
            max = hi
        }
    }

    fun reset() {
        samples.clear()
        current = 0f; average = 0f; min = Float.MAX_VALUE; max = 0f; frameTimeMs = 0f
    }
}

/** Runtime memory statistics (JVM/Android compatible via Runtime). */
object MemoryMonitor {
    fun usedBytes(): Long {
        val rt = Runtime.getRuntime()
        return rt.totalMemory() - rt.freeMemory()
    }

    fun totalBytes(): Long = Runtime.getRuntime().totalMemory()
    fun freeBytes(): Long = Runtime.getRuntime().freeMemory()
    fun maxBytes(): Long = Runtime.getRuntime().maxMemory()

    fun usedMB(): Double = usedBytes() / (1024.0 * 1024.0)

    fun snapshotGc() {
        System.gc()
    }
}

/** Unique id generator (monotonic). */
object IdGenerator {
    private var next = 1L
    fun nextId(): Long = synchronized(this) { next++ }
    fun reset(start: Long = 1L) = synchronized(this) { next = start }
    fun reserve(ids: Int): Long = synchronized(this) { val v = next; next += ids; v }
}

/** Simple event worker used by editor undo/redo. */
class CommandStack(private val limit: Int = 128) {
    private class Command(val undo: () -> Unit, val redo: () -> Unit)

    private val undoStack = ArrayDeque<Command>(limit)
    private val redoStack = ArrayDeque<Command>(limit)

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val undoCount: Int get() = undoStack.size
    val redoCount: Int get() = redoStack.size

    fun push(undo: () -> Unit, redo: () -> Unit) {
        if (undoStack.size >= limit) undoStack.removeFirst()
        undoStack.addLast(Command(undo, redo))
        redoStack.clear()
    }

    fun undo(): Boolean {
        val cmd = undoStack.removeLastOrNull() ?: return false
        try { cmd.undo() } catch (t: Throwable) { Logger.e("CommandStack", "undo failed", t) }
        if (redoStack.size >= limit) redoStack.removeFirst()
        redoStack.addLast(cmd)
        return true
    }

    fun redo(): Boolean {
        val cmd = redoStack.removeLastOrNull() ?: return false
        try { cmd.redo() } catch (t: Throwable) { Logger.e("CommandStack", "redo failed", t) }
        if (undoStack.size >= limit) undoStack.removeFirst()
        undoStack.addLast(cmd)
        return true
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
/** Integer min/max helpers (delegates to kotlin.math to avoid shadowing). */
fun min(a: Int, b: Int): Int = kotlin.math.min(a, b)
fun max(a: Int, b: Int): Int = kotlin.math.max(a, b)
