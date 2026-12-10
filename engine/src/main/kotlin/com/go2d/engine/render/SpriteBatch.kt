package com.go2d.engine.render

import com.go2d.core.math.Color
import com.go2d.core.math.MathUtils
import com.go2d.core.util.FastList
import com.go2d.core.util.ObjectPool
import kotlin.math.cos
import kotlin.math.sin

/**
 * A single sprite draw request. Kept as a plain data object so the scene
 * renderer can build them without allocating closures.
 */
class SpriteDraw {
    var textureId: String = ""
    var u: Float = 0f
    var v: Float = 0f
    var u2: Float = 1f
    var v2: Float = 1f
    var x: Float = 0f
    var y: Float = 0f
    var width: Float = 0f
    var height: Float = 0f
    var rotationDeg: Float = 0f
    var originX: Float = 0.5f
    var originY: Float = 0.5f
    var color: Color = Color.WHITE
    var flipX: Boolean = false
    var flipY: Boolean = false
    var layer: Int = 0
    var order: Int = 0
    var shaderId: String = "sprite"
    var blendMode: BlendMode = BlendMode.NORMAL
    var materialId: String = ""
    var emission: Float = 0f
    var depth: Float = 0f
    var alpha: Float = 1f

    fun setRegion(region: TextureRegion): SpriteDraw {
        textureId = region.textureId
        u = region.u; v = region.v; u2 = region.u2; v2 = region.v2
        return this
    }

    fun set(
        textureId: String, u: Float, v: Float, u2: Float, v2: Float,
        x: Float, y: Float, width: Float, height: Float,
        rotationDeg: Float, originX: Float, originY: Float,
        color: Color, layer: Int, order: Int, shaderId: String, blend: BlendMode
    ): SpriteDraw {
        this.textureId = textureId
        this.u = u; this.v = v; this.u2 = u2; this.v2 = v2
        this.x = x; this.y = y; this.width = width; this.height = height
        this.rotationDeg = rotationDeg
        this.originX = originX; this.originY = originY
        this.color = color
        this.layer = layer; this.order = order
        this.shaderId = shaderId; this.blendMode = blend
        return this
    }

    fun clone(): SpriteDraw = SpriteDraw().also {
        it.textureId = textureId; it.u = u; it.v = v; it.u2 = u2; it.v2 = v2
        it.x = x; it.y = y; it.width = width; it.height = height
        it.rotationDeg = rotationDeg; it.originX = originX; it.originY = originY
        it.color = color.clone(); it.flipX = flipX; it.flipY = flipY
        it.layer = layer; it.order = order; it.shaderId = shaderId
        it.blendMode = blendMode; it.materialId = materialId; it.emission = emission
        it.depth = depth; it.alpha = alpha
    }
}

/**
 * Sprite batcher. Accumulates quads, groups consecutive draws that share a
 * texture/blend/shader key into a single [DrawCall], and emits an ordered list
 * of draw calls. Vertex layout: x, y, u, v, r, g, b, a (8 floats).
 */
class SpriteBatch(val maxQuadsPerCall: Int = 4096) {
    private val pending = FastList<SpriteDraw>(256)
    private val calls = FastList<DrawCall>(64)
    private val pool = ObjectPool<DrawCall>({ DrawCall() }, initialCapacity = 8, maxCapacity = 256)
    private var building = false
    private var sortEnabled = true
    private var pendingVertices = FloatArray(maxQuadsPerCall * 4 * 8)
    private var pendingIndices = ShortArray(maxQuadsPerCall * 6)
    private var pendingQuads = 0
    private var currentKey = ""
    private var stats = RenderStats()

    val drawCalls: List<DrawCall> get() = calls.toList()

    /** Number of draws queued in the current batch (not yet flushed). */
    val pendingCount: Int get() = pending.size

    fun setSortEnabled(enabled: Boolean) { sortEnabled = enabled }

