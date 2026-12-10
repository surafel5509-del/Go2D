package com.go2d.engine.render

import com.go2d.core.json.JsonValue
import com.go2d.core.json.add
import com.go2d.core.json.put
import com.go2d.core.json.putArray
import com.go2d.core.math.Color
import com.go2d.core.math.MathUtils
import com.go2d.core.math.Rect
import com.go2d.core.math.Vector2

/** A tileset built from a texture atlas or a plain texture. */
class TileSet(
    var id: String = "tileset",
    var name: String = "TileSet",
    var textureId: String = "",
    var atlasId: String = "",
    var tileWidth: Int = 32,
    var tileHeight: Int = 32,
    var spacing: Int = 0,
    var margin: Int = 0,
    var columns: Int = 8,
    var rows: Int = 8
) {
    /** Custom overrides: gid -> region. */
    val regions = HashMap<Int, TextureRegion>()

    fun regionForGid(gid: Int): TextureRegion? {
        if (gid <= 0) return null
        val custom = regions[gid]
        if (custom != null) return custom
        val index = gid - 1
        val col = index % columns
        val row = index / columns
        if (col < 0 || row < 0 || row >= rows) return null
        val aw = atlasPixelWidth()
        val ah = atlasPixelHeight()
        return TextureRegion(
            textureId,
            (margin + col * (tileWidth + spacing)).toFloat() / aw,
            (margin + row * (tileHeight + spacing)).toFloat() / ah,
            (margin + col * (tileWidth + spacing) + tileWidth).toFloat() / aw,
            (margin + row * (tileHeight + spacing) + tileHeight).toFloat() / ah,
            tileWidth, tileHeight
        )
    }

    private fun atlasPixelWidth(): Float =
        ((columns * (tileWidth + spacing)) - spacing + margin * 2).toFloat().coerceAtLeast(1f)

    private fun atlasPixelHeight(): Float =
        ((rows * (tileHeight + spacing)) - spacing + margin * 2).toFloat().coerceAtLeast(1f)

    fun tileCount(): Int = columns * rows

    fun copy(): TileSet = TileSet(id, name, textureId, atlasId, tileWidth, tileHeight, spacing, margin, columns, rows).also {
        it.regions.putAll(regions)
    }

    fun serialize(): JsonValue.Obj {
        val obj = JsonValue.Obj()
        obj.put("id", id); obj.put("name", name); obj.put("textureId", textureId)
        obj.put("tileWidth", tileWidth); obj.put("tileHeight", tileHeight)
        obj.put("spacing", spacing); obj.put("margin", margin)
        obj.put("columns", columns); obj.put("rows", rows)
        obj.putArray("regions") {
            for ((gid, r) in regions) {
                add(JsonValue.Obj().apply {
                    put("gid", gid)
                    put("region", r.serialize())
                })
            }
        }
        return obj
    }
}

/** One tile layer (int gids, row-major). */
class TileMapLayer(
    var id: String = "layer",
    var name: String = "Layer",
    var width: Int = 32,
    var height: Int = 32,
    var visible: Boolean = true,
    var opacity: Float = 1f,
    var offsetX: Float = 0f,
    var offsetY: Float = 0f,
    var collision: Boolean = false,
    var parallaxFactorX: Float = 1f,
    var parallaxFactorY: Float = 1f
) {
    var tiles: IntArray = IntArray(width * height)

    fun resize(width: Int, height: Int) {
        this.width = width
        this.height = height
        tiles = IntArray(width * height)
    }

    fun inBounds(tx: Int, ty: Int): Boolean = tx >= 0 && ty >= 0 && tx < width && ty < height

    fun getTile(tx: Int, ty: Int): Int = if (inBounds(tx, ty)) tiles[ty * width + tx] else 0

    fun setTile(tx: Int, ty: Int, gid: Int) {
        if (inBounds(tx, ty)) tiles[ty * width + tx] = gid
    }

    fun fill(gid: Int) {
        for (i in tiles.indices) tiles[i] = gid
    }

    fun fillRect(tx: Int, ty: Int, w: Int, h: Int, gid: Int) {
        for (y in ty until ty + h) for (x in tx until tx + w) setTile(x, y, gid)
    }

    fun clear() = fill(0)

    fun usedTileCount(): Int = tiles.count { it != 0 }

    fun copy(): TileMapLayer = TileMapLayer(
        id, name, width, height, visible, opacity, offsetX, offsetY, collision,
        parallaxFactorX, parallaxFactorY
    ).also { it.tiles = tiles.copyOf() }

    fun serialize(): JsonValue.Obj {
        val obj = JsonValue.Obj()
        obj.put("id", id); obj.put("name", name)
        obj.put("width", width); obj.put("height", height)
        obj.put("visible", visible); obj.put("opacity", opacity)
        obj.put("offsetX", offsetX); obj.put("offsetY", offsetY)
        obj.put("collision", collision)
        obj.put("parallaxFactorX", parallaxFactorX); obj.put("parallaxFactorY", parallaxFactorY)
        obj.putArray("tiles") { for (t in tiles) add(t) }
        return obj
    }

    companion object {
        fun deserialize(obj: JsonValue.Obj): TileMapLayer {
            val w = obj.int("width") ?: 1
            val h = obj.int("height") ?: 1
            val l = TileMapLayer(
                obj.str("id") ?: "layer", obj.str("name") ?: "Layer", w, h,
                obj.bool("visible") ?: true, obj.num("opacity")?.toFloat() ?: 1f,
                obj.num("offsetX")?.toFloat() ?: 0f, obj.num("offsetY")?.toFloat() ?: 0f,
                obj.bool("collision") ?: false,
                obj.num("parallaxFactorX")?.toFloat() ?: 1f,
                obj.num("parallaxFactorY")?.toFloat() ?: 1f
            )
            val arr = obj.arr("tiles")
            if (arr != null) {
                for (i in 0 until minOf(arr.items.size, w * h)) {
                    l.tiles[i] = arr.items[i].asInt() ?: 0
                }
            }
            return l
        }
    }
}

