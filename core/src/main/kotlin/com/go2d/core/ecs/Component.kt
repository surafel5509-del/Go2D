package com.go2d.core.ecs

/**
 * Marker interface for ECS components. Components are plain data; systems hold
 * all behaviour. The engine does not require components to implement any
 * lifecycle method, but [Resettable] is honoured by the pooling layer.
 */
interface Component

interface Resettable {
    fun reset()
}

/** Assigns stable numeric ids to component classes. */
object ComponentTypeRegistry {
    private val ids = HashMap<String, Int>()
    private val names = ArrayList<String>()

    fun idFor(componentClass: String): Int {
        val existing = ids[componentClass]
        if (existing != null) return existing
        val id = names.size
        ids[componentClass] = id
        names.add(componentClass)
        return id
    }

    fun idFor(component: Component): Int = idFor(component::class.qualifiedName ?: component::class.simpleName ?: "anonymous")

    fun name(id: Int): String = names.getOrElse(id) { "unknown" }
    fun count(): Int = names.size
    fun clear() { ids.clear(); names.clear() }
}

/** Type-safe mapper from entity to component. */
class ComponentMapper<T : Component>(val typeId: Int) {
    @Suppress("UNCHECKED_CAST")
    operator fun get(entity: Entity): T? = entity.getComponent(typeId) as? T

    fun has(entity: Entity): Boolean = entity.hasComponent(typeId)

    companion object {
        inline fun <reified T : Component> create(): ComponentMapper<T> {
            val name = T::class.qualifiedName ?: T::class.simpleName ?: "anonymous"
            return ComponentMapper(ComponentTypeRegistry.idFor(name))
        }

        fun <T : Component> create(type: Class<T>): ComponentMapper<T> {
            val name = type.name
            return ComponentMapper(ComponentTypeRegistry.idFor(name))
        }
    }
}

/** Simple component pool keyed by component class name. */
object ComponentPools {
    private val pools = HashMap<String, ArrayDeque<Component>>()

    @Suppress("UNCHECKED_CAST")
    fun <T : Component> obtain(type: Class<T>): T {
        val key = type.name
        val pool = pools[key]
        if (pool != null && pool.isNotEmpty()) {
            val c = pool.removeLast()
            (c as? Resettable)?.reset()
            return c as T
        }
        return try {
            type.getDeclaredConstructor().newInstance()
        } catch (t: Throwable) {
            throw IllegalStateException("Cannot instantiate pooled component $key", t)
        }
    }

    fun free(component: Component) {
        val key = component::class.qualifiedName ?: return
        val pool = pools.getOrPut(key) { ArrayDeque(16) }
        (component as? Resettable)?.reset()
        if (pool.size < 256) pool.addLast(component)
    }

    fun clear() = pools.clear()
}
