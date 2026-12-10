package io.go2d.core.events

/**
 * Lightweight typed event system used across the engine:
 *  - [Signal] for object-local pub/sub (zero allocation dispatch).
 *  - [EventBus] for global engine events (asset loaded, error, console...).
 */

class Signal<T> {

    private val listeners = LinkedHashMap<Int, (T) -> Unit>()
    private var nextKey = 1
    private val pendingAdds = mutableListOf<Pair<Int, (T) -> Unit>>()
    private val pendingRemoves = mutableListOf<Int>()
    private var dispatching = false

    val size: Int get() = listeners.size

    fun subscribe(listener: (T) -> Unit): Int {
        val key = nextKey++
        if (dispatching) pendingAdds += key to listener else listeners[key] = listener
        return key
    }

    fun unsubscribe(key: Int) {
        if (dispatching) pendingRemoves += key else listeners.remove(key)
    }

    fun unsubscribeAll() {
        listeners.clear()
        pendingAdds.clear()
        pendingRemoves.clear()
    }

    fun emit(value: T) {
        dispatching = true
        try {
            // Iterate over a snapshot so listeners can subscribe/unsubscribe.
            val snapshot = listeners.values.toList()
            for (l in snapshot) l(value)
        } finally {
            dispatching = false
            if (pendingRemoves.isNotEmpty()) {
                pendingRemoves.forEach { listeners.remove(it) }
                pendingRemoves.clear()
            }
            if (pendingAdds.isNotEmpty()) {
                pendingAdds.forEach { listeners[it.first] = it.second }
                pendingAdds.clear()
            }
        }
    }
}

/** Well-known engine events. */
sealed interface EngineEvent {
    data class AssetLoaded(val path: String) : EngineEvent
    data class AssetFailed(val path: String, val reason: String) : EngineEvent
    data class SceneLoaded(val sceneName: String) : EngineEvent
    data class SceneUnloaded(val sceneName: String) : EngineEvent
    data class EntityCreated(val entityId: Int) : EngineEvent
    data class EntityDestroyed(val entityId: Int) : EngineEvent
    data class CollisionEntered(val a: Int, val b: Int) : EngineEvent
    data class CollisionExited(val a: Int, val b: Int) : EngineEvent
    data class TriggerEntered(val trigger: Int, val other: Int) : EngineEvent
    data class TriggerExited(val trigger: Int, val other: Int) : EngineEvent
    data class ConsoleMessage(val level: Level, val text: String, val source: String = "engine") : EngineEvent {
        enum class Level { DEBUG, INFO, WARN, ERROR }
    }
    data class FrameStats(val fps: Int, val frameMs: Float, val drawCalls: Int, val entities: Int) : EngineEvent
    data class PlayStateChanged(val playing: Boolean) : EngineEvent
    data class Error(val message: String, val throwable: Throwable? = null) : EngineEvent
}

/**
 * Process-wide event hub. Modules publish here; UI/console/profiler subscribe.
 * Kept in core so both editor and runtime can share it.
 */
object EventBus {
    @PublishedApi internal val handlers = HashMap<Class<*>, MutableList<(Any) -> Unit>>()

    @Suppress("UNCHECKED_CAST")
    inline fun <reified T : EngineEvent> subscribe(noinline handler: (T) -> Unit): (Any) -> Unit {
        val wrapper = handler as (Any) -> Unit
        handlers.getOrPut(T::class.java) { mutableListOf() } += wrapper
        return wrapper
    }

    fun unsubscribe(wrapper: (Any) -> Unit) {
        handlers.values.forEach { it.remove(wrapper) }
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : EngineEvent> publish(event: T) {
        val list = handlers[event::class.java] ?: return
        for (h in list.toList()) h(event)
    }

    fun clear() = handlers.clear()
}

/**
 * Console: ring buffer of log messages with filtering, used by the editor's
 * console panel and by error reporting.
 */
object Console {
    data class Entry(
        val frame: Long,
        val level: EngineEvent.ConsoleMessage.Level,
        val text: String,
        val source: String,
        val timestampMs: Long,
    )

    const val MAX_ENTRIES = 2000
    private val entries = ArrayDeque<Entry>(MAX_ENTRIES)
    var frameCounter: Long = 0
    var onEntry: ((Entry) -> Unit)? = null

    val size: Int get() = entries.size

    fun log(level: EngineEvent.ConsoleMessage.Level, text: String, source: String = "engine") {
        val entry = Entry(frameCounter, level, text, source, System.currentTimeMillis())
        if (entries.size >= MAX_ENTRIES) entries.removeFirst()
        entries.addLast(entry)
        onEntry?.invoke(entry)
        EventBus.publish(EngineEvent.ConsoleMessage(level, text, source))
    }

    fun debug(text: String, source: String = "engine") = log(EngineEvent.ConsoleMessage.Level.DEBUG, text, source)
    fun info(text: String, source: String = "engine") = log(EngineEvent.ConsoleMessage.Level.INFO, text, source)
    fun warn(text: String, source: String = "engine") = log(EngineEvent.ConsoleMessage.Level.WARN, text, source)
    fun error(text: String, source: String = "engine") = log(EngineEvent.ConsoleMessage.Level.ERROR, text, source)

    fun entries(
        minLevel: EngineEvent.ConsoleMessage.Level = EngineEvent.ConsoleMessage.Level.DEBUG,
        filter: String = "",
    ): List<Entry> {
        val order = listOf(
            EngineEvent.ConsoleMessage.Level.DEBUG,
            EngineEvent.ConsoleMessage.Level.INFO,
            EngineEvent.ConsoleMessage.Level.WARN,
            EngineEvent.ConsoleMessage.Level.ERROR,
        )
        val minIdx = order.indexOf(minLevel)
        return entries.filter { order.indexOf(it.level) >= minIdx && it.text.contains(filter, ignoreCase = true) }
    }

    fun clear() = entries.clear()
}
