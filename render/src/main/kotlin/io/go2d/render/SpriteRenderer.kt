package io.go2d.render

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Camera
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.Disposable
import io.go2d.core.math.MathUtils
import io.go2d.core.scene.BlendMode
import io.go2d.core.scene.RenderLayer
import io.go2d.core.events.Console

/**
 * Draw item queued for the frame. Stored in pre-allocated pools so gameplay
 * code never allocates during rendering (project requirement: avoid
 * unnecessary allocations during gameplay).
 */
class DrawItem {
    var texture: Texture? = null
    var region: TextureRegion? = null
    var x: Float = 0f
    var y: Float = 0f
    var width: Float = 0f
    var height: Float = 0f
    var originX: Float = 0f
    var originY: Float = 0f
    var rotation: Float = 0f
    var scaleX: Float = 1f
    var scaleY: Float = 1f
    var colorR: Float = 1f
    var colorG: Float = 1f
    var colorB: Float = 1f
    var colorA: Float = 1f
    var layer: Int = 0
    var zOrder: Int = 0
    var blend: BlendMode = BlendMode.NORMAL
    var flipX: Boolean = false
    var flipY: Boolean = false
    var textureId: Int = 0

    fun reset() {
        texture = null
        region = null
        x = 0f; y = 0f; width = 0f; height = 0f
        originX = 0f; originY = 0f; rotation = 0f
        scaleX = 1f; scaleY = 1f
        colorR = 1f; colorG = 1f; colorB = 1f; colorA = 1f
        layer = 0; zOrder = 0
        blend = BlendMode.NORMAL
        flipX = false; flipY = false
        textureId = 0
    }
}

/**
 * Sort key: layer (8 bits) | zOrder (16 bits) | texture id (24 bits).
 * Grouping by texture minimizes GL state changes — the single most important
 * draw-call optimization for 2D renderers.
 */
object SortKey {
    fun build(layer: Int, zOrder: Int, textureId: Int): Long {
        val l = (layer + 128).coerceIn(0, 255).toLong()
        val z = (zOrder + 32768).coerceIn(0, 65535).toLong()
        val t = (textureId and 0xFFFFFF).toLong()
        return (l shl 40) or (z shl 24) or t
    }
}

/**
 * High-performance sprite renderer.
 *
 *  - Sorts by (layer, zOrder, texture) to minimize state changes.
 *  - Batches consecutive same-texture items into one draw call.
 *  - Reuses item pools (zero per-frame allocation in steady state).
 *  - Tracks draw-call / sprite counters for the profiler HUD.
 *  - Supports blend modes beyond GL default via explicit glBlendFunc.
 */
