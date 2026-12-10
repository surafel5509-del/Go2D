package io.go2d.render

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.utils.Disposable
import io.go2d.core.events.Console
import io.go2d.core.math.MathUtils

/**
 * Shader library: loads, compiles, caches and validates GLSL programs.
 * Sources live in assets/shaders (name.vert.glsl / name.frag.glsl); both
 * GLSL ES 3.0 and ES 2.0 variants are supported (feature detection picks
 * the right one).
 */
class ShaderLibrary : Disposable {

    private val cache = HashMap<String, ShaderProgram>()
    private val uniforms = HashMap<String, Any>()
    var es3: Boolean = false
        private set

    fun detectVersion() {
        es3 = try {
            val v = Gdx.gl.glGetString(GL20.GL_VERSION) ?: ""
            v.startsWith("OpenGL ES 3") || v.startsWith("3.")
        } catch (_: Throwable) {
            false
        }
    }

    /** Loads a shader from assets/shaders/<name>.glsl (two-pass: vert+frag in one file). */
    fun load(name: String, vertPath: String? = null, fragPath: String? = null): ShaderProgram? {
        cache[name]?.let { return it }
        return try {
            val vertSrc = Gdx.files.internal(vertPath ?: "shaders/$name.vert.glsl").readString()
            val fragSrc = Gdx.files.internal(fragPath ?: "shaders/$name.frag.glsl").readString()
            ShaderProgram.pedantic = false
            val shader = ShaderProgram(vertSrc, fragSrc)
            if (!shader.isCompiled) {
                Console.error("Shader '$name' failed: ${shader.log}", "shader")
                cache[name] = shader
                return shader
            }
            Console.info("Shader '$name' compiled", "shader")
            cache[name] = shader
            shader
        } catch (e: Exception) {
            Console.error("Shader '$name' missing: ${e.message}", "shader")
            null
        }
    }

    /** Registers a shader created by material editor import. */
    fun register(name: String, vertexSrc: String, fragmentSrc: String): ShaderProgram? {
        cache[name]?.dispose()
        return try {
            ShaderProgram.pedantic = false
            val shader = ShaderProgram(vertexSrc, fragmentSrc)
            if (!shader.isCompiled) {
                Console.error("Imported shader '$name' failed: ${shader.log}", "shader")
                return null
            }
            cache[name] = shader
            shader
        } catch (e: Exception) {
            Console.error("Imported shader '$name' error: ${e.message}", "shader")
            null
        }
    }

    fun get(name: String): ShaderProgram? = cache[name]

    fun has(name: String): Boolean = cache.containsKey(name)

    fun setGlobal(name: String, value: Any) {
        uniforms[name] = value
        // Push to all compiled shaders.
        for (shader in cache.values) {
            if (!shader.isCompiled) continue
            shader.bind()
            when (value) {
                is Float -> shader.setUniformf(name, value)
                is Int -> shader.setUniformi(name, value)
                is FloatArray -> when (value.size) {
                    2 -> shader.setUniformf(name, value[0], value[1])
                    3 -> shader.setUniformf(name, value[0], value[1], value[2])
                    4 -> shader.setUniformf(name, value[0], value[1], value[2], value[3])
                }
                is com.badlogic.gdx.math.Vector2 -> shader.setUniformf(name, value)
                is com.badlogic.gdx.math.Vector3 -> shader.setUniformf(name, value)
                is ColorF4 -> shader.setUniformf(name, value.r, value.g, value.b, value.a)
            }
        }
    }

    data class ColorF4(val r: Float, val g: Float, val b: Float, val a: Float)

    /** Number of compiled/cached shader programs. */
    val size: Int get() = cache.size

    fun names(): Set<String> = cache.keys

    override fun dispose() {
        cache.values.forEach { it.dispose() }
        cache.clear()
    }
}

/**
 * Post-processing pipeline: render scene -> FBO -> effect chain -> screen.
 * Effects: bloom (threshold + separable gaussian blur), color grading,
 * vignette, CRT, dissolve, distortion. Enabled per quality profile.
 */
