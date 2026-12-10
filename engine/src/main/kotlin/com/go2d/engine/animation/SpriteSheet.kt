package com.go2d.engine.animation

import com.go2d.core.math.MathUtils
import com.go2d.engine.render.TextureRegion

/** Frame-range animation inside a sprite sheet. */
class SpriteSheetAnimation(
    var name: String,
    var startFrame: Int,
    var endFrame: Int,
    var fps: Float = 12f,
    var loop: Boolean = true
) {
    val frameCount: Int get() = (endFrame - startFrame + 1).coerceAtLeast(1)
    val duration: Float get() = frameCount / fps.coerceAtLeast(0.001f)

    fun frameAt(time: Float): Int {
        if (frameCount <= 1) return startFrame
        val t = if (loop) MathUtils.wrap(time, 0f, duration) else MathUtils.clamp(time, 0f, duration - 0.001f)
        val index = (t * fps).toInt()
        return startFrame + (index % frameCount)
    }
}

/**
 * Sprite sheet: grid of frames with named animations. Produces
 * [TextureRegion]s for a given texture/atlas.
 */
class SpriteSheet(
    var textureId: String,
    var columns: Int = 1,
    var rows: Int = 1,
    var frameWidth: Int = 32,
    var frameHeight: Int = 32,
    var name: String = "SpriteSheet"
) {
    val animations = LinkedHashMap<String, SpriteSheetAnimation>()

    fun addAnimation(name: String, startFrame: Int, endFrame: Int, fps: Float = 12f, loop: Boolean = true): SpriteSheet {
        animations[name] = SpriteSheetAnimation(name, startFrame, endFrame, fps, loop)
        return this
    }

    fun addAnimation(animation: SpriteSheetAnimation): SpriteSheet {
        animations[animation.name] = animation
        return this
    }

    fun animation(name: String): SpriteSheetAnimation? = animations[name]

    fun totalFrames(): Int = columns * rows

    fun frameIndexAt(name: String, time: Float): Int {
        val anim = animations[name] ?: return 0
        return anim.frameAt(time)
    }

    fun frameRegion(index: Int): TextureRegion {
        val i = index.coerceIn(0, totalFrames() - 1)
        // Frames are laid out column-major: index runs down a column first.
        val col = i / rows
        val row = i % rows
        return TextureRegion(
            textureId,
            col.toFloat() / columns,
            row.toFloat() / rows,
            (col + 1).toFloat() / columns,
            (row + 1).toFloat() / rows,
            frameWidth, frameHeight
        )
    }

    fun frameRegion(name: String, index: Int): TextureRegion = frameRegion(index)

    fun sample(name: String, time: Float): TextureRegion {
        val anim = animations[name]
        return if (anim == null) frameRegion(0) else frameRegion(anim.frameAt(time))
    }

    fun duration(name: String): Float = animations[name]?.duration ?: 0f

    fun copy(): SpriteSheet = SpriteSheet(textureId, columns, rows, frameWidth, frameHeight, name).also {
        it.animations.putAll(animations)
    }

    companion object {
        /** Builds a sheet from a list of frame regions (already sliced). */
        fun fromRegions(textureId: String, regions: List<TextureRegion>, name: String = "SpriteSheet"): SpriteSheet {
            val sheet = SpriteSheet(textureId, 1, regions.size, regions.firstOrNull()?.width ?: 32, regions.firstOrNull()?.height ?: 32, name)
            sheet.addAnimation("default", 0, regions.size - 1)
            return sheet
        }
    }
}
