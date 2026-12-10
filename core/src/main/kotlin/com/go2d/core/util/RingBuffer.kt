package com.go2d.core.util

/** Fixed-capacity circular buffer. Overwrites the oldest entry when full. */
class RingBuffer<T>(val capacity: Int) {
    private val buffer = arrayOfNulls<Any?>(capacity)
    private var head = 0
    private var count = 0

    val size: Int get() = count
    val isFull: Boolean get() = count == capacity
    val isEmpty: Boolean get() = count == 0

    fun add(item: T) {
        buffer[(head + count) % capacity] = item
        if (count == capacity) {
            head = (head + 1) % capacity
        } else {
            count++
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun get(index: Int): T? {
        if (index < 0 || index >= count) return null
        return buffer[(head + index) % capacity] as T?
    }

    @Suppress("UNCHECKED_CAST")
    fun last(): T? = if (count == 0) null else buffer[(head + count - 1) % capacity] as T?

    @Suppress("UNCHECKED_CAST")
    fun first(): T? = if (count == 0) null else buffer[head] as T?

    fun clear() {
        for (i in 0 until capacity) buffer[i] = null
        head = 0
        count = 0
    }

    fun toList(): List<T> {
        val out = ArrayList<T>(count)
        for (i in 0 until count) out.add(get(i)!!)
        return out
    }

    /** Returns a snapshot in oldest-first order. */
    fun snapshot(): List<T> = toList()
}

/** Simple growable array list without iterator allocations. */
class FastList<T>(initialCapacity: Int = 16) {
    private var data = arrayOfNulls<Any?>(initialCapacity)
    var size: Int = 0
        private set

    val isEmpty: Boolean get() = size == 0

    fun add(item: T) {
        ensure(size + 1)
        data[size++] = item
    }

    fun addAll(items: List<T>) {
        ensure(size + items.size)
        for (item in items) data[size++] = item
    }

    @Suppress("UNCHECKED_CAST")
    operator fun get(index: Int): T {
        if (index < 0 || index >= size) throw IndexOutOfBoundsException("index=$index size=$size")
        return data[index] as T
    }

    @Suppress("UNCHECKED_CAST")
    operator fun set(index: Int, item: T): T {
        if (index < 0 || index >= size) throw IndexOutOfBoundsException("index=$index size=$size")
        val old = data[index] as T
        data[index] = item
        return old
    }

    fun removeAt(index: Int): T {
        val item = get(index)
        val moved = size - index - 1
        if (moved > 0) System.arraycopy(data, index + 1, data, index, moved)
        data[--size] = null
        return item
    }

    fun remove(item: T): Boolean {
        val i = indexOf(item)
        if (i < 0) return false
        removeAt(i)
        return true
    }

    fun indexOf(item: T): Int {
        for (i in 0 until size) if (data[i] == item) return i
        return -1
    }

    fun contains(item: T): Boolean = indexOf(item) >= 0

    fun clear() {
        for (i in 0 until size) data[i] = null
        size = 0
    }

    /** Swaps two entries; useful for order-independent removal. */
    fun swapRemove(index: Int): T {
        val item = get(index)
        data[index] = data[--size]
        data[size] = null
        return item
    }

    private fun ensure(capacity: Int) {
        if (capacity <= data.size) return
        var newCap = data.size
        while (newCap < capacity) newCap = if (newCap == 0) 8 else newCap * 2
        data = data.copyOf(newCap)
    }

    fun forEach(action: (T) -> Unit) {
        for (i in 0 until size) action(get(i))
    }

    fun toList(): List<T> {
        val out = ArrayList<T>(size)
        for (i in 0 until size) out.add(get(i))
        return out
    }

    fun sortBy(selector: (T) -> Int) {
        val arr = toArray()
        arr.sortBy(selector)
        clear()
        for (item in arr) add(item)
    }

    fun toArray(): Array<T> {
        @Suppress("UNCHECKED_CAST")
        return data.copyOfRange(0, size) as Array<T>
    }
}