class PostProcessor(
    private val shaderLibrary: ShaderLibrary,
) : Disposable {

    private var sceneBuffer: FrameBuffer? = null
    private var pingBuffer: FrameBuffer? = null
    private var pongBuffer: FrameBuffer? = null
    private var width = 0
    private var height = 0

    var bloomEnabled = true
    var bloomThreshold = 0.75f
    var bloomIntensity = 0.8f
    var bloomRadius = 2f
    var colorGradeEnabled = true
    var vignetteEnabled = true
    var crtEnabled = false
    var gradeTint = floatArrayOf(1f, 1f, 1f, 1f)
    var saturation = 1f
    var contrast = 1f

    private val quad = FullscreenQuad()

    fun resize(width: Int, height: Int) {
        if (this.width == width && this.height == height && sceneBuffer != null) return
        dispose()
        this.width = width
        this.height = height
        sceneBuffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
        pingBuffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
        pongBuffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
    }

    val isEnabled: Boolean
        get() = bloomEnabled || colorGradeEnabled || vignetteEnabled || crtEnabled

    /** Binds the offscreen scene target; call before rendering the world. */
    fun beginScene() {
        sceneBuffer?.begin()
        Gdx.gl.glClearColor(0f, 0f, 0f, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
    }

    /**
     * Applies the effect chain and draws the final image to the screen.
     * [projection] is the UI camera projection used to draw the fullscreen quad.
     */
    fun endScene(projection: com.badlogic.gdx.math.Matrix4) {
        sceneBuffer?.end()

        var source = sceneBuffer!!.colorBufferTexture

        // --- Bloom: threshold pass -> ping ---
        if (bloomEnabled && shaderLibrary.has("bloom")) {
            val thresholdShader = shaderLibrary.get("bloom")!!
            pingBuffer!!.begin()
            thresholdShader.bind()
            thresholdShader.setUniformf("u_threshold", bloomThreshold)
            source.bind(0)
            thresholdShader.setUniformi("u_texture", 0)
            quad.render(thresholdShader, projection)
            pingBuffer!!.end()
            source = pingBuffer!!.colorBufferTexture

            // Separable blur (2 iterations for wider glow).
            val blur = shaderLibrary.get("gaussian_blur")
            if (blur != null) {
                repeat(2) { i ->
                    // Horizontal: ping -> pong
                    pongBuffer!!.begin()
                    blur.bind()
                    blur.setUniformf("u_direction", 1f, 0f)
                    blur.setUniformf("u_radius", bloomRadius * (i + 1))
                    source.bind(0)
                    blur.setUniformi("u_texture", 0)
                    quad.render(blur, projection)
                    pongBuffer!!.end()

                    // Vertical: pong -> ping
                    pingBuffer!!.begin()
                    blur.bind()
                    blur.setUniformf("u_direction", 0f, 1f)
                    blur.setUniformf("u_radius", bloomRadius * (i + 1))
                    pongBuffer!!.colorBufferTexture.bind(0)
                    blur.setUniformi("u_texture", 0)
                    quad.render(blur, projection)
                    pingBuffer!!.end()
                    source = pingBuffer!!.colorBufferTexture
                }
            }

            // Combine scene + bloom into pong.
            val combine = shaderLibrary.get("bloom_combine")
            if (combine != null) {
                pongBuffer!!.begin()
                combine.bind()
                combine.setUniformf("u_intensity", bloomIntensity)
                sceneBuffer!!.colorBufferTexture.bind(0)
                combine.setUniformi("u_scene", 0)
                source.bind(1)
                combine.setUniformf("u_bloom", 1f)
                combine.setUniformi("u_bloomTex", 1)
                quad.render(combine, projection)
                pongBuffer!!.end()
                source = pongBuffer!!.colorBufferTexture
            }
        }

        // --- Color grading + vignette + CRT -> final ---
        val grade = shaderLibrary.get("color_grade")
        if (grade != null && (colorGradeEnabled || vignetteEnabled || crtEnabled)) {
            Gdx.gl.glClearColor(0f, 0f, 0f, 1f)
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
            grade.bind()
            grade.setUniformf("u_tint", gradeTint[0], gradeTint[1], gradeTint[2], gradeTint[3])
            grade.setUniformf("u_saturation", saturation)
            grade.setUniformf("u_contrast", contrast)
            grade.setUniformf("u_vignette", if (vignetteEnabled) 1f else 0f)
            grade.setUniformf("u_crt", if (crtEnabled) 1f else 0f)
            grade.setUniformf("u_resolution", width.toFloat(), height.toFloat())
            source.bind(0)
            grade.setUniformi("u_texture", 0)
            quad.render(grade, projection)
        } else {
            // Passthrough: draw scene FBO to screen.
            val copy = shaderLibrary.get("copy")
            if (copy != null) {
                Gdx.gl.glClearColor(0f, 0f, 0f, 1f)
                Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
                copy.bind()
                source.bind(0)
                copy.setUniformi("u_texture", 0)
                quad.render(copy, projection)
            }
        }
    }

    /** For when post is disabled: nothing to do, scene buffer unused. */
    fun skip() {
        sceneBuffer?.end()
    }

    override fun dispose() {
        sceneBuffer?.dispose(); sceneBuffer = null
        pingBuffer?.dispose(); pingBuffer = null
        pongBuffer?.dispose(); pongBuffer = null
        quad.dispose()
        width = 0; height = 0
    }
}

/** Immediate-mode fullscreen triangle-strip quad used by post effects. */
class FullscreenQuad : Disposable {
    private val mesh: com.badlogic.gdx.graphics.Mesh

    init {
        // Two triangles covering clip space.
        val vertices = floatArrayOf(
            -1f, -1f, 0f, 0f,
            1f, -1f, 1f, 0f,
            -1f, 1f, 0f, 1f,
            1f, 1f, 1f, 1f,
        )
        mesh = com.badlogic.gdx.graphics.Mesh(
            true, 4, 4,
            com.badlogic.gdx.graphics.VertexAttribute(
                com.badlogic.gdx.graphics.VertexAttributes.Usage.Position, 2, "a_position",
            ),
            com.badlogic.gdx.graphics.VertexAttribute(
                com.badlogic.gdx.graphics.VertexAttributes.Usage.TextureCoordinates, 2, "a_texCoord",
            ),
        )
        mesh.setVertices(vertices)
    }

    fun render(shader: ShaderProgram, projection: com.badlogic.gdx.math.Matrix4) {
        shader.setUniformMatrix("u_projTrans", projection)
        shader.bind()
        mesh.render(shader, GL20.GL_TRIANGLE_STRIP)
    }

    override fun dispose() = mesh.dispose()
}

/**
 * 2D lighting: point lights + normal-mapped surfaces + shadow occlusion.
 * The light pass renders an illumination buffer that is multiplied over the
 * scene (deferred-style2D lighting).
 */
class Light2D(
    var x: Float,
    var y: Float,
    var radius: Float,
    var r: Float = 1f,
    var g: Float = 1f,
    var b: Float = 1f,
    var intensity: Float = 1f,
    var enabled: Boolean = true,
)

class LightRenderer(
    private val shaderLibrary: ShaderLibrary,
    private val maxLights: Int = 16,
) : Disposable {

    private var lightBuffer: FrameBuffer? = null
    private var width = 0
    private var height = 0

    val lights = mutableListOf<Light2D>()
    var ambientR = 0.25f
    var ambientG = 0.25f
    var ambientB = 0.3f
    var shadowsEnabled = true

    fun resize(width: Int, height: Int) {
        if (this.width == width && this.height == height && lightBuffer != null) return
        lightBuffer?.dispose()
        this.width = width
        this.height = height
        lightBuffer = FrameBuffer(Pixmap.Format.RGBA8888, width, height, false)
    }

    fun addLight(light: Light2D) {
        if (lights.size < maxLights) lights += light
    }

    fun clearLights() = lights.clear()

    /** Renders the light accumulation into an FBO for scene multiplication. */
    fun renderLightPass(projection: com.badlogic.gdx.math.Matrix4, cameraX: Float, cameraY: Float) {
        val buf = lightBuffer ?: return
        buf.begin()
        Gdx.gl.glClearColor(ambientR, ambientG, ambientB, 1f)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)

        val shader = shaderLibrary.get("light_pass") ?: run {
            buf.end()
            return
        }
        shader.bind()
        shader.setUniformf("u_resolution", width.toFloat(), height.toFloat())
        shader.setUniformf("u_camera", cameraX, cameraY)
        shader.setUniformi("u_lightCount", lights.size.coerceAtMost(maxLights))
        shader.setUniformf("u_ambient", ambientR, ambientG, ambientB)

        // Pack light data: xyz = pos.xy + radius, rgbw = color*intensity
        val lightData = FloatArray(maxLights * 8)
        for (i in 0 until maxLights) {
            val l = lights.getOrNull(i)
            if (l != null && l.enabled) {
                lightData[i * 8] = l.x
                lightData[i * 8 + 1] = l.y
                lightData[i * 8 + 2] = l.radius
                lightData[i * 8 + 3] = 1f
                lightData[i * 8 + 4] = l.r * l.intensity
                lightData[i * 8 + 5] = l.g * l.intensity
                lightData[i * 8 + 6] = l.b * l.intensity
                lightData[i * 8 + 7] = 1f
            } else {
                lightData[i * 8 + 3] = 0f // disabled marker
            }
        }
        shader.setUniform1fv("u_lights", lightData, 0, lightData.size)
        buf.end()
    }

    fun getTexture(): Texture? = lightBuffer?.colorBufferTexture

    override fun dispose() {
        lightBuffer?.dispose()
        lightBuffer = null
    }
}