    fun begin() {
        building = true
        pending.clear()
        calls.clear()
        pendingQuads = 0
        currentKey = ""
        stats.beginFrame()
    }

    fun draw(draw: SpriteDraw) {
        if (!building) throw IllegalStateException("SpriteBatch.begin() must be called first")
        pending.add(draw)
    }

    fun draw(
        region: TextureRegion,
        x: Float, y: Float, width: Float, height: Float,
        rotationDeg: Float = 0f,
        originX: Float = 0.5f, originY: Float = 0.5f,
        color: Color = Color.WHITE,
        flipX: Boolean = false, flipY: Boolean = false,
        layer: Int = 0, order: Int = 0,
        shaderId: String = "sprite",
        blend: BlendMode = BlendMode.NORMAL
    ) {
        if (!building) throw IllegalStateException("SpriteBatch.begin() must be called first")
        val d = SpriteDraw()
        d.setRegion(region)
        d.x = x; d.y = y; d.width = width; d.height = height
        d.rotationDeg = rotationDeg; d.originX = originX; d.originY = originY
        d.color = color; d.flipX = flipX; d.flipY = flipY
        d.layer = layer; d.order = order; d.shaderId = shaderId; d.blendMode = blend
        pending.add(d)
    }

    /** Immediate-mode quad (primitive shapes, debug draws). */
    fun drawQuad(
        x: Float, y: Float, width: Float, height: Float,
        color: Color, rotationDeg: Float = 0f, layer: Int = 0, order: Int = 0,
        blend: BlendMode = BlendMode.NORMAL, shaderId: String = "sprite"
    ) {
        if (!building) throw IllegalStateException("SpriteBatch.begin() must be called first")
        draw(
            TextureRegion.full(""), x, y, width, height,
            rotationDeg, 0f, 0f, color, false, false, layer, order, shaderId, blend
        )
    }

    fun end(): List<DrawCall> {
        if (!building) return emptyList()
        building = false
        if (sortEnabled && pending.size > 1) {
            // Sort a snapshot list: FastList.toArray() yields an erased array that
            // cannot be cast to Array<SpriteDraw> at runtime.
            val snapshot = ArrayList<SpriteDraw>(pending.size)
            for (i in 0 until pending.size) snapshot.add(pending[i])
            snapshot.sortWith(
                compareBy({ it.layer }, { it.order }, { it.textureId }, { it.blendMode.name }, { it.shaderId }, { it.materialId })
            )
            pending.clear()
            for (d in snapshot) pending.add(d)
        }
        var i = 0
        while (i < pending.size) {
            val d = pending[i]
            val key = d.textureId + "|" + d.blendMode.name + "|" + d.shaderId + "|" + d.materialId + "|" + d.layer + "|" + d.order
            if (key != currentKey || pendingQuads >= maxQuadsPerCall) {
                flush()
                currentKey = key
            }
            appendQuad(d)
            i++
        }
        flush()
        stats.endFrame()
        return calls.toList()
    }

    fun flush(): DrawCall? {
        if (pendingQuads == 0) return null
        val call = pool.obtain()
        call.clear()
        // Key from the last appended draw isn't tracked; use first pending key set
        // by the caller path (end()) via currentKey + material captured in append.
        val quadCount = pendingQuads
        call.vertices = pendingVertices.copyOf(quadCount * 32)
        call.indices = pendingIndices.copyOf(quadCount * 6)
        call.vertexCount = quadCount * 4
        call.indexCount = quadCount * 6
        val src = lastDraw
        if (src != null) {
            call.textureId = src.textureId
            call.blendMode = src.blendMode
            call.shaderId = src.shaderId
            call.layer = src.layer
            call.order = src.order
            call.materialId = src.materialId
            call.emission = src.emission
            call.depth = src.depth
        }
        calls.add(call)
        stats.submit(call)
        stats.flush()
        pendingQuads = 0
        return call
    }

    private var lastDraw: SpriteDraw? = null

