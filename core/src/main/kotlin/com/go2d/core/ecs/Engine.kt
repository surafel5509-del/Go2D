package com.go2d.core.ecs

import com.go2d.core.util.FastList
import com.go2d.core.util.Logger

/**
 * Entity/component/system container (Ashley-equivalent). This engine also backs
 * the scene model used by the editor, so systems can query entities directly.
 */
class Engine {
    private val entities = FastList<Entity>(64)
    private val systems = FastList<EntitySystem>(32)
    private val listeners = HashMap<Family, MutableList<EntityListener>>()
    private val familyCache = HashMap<Family, FastList<Entity>>()
    private var processing = true
    var updateCount: Long = 0
        private set

    fun addEntity(entity: Entity): Entity {
        entity.engine = this
        entities.add(entity)
        notifyAdded(entity)
        invalidateCache()
        return entity
    }

    fun createEntity(name: String = "Entity"): Entity = addEntity(Entity().also { it.name = name })

    fun removeEntity(entity: Entity): Boolean {
        val removed = entities.remove(entity)
        if (removed) {
            entity.engine = null
            notifyRemoved(entity)
            invalidateCache()
        }
        return removed
    }

    fun removeAllEntities() {
        val snapshot = entities.toArray()
        entities.clear()
        for (e in snapshot) notifyRemoved(e)
        invalidateCache()
    }

    fun addSystem(system: EntitySystem): EntitySystem {
        system.engine = this
        systems.add(system)
        systems.sortBy { it.priority }
        system.addedToEngine(this)
        invalidateCache()
        return system
    }

    fun removeSystem(system: EntitySystem) {
        if (systems.remove(system)) {
            system.removedFromEngine(this)
            system.engine = null
        }
    }

    fun getSystems(): List<EntitySystem> = systems.toArray().toList()

    fun <T : EntitySystem> getSystem(type: Class<T>): T? {
        for (s in systems.toArray()) if (type.isInstance(s)) return type.cast(s)
        return null
    }

    fun addEntityListener(family: Family, listener: EntityListener) {
        listeners.getOrPut(family) { ArrayList(8) }.add(listener)
        if (familyCache[family] == null) familyCache[family] = FastList(16)
    }

    fun removeEntityListener(family: Family, listener: EntityListener) {
        listeners[family]?.remove(listener)
    }

    fun getEntitiesFor(family: Family): List<Entity> {
        val cached = familyCache[family]
        if (cached != null) return cached.toList()
        val result = FastList<Entity>(16)
        for (i in 0 until entities.size) {
            val e = entities[i]
            if (family.matches(e)) result.add(e)
        }
        familyCache[family] = result
        return result.toList()
    }

    /** Cached, non-allocating family query for hot systems. */
    fun entityListFor(family: Family): FastList<Entity> {
        return familyCache.getOrPut(family) {
            val list = FastList<Entity>(16)
            for (i in 0 until entities.size) {
                val e = entities[i]
                if (family.matches(e)) list.add(e)
            }
            list
        }
    }

    fun update(dt: Float) {
        updateCount++
        if (!processing) return
        for (i in 0 until systems.size) {
            val system = systems[i]
            if (system.processing) {
                try {
                    system.update(dt)
                } catch (t: Throwable) {
                    Logger.e("Engine", "System ${system::class.simpleName} failed", t)
                }
            }
        }
    }

    fun setProcessing(enabled: Boolean) { processing = enabled }

    private fun notifyAdded(entity: Entity) {
        for ((family, list) in listeners) {
            if (family.matches(entity)) list.forEach { it.entityAdded(entity) }
        }
    }

    private fun notifyRemoved(entity: Entity) {
        for ((family, list) in listeners) {
            if (family.matches(entity)) list.forEach { it.entityRemoved(entity) }
        }
    }

    internal fun invalidateCache() {
        for ((family, list) in familyCache) {
            list.clear()
            for (i in 0 until entities.size) {
                val e = entities[i]
                if (family.matches(e)) list.add(e)
            }
        }
    }

    fun clear() {
        removeAllEntities()
        val snapshot = systems.toArray()
        for (s in snapshot) removeSystem(s)
        listeners.clear()
        familyCache.clear()
    }

    val entityCount: Int get() = entities.size
}
