package com.go2d.studio.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.GLUtils
import com.go2d.core.math.Matrix3
import com.go2d.engine.render.Camera2D
import com.go2d.engine.render.DrawCall
import com.go2d.engine.render.BlendMode
import com.go2d.engine.render.Light2D
import com.go2d.engine.scene.RenderFrame
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Uploads engine [DrawCall]s to OpenGL ES 2.0.
 *
 * The engine's batcher emits 8-float vertices (x, y, u, v, r, g, b, a). This
 * class compiles one textured-quad shader, keeps a small texture cache backed
 * by the APK's `assets/` folder and draws every call with the camera's
 * view-projection matrix.
 *
 * Everything here is plain Android GLES20: the app deliberately does not boot
 * a LibGDX application, so no `Gdx.gl` handle exists.
 */
object GlDrawCallBinder {

    private const val FLOATS_PER_VERTEX = 8
    private const val BYTES_PER_VERTEX = FLOATS_PER_VERTEX * 4

    private var program = -1
    private var aPosition = -1
    private var aTexCoord = -1
    private var aColor = -1
    private var uMvp = -1
    private var uTexture = -1
    private var uUseTexture = -1

    private var vbo = -1
    private var ibo = -1

    private val textures = HashMap<String, Int>()
    private val mvp = FloatArray(16)
    private var appContext: Context? = null

    /** Compiles the shader program and creates the shared buffers. Idempotent. */
    @Synchronized
    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (program != -1) return

        program = buildProgram()
        aPosition = GLES20.glGetAttribLocation(program, "a_position")
        aTexCoord = GLES20.glGetAttribLocation(program, "a_texCoord")
        aColor = GLES20.glGetAttribLocation(program, "a_color")
        uMvp = GLES20.glGetUniformLocation(program, "u_mvp")
        uTexture = GLES20.glGetUniformLocation(program, "u_texture")
        uUseTexture = GLES20.glGetUniformLocation(program, "u_useTexture")

        val buffers = IntArray(2)
        GLES20.glGenBuffers(2, buffers, 0)
        vbo = buffers[0]
        ibo = buffers[1]

