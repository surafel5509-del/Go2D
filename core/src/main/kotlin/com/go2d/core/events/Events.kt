package com.go2d.core.events

import com.go2d.core.util.FastList

/**
 * Typed signal used by engine components and the visual scripting runtime.
 * Listeners are invoked in subscription order; a throwing listener is isolated.
 */
class Signal<T> {
    private val listeners = FastList<(T) -> Unit>(8)
    var listenerCount: Int = 0
        private set

    fun subscribe(listener: (T) -> Unit): () -> Unit {
        listeners.add(listener)
        listenerCount = listeners.size
        var subscribed = true
        return {
            if (subscribed) {
                listeners.remove(listener)
                listenerCount = listeners.size
                subscribed = false
            }
        }
    }

    fun subscribeOnce(listener: (T) -> Unit): () -> Unit {
        var unsub: (() -> Unit)? = null
        unsub = subscribe { value ->
            unsub?.invoke()
            listener(value)
        }
        return unsub
    }

    fun emit(value: T) {
        for (i in 0 until listeners.size) {
            try {
                listeners[i](value)
            } catch (_: Throwable) {
                // Isolate listener failures.
            }
        }
    }

    fun clear() = listeners.clear()
}

/** Unbounded typed event bus for editor/engine notifications. */
class EventBus {
    private val subscribers = HashMap<String, FastList<(Any) -> Unit>>()

    fun <T> subscribe(eventType: String, listener: (T) -> Unit): () -> Unit {
        @Suppress("UNCHECKED_CAST")
        val cast = listener as (Any) -> Unit
        val list = subscribers.getOrPut(eventType) { FastList(8) }
        list.add(cast)
        var subscribed = true
        return {
            if (subscribed) {
                list.remove(cast)
                subscribed = false
            }
        }
    }

    fun publish(eventType: String, payload: Any) {
        val list = subscribers[eventType] ?: return
        for (i in 0 until list.size) {
            try {
                list[i](payload)
            } catch (_: Throwable) {
            }
        }
    }

    fun clear(eventType: String? = null) {
        if (eventType == null) subscribers.clear() else subscribers.remove(eventType)
    }

    fun subscriberCount(eventType: String): Int = subscribers[eventType]?.size ?: 0
}

/** Common engine/editor event types. */
object Events {
    const val SCENE_LOADED = "scene.loaded"
    const val SCENE_SAVED = "scene.saved"
    const val NODE_ADDED = "node.added"
    const val NODE_REMOVED = "node.removed"
    const val NODE_SELECTED = "node.selected"
    const val NODE_MOVED = "node.moved"
    const val COMPONENT_CHANGED = "component.changed"
    const val ASSET_IMPORTED = "asset.imported"
    const val ASSET_DELETED = "asset.deleted"
    const val PROJECT_SAVED = "project.saved"
    const val BUILD_STARTED = "build.started"
    const val BUILD_FINISHED = "build.finished"
    const val PLAY_STARTED = "play.started"
    const val PLAY_STOPPED = "play.stopped"
    const val LOG = "log"
    const val SELECTION_CHANGED = "selection.changed"
    const val CONSOLE_CLEARED = "console.cleared"
}