class SpriteRenderer(
    private val maxItems: Int = 8192,
) : Disposable {

    val camera = OrthographicCamera()

    // Created on first use: GL resources must not be allocated before the GL
    // context exists (and unit tests exercise the item pool headless).
    private var batchInstance: SpriteBatch? = null
    private val batch: SpriteBatch
        get() = batchInstance ?: SpriteBatch().also { batchInstance = it }
    private val pool = Array(maxItems) { DrawItem() }
    private val items = ArrayList<DrawItem>(maxItems)
    private var poolCursor = 0

    private var drawCalls = 0
    private var spriteCount = 0
    private var currentStateBlend: BlendMode? = null
    private var stateTexture: Texture? = null

    val drawCallCount: Int get() = drawCalls
    val renderedSprites: Int get() = spriteCount
    val spriteBatch: SpriteBatch get() = batch

    private val projMatrix = Matrix4()

    fun resize(width: Int, height: Int) {
        camera.viewportWidth = width.toFloat()
        camera.viewportHeight = height.toFloat()
        camera.updateMatrices()
    }

    fun beginFrame(clearColor: Color? = null) {
        drawCalls = 0
        spriteCount = 0
        poolCursor = 0
        items.clear()
        currentStateBlend = null
        stateTexture = null

        Gdx.gl.glClearColor(
            clearColor?.r ?: 0.09f,
            clearColor?.g ?: 0.10f,
            clearColor?.b ?: 0.12f,
            clearColor?.a ?: 1f,
        )
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        camera.updateMatrices()
        projMatrix.set(camera.combined)
    }

    /** Allocates a pooled draw item; returns null when the pool is exhausted. */
    fun obtain(): DrawItem? {
        if (poolCursor >= pool.size) {
            if (poolCursor == pool.size) {
                Console.warn("SpriteRenderer pool exhausted ($maxItems); dropping draws", "render")
            }
            return null
        }
        val item = pool[poolCursor++]
        item.reset()
        return item
    }

    fun submit(item: DrawItem) {
        items.add(item)
    }

    /** Convenience: queue a textured quad. */
    fun draw(
        texture: Texture?,
        region: TextureRegion?,
        x: Float, y: Float, width: Float, height: Float,
        originX: Float = width / 2f, originY: Float = height / 2f,
        rotation: Float = 0f,
        scaleX: Float = 1f, scaleY: Float = 1f,
        colorR: Float = 1f, colorG: Float = 1f, colorB: Float = 1f, colorA: Float = 1f,
        layer: RenderLayer = RenderLayer.DEFAULT,
        zOrder: Int = 0,
        blend: BlendMode = BlendMode.NORMAL,
        flipX: Boolean = false, flipY: Boolean = false,
    ): Boolean {
        val item = obtain() ?: return false
        item.texture = texture
        item.region = region
        item.x = x; item.y = y
        item.width = width; item.height = height
        item.originX = originX; item.originY = originY
        item.rotation = rotation
        item.scaleX = scaleX; item.scaleY = scaleY
        item.colorR = colorR; item.colorG = colorG; item.colorB = colorB; item.colorA = colorA
        item.layer = layer.order
        item.zOrder = zOrder
        item.blend = blend
        item.flipX = flipX; item.flipY = flipY
        item.textureId = texture?.getTextureObjectHandle() ?: 0
        submit(item)
        return true
    }

    /** Sorts and flushes all queued items. */
    fun endFrame() {
        if (items.isEmpty()) return

        items.sortWith(comparator)
        batch.projectionMatrix = projMatrix
        batch.begin()

        for (item in items) {
            if (item.colorA <= 0f) continue
            applyBlend(item.blend)
            if (item.texture !== stateTexture) {
                // SpriteBatch switches texture automatically; track for stats.
                stateTexture = item.texture
                drawCalls++
            } else if (drawCalls == 0) {
                drawCalls = 1
            }
            spriteCount++

            val tex = item.texture
            val reg = item.region
            batch.setColor(item.colorR, item.colorG, item.colorB, item.colorA)
            when {
                reg != null -> {
                    if (item.flipX) reg.flip(true, false)
                    if (item.flipY) reg.flip(false, true)
                    batch.draw(
                        reg, item.x, item.y, item.originX, item.originY,
                        item.width, item.height, item.scaleX, item.scaleY, item.rotation,
                    )
                    if (item.flipX) reg.flip(true, false)
                    if (item.flipY) reg.flip(false, true)
                }
                tex != null -> batch.draw(
                    tex, item.x, item.y, item.originX, item.originY,
                    item.width, item.height, item.scaleX, item.scaleY, item.rotation,
                    0, 0, tex.width, tex.height, false, false,
                )
            }
        }

        batch.end()
        applyBlend(BlendMode.NORMAL)
        // drawCalls counted on texture switches; ensure at least 1 when drawing.
        if (drawCalls == 0 && spriteCount > 0) drawCalls = 1
    }

    private fun applyBlend(mode: BlendMode) {
        if (mode == currentStateBlend) return
        currentStateBlend = mode
        when (mode) {
            BlendMode.NORMAL -> {
                Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
            }
            BlendMode.ADDITIVE -> {
                Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
            }
            BlendMode.MULTIPLY -> {
                Gdx.gl.glBlendFunc(GL20.GL_DST_COLOR, GL20.GL_ONE_MINUS_SRC_ALPHA)
            }
            BlendMode.SCREEN -> {
                Gdx.gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_COLOR)
            }
            BlendMode.PREMULTIPLIED -> {
                Gdx.gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA)
            }
        }
    }

    override fun dispose() {
        batchInstance?.dispose()
        batchInstance = null
    }

    companion object {
        private val comparator = Comparator<DrawItem> { a, b ->
            val ka = SortKey.build(a.layer, a.zOrder, a.textureId)
            val kb = SortKey.build(b.layer, b.zOrder, b.textureId)
            ka.compareTo(kb)
        }
    }
}

/**
 * Recomputes projection/view/combined plus [Camera.invProjectionView]
 * without libGDX's frustum pass.
 *
 * The frustum update runs through JNI (`Matrix4.prj`), which is unavailable
 * in headless JVM unit tests — and the 2D pipeline never consumes libGDX
 * frustum planes: visibility culling goes through [Culling] against the AABB
 * from [ViewportManager.visibleWorldRect]. Skipping it also saves per-frame
 * work (no plane reconstruction every update).
 */
fun OrthographicCamera.updateMatrices() {
    update(false) // projection + view + combined (pure JVM math)
    invProjectionView.set(combined)
    Matrix4.inv(invProjectionView.`val`) // Java field `val` needs backticks
}