        // A 1x1 white texture stands in for untextured quads (debug geometry).
        textures[""] = createSolidTexture(Color.WHITE)
    }

    /** Draws a whole [RenderFrame]. */
    fun draw(context: Context, frame: RenderFrame, camera: Camera2D) {
        init(context)
        fillMvp(camera.viewProjection())

        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(uTexture, 0)
        GLES20.glEnable(GLES20.GL_BLEND)

        for (call in frame.drawCalls) {
            if (call.indexCount == 0 || call.vertexCount == 0) continue
            applyBlend(call.blendMode)
            val tex = textureFor(call.textureId)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
            GLES20.glUniform1f(uUseTexture, if (tex != 0) 1f else 0f)
            upload(call.vertices, call.indices)
            GLES20.glDrawElements(
                GLES20.GL_TRIANGLES, call.indexCount, GLES20.GL_UNSIGNED_SHORT, 0
            )
        }

        drawLights(frame)
    }

    /**
     * Additive radial glows for every light in the frame. Lighting is drawn
     * last with `SRC_ALPHA, ONE` blending so overlapping lights accumulate.
     */
    fun drawLights(frame: RenderFrame) {
        val data = frame.lightData ?: return
        if (data.lights.isEmpty()) return
        applyBlend(BlendMode.ADDITIVE)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[""] ?: 0)
        GLES20.glUniform1f(uUseTexture, 0f)
        for (light in data.lights) {
            if (!light.enabled) continue
            drawGlow(light)
        }
    }

    /** Builds and draws one triangle fan centered on a light. */
    private fun drawGlow(light: Light2D) {
        val segments = 32
        val radius = light.range
        val cx = light.position.x
        val cy = light.position.y
        val color = light.color
        val strength = light.intensity * light.flickerFactor
        val vertexCount = segments + 2

        val vertices = FloatArray(vertexCount * FLOATS_PER_VERTEX)
        var base = 0
        fun vertex(index: Int, x: Float, y: Float, alpha: Float) {
            val b = index * FLOATS_PER_VERTEX
            vertices[b] = x
            vertices[b + 1] = y
            vertices[b + 2] = 0.5f
            vertices[b + 3] = 0.5f
            vertices[b + 4] = color.r * strength
            vertices[b + 5] = color.g * strength
            vertices[b + 6] = color.b * strength
            vertices[b + 7] = alpha
        }
        vertex(0, cx, cy, 0.85f)
        for (s in 0..segments) {
            val t = s.toFloat() / segments
            val angle = t * (Math.PI * 2.0).toFloat()
            val falloff = (1f - t * t).coerceAtLeast(0f)
            vertex(
                s + 1,
                cx + kotlin.math.cos(angle) * radius,
                cy + kotlin.math.sin(angle) * radius,
                falloff * 0.5f
            )
        }

        val indices = ShortArray(segments * 3)
        for (s in 0 until segments) {
            indices[s * 3] = 0
            indices[s * 3 + 1] = (s + 1).toShort()
            indices[s * 3 + 2] = (s + 2).toShort()
        }

        upload(vertices, indices)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indices.size, GLES20.GL_UNSIGNED_SHORT, 0)
    }

    // -----------------------------------------------------------------------
    // Geometry upload
    // -----------------------------------------------------------------------

    private fun upload(vertices: FloatArray, indices: ShortArray) {
        val vertexBuffer = ByteBuffer
            .allocateDirect(vertices.size.coerceAtLeast(1) * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        vertexBuffer.put(vertices).position(0)

        val indexBuffer = ByteBuffer
            .allocateDirect(indices.size.coerceAtLeast(1) * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()
        indexBuffer.put(indices).position(0)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER, vertices.size * 4, vertexBuffer, GLES20.GL_DYNAMIC_DRAW
        )
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES20.glBufferData(
            GLES20.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, indexBuffer, GLES20.GL_DYNAMIC_DRAW
        )

        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, BYTES_PER_VERTEX, 0)
        GLES20.glEnableVertexAttribArray(aTexCoord)
        GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, BYTES_PER_VERTEX, 8)
        GLES20.glEnableVertexAttribArray(aColor)
        GLES20.glVertexAttribPointer(aColor, 4, GLES20.GL_FLOAT, false, BYTES_PER_VERTEX, 16)
    }

    // -----------------------------------------------------------------------
    // Textures
    // -----------------------------------------------------------------------

    private fun textureFor(id: String): Int {
        val key = id.ifEmpty { "" }
        textures[key]?.let { return it }

        val ctx = appContext
        val bitmap = if (ctx != null) loadBitmap(ctx, id) else null
        val texture = if (bitmap != null) {
            uploadBitmap(bitmap)
        } else {
            createProceduralTexture(id)
        }
        textures[key] = texture
        return texture
    }

    private fun loadBitmap(context: Context, id: String): Bitmap? {
        val base = id.substringAfterLast('/')
        val candidates = listOf(id, "textures/$id", "textures/$base", "library/$id", "library/$base")
        for (candidate in candidates) {
            try {
                context.assets.open(candidate).use { stream ->
                    val bitmap = BitmapFactory.decodeStream(stream)
                    if (bitmap != null) return bitmap
                }
            } catch (_: Throwable) {
                // Try the next candidate.
            }
        }
        return null
    }

    private fun uploadBitmap(bitmap: Bitmap): Int {
        val handle = IntArray(1)
        GLES20.glGenTextures(1, handle, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, handle[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        bitmap.recycle()
        return handle[0]
    }

    private fun createSolidTexture(color: Int): Int {
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        return uploadBitmap(bitmap)
    }

    /**
     * Deterministic placeholder texture so the viewport still shows something
     * meaningful before assets are imported. A checkerboard whose hue is
     * derived from the texture id keeps different sprites visually distinct.
     */
    private fun createProceduralTexture(id: String): Int {
        val size = 64
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val hue = (abs(id.hashCode()) % 360).toFloat()
        val color = Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.85f))
        val dark = Color.HSVToColor(floatArrayOf(hue, 0.6f, 0.5f))
        val paint = Paint()
        val cell = size / 8
        for (row in 0 until 8) {
            for (col in 0 until 8) {
                paint.color = if ((row + col) % 2 == 0) color else dark
                val canvas = Canvas(bitmap)
                canvas.drawRect(
                    (col * cell).toFloat(), (row * cell).toFloat(),
                    ((col + 1) * cell).toFloat(), ((row + 1) * cell).toFloat(),
                    paint
                )
            }
        }
        return uploadBitmap(bitmap)
    }

    // -----------------------------------------------------------------------
    // Blend modes / matrix
    // -----------------------------------------------------------------------

    private fun applyBlend(mode: BlendMode) {
        when (mode) {
            BlendMode.ADDITIVE -> GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
            BlendMode.MULTIPLY -> GLES20.glBlendFunc(
                GLES20.GL_DST_COLOR, GLES20.GL_ONE_MINUS_SRC_ALPHA
            )
            BlendMode.PREMULTIPLIED -> GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            else -> GLES20.glBlendFunc(
                GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA
            )
        }
    }

    /** Column-major mat4 from the engine's 2D [Matrix3] (z is left at 0/1). */
    private fun fillMvp(m: Matrix3) {
        mvp[0] = m.m00;  mvp[1] = m.m10;  mvp[2] = 0f;    mvp[3] = 0f
        mvp[4] = m.m01;  mvp[5] = m.m11;  mvp[6] = 0f;    mvp[7] = 0f
        mvp[8] = 0f;     mvp[9] = 0f;     mvp[10] = 1f;   mvp[11] = 0f
        mvp[12] = m.m02; mvp[13] = m.m12; mvp[14] = 0f;   mvp[15] = m.m22
    }

    // -----------------------------------------------------------------------
    // Shaders
    // -----------------------------------------------------------------------

    private fun buildProgram(): Int {
        val vertex = compile(GLES20.GL_VERTEX_SHADER, VERTEX_SOURCE)
        val fragment = compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SOURCE)
        val handle = GLES20.glCreateProgram()
        GLES20.glAttachShader(handle, vertex)
        GLES20.glAttachShader(handle, fragment)
        GLES20.glLinkProgram(handle)
        val status = IntArray(1)
        GLES20.glGetProgramiv(handle, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] != GLES20.GL_TRUE) {
            val log = GLES20.glGetProgramInfoLog(handle)
            GLES20.glDeleteProgram(handle)
            throw RuntimeException("Go2D shader link failed: $log")
        }
        GLES20.glDeleteShader(vertex)
        GLES20.glDeleteShader(fragment)
        return handle
    }

    private fun compile(type: Int, source: String): Int {
        val handle = GLES20.glCreateShader(type)
        GLES20.glShaderSource(handle, source)
        GLES20.glCompileShader(handle)
        val status = IntArray(1)
        GLES20.glGetShaderiv(handle, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] != GLES20.GL_TRUE) {
            val log = GLES20.glGetShaderInfoLog(handle)
            GLES20.glDeleteShader(handle)
            throw RuntimeException("Go2D shader compile failed: $log")
        }
        return handle
    }

    private const val VERTEX_SOURCE = """
attribute vec2 a_position;
attribute vec2 a_texCoord;
attribute vec4 a_color;
uniform mat4 u_mvp;
varying vec2 v_uv;
varying vec4 v_color;
void main() {
    v_uv = a_texCoord;
    v_color = a_color;
    gl_Position = u_mvp * vec4(a_position, 0.0, 1.0);
}
"""

    private const val FRAGMENT_SOURCE = """
precision mediump float;
varying vec2 v_uv;
varying vec4 v_color;
uniform sampler2D u_texture;
uniform float u_useTexture;
void main() {
    vec4 tex = texture2D(u_texture, v_uv);
    vec3 rgb = v_color.rgb * mix(vec3(1.0), tex.rgb, u_useTexture);
    float a = v_color.a * mix(1.0, tex.a, u_useTexture);
    gl_FragColor = vec4(rgb, a);
}
"""
}
