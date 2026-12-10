package com.go2d.core.ecs

import com.go2d.core.util.IdGenerator

/**
 * Entity is a stable id plus a component bag. Components are addressed by the
 * numeric [ComponentTypeRegistry] id.
 */
class Entity {
    val id: Long = IdGenerator.nextId()
    var name: String = "Entity $id"
    var active: Boolean = true

    /** Owning engine, used to invalidate family caches on mutation. */
    internal var engine: Engine? = null

    private var components = arrayOfNulls<Component>(8)
    private var typeBits = LongArray(1)
    private var componentCount = 0

    val componentCountValue: Int get() = componentCount

    fun add(component: Component): Entity {
        val typeId = ComponentTypeRegistry.idFor(component)
        ensureCapacity(typeId)
        if (components[typeId] == null) {
            componentCount++
            setBit(typeId)
        }
        components[typeId] = component
        engine?.invalidateCache()
        return this
    }

    fun addAll(vararg components: Component): Entity {
        for (c in components) add(c)
        return this
    }

    @Suppress("UNCHECKED_CAST")
    fun getComponent(typeId: Int): Component? = components.getOrNull(typeId)

    @Suppress("UNCHECKED_CAST")
    fun <T : Component> getComponent(mapper: ComponentMapper<T>): T? = getComponent(mapper.typeId) as? T

    fun hasComponent(typeId: Int): Boolean =
        typeId / 64 < typeBits.size && (typeBits[typeId / 64] and (1L shl (typeId % 64))) != 0L

    fun hasAny(typeIds: IntArray): Boolean = typeIds.any { hasComponent(it) }

    fun hasAll(typeIds: IntArray): Boolean = typeIds.all { hasComponent(it) }

    fun remove(typeId: Int): Component? {
        if (!hasComponent(typeId)) return null
        val old = components[typeId]
        components[typeId] = null
        clearBit(typeId)
        componentCount--
        engine?.invalidateCache()
        return old
    }

    fun <T : Component> remove(mapper: ComponentMapper<T>): T? = remove(mapper.typeId) as? T

    fun removeAll(): Array<Component?> {
        val removed = components.copyOf()
        for (i in components.indices) components[i] = null
        for (i in typeBits.indices) typeBits[i] = 0L
        componentCount = 0
        return removed
    }

    fun componentIds(): IntArray {
        val out = IntArray(componentCount)
        var idx = 0
        for (i in components.indices) {
            if (components[i] != null) out[idx++] = i
        }
        return out
    }

    fun componentsSnapshot(): Array<Component?> = components.copyOf()

    private fun ensureCapacity(typeId: Int) {
        if (typeId < components.size) return
        var newCap = components.size
        while (newCap <= typeId) newCap *= 2
        components = components.copyOf(newCap)
        val bitsNeeded = (typeId / 64) + 1
        if (bitsNeeded > typeBits.size) typeBits = typeBits.copyOf(bitsNeeded)
    }

    private fun setBit(typeId: Int) {
        val word = typeId / 64
        if (word >= typeBits.size) typeBits = typeBits.copyOf(word + 1)
        typeBits[word] = typeBits[word] or (1L shl (typeId % 64))
    }

    private fun clearBit(typeId: Int) {
        val word = typeId / 64
        if (word < typeBits.size) typeBits[word] = typeBits[word] and (1L shl (typeId % 64)).inv()
    }

    /** Bitset used by [Family] fast matching. */
    internal fun matchesBits(allBits: LongArray, oneBits: LongArray, excludeBits: LongArray): Boolean {
        for (i in allBits.indices) {
            val bits = if (i < typeBits.size) typeBits[i] else 0L
            if ((bits and allBits[i]) != allBits[i]) return false
        }
        for (i in excludeBits.indices) {
            val bits = if (i < typeBits.size) typeBits[i] else 0L
            if ((bits and excludeBits[i]) != 0L) return false
        }
        if (oneBits.isNotEmpty()) {
            var any = false
            for (i in oneBits.indices) {
                val bits = if (i < typeBits.size) typeBits[i] else 0L
                if ((bits and oneBits[i]) != 0L) { any = true; break }
            }
            if (!any) return false
        }
        return true
    }

    override fun equals(other: Any?): Boolean = other is Entity && other.id == id
    override fun hashCode(): Int = id.toInt()
    override fun toString(): String = "Entity($id, $name, $componentCount components)"
}
