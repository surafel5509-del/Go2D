package com.go2d.engine.scene

import com.go2d.core.math.Color
import com.go2d.core.math.Rect
import com.go2d.core.math.Vector2
import com.go2d.engine.render.Camera2D
import com.go2d.engine.render.DrawCall
import com.go2d.engine.render.LightRenderData
import com.go2d.engine.render.PostPipeline
import com.go2d.engine.render.SpriteBatch
import com.go2d.engine.render.VisibilityCuller

/**
 * Result of one headless render pass: the ordered sprite draw calls plus the
 * lighting data the platform renderer would consume. The Android/LibGDX backend
 * uploads [RenderFrame.drawCalls] to the GPU; the JVM tools use it for
 * verification and offline baking.
 */
class RenderFrame {
    val drawCalls = ArrayList<DrawCall>()
    var lightData: LightRenderData? = null
    var viewBounds: Rect = Rect()
    var visibleNodes: Int = 0
    var culledNodes: Int = 0
    var particleDraws: Int = 0
    var tileDraws: Int = 0
    var time: Float = 0f

    val quadCount: Int get() = drawCalls.sumOf { it.quadCount }

    fun stats(): String = buildString {
        append("RenderFrame(calls=${drawCalls.size}, quads=$quadCount, ")
        append("visible=$visibleNodes, culled=$culledNodes, ")
        append("tiles=$tileDraws, particles=$particleDraws, ")
        append("lights=${lightData?.lights?.size ?: 0}, shadows=${lightData?.shadows?.size ?: 0})")
    }
}

/**
 * Drives a [Scene] through the sprite batcher, culling, tile maps, particles
 * and the lighting system. Platform backends call [render] once per frame and
 * then play back the returned [RenderFrame].
 */
class SceneRenderer(
    val scene: Scene,
    val camera: Camera2D = Camera2D(320f, 180f),
    val batch: SpriteBatch = SpriteBatch(),
    val post: PostPipeline = PostPipeline(),
    var enableLighting: Boolean = true,
    var enableCulling: Boolean = true,
    var cullingPadding: Float = 16f
) {
    var time: Float = 0f
    var lastFrame: RenderFrame? = null
        private set

    private val view = Rect()
    private val bounds = Rect()
    private val tint = Color()

    /** Advances the scene clock; [render] does not simulate. */
    fun update(dt: Float) {
        time += dt
        scene.update(dt)
    }

    /**
     * Collects this frame's draw calls. Does not run the post pipeline; use
     * [PostPipeline.buildPasses] on the returned calls when rendering to an
     * offscreen target.
     */
    fun render(): RenderFrame {
        scene.root.updateWorldTransform(true)
        camera.visibleBounds(view)

        batch.begin()
        var visible = 0
        var culled = 0
        var tileDraws = 0
        val nodes = scene.root.descendants()
        for (node in nodes) {
            if (!node.active) continue
            val sprite = node.getComponent<SpriteComponent>(SpriteComponent.TYPE)
            if (sprite != null && sprite.visible) {
                sprite.worldBounds(node, bounds)
                if (enableCulling && !VisibilityCuller.isVisible(bounds, view, cullingPadding)) {
                    culled++
                } else {
                    visible++
                    drawSprite(node, sprite)
                }
            }
            val tiles = node.getComponent<TileMapComponent>(TileMapComponent.TYPE)
            if (tiles != null && tiles.visible) {
                val before = batch.pendingCount
                tiles.tileMap.draw(batch, view, camera, enableCulling)
                tileDraws += batch.pendingCount - before
            }
        }
        scene.particleSystem.draw(batch)
        val calls = batch.end()

        val frame = RenderFrame()
        frame.drawCalls.addAll(calls)
        frame.viewBounds.set(view)
        frame.visibleNodes = visible
        frame.culledNodes = culled
        frame.tileDraws = tileDraws
        frame.particleDraws = scene.particleSystem.totalActive
        frame.time = time
        if (enableLighting) frame.lightData = scene.lightSystem.compute(view, time)
        lastFrame = frame
        return frame
    }

    private fun drawSprite(node: Node, sprite: SpriteComponent) {
        sprite.worldBounds(node, bounds)
        tint.set(sprite.color)
        tint.a *= sprite.opacity
        // Scenes saved before region texture ids were populated still carry the
        // texture on the component; make sure the batcher keys off it.
        val region = sprite.region
        val effectiveRegion = if (region.textureId.isEmpty() && sprite.textureId.isNotEmpty()) {
            region.clone().also { it.textureId = sprite.textureId }
        } else {
            region
        }
        batch.draw(
            effectiveRegion,
            bounds.left, bounds.top, bounds.width, bounds.height,
            rotationDeg = sprite.rotationDeg,
            originX = sprite.originX, originY = sprite.originY,
            color = tint,
            flipX = sprite.flipX, flipY = sprite.flipY,
            layer = node.layer, order = sprite.sortOrder,
            shaderId = sprite.shaderId,
            blend = sprite.blendMode
        )
    }

    /** World-space rectangle the camera currently sees. */
    fun viewBounds(out: Rect): Rect = camera.visibleBounds(out)

    /** Convenience: renders and returns the frame statistics line. */
    fun renderStats(): String = render().stats()
}
