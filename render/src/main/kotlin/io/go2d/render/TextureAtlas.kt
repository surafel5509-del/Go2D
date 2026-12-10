package io.go2d.render

import io.go2d.core.events.Console
import kotlin.math.max

/**
 * Texture atlas packing: shelves + skyline hybrid bin packer.
 * Runs on the JVM (editor-side atlas builder) with no GPU dependency, and is
 * fully unit-testable: the packer only deals with rectangles.
 */

data class AtlasRegion(
    val name: String,
    var x: Int,
    var y: Int,
    var width: Int,
    var height: Int,
    var packedWidth: Int = width,
    var packedHeight: Int = height,
    var offsetX: Int = 0,
    var offsetY: Int = 0,
    var originalWidth: Int = width,
    var originalHeight: Int = height,
    var rotated: Boolean = false,
)

data class PackInput(
    val name: String,
    val width: Int,
    val height: Int,
    /** Trim whitespace bounds within the source image. */
    var trimX: Int = 0,
    var trimY: Int = 0,
    var originalWidth: Int = width,
    var originalHeight: Int = height,
)

data class PackResult(
    val width: Int,
    val height: Int,
    val regions: List<AtlasRegion>,
    val utilization: Float,
    val failed: List<String> = emptyList(),
)

/**
 * Bin-packing algorithm options.
 *  - SHELF: simple row packing; fast, decent density.
 *  - MAXRECTS: best-fit rectangle packing; slower, best density.
 */
enum class PackAlgorithm { SHELF, MAXRECTS }

class TexturePacker(
    private val padding: Int = 2,
    private val maxWidth: Int = 2048,
    private val maxHeight: Int = 2048,
    private val powerOfTwo: Boolean = true,
    private val algorithm: PackAlgorithm = PackAlgorithm.MAXRECTS,
    private val allowRotation: Boolean = false,
) {

    fun pack(inputs: List<PackInput>): PackResult {
        if (inputs.isEmpty()) return PackResult(0, 0, emptyList(), 0f)

        val sorted = inputs.sortedWith(
            compareByDescending<PackInput> { max(it.width, it.height) }
                .thenByDescending { it.width * it.height },
        )

        // Start with a reasonable canvas and grow as needed.
        var size = if (powerOfTwo) 64 else 16
        while (size < max(maxWidth, maxHeight)) {
            val areas = sorted.sumOf { (it.width + padding) * (it.height + padding) }
            if (areas <= size * size) break
            size = if (powerOfTwo) size * 2 else size + 256
        }
        size = size.coerceAtMost(maxOf(maxWidth, maxHeight))

        while (size <= maxOf(maxWidth, maxHeight)) {
            val placed = tryPack(sorted, size)
            if (placed != null) {
                val usedArea = placed.sumOf { it.width * it.height }
                val totalArea = size * size
                return PackResult(
                    width = size,
                    height = size,
                    regions = placed,
                    utilization = if (totalArea > 0) usedArea.toFloat() / totalArea else 0f,
                )
            }
            size = if (powerOfTwo) size * 2 else size + 256
        }

        Console.error(
            "TexturePacker: ${sorted.size} regions do not fit ${maxWidth}x$maxHeight",
            "atlas",
        )
        return PackResult(maxWidth, maxHeight, emptyList(), 0f, sorted.map { it.name })
    }

    private fun tryPack(inputs: List<PackInput>, size: Int): List<AtlasRegion>? {
        return when (algorithm) {
            PackAlgorithm.SHELF -> packShelf(inputs, size)
            PackAlgorithm.MAXRECTS -> packMaxRects(inputs, size)
        }
    }

    // -----------------------------------------------------------------
    // Shelf packer
    // -----------------------------------------------------------------

    private fun packShelf(inputs: List<PackInput>, size: Int): List<AtlasRegion>? {
        val regions = mutableListOf<AtlasRegion>()
        var shelfY = padding
        var shelfHeight = 0
        var cursorX = padding

        for (input in inputs) {
            val w = input.width
            val h = input.height
            if (cursorX + w + padding > size) {
                // New shelf.
                shelfY += shelfHeight + padding
                shelfHeight = 0
                cursorX = padding
            }
            if (shelfY + h + padding > size) return null // does not fit
            regions += AtlasRegion(
                name = input.name,
                x = cursorX, y = shelfY, width = w, height = h,
                offsetX = input.trimX, offsetY = input.trimY,
                originalWidth = input.originalWidth, originalHeight = input.originalHeight,
            )
            cursorX += w + padding
            shelfHeight = max(shelfHeight, h)
        }
        return regions
    }

    // -----------------------------------------------------------------
    // MaxRects packer (best short side fit)
    // -----------------------------------------------------------------

    private class Rect(var x: Int, var y: Int, var w: Int, var h: Int) {
        val right: Int get() = x + w
        val bottom: Int get() = y + h
    }

    private fun packMaxRects(inputs: List<PackInput>, size: Int): List<AtlasRegion>? {
        val free = mutableListOf(Rect(padding, padding, size - padding * 2, size - padding * 2))
        val regions = mutableListOf<AtlasRegion>()

        for (input in inputs) {
            val w = input.width
            val h = input.height

            var bestNode: Rect? = null
            var bestShort = Int.MAX_VALUE
            var bestLong = Int.MAX_VALUE
            var bestRotate = false

            for (fr in free) {
                // Try both orientations.
                for (rotate in listOf(false, true)) {
                    if (rotate && !allowRotation) continue
                    val rw = if (rotate) h else w
                    val rh = if (rotate) w else h
                    if (rw > fr.w || rh > fr.h) continue
                    val leftoverH = fr.h - rh
                    val leftoverW = fr.w - rw
                    val short = minOf(leftoverH, leftoverW)
                    val long = maxOf(leftoverH, leftoverW)
                    if (short < bestShort || (short == bestShort && long < bestLong)) {
                        bestShort = short
                        bestLong = long
                        bestNode = fr
                        bestRotate = rotate
                    }
                }
            }

            val node = bestNode ?: return null
            val rw = if (bestRotate) h else w
            val rh = if (bestRotate) w else h

            regions += AtlasRegion(
                name = input.name,
                x = node.x, y = node.y, width = rw, height = rh,
                rotated = bestRotate,
                offsetX = input.trimX, offsetY = input.trimY,
                originalWidth = input.originalWidth, originalHeight = input.originalHeight,
            )

            // Rebuild the free list: split EVERY free rect that intersects
            // the placed area inflated by [padding] (keeps the bleed gap
            // between neighbours). Splitting only the chosen node left other
            // free rects covering the placed pixels — a later placement
            // inside them overlapped an existing region. Remainders are
            // clipped to their source rect; corner pieces may overlap each
            // other, which is harmless (pruneFreeRects drops contained
            // duplicates).
            val px = node.x - padding
            val py = node.y - padding
            val pr = node.x + rw + padding
            val pb = node.y + rh + padding
            val next = mutableListOf<Rect>()
            for (fr in free) {
                if (fr.right > px && fr.x < pr && fr.bottom > py && fr.y < pb) {
                    if (px > fr.x) next += Rect(fr.x, fr.y, px - fr.x, fr.h)
                    if (pr < fr.right) next += Rect(pr, fr.y, fr.right - pr, fr.h)
                    if (py > fr.y) next += Rect(fr.x, fr.y, fr.w, py - fr.y)
                    if (pb < fr.bottom) next += Rect(fr.x, pb, fr.w, fr.bottom - pb)
                } else {
                    next += fr
                }
            }
            free.clear()
            free.addAll(next)
            pruneFreeRects(free)
        }
        return regions
    }

    private fun pruneFreeRects(free: MutableList<Rect>) {
        // Remove rects contained within others.
        var i = 0
        while (i < free.size) {
            var removed = false
            var j = 0
            while (j < free.size) {
                if (i != j && contains(free[j], free[i])) {
                    free.removeAt(i)
                    removed = true
                    break
                }
                j++
            }
            if (!removed) i++
        }
    }

    private fun contains(a: Rect, b: Rect): Boolean =
        b.x >= a.x && b.y >= a.y && b.right <= a.right && b.bottom <= a.bottom

    // -----------------------------------------------------------------
    // Atlas serialization (.atlas text format, libGDX compatible)
    // -----------------------------------------------------------------

    fun writeAtlas(result: PackResult, imageName: String): String = buildString {
        appendLine(imageName)
        appendLine("size: ${result.width},${result.height}")
        appendLine("format: RGBA8888")
        appendLine("filter: Nearest,Nearest")
        appendLine("repeat: none")
        for (r in result.regions) {
            appendLine(r.name)
            appendLine("  rotate: ${if (r.rotated) "true" else "false"}")
            appendLine("  xy: ${r.x}, ${r.y}")
            appendLine("  size: ${r.width}, ${r.height}")
            appendLine("  orig: ${r.originalWidth}, ${r.originalHeight}")
            appendLine("  offset: ${r.offsetX}, ${r.offsetY}")
            appendLine("  index: -1")
        }
    }
}

