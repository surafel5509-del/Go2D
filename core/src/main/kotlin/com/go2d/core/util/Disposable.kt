package com.go2d.core.util

/** Common resource-release contract used by all engine subsystems. */
interface Disposable {
    /** Releases resources. Implementations must be idempotent. */
    fun dispose()

    /** True once [dispose] has been called. */
    val isDisposed: Boolean
}

/** Groups [Disposable] objects so a whole subsystem can be torn down at once. */
class DisposableGroup : Disposable {
    private val items = mutableListOf<Disposable>()
    override var isDisposed: Boolean = false
        private set

    fun add(item: Disposable): Disposable {
        if (isDisposed) {
            item.dispose()
            return item
        }
        synchronized(items) { items.add(item) }
        return item
    }

    fun <T : Disposable> register(item: T): T {
        add(item)
        return item
    }

    fun remove(item: Disposable) {
        synchronized(items) { items.remove(item) }
    }

    override fun dispose() {
        if (isDisposed) return
        isDisposed = true
        val snapshot = synchronized(items) { items.toList() }
        for (item in snapshot) {
            try {
                item.dispose()
            } catch (t: Throwable) {
                Logger.e("DisposableGroup", "Error disposing ${item::class.simpleName}", t)
            }
        }
        synchronized(items) { items.clear() }
    }
}

/** Simple reference-counted [Disposable] wrapper. */
class RefCountedDisposable(private val resource: Disposable) : Disposable {
    private var count = 0
    override var isDisposed = false
        private set

    fun retain(): RefCountedDisposable {
        if (isDisposed) throw IllegalStateException("Already disposed")
        count++
        return this
    }

    fun release() {
        if (count > 0) count--
        if (count == 0 && !isDisposed) {
            isDisposed = true
            resource.dispose()
        }
    }

    override fun dispose() {
        if (!isDisposed) {
            isDisposed = true
            count = 0
            resource.dispose()
        }
    }
}

inline fun <T : AutoCloseable> T.useLogged(tag: String): T = this
