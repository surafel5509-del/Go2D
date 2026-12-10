package com.go2d.core.util

/**
 * Minimal synchronous logger shared by the engine and the editor console.
 * Listeners can route entries to the editor console, logcat, or files.
 */
enum class LogLevel(val label: String, val color: Int) {
    VERBOSE("V", 0xFF9E9E9E.toInt()),
    DEBUG("D", 0xFF64B5F6.toInt()),
    INFO("I", 0xFF81C784.toInt()),
    WARNING("W", 0xFFFFB74D.toInt()),
    ERROR("E", 0xFFE57373.toInt()),
    FATAL("F", 0xFFFF5252.toInt())
}

data class LogEntry(
    val timeMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
    val throwable: Throwable? = null
)

fun interface LogListener {
    fun onLog(entry: LogEntry)
}

object Logger {
    var minLevel: LogLevel = LogLevel.VERBOSE
    var timestampEnabled: Boolean = true
    private val listeners = mutableListOf<LogListener>()
    private val tagLevels = mutableMapOf<String, LogLevel>()

    fun addListener(listener: LogListener) {
        synchronized(listeners) { listeners.add(listener) }
    }

    fun removeListener(listener: LogListener) {
        synchronized(listeners) { listeners.remove(listener) }
    }

    fun clearListeners() = synchronized(listeners) { listeners.clear() }

    fun setTagLevel(tag: String, level: LogLevel) {
        tagLevels[tag] = level
    }

    fun log(level: LogLevel, tag: String, message: String, throwable: Throwable? = null) {
        val allowed = tagLevels[tag] ?: minLevel
        if (level.ordinal < allowed.ordinal) return
        val entry = LogEntry(System.currentTimeMillis(), level, tag, message, throwable)
        val snapshot = synchronized(listeners) { listeners.toList() }
        for (l in snapshot) {
            try {
                l.onLog(entry)
            } catch (_: Throwable) {
                // A broken listener must never crash the engine.
            }
        }
    }

    fun v(tag: String, message: String) = log(LogLevel.VERBOSE, tag, message)
    fun d(tag: String, message: String) = log(LogLevel.DEBUG, tag, message)
    fun i(tag: String, message: String) = log(LogLevel.INFO, tag, message)
    fun w(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.WARNING, tag, message, throwable)
    fun e(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.ERROR, tag, message, throwable)

    /** Times a block and logs the duration. */
    inline fun <T> timed(tag: String, what: String, block: () -> T): T {
        val sw = Stopwatch.startNew()
        try {
            return block()
        } finally {
            d(tag, "$what took ${sw.elapsedMs()}ms")
        }
    }
}

/** Convenience base for classes that need tagged logging. */
interface Loggable {
    val logTag: String
    fun logv(msg: String) = Logger.v(logTag, msg)
    fun logd(msg: String) = Logger.d(logTag, msg)
    fun logi(msg: String) = Logger.i(logTag, msg)
    fun logw(msg: String, t: Throwable? = null) = Logger.w(logTag, msg, t)
    fun loge(msg: String, t: Throwable? = null) = Logger.e(logTag, msg, t)
}
