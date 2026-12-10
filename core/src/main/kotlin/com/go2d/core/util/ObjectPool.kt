package com.go2d.core.util

import kotlin.math.max

/**
 * Fixed-capacity object pool with a borrow/return contract. Used for particles,
 * render commands, physics contacts and temporary vectors to keep gameplay
 * allocation-free.
 */
open class ObjectPool<T : Any>(
    private val factory: () -> T,
    private val reset: (T) -> Unit = {},
    initialCapacity: Int = 16,
    private val maxCapacity: Int = 1024
) {
    private val free = ArrayDeque<T>()
    private var created = 0
    var borrowed: Int = 0
        private set
    var peakBorrowed: Int = 0
        private set
    var totalCreated: Int = 0
        private set

    init {
        val n = max(0, initialCapacity)
        repeat(n) { free.addLast(factory()); created++; totalCreated++ }
    }

    fun obtain(): T {
        val obj = if (free.isEmpty()) {
            if (created < maxCapacity) {
                created++
                totalCreated++
                factory()
            } else {
                // Pool exhausted: allocate beyond the cap rather than failing.
                factory()
            }
        } else {
            free.removeLast()
        }
        borrowed++
        if (borrowed > peakBorrowed) peakBorrowed = borrowed
        return obj
    }

    fun free(obj: T) {
        if (borrowed > 0) borrowed--
        reset(obj)
        if (free.size < maxCapacity) free.addLast(obj)
    }

    /** Borrows an object and returns it when the block completes. */
    inline fun <R> withObject(block: (T) -> R): R {
        val obj = obtain()
        try {
            return block(obj)
        } finally {
            free(obj)
        }
    }

    fun clear() {
        free.clear()
        created = 0
        borrowed = 0
    }

    val freeCount: Int get() = free.size

    fun stats(): String =
        "ObjectPool(created=$totalCreated, borrowed=$borrowed, peak=$peakBorrowed, free=${free.size})"
}

/** Pooled component support (Ashley-style). */
interface Pooled {
    fun reset()
}

/** Convenience alias for pools of reusable arrays. */
class ByteArrayPool(initialCapacity: Int = 8, val size: Int = 1024) :
    ObjectPool<ByteArray>({ ByteArray(size) }, initialCapacity = initialCapacity)

class FloatArrayPool(initialCapacity: Int = 8, val size: Int = 256) :
    ObjectPool<FloatArray>({ FloatArray(size) }, initialCapacity = initialCapacity)

class Vector2Pool(initialCapacity: Int = 64) :
    ObjectPool<com.go2d.core.math.Vector2>(
        { com.go2d.core.math.Vector2() },
        { it.setZero() },
        initialCapacity
    )
