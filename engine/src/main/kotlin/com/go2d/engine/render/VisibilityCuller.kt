package com.go2d.engine.render

import com.go2d.core.math.Rect

/**
 * Frustum / visibility culling for 2D AABBs against a camera's world-space view
 * rectangle.
 */
object VisibilityCuller {
    fun isVisible(bounds: Rect, view: Rect, padding: Float = 0f): Boolean {
        if (padding != 0f) {
            return bounds.intersects(view.left - padding, view.top - padding, view.width + padding * 2f, view.height + padding * 2f)
        }
        return bounds.intersects(view)
    }

    fun isVisible(x: Float, y: Float, width: Float, height: Float, view: Rect, padding: Float = 0f): Boolean =
        isVisible(Rect(x, y, width, height), view, padding)

    fun <T> cull(items: List<T>, boundsOf: (T) -> Rect, view: Rect, padding: Float = 0f): List<T> {
        val out = ArrayList<T>(items.size / 2)
        for (item in items) {
            if (isVisible(boundsOf(item), view, padding)) out.add(item)
        }
        return out
    }

    fun cullRects(items: List<Rect>, view: Rect, padding: Float = 0f): List<Rect> {
        val out = ArrayList<Rect>(items.size / 2)
        for (r in items) if (isVisible(r, view, padding)) out.add(r)
        return out
    }

    /** Conservative circle visibility test. */
    fun isCircleVisible(x: Float, y: Float, radius: Float, view: Rect): Boolean =
        x + radius >= view.left && x - radius <= view.right && y + radius >= view.top && y - radius <= view.bottom

    /** Depth-sort helper for sprites on the same layer. */
    fun sortKeyDepth(depth: Float, order: Int): Long = (depth.toRawBits().toLong() shl 32) or (order.toLong() and 0xFFFFFFFFL)
}