/**
 * Viewport management: resolution-independent scaling with several fit
 * modes. Converts between screen, world and UI coordinates.
 *
 * Coordinate conventions:
 *  - screen coords: pixels, origin top-left, y down (Android touch).
 *  - the GL viewport rect ([viewportX]..[viewportHeight]) is stored
 *    top-left-origin too; use [glY] when calling `glViewport`.
 *  - [worldCamera] shows the game world per [ViewportMode] (letterboxed,
 *    covered/cropped, stretched or extended);
 *  - [uiCamera] is the UI/HUD camera in *design pixels* with the screen's
 *    aspect ratio — never distorted, never letterboxed, always contains the
 *    whole design, so UI authored against the design rect works on any
 *    screen. It is independent of [mode].
 */
enum class ViewportMode {
    /** Letterboxed, keeps design aspect; world rect may be smaller than the screen. */
    FIT,
    /** Fills screen with the design (crops the overflowing side); view keeps screen aspect. */
    FILL,
    /** Stretches the whole design onto the screen (may distort). */
    STRETCH,
    /** Shows at least the whole design plus extra world; view keeps screen aspect. */
    EXTEND,
}

class ViewportManager(
    var designWidth: Int = 1280,
    var designHeight: Int = 720,
    var mode: ViewportMode = ViewportMode.FIT,
) : Disposable {

    val worldCamera = OrthographicCamera()
    val uiCamera = OrthographicCamera()

    var screenWidth: Int = 0
        private set
    var screenHeight: Int = 0
        private set

    /**
     * GL viewport rect (pixels, top-left origin). For FIT this is the
     * letterboxed sub-rect; other modes cover the whole screen.
     */
    var viewportX: Int = 0
        private set
    var viewportY: Int = 0
        private set
    var viewportWidth: Int = 0
        private set
    var viewportHeight: Int = 0
        private set

    /** Same rect in GL's bottom-left-origin convention, for `glViewport`. */
    val glY: Int get() = screenHeight - viewportY - viewportHeight

    /** World units visible vertically at zoom 1 (design height in units). */
    var pixelsPerUnit: Float = 32f

    fun resize(screenWidth: Int, screenHeight: Int) {
        this.screenWidth = screenWidth
        this.screenHeight = screenHeight
        val sw = screenWidth.toFloat()
        val sh = screenHeight.toFloat()
        val dw = designWidth.toFloat()
        val dh = designHeight.toFloat()
        val ppu = pixelsPerUnit

        when (mode) {
            ViewportMode.FIT -> {
                // Largest design-aspect rect that fits inside the screen.
                val scale = minOf(sw / dw, sh / dh)
                viewportWidth = (dw * scale).toInt()
                viewportHeight = (dh * scale).toInt()
                viewportX = (screenWidth - viewportWidth) / 2
                viewportY = (screenHeight - viewportHeight) / 2
                // Whole design visible inside the letterbox.
                worldCamera.viewportWidth = dw / ppu
                worldCamera.viewportHeight = dh / ppu
            }
            ViewportMode.FILL -> {
                // Full screen; scale = max so the scaled design covers the
                // screen on both axes (no black bars). The visible world
                // rect keeps the SCREEN aspect: screen / scale — never
                // (design * scale), which has the design aspect and would
                // distort on non-16:9 screens.
                viewportX = 0; viewportY = 0
                viewportWidth = screenWidth; viewportHeight = screenHeight
                val scale = maxOf(sw / dw, sh / dh)
                worldCamera.viewportWidth = (sw / scale) / ppu
                worldCamera.viewportHeight = (sh / scale) / ppu
            }
            ViewportMode.STRETCH -> {
                viewportX = 0; viewportY = 0
                viewportWidth = screenWidth; viewportHeight = screenHeight
                worldCamera.viewportWidth = dw / ppu
                worldCamera.viewportHeight = dh / ppu
            }
            ViewportMode.EXTEND -> {
                // Full screen; scale = min so the whole design stays visible
                // plus extra world around it; view keeps the screen aspect.
                viewportX = 0; viewportY = 0
                viewportWidth = screenWidth; viewportHeight = screenHeight
                val scale = minOf(sw / dw, sh / dh)
                worldCamera.viewportWidth = (sw / scale) / ppu
                worldCamera.viewportHeight = (sh / scale) / ppu
            }
        }
        // Centre every mode on the design rect: FIT shows it exactly, FILL
        // crops it symmetrically, EXTEND adds space symmetrically.
        worldCamera.position.set(dw / 2f / ppu, dh / 2f / ppu, 0f)
        worldCamera.updateMatrices()

        // UI camera: smallest screen-aspect rect in design pixels that
        // CONTAINS the design — equals the design when aspects match,
        // extends when they don't, so the UI never distorts and is never
        // letterboxed. Origin at the screen corner: [0,uiW] x [0,uiH].
        val uiScale = minOf(sw / dw, sh / dh)
        val uiW = sw / uiScale
        val uiH = sh / uiScale
        uiCamera.viewportWidth = uiW
        uiCamera.viewportHeight = uiH
        uiCamera.position.set(uiW / 2f, uiH / 2f, 0f)
        uiCamera.updateMatrices()
    }

    private val tmpVec = Vector3()

    /** World position -> screen pixels (origin top-left, y down — touch convention). */
    fun worldToScreen(wx: Float, wy: Float, out: FloatArray) {
        tmpVec.set(wx, wy, 0f)
        tmpVec.prj(worldCamera.combined)
        out[0] = viewportX + (tmpVec.x + 1f) * 0.5f * viewportWidth
        out[1] = viewportY + (1f - tmpVec.y) * 0.5f * viewportHeight
    }

    /** Screen pixels (origin top-left, y down) -> world position. */
    fun screenToWorld(sx: Float, sy: Float, out: FloatArray) {
        tmpVec.set(
            ((sx - viewportX) / viewportWidth) * 2f - 1f,
            1f - ((sy - viewportY) / viewportHeight) * 2f,
            0f,
        )
        tmpVec.prj(worldCamera.invProjectionView)
        out[0] = tmpVec.x
        out[1] = tmpVec.y
    }

    /** Visible world rectangle (for culling). */
    fun visibleWorldRect(out: Rectangle): Rectangle {
        val halfW = worldCamera.viewportWidth / 2f
        val halfH = worldCamera.viewportHeight / 2f
        return out.set(
            worldCamera.position.x - halfW,
            worldCamera.position.y - halfH,
            halfW * 2f,
            halfH * 2f,
        )
    }

    override fun dispose() {
        // Cameras hold no GL resources.
    }
}

