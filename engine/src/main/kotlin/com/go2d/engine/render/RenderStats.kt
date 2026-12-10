package com.go2d.engine.render

import com.go2d.core.util.Stopwatch

/**
 * One render command: a batch of quads sharing texture, blend mode, shader,
 * layer and sort order. Vertex layout is 8 floats: x, y, u, v, r, g, b, a.
 */
class DrawCall {
    var textureId: String = ""
    var blendMode: BlendMode = BlendMode.NORMAL
    var shaderId: String = "sprite"
    var layer: Int = 0
    var order: Int = 0
    var materialId: String = ""
    var emission: Float = 0f
    var vertices: FloatArray = FloatArray(0)
    var indices: ShortArray = ShortArray(0)
    var vertexCount: Int = 0
    var indexCount: Int = 0
    var depth: Float = 0f

    val quadCount: Int get() = indexCount / 6

    fun clear() {
        vertexCount = 0
        indexCount = 0
        vertices = FloatArray(0)
        indices = ShortArray(0)
    }

    fun copy(): DrawCall {
        val c = DrawCall()
        c.textureId = textureId
        c.blendMode = blendMode
        c.shaderId = shaderId
        c.layer = layer
        c.order = order
        c.materialId = materialId
        c.emission = emission
        c.vertices = vertices.copyOf()
        c.indices = indices.copyOf()
        c.vertexCount = vertexCount
        c.indexCount = indexCount
        c.depth = depth
        return c
    }
}

/** Per-frame render statistics. */
class RenderStats {
    var drawCalls: Int = 0
        private set
    var sprites: Int = 0
        private set
    var quads: Int = 0
        private set
    var triangles: Int = 0
        private set
    var textureBinds: Int = 0
        private set
    var shaderBinds: Int = 0
        private set
    var flushes: Int = 0
        private set
    var culled: Int = 0
        private set
    var layers: Int = 0
        private set
    var postPasses: Int = 0
        private set
    var gpuFrameTimeMs: Float = 0f
        private set
    var cpuFrameTimeMs: Float = 0f
        private set
    var frameNumber: Long = 0
        private set

    private var lastShader = ""
    private var lastTexture = ""

    private val sw = Stopwatch()

    fun beginFrame() {
        drawCalls = 0; sprites = 0; quads = 0; triangles = 0
        textureBinds = 0; shaderBinds = 0; flushes = 0; culled = 0
        layers = 0; postPasses = 0; frameNumber++
        lastShader = ""
        lastTexture = ""
        sw.start()
    }

    fun submit(draw: DrawCall) {
        drawCalls++
        quads += draw.quadCount
        triangles += draw.indexCount / 3
        sprites += draw.quadCount
        if (draw.textureId != lastTexture) { textureBinds++; lastTexture = draw.textureId }
        if (draw.shaderId != lastShader) { shaderBinds++; lastShader = draw.shaderId }
    }

    fun flush() { flushes++ }
    fun cull() { culled++ }
    fun postPass() { postPasses++ }

    fun endFrame() {
        cpuFrameTimeMs = sw.elapsedMs().toFloat()
    }

    fun snapshot(): RenderStatsSnapshot = RenderStatsSnapshot(
        drawCalls, sprites, quads, triangles, textureBinds, shaderBinds, flushes,
        culled, layers, postPasses, gpuFrameTimeMs, cpuFrameTimeMs, frameNumber
    )

    fun reset() {
        drawCalls = 0; sprites = 0; quads = 0; triangles = 0
        textureBinds = 0; shaderBinds = 0; flushes = 0; culled = 0; layers = 0; postPasses = 0
        gpuFrameTimeMs = 0f; cpuFrameTimeMs = 0f; frameNumber = 0
    }

    override fun toString(): String =
        "RenderStats(calls=$drawCalls, quads=$quads, tris=$triangles, texBinds=$textureBinds, shaderBinds=$shaderBinds, flushes=$flushes, culled=$culled, cpu=${cpuFrameTimeMs}ms)"

    data class RenderStatsSnapshot(
        val drawCalls: Int,
        val sprites: Int,
        val quads: Int,
        val triangles: Int,
        val textureBinds: Int,
        val shaderBinds: Int,
        val flushes: Int,
        val culled: Int,
        val layers: Int,
        val postPasses: Int,
        val gpuFrameTimeMs: Float,
        val cpuFrameTimeMs: Float,
        val frameNumber: Long
    )
}