/**
 * Orthogonal tilemap with multiple layers, collision flags and parallax
 * factors. Rendering is culled to the camera bounds.
 */
class TileMap(
    var name: String = "TileMap",
    var tileWidth: Int = 32,
    var tileHeight: Int = 32
) {
    val layers = ArrayList<TileMapLayer>()
    val tileSets = ArrayList<TileSet>()
    var backgroundColor: Color = Color(0.05f, 0.05f, 0.08f, 1f)
    var collisionLayerId: String = ""

    var width: Int = 32
        private set
    var height: Int = 32
        private set

    fun addLayer(layer: TileMapLayer): TileMap {
        layers.add(layer)
        if (layer.width > width) width = layer.width
        if (layer.height > height) height = layer.height
        return this
    }

    fun addTileSet(set: TileSet): TileMap {
        tileSets.add(set)
        return this
    }

    fun tileSetFor(gid: Int): TileSet? {
        if (tileSets.isEmpty()) return null
        return tileSets.firstOrNull { it.regions.containsKey(gid) } ?: tileSets.first()
    }

    fun worldToTile(world: Vector2, out: Vector2): Vector2 =
        out.set(MathUtils.floorToInt(world.x / tileWidth).toFloat(), MathUtils.floorToInt(world.y / tileHeight).toFloat())

    fun tileToWorld(tx: Int, ty: Int, out: Vector2): Vector2 =
        out.set(tx * tileWidth.toFloat() + tileWidth * 0.5f, ty * tileHeight.toFloat() + tileHeight * 0.5f)

    /** Renders visible layers into [batch] using [view] culling. */
    fun draw(batch: SpriteBatch, view: Rect, camera: Camera2D, cull: Boolean) {
        val startTx = MathUtils.floorToInt(view.left / tileWidth) - 1
        val startTy = MathUtils.floorToInt(view.top / tileHeight) - 1
        val endTx = MathUtils.floorToInt(view.right / tileWidth) + 1
        val endTy = MathUtils.floorToInt(view.bottom / tileHeight) + 1

        for (layer in layers) {
            if (!layer.visible) continue
            val set = tileSets.firstOrNull() ?: continue
            val minTx = maxOf(0, startTx)
            val minTy = maxOf(0, startTy)
            val maxTx = minOf(layer.width - 1, endTx)
            val maxTy = minOf(layer.height - 1, endTy)
            for (ty in minTy..maxTy) {
                for (tx in minTx..maxTx) {
                    val gid = layer.getTile(tx, ty)
                    if (gid == 0) continue
                    val region = set.regionForGid(gid) ?: continue
                    val d = SpriteDraw()
                    d.setRegion(region)
                    d.x = tx * tileWidth.toFloat() + layer.offsetX
                    d.y = ty * tileHeight.toFloat() + layer.offsetY
                    d.width = tileWidth.toFloat()
                    d.height = tileHeight.toFloat()
                    d.color = Color.WHITE
                    d.alpha = layer.opacity
                    d.layer = 0
                    d.order = ty
                    d.blendMode = BlendMode.NORMAL
                    batch.draw(d)
                }
            }
        }
    }

    /** Collision tiles in the collision layer as an AABB list. */
    fun collisionRects(): List<Rect> {
        val layer = layers.firstOrNull { it.id == collisionLayerId } ?: return emptyList()
        val out = ArrayList<Rect>()
        for (ty in 0 until layer.height) {
            for (tx in 0 until layer.width) {
                if (layer.getTile(tx, ty) != 0) {
                    out.add(Rect(tx * tileWidth.toFloat(), ty * tileHeight.toFloat(), tileWidth.toFloat(), tileHeight.toFloat()))
                }
            }
        }
        return out
    }

    fun serialize(): JsonValue.Obj {
        val obj = JsonValue.Obj()
        obj.put("name", name)
        obj.put("tileWidth", tileWidth)
        obj.put("tileHeight", tileHeight)
        obj.putArray("layers") {
            for (layer in layers) add(layer.serialize())
        }
        obj.putArray("tileSets") {
            for (set in tileSets) add(set.serialize())
        }
        return obj
    }
}
