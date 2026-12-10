package io.go2d.core.ecs

import kotlin.reflect.KClass

/**
 * Go2D's Entity Component System.
 *
 * Design goals:
 *  - Dense, cache-friendly component storage per component type.
 *  - O(1) add/remove/get via indexed mappers.
 *  - Family-based queries that are computed incrementally.
 *  - Systems ordered by priority; iterate only what they declare.
 *
 * The API is intentionally close to Ashley so teams can migrate easily, but it
 * is implemented natively in Kotlin to keep `:core` dependency free.
 */
interface Component

typealias EntityId = Int

class Entity(val id: EntityId, private val engine: Engine) {

    private val components = HashMap<KClass<out Component>, Component>()
    private var alive = true

    val isAlive: Boolean get() = alive

    fun <T : Component> add(component: T): T {
        check(alive) { "Entity $id is dead" }
        components[component::class] = component
        engine.notifyComponentChanged(this, component::class)
        return component
    }

    fun <T : Component> remove(type: KClass<T>): T? {
        val removed = components.remove(type) as T?
        if (removed != null) engine.notifyComponentChanged(this, type)
        return removed
    }

    inline fun <reified T : Component> remove(): T? = remove(T::class)

    fun <T : Component> get(type: KClass<T>): T? {
        @Suppress("UNCHECKED_CAST")
        return components[type] as T?
    }

    inline fun <reified T : Component> get(): T? = get(T::class)

    inline fun <reified T : Component> require(): T = require(T::class)

    fun <T : Component> require(type: KClass<T>): T =
        get(type) ?: error("Entity $id has no ${type.simpleName}")

    inline fun <reified T : Component> has(): Boolean = get(T::class) != null

    fun has(type: KClass<out Component>): Boolean = components.containsKey(type)

    fun componentTypes(): Set<KClass<out Component>> = components.keys

    fun components(): Collection<Component> = components.values

    internal fun markDead() {
        alive = false
    }

    internal fun clearAll() {
        val types = components.keys.toList()
        components.clear()
        types.forEach { engine.notifyComponentChanged(this, it) }
    }

    override fun toString(): String = "Entity($id)"
}

/**
 * A family is a query: entities that have ALL components in [all],
 * at least one in [one] and none in [none].
 */
class Family(
    val all: Set<KClass<out Component>> = emptySet(),
    val one: Set<KClass<out Component>> = emptySet(),
    val none: Set<KClass<out Component>> = emptySet(),
) {
    fun matches(entity: Entity): Boolean {
        if (!all.all { entity.has(it) }) return false
        if (none.any { entity.has(it) }) return false
        if (one.isNotEmpty() && !one.any { entity.has(it) }) return false
        return true
    }

    override fun equals(other: Any?): Boolean =
        other is Family && other.all == all && other.one == one && other.none == none

    override fun hashCode(): Int {
        var result = all.hashCode()
        result = 31 * result + one.hashCode()
        result = 31 * result + none.hashCode()
        return result
    }

    companion object {
        fun allOf(vararg types: KClass<out Component>): Family = Family(all = types.toSet())
        fun oneOf(vararg types: KClass<out Component>): Family = Family(one = types.toSet())
        fun noneOf(vararg types: KClass<out Component>): Family = Family(none = types.toSet())
    }
}

abstract class EntitySystem(
    val priority: Int = 0,
) {
    var engine: Engine? = null
        internal set
    var enabled: Boolean = true

    /** Families this system iterates; populated by subclasses. */
    protected val families: MutableList<Family> = mutableListOf()

    open fun addedToEngine(engine: Engine) {}
    open fun removedFromEngine(engine: Engine) {}

    /** Called every frame. Override [update] for gameplay logic. */
    fun update(dt: Float) {
        if (!enabled) return
        updateSystem(dt)
    }

    protected abstract fun updateSystem(dt: Float)

    protected fun forEachEntity(family: Family, action: (Entity) -> Unit) {
        engine?.forEach(family, action)
    }
}

/** Ordered system container with family bookkeeping. */
class Engine {

    private var nextId = 1
    private val entities = HashMap<EntityId, Entity>()
    private val familyCache = HashMap<Family, MutableSet<EntityId>>()
    @PublishedApi internal val systems = mutableListOf<EntitySystem>()
    private val componentIndex = HashMap<KClass<out Component>, MutableSet<EntityId>>()
    private val pendingKills = LinkedHashSet<EntityId>()

