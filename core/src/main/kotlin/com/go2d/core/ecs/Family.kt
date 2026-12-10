package com.go2d.core.ecs

/**
 * Immutable family descriptor: entities matching ALL of [all], at least one of
 * [one], and none of [exclude].
 */
class Family private constructor(
    val all: IntArray,
    val one: IntArray,
    val exclude: IntArray
) {
    private val allBits = LongArray(sizeInWords(all))
    private val oneBits = LongArray(sizeInWords(one))
    private val excludeBits = LongArray(sizeInWords(exclude))

    init {
        toBits(all, allBits)
        toBits(one, oneBits)
        toBits(exclude, excludeBits)
    }

    private fun sizeInWords(types: IntArray): Int = if (types.isEmpty()) 0 else (types.max() / 64) + 1

    private fun toBits(types: IntArray, out: LongArray) {
        for (t in types) {
            val word = t / 64
            if (word >= out.size) {
                // Grow defensively; types are expected to be registered first.
                val grown = LongArray(word + 1)
                System.arraycopy(out, 0, grown, 0, out.size)
                grown[word] = grown[word] or (1L shl (t % 64))
                // Copy the grown set back through the caller-provided array when
                // it is large enough; otherwise the extra word is dropped.
                for (i in out.indices) out[i] = grown[i]
                continue
            }
            out[word] = out[word] or (1L shl (t % 64))
        }
    }

    fun matches(entity: Entity): Boolean = entity.matchesBits(allBits, oneBits, excludeBits)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Family) return false
        return all.contentEquals(other.all) && one.contentEquals(other.one) && exclude.contentEquals(other.exclude)
    }

    override fun hashCode(): Int = 31 * (31 * all.contentHashCode() + one.contentHashCode()) + exclude.contentHashCode()

    fun builder(): Builder = Builder(all, one, exclude)

    class Builder(all: IntArray = IntArray(0), one: IntArray = IntArray(0), exclude: IntArray = IntArray(0)) {
        private val all = all.toMutableList()
        private val one = one.toMutableList()
        private val exclude = exclude.toMutableList()

        fun all(vararg types: Int): Builder { all.addAll(types.toList()); return this }
        fun one(vararg types: Int): Builder { one.addAll(types.toList()); return this }
        fun exclude(vararg types: Int): Builder { exclude.addAll(types.toList()); return this }

        inline fun <reified T : Component> all(): Builder {
            all(ComponentTypeRegistry.idFor(T::class.qualifiedName ?: "anonymous")); return this
        }

        inline fun <reified T : Component> one(): Builder {
            one(ComponentTypeRegistry.idFor(T::class.qualifiedName ?: "anonymous")); return this
        }

        inline fun <reified T : Component> exclude(): Builder {
            exclude(ComponentTypeRegistry.idFor(T::class.qualifiedName ?: "anonymous")); return this
        }

        fun get(): Family = Family(all.toIntArray(), one.toIntArray(), exclude.toIntArray())
    }

    companion object {
        fun all(vararg types: Int): Builder = Builder().all(*types)
        fun one(vararg types: Int): Builder = Builder().one(*types)
        fun exclude(vararg types: Int): Builder = Builder().exclude(*types)
    }

    override fun toString(): String =
        "Family(all=${all.contentToString()}, one=${one.contentToString()}, exclude=${exclude.contentToString()})"
}
