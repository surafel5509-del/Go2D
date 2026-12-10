package com.go2d.engine.render

import com.go2d.core.math.MathUtils

/**
 * Viewport scaling strategies for resolution management.
 */
enum class ViewportMode {
    /** Stretches the world view to the screen, ignoring aspect ratio. */
    STRETCH,

    /** Letterboxes: whole world visible, aspect preserved. */
    FIT,

    /** Crops: fills the screen, aspect preserved. */
    FILL,

    /** Uses the larger axis as FIT, smaller axis expands the world. */
    EXPAND,

    /** Fixed world size; no scaling (1 world unit = 1 pixel). */
    FIXED
}

data class ViewportLayout(
    val worldWidth: Float,
    val worldHeight: Float,
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
    val screenWidth: Float,
    val screenHeight: Float,
    val contentWidth: Float,
    val contentHeight: Float
) {
    val aspect: Float get() = screenWidth / screenHeight
}

object Viewport {
    fun compute(
        mode: ViewportMode,
        screenWidth: Float,
        screenHeight: Float,
        worldWidth: Float,
        worldHeight: Float
    ): ViewportLayout {
        if (screenWidth <= 0f || screenHeight <= 0f) {
            return ViewportLayout(worldWidth, worldHeight, 1f, 0f, 0f, screenWidth, screenHeight, worldWidth, worldHeight)
        }
        return when (mode) {
            ViewportMode.STRETCH -> ViewportLayout(
                worldWidth, worldHeight,
                kotlin.math.min(screenWidth / worldWidth, screenHeight / worldHeight),
                0f, 0f, screenWidth, screenHeight, screenWidth, screenHeight
            )
            ViewportMode.FIXED -> ViewportLayout(
                worldWidth, worldHeight, 1f, 0f, 0f, screenWidth, screenHeight, worldWidth, worldHeight
            )
            ViewportMode.FIT -> {
                val s = kotlin.math.min(screenWidth / worldWidth, screenHeight / worldHeight)
                val cw = worldWidth * s
                val ch = worldHeight * s
                ViewportLayout(worldWidth, worldHeight, s, (screenWidth - cw) * 0.5f, (screenHeight - ch) * 0.5f,
                    screenWidth, screenHeight, cw, ch)
            }
            ViewportMode.FILL -> {
                val s = kotlin.math.max(screenWidth / worldWidth, screenHeight / worldHeight)
                val cw = worldWidth * s
                val ch = worldHeight * s
                ViewportLayout(worldWidth, worldHeight, s, (screenWidth - cw) * 0.5f, (screenHeight - ch) * 0.5f,
                    screenWidth, screenHeight, cw, ch)
            }
            ViewportMode.EXPAND -> {
                val s = kotlin.math.min(screenWidth / worldWidth, screenHeight / worldHeight)
                val visibleW = screenWidth / s
                val visibleH = screenHeight / s
                ViewportLayout(visibleW, visibleH, s, 0f, 0f, screenWidth, screenHeight, screenWidth, screenHeight)
            }
        }
    }

    /** Applies the layout to a camera's viewport size. */
    fun apply(camera: Camera2D, layout: ViewportLayout) {
        camera.setViewport(layout.screenWidth, layout.screenHeight)
    }

    /** Computes the DPI scale (Android dp -> px helper). */
    fun densityScale(densityDpi: Int): Float = densityDpi / 160f

    /** Recommended world size for a reference resolution and mode. */
    fun worldSizeFor(screen: Float, density: Float, mode: ViewportMode): Float =
        MathUtils.clamp(screen / density, 320f, 4096f)
}