/**
 * Parallax background: multiple scrolling layers with per-layer factors.
 */
class ParallaxLayer(
    val texture: Texture,
    val factor: Float,
    val tileX: Boolean = true,
    val tileY: Boolean = false,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val y: Float = 0f,
    val r: Float = 1f,
    val g: Float = 1f,
    val b: Float = 1f,
    val a: Float = 1f,
)

class ParallaxRenderer {
    val layers = mutableListOf<ParallaxLayer>()
    var scrollX = 0f
    var scrollY = 0f

    fun update(cameraX: Float, cameraY: Float) {
        scrollX = cameraX
        scrollY = cameraY
    }

    fun draw(renderer: SpriteRenderer, viewWidth: Float, viewHeight: Float) {
        for (layer in layers) {
            val texW = layer.texture.width.toFloat() * layer.scaleX
            val texH = layer.texture.height.toFloat() * layer.scaleY
            if (texW <= 0f || texH <= 0f) continue

            val offsetX = -scrollX * layer.factor
            val offsetY = -scrollY * layer.factor + layer.y

            if (layer.tileX) {
                var startX = offsetX % texW
                if (startX > 0f) startX -= texW
                var px = startX
                while (px < viewWidth) {
                    drawLayer(renderer, layer, px, offsetY, texW, texH)
                    px += texW
                }
            } else {
                drawLayer(renderer, layer, offsetX, offsetY, texW, texH)
            }
        }
    }

