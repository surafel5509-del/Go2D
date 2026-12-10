package com.go2d.core.ecs

/**
 * Base system. Systems are ordered by [priority] (lower runs first) and are
 * invoked once per engine update.
 */
abstract class EntitySystem(var priority: Int = 0) {
    var engine: Engine? = null
        internal set
    var processing: Boolean = true

    open fun addedToEngine(engine: Engine) {}
    open fun removedFromEngine(engine: Engine) {}
    abstract fun update(dt: Float)
    open fun reset() {}

}

/** System that iterates over a [Family] every update. */
abstract class IteratingSystem(protected val family: Family) : EntitySystem() {
    protected val entities: MutableList<Entity> = ArrayList()

    override fun addedToEngine(engine: Engine) {
        updateEntityList()
    }

    override fun update(dt: Float) {
        updateEntityList()
        entities.forEach { processEntity(it, dt) }
    }

    protected abstract fun processEntity(entity: Entity, dt: Float)

    private fun updateEntityList() {
        entities.clear()
        engine?.getEntitiesFor(family)?.let { entities.addAll(it) }
    }
}

/** System that reacts to entity add/remove events rather than polling. */
abstract class EntityListenerSystem(family: Family) : IteratingSystem(family) {
    private val pending = ArrayList<Entity>()

    override fun addedToEngine(engine: Engine) {
        engine.addEntityListener(family, object : EntityListener {
            override fun entityAdded(entity: Entity) { pending.add(entity) }
            override fun entityRemoved(entity: Entity) {}
        })
    }

    protected fun drainAdded(): List<Entity> {
        if (pending.isEmpty()) return emptyList()
        val out = ArrayList(pending)
        pending.clear()
        return out
    }
}

interface EntityListener {
    fun entityAdded(entity: Entity)
    fun entityRemoved(entity: Entity)
}

/** A system driven by another system's output; helper for custom ordering. */
abstract class IntervalSystem(intervalSeconds: Float, priority: Int = 0) : EntitySystem(priority) {
    private var accumulator = 0f
    private val interval = intervalSeconds

    final override fun update(dt: Float) {
        accumulator += dt
        if (accumulator >= interval) {
            accumulator -= interval
            updateInterval()
        }
    }

    abstract fun updateInterval()
}