/**
 * Frustum / visibility culling helper. Entities outside the camera view are
 * skipped before they ever reach the draw list.
 */
object Culling {
    private val rect = Rectangle()

    fun isVisible(
        viewport: ViewportManager,
        x: Float, y: Float, width: Float, height: Float,
        margin: Float = 1f,
    ): Boolean {
        viewport.visibleWorldRect(rect)
        rect.x -= margin
        rect.y -= margin
        rect.width += margin * 2f
        rect.height += margin * 2f
        return rect.overlaps(
            Rectangle(x - width / 2f, y - height / 2f, width, height),
        )
    }
}

/**
 * Quality profiles for different Android devices (low / mid / high).
 * Applied at startup; can be switched live from project settings.
 */
data class RenderQuality(
    val name: String,
    val maxLights: Int,
    val postProcessing: Boolean,
    val shadowResolution: Int,
    val particleScale: Float,
    val targetFps: Int,
    val msaaSamples: Int,
    val textureCompression: Boolean,
    val parallaxLayers: Int,
) {
    companion object {
        val LOW = RenderQuality(
            name = "low", maxLights = 4, postProcessing = false,
            shadowResolution = 256, particleScale = 0.5f, targetFps = 30,
            msaaSamples = 0, textureCompression = true, parallaxLayers = 2,
        )
        val MEDIUM = RenderQuality(
            name = "medium", maxLights = 8, postProcessing = true,
            shadowResolution = 512, particleScale = 0.75f, targetFps = 60,
            msaaSamples = 0, textureCompression = true, parallaxLayers = 3,
        )
        val HIGH = RenderQuality(
            name = "high", maxLights = 16, postProcessing = true,
            shadowResolution = 1024, particleScale = 1f, targetFps = 60,
            msaaSamples = 4, textureCompression = false, parallaxLayers = 4,
        )
        val ULTRA = RenderQuality(
            name = "ultra", maxLights = 32, postProcessing = true,
            shadowResolution = 2048, particleScale = 1f, targetFps = 120,
            msaaSamples = 4, textureCompression = false, parallaxLayers = 5,
        )

        fun byName(name: String): RenderQuality = when (name.lowercase()) {
            "low" -> LOW
            "medium" -> MEDIUM
            "high" -> HIGH
            "ultra" -> ULTRA
            else -> MEDIUM
        }

        /** Picks a preset from device heuristics. */
        fun recommend(): RenderQuality {
            val runtime = Runtime.getRuntime()
            val heapMb = runtime.maxMemory() / (1024 * 1024)
            val cores = Runtime.getRuntime().availableProcessors()
            val glMajor = try {
                Gdx.gl.glGetString(GL20.GL_VERSION)?.substringBefore('.')?.toIntOrNull() ?: 2
            } catch (_: Throwable) {
                2
            }
            return when {
                heapMb <= 1024 || cores <= 2 || glMajor < 3 -> LOW
                heapMb <= 2048 || cores <= 4 -> MEDIUM
                heapMb <= 4096 -> HIGH
                else -> ULTRA
            }
        }
    }
}