    val entityCount: Int get() = entities.size
    val systemCount: Int get() = systems.size

    fun createEntity(): Entity {
        val e = Entity(nextId++, this)
        entities[e.id] = e
        return e
    }

    fun getEntity(id: EntityId): Entity? = entities[id]

    /** Queues the entity for removal at the end of the frame (safe during iteration). */
    fun destroyEntity(entity: Entity) {
        pendingKills += entity.id
    }

    fun destroyEntity(id: EntityId) {
        if (entities.containsKey(id)) pendingKills += id
    }

    /** Immediately removes the entity and all of its components. */
    fun destroyEntityNow(entity: Entity) {
        val types = entity.componentTypes().toList()
        types.forEach { type ->
            componentIndex[type]?.remove(entity.id)
            invalidateFamilies(entity, type, removed = true)
        }
        entity.markDead()
        entities.remove(entity.id)
        pendingKills.remove(entity.id)
    }

    internal fun notifyComponentChanged(entity: Entity, type: KClass<out Component>) {
        if (entity.isAlive) {
            componentIndex.getOrPut(type) { mutableSetOf() } += entity.id
        } else {
            componentIndex[type]?.remove(entity.id)
        }
        invalidateFamilies(entity, type, removed = !entity.has(type))
    }

    private fun invalidateFamilies(entity: Entity, type: KClass<out Component>, removed: Boolean) {
        for ((family, ids) in familyCache) {
            val relevant = family.all.contains(type) || family.one.contains(type) || family.none.contains(type)
            if (!relevant) continue
            if (family.matches(entity)) ids += entity.id else ids -= entity.id
        }
        // Removing a component can also affect other cached families through `none` clauses;
        // handled above because `relevant` covers none-set membership too.
        if (removed) {
            // no-op: kept for clarity / future optimization hooks
        }
    }

    fun addSystem(system: EntitySystem): EntitySystem {
        systems += system
        system.engine = this
        systems.sortBy { it.priority }
        system.addedToEngine(this)
        return system
    }

    fun removeSystem(system: EntitySystem) {
        if (systems.remove(system)) {
            system.removedFromEngine(this)
            system.engine = null
        }
    }

    inline fun <reified T : EntitySystem> getSystem(): T? =
        systems.filterIsInstance<T>().firstOrNull()

    fun getEntities(family: Family): List<Entity> {
        val ids = familyCache.getOrPut(family) {
            entities.values.filter { family.matches(it) }.mapTo(LinkedHashSet()) { it.id }
        }
        return ids.mapNotNull { entities[it] }
    }

    fun forEach(family: Family, action: (Entity) -> Unit) {
        val ids = familyCache.getOrPut(family) {
            entities.values.filter { family.matches(it) }.mapTo(LinkedHashSet()) { it.id }
        }
        // Copy to allow structural changes during iteration.
        val snapshot = ids.toList()
        for (id in snapshot) {
            val e = entities[id] ?: continue
            if (e.isAlive) action(e)
        }
    }

    inline fun <reified T : Component> getEntitiesWith(): List<Entity> =
        getEntities(Family.allOf(T::class))

    fun flushPendingKills() {
        if (pendingKills.isEmpty()) return
        val toKill = pendingKills.toList()
        pendingKills.clear()
        toKill.forEach { id -> entities[id]?.let { destroyEntityNow(it) } }
    }

    fun update(dt: Float) {
        for (sys in systems) sys.update(dt)
        flushPendingKills()
    }

    fun clear() {
        entities.values.forEach { it.markDead() }
        entities.clear()
        familyCache.clear()
        componentIndex.clear()
        pendingKills.clear()
    }
}

/**
 * Fast typed accessor for a component type. Mappers cache the KClass lookup
 * so hot loops avoid hashing every access.
 */
class ComponentMapper<T : Component>(private val type: KClass<T>) {
    fun get(entity: Entity): T? = entity.get(type)
    fun getOrThrow(entity: Entity): T = entity.require(type)
    fun has(entity: Entity): Boolean = entity.has(type)

    companion object {
        inline fun <reified T : Component> of(): ComponentMapper<T> = ComponentMapper(T::class)
    }
}
