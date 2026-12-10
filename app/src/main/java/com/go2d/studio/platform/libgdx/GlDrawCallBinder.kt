package com.go2d.engine.platform.libgdx

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Mesh
import com.badlogic.gdx.graphics.VertexAttribute
import com.badlogic.gdx.graphics.VertexAttributes
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.go2d.engine.render.BlendMode
import com.go2d.engine.render.DrawCall

/**
 * Uploads one engine [DrawCall] to the LibGDX/GL20 pipeline. The vertex layout
 * matches the engine contract: x, y, u, v, r, g, b, a (8 floats).
 *
 * This class lives in `:app` (LibGDX is only available there); the engine's
 * pure-Kotlin modules never depend on it.
 */
object GlDrawCallBinder {

    private const val FLOATS_PER_VERTEX = 8

    /** Compiled shader cache keyed by shader id. */
    private val shaders = HashMap<String, ShaderProgram>()
    private var mesh: Mesh? = null

    /** Binds a texture by id; the Android asset loader fills the cache. */
    private val textures = HashMap<String, com.badlogic.gdx.graphics.Texture>()

    fun registerTexture(id: String, texture: com.badlogic.gdx.graphics.Texture) {
        textures[id] = texture
    }

    fun draw(call: DrawCall) {
        if (call.vertices.isEmpty() || call.indices.isEmpty()) return
        val shader = shaderFor(call.shaderId)
        shader.bind()

        applyBlend(call.blendMode)
        bindTexture(call.textureId)

        val m = mesh ?: createMesh().also { mesh = it }
        m.setVertices(call.vertices, 0, call.vertexCount * FLOATS_PER_VERTEX)
        m.setIndices(call.indices, 0, call.indexCount)

        m.render(shader, GL20.GL_TRIANGLES, 0, call.indexCount)
    }

    private fun createMesh(): Mesh {
        val attrs = arrayOf(
            VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"),
            VertexAttribute(VertexAttributes.Usage.TextureCoordinates, 2, "a_texCoord0"),
            VertexAttribute(VertexAttributes.Usage.ColorPacked, 4, "a_color")
        )
        return Mesh(true, 4096, 6144, *attrs)
    }

    private fun applyBlend(mode: BlendMode) {
        when (mode) {
            BlendMode.ADDITIVE -> Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
            BlendMode.MULTIPLY -> Gdx.gl.glBlendFunc(GL20.GL_DST_COLOR, GL20.GL_ONE_MINUS_SRC_ALPHA)
            BlendMode.PREMULTIPLIED -> Gdx.gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA)
            else -> Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        }
    }

    private fun bindTexture(id: String) {
        val tex = textures[id] ?: return
        tex.bind(0)
    }

    private fun shaderFor(id: String): ShaderProgram = shaders.getOrPut(id) {
        ShaderProgram(VERT, FRAG).also {
            check(it.isCompiled) { "Go2D shader '$id' failed: ${it.log}" }
        }
    }

    private const val VERT = """
attribute vec4 a_position;
attribute vec2 a_texCoord0;
attribute vec4 a_color;
varying vec2 v_uv;
varying vec4 v_color;
void main() {
    v_uv = a_texCoord0;
    v_color = a_color;
    gl_Position = a_position;
}
"""

    private const val FRAG = """
#ifdef GL_ES
precision mediump float;
#endif
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
void main() {
    vec4 tex = texture2D(u_texture, v_uv);
    gl_FragColor = tex * v_color;
}
"""
}