    private fun drawLayer(
        renderer: SpriteRenderer, layer: ParallaxLayer,
        x: Float, y: Float, w: Float, h: Float,
    ) {
        renderer.draw(
            texture = layer.texture, region = null,
            x = x, y = y, width = w, height = h,
            originX = 0f, originY = 0f,
            colorR = layer.r, colorG = layer.g, colorB = layer.b, colorA = layer.a,
            layer = io.go2d.core.scene.RenderLayer.PARALLAX,
        )
    }
}

/**
 * Camera controller with smooth movement, look-ahead, shake and zoom.
 * Wraps the engine camera with gameplay-friendly behavior.
 */
class CameraController(
    val camera: com.badlogic.gdx.graphics.OrthographicCamera,
) {
    var targetX = 0f
    var targetY = 0f
    var smoothing = 6f
    var lookAhead = 0f
    var lookAheadSmoothing = 3f
    var minX = Float.NEGATIVE_INFINITY
    var maxX = Float.POSITIVE_INFINITY
    var minY = Float.NEGATIVE_INFINITY
    var maxY = Float.POSITIVE_INFINITY
    var pixelSnap = false
    var pixelsPerUnit = 32f

    private var shakeTime = 0f
    private var shakeDuration = 0f
    private var shakeMagnitude = 0f
    private var velocityX = 0f

    fun shake(duration: Float, magnitude: Float) {
        shakeDuration = duration
        shakeTime = duration
        shakeMagnitude = magnitude
    }

    fun update(dt: Float, facingDirection: Float = 1f) {
        // Smooth follow with look-ahead in movement direction.
        val desiredX = targetX + facingDirection * lookAhead
        if (smoothing <= 0f) {
            camera.position.x = desiredX
            camera.position.y = targetY
        } else {
            val t = 1f - MathUtils.exp(-smoothing, dt)
            val prevX = camera.position.x
            camera.position.x = MathUtils.lerp(camera.position.x, desiredX, t)
            camera.position.y = MathUtils.lerp(camera.position.y, targetY, t)
            velocityX = if (dt > 0f) (camera.position.x - prevX) / dt else 0f
        }

        // Clamp to bounds.
        camera.position.x = MathUtils.clamp(camera.position.x, minX, maxX)
        camera.position.y = MathUtils.clamp(camera.position.y, minY, maxY)

        // Shake.
        if (shakeTime > 0f) {
            shakeTime -= dt
            val falloff = (shakeTime / shakeDuration).coerceIn(0f, 1f)
            val mag = shakeMagnitude * falloff
            camera.position.x += (MathUtils.random(-1f, 1f)) * mag
            camera.position.y += (MathUtils.random(-1f, 1f)) * mag
            if (shakeTime <= 0f) {
                shakeTime = 0f
                camera.position.x = MathUtils.clamp(camera.position.x, minX, maxX)
                camera.position.y = MathUtils.clamp(camera.position.y, minY, maxY)
            }
        }

        if (pixelSnap) {
            val unit = camera.zoom * pixelsPerUnit
            if (unit > 0f) {
                camera.position.x = MathUtils.round(camera.position.x * unit) / unit
                camera.position.y = MathUtils.round(camera.position.y * unit) / unit
            }
        }
        camera.updateMatrices()
    }

    fun teleport(x: Float, y: Float) {
        targetX = x
        targetY = y
        camera.position.x = x
        camera.position.y = y
        camera.updateMatrices()
    }
}

/** Small helpers used above. */
private fun MathUtils.exp(lambda: Float, dt: Float): Float =
    kotlin.math.exp((-lambda * dt).toDouble()).toFloat()

private fun MathUtils.random(min: Float, max: Float): Float =
    min + kotlin.random.Random.nextFloat() * (max - min)