/**
 * Sprite sheet metadata: frames, fps, looping — used by the animation
 * system to build [io.go2d.core.animation.AnimationClip] from a sheet.
 */
data class SpriteSheetFrame(
    val x: Int, val y: Int, val width: Int, val height: Int,
    val offsetX: Int = 0, val offsetY: Int = 0,
    val originalWidth: Int = width, val originalHeight: Int = height,
)

class SpriteSheet(
    val name: String,
    val frameWidth: Int,
    val frameHeight: Int,
    val frames: MutableList<SpriteSheetFrame> = mutableListOf(),
    var fps: Float = 12f,
    var loop: Boolean = true,
) {
    val frameCount: Int get() = frames.size
    val durationSeconds: Float get() = if (fps > 0f) frames.size / fps else 0f

    fun frame(index: Int): SpriteSheetFrame? = frames.getOrNull(index)

    companion object {
        /** Slices a uniform grid sheet (most common authoring format). */
        fun fromGrid(
            name: String,
            sheetWidth: Int, sheetHeight: Int,
            frameWidth: Int, frameHeight: Int,
            fps: Float = 12f, loop: Boolean = true,
            columns: Int = 0, rows: Int = 0,
            margin: Int = 0, spacing: Int = 0,
        ): SpriteSheet {
            val cols = if (columns > 0) columns else (sheetWidth - margin + spacing) / (frameWidth + spacing)
            val rws = if (rows > 0) rows else (sheetHeight - margin + spacing) / (frameHeight + spacing)
            val sheet = SpriteSheet(name, frameWidth, frameHeight, fps = fps, loop = loop)
            for (r in 0 until rws) {
                for (c in 0 until cols) {
                    val x = margin + c * (frameWidth + spacing)
                    val y = margin + r * (frameHeight + spacing)
                    if (x + frameWidth > sheetWidth || y + frameHeight > sheetHeight) continue
                    sheet.frames += SpriteSheetFrame(x, y, frameWidth, frameHeight)
                }
            }
            return sheet
        }
    }
}
