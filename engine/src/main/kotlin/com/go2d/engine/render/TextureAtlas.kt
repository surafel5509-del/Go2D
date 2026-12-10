package com.go2d.engine.render

import com.go2d.core.json.put
import com.go2d.core.json.putArray
import com.go2d.core.json.add

import com.go2d.core.json.JsonValue
import com.go2d.core.math.MathUtils

/**
 * Texture atlas: a named collection of [TextureRegion] entries backed by one
 * texture. Atlases are produced by [MaxRectsPacker] and serialized with the
 * project.
 */
class TextureAtlas(val name: String, val textureId: String, val width: Int, val height: Int) {
    private val regions = LinkedHashMap<String, TextureRegion>()

    fun addRegion(name: String, region: TextureRegion): TextureAtlas {
        regions[name] = region
        return this
    }

    fun getRegion(name: String): TextureRegion? = regions[name]

    fun hasRegion(name: String): Boolean = regions.containsKey(name)

    fun regionNames(): Set<String> = regions.keys.toSet()

    fun allRegions(): Map<String, TextureRegion> = regions.toMap()

    fun regionCount(): Int = regions.size

    fun removeRegion(name: String): TextureRegion? = regions.remove(name)

    fun serialize(): JsonValue.Obj = JsonValue.Obj().apply {
        put("name", name)
        put("textureId", textureId)
        put("width", width)
        put("height", height)
        putArray("regions") {
            for ((key, r) in regions) {
                add(JsonValue.Obj().apply {
                    put("name", key)
                    put("region", r.serialize())
                })
            }
        }
    }

    companion object {
        fun deserialize(obj: JsonValue.Obj): TextureAtlas? {
            val name = obj.str("name") ?: return null
            val textureId = obj.str("textureId") ?: return null
            val width = obj.int("width") ?: return null
            val height = obj.int("height") ?: return null
            val atlas = TextureAtlas(name, textureId, width, height)
            obj.arr("regions")?.items?.forEach { item ->
                val o = item.asObject() ?: return@forEach
                val key = o.str("name") ?: return@forEach
                val region = TextureRegion.deserialize(o.obj("region")) ?: return@forEach
                atlas.regions[key] = region
            }
            return atlas
        }
    }
}

/**
 * MaxRects bin packer (best short-side-fit heuristic). Produces a single atlas
 * texture from many sprite rectangles, minimizing wasted area and power-of-two
 * padding.
 */
class MaxRectsPacker(
    var atlasWidth: Int = 1024,
    var atlasHeight: Int = 1024,
    var padding: Int = 1,
    var potPadding: Boolean = true
) {
    private data class Rect(val id: String, val width: Int, val height: Int)

    private data class FreeRect(var x: Int, var y: Int, var width: Int, var height: Int)

    private val free = ArrayList<FreeRect>()
    private val placed = LinkedHashMap<String, TextureRegion>()
    private var maxX = 0
    private var maxY = 0

    init {
        free.add(FreeRect(0, 0, atlasWidth, atlasHeight))
    }

    val usedWidth: Int get() = maxX
    val usedHeight: Int get() = maxY
    val occupancy: Float
        get() {
            val total = (atlasWidth * atlasHeight).toFloat()
            if (total <= 0f) return 0f
            var used = 0
            for (r in placed.values) used += r.regionWidth * r.regionHeight
            return used / total
        }

    fun reset(width: Int = atlasWidth, height: Int = atlasHeight) {
        atlasWidth = width
        atlasHeight = height
        free.clear()
        placed.clear()
        maxX = 0
        maxY = 0
        free.add(FreeRect(0, 0, width, height))
    }

    fun insert(id: String, width: Int, height: Int): TextureRegion? {
        if (width <= 0 || height <= 0) return null
        val w = width + padding
        val h = height + padding
        var best: FreeRect? = null
        var bestShortSide = Int.MAX_VALUE
        var bestLongSide = Int.MAX_VALUE
        for (fr in free) {
            if (fr.width < w || fr.height < h) continue
            val leftoverX = fr.width - w
            val leftoverY = fr.height - h
            val shortSide = kotlin.math.min(leftoverX, leftoverY)
            val longSide = kotlin.math.max(leftoverX, leftoverY)
            if (shortSide < bestShortSide || (shortSide == bestShortSide && longSide < bestLongSide)) {
                best = fr
                bestShortSide = shortSide
                bestLongSide = longSide
            }
        }
        if (best == null) return null

        val u = best.x.toFloat() / atlasWidth
        val v = best.y.toFloat() / atlasHeight
        val u2 = (best.x + width).toFloat() / atlasWidth
        val v2 = (best.y + height).toFloat() / atlasHeight
        val region = TextureRegion("atlas", u, v, u2, v2, width, height)
        placed[id] = region

        splitFreeRect(best, w, h)
        pruneFreeList()

        if (best.x + width > maxX) maxX = best.x + width
        if (best.y + height > maxY) maxY = best.y + height
        return region
    }

    private fun splitFreeRect(rect: FreeRect, w: Int, h: Int) {
        free.remove(rect)
        // Right remainder
        if (rect.width - w > 0) {
            free.add(FreeRect(rect.x + w, rect.y, rect.width - w, h))
        }
        // Bottom remainder
        if (rect.height - h > 0) {
            free.add(FreeRect(rect.x, rect.y + h, rect.width, rect.height - h))
        }
    }

    private fun pruneFreeList() {
        var i = 0
        while (i < free.size) {
            var j = i + 1
            var removed = false
            while (j < free.size) {
                val a = free[i]
                val b = free[j]
                if (contains(a, b)) {
                    free.removeAt(j)
                    continue
                }
                if (contains(b, a)) {
                    free.removeAt(i)
                    removed = true
                    break
                }
                j++
            }
            if (!removed) i++
        }
    }

    private fun contains(a: FreeRect, b: FreeRect): Boolean =
        b.x >= a.x && b.y >= a.y && b.x + b.width <= a.x + a.width && b.y + b.height <= a.y + a.height

    fun buildAtlas(name: String, textureId: String): TextureAtlas {
        val w = if (potPadding) MathUtils.nextPowerOfTwo(maxX) else maxX
        val h = if (potPadding) MathUtils.nextPowerOfTwo(maxY) else maxY
        val atlas = TextureAtlas(name, textureId, w, h)
        for ((id, region) in placed) atlas.addRegion(id, region)
        return atlas
    }

    fun packedRegions(): Map<String, TextureRegion> = placed.toMap()

    /** Chooses an atlas size that fits all [items], growing as needed. */
    fun packAll(items: List<Triple<String, Int, Int>>, maxWidth: Int = 4096, maxHeight: Int = 4096): Boolean {
        val area = items.sumOf { it.second.toLong() * it.third }
        var size = 256
        while (size < maxWidth && size < maxHeight) {
            reset(size, size)
            var all = true
            for ((id, w, h) in items) {
                if (insert(id, w, h) == null) { all = false; break }
            }
            if (all) return true
            size *= 2
        }
        reset(maxWidth, maxHeight)
        var all = true
        for ((id, w, h) in items) {
            if (insert(id, w, h) == null) all = false
        }
        return all
    }
}
