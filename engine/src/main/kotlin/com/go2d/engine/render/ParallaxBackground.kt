package com.go2d.engine.render

import com.go2d.core.math.Color
import com.go2d.core.math.MathUtils
import com.go2d.core.math.Vector2

/**
 * One parallax layer: scrolls at a fraction of the camera, tiles horizontally
 * and/or vertically, and can be repeated infinitely.
 */
class ParallaxLayer(
    var textureId: String = "",
    var region: TextureRegion = TextureRegion.full(""),
    var scrollFactorX: Float = 0.2f,
    var scrollFactorY: Float = 0.2f,
    var tileWidth: Float = 256f,
    var tileHeight: Float = 256f,
    var offsetX: Float = 0f,
    var offsetY: Float = 0f,
    var velocityX: Float = 0f,
    var velocityY: Float = 0f,
    var color: Color = Color.WHITE.clone(),
    var alpha: Float = 1f,
    var visible: Boolean = true,
    var layer: Int = -100,
    var blendMode: BlendMode = BlendMode.NORMAL
) {
    var elapsed: Float = 0f

    fun update(dt: Float) {
        elapsed += dt
        offsetX += velocityX * dt
        offsetY += velocityY * dt
    }
}

/**
 * Multi-layer parallax background. Draws tiled layers back-to-front with
 * camera-relative scrolling.
 */
class ParallaxBackground {
    val layers = ArrayList<ParallaxLayer>()
    var baseColor: Color = Color(0.02f, 0.02f, 0.05f, 1f)
    var infiniteHorizontal: Boolean = true
    var infiniteVertical: Boolean = false
    var scale: Float = 1f

    fun addLayer(layer: ParallaxLayer): ParallaxBackground {
        layers.add(layer)
        layers.sortBy { it.layer }
        return this
    }

    fun update(dt: Float) {
        for (l in layers) l.update(dt)
    }

    /** Draws layers into [batch] in screen space. */
    fun draw(batch: SpriteBatch, camera: Camera2D, screenWidth: Float, screenHeight: Float) {
        for (layer in layers) {
            if (!layer.visible) continue
            val offsetX = camera.position.x * layer.scrollFactorX + layer.offsetX
            val offsetY = camera.position.y * layer.scrollFactorY + layer.offsetY
            val tileW = layer.tileWidth * scale
            val tileH = layer.tileHeight * scale
            if (tileW <= 0f || tileH <= 0f) continue

            val startX = if (infiniteHorizontal) {
                MathUtils.floorToInt(offsetX / tileW).toFloat() * tileW - offsetX
            } else 0f
            val startY = if (infiniteVertical) {
                MathUtils.floorToInt(offsetY / tileH).toFloat() * tileH - offsetY
            } else 0f

            val countX = if (infiniteHorizontal) MathUtils.ceilToInt(screenWidth / tileW) + 2 else 1
            val countY = if (infiniteVertical) MathUtils.ceilToInt(screenHeight / tileH) + 2 else 1

            for (iy in 0 until countY) {
                for (ix in 0 until countX) {
                    val x = startX + ix * tileW
                    val y = startY + iy * tileH
                    val d = SpriteDraw()
                    d.textureId = layer.textureId
                    d.u = layer.region.u; d.v = layer.region.v
                    d.u2 = layer.region.u2; d.v2 = layer.region.v2
                    d.x = x; d.y = y; d.width = tileW; d.height = tileH
                    d.color = layer.color
                    d.alpha = layer.alpha
                    d.layer = layer.layer
                    d.order = 0
                    d.blendMode = layer.blendMode
                    batch.draw(d)
                }
            }
        }
    }

    /** Creates a classic 4-layer landscape background. */
    companion object {
        fun landscape(
            sky: String, far: String, mid: String, near: String,
            tileWidth: Float = 512f, tileHeight: Float = 512f
        ): ParallaxBackground {
            val bg = ParallaxBackground()
            bg.addLayer(ParallaxLayer(sky, TextureRegion.full(sky), 0.02f, 0.02f, tileWidth, tileHeight, layer = -400))
            bg.addLayer(ParallaxLayer(far, TextureRegion.full(far), 0.15f, 0.1f, tileWidth, tileHeight, layer = -300))
            bg.addLayer(ParallaxLayer(mid, TextureRegion.full(mid), 0.4f, 0.3f, tileWidth, tileHeight, layer = -200))
            bg.addLayer(ParallaxLayer(near, TextureRegion.full(near), 0.7f, 0.55f, tileWidth, tileHeight, layer = -100))
            return bg
        }
    }
}