    private fun appendQuad(d: SpriteDraw) {
        if (pendingQuads == 0) {
            lastDraw = d
            currentKey = d.textureId + "|" + d.blendMode.name + "|" + d.shaderId + "|" + d.materialId + "|" + d.layer + "|" + d.order
        }
        val call = lastDraw ?: d
        val base = pendingQuads * 32
        val w = d.width
        val h = d.height
        val ox = d.originX * w
        val oy = d.originY * h
        val x0 = -ox
        val y0 = -oy
        val x1 = w - ox
        val y1 = h - oy
        val rot = MathUtils.degToRad(d.rotationDeg)
        val c = cos(rot)
        val s = sin(rot)
        fun tx(x: Float, y: Float): Float = d.x + x * c - y * s
        fun ty(x: Float, y: Float): Float = d.y + x * s + y * c

        val col = d.color
        var r = col.r
        var g = col.g
        var b = col.b
        var a = col.a * d.alpha
        if (call.blendMode.premultiplied) {
            r *= a; g *= a; b *= a
        }
        val u0 = if (d.flipX) d.u2 else d.u
        val u1 = if (d.flipX) d.u else d.u2
        val v0 = if (d.flipY) d.v2 else d.v
        val v1 = if (d.flipY) d.v else d.v2

        // 0: top-left
        pendingVertices[base + 0] = tx(x0, y0)
        pendingVertices[base + 1] = ty(x0, y0)
        pendingVertices[base + 2] = u0
        pendingVertices[base + 3] = v0
        pendingVertices[base + 4] = r
        pendingVertices[base + 5] = g
        pendingVertices[base + 6] = b
        pendingVertices[base + 7] = a
        // 1: top-right
        pendingVertices[base + 8] = tx(x1, y0)
        pendingVertices[base + 9] = ty(x1, y0)
        pendingVertices[base + 10] = u1
        pendingVertices[base + 11] = v0
        pendingVertices[base + 12] = r
        pendingVertices[base + 13] = g
        pendingVertices[base + 14] = b
        pendingVertices[base + 15] = a
        // 2: bottom-right
        pendingVertices[base + 16] = tx(x1, y1)
        pendingVertices[base + 17] = ty(x1, y1)
        pendingVertices[base + 18] = u1
        pendingVertices[base + 19] = v1
        pendingVertices[base + 20] = r
        pendingVertices[base + 21] = g
        pendingVertices[base + 22] = b
        pendingVertices[base + 23] = a
        // 3: bottom-left
        pendingVertices[base + 24] = tx(x0, y1)
        pendingVertices[base + 25] = ty(x0, y1)
        pendingVertices[base + 26] = u0
        pendingVertices[base + 27] = v1
        pendingVertices[base + 28] = r
        pendingVertices[base + 29] = g
        pendingVertices[base + 30] = b
        pendingVertices[base + 31] = a

        val ib = pendingQuads * 6
        val vb = pendingQuads * 4
        pendingIndices[ib + 0] = (vb + 0).toShort()
        pendingIndices[ib + 1] = (vb + 1).toShort()
        pendingIndices[ib + 2] = (vb + 2).toShort()
        pendingIndices[ib + 3] = (vb + 0).toShort()
        pendingIndices[ib + 4] = (vb + 2).toShort()
        pendingIndices[ib + 5] = (vb + 3).toShort()

        pendingQuads++
    }

    fun stats(): RenderStats = stats

    /** Applies a material's shader/blend/emission to the most recent draw call. */
    fun applyMaterialToLastCall(material: Material) {
        if (calls.size == 0) return
        val last = calls.get(calls.size - 1)
        last.shaderId = material.shaderId
        last.blendMode = material.blendMode
        last.materialId = material.id
        last.emission = material.emissionIntensity
    }

    fun clear() {
        for (i in 0 until calls.size) pool.free(calls[i])
        calls.clear()
        pending.clear()
        pendingQuads = 0
        currentKey = ""
    }
}
