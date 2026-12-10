package com.go2d.engine.render

/**
 * Off-screen render target descriptor. The platform renderer creates the GL
 * framebuffer/texture; the core engine uses this for post-processing passes and
 * light accumulation.
 */
class FrameBuffer(
    var width: Int,
    var height: Int,
    var hasDepth: Boolean = false,
    var msaaSamples: Int = 0,
    var format: TextureFormat = TextureFormat.RGBA8
) {
    var fboId: Int = 0
    var colorTextureId: Int = 0
    var depthTextureId: Int = 0
    var isScreen: Boolean = false

    enum class TextureFormat(val glInternal: String, val glFormat: String) {
        RGBA8("RGBA8", "RGBA"),
        RGB8("RGB8", "RGB"),
        RGBA16F("RGBA16F", "RGBA"),
        RGBA32F("RGBA32F", "RGBA"),
        R8("R8", "RED"),
        DEPTH("DEPTH_COMPONENT16", "DEPTH_COMPONENT")
    }

    val aspect: Float get() = if (height > 0) width.toFloat() / height else 1f

    fun resize(width: Int, height: Int) {
        this.width = width
        this.height = height
    }

    companion object {
        fun screen(width: Int, height: Int): FrameBuffer =
            FrameBuffer(width, height).also { it.isScreen = true }

        /** Picks the best-supported HDR format; falls back to RGBA8 on GLES2. */
        fun pickHdrFormat(gles3: Boolean): TextureFormat =
            if (gles3) TextureFormat.RGBA16F else TextureFormat.RGBA8
    }
}

/**
 * Ping-pong pair used by multi-pass post effects.
 */
class PingPongBuffers(var a: FrameBuffer, var b: FrameBuffer) {
    fun swap(): PingPongBuffers {
        val t = a; a = b; b = t
        return this
    }

    fun ensureSize(width: Int, height: Int) {
        if (a.width != width || a.height != height) a.resize(width, height)
        if (b.width != width || b.height != height) b.resize(width, height)
    }
}
